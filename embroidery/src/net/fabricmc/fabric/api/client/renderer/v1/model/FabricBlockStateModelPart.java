package net.fabricmc.fabric.api.client.renderer.v1.model;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;

import java.util.function.Predicate;

/** Fabric API's face of a model's part ({@code BlockStateModelPart}, which Embroidery makes extend it). */
public interface FabricBlockStateModelPart {

    /** The part's quads into {@code emitter}: each face's, unless {@code cullTest} hides it, then the unculled. */
    default void emitQuads(QuadEmitter emitter, Predicate<Direction> cullTest) {
        emit((BlockStateModelPart) this, emitter, cullTest);
    }

    /** What a part of the game's emits: its quads as they are, by the face they're culled with. */
    static void emit(BlockStateModelPart part, QuadEmitter emitter, Predicate<Direction> cullTest) {
        if (part instanceof SimpleModelWrapper wrapper && wrapper.quads() instanceof MeshQuadCollection meshed) {
            // a mesh's part: its own quads, not the game's copies of them
            emitter.pushTransform(q -> q.cullFace() == null || !cullTest.test(q.cullFace()));
            meshed.getMesh().outputTo(emitter);
            emitter.popTransform();
            return;
        }
        TriState ao = part.useAmbientOcclusion() ? TriState.DEFAULT : TriState.FALSE;
        for (int i = 0; i <= 6; i++) {
            Direction face = ModelHelper.faceFromIndex(i);
            if (face != null && cullTest.test(face)) {
                continue;
            }
            for (BakedQuad quad : part.getQuads(face)) {
                emitter.fromBakedQuad(quad);
                emitter.cullFace(face);
                emitter.ambientOcclusion(ao);
                emitter.emit();
            }
        }
    }
}
