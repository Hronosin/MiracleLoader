package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.PlayerInventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Fabric API's player inventory storage: the hands first, then stacking; drops made once committed. */
final class Pockets extends Spools implements PlayerInventoryStorage {

    private final Inventory inventory;
    private final Drops drops = new Drops();

    Pockets(Inventory inventory) {
        super(inventory);
        this.inventory = inventory;
    }

    @Override
    public long insert(ItemVariant resource, long maxAmount, TransactionContext transaction) {
        return offer(resource, maxAmount, transaction);
    }

    @Override
    public long offer(ItemVariant resource, long amount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(resource, amount);
        long initial = amount;
        List<SingleSlotStorage<ItemVariant>> main = getSlots().subList(0, Inventory.INVENTORY_SIZE);
        for (InteractionHand hand : InteractionHand.values()) {
            SingleSlotStorage<ItemVariant> handSlot = getHandSlot(hand);
            if (handSlot.getResource().equals(resource)) {
                amount -= handSlot.insert(resource, amount, transaction);
                if (amount == 0) {
                    return initial;
                }
            }
        }
        amount -= StorageUtil.insertStacking(main, resource, amount, transaction);
        return initial - amount;
    }

    @Override
    public void drop(ItemVariant variant, long amount, boolean throwRandomly, boolean retainOwnership, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(variant, amount);
        if (amount > 0 && !inventory.player.level().isClientSide()) {
            drops.add(variant, amount, throwRandomly, retainOwnership, transaction);
        }
    }

    @Override
    public SingleSlotStorage<ItemVariant> getHandSlot(InteractionHand hand) {
        if (Objects.requireNonNull(hand) == InteractionHand.MAIN_HAND) {
            if (Inventory.isHotbarSlot(inventory.getSelectedSlot())) {
                return getSlot(inventory.getSelectedSlot());
            }
            throw new RuntimeException("Unexpected player selected slot: " + inventory.getSelectedSlot());
        } else if (hand == InteractionHand.OFF_HAND) {
            return getSlot(Inventory.SLOT_OFFHAND);
        }
        throw new UnsupportedOperationException("Unknown hand: " + hand);
    }

    @Override
    public String toString() {
        return "PlayerInventoryStorage[" + Hems.forInventory(inventory) + "]";
    }

    private record Drop(ItemVariant key, long amount, boolean throwRandomly, boolean retainOwnership) {
    }

    /** The drops asked for, kept until the outer transaction commits. */
    private final class Drops extends SnapshotParticipant<Integer> {
        final List<Drop> entries = new ArrayList<>();

        void add(ItemVariant variant, long amount, boolean throwRandomly, boolean retainOwnership, TransactionContext transaction) {
            updateSnapshots(transaction);
            entries.add(new Drop(variant, amount, throwRandomly, retainOwnership));
        }

        @Override
        protected Integer createSnapshot() {
            return entries.size();
        }

        @Override
        protected void readSnapshot(Integer snapshot) {
            while (entries.size() > snapshot) {
                entries.remove(entries.size() - 1);
            }
        }

        @Override
        protected void onFinalCommit() {
            for (Drop drop : entries) {
                long left = drop.amount();
                while (left > 0) {
                    int n = (int) Math.min(left, ItemSwatch.maxStackSize(drop.key()));
                    ItemEntity entity = inventory.player.createItemStackToDrop(drop.key().toStack(n), drop.throwRandomly(), drop.retainOwnership());
                    if (entity != null) {
                        inventory.player.level().addFreshEntity(entity);
                    }
                    left -= n;
                }
            }
            entries.clear();
        }
    }
}
