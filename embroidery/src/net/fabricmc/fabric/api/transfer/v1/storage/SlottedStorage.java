package net.fabricmc.fabric.api.transfer.v1.storage;

import io.github.hronosin.miracle.embroidery.bobbin.Bobbin;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;

import java.util.List;

/** Miracle Embroidery's stand-in for Fabric API's: a storage of numbered slots. */
public interface SlottedStorage<T> extends Storage<T> {

    int getSlotCount();

    SingleSlotStorage<T> getSlot(int slot);

    /** The slots, as a list that follows the storage. */
    default List<SingleSlotStorage<T>> getSlots() {
        return Bobbin.slotsOf(this);
    }
}
