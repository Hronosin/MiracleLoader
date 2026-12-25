package net.fabricmc.fabric.api.transfer.v1.storage;

import io.github.hronosin.miracle.embroidery.bobbin.Bobbin;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;

import java.util.Iterator;

/**
 * Miracle Embroidery's stand-in for Fabric API's: something resources of type {@code T} go into
 * and come out of, inside a transaction; its contents seen as views.
 */
public interface Storage<T> extends Iterable<StorageView<T>> {

    /** A storage that takes nothing and has nothing. */
    @SuppressWarnings("unchecked")
    static <T> Storage<T> empty() {
        return (Storage<T>) Bobbin.EMPTY;
    }

    default boolean supportsInsertion() {
        return true;
    }

    /** Puts up to {@code maxAmount} of {@code resource} in; says how much went. */
    long insert(T resource, long maxAmount, TransactionContext transaction);

    default boolean supportsExtraction() {
        return true;
    }

    /** Takes up to {@code maxAmount} of {@code resource} out; says how much came. */
    long extract(T resource, long maxAmount, TransactionContext transaction);

    @Override
    Iterator<StorageView<T>> iterator();

    /** The views that hold something. */
    default Iterator<StorageView<T>> nonEmptyIterator() {
        return com.google.common.collect.Iterators.filter(iterator(), view -> view.getAmount() > 0 && !view.isResourceBlank());
    }

    default Iterable<StorageView<T>> nonEmptyViews() {
        return this::nonEmptyIterator;
    }

    /** A number that changes whenever the contents might have; never during a transaction. */
    default long getVersion() {
        if (Transaction.isOpen()) {
            throw new IllegalStateException("getVersion() may not be called during a transaction.");
        }
        return Bobbin.VERSION.getAndIncrement();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static <T> Class<Storage<T>> asClass() {
        return (Class<Storage<T>>) (Class) Storage.class;
    }
}
