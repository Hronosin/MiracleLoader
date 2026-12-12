package net.fabricmc.fabric.api.client.renderer.v1.model;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Fabric API's face of every block model ({@code BlockStateModel}, which Embroidery makes extend
 * it): the model asked about a block in its place. Vanilla's models don't care where the block is,
 * so each answer is the model's own. Fabric's renderer half ({@code emitQuads}) isn't stitched yet.
 */
public interface FabricBlockStateModel {

    /** Whatever the geometry depends on, for caching; null: nothing beyond the block state. */
    default Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return null;
    }

    /** The texture particles take, for the block here. */
    default Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return ((BlockStateModel) this).particleMaterial();
    }

    /** The model's material flags, for the block here. */
    default int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return ((BlockStateModel) this).materialFlags();
    }

    default boolean hasMaterialFlag(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, int flag) {
        return (materialFlags(level, pos, state, random) & flag) != 0;
    }
}
