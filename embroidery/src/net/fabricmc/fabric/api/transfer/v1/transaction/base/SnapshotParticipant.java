package net.fabricmc.fabric.api.transfer.v1.transaction.base;

import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what takes part in transactions by snapshots,
 * one per transaction it changed something in, taken before the first change. Aborted, the
 * snapshot is put back; committed, it's handed to the transaction around, if that one has none,
 * and once the outer transaction commits, {@link #onFinalCommit()} is the time to tell the world.
 */
public abstract class SnapshotParticipant<T> implements TransactionContext.CloseCallback, TransactionContext.OuterCloseCallback {

    private final List<T> snapshots = new ArrayList<>();

    /** What there is now, to put back later. Never null. */
    protected abstract T createSnapshot();

    /** Puts {@code snapshot} back. */
    protected abstract void readSnapshot(T snapshot);

    /** A snapshot no longer needed: committed over, or put back. */
    protected void releaseSnapshot(T snapshot) {
    }

    /** The outer transaction has committed, with this having changed: tell the world. */
    protected void onFinalCommit() {
    }

    /** Before the first change in {@code transaction}: a snapshot of now, if this one has none for it yet. */
    public void updateSnapshots(TransactionContext transaction) {
        while (snapshots.size() <= transaction.nestingDepth()) {
            snapshots.add(null);
        }
        if (snapshots.get(transaction.nestingDepth()) == null) {
            T snapshot = createSnapshot();
            Objects.requireNonNull(snapshot, "Snapshot may not be null!");
            snapshots.set(transaction.nestingDepth(), snapshot);
            transaction.addCloseCallback(this);
        }
    }

    @Override
    public void onClose(TransactionContext transaction, TransactionContext.Result result) {
        T snapshot = snapshots.set(transaction.nestingDepth(), null);
        if (result.wasAborted()) {
            readSnapshot(snapshot);
            releaseSnapshot(snapshot);
        } else if (transaction.nestingDepth() > 0) {
            if (snapshots.get(transaction.nestingDepth() - 1) == null) {
                snapshots.set(transaction.nestingDepth() - 1, snapshot);
                transaction.getOpenTransaction(transaction.nestingDepth() - 1).addCloseCallback(this);
            } else {
                releaseSnapshot(snapshot);
            }
        } else {
            releaseSnapshot(snapshot);
            transaction.addOuterCloseCallback(this);
        }
    }

    @Override
    public void afterOuterClose(TransactionContext.Result result) {
        onFinalCommit();
    }
}
