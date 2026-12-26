package test.kotlish.mixin;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.Still;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Two constructors, as kotlinc makes a class with a default argument (the second's
 * DefaultConstructorMarker): Mixin takes the fields' first values from the first with line
 * numbers (MixinTargetContext.getConstructor). And an expression in a method whose
 * {@code dup} lands on a jump's stack.
 */
@Mixin(Still.class)
public abstract class StillMixin implements StillDuck {
    @Unique
    private int kotlish$batch = 3;

    StillMixin() {
    }

    StillMixin(int batch, Object marker) {
        kotlish$batch = 9;
    }

    @Override
    public int kotlish$batch() {
        return kotlish$batch;
    }

    @ModifyExpressionValue(method = "brew", at = @At("MIXINEXTRAS:EXPRESSION"))
    @Definition(id = "kept", local = @Local(type = int.class, name = "kept"))
    @Definition(id = "twice", local = @Local(type = int.class, name = "twice"))
    @Definition(id = "max", method = "Ljava/lang/Math;max(II)I")
    @Expression("max(kept, twice)")
    private int kotlish$doubled(int sum) {
        return sum * 2;
    }
}
