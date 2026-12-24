package io.github.hronosin.miracle.embroidery.applique;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import net.fabricmc.fabric.api.client.renderer.v1.model.MeshQuadCollection;
import net.fabricmc.fabric.api.client.renderer.v1.model.ModelHelper;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import org.joml.Vector3f;

import java.util.function.Predicate;

/** What Fabric's quads do that isn't one field: geometry, baking a sprite in, becoming the game's own. */
public final class Quads {
    private Quads() {
    }

    public static int multiply(int a, int b) {
        return ARGB.multiply(a, b);
    }

    /** The normal of the quad's plane: across its diagonals. */
    static void faceNormal(QuadView q, Vector3f out) {
        float dx0 = q.x(2) - q.x(0);
        float dy0 = q.y(2) - q.y(0);
        float dz0 = q.z(2) - q.z(0);
        float dx1 = q.x(3) - q.x(1);
        float dy1 = q.y(3) - q.y(1);
        float dz1 = q.z(3) - q.z(1);
        out.set(dy0 * dz1 - dz0 * dy1, dz0 * dx1 - dx0 * dz1, dx0 * dy1 - dy0 * dx1);
        if (out.lengthSquared() > 0) {
            out.normalize();
        }
    }

    /**
     * A square on a face of the block, as Fabric lays it out: {@code depth} in from the face,
     * the face's own up and left; the corners in the game's own order.
     */
    public static void square(MutableQuadView q, Direction face, float left, float bottom, float right, float top, float depth) {
        if (Math.abs(depth) < MutableQuadView.CULL_FACE_EPSILON) {
            q.cullFace(face);
            depth = 0;
        } else {
            q.cullFace(null);
        }
        q.nominalFace(face);
        switch (face) {
            case UP -> {
                depth = 1 - depth;
                top = 1 - top;
                bottom = 1 - bottom;
                q.pos(0, left, depth, top);
                q.pos(1, left, depth, bottom);
                q.pos(2, right, depth, bottom);
                q.pos(3, right, depth, top);
            }
            case DOWN -> {
                q.pos(0, left, depth, top);
                q.pos(1, left, depth, bottom);
                q.pos(2, right, depth, bottom);
                q.pos(3, right, depth, top);
            }
            case EAST -> {
                depth = 1 - depth;
                left = 1 - left;
                right = 1 - right;
                q.pos(0, depth, top, left);
                q.pos(1, depth, bottom, left);
                q.pos(2, depth, bottom, right);
                q.pos(3, depth, top, right);
            }
            case WEST -> {
                q.pos(0, depth, top, left);
                q.pos(1, depth, bottom, left);
                q.pos(2, depth, bottom, right);
                q.pos(3, depth, top, right);
            }
            case SOUTH -> {
                depth = 1 - depth;
                left = 1 - left;
                right = 1 - right;
                q.pos(0, 1 - left, top, depth);
                q.pos(1, 1 - left, bottom, depth);
                q.pos(2, 1 - right, bottom, depth);
                q.pos(3, 1 - right, top, depth);
            }
            case NORTH -> {
                q.pos(0, 1 - left, top, depth);
                q.pos(1, 1 - left, bottom, depth);
                q.pos(2, 1 - right, bottom, depth);
                q.pos(3, 1 - right, top, depth);
            }
        }
    }

    /**
     * The sprite's texture coordinates into the quad's: its coordinates so far are 0 to 16 (or 0 to
     * 1 with {@code BAKE_NORMALIZED}), or worked out from its positions ({@code BAKE_LOCK_UV}),
     * turned and flipped as the flags say, then put in the sprite's place in its atlas.
     */
    public static void bake(MutableQuadView q, TextureAtlasSprite sprite, int flags) {
        if ((flags & MutableQuadView.BAKE_LOCK_UV) != 0) {
            Direction face = q.nominalFace();
            for (int i = 0; i < 4; i++) {
                float x = q.x(i);
                float y = q.y(i);
                float z = q.z(i);
                switch (face) {
                    case DOWN -> q.uv(i, x, 1 - z);
                    case UP -> q.uv(i, x, z);
                    case NORTH -> q.uv(i, 1 - x, 1 - y);
                    case SOUTH -> q.uv(i, x, 1 - y);
                    case EAST -> q.uv(i, 1 - z, 1 - y);
                    case WEST -> q.uv(i, z, 1 - y);
                }
            }
        } else if ((flags & MutableQuadView.BAKE_NORMALIZED) == 0) {
            for (int i = 0; i < 4; i++) {
                q.uv(i, q.u(i) / 16f, q.v(i) / 16f);
            }
        }
        int turns = flags & 3;
        for (int i = 0; i < 4; i++) {
            float u = q.u(i);
            float v = q.v(i);
            switch (turns) {
                case 1 -> q.uv(i, v, 1 - u);
                case 2 -> q.uv(i, 1 - u, 1 - v);
                case 3 -> q.uv(i, 1 - v, u);
                default -> {
                }
            }
            if ((flags & MutableQuadView.BAKE_FLIP_U) != 0) {
                q.uv(i, 1 - q.u(i), q.v(i));
            }
            if ((flags & MutableQuadView.BAKE_FLIP_V) != 0) {
                q.uv(i, q.u(i), 1 - q.v(i));
            }
            q.uv(i, sprite.getU(q.u(i)), sprite.getV(q.v(i)));
        }
    }

