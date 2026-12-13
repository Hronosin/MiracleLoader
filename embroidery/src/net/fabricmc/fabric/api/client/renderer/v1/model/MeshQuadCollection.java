package net.fabricmc.fabric.api.client.renderer.v1.model;

import io.github.hronosin.miracle.embroidery.applique.Quads;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a mesh as a model part's quads. Embroidery's
 * renderer emits the mesh itself; the game, asking for quads, gets the mesh's as its own, made
 * the first time it asks (by the face each is culled with, and the rest).
 */
public final class MeshQuadCollection extends QuadCollection {
    private final Mesh mesh;
    private volatile Baked baked;

    private record Baked(List<BakedQuad> all, List<BakedQuad> unculled, Map<Direction, List<BakedQuad>> culled, int flags) {
    }

    public MeshQuadCollection(Mesh mesh) {
        super(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        this.mesh = mesh;
    }

    public Mesh getMesh() {
        return mesh;
    }

    private Baked baked() {
        Baked b = baked;
        if (b == null) {
            List<BakedQuad> all = new ArrayList<>();
            List<BakedQuad> unculled = new ArrayList<>();
            Map<Direction, List<BakedQuad>> culled = new EnumMap<>(Direction.class);
            int[] flags = {0};
            mesh.forEach(q -> {
                BakedQuad quad = q.toBakedQuad(Quads.sprite(q));
                all.add(quad);
                (q.cullFace() == null ? unculled : culled.computeIfAbsent(q.cullFace(), d -> new ArrayList<>())).add(quad);
                flags[0] |= ModelHelper.computeMaterialFlags(q);
            });
            b = baked = new Baked(List.copyOf(all), List.copyOf(unculled), culled, flags[0]);
        }
        return b;
    }

    @Override
    public List<BakedQuad> getQuads(Direction face) {
        Baked b = baked();
        return face == null ? b.unculled() : b.culled().getOrDefault(face, List.of());
    }

    @Override
    public List<BakedQuad> getAll() {
        return baked().all();
    }

    @Override
    public int materialFlags() {
        return baked().flags();
    }
}
