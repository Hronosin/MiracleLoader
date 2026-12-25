package net.fabricmc.fabric.api.transfer.v1.fluid.base;

import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleVariantStorage;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.Objects;

/** Miracle Embroidery's stand-in for Fabric API's: one tank, of one fluid at a time. */
public abstract class SingleFluidStorage extends SingleVariantStorage<FluidVariant> {

    /** A tank of a fixed capacity, {@code onChange} run once each change is committed. */
    public static SingleFluidStorage withFixedCapacity(long capacity, Runnable onChange) {
        StoragePreconditions.notNegative(capacity);
        Objects.requireNonNull(onChange, "onChange may not be null");
        return new SingleFluidStorage() {
            @Override
            protected long getCapacity(FluidVariant variant) {
                return capacity;
            }

            @Override
            protected void onFinalCommit() {
                onChange.run();
            }
        };
    }

    @Override
    protected final FluidVariant getBlankVariant() {
        return FluidVariant.blank();
    }

    public void readValue(ValueInput input) {
        SingleVariantStorage.readValue(this, FluidVariant.CODEC, FluidVariant::blank, input);
    }

    public void writeValue(ValueOutput output) {
        SingleVariantStorage.writeValue(this, FluidVariant.CODEC, output);
    }
}
