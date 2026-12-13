package net.fabricmc.fabric.api.client.renderer.v1.mesh;

import java.util.function.Consumer;

/** Quads still being made: emitted into it, changed in place, copied out as a {@link Mesh}. */
public interface MutableMesh extends MeshView {
    QuadEmitter emitter();

    void forEachMutable(Consumer<? super MutableQuadView> action);

    Mesh immutableCopy();

    void clear();
}
