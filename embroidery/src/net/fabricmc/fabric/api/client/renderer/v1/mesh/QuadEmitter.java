package net.fabricmc.fabric.api.client.renderer.v1.mesh;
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
 * Miracle Embroidery's stand-in for Fabric API's: a quad being made, then {@link #emit}ted, after
 * which it's clear for the next. Transforms pushed on it change each quad as it's emitted.
 */
@SuppressWarnings("unused")
public interface QuadEmitter extends MutableQuadView {

    @Override
    QuadEmitter pos(int vertex, float x, float y, float z);

    @Override
    default QuadEmitter pos(int vertex, Vector3f pos) {
        MutableQuadView.super.pos(vertex, pos);
        return this;
    }

    @Override
    default QuadEmitter pos(int vertex, Vector3fc pos) {
        MutableQuadView.super.pos(vertex, pos);
        return this;
    }

    @Override
    default QuadEmitter translate(float x, float y, float z) {
        MutableQuadView.super.translate(x, y, z);
        return this;
    }

    @Override
    QuadEmitter color(int vertex, int color);

    @Override
    default QuadEmitter color(int c0, int c1, int c2, int c3) {
        MutableQuadView.super.color(c0, c1, c2, c3);
        return this;
    }

    @Override
    default QuadEmitter multiplyColor(int color) {
        MutableQuadView.super.multiplyColor(color);
        return this;
    }

    @Override
    QuadEmitter uv(int vertex, float u, float v);

    @Override
    default QuadEmitter uv(int vertex, Vector2f uv) {
        MutableQuadView.super.uv(vertex, uv);
        return this;
    }

    @Override
    default QuadEmitter uv(int vertex, Vector2fc uv) {
        MutableQuadView.super.uv(vertex, uv);
        return this;
    }

    @Override
    default QuadEmitter materialBake(Material.Baked material, int bakeFlags) {
        MutableQuadView.super.materialBake(material, bakeFlags);
        return this;
    }

    @Override
    default QuadEmitter postMaterialBake(Material.Baked material) {
        MutableQuadView.super.postMaterialBake(material);
        return this;
    }

    @Override
    QuadEmitter lightmap(int vertex, int lightmap);

    @Override
    default QuadEmitter lightmap(int l0, int l1, int l2, int l3) {
        MutableQuadView.super.lightmap(l0, l1, l2, l3);
        return this;
    }

    @Override
    default QuadEmitter minLightmap(int lightmap) {
        MutableQuadView.super.minLightmap(lightmap);
        return this;
    }

    @Override
    QuadEmitter normal(int vertex, float x, float y, float z);

    @Override
    default QuadEmitter normal(int vertex, Vector3f normal) {
        MutableQuadView.super.normal(vertex, normal);
        return this;
    }

    @Override
    default QuadEmitter normal(int vertex, Vector3fc normal) {
        MutableQuadView.super.normal(vertex, normal);
        return this;
    }

    @Override
    QuadEmitter nominalFace(Direction face);

    @Override
    QuadEmitter cullFace(Direction face);

    @Override
    QuadEmitter atlas(QuadAtlas atlas);

    @Override
    QuadEmitter chunkLayer(ChunkSectionLayer layer);

    @Override
    QuadEmitter itemRenderType(RenderType type);

    @Override
    QuadEmitter itemGlintRenderType(RenderType type);

    @Override
    QuadEmitter itemGlintSpecialRenderType(RenderType type);

    @Override
    QuadEmitter emissive(boolean emissive);

    @Override
    QuadEmitter shadeDirectionOverride(Direction direction);

    @Override
    QuadEmitter ambientOcclusion(TriState ao);

    @Override
    QuadEmitter foilType(ItemStackRenderState.FoilType foil);

    @Override
    QuadEmitter shadeMode(ShadeMode mode);

    @Override
    QuadEmitter animated(boolean animated);

    @Override
    QuadEmitter tintIndex(int tintIndex);

    @Override
    QuadEmitter tag(int tag);

    @Override
    QuadEmitter copyFrom(QuadView quad);

    @Override
    QuadEmitter fromBakedQuad(BakedQuad quad);

    @Override
    QuadEmitter clear();

    @Override
    default QuadEmitter square(Direction nominalFace, float left, float bottom, float right, float top, float depth) {
        MutableQuadView.super.square(nominalFace, left, bottom, right, top, depth);
        return this;
    }

    /** Adds a transform: each quad emitted from now on goes through it (and the ones pushed before). */
    void pushTransform(QuadTransform transform);

    /** Takes back the transform pushed last. */
    void popTransform();

    /** Sends the quad on (through the transforms), then clears it for the next. */
    QuadEmitter emit();
}
