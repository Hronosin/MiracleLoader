package net.fabricmc.fabric.api.client.screen.v1;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/** 26.4: a screen is drawn without the mouse and the tick delta, and so are its events (as in Fabric API's for 26.4). */
public final class ScreenEvents {

    @FunctionalInterface
    public interface BeforeExtract {
        void beforeExtract(Screen screen, GuiGraphicsExtractor graphics);
    }

    @FunctionalInterface
    public interface AfterBackground {
        void afterBackground(Screen screen, GuiGraphicsExtractor graphics);
    }

    @FunctionalInterface
    public interface AfterForeground {
        void afterForeground(Screen screen, GuiGraphicsExtractor graphics);
    }

    @FunctionalInterface
    public interface AfterExtract {
        void afterExtract(Screen screen, GuiGraphicsExtractor graphics);
    }
}
