package test.fabric.mixin;

import net.minecraft.world.level.Crock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** A handler before a constructor's this(...) that isn't static, which Mixin refuses: the object isn't made yet. */
@Mixin(Crock.class)
public abstract class CrockArgMixin {
    @ModifyArg(method = "<init>()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Crock;<init>(Ljava/lang/String;I)V"))
    private String fixture$notStatic(String what) {
        return what;
    }
}
