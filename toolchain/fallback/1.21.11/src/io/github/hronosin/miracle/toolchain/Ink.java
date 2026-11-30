package io.github.hronosin.miracle.toolchain;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** 1.21.11: text is drawn through GuiGraphics, and a client's own chat line is displayClientMessage. */
final class Ink {

    static void text(Object graphics, Font font, Component text, int x, int y) {
        ((GuiGraphics) graphics).drawString(font, text, x, y, 0xFF404040, false);
    }

    static boolean chat(Component text) {
        net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        player.displayClientMessage(text, false);
        return true;
    }
}
