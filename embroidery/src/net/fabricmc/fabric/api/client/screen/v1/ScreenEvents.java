package net.fabricmc.fabric.api.client.screen.v1;

import io.github.hronosin.miracle.embroidery.Scenes;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a screen's init, for every screen; then the
 * screen's own events, made anew each time it's initialized (as Fabric does), for its ticks, its
 * drawing and its removal.
 */
public final class ScreenEvents {

    /** Before a screen is initialized (or resized): its own events are new by now. */
    public static final Event<BeforeInit> BEFORE_INIT = EventFactory.createArrayBacked(BeforeInit.class,
            callbacks -> (client, screen, width, height) -> {
                for (BeforeInit c : callbacks) {
                    c.beforeInit(client, screen, width, height);
                }
            });

    /** After a screen is initialized (or resized): its widgets are there, for {@link Screens#getWidgets}. */
    public static final Event<AfterInit> AFTER_INIT = EventFactory.createArrayBacked(AfterInit.class,
            callbacks -> (client, screen, width, height) -> {
                for (AfterInit c : callbacks) {
                    c.afterInit(client, screen, width, height);
                }
            });

    private ScreenEvents() {
    }

    public static Event<Remove> remove(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).remove;
    }

    public static Event<BeforeExtract> beforeExtract(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).beforeExtract;
    }

    public static Event<AfterBackground> afterBackground(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).afterBackground;
    }

    public static Event<AfterForeground> afterForeground(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).afterForeground;
    }

    public static Event<AfterExtract> afterExtract(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).afterExtract;
    }

    public static Event<BeforeTick> beforeTick(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).beforeTick;
    }

    public static Event<AfterTick> afterTick(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).afterTick;
    }

    @FunctionalInterface
    public interface BeforeInit {
        void beforeInit(Minecraft client, Screen screen, int scaledWidth, int scaledHeight);
    }

    @FunctionalInterface
    public interface AfterInit {
        void afterInit(Minecraft client, Screen screen, int scaledWidth, int scaledHeight);
    }

    @FunctionalInterface
    public interface Remove {
        void onRemove(Screen screen);
    }

    @FunctionalInterface
    public interface BeforeExtract {
        void beforeExtract(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tickDelta);
    }

    @FunctionalInterface
    public interface AfterBackground {
        void afterBackground(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tickDelta);
    }

    @FunctionalInterface
    public interface AfterForeground {
        void afterForeground(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tickDelta);
    }

    @FunctionalInterface
    public interface AfterExtract {
        void afterExtract(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tickDelta);
    }

    @FunctionalInterface
    public interface BeforeTick {
        void beforeTick(Screen screen);
    }

    @FunctionalInterface
    public interface AfterTick {
        void afterTick(Screen screen);
    }
}
