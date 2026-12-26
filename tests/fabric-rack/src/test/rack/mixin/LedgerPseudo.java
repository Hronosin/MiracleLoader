package test.rack.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A @Pseudo mixin into another Fabric mod's class (JEI's into Amecs'): when that mod isn't there,
 * left out without a word, as Mixin does; when it is, applied (1.44).
 */
@Pseudo
@Mixin(targets = "test.shelf.Ledger")
public abstract class LedgerPseudo {
    @Inject(method = "total", at = @At("HEAD"))
    private void rackmod$counted(CallbackInfoReturnable<String> cir) {
        System.out.println("[rackmod] pseudo: the ledger counted");
    }
}
