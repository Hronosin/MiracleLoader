package io.github.hronosin.miracle.toolchain;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** 26.4: the update tag takes a HolderGetter.Provider (it was HolderLookup.Provider). */
public class Hallowed extends BlockEntity {

    public Hallowed(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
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
