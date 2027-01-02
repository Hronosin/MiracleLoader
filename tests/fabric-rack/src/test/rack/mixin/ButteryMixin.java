package test.rack.mixin;

import net.minecraft.world.level.Buttery;
import net.minecraft.world.level.Larder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import test.rack.RackButteryKin;

/**
 * A mixin extending its target's superclass, with a constructor only javac needs: super(...), then a
 * throw (Architectury's MixinLightningBolt). Mixin takes no first values from a constructor that never
 * returns, and neither does OPWGB (before 1.55.0 it refused the mod). Its interface gives, as a default,
 * the abstract method of the one it extends (Architectury's MixinBlock and InjectedBlockExtension).
 */
@Mixin(Buttery.class)
public abstract class ButteryMixin extends Larder implements RackButteryKin {
    public ButteryMixin() {
        super();
        throw new IllegalStateException();
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean rackmod$asking;

    @Inject(method = "label", at = @At("RETURN"))
    private void rackmod$label(CallbackInfoReturnable<String> cir) {
        if (rackmod$asking) {
            return;
        }
        rackmod$asking = true;
        System.out.println("[rackmod] " + ((RackButteryKin) (Object) this).rackmod$kinName());
        rackmod$asking = false;
        System.out.println("[rackmod] the buttery says " + cir.getReturnValue() + ", a " + ((Object) this).getClass().getSimpleName() + " with floor " + floor());
    }
}
