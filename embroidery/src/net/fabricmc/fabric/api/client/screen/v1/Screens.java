package net.fabricmc.fabric.api.client.screen.v1;

import io.github.hronosin.miracle.embroidery.Scenes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;
import java.util.Objects;

/** Miracle Embroidery's stand-in for Fabric API's: what a screen has, for mods outside it. */
public final class Screens {

    private Screens() {
    }

    /** The screen's widgets, a list to add to and take from: the screen's own lists change with it. */
    public static List<AbstractWidget> getWidgets(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.widgets(screen);
    }

    public static Font getFont(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return screen.getFont();
    }

    /** The screen's own Minecraft, as Fabric's accessor reads it. */
    public static Minecraft getMinecraft(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.minecraft(screen);
    }
}
