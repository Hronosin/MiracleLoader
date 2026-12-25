package test.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.Crock;
import org.spongepowered.asm.mixin.Mixin;

/**
 * What the translator writes and RGCT refuses: a constructor wrapped whole (MixinExtras refuses
 * it too). RGCT is put the plan when translating, so it's said then, not when the game starts.
 */
@Mixin(Crock.class)
public abstract class CrockMixin {
    @WrapMethod(method = "<init>(Ljava/lang/String;)V")
    private void fixture$wholeCrock(String what, Operation<Void> original) {
        original.call(what);
    }
}
