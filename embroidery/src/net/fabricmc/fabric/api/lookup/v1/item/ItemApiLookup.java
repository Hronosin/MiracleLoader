package net.fabricmc.fabric.api.lookup.v1.item;

import io.github.hronosin.miracle.embroidery.bobbin.ItemLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/**
 * Miracle Embroidery's stand-in for Fabric API's: an API of type {@code A} found on an item stack,
 * given a context {@code C}: the provider of its item, then the fallbacks.
 */
public interface ItemApiLookup<A, C> {

    static <A, C> ItemApiLookup<A, C> get(Identifier lookupId, Class<A> apiClass, Class<C> contextClass) {
        return ItemLookup.get(lookupId, apiClass, contextClass);
    }

    A find(ItemStack itemStack, C context);

    /** The items are the API themselves. */
    void registerSelf(ItemLike... items);

    void registerForItems(ItemApiProvider<A, C> provider, ItemLike... items);

    void registerFallback(ItemApiProvider<A, C> fallbackProvider);

    Identifier getId();

    Class<A> apiClass();

    Class<C> contextClass();

    ItemApiProvider<A, C> getProvider(Item item);

    @FunctionalInterface
    interface ItemApiProvider<A, C> {
        A find(ItemStack itemStack, C context);
    }
}
