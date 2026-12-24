package net.fabricmc.fabric.api.client.renderer.v1.model;

import io.github.hronosin.miracle.embroidery.applique.Quads;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.Direction;

import java.util.function.Predicate;

/** Fabric API's face of a model's part ({@code BlockStateModelPart}, which Embroidery makes extend it). */
public interface FabricBlockStateModelPart {

    /** The part's quads into {@code emitter}: each face's, unless {@code cullTest} hides it, then the unculled. */
    default void emitQuads(QuadEmitter emitter, Predicate<Direction> cullTest) {
        Quads.emitPart((BlockStateModelPart) this, emitter, cullTest);
    }
}
