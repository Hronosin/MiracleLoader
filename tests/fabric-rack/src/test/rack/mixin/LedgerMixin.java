package test.rack.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A mixin into another Fabric mod's class (Iris's into Sodium's), named as a string. */
@Mixin(targets = "test.shelf.Ledger")
public abstract class LedgerMixin {
    @Inject(method = "total", at = @At("RETURN"), cancellable = true)
    private void rackmod$audited(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue(cir.getReturnValue() + " (audited)");
    }
}