    /** What a baked-in material says of the quad: its atlas, whether animated, its layer and the items' render types (as the game's). */
    public static void postBake(MutableQuadView q, Material.Baked material) {
        TextureAtlasSprite sprite = material.sprite();
        if (q instanceof Quad own) {
            own.sprite = sprite;
        }
        QuadAtlas atlas = QuadAtlas.ofLocation(sprite.atlasLocation());
        q.atlas(atlas == null ? QuadAtlas.BLOCK : atlas);
        q.animated(sprite.isAnimated());
        BakedQuad.MaterialInfo info = BakedQuad.MaterialInfo.of(material, ModelHelper.computeTransparency(sprite, q),
                q.tintIndex(), q.shadeDirectionOverride(), 0);
        q.chunkLayer(info.layer());
        q.itemRenderType(info.itemRenderType());
        q.itemGlintRenderType(info.itemGlintRenderType());
        q.itemGlintSpecialRenderType(info.itemGlintSpecialRenderType());
    }

    /**
     * The quad as the game's own: lit as the face it faces, its layer and the items' render types
     * its own or what its sprite's transparency makes them, glowing fully when emissive. Not kept:
     * a color or light of each vertex, normals (the game works them out).
     */
    public static BakedQuad toBaked(QuadView q, TextureAtlasSprite sprite) {
        int emission = q.emissive() ? 15 : q instanceof Quad own ? own.emission : 0;
        BakedQuad.MaterialInfo base = BakedQuad.MaterialInfo.of(new Material.Baked(sprite, false),
                ModelHelper.computeTransparency(sprite, q), q.tintIndex(), q.shadeDirectionOverride(), emission);
        BakedQuad.MaterialInfo info = new BakedQuad.MaterialInfo(sprite,
                q.chunkLayer() != null ? q.chunkLayer() : base.layer(),
                q.itemRenderType() != null ? q.itemRenderType() : base.itemRenderType(),
                q.itemGlintRenderType() != null ? q.itemGlintRenderType() : base.itemGlintRenderType(),
                q.itemGlintSpecialRenderType() != null ? q.itemGlintSpecialRenderType() : base.itemGlintSpecialRenderType(),
                q.tintIndex(), q.shadeDirectionOverride(), emission);
        return new BakedQuad(q.copyPos(0, null), q.copyPos(1, null), q.copyPos(2, null), q.copyPos(3, null),
                UVPair.pack(q.u(0), q.v(0)), UVPair.pack(q.u(1), q.v(1)), UVPair.pack(q.u(2), q.v(2)), UVPair.pack(q.u(3), q.v(3)),
                q.lightFace(), info);
    }

    /** Whether the middle of the quad's texture coordinates is in the sprite. */
    private static boolean within(TextureAtlasSprite sprite, QuadView q) {
        float u = (q.u(0) + q.u(1) + q.u(2) + q.u(3)) / 4;
        float v = (q.v(0) + q.v(1) + q.v(2) + q.v(3)) / 4;
        return u >= sprite.getU0() && u <= sprite.getU1() && v >= sprite.getV0() && v <= sprite.getV1();
    }

    /** The sprite a quad's texture is: its own when it came with one, else what its atlas has there. */
    public static TextureAtlasSprite sprite(QuadView q) {
        if (q instanceof Quad own && own.sprite != null && within(own.sprite, q)) {
            return own.sprite;         // the one it came with, as long as its coordinates are still in it
        }
        return Sprites.finder(q.atlas() == null ? QuadAtlas.BLOCK : q.atlas()).find(q);
    }

    /** What a part of the game's emits: its quads as they are, by the face they're culled with. */
    public static void emitPart(BlockStateModelPart part, QuadEmitter emitter, Predicate<Direction> cullTest) {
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
