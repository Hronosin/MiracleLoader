package net.fabricmc.fabric.api.client.keymapping.v1;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.hronosin.miracle.embroidery.Keys;
import net.minecraft.client.KeyMapping;

/** Miracle Embroidery's stand-in for Fabric API's: a mod's keys, in the game's controls. */
public final class KeyMappingHelper {

    private KeyMappingHelper() {
    }

    /** Puts {@code keyMapping} among the game's (saved in options.txt, shown in Controls); refused twice. */
    public static KeyMapping registerKeyMapping(KeyMapping keyMapping) {
        return Keys.register(keyMapping);
    }

    /** The key {@code keyMapping} is bound to now. */
    public static InputConstants.Key getBoundKeyOf(KeyMapping keyMapping) {
        return Keys.bound(keyMapping);
    }
}
