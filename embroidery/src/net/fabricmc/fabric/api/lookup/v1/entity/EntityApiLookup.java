package net.fabricmc.fabric.api.lookup.v1.entity;

import io.github.hronosin.miracle.embroidery.bobbin.EntityLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import java.util.function.BiFunction;

/**
 * Miracle Embroidery's stand-in for Fabric API's: an API of type {@code A} found on a living
 * entity, given a context {@code C}: the provider of its type, then the fallbacks.
 */
public interface EntityApiLookup<A, C> {

    static <A, C> EntityApiLookup<A, C> get(Identifier lookupId, Class<A> apiClass, Class<C> contextClass) {
        return EntityLookup.get(lookupId, apiClass, contextClass);
    }

    A find(Entity entity, C context);

    /** The entities of these types are the API themselves: checked once a server has started. */
    void registerSelf(EntityType<?>... entityTypes);

    @SuppressWarnings("unchecked")
    default <T extends Entity> void registerForType(BiFunction<T, C, A> provider, EntityType<T> entityType) {
        registerForTypes((entity, context) -> provider.apply((T) entity, context), entityType);
    }

    void registerForTypes(EntityApiProvider<A, C> provider, EntityType<?>... entityTypes);

    void registerFallback(EntityApiProvider<A, C> fallbackProvider);

    Identifier getId();

    Class<A> apiClass();

    Class<C> contextClass();

    EntityApiProvider<A, C> getProvider(EntityType<?> entityType);

    @FunctionalInterface
    interface EntityApiProvider<A, C> {
        A find(Entity entity, C context);
    }
}
