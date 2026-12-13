package io.github.hronosin.miracle.embroidery.applique;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadTransform;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.ShadeMode;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A quad of Embroidery's renderer: plain arrays, and what's said of it. An emitter when it has
 * somewhere to send what's emitted; a mesh's quads are ones without.
 */
public final class Quad implements QuadEmitter {
    private final float[] pos = new float[12];
    private final float[] uv = new float[8];
    private final float[] normal = new float[12];
    private final int[] color = new int[4];
    private final int[] light = new int[4];
    private int normals;                     // a bit a vertex: has its own normal
    private Direction nominal;
    private Direction cull;
    private Direction shadeOverride;
    private QuadAtlas atlas;
    private ChunkSectionLayer layer;
    private RenderType itemType;
    private RenderType glintType;
    private RenderType glintSpecialType;
    private boolean emissive;
    private boolean animated;
    private TriState ao;
    private ItemStackRenderState.FoilType foil;
    private ShadeMode shade;
    private int tint;
    private int tag;
    /** Not Fabric's: the sprite baked in or brought along, and the game's light emission (0 to 15). */
    TextureAtlasSprite sprite;
    int emission;

    private final Vector3f faceNormal = new Vector3f();
    private Direction lightFace;
    private boolean geometryDirty = true;

    private final Consumer<? super MutableQuadView> output;
    private final List<QuadTransform> transforms = new ArrayList<>();

    /** A quad that's emitted into {@code output}; null: a stored one, which can't be emitted. */
    public Quad(Consumer<? super MutableQuadView> output) {
        this.output = output;
        clear();
    }

    // --- reading ---------------------------------------------------------------------------------

    @Override
    public float x(int vertex) {
        return pos[vertex * 3];
    }

    @Override
    public float y(int vertex) {
        return pos[vertex * 3 + 1];
    }

    @Override
    public float z(int vertex) {
        return pos[vertex * 3 + 2];
    }

    @Override
    public float posByIndex(int vertex, int coordinate) {
        return pos[vertex * 3 + coordinate];
    }

    @Override
    public Vector3f copyPos(int vertex, Vector3f target) {
        return (target == null ? new Vector3f() : target).set(x(vertex), y(vertex), z(vertex));
    }

    @Override
    public int color(int vertex) {
        return color[vertex];
    }

    @Override
    public float u(int vertex) {
        return uv[vertex * 2];
    }

    @Override
    public float v(int vertex) {
        return uv[vertex * 2 + 1];
    }

    @Override
    public Vector2f copyUv(int vertex, Vector2f target) {
        return (target == null ? new Vector2f() : target).set(u(vertex), v(vertex));
    }

    @Override
    public int lightmap(int vertex) {
        return light[vertex];
    }

    @Override
    public boolean hasNormal(int vertex) {
        return (normals & 1 << vertex) != 0;
    }

    @Override
    public float normalX(int vertex) {
        return hasNormal(vertex) ? normal[vertex * 3] : Float.NaN;
    }

    @Override
    public float normalY(int vertex) {
        return hasNormal(vertex) ? normal[vertex * 3 + 1] : Float.NaN;
    }

    @Override
    public float normalZ(int vertex) {
        return hasNormal(vertex) ? normal[vertex * 3 + 2] : Float.NaN;
    }

    @Override
    public Vector3f copyNormal(int vertex, Vector3f target) {
        if (!hasNormal(vertex)) {
            return null;
        }
        return (target == null ? new Vector3f() : target).set(normal[vertex * 3], normal[vertex * 3 + 1], normal[vertex * 3 + 2]);
    }

    private void geometry() {
        if (geometryDirty) {
            Quads.faceNormal(this, faceNormal);
            lightFace = Direction.getApproximateNearest(faceNormal.x(), faceNormal.y(), faceNormal.z());
            geometryDirty = false;
        }
    }

    @Override
    public Vector3fc faceNormal() {
        geometry();
        return faceNormal;
    }

    @Override
    public Direction lightFace() {
        geometry();
        return lightFace;
    }

    @Override
    public Direction nominalFace() {
        return nominal != null ? nominal : lightFace();
    }

    @Override
    public Direction cullFace() {
        return cull;
    }

    @Override
    public QuadAtlas atlas() {
        return atlas;
    }

    @Override
    public ChunkSectionLayer chunkLayer() {
        return layer;
    }

    @Override
    public RenderType itemRenderType() {
        return itemType;
    }

