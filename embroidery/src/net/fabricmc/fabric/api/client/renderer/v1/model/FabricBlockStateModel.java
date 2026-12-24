package net.fabricmc.fabric.api.client.renderer.v1.model;

import io.github.hronosin.miracle.embroidery.applique.Quads;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Fabric API's face of every block model ({@code BlockStateModel}, which Embroidery makes extend
 * it): the model asked about a block in its place. Vanilla's models don't care where the block is,
 * so each answer is the model's own; their quads are their parts' ({@code emitQuads}). A mod's model
 * that emits its own is drawn by Embroidery's renderer (Applique) through the game's.
 */
public interface FabricBlockStateModel {

    /**
     * The model's quads for the block here, into {@code emitter}; a face {@code cullTest} says is
     * hidden (true) gets none of its quads. Vanilla's: each of its parts' ({@code collectParts}).
     */
    default void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
                           Predicate<Direction> cullTest) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        ((BlockStateModel) this).collectParts(random, parts);
        for (BlockStateModelPart part : parts) {
            if ((Object) part instanceof FabricBlockStateModelPart fabric) {
                fabric.emitQuads(emitter, cullTest);
            } else {
                Quads.emitPart(part, emitter, cullTest);
            }
        }
    }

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
