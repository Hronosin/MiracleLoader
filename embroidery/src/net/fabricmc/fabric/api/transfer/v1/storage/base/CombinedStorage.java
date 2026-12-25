package net.fabricmc.fabric.api.transfer.v1.storage.base;

import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;

import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.StringJoiner;

/** Miracle Embroidery's stand-in for Fabric API's: storages taken as one, in their order. */
public class CombinedStorage<T, S extends Storage<T>> implements Storage<T> {

    public List<S> parts;

    public CombinedStorage(List<S> parts) {
        this.parts = parts;
    }

    @Override
    public boolean supportsInsertion() {
        for (S part : parts) {
            if (part.supportsInsertion()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public long insert(T resource, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notNegative(maxAmount);
        long amount = 0;
        for (S part : parts) {
            amount += part.insert(resource, maxAmount - amount, transaction);
            if (amount == maxAmount) {
                break;
            }
        }
        return amount;
    }

    @Override
    public boolean supportsExtraction() {
        for (S part : parts) {
            if (part.supportsExtraction()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public long extract(T resource, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notNegative(maxAmount);
        long amount = 0;
        for (S part : parts) {
            amount += part.extract(resource, maxAmount - amount, transaction);
            if (amount == maxAmount) {
                break;
            }
        }
        return amount;
    }

    @Override
    public Iterator<StorageView<T>> iterator() {
        return new Iterator<>() {
            final Iterator<S> partIterator = parts.iterator();
            Iterator<? extends StorageView<T>> current = advance();

            private Iterator<? extends StorageView<T>> advance() {
                while (partIterator.hasNext()) {
                    Iterator<? extends StorageView<T>> next = partIterator.next().iterator();
                    if (next.hasNext()) {
                        return next;
                    }
                }
                return null;
            }

            @Override
            public boolean hasNext() {
                return current != null && current.hasNext();
            }

            @Override
            public StorageView<T> next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                StorageView<T> view = current.next();
                if (!current.hasNext()) {
                    current = advance();
                }
                return view;
            }
        };
    }

    @Override
    public String toString() {
        StringJoiner joiner = new StringJoiner(",");
        for (S part : parts) {
            joiner.add(part.toString());
        }
        return "CombinedStorage[" + joiner + "]";
    }
}
