package io.github.hronosin.miracle.embroidery;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The creative inventory's tabs, for Fabric's {@code FabricCreativeModeInventoryScreen}, and its
 * pages, as Fabric API's creative tab module turns them: the game's tabs on page 0, the mods'
 * ten a page after it ({@link Shelves}); search, inventory, hotbar and the operator tab on every
 * page. Two small buttons at the inventory's top right, and the keys K and N, turn them, when
 * there's more than one page.
 */
public final class Racks {

    /** The page on screen (shared by every creative inventory, as the selected tab is). */
    private static volatile int currentPage;

    private static final class Reach {
        static final Field SELECTED = Wire.field(CreativeModeInventoryScreen.class, "selectedTab");
        static final Field LEFT = Wire.field(AbstractContainerScreen.class, "leftPos");
        static final Field TOP = Wire.field(AbstractContainerScreen.class, "topPos");
        static final Method SELECT = method(CreativeModeInventoryScreen.class, "selectTab", CreativeModeTab.class);
        static final Method REBUILD = method(Screen.class, "rebuildWidgets");
        static final Method ADD = method(Screen.class, "addRenderableWidget", GuiEventListener.class);

        private static Method method(Class<?> owner, String name, Class<?>... parameters) {
            try {
                Method m = owner.getDeclaredMethod(name, parameters);
                m.setAccessible(true);
                return m;
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }

    private Racks() {
    }

    private static Object invoke(Method m, Object self, Object... args) {
        try {
            return m.invoke(self, args);
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    // --- pages -------------------------------------------------------------------------------------

    /** Search, inventory, hotbar and the operator tab: on every page. */
    private static Set<CreativeModeTab> common() {
        return Stream.of("search", "inventory", "hotbar", "op_blocks")
                .map(n -> BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Shelves.key(n))).filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    public static int currentPage() {
        return currentPage;
    }

    /** A tab's page; the tabs on every page are on the one on screen. */
    public static int page(CreativeModeTab tab) {
        return common().contains(tab) ? currentPage : Shelves.page(tab);
    }

    /** How many pages: the shown tabs but those on every page, ten a page. */
    public static int pageCount() {
        long shared = common().stream().filter(CreativeModeTab::shouldDisplay).count();
        return (int) Math.ceil((CreativeModeTabs.tabs().size() - shared) / (double) Shelves.TABS_PER_PAGE);
    }

    /** The tabs shown on a page, row by row, those aligned to the right last. */
    public static List<CreativeModeTab> tabs(int page) {
        return CreativeModeTabs.tabs().stream().filter(t -> page(t) == page)
                .sorted(Comparator.comparing(CreativeModeTab::row).thenComparingInt(CreativeModeTab::column))
                .sorted((a, b) -> Boolean.compare(a.isAlignedRight(), b.isAlignedRight()))
                .toList();
    }

    /** The tabs of the page on screen, for the screen's own drawing and clicking (it asks the game for all of them). */
    static List<CreativeModeTab> onScreen() {
        return tabs(currentPage);
    }

    /** Whether there's more than one page: more tabs than the game's own (with the operator tab when the player sees it). */
    public static boolean hasAdditionalPages() {
        CreativeModeTab.ItemDisplayParameters p = Shelves.cachedParameters();
        return p != null && CreativeModeTabs.tabs().size() > (p.hasPermissions() ? 14 : 13);
    }

    private static boolean hasTabsOn(int page) {
        return CreativeModeTabs.tabs().stream().anyMatch(t -> page(t) == page);
    }

    private static boolean visible(CreativeModeTab tab) {
        return tab.shouldDisplay() && currentPage == page(tab);
    }

    /** Turns to a page: false when it has no tabs, or is on screen already. */
    public static boolean switchToPage(CreativeModeInventoryScreen screen, int page) {
        if (!hasTabsOn(page) || page == currentPage) {
            return false;
        }
        GuiEventListener focused = screen.getFocused();
        currentPage = page;
        invoke(Reach.REBUILD, screen);
        updateSelection(screen);
        if (Minecraft.getInstance().getLastInputType().isKeyboard() && focused != null && screen.children().contains(focused)) {
            screen.setFocused(focused);
        }
        return true;
    }

    /** The open tab, when the page turned away from it: the page's first tab (not one aligned to the right). */
    private static void updateSelection(CreativeModeInventoryScreen screen) {
        if (!visible(selected())) {
            CreativeModeTabs.allTabs().stream().filter(Racks::visible)
                    .min((a, b) -> Boolean.compare(a.isAlignedRight(), b.isAlignedRight()))
                    .ifPresent(t -> invoke(Reach.SELECT, screen, t));
        }
    }

    public static CreativeModeTab selected() {
        return (CreativeModeTab) Wire.get(Reach.SELECTED, null);
    }

    /** Opens a tab, turning to its page: false when it's the one open, or its page can't be turned to. */
    public static boolean select(CreativeModeInventoryScreen screen, CreativeModeTab tab) {
        Objects.requireNonNull(tab, "creativeModeTab");
        if (selected() == tab) {
            return false;
        }
        if (currentPage != page(tab) && !switchToPage(screen, page(tab))) {
            return false;
        }
        invoke(Reach.SELECT, screen, tab);
        return true;
    }

    // --- the screen's hooks ----------------------------------------------------------------------

    /** The screen made: the open tab shown (else the default one), its page on screen. */
    static void constructed() {
        if (!selected().shouldDisplay()) {
            try {
                Reach.SELECTED.set(null, CreativeModeTabs.getDefaultTab());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        currentPage = page(selected());
        if (currentPage >= pageCount()) {
            currentPage = 0;
        }
    }

    /** {@code selectTab}, at its head: a tab not on the page on screen isn't opened. */
    static boolean selectable(Object tab) {
        return visible((CreativeModeTab) tab);
    }

    /** {@code keyPressed}, at its head: K the page before, N the page after; true when it turned. */
    static boolean key(Object screen, Object event) {
        int key = ((KeyEvent) event).key();
        CreativeModeInventoryScreen s = (CreativeModeInventoryScreen) screen;
        if (key == 75) {
            return switchToPage(s, currentPage - 1);
        }
        return key == 78 && switchToPage(s, currentPage + 1);
    }

    /** {@code init}, once the search box is made: the buttons that turn the pages, when there's more than one. */
    static void buttons(Object screen) {
        if (!hasAdditionalPages()) {
            return;
        }
        CreativeModeInventoryScreen s = (CreativeModeInventoryScreen) screen;
        int x = (int) Wire.get(Reach.LEFT, s) + 171;
        int y = (int) Wire.get(Reach.TOP, s) + 4;
        Tooltip tooltip = Tooltip.create(Component.translatableWithFallback("fabric.gui.creativeTabPage", "Page %s/%s",
                currentPage + 1, pageCount()));
        Button previous = pageButton("<", x, y, tooltip, b -> switchToPage(s, currentPage - 1));
        previous.active = currentPage != 0;
        Button next = pageButton(">", x + 10, y, tooltip, b -> switchToPage(s, currentPage + 1));
        next.active = currentPage + 1 < pageCount();
        invoke(Reach.ADD, s, next);
        invoke(Reach.ADD, s, previous);
    }

    /** A page's button, 10 by 12 (26.4's builder has other shapes: its fallback). */
    static Button pageButton(String label, int x, int y, Tooltip tooltip, Button.OnPress press) {
        return Button.builder(Component.literal(label), press).bounds(x, y, 10, 12).tooltip(tooltip).build();
    }
}
