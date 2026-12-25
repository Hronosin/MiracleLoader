package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;

import java.util.ArrayList;

/**
 * Fabric API's transactions, basted per thread: a stack of transactions kept and reused, the
 * innermost open one on top; closed, its callbacks run in reverse, and the outer one's last.
 */
public final class Basting {

    private static final ThreadLocal<Basting> THREADS = ThreadLocal.withInitial(Basting::new);

    private final Thread thread = Thread.currentThread();
    private final ArrayList<Stitch> stack = new ArrayList<>();
    private final ArrayList<TransactionContext.OuterCloseCallback> outerCallbacks = new ArrayList<>();
    private int depth = -1;

    private Basting() {
    }

    public static Transaction openOuter() {
        Basting b = THREADS.get();
        if (b.depth > -1) {
            throw new IllegalStateException("An outer transaction is already active on this thread.");
        }
        return b.open();
    }

    public static Transaction.Lifecycle lifecycle() {
        Basting b = THREADS.get();
        return b.depth == -1 ? Transaction.Lifecycle.NONE : b.stack.get(b.depth).lifecycle;
    }

    public static TransactionContext currentUnsafe() {
        Basting b = THREADS.get();
        if (b.depth == -1) {
            return null;
        }
        Stitch top = b.stack.get(b.depth);
        if (top.lifecycle != Transaction.Lifecycle.OPEN) {
            throw new IllegalStateException("May not call getCurrentUnsafe() from a close callback.");
        }
        return top;
    }

    private Transaction open() {
        depth++;
        if (stack.size() == depth) {
            stack.add(new Stitch(depth));
        }
        Stitch t = stack.get(depth);
        t.lifecycle = Transaction.Lifecycle.OPEN;
        return t;
    }

    private void onThread() {
        if (Thread.currentThread() != thread) {
            throw new IllegalStateException(String.format("Attempted to access transaction state from thread %s,"
                    + " but this transaction is only valid on thread %s.", Thread.currentThread().getName(), thread.getName()));
        }
    }

    /** One transaction of the thread's stack, reused each time that depth is opened again. */
    private final class Stitch implements Transaction {
        final int depthHere;
        final ArrayList<CloseCallback> callbacks = new ArrayList<>();
        Lifecycle lifecycle = Lifecycle.NONE;

        Stitch(int depth) {
            this.depthHere = depth;
        }

        private void current() {
            onThread();
            if (depth == -1 || stack.get(depth) != this) {
                throw new IllegalStateException(String.format("Transaction function was called on a transaction with depth %d,"
                        + " but the current transaction has depth %d.", depthHere, depth));
            }
        }

        private void open() {
            if (lifecycle != Lifecycle.OPEN) {
                throw new IllegalStateException("Transaction operation cannot be applied to a closed transaction.");
            }
        }

        @Override
        public Transaction openNested() {
            current();
            open();
            return Basting.this.open();
        }

        private void close(Result result) {
            current();
            open();
            lifecycle = Lifecycle.CLOSING;
            RuntimeException thrown = null;
            for (int i = callbacks.size() - 1; i >= 0; i--) {
                try {
                    callbacks.get(i).onClose(this, result);
                } catch (Exception e) {
                    if (thrown == null) {
                        thrown = new RuntimeException("Encountered an exception while invoking a transaction close callback.", e);
                    } else {
                        thrown.addSuppressed(e);
                    }
                }
            }
            callbacks.clear();
            if (depth == 0) {
                lifecycle = Lifecycle.OUTER_CLOSING;
                for (int i = outerCallbacks.size() - 1; i >= 0; i--) {
                    try {
                        outerCallbacks.get(i).afterOuterClose(result);
                    } catch (Exception e) {
                        if (thrown == null) {
                            thrown = new RuntimeException("Encountered an exception while invoking a transaction outer close callback.", e);
                        } else {
                            thrown.addSuppressed(e);
                        }
                    }
                }
                outerCallbacks.clear();
            }
            lifecycle = Lifecycle.NONE;
            depth--;
            if (thrown != null) {
                throw thrown;
            }
        }

        @Override
        public void abort() {
            close(Result.ABORTED);
        }

        @Override
        public void commit() {
            close(Result.COMMITTED);
        }

        @Override
        public void close() {
            if (depth > -1 && lifecycle == Lifecycle.OPEN) {
                abort();
            }
        }

        @Override
        public int nestingDepth() {
            onThread();
            return depthHere;
        }

        @Override
        public Transaction getOpenTransaction(int nestingDepth) {
            onThread();
            if (nestingDepth < 0) {
                throw new IndexOutOfBoundsException("Nesting depth may not be negative.");
            }
            if (nestingDepth > depth) {
                throw new IndexOutOfBoundsException("There is no open transaction for nesting depth " + nestingDepth);
            }
            Stitch t = stack.get(nestingDepth);
            t.open();
            return t;
        }

        @Override
        public void addCloseCallback(CloseCallback closeCallback) {
            onThread();
            open();
            callbacks.add(closeCallback);
        }

        @Override
        public void addOuterCloseCallback(OuterCloseCallback outerCloseCallback) {
            onThread();
            if (depth == -1) {
                throw new IllegalStateException("There is no open transaction on this thread.");
            }
            outerCallbacks.add(outerCloseCallback);
        }

        @Override
        public String toString() {
            return "Transaction[depth=%d, lifecycle=%s, thread=%s]".formatted(depthHere, lifecycle.name(), thread.getName());
        }
    }
}
