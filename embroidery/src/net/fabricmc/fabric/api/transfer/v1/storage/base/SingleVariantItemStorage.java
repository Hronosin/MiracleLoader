package net.fabricmc.fabric.api.transfer.v1.storage.base;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.TransferVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.item.Item;

/**
 * Miracle Embroidery's stand-in for Fabric API's: one slot of one variant kept in an item's own
 * components, each change an exchange of the item in its context.
 */
public abstract class SingleVariantItemStorage<T extends TransferVariant<?>> implements SingleSlotStorage<T> {

    private final ContainerItemContext context;
    private final Item item;

    public SingleVariantItemStorage(ContainerItemContext context) {
        this.context = context;
        this.item = context.getItemVariant().getItem();
    }

    protected abstract T getBlankResource();

    protected abstract T getResource(ItemVariant currentVariant);

    protected abstract long getAmount(ItemVariant currentVariant);

    protected abstract long getCapacity(T variant);

    /** The item as it is to be once it holds {@code newAmount} of {@code newResource}. */
    protected abstract ItemVariant getUpdatedVariant(ItemVariant currentVariant, T newResource, long newAmount);

    protected boolean canInsert(T resource) {
        return true;
    }

    protected boolean canExtract(T resource) {
        return true;
    }

    private boolean tryUpdateStorage(T newResource, long newAmount, TransactionContext transaction) {
        ItemVariant updated = getUpdatedVariant(context.getItemVariant(), newResource, newAmount);
        return context.exchange(updated, 1, transaction) == 1;
    }

    @Override
    public boolean supportsInsertion() {
        return context.getItemVariant().isOf(item);
    }

    @Override
    public long insert(T insertedResource, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(insertedResource, maxAmount);
        if (!canInsert(insertedResource) || !context.getItemVariant().isOf(item)) {
            return 0;
        }
        long currentAmount = getAmount(context.getItemVariant());
        T currentResource = getResource(context.getItemVariant());
        long inserted = 0;
        if (currentResource.isBlank() || currentAmount == 0) {
            inserted = Math.min(maxAmount, getCapacity(insertedResource));
        } else if (currentResource.equals(insertedResource)) {
            inserted = Math.min(maxAmount, getCapacity(insertedResource) - currentAmount);
        }
        if (inserted > 0 && tryUpdateStorage(insertedResource, currentAmount + inserted, transaction)) {
            return inserted;
        }
        return 0;
    }

    @Override
    public boolean supportsExtraction() {
        return context.getItemVariant().isOf(item);
    }

    @Override
    public long extract(T extractedResource, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(extractedResource, maxAmount);
        if (!canExtract(extractedResource) || !context.getItemVariant().isOf(item)) {
            return 0;
        }
        long currentAmount = getAmount(context.getItemVariant());
        T currentResource = getResource(context.getItemVariant());
        long extracted = 0;
        if (currentResource.equals(extractedResource)) {
            extracted = Math.min(maxAmount, currentAmount);
        }
        if (extracted > 0 && tryUpdateStorage(extractedResource, currentAmount - extracted, transaction)) {
            return extracted;
        }
        return 0;
    }

    @Override
    public boolean isResourceBlank() {
        return getResource().isBlank();
    }

    @Override
    public T getResource() {
        return context.getItemVariant().isOf(item) ? getResource(context.getItemVariant()) : getBlankResource();
    }

    @Override
    public long getAmount() {
        return context.getItemVariant().isOf(item) ? getAmount(context.getItemVariant()) : 0;
    }

    @Override
    public long getCapacity() {
        return context.getItemVariant().isOf(item) ? getCapacity(getResource()) : 0;
    }

    @Override
    public String toString() {
        return "SingleVariantItemStorage[" + context + "/" + item + "]";
    }
}
