package net.fabricmc.fabric.api.transfer.v1.item.base;

import io.github.hronosin.miracle.embroidery.bobbin.ItemSwatch;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.world.item.ItemStack;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a slot kept as an item stack somewhere. The
 * snapshot is the stack itself, a copy put in its place, so the first stack comes back if aborted.
 */
public abstract class SingleStackStorage extends SnapshotParticipant<ItemStack> implements SingleSlotStorage<ItemVariant> {

    protected abstract ItemStack getStack();

    protected abstract void setStack(ItemStack stack);

    protected boolean canInsert(ItemVariant itemVariant) {
        return true;
    }

    protected boolean canExtract(ItemVariant itemVariant) {
        return true;
    }

    /** How many of {@code itemVariant} fit: its max stack size. */
    protected int getCapacity(ItemVariant itemVariant) {
        return ItemSwatch.maxStackSize(itemVariant);
    }

    @Override
    public boolean isResourceBlank() {
        return getStack().isEmpty();
    }

    @Override
    public ItemVariant getResource() {
        return ItemVariant.of(getStack());
    }

    @Override
    public long getAmount() {
        return getStack().getCount();
    }

    @Override
    public long getCapacity() {
        return getCapacity(getResource());
    }

    @Override
    public long insert(ItemVariant insertedVariant, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(insertedVariant, maxAmount);
        ItemStack stack = getStack();
        if ((insertedVariant.matches(stack) || stack.isEmpty()) && canInsert(insertedVariant)) {
            int inserted = (int) Math.min(maxAmount, getCapacity(insertedVariant) - stack.getCount());
            if (inserted > 0) {
                updateSnapshots(transaction);
                stack = getStack();
                if (stack.isEmpty()) {
                    stack = insertedVariant.toStack(inserted);
                } else {
                    stack.grow(inserted);
                }
                setStack(stack);
                return inserted;
            }
        }
        return 0;
    }

    @Override
    public long extract(ItemVariant variant, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(variant, maxAmount);
        ItemStack stack = getStack();
        if (variant.matches(stack) && canExtract(variant)) {
            int extracted = (int) Math.min(stack.getCount(), maxAmount);
            if (extracted > 0) {
                updateSnapshots(transaction);
                stack = getStack();
                stack.shrink(extracted);
                setStack(stack);
                return extracted;
            }
        }
        return 0;
    }

    @Override
    protected ItemStack createSnapshot() {
        ItemStack original = getStack();
        setStack(original.copy());
        return original;
    }

    @Override
    protected void readSnapshot(ItemStack snapshot) {
        setStack(snapshot);
    }

    @Override
    public String toString() {
        return "SingleStackStorage[" + getStack() + "]";
    }
}
