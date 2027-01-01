package net.minecraft.client.gui.screens;

import net.minecraft.WorldVersion;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The title screen's bottom lines, as 26.x has them: its menu laid out as 26.4.1's (from a
 * quarter down: three wide buttons, a row of three small ones, two half ones), the copyright a
 * button at the bottom right made last in {@code init}, the version line drawn at the bottom left
 * in {@code extractRenderState}.
 */
public class TitleScreen {
    private static final Component COPYRIGHT_TEXT = Component.literal("Copyright Mojang AB. Do not distribute!");
    private final WorldVersion version = () -> "26.0";
    private final Font font = new Font();
    private final List<AbstractWidget> widgets = new ArrayList<>();
    public int width;
    public int height;
    public PlainTextButton copyright;

    public void resize(int width, int height) {
        this.width = width;
        this.height = height;
        init();
    }

    public List<AbstractWidget> children() {
        return widgets;
    }

    protected void init() {
        widgets.clear();
        int top = height / 4 + 48;
        int mid = width / 2;
        for (int i = 0; i < 3; i++) {
            widgets.add(new Button(mid - 100, top + 24 * i, 200, 20));
        }
        for (int i = 0; i < 3; i++) {
            widgets.add(new Button(mid - 34 + 24 * i, top + 72, 20, 20));
        }
        widgets.add(new Button(mid - 100, top + 96, 98, 20));
        widgets.add(new Button(mid + 2, top + 96, 98, 20));
        int w = font.width(COPYRIGHT_TEXT.getString());
        copyright = new PlainTextButton(width - w - 2, height - 10, w, 10, COPYRIGHT_TEXT, b -> { }, font);
        widgets.add(copyright);
    }

    public void extractRenderState(GuiGraphicsExtractor graphics) {
        graphics.text(font, "Minecraft " + version.name(), 2, height - 10, 0xFFFFFFFF);
    }
}
