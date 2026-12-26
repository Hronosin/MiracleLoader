package test.shelf.off;

import net.minecraft.world.level.Shelf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What the plugin keeps out: it would spoil the sound. */
@Needs(value = "shelfmod", versions = ">=2.1 <3")
@Mixin(Shelf.class)
public class OffMixin {
    @Inject(method = "sound", at = @At("HEAD"), cancellable = true)
    private void shelfmod$spoil(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue("SPOILED");
    }
}
