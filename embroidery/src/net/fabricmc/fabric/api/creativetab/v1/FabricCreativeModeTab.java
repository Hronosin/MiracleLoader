package net.fabricmc.fabric.api.creativetab.v1;

import io.github.hronosin.miracle.embroidery.Shelves;
import net.minecraft.world.item.CreativeModeTab;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a creative tab with no place of its own. Every
 * tab that isn't the game's is placed when the registries freeze, ten a page, on the pages after
 * the game's; its title is required ({@code IllegalStateException} at {@code build()} without one).
 */
public final class FabricCreativeModeTab {

    private FabricCreativeModeTab() {
    }

    public static CreativeModeTab.Builder builder() {
        return new Shelves.Unplaced();
    }
}
