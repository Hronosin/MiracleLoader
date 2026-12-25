package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The containers whose setting a slot does more than set it: a furnace restarting its cooking, a
 * bookshelf remembering the slot last touched, a jukebox playing. Inside a transaction their slots
 * are set quietly (the hooks ask {@link Spools#quiet}); what they'd have done is done once the
 * outer transaction commits, as Fabric does it.
 */
public final class Quirks {

    private static final Map<ChiseledBookShelfBlockEntity, SnapshotParticipant<Integer>> SHELVES = new WeakHashMap<>();

    private Quirks() {
    }

    /** Fields and methods the game keeps to itself, found once. */
    private static final class Inside {
        static final Field FURNACE_ITEMS = field(AbstractFurnaceBlockEntity.class, "items");
        static final Field COOKING_TIMER = field(AbstractFurnaceBlockEntity.class, "cookingTimer");
        static final Field COOKING_TOTAL = field(AbstractFurnaceBlockEntity.class, "cookingTotalTime");
        static final Method TOTAL_COOK_TIME = method(AbstractFurnaceBlockEntity.class, "getTotalCookTime", ServerLevel.class, AbstractFurnaceBlockEntity.class);
        static final Field SHELF_ITEMS = field(ChiseledBookShelfBlockEntity.class, "items");
        static final Field LAST_SLOT = field(ChiseledBookShelfBlockEntity.class, "lastInteractedSlot");
        static final Method UPDATE_STATE = method(ChiseledBookShelfBlockEntity.class, "updateState", int.class);
        static final Field RECORD = field(JukeboxBlockEntity.class, "item");

        static Field field(Class<?> c, String name) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Embroidery: " + c.getSimpleName() + " has no " + name, e);
            }
        }

        static Method method(Class<?> c, String name, Class<?>... args) {
            try {
                Method m = c.getDeclaredMethod(name, args);
                m.setAccessible(true);
                return m;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Embroidery: " + c.getSimpleName() + " has no " + name, e);
            }
        }
    }

    /** Where Fabric injects at the head of a furnace's setItem: set quietly, says whether it did. */
    @SuppressWarnings("unchecked")
    public static boolean furnaceSet(Object furnace, int slot, Object stack) {
        if (!Spools.quiet(furnace)) {
            return false;
        }
        try {
            ((NonNullList<ItemStack>) Inside.FURNACE_ITEMS.get(furnace)).set(slot, (ItemStack) stack);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        return true;
    }

    /** At the head of a chiseled bookshelf's setItem. */
    @SuppressWarnings("unchecked")
    public static boolean bookshelfSet(Object shelf, int slot, Object stack) {
        if (!Spools.quiet(shelf)) {
            return false;
        }
        try {
            ((NonNullList<ItemStack>) Inside.SHELF_ITEMS.get(shelf)).set(slot, (ItemStack) stack);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        return true;
    }

    /** At the head of a jukebox's setTheItem. */
    public static boolean jukeboxSet(Object jukebox, Object stack) {
        if (!Spools.quiet(jukebox)) {
            return false;
        }
        try {
            Inside.RECORD.set(jukebox, stack);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        return true;
    }

    /** A slot of {@code container} changed in {@code transaction}. */
    static void transferred(Container container, int slot, TransactionContext transaction) {
        if (container instanceof ChiseledBookShelfBlockEntity shelf) {
            SnapshotParticipant<Integer> last;
            synchronized (SHELVES) {
                last = SHELVES.computeIfAbsent(shelf, LastSlot::new);
            }
            last.updateSnapshots(transaction);
            try {
                Inside.LAST_SLOT.setInt(shelf, slot);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** The outer transaction committed: what the container would have done as its slot was set. */
    static void committed(Container container, int slot, ItemStack original, ItemStack current) {
        if (container instanceof AbstractFurnaceBlockEntity furnace && slot == 0) {
            boolean same = !current.isEmpty() && ItemStack.isSameItemSameComponents(current, original);
            if (!same && furnace.getLevel() instanceof ServerLevel level) {
                try {
                    Inside.COOKING_TOTAL.setInt(furnace, (int) Inside.TOTAL_COOK_TIME.invoke(null, level, furnace));
                    Inside.COOKING_TIMER.setInt(furnace, 0);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            }
        } else if (container instanceof JukeboxBlockEntity jukebox) {
            jukebox.setTheItem(current);
        }
    }

    /** A bookshelf's last touched slot, as a transaction participant: the shelf updated once it commits. */
    private static final class LastSlot extends SnapshotParticipant<Integer> {
        private final ChiseledBookShelfBlockEntity shelf;

        LastSlot(ChiseledBookShelfBlockEntity shelf) {
            this.shelf = shelf;
        }

        @Override
        protected Integer createSnapshot() {
            try {
                return Inside.LAST_SLOT.getInt(shelf);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        protected void readSnapshot(Integer snapshot) {
            try {
                Inside.LAST_SLOT.setInt(shelf, snapshot);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        protected void onFinalCommit() {
            try {
                Inside.UPDATE_STATE.invoke(shelf, Inside.LAST_SLOT.getInt(shelf));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
