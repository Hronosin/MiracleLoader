package net.fabricmc.fabric.api.client.keymapping.v1;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.hronosin.miracle.embroidery.Keys;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.Objects;

/** Miracle Embroidery's stand-in for Fabric API's: a mod's keys, in the game's controls. */
public final class KeyMappingHelper {

    private KeyMappingHelper() {
    }

    /** Puts {@code keyMapping} among the game's (saved in options.txt, shown in Controls); refused twice. */
    public static KeyMapping registerKeyMapping(KeyMapping keyMapping) {
        return Keys.register(Objects.requireNonNull(keyMapping, "key mapping cannot be null"), null);
    }

    /** The same, working only where {@code context} says, and conflicting only with keys that work there. */
    public static KeyMapping registerKeyMapping(KeyMapping keyMapping, KeyMappingContext context) {
        return Keys.register(Objects.requireNonNull(keyMapping, "key mapping cannot be null"),
                Objects.requireNonNull(context, "context cannot be null"));
    }

    /** Whether {@code event} is {@code keyMapping}'s, and its context (if it has one) is on. */
    public static boolean isActiveAndMatches(KeyMapping keyMapping, KeyEvent event) {
        return keyMapping.matches(event) && !Keys.asleep(keyMapping);
    }

    public static boolean isActiveAndMatches(KeyMapping keyMapping, MouseButtonEvent event) {
        return keyMapping.matchesMouse(event) && !Keys.asleep(keyMapping);
    }

    /** The key {@code keyMapping} is bound to now. */
    public static InputConstants.Key getBoundKeyOf(KeyMapping keyMapping) {
        return Keys.bound(keyMapping);
    }
}
