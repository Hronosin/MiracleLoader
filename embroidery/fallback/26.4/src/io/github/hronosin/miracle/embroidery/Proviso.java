package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;

import java.util.Optional;

/** 26.4: registries are found by a HolderGetter.Provider. */
public interface Proviso {

    boolean met(Object registries);

    default boolean test(HolderGetter.Provider registries) {
        return met(registries);
    }

    static boolean holds(ResourceCondition condition, Object registries) {
        return condition.test((HolderGetter.Provider) registries);
    }

    static <T> Optional<? extends HolderGetter<T>> registry(Object registries, ResourceKey<? extends Registry<T>> key) {
        return ((HolderGetter.Provider) registries).lookup(key);
    }
}
