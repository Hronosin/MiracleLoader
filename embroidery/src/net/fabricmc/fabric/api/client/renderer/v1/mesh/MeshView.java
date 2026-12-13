package net.fabricmc.fabric.api.client.renderer.v1.mesh;

import java.util.function.Consumer;

/** Quads, to look at or to emit again. */
public interface MeshView {
    int size();

    /** Each quad, in order; a view only while the call lasts. */
    void forEach(Consumer<? super QuadView> action);

    /** Each quad emitted again, through {@code emitter} (and its transforms). */
    void outputTo(QuadEmitter emitter);
}
