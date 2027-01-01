package net.fabricmc.fabric.api.client.creativetab.v1;

import io.github.hronosin.miracle.embroidery.Racks;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;

import java.util.List;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the creative inventory's tabs and their pages,
 * on every such screen. The game's tabs are on page 0, the mods' ten a page after it; search,
 * inventory, hotbar and the operator tab are on every page.
 */
public interface FabricCreativeModeInventoryScreen {

    /** Turns to a page; false when it has no tabs, or is on screen already. */
    default boolean switchToPage(int page) {
        return Racks.switchToPage((CreativeModeInventoryScreen) this, page);
    }

    default boolean switchToNextPage() {
        return switchToPage(getCurrentPage() + 1);
    }

    default boolean switchToPreviousPage() {
        return switchToPage(getCurrentPage() - 1);
    }

    default int getCurrentPage() {
        return Racks.currentPage();
    }

    default int getPageCount() {
        return Racks.pageCount();
    }

    /** The tabs shown on a page, row by row, those aligned to the right last. */
    default List<CreativeModeTab> getTabsOnPage(int page) {
        return Racks.tabs(page);
    }

    /** A tab's page (the page on screen for the tabs on every page). */
    default int getPage(CreativeModeTab creativeModeTab) {
        return Racks.page(creativeModeTab);
    }

    /** Whether there are more tabs than the game's own. */
    default boolean hasAdditionalPages() {
        return Racks.hasAdditionalPages();
    }

    default CreativeModeTab getSelectedTab() {
        return Racks.selected();
    }

    /** Opens a tab, turning to its page; false when it's the one open. */
    default boolean setSelectedTab(CreativeModeTab creativeModeTab) {
        return Racks.select((CreativeModeInventoryScreen) this, creativeModeTab);
    }
}
