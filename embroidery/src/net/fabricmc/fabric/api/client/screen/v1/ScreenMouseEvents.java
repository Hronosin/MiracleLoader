package net.fabricmc.fabric.api.client.screen.v1;

import io.github.hronosin.miracle.embroidery.Scenes;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a screen's own events for the mouse, made anew each
 * time it's initialized. An Allow saying no consumes the input before the screen sees it; an After is
 * told whether the input was consumed, and may say it consumed it itself.
 */
public final class ScreenMouseEvents {

    private ScreenMouseEvents() {
    }

    public static Event<AllowMouseClick> allowMouseClick(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).allowMouseClick;
    }

    public static Event<BeforeMouseClick> beforeMouseClick(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).beforeMouseClick;
    }

    public static Event<AfterMouseClick> afterMouseClick(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).afterMouseClick;
    }

    public static Event<AllowMouseRelease> allowMouseRelease(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).allowMouseRelease;
    }

    public static Event<BeforeMouseRelease> beforeMouseRelease(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).beforeMouseRelease;
    }

    public static Event<AfterMouseRelease> afterMouseRelease(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).afterMouseRelease;
    }

    public static Event<AllowMouseDrag> allowMouseDrag(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).allowMouseDrag;
    }

    public static Event<BeforeMouseDrag> beforeMouseDrag(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).beforeMouseDrag;
    }

    public static Event<AfterMouseDrag> afterMouseDrag(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).afterMouseDrag;
    }

    public static Event<AllowMouseScroll> allowMouseScroll(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).allowMouseScroll;
    }

    public static Event<BeforeMouseScroll> beforeMouseScroll(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).beforeMouseScroll;
    }

    public static Event<AfterMouseScroll> afterMouseScroll(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).afterMouseScroll;
    }

    @FunctionalInterface
    public interface AllowMouseClick {
        boolean allowMouseClick(Screen screen, MouseButtonEvent event);
    }

    @FunctionalInterface
    public interface BeforeMouseClick {
        void beforeMouseClick(Screen screen, MouseButtonEvent event);
    }

    @FunctionalInterface
    public interface AfterMouseClick {
        boolean afterMouseClick(Screen screen, MouseButtonEvent event, boolean consumed);
    }

    @FunctionalInterface
    public interface AllowMouseRelease {
        boolean allowMouseRelease(Screen screen, MouseButtonEvent event);
    }

    @FunctionalInterface
    public interface BeforeMouseRelease {
        void beforeMouseRelease(Screen screen, MouseButtonEvent event);
    }

    @FunctionalInterface
    public interface AfterMouseRelease {
        boolean afterMouseRelease(Screen screen, MouseButtonEvent event, boolean consumed);
    }

    @FunctionalInterface
    public interface AllowMouseDrag {
        boolean allowMouseDrag(Screen screen, MouseButtonEvent event, double horizontalAmount, double verticalAmount);
    }

    @FunctionalInterface
    public interface BeforeMouseDrag {
        void beforeMouseDrag(Screen screen, MouseButtonEvent event, double horizontalAmount, double verticalAmount);
    }

    @FunctionalInterface
    public interface AfterMouseDrag {
        boolean afterMouseDrag(Screen screen, MouseButtonEvent event, double horizontalAmount, double verticalAmount, boolean consumed);
    }

    @FunctionalInterface
    public interface AllowMouseScroll {
        boolean allowMouseScroll(Screen screen, double mouseX, double mouseY, double horizontalAmount, double verticalAmount);
    }

    @FunctionalInterface
    public interface BeforeMouseScroll {
        void beforeMouseScroll(Screen screen, double mouseX, double mouseY, double horizontalAmount, double verticalAmount);
    }

    @FunctionalInterface
    public interface AfterMouseScroll {
        boolean afterMouseScroll(Screen screen, double mouseX, double mouseY, double horizontalAmount, double verticalAmount, boolean consumed);
    }
}
