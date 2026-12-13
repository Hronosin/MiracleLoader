package net.fabricmc.fabric.api.client.renderer.v1.render;

import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/** Miracle Embroidery's stand-in for Fabric API's: the render type a chunk layer's quads take elsewhere. */
public final class ChunkSectionLayerHelper {
    private ChunkSectionLayerHelper() {
    }

    /** For a moving block (a piston's): its layer's own. */
    public static RenderType getMovingBlockRenderType(ChunkSectionLayer layer) {
        return switch (layer) {
            case SOLID -> RenderTypes.solidMovingBlock();
            case CUTOUT -> RenderTypes.cutoutMovingBlock();
            case TRANSLUCENT -> RenderTypes.translucentMovingBlock();
        };
    }

    /** For a block drawn as an item. */
    public static RenderType getRenderType(boolean translucent) {
        return translucent ? Sheets.translucentBlockItemSheet() : Sheets.cutoutBlockItemSheet();
    }
}
