package net.fabricmc.fabric.api.transfer.v1.context;

import io.github.hronosin.miracle.embroidery.bobbin.Contexts;
import net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.PlayerInventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Miracle Embroidery's stand-in for Fabric API's: where an item queried for a storage sits (a
 * slot, and room for what overflows), so the storage can swap it for the changed item.
 */
public interface ContainerItemContext {

    /** The hand's item; for a creative player, one that stays as it is (new items given if there's none like them). */
    static ContainerItemContext forPlayerInteraction(Player player, InteractionHand hand) {
        if (player.hasInfiniteMaterials()) {
            return forCreativeInteraction(player, player.getItemInHand(hand));
        }
        return ofPlayerHand(player, hand);
    }

    static ContainerItemContext forCreativeInteraction(Player player, ItemStack interactingStack) {
        return Contexts.creative(ItemVariant.of(interactingStack), interactingStack.getCount(), player);
    }

    /** The hand's slot; what overflows goes to the inventory or is dropped. */
    static ContainerItemContext ofPlayerHand(Player player, InteractionHand hand) {
        return Contexts.player(player, hand);
    }

    static ContainerItemContext ofPlayerCursor(Player player, AbstractContainerMenu menu) {
        return ofPlayerSlot(player, PlayerInventoryStorage.getCursorStorage(menu));
    }

    static ContainerItemContext ofPlayerSlot(Player player, SingleSlotStorage<ItemVariant> slot) {
        return Contexts.player(player, slot);
    }

    /** Just the slot: what overflows is refused. */
    static ContainerItemContext ofSingleSlot(SingleSlotStorage<ItemVariant> slot) {
        return Contexts.slot(slot);
    }

    static ContainerItemContext withConstant(ItemStack stack) {
        return withConstant(ItemVariant.of(stack), stack.getCount());
    }

    /** An item that never changes: what's taken from it isn't, what's put in it vanishes. */
    static ContainerItemContext withConstant(ItemVariant variant, long amount) {
        StoragePreconditions.notNegative(amount);
        return Contexts.constant(variant, amount);
    }

    /** The API the current item offers, in this context; null for a blank item. */
    default <A> A find(ItemApiLookup<A, ContainerItemContext> lookup) {
        return getItemVariant().isBlank() ? null : lookup.find(getItemVariant().toStack(), this);
    }

    default ItemVariant getItemVariant() {
        return getMainSlot().getResource();
    }

    default long getAmount() {
        if (getItemVariant().isBlank()) {
            throw new IllegalStateException("Amount may not be queried when the current item variant is blank.");
        }
        return getMainSlot().getAmount();
    }

    /** Into the main slot, the rest overflowing. */
    default long insert(ItemVariant itemVariant, long maxAmount, TransactionContext transaction) {
        long inMain = getMainSlot().insert(itemVariant, maxAmount, transaction);
        return inMain + insertOverflow(itemVariant, maxAmount - inMain, transaction);
    }

    default long extract(ItemVariant itemVariant, long maxAmount, TransactionContext transaction) {
        return getMainSlot().extract(itemVariant, maxAmount, transaction);
    }

    /** Swaps up to {@code maxAmount} of the current item for {@code newVariant}, all or nothing for each. */
    default long exchange(ItemVariant newVariant, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(newVariant, maxAmount);
        try (Transaction nested = transaction.openNested()) {
            long extracted = extract(getItemVariant(), maxAmount, nested);
            if (insert(newVariant, extracted, nested) == extracted) {
                nested.commit();
                return extracted;
            }
        }
        return 0;
    }

    SingleSlotStorage<ItemVariant> getMainSlot();

    long insertOverflow(ItemVariant itemVariant, long maxAmount, TransactionContext transactionContext);

    List<SingleSlotStorage<ItemVariant>> getAdditionalSlots();
}
