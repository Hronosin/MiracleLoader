package net.fabricmc.fabric.api.client.renderer.v1.model;

import com.mojang.blaze3d.platform.Transparency;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;

import java.util.Arrays;

/** Miracle Embroidery's stand-in for Fabric API's: faces as indexes, and what a quad's material comes to. */
public final class ModelHelper {
    /** The index of no face (null): after the six. */
    public static final int NULL_FACE_ID = 6;

    private static final Direction[] FACES = Arrays.copyOf(Direction.values(), 7);

    private ModelHelper() {
    }

    public static int toFaceIndex(Direction face) {
        return face == null ? NULL_FACE_ID : face.get3DDataValue();
    }

    public static Direction faceFromIndex(int index) {
        return FACES[index];
    }

    /** What of {@code sprite} the quad's texture coordinates cover is see-through. */
    public static Transparency computeTransparency(TextureAtlasSprite sprite, QuadView quad) {
        float u0 = Float.MAX_VALUE;
        float v0 = Float.MAX_VALUE;
        float u1 = -Float.MAX_VALUE;
        float v1 = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            u0 = Math.min(u0, quad.u(i));
            v0 = Math.min(v0, quad.v(i));
            u1 = Math.max(u1, quad.u(i));
            v1 = Math.max(v1, quad.v(i));
        }
        float w = sprite.getU1() - sprite.getU0();
        float h = sprite.getV1() - sprite.getV0();
        // within the sprite (coordinates a little past its edges are the edges)
        return sprite.contents().computeTransparency(Math.clamp((u0 - sprite.getU0()) / w, 0f, 1f),
                Math.clamp((v0 - sprite.getV0()) / h, 0f, 1f), Math.clamp((u1 - sprite.getU0()) / w, 0f, 1f),
                Math.clamp((v1 - sprite.getV0()) / h, 0f, 1f));
    }

    /** The game's material flags for the quad: translucent, animated (or with foil). */
    public static int computeMaterialFlags(QuadView quad) {
        int flags = 0;
        if (quad.chunkLayer() != null && quad.chunkLayer().translucent()) {
            flags |= BakedQuad.FLAG_TRANSLUCENT;
        }
        if (quad.animated() || quad.foilType() != null && quad.foilType() != ItemStackRenderState.FoilType.NONE) {
            flags |= BakedQuad.FLAG_ANIMATED;
        }
        return flags;
    }
}
