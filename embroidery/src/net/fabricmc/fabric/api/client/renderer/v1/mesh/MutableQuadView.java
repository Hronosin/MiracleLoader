package net.fabricmc.fabric.api.client.renderer.v1.mesh;
import io.github.hronosin.miracle.embroidery.applique.Quads;
import net.fabricmc.fabric.api.client.renderer.v1.render.ExtraLightCoordsUtil;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import org.joml.Vector2f;
import org.joml.Vector2fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
/**
 * Miracle Embroidery's stand-in for Fabric API's: a quad, written. Each setter returns the quad, to
 * chain; positions are a block's (0 to 1), colors ARGB, texture coordinates the atlas's (or 0 to 1
 * until a material is baked in).
 */
@SuppressWarnings("unused")
public interface MutableQuadView extends QuadView {
    int BAKE_ROTATE_NONE = 0;
    int BAKE_ROTATE_90 = 1;
    int BAKE_ROTATE_180 = 2;
    int BAKE_ROTATE_270 = 3;
    int BAKE_LOCK_UV = 4;
    int BAKE_FLIP_U = 8;
    int BAKE_FLIP_V = 16;
    int BAKE_NORMALIZED = 32;
    float CULL_FACE_EPSILON = 1.0E-5f;

    MutableQuadView pos(int vertex, float x, float y, float z);

    default MutableQuadView pos(int vertex, Vector3f pos) {
        return pos(vertex, pos.x(), pos.y(), pos.z());
    }

    default MutableQuadView pos(int vertex, Vector3fc pos) {
        return pos(vertex, pos.x(), pos.y(), pos.z());
    }

    default MutableQuadView translate(float x, float y, float z) {
        for (int i = 0; i < 4; i++) {
            pos(i, x(i) + x, y(i) + y, z(i) + z);
        }
        return this;
    }

    MutableQuadView color(int vertex, int color);

    default MutableQuadView color(int c0, int c1, int c2, int c3) {
        color(0, c0);
        color(1, c1);
        color(2, c2);
        return color(3, c3);
    }

    default MutableQuadView multiplyColor(int color) {
        for (int i = 0; i < 4; i++) {
            color(i, Quads.multiply(color(i), color));
        }
        return this;
    }

    MutableQuadView uv(int vertex, float u, float v);

    default MutableQuadView uv(int vertex, Vector2f uv) {
        return uv(vertex, uv.x(), uv.y());
    }

    default MutableQuadView uv(int vertex, Vector2fc uv) {
        return uv(vertex, uv.x(), uv.y());
    }

    default MutableQuadView uvUnitSquare() {
        uv(0, 0, 0);
        uv(1, 0, 1);
        uv(2, 1, 1);
        return uv(3, 1, 0);
    }

    default MutableQuadView materialBake(Material.Baked material, int bakeFlags) {
        Quads.bake(this, material.sprite(), bakeFlags);
        return postMaterialBake(material);
    }

    default MutableQuadView postMaterialBake(Material.Baked material) {
        Quads.postBake(this, material);
        return this;
    }

    MutableQuadView lightmap(int vertex, int lightmap);

    default MutableQuadView lightmap(int l0, int l1, int l2, int l3) {
        lightmap(0, l0);
        lightmap(1, l1);
        lightmap(2, l2);
        return lightmap(3, l3);
    }

    default MutableQuadView minLightmap(int lightmap) {
        for (int i = 0; i < 4; i++) {
            lightmap(i, ExtraLightCoordsUtil.smoothMax(lightmap(i), lightmap));
        }
        return this;
    }

    MutableQuadView normal(int vertex, float x, float y, float z);

    default MutableQuadView normal(int vertex, Vector3f normal) {
        return normal(vertex, normal.x(), normal.y(), normal.z());
    }

    default MutableQuadView normal(int vertex, Vector3fc normal) {
        return normal(vertex, normal.x(), normal.y(), normal.z());
    }

    MutableQuadView nominalFace(Direction face);

    MutableQuadView cullFace(Direction face);

    MutableQuadView atlas(QuadAtlas atlas);

    MutableQuadView chunkLayer(ChunkSectionLayer layer);

    MutableQuadView itemRenderType(RenderType type);

    MutableQuadView itemGlintRenderType(RenderType type);

    MutableQuadView itemGlintSpecialRenderType(RenderType type);

    MutableQuadView emissive(boolean emissive);

    MutableQuadView shadeDirectionOverride(Direction direction);

    MutableQuadView ambientOcclusion(TriState ao);

    MutableQuadView foilType(ItemStackRenderState.FoilType foil);

    MutableQuadView shadeMode(ShadeMode mode);

    MutableQuadView animated(boolean animated);

    MutableQuadView tintIndex(int tintIndex);

    MutableQuadView tag(int tag);

    MutableQuadView copyFrom(QuadView quad);

    MutableQuadView fromBakedQuad(BakedQuad quad);

    MutableQuadView clear();

    default MutableQuadView square(Direction nominalFace, float left, float bottom, float right, float top, float depth) {
        Quads.square(this, nominalFace, left, bottom, right, top, depth);
        return this;
    }
}
