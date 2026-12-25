package test.shelf.mixin.b;

import net.minecraft.world.level.Shelf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** One of two mixins of one simple name (Lithium has such), a field of one name each: two fields, as under Mixin. */
@Mixin(Shelf.class)
public abstract class LidMixin {
    private int shelf$lids;

    @Inject(method = "label", at = @At("HEAD"))
    private void shelf$lidded(CallbackInfoReturnable<String> cir) {
        shelf$lids++;
    }
}
