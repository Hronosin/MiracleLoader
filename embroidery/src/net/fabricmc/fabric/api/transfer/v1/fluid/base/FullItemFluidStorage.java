package net.fabricmc.fabric.api.transfer.v1.fluid.base;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.ExtractionOnlyStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.item.Item;

import java.util.function.Function;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a full item whose fluid comes out all at once,
 * leaving the empty item (as a water bucket gives its bucket of water).
 */
public final class FullItemFluidStorage implements ExtractionOnlyStorage<FluidVariant>, SingleSlotStorage<FluidVariant> {

    private final ContainerItemContext context;
    private final Item fullItem;
    private final Function<ItemVariant, ItemVariant> fullToEmptyMapping;
    private final FluidVariant containedFluid;
    private final long containedAmount;

    public FullItemFluidStorage(ContainerItemContext context, Item emptyItem, FluidVariant containedFluid, long containedAmount) {
        this(context, full -> ItemVariant.of(emptyItem, full.getComponentsPatch()), containedFluid, containedAmount);
    }

    public FullItemFluidStorage(ContainerItemContext context, Function<ItemVariant, ItemVariant> fullToEmptyMapping, FluidVariant containedFluid,
            long containedAmount) {
        StoragePreconditions.notBlankNotNegative(containedFluid, containedAmount);
        this.context = context;
        this.fullItem = context.getItemVariant().getItem();
        this.fullToEmptyMapping = fullToEmptyMapping;
        this.containedFluid = containedFluid;
        this.containedAmount = containedAmount;
    }

    @Override
    public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(resource, maxAmount);
        if (!context.getItemVariant().isOf(fullItem)) {
            return 0;
        }
        if (resource.equals(containedFluid) && maxAmount >= containedAmount) {
            ItemVariant empty = fullToEmptyMapping.apply(context.getItemVariant());
            if (context.exchange(empty, 1, transaction) == 1) {
                return containedAmount;
            }
        }
        return 0;
    }

    @Override
    public boolean isResourceBlank() {
        return getResource().isBlank();
    }

    @Override
    public FluidVariant getResource() {
        return context.getItemVariant().isOf(fullItem) ? containedFluid : FluidVariant.blank();
    }

    @Override
    public long getAmount() {
        return context.getItemVariant().isOf(fullItem) ? containedAmount : 0;
    }

    @Override
    public long getCapacity() {
        return getAmount();
    }

    @Override
    public String toString() {
        return "FullItemFluidStorage[context=%s, fluid=%s, amount=%d]".formatted(context, containedFluid, containedAmount);
    }
}
