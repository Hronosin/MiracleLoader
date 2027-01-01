package net.fabricmc.fabric.api.creativetab.v1;

import io.github.hronosin.miracle.embroidery.Shelves;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what a creative tab shows, changed once the tab
 * has made its own list (at the end of {@code CreativeModeTab#buildContents}): first the tab's own
 * event, then {@link #MODIFY_OUTPUT_ALL}. Tabs aligned to the right (search, hotbar, inventory)
 * aren't asked, the operator tab only for a player who sees it.
 */
public final class CreativeModeTabEvents {

    /** Every tab's contents. */
    public static final Event<ModifyOutputAll> MODIFY_OUTPUT_ALL = EventFactory.create(ModifyOutputAll.class);

    private CreativeModeTabEvents() {
    }

    /** The event of one tab, made the first time it's asked for. */
    public static Event<ModifyOutput> modifyOutputEvent(ResourceKey<CreativeModeTab> creativeModeTab) {
        return Shelves.modifyOutputEvent(creativeModeTab);
    }

    @FunctionalInterface
    public interface ModifyOutput {
        void modifyOutput(FabricCreativeModeTabOutput output);
    }

    @FunctionalInterface
    public interface ModifyOutputAll {
        void modifyOutput(CreativeModeTab creativeModeTab, FabricCreativeModeTabOutput output);
    }
}
