package test.shelf.mixin.a;

import net.minecraft.world.level.Crock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** One of two mixins of one simple name (Lithium has such), a field of one name each: two fields, as under Mixin. */
@Mixin(Crock.class)
public abstract class LidMixin {
    private int shelf$lids;

    @Inject(method = "copy", at = @At("HEAD"))
    private void shelf$lidded(CallbackInfoReturnable<Crock> cir) {
        shelf$lids++;
    }
}
