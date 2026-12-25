package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.component.DataComponentPatch;

import java.util.AbstractList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The thread Fabric API's transfer module is wound on: what its api classes share (the empty
 * storage, the versions), and the module's start, wound once, the first time it's needed.
 */
public final class Bobbin {

    /** The versions storages without their own hand out. */
    public static final AtomicLong VERSION = new AtomicLong();

    /** The storage that takes nothing and has nothing. */
    public static final Storage<Object> EMPTY = new Storage<>() {
        @Override
        public boolean supportsInsertion() {
            return false;
        }

        @Override
        public long insert(Object resource, long maxAmount, TransactionContext transaction) {
            return 0;
        }

        @Override
        public boolean supportsExtraction() {
            return false;
        }

        @Override
        public long extract(Object resource, long maxAmount, TransactionContext transaction) {
            return 0;
        }

        @Override
        public Iterator<StorageView<Object>> iterator() {
            return Collections.emptyIterator();
        }

        @Override
        public long getVersion() {
            return 0;
        }

        @Override
        public String toString() {
            return "EmptyStorage";
        }
    };

    private static final java.util.concurrent.atomic.AtomicBoolean WOUND = new java.util.concurrent.atomic.AtomicBoolean();

    private Bobbin() {
    }

    /**
     * The module's start, as Fabric's TransferApiImpl does it at its entrypoint: the vanilla
     * cauldrons, buckets, bottles and potions, fluid attributes, the composter, containers, shulker
     * boxes and bundles. Embroidery has no entrypoint of its own: the api classes wind it the
     * first time one is used (their own fields set by then), so it's there before any mod's
     * registrations. Once; a thread that finds it winding goes on (no lock to wait on).
     */
    public static void wind() {
        if (WOUND.compareAndSet(false, true)) {
            Winding.wind();
        }
    }

    /** An iterator over just {@code only}. */
    public static <T> Iterator<T> once(T only) {
        return new Iterator<>() {
            boolean left = true;

            @Override
            public boolean hasNext() {
                return left;
            }

            @Override
            public T next() {
                if (!left) {
                    throw new NoSuchElementException();
                }
                left = false;
                return only;
            }
        };
    }

    /** A slotted storage's slots, as a list that follows it. */
    public static <T> List<SingleSlotStorage<T>> slotsOf(SlottedStorage<T> storage) {
        return new AbstractList<>() {
            @Override
            public SingleSlotStorage<T> get(int index) {
                return storage.getSlot(index);
            }

            @Override
            public int size() {
                return storage.getSlotCount();
            }
        };
    }

    /** {@code base} with {@code changes} over it: what either sets, the later winning; what either removes. */
    public static DataComponentPatch merge(DataComponentPatch base, DataComponentPatch changes) {
        DataComponentPatch.Builder builder = DataComponentPatch.builder();
        for (DataComponentPatch patch : new DataComponentPatch[] {base, changes}) {
            DataComponentPatch.SplitResult split = patch.split();
            builder.set(split.added());
            split.removed().forEach(builder::remove);
        }
        return builder.build();
    }
}
