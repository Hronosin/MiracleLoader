package net.fabricmc.fabric.api.transfer.v1.item;

import io.github.hronosin.miracle.embroidery.bobbin.Cursor;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a player's inventory as a storage; what's
 * given goes to the hands first if they hold it, then stacks; what doesn't fit can be dropped.
 */
public interface PlayerInventoryStorage extends ContainerStorage {

    static PlayerInventoryStorage of(Player player) {
        return of(player.getInventory());
    }

    static PlayerInventoryStorage of(Inventory inventory) {
        return (PlayerInventoryStorage) ContainerStorage.of(inventory, null);
    }

    /** What a menu's cursor holds, as a slot. */
    static SingleSlotStorage<ItemVariant> getCursorStorage(AbstractContainerMenu menu) {
        return Cursor.of(menu);
    }

    /** As {@link #offer}. */
    @Override
    long insert(ItemVariant resource, long maxAmount, TransactionContext transaction);

    /** Offers what fits, and drops the rest once the transaction commits. */
    default void offerOrDrop(ItemVariant variant, long amount, TransactionContext transaction) {
        long offered = offer(variant, amount, transaction);
        drop(variant, amount - offered, transaction);
    }

    /** Puts in the hands that hold the same, then stacks in the main inventory, then in any slot of it. */
    long offer(ItemVariant variant, long amount, TransactionContext transaction);

    /** Drops the items, as the player would, once the transaction commits; not on a client. */
    void drop(ItemVariant variant, long amount, boolean throwRandomly, boolean retainOwnership, TransactionContext transaction);

    default void drop(ItemVariant variant, long amount, boolean retainOwnership, TransactionContext transaction) {
        drop(variant, amount, false, retainOwnership, transaction);
    }

    default void drop(ItemVariant variant, long amount, TransactionContext transaction) {
        drop(variant, amount, false, transaction);
    }

    SingleSlotStorage<ItemVariant> getHandSlot(InteractionHand hand);
}
