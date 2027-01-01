package net.fabricmc.fabric.api.client.rendering.v1.level;

import net.minecraft.client.renderer.oit.OitStage;

/** Miracle Embroidery's stand-in for Fabric API's: what the translucent stages' events are told. */
public interface LevelTranslucentRenderContext extends LevelRenderPassRenderContext {

    /** The stage of improved transparency being drawn, or null when it's off. */
    OitStage oitStage();
}
