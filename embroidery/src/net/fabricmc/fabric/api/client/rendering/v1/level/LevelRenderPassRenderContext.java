package net.fabricmc.fabric.api.client.rendering.v1.level;

import com.mojang.renderpearl.api.commands.RenderPass;

/** Miracle Embroidery's stand-in for Fabric API's: what the events inside a render pass are told. */
public interface LevelRenderPassRenderContext extends LevelTerrainRenderContext {

    /** The render pass being drawn in. */
    RenderPass renderPass();
}
