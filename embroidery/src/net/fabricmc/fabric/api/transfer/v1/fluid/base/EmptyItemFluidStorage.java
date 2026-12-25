package net.fabricmc.fabric.api.transfer.v1.fluid.base;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.BlankVariantView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.InsertionOnlyStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;

import java.util.Iterator;
import java.util.function.Function;

/**
 * Miracle Embroidery's stand-in for Fabric API's: an empty item that takes exactly one amount of
 * one fluid, becoming the full item (as an empty bucket takes a bucket of water).
 */
public final class EmptyItemFluidStorage implements InsertionOnlyStorage<FluidVariant> {

    private final ContainerItemContext context;
    private final Item emptyItem;
    private final Function<ItemVariant, ItemVariant> emptyToFullMapping;
    private final Fluid insertableFluid;
    private final long insertableAmount;
    private final StorageView<FluidVariant> blankView;

    public EmptyItemFluidStorage(ContainerItemContext context, Item fullItem, Fluid insertableFluid, long insertableAmount) {
        this(context, empty -> ItemVariant.of(fullItem, empty.getComponentsPatch()), insertableFluid, insertableAmount);
    }

    public EmptyItemFluidStorage(ContainerItemContext context, Function<ItemVariant, ItemVariant> emptyToFullMapping, Fluid insertableFluid,
            long insertableAmount) {
        StoragePreconditions.notNegative(insertableAmount);
        this.context = context;
        this.emptyItem = context.getItemVariant().getItem();
        this.emptyToFullMapping = emptyToFullMapping;
        this.insertableFluid = insertableFluid;
        this.insertableAmount = insertableAmount;
        this.blankView = new BlankVariantView<>(FluidVariant.blank(), insertableAmount);
    }

    @Override
    public long insert(FluidVariant resource, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(resource, maxAmount);
        if (!context.getItemVariant().isOf(emptyItem)) {
            return 0;
        }
        if (resource.isOf(insertableFluid) && maxAmount >= insertableAmount) {
            ItemVariant full = emptyToFullMapping.apply(context.getItemVariant());
            if (context.exchange(full, 1, transaction) == 1) {
                return insertableAmount;
            }
        }
        return 0;
    }

    @Override
    public Iterator<StorageView<FluidVariant>> iterator() {
        return io.github.hronosin.miracle.embroidery.bobbin.Bobbin.once(blankView);
    }

    @Override
    public String toString() {
        return "EmptyItemFluidStorage[context=%s, insertableFluid=%s, insertableAmount=%d]".formatted(context, insertableFluid, insertableAmount);
    }
}
