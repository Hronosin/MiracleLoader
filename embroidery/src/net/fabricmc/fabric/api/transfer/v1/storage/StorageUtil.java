package net.fabricmc.fabric.api.transfer.v1.storage;

import net.fabricmc.fabric.api.transfer.v1.storage.base.ResourceAmount;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.ReportedException;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/** Miracle Embroidery's stand-in for Fabric API's: moving between storages, and asking them what they hold. */
public final class StorageUtil {

    private StorageUtil() {
    }

    /**
     * Moves up to {@code maxAmount} of what {@code filter} lets through from one storage to the
     * other, view by view, each part only if what came out went in; says how much moved.
     */
    public static <T> long move(Storage<T> from, Storage<T> to, Predicate<T> filter, long maxAmount, TransactionContext transaction) {
        Objects.requireNonNull(filter, "Filter may not be null");
        if (from == null || to == null) {
            return 0;
        }
        long moved = 0;
        try (Transaction iteration = Transaction.openNested(transaction)) {
            for (StorageView<T> view : from.nonEmptyViews()) {
                T resource = view.getResource();
                if (!filter.test(resource)) {
                    continue;
                }
                long canTake = simulateExtract(view, resource, maxAmount - moved, iteration);
                try (Transaction one = iteration.openNested()) {
                    long accepted = to.insert(resource, canTake, one);
                    if (view.extract(resource, accepted, one) == accepted) {
                        moved += accepted;
                        one.commit();
                    }
                }
                if (maxAmount == moved) {
                    iteration.commit();
                    return moved;
                }
            }
            iteration.commit();
        } catch (Exception e) {
            CrashReport report = CrashReport.forThrowable(e, "Moving resources between storages");
            CrashReportCategory details = report.addCategory("Move details");
            details.setDetail("Input storage", from::toString);
            details.setDetail("Output storage", to::toString);
            details.setDetail("Filter", filter::toString);
            details.setDetail("Max amount", maxAmount);
            details.setDetail("Transaction", transaction);
            throw new ReportedException(report);
        }
        return moved;
    }

    /** How much would go in, nothing kept. */
    public static <T> long simulateInsert(Storage<T> storage, T resource, long maxAmount, TransactionContext transaction) {
        try (Transaction simulation = Transaction.openNested(transaction)) {
            return storage.insert(resource, maxAmount, simulation);
        }
    }

    /** How much would come out, nothing kept. */
    public static <T> long simulateExtract(Storage<T> storage, T resource, long maxAmount, TransactionContext transaction) {
        try (Transaction simulation = Transaction.openNested(transaction)) {
            return storage.extract(resource, maxAmount, simulation);
        }
    }

    public static <T> long simulateExtract(StorageView<T> view, T resource, long maxAmount, TransactionContext transaction) {
        try (Transaction simulation = Transaction.openNested(transaction)) {
            return view.extract(resource, maxAmount, simulation);
        }
    }

    /** For what is both a storage and a view (a single slot): asked as a view. */
    public static <T, S extends Object & Storage<T> & StorageView<T>> long simulateExtract(S storageView, T resource, long maxAmount,
            TransactionContext transaction) {
        try (Transaction simulation = Transaction.openNested(transaction)) {
            return ((StorageView<T>) storageView).extract(resource, maxAmount, simulation);
        }
    }

    /** Takes out up to {@code maxAmount} of the first resource that comes; null if nothing did. */
    public static <T> ResourceAmount<T> extractAny(Storage<T> storage, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notNegative(maxAmount);
        if (storage == null) {
            return null;
        }
        try {
            for (StorageView<T> view : storage.nonEmptyViews()) {
                T resource = view.getResource();
                long amount = view.extract(resource, maxAmount, transaction);
                if (amount > 0) {
                    return new ResourceAmount<>(resource, amount);
                }
            }
        } catch (Exception e) {
            CrashReport report = CrashReport.forThrowable(e, "Extracting resources from storage");
            CrashReportCategory details = report.addCategory("Extraction details");
            details.setDetail("Storage", storage::toString);
            details.setDetail("Max amount", maxAmount);
            details.setDetail("Transaction", transaction);
            throw new ReportedException(report);
        }
        return null;
    }

