package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/** 26.4: the drawing events without the mouse and the delta. */
public final class Scenes {

    // declarations, for the file to compile: the real ones are the main class's
    public Event<ScreenEvents.BeforeExtract> beforeExtract;
    public Event<ScreenEvents.AfterBackground> afterBackground;
    public Event<ScreenEvents.AfterForeground> afterForeground;
    public Event<ScreenEvents.AfterExtract> afterExtract;

    static native Scenes peek(Object screen);

    private static Event<ScreenEvents.BeforeExtract> beforeExtractEvent() {
        return EventFactory.createArrayBacked(ScreenEvents.BeforeExtract.class,
                callbacks -> (screen, g) -> {
                    for (ScreenEvents.BeforeExtract c : callbacks) {
                        c.beforeExtract(screen, g);
                    }
                });
    }

    private static Event<ScreenEvents.AfterBackground> afterBackgroundEvent() {
        return EventFactory.createArrayBacked(ScreenEvents.AfterBackground.class,
                callbacks -> (screen, g) -> {
                    for (ScreenEvents.AfterBackground c : callbacks) {
                        c.afterBackground(screen, g);
                    }
                });
    }

    private static Event<ScreenEvents.AfterForeground> afterForegroundEvent() {
        return EventFactory.createArrayBacked(ScreenEvents.AfterForeground.class,
                callbacks -> (screen, g) -> {
                    for (ScreenEvents.AfterForeground c : callbacks) {
                        c.afterForeground(screen, g);
                    }
                });
    }

    private static Event<ScreenEvents.AfterExtract> afterExtractEvent() {
        return EventFactory.createArrayBacked(ScreenEvents.AfterExtract.class,
                callbacks -> (screen, g) -> {
                    for (ScreenEvents.AfterExtract c : callbacks) {
                        c.afterExtract(screen, g);
                    }
                });
    }

    static void extract(int when, Object screen, Object graphics, Object x, Object y, Object delta) {
        if (when == 4) {
            // the screen's own drawing's foreground: a container screen's is told inside its drawing (Fabric's too)
            if (screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen) {
                return;
            }
            when = 2;
        }
        Scenes s = screen == null ? null : peek(screen);
        if (s == null) {
            return;
        }
        Screen sc = (Screen) screen;
        GuiGraphicsExtractor g = (GuiGraphicsExtractor) graphics;
        switch (when) {
            case 0 -> s.beforeExtract.invoker().beforeExtract(sc, g);
            case 1 -> s.afterBackground.invoker().afterBackground(sc, g);
            case 2 -> s.afterForeground.invoker().afterForeground(sc, g);
            default -> s.afterExtract.invoker().afterExtract(sc, g);
        }
    }
}
