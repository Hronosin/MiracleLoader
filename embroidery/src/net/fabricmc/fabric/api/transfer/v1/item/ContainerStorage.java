package net.fabricmc.fabric.api.transfer.v1.item;

import io.github.hronosin.miracle.embroidery.bobbin.Spools;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;

import java.util.List;
import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a container's slots as storages, changes kept
 * only if their transaction commits, the container told it changed once it has.
 */
public interface ContainerStorage extends SlottedStorage<ItemVariant> {

    /** The container's storage; with a side, a worldly container's slots for that face only. */
    static ContainerStorage of(Container container, Direction direction) {
        Objects.requireNonNull(container, "Null container is not supported.");
        return Spools.of(container, direction);
    }

    @Override
    List<SingleSlotStorage<ItemVariant>> getSlots();

    @Override
    default int getSlotCount() {
        return getSlots().size();
    }

    @Override
    default SingleSlotStorage<ItemVariant> getSlot(int slot) {
        return getSlots().get(slot);
    }
}
