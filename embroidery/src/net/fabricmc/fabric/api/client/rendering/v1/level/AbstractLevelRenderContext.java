package net.fabricmc.fabric.api.client.rendering.v1.level;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;

/** Miracle Embroidery's stand-in for Fabric API's: what every level rendering event is told. */
public interface AbstractLevelRenderContext {

    GameRenderer gameRenderer();

    LevelRenderer levelRenderer();

    /** The level's render state: what was extracted this frame. */
    LevelRenderState levelState();
}
