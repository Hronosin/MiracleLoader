package net.fabricmc.fabric.api.transfer.v1.storage.base;

import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;

import java.util.List;
import java.util.StringJoiner;

/** Miracle Embroidery's stand-in for Fabric API's: slotted storages taken as one, their slots numbered on. */
public class CombinedSlottedStorage<T, S extends SlottedStorage<T>> extends CombinedStorage<T, S> implements SlottedStorage<T> {

    public CombinedSlottedStorage(List<S> parts) {
        super(parts);
    }

    @Override
    public int getSlotCount() {
        int count = 0;
        for (S part : parts) {
            count += part.getSlotCount();
        }
        return count;
    }

    @Override
    public SingleSlotStorage<T> getSlot(int slot) {
        int at = slot;
        for (S part : parts) {
            if (at < part.getSlotCount()) {
                return part.getSlot(at);
            }
            at -= part.getSlotCount();
        }
        throw new IndexOutOfBoundsException("Slot " + slot + " is out of bounds. This storage has size " + getSlotCount());
    }

    @Override
    public String toString() {
        StringJoiner joiner = new StringJoiner(",");
        for (S part : parts) {
            joiner.add(part.toString());
        }
        return "CombinedSlottedStorage[" + joiner + "]";
    }
}