    @Override
    public RenderType itemGlintRenderType() {
        return glintType;
    }

    @Override
    public RenderType itemGlintSpecialRenderType() {
        return glintSpecialType;
    }

    @Override
    public boolean emissive() {
        return emissive;
    }

    @Override
    public Direction shadeDirectionOverride() {
        return shadeOverride;
    }

    @Override
    public TriState ambientOcclusion() {
        return ao;
    }

    @Override
    public ItemStackRenderState.FoilType foilType() {
        return foil;
    }

    @Override
    public ShadeMode shadeMode() {
        return shade;
    }

    @Override
    public boolean animated() {
        return animated;
    }

    @Override
    public int tintIndex() {
        return tint;
    }

    @Override
    public int tag() {
        return tag;
    }

    @Override
    public void buffer(int overlay, VertexConsumer consumer) {
        for (int i = 0; i < 4; i++) {
            Vector3fc n = hasNormal(i) ? new Vector3f(normal[i * 3], normal[i * 3 + 1], normal[i * 3 + 2]) : faceNormal();
            consumer.addVertex(x(i), y(i), z(i), color[i], u(i), v(i), overlay, light[i], n.x(), n.y(), n.z());
        }
    }

    @Override
    public void buffer(int overlay, PoseStack.Pose pose, VertexConsumer consumer) {
        for (int i = 0; i < 4; i++) {
            Vector3fc n = hasNormal(i) ? new Vector3f(normal[i * 3], normal[i * 3 + 1], normal[i * 3 + 2]) : faceNormal();
            consumer.addVertex(pose, x(i), y(i), z(i)).setColor(color[i]).setUv(u(i), v(i)).setOverlay(overlay)
                    .setLight(light[i]).setNormal(pose, n.x(), n.y(), n.z());
        }
    }

    // --- writing -----------------------------------------------------------------------------------

    @Override
    public Quad pos(int vertex, float x, float y, float z) {
        pos[vertex * 3] = x;
        pos[vertex * 3 + 1] = y;
        pos[vertex * 3 + 2] = z;
        geometryDirty = true;
        return this;
    }

    @Override
    public Quad color(int vertex, int color) {
        this.color[vertex] = color;
        return this;
    }

    @Override
    public Quad uv(int vertex, float u, float v) {
        uv[vertex * 2] = u;
        uv[vertex * 2 + 1] = v;
        return this;
    }

    @Override
    public Quad lightmap(int vertex, int lightmap) {
        light[vertex] = lightmap;
        return this;
    }

    @Override
    public Quad normal(int vertex, float x, float y, float z) {
        normal[vertex * 3] = x;
        normal[vertex * 3 + 1] = y;
        normal[vertex * 3 + 2] = z;
        normals |= 1 << vertex;
        return this;
    }

    @Override
    public Quad nominalFace(Direction face) {
        nominal = face;
        return this;
    }

    /** Fabric's way: the face it's culled with is its nominal face too. */
    @Override
    public Quad cullFace(Direction face) {
        cull = face;
        nominal = face;
        return this;
    }

    @Override
    public Quad atlas(QuadAtlas atlas) {
        this.atlas = atlas == null ? QuadAtlas.BLOCK : atlas;
        return this;
    }

    @Override
    public Quad chunkLayer(ChunkSectionLayer layer) {
        this.layer = layer;
        return this;
    }

    @Override
    public Quad itemRenderType(RenderType type) {
        itemType = type;
        return this;
    }

    @Override
    public Quad itemGlintRenderType(RenderType type) {
        glintType = type;
        return this;
    }

    @Override
    public Quad itemGlintSpecialRenderType(RenderType type) {
        glintSpecialType = type;
        return this;
    }

    @Override
    public Quad emissive(boolean emissive) {
        this.emissive = emissive;
        return this;
    }

    @Override
    public Quad shadeDirectionOverride(Direction direction) {
        shadeOverride = direction;
        return this;
    }

    @Override
    public Quad ambientOcclusion(TriState ao) {
        this.ao = ao == null ? TriState.DEFAULT : ao;
        return this;
    }

    @Override
    public Quad foilType(ItemStackRenderState.FoilType foil) {
        this.foil = foil;
        return this;
    }

    @Override
    public Quad shadeMode(ShadeMode mode) {
        shade = mode == null ? ShadeMode.ENHANCED : mode;
        return this;
    }

    @Override
    public Quad animated(boolean animated) {
        this.animated = animated;
        return this;
    }

