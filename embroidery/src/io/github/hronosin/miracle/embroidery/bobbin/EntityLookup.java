package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.lookup.v1.custom.ApiLookupMap;
import net.fabricmc.fabric.api.lookup.v1.custom.ApiProviderMap;
import net.fabricmc.fabric.api.lookup.v1.entity.EntityApiLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Fabric API's entity lookups: a provider per entity type, then the fallbacks, for living
 * entities only. Types registered as the API themselves are checked once a server has started
 * (an entity can be made only in a level), as Fabric checks them.
 */
public final class EntityLookup<A, C> implements EntityApiLookup<A, C> {

    private static final Logger LOGGER = LoggerFactory.getLogger("fabric-api-lookup-api-v1/entity");
    private static final ApiLookupMap<EntityApiLookup<?, ?>> LOOKUPS = ApiLookupMap.create(EntityLookup::new);
    private static final Map<Class<?>, Set<EntityType<?>>> SELVES = new HashMap<>();
    private static boolean unchecked = true;

    static {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> checkSelves(server));
    }

    private final Identifier id;
    private final Class<A> apiClass;
    private final Class<C> contextClass;
    private final ApiProviderMap<EntityType<?>, EntityApiProvider<A, C>> providers = ApiProviderMap.create();
    private final List<EntityApiProvider<A, C>> fallbacks = new CopyOnWriteArrayList<>();

    @SuppressWarnings("unchecked")
    private EntityLookup(Identifier id, Class<?> apiClass, Class<?> contextClass) {
        this.id = id;
        this.apiClass = (Class<A>) apiClass;
        this.contextClass = (Class<C>) contextClass;
    }

    @SuppressWarnings("unchecked")
    public static <A, C> EntityApiLookup<A, C> get(Identifier id, Class<A> apiClass, Class<C> contextClass) {
        return (EntityApiLookup<A, C>) LOOKUPS.getLookup(id, apiClass, contextClass);
    }

    /** Once, the first time a server has started: each type said to be its API, made and looked at. */
    public static void checkSelves(MinecraftServer server) {
        if (!unchecked) {
            return;
        }
        unchecked = false;
        synchronized (SELVES) {
            SELVES.forEach((apiClass, types) -> {
                for (EntityType<?> type : types) {
                    Entity made = type.create(server.overworld(), EntitySpawnReason.LOAD);
                    if (made == null) {
                        throw new NullPointerException(String.format("Failed to register self-implementing entities for API class %s."
                                + " Can not create entity of type %s.", apiClass.getCanonicalName(), BuiltInRegistries.ENTITY_TYPE.getKey(type)));
                    }
                    if (!apiClass.isInstance(made)) {
                        throw new IllegalArgumentException(String.format("Failed to register self-implementing entities."
                                        + " API class %s is not assignable from entity class %s.",
                                apiClass.getCanonicalName(), made.getClass().getCanonicalName()));
                    }
                }
            });
        }
    }

    @Override
    public A find(Entity entity, C context) {
        Objects.requireNonNull(entity, "Entity may not be null.");
        if (!EntitySelector.ENTITY_STILL_ALIVE.test(entity)) {
            return null;
        }
        EntityApiProvider<A, C> provider = providers.get(entity.getType());
        if (provider != null) {
            A found = provider.find(entity, context);
            if (found != null) {
                return found;
            }
        }
        for (EntityApiProvider<A, C> fallback : fallbacks) {
            A found = fallback.find(entity, context);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void registerSelf(EntityType<?>... entityTypes) {
        synchronized (SELVES) {
            SELVES.computeIfAbsent(apiClass, c -> new LinkedHashSet<>()).addAll(Arrays.asList(entityTypes));
        }
        registerForTypes((entity, context) -> (A) entity, entityTypes);
    }

    @Override
    public void registerForTypes(EntityApiProvider<A, C> provider, EntityType<?>... entityTypes) {
        Objects.requireNonNull(provider, "EntityApiProvider may not be null.");
        if (entityTypes.length == 0) {
            throw new IllegalArgumentException("Must register at least one EntityType instance with an EntityApiProvider.");
        }
        for (EntityType<?> type : entityTypes) {
            if (providers.putIfAbsent(type, provider) != null) {
                LOGGER.warn("Encountered duplicate API provider registration for entity type: " + BuiltInRegistries.ENTITY_TYPE.getKey(type));
            }
        }
    }

    @Override
    public void registerFallback(EntityApiProvider<A, C> fallbackProvider) {
        Objects.requireNonNull(fallbackProvider, "EntityApiProvider may not be null.");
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
    public EntityApiProvider<A, C> getProvider(EntityType<?> entityType) {
        return providers.get(entityType);
    }
}
