package net.fabricmc.fabric.api.transfer.v1.storage.base;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.TransferVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.function.Supplier;

/** Miracle Embroidery's stand-in for Fabric API's: one slot of one variant at a time, its fields the state. */
@SuppressWarnings("this-escape") // as Fabric's: the blank variant is asked of the subclass
public abstract class SingleVariantStorage<T extends TransferVariant<?>> extends SnapshotParticipant<ResourceAmount<T>>
        implements SingleSlotStorage<T> {

    public T variant = getBlankVariant();
    public long amount = 0;

    protected abstract T getBlankVariant();

    protected abstract long getCapacity(T variant);

    protected boolean canInsert(T variant) {
        return true;
    }

    protected boolean canExtract(T variant) {
        return true;
    }

    @Override
    public long insert(T insertedVariant, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(insertedVariant, maxAmount);
        if ((insertedVariant.equals(variant) || variant.isBlank()) && canInsert(insertedVariant)) {
            long inserted = Math.min(maxAmount, getCapacity(insertedVariant) - amount);
            if (inserted > 0) {
                updateSnapshots(transaction);
                if (variant.isBlank()) {
                    variant = insertedVariant;
                    amount = inserted;
                } else {
                    amount += inserted;
                }
                return inserted;
            }
        }
        return 0;
    }

    @Override
    public long extract(T extractedVariant, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(extractedVariant, maxAmount);
        if (extractedVariant.equals(variant) && canExtract(extractedVariant)) {
            long extracted = Math.min(maxAmount, amount);
            if (extracted > 0) {
                updateSnapshots(transaction);
                amount -= extracted;
                if (amount == 0) {
                    variant = getBlankVariant();
                }
                return extracted;
            }
        }
        return 0;
    }

    @Override
    public boolean isResourceBlank() {
        return variant.isBlank();
    }

    @Override
    public T getResource() {
        return variant;
    }

    @Override
    public long getAmount() {
        return amount;
    }

    @Override
    public long getCapacity() {
        return getCapacity(variant);
    }

    @Override
    protected ResourceAmount<T> createSnapshot() {
        return new ResourceAmount<>(variant, amount);
    }

    @Override
    protected void readSnapshot(ResourceAmount<T> snapshot) {
        variant = snapshot.resource();
        amount = snapshot.amount();
    }

    @Override
    public String toString() {
        return "SingleVariantStorage[%d %s]".formatted(amount, variant);
    }

    /** Reads a storage's variant ({@code "variant"}) and amount ({@code "amount"}), blank and 0 if not there. */
    public static <T extends TransferVariant<?>> void readValue(SingleVariantStorage<T> storage, Codec<T> codec, Supplier<T> fallback,
            ValueInput input) {
        storage.variant = input.read("variant", codec).orElseGet(fallback);
        storage.amount = input.getLongOr("amount", 0L);
    }

    public static <T extends TransferVariant<?>> void writeValue(SingleVariantStorage<T> storage, Codec<T> codec, ValueOutput output) {
        output.store("variant", codec, storage.variant);
        output.putLong("amount", storage.amount);
    }
}
