package net.fabricmc.fabric.api.transfer.v1.storage.base;

import com.google.common.collect.Iterators;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;

import java.util.Iterator;
import java.util.function.Supplier;

/** Miracle Embroidery's stand-in for Fabric API's: another storage, with what may go in and out of it filtered. */
public abstract class FilteringStorage<T> implements Storage<T> {

    protected final Supplier<Storage<T>> backingStorage;

    public static <T> Storage<T> insertOnlyOf(Storage<T> backingStorage) {
        return of(backingStorage, true, false);
    }

    public static <T> Storage<T> extractOnlyOf(Storage<T> backingStorage) {
        return of(backingStorage, false, true);
    }

    public static <T> Storage<T> readOnlyOf(Storage<T> backingStorage) {
        return of(backingStorage, false, false);
    }

    /** The storage itself if both are allowed; else one that refuses what isn't. */
    public static <T> Storage<T> of(Storage<T> backingStorage, boolean allowInsert, boolean allowExtract) {
        if (allowInsert && allowExtract) {
            return backingStorage;
        }
        return new FilteringStorage<>(backingStorage) {
            @Override
            protected boolean canInsert(T resource) {
                return allowInsert;
            }

            @Override
            protected boolean canExtract(T resource) {
                return allowExtract;
            }

            @Override
            public boolean supportsInsertion() {
                return allowInsert && super.supportsInsertion();
            }

            @Override
            public boolean supportsExtraction() {
                return allowExtract && super.supportsExtraction();
            }
        };
    }

    public FilteringStorage(Storage<T> backingStorage) {
        this(() -> backingStorage);
    }

    public FilteringStorage(Supplier<Storage<T>> backingStorage) {
        this.backingStorage = backingStorage;
    }

    protected boolean canInsert(T resource) {
        return true;
    }

    protected boolean canExtract(T resource) {
        return true;
    }

    @Override
    public boolean supportsInsertion() {
        return backingStorage.get().supportsInsertion();
    }

    @Override
    public long insert(T resource, long maxAmount, TransactionContext transaction) {
        return canInsert(resource) ? backingStorage.get().insert(resource, maxAmount, transaction) : 0;
    }

    @Override
    public boolean supportsExtraction() {
        return backingStorage.get().supportsExtraction();
    }

    @Override
    public long extract(T resource, long maxAmount, TransactionContext transaction) {
        return canExtract(resource) ? backingStorage.get().extract(resource, maxAmount, transaction) : 0;
    }

    @Override
    public Iterator<StorageView<T>> iterator() {
        return Iterators.transform(backingStorage.get().iterator(), FilteringView::new);
    }

    @Override
    public long getVersion() {
        return backingStorage.get().getVersion();
    }

    @Override
    public String toString() {
        return "FilteringStorage[" + backingStorage.get() + "/" + backingStorage + "]";
    }

    /** A view of the backing storage, taken out of only as the filter allows. */
    private class FilteringView implements StorageView<T> {
        private final StorageView<T> backingView;

        FilteringView(StorageView<T> backingView) {
            this.backingView = backingView;
        }

        @Override
        public long extract(T resource, long maxAmount, TransactionContext transaction) {
            return canExtract(resource) ? backingView.extract(resource, maxAmount, transaction) : 0;
        }

        @Override
        public boolean isResourceBlank() {
            return backingView.isResourceBlank();
        }

        @Override
        public T getResource() {
            return backingView.getResource();
        }

        @Override
        public long getAmount() {
            return backingView.getAmount();
        }

        @Override
        public long getCapacity() {
            return backingView.getCapacity();
        }

        @Override
        public StorageView<T> getUnderlyingView() {
            return backingView.getUnderlyingView();
        }
    }
}
