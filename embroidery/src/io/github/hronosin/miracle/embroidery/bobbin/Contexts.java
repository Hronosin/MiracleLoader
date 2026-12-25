package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.PlayerInventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleVariantStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Fabric API's item contexts: a constant item, a creative player's, a player's slot, a lone slot. */
public final class Contexts {

    private Contexts() {
    }

    public static ContainerItemContext constant(ItemVariant variant, long amount) {
        return new Constant(variant, amount);
    }

    public static ContainerItemContext creative(ItemVariant variant, long amount, Player player) {
        return new Creative(variant, amount, player);
    }

    public static ContainerItemContext player(Player player, InteractionHand hand) {
        PlayerInventoryStorage inventory = PlayerInventoryStorage.of(player);
        return new OfPlayer(inventory, inventory.getHandSlot(hand));
    }

    public static ContainerItemContext player(Player player, SingleSlotStorage<ItemVariant> slot) {
        return new OfPlayer(PlayerInventoryStorage.of(player), slot);
    }

    public static ContainerItemContext slot(SingleSlotStorage<ItemVariant> slot) {
        return new Lone(Objects.requireNonNull(slot));
    }

    /** An item that stays: taking from it takes nothing away, putting in it puts nothing. */
    private static class Constant implements ContainerItemContext {
        private final SingleVariantStorage<ItemVariant> slot = new SingleVariantStorage<>() {
            @Override
            protected ItemVariant getBlankVariant() {
                return ItemVariant.blank();
            }

            @Override
            protected long getCapacity(ItemVariant variant) {
                return Long.MAX_VALUE;
            }

            @Override
            public long insert(ItemVariant insertedVariant, long maxAmount, TransactionContext transaction) {
                StoragePreconditions.notBlankNotNegative(insertedVariant, maxAmount);
                return 0;
            }

            @Override
            public long extract(ItemVariant extractedVariant, long maxAmount, TransactionContext transaction) {
                StoragePreconditions.notBlankNotNegative(extractedVariant, maxAmount);
                return maxAmount;
            }
        };

        Constant(ItemVariant variant, long amount) {
            slot.variant = variant;
            slot.amount = amount;
        }

        @Override
        public SingleSlotStorage<ItemVariant> getMainSlot() {
            return slot;
        }

        @Override
        public long insertOverflow(ItemVariant itemVariant, long maxAmount, TransactionContext transaction) {
            StoragePreconditions.notBlankNotNegative(itemVariant, maxAmount);
            return maxAmount;
        }

        @Override
        public List<SingleSlotStorage<ItemVariant>> getAdditionalSlots() {
            return Collections.emptyList();
        }

        @Override
        public String toString() {
            return "ConstantContainerItemContext[%d %s]".formatted(getMainSlot().getAmount(), getMainSlot().getResource());
        }
    }

    /** A creative player's item: it stays, and what comes of it is given once, if the inventory has none like it. */
    private static final class Creative extends Constant {
        private final PlayerInventoryStorage inventory;

        Creative(ItemVariant variant, long amount, Player player) {
            super(variant, amount);
            this.inventory = PlayerInventoryStorage.of(player);
        }

        @Override
        public long insertOverflow(ItemVariant itemVariant, long maxAmount, TransactionContext transaction) {
            StoragePreconditions.notBlankNotNegative(itemVariant, maxAmount);
            if (maxAmount > 0) {
                boolean has = false;
                for (SingleSlotStorage<ItemVariant> slot : inventory.getSlots()) {
                    if (slot.getResource().equals(itemVariant) && slot.getAmount() > 0) {
                        has = true;
                        break;
                    }
                }
                if (!has) {
                    inventory.offer(itemVariant, 1, transaction);
                }
            }
            return maxAmount;
        }

        @Override
        public String toString() {
            return "CreativeInteractionContainerItemContext[%d %s]".formatted(getMainSlot().getAmount(), getMainSlot().getResource());
        }
    }

    /** A slot of a player's: what overflows goes to the inventory, or is dropped. */
    private static final class OfPlayer implements ContainerItemContext {
        private final PlayerInventoryStorage inventory;
        private final SingleSlotStorage<ItemVariant> slot;

        OfPlayer(PlayerInventoryStorage inventory, SingleSlotStorage<ItemVariant> slot) {
            this.inventory = inventory;
            this.slot = slot;
        }

        @Override
        public SingleSlotStorage<ItemVariant> getMainSlot() {
            return slot;
        }

        @Override
        public long insertOverflow(ItemVariant itemVariant, long maxAmount, TransactionContext transaction) {
            inventory.offerOrDrop(itemVariant, maxAmount, transaction);
            return maxAmount;
        }

        @Override
        public List<SingleSlotStorage<ItemVariant>> getAdditionalSlots() {
            return inventory.getSlots();
        }

        @Override
        public String toString() {
            return "PlayerContainerItemContext[%d %s %s/%s]".formatted(slot.getAmount(), slot.getResource(), inventory, slot);
        }
    }

    /** A slot alone: nowhere for overflow to go. */
    private static final class Lone implements ContainerItemContext {
        private final SingleSlotStorage<ItemVariant> slot;

        Lone(SingleSlotStorage<ItemVariant> slot) {
            this.slot = slot;
        }

        @Override
        public SingleSlotStorage<ItemVariant> getMainSlot() {
            return slot;
        }

        @Override
        public long insertOverflow(ItemVariant itemVariant, long maxAmount, TransactionContext transaction) {
            return 0;
        }

        @Override
        public List<SingleSlotStorage<ItemVariant>> getAdditionalSlots() {
            return Collections.emptyList();
        }

        @Override
        public String toString() {
            return "SingleSlotContainerItemContext[%d %s %s]".formatted(slot.getAmount(), slot.getResource(), slot);
        }
    }
}
