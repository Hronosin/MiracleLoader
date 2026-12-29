package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Registry;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;

import java.util.Optional;

/** One of {@link Provisos}' conditions: all that depends on how this version of the game finds registries is here (26.4 has a fallback). */
public interface Proviso extends ResourceCondition {

    /** Whether it holds, {@code registries} being whatever this version finds registries with, or null. */
    boolean met(Object registries);

    @Override
    default boolean test(RegistryOps.RegistryInfoLookup registries) {
        return met(registries);
    }

    /** Asks any condition, a mod's own too. */
    static boolean holds(ResourceCondition condition, Object registries) {
        return condition.test((RegistryOps.RegistryInfoLookup) registries);
    }

    static <T> Optional<? extends HolderGetter<T>> registry(Object registries, ResourceKey<? extends Registry<T>> key) {
        return ((RegistryOps.RegistryInfoLookup) registries).lookup(key);
    }
}
