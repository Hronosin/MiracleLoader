package test.sums.mixin;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.Scale;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Extends another of the mod's mixins, whose target is its own target's superclass (Controlify's case). */
@Mixin(Scale.class)
public abstract class ScaleMixin extends GaugeMixin {
    /** An override of the other mixin's method, calling it. */
    @Override
    public String sums$mark() {
        return "scale over " + super.sums$mark();
    }

    /** A subtraction: its value. */
    @ModifyExpressionValue(method = "weigh", at = @At("MIXINEXTRAS:EXPRESSION"))
    @Definition(id = "gross", local = @Local(type = int.class, name = "gross"))
    @Expression("gross - ?")
    private int sums$lighter(int net) {
        return net - 1;
    }

    /** A multiplication, wrapped: its two sides and the operation itself. */
    @WrapOperation(method = "weigh", at = @At("MIXINEXTRAS:EXPRESSION"))
    @Expression("? * 3")
    private int sums$times(int net, int three, Operation<Integer> original) {
        return original.call(net, three + 7) + 1000;
    }

    /** A negation inside a choice that is an argument. */
    @ModifyExpressionValue(method = "lean", at = @At("MIXINEXTRAS:EXPRESSION"))
    @Definition(id = "n", local = @Local(type = int.class, name = "n", argsOnly = true))
    @Expression("-n")
    private int sums$negated(int minus) {
        return minus * 10;
    }

    @WrapOperation(method = "kind", at = @At("MIXINEXTRAS:EXPRESSION"))
    @Definition(id = "String", type = String.class)
    @Expression("? instanceof String")
    private boolean sums$text(Object thing, Operation<Boolean> original) {
        return original.call(thing);
    }

    /** A cast's value read by a call. */
    @ModifyExpressionValue(method = "kind", at = @At("MIXINEXTRAS:EXPRESSION"))
    @Definition(id = "Number", type = Number.class)
    @Definition(id = "intValue", method = "Ljava/lang/Number;intValue()I")
    @Expression("((Number) ?).intValue()")
    private int sums$number(int n) {
        return n * 7;
    }

    /** No opcode: a field's reads and writes are counted together. 0 stores, 1 reads, 2 stores. */
    @Inject(method = "fill", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/Scale;pan:I", ordinal = 2))
    private void sums$beforeThird(int n, CallbackInfoReturnable<Integer> cir) {
        System.out.println("[sums] before the third touch of pan");
    }

    /** Both levers, by a pattern. */
    @Inject(method = "name=/^lever/", at = @At("RETURN"), cancellable = true)
    private void sums$levers(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue(cir.getReturnValue() + "!");
    }
}
