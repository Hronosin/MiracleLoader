package io.github.hronosin.miracle.embroidery.bobbin;

import com.google.common.collect.MapMaker;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/** Fabric API's cursor slot: what a menu's cursor carries, one storage per menu. */
public final class Cursor extends SingleStackStorage {

    private static final Map<AbstractContainerMenu, Cursor> CURSORS = new MapMaker().weakValues().makeMap();

    private final AbstractContainerMenu menu;

    private Cursor(AbstractContainerMenu menu) {
        this.menu = menu;
    }

    public static Cursor of(AbstractContainerMenu menu) {
        return CURSORS.computeIfAbsent(menu, Cursor::new);
    }

    @Override
    protected ItemStack getStack() {
        return menu.getCarried();
    }

    @Override
    protected void setStack(ItemStack stack) {
        menu.setCarried(stack);
    }

    @Override
    public String toString() {
        return "CursorSlotWrapper[" + menu + "/" + BuiltInRegistries.MENU.getKey(menu.getType()) + "]";
    }
}
