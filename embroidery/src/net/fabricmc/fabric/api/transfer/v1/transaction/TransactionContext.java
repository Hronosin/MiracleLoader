package net.fabricmc.fabric.api.transfer.v1.transaction;

/**
 * Miracle Embroidery's stand-in for Fabric API's: an open transaction as its participants see it,
 * to open a nested one in, or to be told when it closes.
 */
public interface TransactionContext {

    /** A transaction nested in this one; this one must be the thread's innermost open one. */
    Transaction openNested();

    /** How deep this one is: 0 for the outer one. */
    int nestingDepth();

    /** The open transaction of {@code nestingDepth}, this one's or one it's nested in. */
    Transaction getOpenTransaction(int nestingDepth);

    /** Called once this transaction closes, the callbacks in the reverse of the order they came. */
    void addCloseCallback(CloseCallback closeCallback);

    /** Called once the outer transaction has closed, nothing open any more: the place to touch the world. */
    void addOuterCloseCallback(OuterCloseCallback outerCloseCallback);

    @FunctionalInterface
    interface CloseCallback {
        void onClose(TransactionContext transaction, Result result);
    }

    @FunctionalInterface
    interface OuterCloseCallback {
        void afterOuterClose(Result result);
    }

    enum Result {
        ABORTED,
        COMMITTED;

        public boolean wasAborted() {
            return this == ABORTED;
        }

        public boolean wasCommitted() {
            return this == COMMITTED;
        }
    }
}
