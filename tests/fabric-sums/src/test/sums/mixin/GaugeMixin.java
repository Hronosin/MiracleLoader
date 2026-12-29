package test.sums.mixin;

import net.minecraft.world.level.Gauge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import test.sums.Marked;

@Mixin(Gauge.class)
public abstract class GaugeMixin implements Marked {
    @Shadow
    protected int zero;

    @Unique
    protected String sums$scratch = "scratched";

    @Override
    public String sums$mark() {
        return "zero " + zero + " " + sums$scratch;
    }
}
