package net.fabricmc.fabric.api.client.rendering.v1.hud;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Updatable;

/**
 * 26.4: an element is updated with the delta and drawn without it, as the game's own HUD is, and
 * as Fabric API's for 26.4 has it. The whole interface, its header being another one.
 */
@FunctionalInterface
public interface HudElement extends Updatable {

    @Override
    default void update(DeltaTracker deltaTracker) {
    }

    void extractRenderState(GuiGraphicsExtractor graphics);
}
