package net.fabricmc.fabric.api.client.creativetab.v1;

import io.github.hronosin.miracle.embroidery.Racks;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;

import java.util.List;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the creative inventory's tabs, on every such
 * screen. One page: Embroidery doesn't deal the tabs out into pages, all of them are on screen.
 */
public interface FabricCreativeModeInventoryScreen {

    /** Turns to a page; false when it's not there, or there already. */
    default boolean switchToPage(int page) {
        return false;
    }

    default boolean switchToNextPage() {
        return switchToPage(getCurrentPage() + 1);
    }

    default boolean switchToPreviousPage() {
        return switchToPage(getCurrentPage() - 1);
    }

    default int getCurrentPage() {
        return 0;
    }

    default int getPageCount() {
        return 1;
    }

    /** The tabs shown on a page, row by row, those aligned to the right last. */
    default List<CreativeModeTab> getTabsOnPage(int page) {
        return page == 0 ? Racks.tabs() : List.of();
    }

    default int getPage(CreativeModeTab creativeModeTab) {
        return 0;
    }

    default boolean hasAdditionalPages() {
        return false;
    }

    default CreativeModeTab getSelectedTab() {
        return Racks.selected();
    }

    /** Opens a tab; false when it's the one open. */
    default boolean setSelectedTab(CreativeModeTab creativeModeTab) {
        return Racks.select((CreativeModeInventoryScreen) this, creativeModeTab);
    }
}
