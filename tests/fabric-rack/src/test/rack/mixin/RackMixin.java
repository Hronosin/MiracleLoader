package test.rack.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.Rack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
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

    @Shadow
    private int slots;

    @Unique
    private int rackmod$hung;

    @Unique
    private String rackmod$hang(String what) {
        return what + "@" + slots;
    }

    /**
     * An anonymous class reaching the mixin's own members through its outer object (More Culling's
     * sodium mixin's emitter, calling submit and bufferQuad): a @Shadow field, a field of its own
     * read and written, a method of its own.
     */
    @Override
    public String rackmod$hangAll() {
        java.util.function.Supplier<String> hanger = new java.util.function.Supplier<>() {
            @Override
            public String get() {
                rackmod$hung += slots;
                return rackmod$hang("coat") + " x" + rackmod$hung;
            }
        };
        hanger.get();
        return hanger.get();
    }

    /**
     * Into a lambda of the target, at a call named owner.name(desc) without the L...; (More Culling's
     * ModelManager_cullShapeMixin): its local and its argument by @Local.
     */
    @ModifyArg(method = "lambda$pegs$0", at = @At(value = "INVOKE",
            target = "net/minecraft/world/level/Rack.box(Ljava/lang/String;I)Ljava/lang/String;"), index = 0)
    private static String rackmod$pegged(String s, @Local int n, @Local(argsOnly = true) String arg) {
        return arg.toUpperCase() + n;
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
