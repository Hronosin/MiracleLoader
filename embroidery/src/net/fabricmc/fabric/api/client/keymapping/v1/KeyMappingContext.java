package net.fabricmc.fabric.api.client.keymapping.v1;

import io.github.hronosin.miracle.embroidery.Grounds;
import io.github.hronosin.miracle.embroidery.Keys;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

/** Miracle Embroidery's stand-in for Fabric API's: where a key works, and which others it conflicts with there. */
public interface KeyMappingContext {

    /** With no screen open: what keys without a context conflict by. */
    KeyMappingContext IN_GAME = Grounds.IN_GAME;

    /** In any screen. */
    KeyMappingContext IN_SCREEN = Grounds.IN_SCREEN;

    /** Anywhere; conflicts with everything. */
    KeyMappingContext ALL = Grounds.ALL;

    /** In screens of these classes, or their subclasses. */
    @SafeVarargs
    @SuppressWarnings("varargs")
    static KeyMappingContext forScreen(Class<? extends Screen>... screenClasses) {
        return new Grounds.Screens(List.of(screenClasses));
    }

    /** The context {@code mapping} was registered with, or the one it conflicts by. */
    static KeyMappingContext of(KeyMapping mapping) {
        return Keys.conflictContext(mapping);
    }

    /** Whether either says it conflicts with the other. */
    static boolean conflicts(KeyMappingContext left, KeyMappingContext right) {
        return left.conflicts(right) || right.conflicts(left);
    }

    boolean isActive(Minecraft client);

    boolean conflicts(KeyMappingContext other);
}
