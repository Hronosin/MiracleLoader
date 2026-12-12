package test.shelf.mixin;

import net.minecraft.world.level.Cupboard;
import net.minecraft.world.level.Shelf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** One mixin, two targets, a field of its own in each: two grafts, each with names of its own. */
@Mixin({Shelf.class, Cupboard.class})
public abstract class TwinMixin {
    private int twin$labels;

    @Inject(method = "label", at = @At("HEAD"))
    private void twin$counted(CallbackInfoReturnable<String> cir) {
        if (twin$labels++ == 0) {
            System.out.println("[shelfmod] twin: a " + getClass().getSimpleName() + " labelled");
        }
    }
}
