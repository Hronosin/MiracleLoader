package net.fabricmc.fabric.api.client.rendering.v1.level;

import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;

/** Miracle Embroidery's stand-in for Fabric API's: what the events around the main render pass are told. */
public interface LevelTerrainRenderContext extends AbstractLevelRenderContext {

    /** The chunk sections drawn this frame. */
    ChunkSectionsToRender sectionsToRender();
}
