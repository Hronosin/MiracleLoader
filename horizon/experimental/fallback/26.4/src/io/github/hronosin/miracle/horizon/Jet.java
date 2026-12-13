package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.toolchain.Spring;
import net.minecraft.world.level.material.FluidState;

/** 26.4: one fluid, sources by a property of their states; a falling column is a full flowing state. */
public class Jet extends Spring.Flow {

    private Jet() {
        super(null, false);
    }

    protected FluidState flowing(int amount, boolean falling) {
        return getFlowing(amount);
    }

    protected FluidState sourceState() {
        return getFlowing(8).setValue(SOURCE, true);
    }

    protected boolean falling(FluidState state) {
        return isFalling(state);
    }
}
