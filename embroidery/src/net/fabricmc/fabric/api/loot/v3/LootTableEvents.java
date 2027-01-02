package net.fabricmc.fabric.api.loot.v3;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.List;

/** Miracle Embroidery's stand-in for Fabric API's: loot tables as they load, and what they drop. */
public final class LootTableEvents {

    /** A loot table loaded: the first listener returning another replaces it (its source then {@code REPLACED}). */
    public static final Event<Replace> REPLACE = EventFactory.create(Replace.class, EventFactory.Behavior.FIRST_NON_NULL);

    /** A loot table loaded (or replaced), as a builder to change: pools added, pools changed. */
    public static final Event<Modify> MODIFY = EventFactory.create(Modify.class);

    /** Every loot table of a reload loaded, in their registry. */
    public static final Event<Loaded> ALL_LOADED = EventFactory.create(Loaded.class);

    /** A loot table rolled: what it drops, to change. */
    public static final Event<ModifyDrops> MODIFY_DROPS = EventFactory.create(ModifyDrops.class);

    private LootTableEvents() {
    }

    @FunctionalInterface
    public interface Replace {
        LootTable replaceLootTable(ResourceKey<LootTable> key, LootTable original, LootTableSource source, HolderLookup.Provider registries);
    }

    @FunctionalInterface
    public interface Modify {
        void modifyLootTable(ResourceKey<LootTable> key, LootTable.Builder tableBuilder, LootTableSource source, HolderLookup.Provider registries);
    }

    @FunctionalInterface
    public interface Loaded {
        void onLootTablesLoaded(ResourceManager resourceManager, Registry<LootTable> lootRegistry);
    }

    @FunctionalInterface
    public interface ModifyDrops {
        void modifyLootTableDrops(Holder<LootTable> entry, LootContext context, List<ItemStack> drops);
    }
}
