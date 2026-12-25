package net.fabricmc.fabric.api.transfer.v1.storage.base;

import io.github.hronosin.miracle.embroidery.bobbin.Bobbin;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;

import java.util.Iterator;

/** Miracle Embroidery's stand-in for Fabric API's: a storage of one slot, that is its own view. */
public interface SingleSlotStorage<T> extends SlottedStorage<T>, StorageView<T> {

    @Override
    default Iterator<StorageView<T>> iterator() {
        return Bobbin.once(this);
    }

    @Override
    default int getSlotCount() {
        return 1;
    }

    @Override
    default SingleSlotStorage<T> getSlot(int slot) {
        if (slot != 0) {
            throw new IndexOutOfBoundsException("Slot " + slot + " does not exist in a single-slot storage.");
        }
        return this;
    }
}
