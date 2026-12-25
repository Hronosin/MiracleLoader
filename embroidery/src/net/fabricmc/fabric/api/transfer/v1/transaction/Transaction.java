package net.fabricmc.fabric.api.transfer.v1.transaction;

import io.github.hronosin.miracle.embroidery.bobbin.Basting;

/**
 * Miracle Embroidery's stand-in for Fabric API's: changes made inside it stay only if it's
 * committed; aborted (or closed open), each participant puts back what it had. One outer
 * transaction per thread, any number nested in it, each closed before the one it's in.
 */
public interface Transaction extends AutoCloseable, TransactionContext {

    /** Opens the thread's outer transaction; refused while one is open. */
    static Transaction openOuter() {
        return Basting.openOuter();
    }

    /** Whether a transaction is open on this thread, or closing. */
    static boolean isOpen() {
        return getLifecycle() != Lifecycle.NONE;
    }

    static Lifecycle getLifecycle() {
        return Basting.lifecycle();
    }

    /** A transaction nested in {@code maybeParent}, or the outer one if that's null. */
    static Transaction openNested(TransactionContext maybeParent) {
        return maybeParent == null ? openOuter() : maybeParent.openNested();
    }

    /** The thread's innermost open transaction, or null: for code that can't be handed one. Not from a close callback. */
    static TransactionContext getCurrentUnsafe() {
        return Basting.currentUnsafe();
    }

    void abort();

    void commit();

    /** Aborts it, unless it's already closed. */
    @Override
    void close();

    enum Lifecycle {
        NONE,
        OPEN,
        CLOSING,
        OUTER_CLOSING
    }
}
