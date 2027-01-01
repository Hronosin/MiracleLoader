package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTabOutput;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Fabric API's creative tab module, both sides ({@code fabric-creative-tab-api-v1}): what a tab
 * shows, changed by the mods' listeners once the tab has made its list, and where each tab that
 * isn't the game's goes: ten a page, on the pages after the game's. The pages on screen are
 * {@link Racks}' (the client's).
 */
public final class Shelves {

    /** Tabs a page, five above the inventory and five below. */
    public static final int TABS_PER_PAGE = 10;

    private static final Map<ResourceKey<CreativeModeTab>, Event<CreativeModeTabEvents.ModifyOutput>> EVENTS = new HashMap<>();

    /** Each tab's page, once the registries froze (the game's on 0); by identity, held weakly. */
    private static final Map<CreativeModeTab, Integer> PAGES = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    /** Whether the tabs were placed (the registries froze with the pages stitched). */
    private static volatile boolean placed;

    private static final class Reach {
        static final Field DISPLAY = Wire.field(CreativeModeTab.class, "displayItems");
        static final Field SEARCH = Wire.field(CreativeModeTab.class, "displayItemsSearchTab");
        static final Field ROW = Wire.field(CreativeModeTab.class, "row");
        static final Field COLUMN = Wire.field(CreativeModeTab.class, "column");
        static final Field CACHED = Wire.field(CreativeModeTabs.class, "CACHED_PARAMETERS");
    }

    private Shelves() {
    }

    /** {@code CreativeModeTabEvents.modifyOutputEvent}: one tab's event, made the first time it's asked for. */
    public static synchronized Event<CreativeModeTabEvents.ModifyOutput> modifyOutputEvent(ResourceKey<CreativeModeTab> key) {
        return EVENTS.computeIfAbsent(key, k -> EventFactory.createArrayBacked(CreativeModeTabEvents.ModifyOutput.class,
                listeners -> output -> {
                    for (CreativeModeTabEvents.ModifyOutput l : listeners) {
                        l.modifyOutput(output);
                    }
                }));
    }

    private static synchronized Event<CreativeModeTabEvents.ModifyOutput> existing(ResourceKey<CreativeModeTab> key) {
        return EVENTS.get(key);
    }

    /**
     * {@code CreativeModeTab#buildContents}, at its end: the tab's list and the search tab's, as the
     * listeners change them (the tab's own event, then every tab's). Not for the tabs aligned to the
     * right but the operator tab, nor for the operator tab when the player doesn't see it.
     */
    @SuppressWarnings("unchecked")
    static void built(Object self, Object parametersObject) {
        CreativeModeTab tab = (CreativeModeTab) self;
        CreativeModeTab.ItemDisplayParameters parameters = (CreativeModeTab.ItemDisplayParameters) parametersObject;
        ResourceKey<CreativeModeTab> key = BuiltInRegistries.CREATIVE_MODE_TAB.getResourceKey(tab)
                .orElseThrow(() -> new IllegalStateException("Unregistered creative mode tab : " + tab));
        if (tab.isAlignedRight() && key != opBlocks()) {
            return;
        }
        Collection<ItemStack> display = (Collection<ItemStack>) Wire.get(Reach.DISPLAY, tab);
        Set<ItemStack> search = (Set<ItemStack>) Wire.get(Reach.SEARCH, tab);
        java.util.Objects.requireNonNull(display, "displayStacks");
        java.util.Objects.requireNonNull(search, "searchTabStacks");
        List<ItemStack> displayStacks = new LinkedList<>(display);
        List<ItemStack> searchTabStacks = new LinkedList<>(search);
        FabricCreativeModeTabOutput output = new FabricCreativeModeTabOutput(parameters, displayStacks, searchTabStacks);
        if (key != opBlocks() || parameters.hasPermissions()) {
            Event<CreativeModeTabEvents.ModifyOutput> own = existing(key);
            if (own != null) {
                own.invoker().modifyOutput(output);
            }
            CreativeModeTabEvents.MODIFY_OUTPUT_ALL.invoker().modifyOutput(tab, output);
        }
        display.clear();
        display.addAll(displayStacks);
        search.clear();
        search.addAll(searchTabStacks);
    }

    /** The game's own tabs: page 0, where the game put them. */
    private static List<ResourceKey<CreativeModeTab>> vanilla() {
        return java.util.stream.Stream.of("building_blocks", "colored_blocks", "natural_blocks", "functional_blocks",
                "redstone_blocks", "hotbar", "search", "tools_and_utilities", "combat", "food_and_drinks", "ingredients",
                "spawn_eggs", "op_blocks", "inventory").map(Shelves::key).toList();
    }

