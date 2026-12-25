package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.lookup.v1.custom.ApiLookupMap;
import net.fabricmc.fabric.api.lookup.v1.custom.ApiProviderMap;
import net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/** Fabric API's item lookups: a provider per item, then the fallbacks. */
public final class ItemLookup<A, C> implements ItemApiLookup<A, C> {

    private static final Logger LOGGER = LoggerFactory.getLogger("fabric-api-lookup-api-v1/item");
    private static final ApiLookupMap<ItemApiLookup<?, ?>> LOOKUPS = ApiLookupMap.create(ItemLookup::new);

    private final Identifier id;
    private final Class<A> apiClass;
    private final Class<C> contextClass;
    private final ApiProviderMap<Item, ItemApiProvider<A, C>> providers = ApiProviderMap.create();
    private final List<ItemApiProvider<A, C>> fallbacks = new CopyOnWriteArrayList<>();

    @SuppressWarnings("unchecked")
    private ItemLookup(Identifier id, Class<?> apiClass, Class<?> contextClass) {
        this.id = id;
        this.apiClass = (Class<A>) apiClass;
        this.contextClass = (Class<C>) contextClass;
    }

    @SuppressWarnings("unchecked")
    public static <A, C> ItemApiLookup<A, C> get(Identifier id, Class<A> apiClass, Class<C> contextClass) {
        return (ItemApiLookup<A, C>) LOOKUPS.getLookup(id, apiClass, contextClass);
    }

    @Override
    public A find(ItemStack stack, C context) {
        Objects.requireNonNull(stack, "ItemStack may not be null.");
        ItemApiProvider<A, C> provider = providers.get(stack.getItem());
        if (provider != null) {
            A found = provider.find(stack, context);
            if (found != null) {
                return found;
            }
        }
        for (ItemApiProvider<A, C> fallback : fallbacks) {
            A found = fallback.find(stack, context);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void registerSelf(ItemLike... items) {
        for (ItemLike like : items) {
            Item item = like.asItem();
            if (!apiClass.isAssignableFrom(item.getClass())) {
                throw new IllegalArgumentException(String.format("Failed to register self-implementing items."
                                + " API class %s is not assignable from item class %s.",
                        apiClass.getCanonicalName(), item.getClass().getCanonicalName()));
            }
        }
        registerForItems((stack, context) -> (A) stack.getItem(), items);
    }

    @Override
    public void registerForItems(ItemApiProvider<A, C> provider, ItemLike... items) {
        Objects.requireNonNull(provider, "ItemApiProvider may not be null.");
        if (items.length == 0) {
            throw new IllegalArgumentException("Must register at least one ItemLike instance with an ItemApiProvider.");
        }
        for (ItemLike like : items) {
            Item item = Objects.requireNonNull(like.asItem(), "ItemLike in item form may not be null.");
            if (providers.putIfAbsent(item, provider) != null) {
                LOGGER.warn("Encountered duplicate API provider registration for item: " + BuiltInRegistries.ITEM.getKey(item));
            }
        }
    }

    @Override
    public void registerFallback(ItemApiProvider<A, C> fallbackProvider) {
        Objects.requireNonNull(fallbackProvider, "ItemApiProvider may not be null.");
        fallbacks.add(fallbackProvider);
    }

    @Override
    public Identifier getId() {
        return id;
    }

    @Override
    public Class<A> apiClass() {
        return apiClass;
    }

    @Override
    public Class<C> contextClass() {
        return contextClass;
    }

    @Override
    public ItemApiProvider<A, C> getProvider(Item item) {
        return providers.get(item);
    }
}
