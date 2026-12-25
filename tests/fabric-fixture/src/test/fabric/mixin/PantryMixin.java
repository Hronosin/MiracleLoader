package test.fabric.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.Pantry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

/** What the translator still refuses around the pantry's locals, as Mixin would or as it can't yet. */
@Mixin(Pantry.class)
public abstract class PantryMixin {
    /** A capture whose types don't fit: the loop's iterator (unnamed, #4) isn't a String. Mixin fails hard too. */
    @Inject(method = "tour", at = @At(value = "INVOKE", target = "Ljava/lang/StringBuilder;append(Ljava/lang/String;)Ljava/lang/StringBuilder;"),
            locals = LocalCapture.CAPTURE_FAILHARD)
    private void fixture$tour(java.util.List<String> rooms, CallbackInfoReturnable<String> cir, StringBuilder sb, String it) {
    }

    /** @ModifyConstant with a @Local: not yet (a @ModifyExpressionValue at the constant is). */
    @ModifyConstant(method = "quota", constant = @Constant(intValue = 7))
    private int fixture$quota(int seven, @Local(name = "extra") int extra) {
        return seven;
    }
}