    /** The game's tab {@code name}'s key (keys are interned: the game's own, by {@code ==}). */
    public static ResourceKey<CreativeModeTab> key(String name) {
        return ResourceKey.create(net.minecraft.core.registries.Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace(name));
    }

    /** The operator tab's key. */
    private static ResourceKey<CreativeModeTab> opBlocks() {
        return key("op_blocks");
    }

    /**
     * {@code CreativeModeTabs.validate}, instead of it: every tab that isn't the game's placed, the
     * shown ones first, by id (namespace first), ten a page from page 1, five in the top row then
     * five in the bottom one; then no two tabs in one place of one page.
     */
    static void place() {
        List<ResourceKey<CreativeModeTab>> vanilla = vanilla();
        int count = 0;
        Comparator<Holder.Reference<CreativeModeTab>> order = (a, b) -> {
            int shown = Boolean.compare(a.value().shouldDisplay(), b.value().shouldDisplay());
            if (shown != 0) {
                return -shown;
            }
            return namespaceFirst(a.key().identifier(), b.key().identifier());
        };
        for (Holder.Reference<CreativeModeTab> ref : BuiltInRegistries.CREATIVE_MODE_TAB.listElements().sorted(order).toList()) {
            CreativeModeTab tab = ref.value();
            if (vanilla.contains(ref.key())) {
                PAGES.put(tab, 0);
                continue;
            }
            PAGES.put(tab, count / TABS_PER_PAGE + 1);
            int at = count % TABS_PER_PAGE;
            CreativeModeTab.Row row = at < 5 ? CreativeModeTab.Row.TOP : CreativeModeTab.Row.BOTTOM;
            set(Reach.ROW, tab, row);
            set(Reach.COLUMN, tab, row == CreativeModeTab.Row.TOP ? at % TABS_PER_PAGE : (at - 5) % TABS_PER_PAGE);
            count++;
        }
        placed = true;
        Map<Position, String> names = new HashMap<>();
        for (ResourceKey<CreativeModeTab> key : BuiltInRegistries.CREATIVE_MODE_TAB.registryKeySet()) {
            CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(key);
            String name = tab.getDisplayName().getString();
            Position position = new Position(tab.row(), tab.column(), page(tab));
            String other = names.put(position, name);
            if (other != null) {
                throw new IllegalArgumentException("Duplicate position: (%s) for creative mode tabs %s vs %s"
                        .formatted(position, name, other));
            }
        }
    }

    /** Where a tab is: its row, column and page. */
    record Position(CreativeModeTab.Row row, int column, int page) {
    }

    private static int namespaceFirst(Identifier a, Identifier b) {
        int ns = a.getNamespace().compareTo(b.getNamespace());
        return ns != 0 ? ns : a.getPath().compareTo(b.getPath());
    }

    private static void set(Field f, Object o, Object value) {
        try {
            f.set(o, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Miracle Embroidery: can't place the creative tab " + o + ": " + e, e);
        }
    }

    /** A tab's page: 0 for the game's, and for any tab when the tabs weren't placed. */
    public static int page(CreativeModeTab tab) {
        Integer p = PAGES.get(tab);
        if (p == null) {
            if (placed) {
                throw new IllegalStateException("Creative mode tab has no page");
            }
            return 0;
        }
        return p;
    }

    /** Whether the tabs were placed on pages. */
    public static boolean placed() {
        return placed;
    }

    /** What the game last built the tabs for, or null before the first time (the player's permissions with it). */
    public static CreativeModeTab.ItemDisplayParameters cachedParameters() {
        return (CreativeModeTab.ItemDisplayParameters) Wire.get(Reach.CACHED, null);
    }

    /**
     * Fabric's creative tab builder: no place of its own (the pages give it one), and a title
     * required.
     */
    public static final class Unplaced extends CreativeModeTab.Builder {

        private boolean hasDisplayName;

        public Unplaced() {
            super(null, -1);
        }

        @Override
        public CreativeModeTab.Builder title(Component displayName) {
            hasDisplayName = true;
            return super.title(displayName);
        }

        @Override
        public CreativeModeTab build() {
            if (!hasDisplayName) {
                throw new IllegalStateException("No display name set for CreativeModeTab");
            }
            return super.build();
        }
    }
}