    /** Puts in slots that hold something first (to stack), then in any. */
    public static <T> long insertStacking(List<? extends SingleSlotStorage<T>> slots, T resource, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notNegative(maxAmount);
        long amount = 0;
        try {
            for (SingleSlotStorage<T> slot : slots) {
                if (!slot.isResourceBlank()) {
                    amount += slot.insert(resource, maxAmount - amount, transaction);
                    if (amount == maxAmount) {
                        return amount;
                    }
                }
            }
            for (SingleSlotStorage<T> slot : slots) {
                amount += slot.insert(resource, maxAmount - amount, transaction);
                if (amount == maxAmount) {
                    return amount;
                }
            }
        } catch (Exception e) {
            CrashReport report = CrashReport.forThrowable(e, "Inserting resources into slots");
            CrashReportCategory details = report.addCategory("Slotted insertion details");
            details.setDetail("Slots", () -> Objects.toString(slots, null));
            details.setDetail("Resource", () -> Objects.toString(resource, null));
            details.setDetail("Max amount", maxAmount);
            details.setDetail("Transaction", transaction);
            throw new ReportedException(report);
        }
        return amount;
    }

    /** {@link #insertStacking} for a slotted storage; a plain insert for any other. */
    public static <T> long tryInsertStacking(Storage<T> storage, T resource, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notNegative(maxAmount);
        try {
            if (storage instanceof SlottedStorage<T> slotted) {
                return insertStacking(slotted.getSlots(), resource, maxAmount, transaction);
            } else if (storage != null) {
                return storage.insert(resource, maxAmount, transaction);
            } else {
                return 0;
            }
        } catch (Exception e) {
            CrashReport report = CrashReport.forThrowable(e, "Inserting resources into a storage");
            CrashReportCategory details = report.addCategory("Insertion details");
            details.setDetail("Storage", () -> Objects.toString(storage, null));
            details.setDetail("Resource", () -> Objects.toString(resource, null));
            details.setDetail("Max amount", maxAmount);
            details.setDetail("Transaction", transaction);
            throw new ReportedException(report);
        }
    }

    public static <T> T findStoredResource(Storage<T> storage) {
        return findStoredResource(storage, r -> true);
    }

    /** The first resource held that {@code filter} lets through, or null. */
    public static <T> T findStoredResource(Storage<T> storage, Predicate<T> filter) {
        Objects.requireNonNull(filter, "Filter may not be null");
        if (storage == null) {
            return null;
        }
        for (StorageView<T> view : storage.nonEmptyViews()) {
            if (filter.test(view.getResource())) {
                return view.getResource();
            }
        }
        return null;
    }

    public static <T> T findExtractableResource(Storage<T> storage, TransactionContext transaction) {
        return findExtractableResource(storage, r -> true, transaction);
    }

    /** The first resource held that {@code filter} lets through and that would come out, or null. */
    public static <T> T findExtractableResource(Storage<T> storage, Predicate<T> filter, TransactionContext transaction) {
        Objects.requireNonNull(filter, "Filter may not be null");
        if (storage == null) {
            return null;
        }
        try (Transaction nested = Transaction.openNested(transaction)) {
            for (StorageView<T> view : storage.nonEmptyViews()) {
                T resource = view.getResource();
                if (filter.test(resource) && view.extract(resource, Long.MAX_VALUE, nested) > 0) {
                    return resource;
                }
            }
        }
        return null;
    }

    public static <T> ResourceAmount<T> findExtractableContent(Storage<T> storage, TransactionContext transaction) {
        return findExtractableContent(storage, r -> true, transaction);
    }

    /** {@link #findExtractableResource}, with how much of it would come out. */
    public static <T> ResourceAmount<T> findExtractableContent(Storage<T> storage, Predicate<T> filter, TransactionContext transaction) {
        T resource = findExtractableResource(storage, filter, transaction);
        if (resource != null) {
            long amount = simulateExtract(storage, resource, Long.MAX_VALUE, transaction);
            if (amount > 0) {
                return new ResourceAmount<>(resource, amount);
            }
        }
        return null;
    }

    /** A comparator's signal for a storage, as the game's for a container: 0 empty, 1 to 15 by how full its views are. */
    public static <T> int getRedstoneSignal(Storage<T> storage) {
        if (storage == null) {
            return 0;
        }
        double fill = 0;
        int views = 0;
        boolean any = false;
        for (StorageView<T> view : storage) {
            views++;
            if (view.getAmount() > 0) {
                fill += (double) view.getAmount() / view.getCapacity();
                any = true;
            }
        }
        return Mth.floor(fill / views * 14) + (any ? 1 : 0);
    }
}
