package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;

/** 26.4: a dropper puts into a container by a behaviour of its own, which answers with a result. */
public final class Spouts {

    /**
     * The dropper's behaviour with no container before it: one item into the storage there,
     * succeeding with what's left, or stopping if it won't take it; null if there's no storage.
     */
    public static Object dispense(Object block, Object dispensed) {
        BlockSource source = (BlockSource) block;
        ItemStack stack = (ItemStack) dispensed;
        Direction direction = source.state().getValue(DispenserBlock.FACING);
        Storage<ItemVariant> target = ItemStorage.SIDED.find(source.level(), source.pos().relative(direction), direction.getOpposite());
        if (target == null) {
            return null;
        }
        try (Transaction transaction = Transaction.openOuter()) {
            if (target.insert(ItemVariant.of(stack), 1, transaction) == 1) {
                ItemStack left = stack.copy();
                left.shrink(1);
                transaction.commit();
                return DispenseBehavior.DispenseResult.success(left);
            }
        }
        return DispenseBehavior.DispenseResult.stoppingFailure();
    }
}
