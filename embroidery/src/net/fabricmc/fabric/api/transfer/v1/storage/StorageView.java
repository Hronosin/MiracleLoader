package net.fabricmc.fabric.api.transfer.v1.storage;

import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;

/** Miracle Embroidery's stand-in for Fabric API's: what one part of a storage holds, and taking it out. */
public interface StorageView<T> {

    long extract(T resource, long maxAmount, TransactionContext transaction);

    boolean isResourceBlank();

    T getResource();

    long getAmount();

    long getCapacity();

    /** The view this one shows, if it shows another's; itself if not. */
    default StorageView<T> getUnderlyingView() {
        return this;
    }
}
