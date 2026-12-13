package net.fabricmc.fabric.api.client.model.loading.v1.wrapper;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.model.FabricBlockStateModel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.function.Predicate;

/** Miracle Embroidery's stand-in for Fabric API's: a block model that hands everything to the one it wraps. */
public abstract class WrapperBlockStateModel implements BlockStateModel {
    protected BlockStateModel wrapped;

    protected WrapperBlockStateModel() {
    }

    protected WrapperBlockStateModel(BlockStateModel wrapped) {
        this.wrapped = wrapped;
    }

    private FabricBlockStateModel fabric() {
        return (FabricBlockStateModel) (Object) wrapped;
    }

    @Override
    public void collectParts(RandomSource random, List<BlockStateModelPart> parts) {
        wrapped.collectParts(random, parts);
    }

    @Override
    public Material.Baked particleMaterial() {
        return wrapped.particleMaterial();
    }

    @Override
    public int materialFlags() {
        return wrapped.materialFlags();
    }

    @Override
    public boolean hasMaterialFlag(int flag) {
        return wrapped.hasMaterialFlag(flag);
    }

    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
                          Predicate<Direction> cullTest) {
        fabric().emitQuads(emitter, level, pos, state, random, cullTest);
    }

    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return fabric().createGeometryKey(level, pos, state, random);
    }

    public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return fabric().particleMaterial(level, pos, state);
    }

    public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return fabric().materialFlags(level, pos, state, random);
    }

    public boolean hasMaterialFlag(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, int flag) {
        return fabric().hasMaterialFlag(level, pos, state, random, flag);
    }
}
