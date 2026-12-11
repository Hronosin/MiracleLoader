package test.shelf.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.Shelf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import test.shelf.ShelfDuck;

import java.util.function.Supplier;

/** A class mixin with a bit of everything FerriteCore's have. */
@Mixin(Shelf.class)
public abstract class ShelfMixin implements ShelfDuck {
    @Shadow
    @Final
    private String owner;

    @Shadow
    private int weight;

    @Unique
    private int shelfmod$reads = 100;

    @Unique
    private static final String SHELFMOD_MARK = "#";

    @Shadow
    protected abstract String whose();

    @Redirect(method = "item", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/Shelf;items:[Ljava/lang/String;",
            args = "array=get"))
    private String shelfmod$item(String[] array, int index) {
        shelfmod$reads++;
        return array[index] + mark() + index + "@" + owner;
    }

    @Inject(method = "weigh", at = @At("HEAD"), cancellable = true)
    private void shelfmod$weigh(CallbackInfoReturnable<Integer> cir) {
        if (weight == 5) {
            weight = 6;
            cir.setReturnValue(weight * 100);
        }
    }

    @WrapOperation(method = "label", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Shelf;whose()Ljava/lang/String;"))
    private String shelfmod$whose(Shelf self, Operation<String> original) {
        Supplier<String> twice = () -> original.call(self) + "+" + whose();
        return "[" + twice.get() + "]";
    }

    public String sound() {
        return "squeak x" + shelfmod$reads;
    }

    @ModifyArg(method = "biggest", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I"), index = 0)
    private static int shelfmod$big(int a) {
        return a * 10;
    }

    @ModifyReturnValue(method = "shout", at = @At("RETURN"))
    private String shelfmod$shout(String s) {
        return s + "!";
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void shelfmod$made(String owner, CallbackInfo ci) {
        System.out.println("[shelfmod] a shelf for " + owner + ", reads start at " + shelfmod$reads);
    }

    @Override
    public int shelfmod$reads() {
        return shelfmod$reads;
    }

    private static String mark() {
        return SHELFMOD_MARK;
    }
}
