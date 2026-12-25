package net.fabricmc.fabric.api.client.rendering.v1;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a block's tints worked out where it stands,
 * all at once (the game's tint sources each give one), registered with {@link BlockColorRegistry}.
 */
public interface BlockTintsFactory {

    /** Adds the block's tints at {@code pos} to {@code tints}, one per tint index, in order. */
    void collect(BlockState state, BlockAndTintGetter level, BlockPos pos, IntList tints);
}
