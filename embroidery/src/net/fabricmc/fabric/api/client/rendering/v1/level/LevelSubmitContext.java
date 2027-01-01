package net.fabricmc.fabric.api.client.rendering.v1.level;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;

/** Miracle Embroidery's stand-in for Fabric API's: what the events told while the level's features are submitted are told. */
public interface LevelSubmitContext extends AbstractLevelRenderContext {

    SubmitNodeCollector submitNodeCollector();

    PoseStack poseStack();
}
