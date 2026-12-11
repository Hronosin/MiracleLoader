package test.shelf.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.world.level.Cupboard;
import net.minecraft.world.level.Pantry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

/**
 * Locals (by type and ordinal, set through a LocalRef, shared with @Share, captured old-style), a
 * changed argument, injections around a call, static @Shadows and what the target inherits.
 */
@Mixin(Pantry.class)
public abstract class PantryMixin extends Cupboard {
    @Shadow
    private static int made;

    @Shadow
    private static String brand() {
        throw new AssertionError();
    }

    @ModifyVariable(method = "stock", at = @At("HEAD"), argsOnly = true)
    private int pantry$more(int n) {
        return n + 1;
    }

    @Inject(method = "stock", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Pantry;add(II)I"))
    private void pantry$before(int n, CallbackInfoReturnable<String> cir, @Local(ordinal = 1) int total,
                               @Local LocalRef<String> note, @Share("seen") LocalIntRef seen) {
        note.set("y" + total);
        seen.set(total);
    }

    @Inject(method = "stock", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Pantry;add(II)I", shift = At.Shift.AFTER))
    private void pantry$after(int n, CallbackInfoReturnable<String> cir, @Share("seen") LocalIntRef seen) {
        System.out.println("[shelfmod] pantry: after add, n " + n + ", seen " + seen.get() + ", " + open() + ", made " + made
                + ", brand " + brand() + ", " + doorsOf((Pantry) (Object) this));
    }

    @Inject(method = "count", at = @At("RETURN"), cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD)
    private void pantry$counted(String what, CallbackInfoReturnable<String> cir, int k) {
        cir.setReturnValue(cir.getReturnValue() + "/" + k + "/" + doors);
    }

    /** Static code reaching an instance's inherited members, through the mixin's type. */
    private static String doorsOf(Pantry p) {
        return ((PantryMixin) (Object) p).doors + " doors";
    }
}