    @Override
    public Quad tintIndex(int tintIndex) {
        tint = tintIndex;
        return this;
    }

    @Override
    public Quad tag(int tag) {
        this.tag = tag;
        return this;
    }

    @Override
    public Quad copyFrom(QuadView q) {
        if (q instanceof Quad o) {
            System.arraycopy(o.pos, 0, pos, 0, 12);
            System.arraycopy(o.uv, 0, uv, 0, 8);
            System.arraycopy(o.normal, 0, normal, 0, 12);
            System.arraycopy(o.color, 0, color, 0, 4);
            System.arraycopy(o.light, 0, light, 0, 4);
            normals = o.normals;
            sprite = o.sprite;
            emission = o.emission;
        } else {
            normals = 0;
            for (int i = 0; i < 4; i++) {
                pos(i, q.x(i), q.y(i), q.z(i));
                uv(i, q.u(i), q.v(i));
                color(i, q.color(i));
                lightmap(i, q.lightmap(i));
                if (q.hasNormal(i)) {
                    normal(i, q.normalX(i), q.normalY(i), q.normalZ(i));
                }
            }
            sprite = null;
            emission = 0;
        }
        geometryDirty = true;
        cull = q.cullFace();
        nominal = q.nominalFace();
        shadeOverride = q.shadeDirectionOverride();
        atlas(q.atlas());
        layer = q.chunkLayer();
        itemType = q.itemRenderType();
        glintType = q.itemGlintRenderType();
        glintSpecialType = q.itemGlintSpecialRenderType();
        emissive = q.emissive();
        animated = q.animated();
        ambientOcclusion(q.ambientOcclusion());
        foil = q.foilType();
        shadeMode(q.shadeMode());
        tint = q.tintIndex();
        tag = q.tag();
        return this;
    }

    @Override
    public Quad fromBakedQuad(BakedQuad q) {
        clear();
        for (int i = 0; i < 4; i++) {
            Vector3fc p = q.position(i);
            pos(i, p.x(), p.y(), p.z());
            long packed = q.packedUV(i);
            uv(i, UVPair.unpackU(packed), UVPair.unpackV(packed));
        }
        nominal = q.direction();
        BakedQuad.MaterialInfo info = q.materialInfo();
        sprite = info.sprite();
        emission = info.lightEmission();
        emissive = emission >= 15;
        atlas(sprite == null ? QuadAtlas.BLOCK : QuadAtlas.ofLocation(sprite.atlasLocation()));
        animated = sprite != null && sprite.isAnimated();
        layer = info.layer();
        itemType = info.itemRenderType();
        glintType = info.itemGlintRenderType();
        glintSpecialType = info.itemGlintSpecialRenderType();
        tint = info.tintIndex();
        shadeOverride = info.shadeDirectionOverride();
        shade = ShadeMode.VANILLA;
        return this;
    }

    @Override
    public Quad clear() {
        java.util.Arrays.fill(pos, 0);
        java.util.Arrays.fill(uv, 0);
        java.util.Arrays.fill(normal, 0);
        java.util.Arrays.fill(color, -1);
        java.util.Arrays.fill(light, 0);
        normals = 0;
        nominal = null;
        cull = null;
        shadeOverride = null;
        atlas = QuadAtlas.BLOCK;
        layer = null;
        itemType = null;
        glintType = null;
        glintSpecialType = null;
        emissive = false;
        animated = false;
        ao = TriState.DEFAULT;
        foil = null;
        shade = ShadeMode.ENHANCED;
        tint = -1;
        tag = 0;
        sprite = null;
        emission = 0;
        geometryDirty = true;
        return this;
    }

    // --- emitting --------------------------------------------------------------------------------

    @Override
    public void pushTransform(QuadTransform transform) {
        if (transform == null) {
            throw new NullPointerException("a null transform");
        }
        transforms.add(transform);
    }

    @Override
    public void popTransform() {
        transforms.removeLast();
    }

    @Override
    public Quad emit() {
        if (output == null) {
            throw new UnsupportedOperationException("a mesh's quad isn't emitted: its mesh's emitter is");
        }
        for (QuadTransform t : transforms) {
            if (!t.transform(this)) {
                return clear();
            }
        }
        output.accept(this);
        return clear();
    }

    /** A copy that keeps no emitter's place: for a mesh. */
    Quad copy() {
        return new Quad(null).copyFrom(this);
    }
}
