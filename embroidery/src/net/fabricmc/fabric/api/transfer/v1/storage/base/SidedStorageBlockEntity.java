package net.fabricmc.fabric.api.transfer.v1.storage.base;

import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.Direction;

/** Miracle Embroidery's stand-in for Fabric API's: a block entity that says its own storages, by side (a fallback of the lookups asks it). */
public interface SidedStorageBlockEntity {

    default Storage<FluidVariant> getFluidStorage(Direction side) {
        return null;
    }

    default Storage<ItemVariant> getItemStorage(Direction side) {
        return null;
    }
}
