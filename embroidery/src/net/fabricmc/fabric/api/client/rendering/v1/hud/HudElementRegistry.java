package net.fabricmc.fabric.api.client.rendering.v1.hud;

import io.github.hronosin.miracle.embroidery.Hoop;
import net.minecraft.resources.Identifier;

/**
 * Miracle Embroidery's stand-in for Fabric API's: where mods' HUD elements go among the game's
 * ({@link VanillaHudElements}) and each other's. Drawn only while the HUD is.
 */
public interface HudElementRegistry {

    /** Under everything else of the HUD. */
    static void addFirst(Identifier id, HudElement element) {
        Hoop.add(id, element, null, true);
    }

    /** Over everything else of the HUD. */
    static void addLast(Identifier id, HudElement element) {
        Hoop.add(id, element, null, false);
    }

    /** Right before (under) the element {@code beforeThis}, the game's or a mod's. */
    static void attachElementBefore(Identifier beforeThis, Identifier id, HudElement element) {
        Hoop.add(id, element, beforeThis, true);
    }

    /** Right after (over) the element {@code afterThis}, the game's or a mod's. */
    static void attachElementAfter(Identifier afterThis, Identifier id, HudElement element) {
        Hoop.add(id, element, afterThis, false);
    }
}
