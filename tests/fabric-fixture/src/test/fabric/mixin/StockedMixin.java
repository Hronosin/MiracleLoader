package test.fabric.mixin;

import net.minecraft.world.level.Stocked;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** An interface mixin's shadow the target hasn't: Mixin fails (shadow not located), the translator refuses it. */
@Mixin(Stocked.class)
public interface StockedMixin {
    @Shadow
    int restock(int n);

    default int fixture$more() {
        return restock(2);
    }
}
