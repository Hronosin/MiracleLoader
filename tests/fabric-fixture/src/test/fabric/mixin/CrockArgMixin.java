package test.fabric.mixin;

import net.minecraft.world.level.Crock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A handler before a constructor's this(...) that isn't static, which Mixin refuses: the object isn't
 * made yet. And {@code @At("CTOR_HEAD")} after the field initialisers (enforce=PRE_BODY): not yet.
 */
@Mixin(Crock.class)
public abstract class CrockArgMixin {
    @ModifyArg(method = "<init>()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Crock;<init>(Ljava/lang/String;I)V"))
    private String fixture$notStatic(String what) {
        return what;
    }

    @Inject(method = "<init>(Ljava/lang/String;I)V", at = @At(value = "CTOR_HEAD", args = "enforce=PRE_BODY"))
    private void fixture$preBody(String what, int size, CallbackInfo ci) {
    }
}
