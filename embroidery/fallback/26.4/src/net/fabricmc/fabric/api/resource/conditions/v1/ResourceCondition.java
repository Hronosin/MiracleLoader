package net.fabricmc.fabric.api.resource.conditions.v1;

import net.minecraft.core.HolderGetter;

/** 26.4: registries are found by a HolderGetter.Provider. */
public interface ResourceCondition {

    boolean test(HolderGetter.Provider registryInfo);
}
