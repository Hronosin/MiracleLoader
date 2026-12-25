package test.rack.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.Rack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import test.rack.RackDuck;

@Mixin(Rack.class)
public abstract class RackMixin implements RackDuck {
    /** A first value made of an inner class, which javac hands the object (Iris's MixinChunkBorderRenderer). */
    @Unique
    private final Object rackmod$peg = new Object() {
        @Override
        public String toString() {
            return "a peg";
        }
    };

    @Override
    public String rackmod$peg() {
        return String.valueOf(rackmod$peg);
    }

    /** A call of ten values (Sodium Extra's MixinFogRenderer): the last one made 100. */
    @ModifyArgs(method = "total", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Rack;sum(IIIIIIIIII)I"))
    private void rackmod$more(Args args) {
        args.set(9, 100);
    }

    /** A method of ten values, its object counted (Iris's MixinModelStorageTrigger). */
    @WrapMethod(method = "weave")
    private String rackmod$weave(int a, int b, int c, int d, int e, int f, int g, int h, int i, Operation<String> original) {
        return "[" + original.call(a, b, c, d, e, f, g, h, i + 10) + "]";
    }

    /** The value returned and the method's argument (Sodium Extra's MixinShaderManager). */
    @ModifyReturnValue(method = "width", at = @At("RETURN"))
    private int rackmod$wider(int width, int scale) {
        return width + scale * 100;
    }

    /** At the super call (Sodium Extra's MixinItemFrameEntityRenderer): after it. */
    @Inject(method = "label", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Cupboard;label()Ljava/lang/String;", shift = At.Shift.AFTER))
    private void rackmod$labelled(CallbackInfoReturnable<String> cir) {
        System.out.println("[rackmod] after the cupboard's label");
    }

    /** At a field the method only writes, no opcode said (Iris's MixinBlockRenderer at Vertex.x). */
    @Inject(method = "fill", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/Rack;slots:I"))
    private void rackmod$filling(int n, CallbackInfoReturnable<String> cir) {
        System.out.println("[rackmod] filling " + n + " slots");
    }
}
