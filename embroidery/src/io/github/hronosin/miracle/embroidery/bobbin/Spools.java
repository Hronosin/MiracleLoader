package io.github.hronosin.miracle.embroidery.bobbin;

import com.google.common.collect.MapMaker;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Fabric API's container storages: one per container (kept while it's used), its slots as stacks
 * swapped for copies before the first change, the container told it changed once the outer
 * transaction commits. While a slot is set, the container's own reactions (its setChanged, a
 * furnace's restart, a jukebox's record) are held back, as Fabric holds them, and given once.
 */
public class Spools extends CombinedStorage<ItemVariant, SingleSlotStorage<ItemVariant>> implements ContainerStorage {

    private static final Map<Container, Spools> STORAGES = new MapMaker().weakValues().makeMap();
    private static final ThreadLocal<Object> QUIET = new ThreadLocal<>();

    final Container container;
    final List<Spool> spools = new ArrayList<>();
    final Changed changed = new Changed();

    Spools(Container container) {
        super(Collections.emptyList());
        this.container = container;
    }

    public static ContainerStorage of(Container container, Direction direction) {
        Spools storage = STORAGES.computeIfAbsent(container, c -> c instanceof Inventory inventory ? new Pockets(inventory) : new Spools(c));
        storage.resize();
        if (container instanceof WorldlyContainer && direction != null) {
            return new Sided(storage, direction);
        }
        return storage;
    }

    /** Whether {@code container} is being set by a storage, its reactions held back. */
    public static boolean quiet(Object container) {
        return QUIET.get() == container;
    }

    /** Whether Fabric holds back a container's reactions while it's set, and gives them once. */
    static boolean special(Container c) {
        return c instanceof SimpleContainer || c instanceof BaseContainerBlockEntity || c instanceof ChiseledBookShelfBlockEntity
                || c instanceof JukeboxBlockEntity || c instanceof ShelfBlockEntity;
    }

    @Override
    public List<SingleSlotStorage<ItemVariant>> getSlots() {
        return parts;
    }

    private void resize() {
        int size = container.getContainerSize();
        if (size != parts.size()) {
            while (spools.size() < size) {
                spools.add(new Spool(this, spools.size()));
            }
            parts = Collections.unmodifiableList(spools.subList(0, size));
        }
    }

    @Override
    public String toString() {
        return "ContainerStorage[" + Hems.forInventory(container) + "]";
    }

    /** The container told it changed, once, after the outer transaction commits. */
    final class Changed extends SnapshotParticipant<Boolean> {
        @Override
        protected Boolean createSnapshot() {
            return Boolean.TRUE;
        }

        @Override
        protected void readSnapshot(Boolean snapshot) {
        }

        @Override
        protected void onFinalCommit() {
            container.setChanged();
        }
    }

    /** One slot of a container. */
    static final class Spool extends SingleStackStorage {
        private final Spools storage;
        final int slot;
        private final boolean special;
        private ItemStack lastReleased;

        Spool(Spools storage, int slot) {
            this.storage = storage;
            this.slot = slot;
            this.special = special(storage.container);
        }

        @Override
        protected ItemStack getStack() {
            return storage.container.getItem(slot);
        }

        @Override
        protected void setStack(ItemStack stack) {
            if (!special) {
                storage.container.setItem(slot, stack);
                return;
            }
            Object was = QUIET.get();
            QUIET.set(storage.container);
            try {
                storage.container.setItem(slot, stack);
            } finally {
                QUIET.set(was);
            }
        }

        @Override
        public long insert(ItemVariant insertedVariant, long maxAmount, TransactionContext transaction) {
            if (!canPlace(slot, ItemSwatch.stackOf(insertedVariant))) {
                return 0;
            }
            long inserted = super.insert(insertedVariant, maxAmount, transaction);
            if (inserted > 0) {
                Quirks.transferred(storage.container, slot, transaction);
            }
            return inserted;
        }

        private boolean canPlace(int slot, ItemStack stack) {
            if (storage.container instanceof ShulkerBoxBlockEntity box) {
                return box.canPlaceItemThroughFace(slot, stack, null);
            }
            return storage.container.canPlaceItem(slot, stack);
        }

        @Override
        public long extract(ItemVariant variant, long maxAmount, TransactionContext transaction) {
            long extracted = super.extract(variant, maxAmount, transaction);
            if (extracted > 0) {
                Quirks.transferred(storage.container, slot, transaction);
            }
            return extracted;
        }

