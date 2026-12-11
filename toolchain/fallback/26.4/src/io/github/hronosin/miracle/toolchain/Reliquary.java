package io.github.hronosin.miracle.toolchain;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;

/** 26.4: the update tag takes a HolderGetter.Provider (it was HolderLookup.Provider). */
public abstract class Reliquary extends BaseContainerBlockEntity {

    private Reliquary() {
        super(null, null, null);
    }

    @Override
    public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    /** The 26.3 one, which nothing in 26.4 calls: a HolderLookup.Provider is a HolderGetter.Provider now. */
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return getUpdateTag((HolderGetter.Provider) registries);
    }
}
