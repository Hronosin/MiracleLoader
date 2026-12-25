package test.shelf.mixin;

import net.minecraft.world.level.Pantry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A method the mixin adds to the pantry, and injections into it, its own and another mixin's
 * (Lithium's getHeldItem): Mixin merges every mixin's methods into the class before it injects.
 */
@Mixin(Pantry.class)
public abstract class TallyMixin {
    @Unique
    private int counted;

    /** Not the game's: added. */
    public String tally() {
        return "tally " + counted;
    }

    @Inject(method = "tally", at = @At("HEAD"))
    private void tally$count(CallbackInfoReturnable<String> cir) {
        counted++;
    }

    @Inject(method = "sniff", at = @At("RETURN"), cancellable = true)
    private void tally$show(Object o, CallbackInfoReturnable<String> cir) {
        cir.setReturnValue(cir.getReturnValue() + " " + tally());
    }
}
