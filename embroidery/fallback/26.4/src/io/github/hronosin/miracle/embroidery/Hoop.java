package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 26.4: an element is updated with the delta, then drawn. */
public final class Hoop {

    private static void draw(HudElement element, GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker delta) {
        element.update(delta);
        element.extractRenderState(g);
    }
}