        @Override
        public int getCapacity(ItemVariant variant) {
            Container c = storage.container;
            if (c instanceof AbstractFurnaceBlockEntity && slot == 1 && variant.isOf(Items.BUCKET)) {
                return 1;
            }
            if (c instanceof BrewingStandBlockEntity && slot < 3) {
                return 1;
            }
            return variant.isBlank() ? c.getMaxStackSize() : c.getMaxStackSize(variant.toStack());
        }

        @Override
        public void updateSnapshots(TransactionContext transaction) {
            storage.changed.updateSnapshots(transaction);
            super.updateSnapshots(transaction);
            // a double chest's other half changes too, as far as comparators know
            if (storage.container instanceof ChestBlockEntity chest && chest.getBlockState().getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                BlockPos other = chest.getBlockPos().relative(ChestBlock.getConnectedDirection(chest.getBlockState()));
                BlockEntity there = Objects.requireNonNull(chest.getLevel()).getBlockEntity(other);
                if (there instanceof ChestBlockEntity otherChest) {
                    ((Spools) ContainerStorage.of(otherChest, null)).changed.updateSnapshots(transaction);
                }
            }
        }

        @Override
        protected void releaseSnapshot(ItemStack snapshot) {
            lastReleased = snapshot;
        }

        @Override
        protected void onFinalCommit() {
            ItemStack original = lastReleased;
            ItemStack current = getStack();
            Quirks.committed(storage.container, slot, original, current);
            if (!original.isEmpty() && original.getItem() == current.getItem()) {
                // the stack that was there stays there, made what it now is: whoever holds it sees the change
                if (!Objects.equals(original.getComponentsPatch(), current.getComponentsPatch())) {
                    for (DataComponentType<?> type : original.getComponents().keySet()) {
                        original.set(type, null);
                    }
                    original.applyComponents(current.getComponents());
                }
                original.setCount(current.getCount());
                setStack(original);
            } else {
                original.setCount(0);
            }
        }

        @Override
        public String toString() {
            return "ContainerSlotWrapper[%s#%d]".formatted(Hems.forInventory(storage.container), slot);
        }
    }

    /** A worldly container's slots for one face, each asked whether the face lets the item through. */
    static final class Sided extends CombinedStorage<ItemVariant, SingleSlotStorage<ItemVariant>> implements ContainerStorage {
        private final Spools backing;

        Sided(Spools backing, Direction direction) {
            super(Collections.unmodifiableList(faceSlots(backing, direction)));
            this.backing = backing;
        }

        private static List<SingleSlotStorage<ItemVariant>> faceSlots(Spools backing, Direction direction) {
            WorldlyContainer worldly = (WorldlyContainer) backing.container;
            int[] slots = worldly.getSlotsForFace(direction);
            SingleSlotStorage<ItemVariant>[] wrapped = new FaceSpool[slots.length];
            for (int i = 0; i < slots.length; i++) {
                wrapped[i] = new FaceSpool(backing.spools.get(slots[i]), worldly, direction);
            }
            return Arrays.asList(wrapped);
        }

        @Override
        public List<SingleSlotStorage<ItemVariant>> getSlots() {
            return parts;
        }

        @Override
        public String toString() {
            return backing.toString();
        }
    }

    /** A slot of a worldly container, through one face. */
    static final class FaceSpool implements SingleSlotStorage<ItemVariant> {
        private final Spool spool;
        private final WorldlyContainer container;
        private final Direction direction;

        FaceSpool(Spool spool, WorldlyContainer container, Direction direction) {
            this.spool = spool;
            this.container = container;
            this.direction = direction;
        }

        @Override
        public long insert(ItemVariant resource, long maxAmount, TransactionContext transaction) {
            if (!container.canPlaceItemThroughFace(spool.slot, ItemSwatch.stackOf(resource), direction)) {
                return 0;
            }
            return spool.insert(resource, maxAmount, transaction);
        }

        @Override
        public long extract(ItemVariant resource, long maxAmount, TransactionContext transaction) {
            if (!container.canTakeItemThroughFace(spool.slot, ItemSwatch.stackOf(resource), direction)) {
                return 0;
            }
            return spool.extract(resource, maxAmount, transaction);
        }

        @Override
        public boolean isResourceBlank() {
            return spool.isResourceBlank();
        }

        @Override
        public ItemVariant getResource() {
            return spool.getResource();
        }

        @Override
        public long getAmount() {
            return spool.getAmount();
        }

        @Override
        public long getCapacity() {
            return spool.getCapacity();
        }

        @Override
        public StorageView<ItemVariant> getUnderlyingView() {
            return spool.getUnderlyingView();
        }

        @Override
        public String toString() {
            return "WorldlyContainerSlotWrapper[%s#%d/%s]".formatted(Hems.forInventory(container), spool.slot, direction.name());
        }
    }
}
