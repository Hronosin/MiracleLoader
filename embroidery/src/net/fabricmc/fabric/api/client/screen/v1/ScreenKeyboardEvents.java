package net.fabricmc.fabric.api.client.screen.v1;

import io.github.hronosin.miracle.embroidery.Scenes;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a screen's own events for the keyboard, made anew
 * each time it's initialized. An Allow saying no consumes the input before the screen sees it.
 */
public final class ScreenKeyboardEvents {

    private ScreenKeyboardEvents() {
    }

    public static Event<AllowKeyPress> allowKeyPress(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).allowKeyPress;
    }

    public static Event<BeforeKeyPress> beforeKeyPress(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).beforeKeyPress;
    }

    public static Event<AfterKeyPress> afterKeyPress(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).afterKeyPress;
    }

    public static Event<AllowKeyRelease> allowKeyRelease(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).allowKeyRelease;
    }

    public static Event<BeforeKeyRelease> beforeKeyRelease(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).beforeKeyRelease;
    }

    public static Event<AfterKeyRelease> afterKeyRelease(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).afterKeyRelease;
    }

    public static Event<AllowCharType> allowCharType(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).allowCharType;
    }

    public static Event<BeforeCharType> beforeCharType(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).beforeCharType;
    }

    public static Event<AfterCharType> afterCharType(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return Scenes.of(screen).afterCharType;
    }

    @FunctionalInterface
    public interface AllowKeyPress {
        boolean allowKeyPress(Screen screen, KeyEvent event);
    }

    @FunctionalInterface
    public interface BeforeKeyPress {
        void beforeKeyPress(Screen screen, KeyEvent event);
    }

    @FunctionalInterface
    public interface AfterKeyPress {
        void afterKeyPress(Screen screen, KeyEvent event);
    }

    @FunctionalInterface
    public interface AllowKeyRelease {
        boolean allowKeyRelease(Screen screen, KeyEvent event);
    }

    @FunctionalInterface
    public interface BeforeKeyRelease {
        void beforeKeyRelease(Screen screen, KeyEvent event);
    }

    @FunctionalInterface
    public interface AfterKeyRelease {
        void afterKeyRelease(Screen screen, KeyEvent event);
    }

    @FunctionalInterface
    public interface AllowCharType {
        boolean allowCharType(Screen screen, CharacterEvent event);
    }

    @FunctionalInterface
    public interface BeforeCharType {
        void beforeCharType(Screen screen, CharacterEvent event);
    }

    @FunctionalInterface
    public interface AfterCharType {
        void afterCharType(Screen screen, CharacterEvent event);
    }
}
