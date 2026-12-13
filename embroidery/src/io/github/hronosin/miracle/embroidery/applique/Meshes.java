package io.github.hronosin.miracle.embroidery.applique;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Meshes: quads kept, each a copy of what was emitted. */
final class Meshes {
    private Meshes() {
    }

    /** A mesh that doesn't change. */
    record Fixed(List<Quad> quads) implements Mesh {
        @Override
        public int size() {
            return quads.size();
        }

        @Override
        public void forEach(Consumer<? super QuadView> action) {
            quads.forEach(action);
        }

        @Override
        public void outputTo(QuadEmitter emitter) {
            for (Quad q : quads) {
                emitter.copyFrom(q);
                emitter.emit();
            }
        }
    }

    /** A mesh still being made. */
    static final class Growing implements MutableMesh {
        private final List<Quad> quads = new ArrayList<>();
        private final Quad emitter = new Quad(q -> quads.add(((Quad) q).copy()));

        @Override
        public QuadEmitter emitter() {
            return emitter;
        }

        @Override
        public void forEachMutable(Consumer<? super MutableQuadView> action) {
            quads.forEach(action);
        }

        @Override
        public Mesh immutableCopy() {
            List<Quad> copy = new ArrayList<>(quads.size());
            for (Quad q : quads) {
                copy.add(q.copy());
            }
            return new Fixed(List.copyOf(copy));
        }

        @Override
        public void clear() {
            quads.clear();
        }

        @Override
        public int size() {
            return quads.size();
        }

        @Override
        public void forEach(Consumer<? super QuadView> action) {
            quads.forEach(action);
        }

        @Override
        public void outputTo(QuadEmitter out) {
            for (Quad q : quads) {
                out.copyFrom(q);
                out.emit();
            }
        }
    }
}
