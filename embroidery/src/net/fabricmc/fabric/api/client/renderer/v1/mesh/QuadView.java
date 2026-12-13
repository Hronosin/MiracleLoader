package net.fabricmc.fabric.api.client.renderer.v1.mesh;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.hronosin.miracle.embroidery.applique.Quads;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a quad, read. Four vertices (position, color as
 * ARGB, texture coordinates, light, maybe a normal) and what's said of the whole quad.
 */
public interface QuadView {
    float x(int vertex);

    float y(int vertex);

    float z(int vertex);

    /** The vertex's coordinate: 0 x, 1 y, 2 z. */
    float posByIndex(int vertex, int coordinate);

    Vector3f copyPos(int vertex, Vector3f target);

    int color(int vertex);

    float u(int vertex);

    float v(int vertex);

    Vector2f copyUv(int vertex, Vector2f target);

    int lightmap(int vertex);

    boolean hasNormal(int vertex);

    float normalX(int vertex);

    float normalY(int vertex);

    float normalZ(int vertex);

    /** The vertex's normal, or null without one. */
    Vector3f copyNormal(int vertex, Vector3f target);

    /** The normal of the quad's plane, worked out from its positions. */
    Vector3fc faceNormal();

    /** The face the quad is lit as: the one its plane faces most. */
    Direction lightFace();

    Direction nominalFace();

    Direction cullFace();

    QuadAtlas atlas();

    ChunkSectionLayer chunkLayer();

    RenderType itemRenderType();

    RenderType itemGlintRenderType();

    RenderType itemGlintSpecialRenderType();

    boolean emissive();

    Direction shadeDirectionOverride();

    TriState ambientOcclusion();

    ItemStackRenderState.FoilType foilType();

    ShadeMode shadeMode();

    boolean animated();

    int tintIndex();

    int tag();

    /** The quad as the game's own, its texture {@code sprite}. */
    default BakedQuad toBakedQuad(TextureAtlasSprite sprite) {
        return Quads.toBaked(this, sprite);
    }

    /** Each vertex into {@code consumer}, as it is. */
    void buffer(int overlay, VertexConsumer consumer);

    /** Each vertex into {@code consumer}, through {@code pose}. */
    void buffer(int overlay, PoseStack.Pose pose, VertexConsumer consumer);
}
