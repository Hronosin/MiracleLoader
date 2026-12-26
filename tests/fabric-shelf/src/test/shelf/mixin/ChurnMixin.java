package test.shelf.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.Churn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import test.shelf.ChurnSensitive;

/**
 * Abstract, and implements two of its interface's three methods only by leaving them out (Iris's
 * MixinBufferBuilder). And a wrap in every overload of pour, one of which makes the call (Iris's
 * MixinTheEndPortalRenderer, submitCube*): Mixin's require counts both, and says nothing of the other.
 */
@Mixin(Churn.class)
public abstract class ChurnMixin implements ChurnSensitive {
    @Shadow
    public abstract String turned();

    @Override
    public String shelfmod$turn() {
        return "churned " + turned();
    }

    @WrapOperation(method = "pour*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Churn;turned()Ljava/lang/String;"))
    private String shelfmod$cream(Churn churn, Operation<String> original) {
        return "cream, not " + original.call(churn);
    }
}
