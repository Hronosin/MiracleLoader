package io.github.hronosin.miracle.embroidery;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** The creative inventory's tabs, for Fabric's {@code FabricCreativeModeInventoryScreen}. */
public final class Racks {

    private static final class Reach {
        static final Field SELECTED = Wire.field(CreativeModeInventoryScreen.class, "selectedTab");
        static final Method SELECT;

        static {
            try {
                SELECT = CreativeModeInventoryScreen.class.getDeclaredMethod("selectTab", CreativeModeTab.class);
                SELECT.setAccessible(true);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }

    private Racks() {
    }

    public static List<CreativeModeTab> tabs() {
        return CreativeModeTabs.tabs().stream()
                .sorted(Comparator.comparing(CreativeModeTab::isAlignedRight).thenComparing(CreativeModeTab::row)
                        .thenComparingInt(CreativeModeTab::column))
                .toList();
    }

    public static CreativeModeTab selected() {
        return (CreativeModeTab) Wire.get(Reach.SELECTED, null);
    }

    public static boolean select(CreativeModeInventoryScreen screen, CreativeModeTab tab) {
        if (selected() == Objects.requireNonNull(tab, "creativeModeTab") || !tab.shouldDisplay()) {
            return false;
        }
        try {
            Reach.SELECT.invoke(screen, tab);
            return true;
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
