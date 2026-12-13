package test.shelf.mixin;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.world.level.Cupboard;
import net.minecraft.world.level.Pantry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReceiver;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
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
                + ", brand " + brand() + ", " + doorsOf((Pantry) (Object) this) + ", " + label() + " over " + super.label());
    }

    /** INVOKE_ASSIGN: after the call's result is stored. */
    @Inject(method = "stock", at = @At(value = "INVOKE_ASSIGN", target = "Lnet/minecraft/world/level/Pantry;add(II)I"))
    private void pantry$kept(int n, CallbackInfoReturnable<String> cir, @Local(ordinal = 1) int total) {
        System.out.println("[shelfmod] pantry: add's result kept, total " + total);
    }

    @Inject(method = "count", at = @At("RETURN"), cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD)
    private void pantry$counted(String what, CallbackInfoReturnable<String> cir, int k) {
        cir.setReturnValue(cir.getReturnValue() + "/" + k + "/" + doors);
    }

    /** Constants in the code: the 1 that's added, and the 2 it's multiplied by. */
    @ModifyConstant(method = "stock", constant = @Constant(intValue = 1))
    private int pantry$addTwo(int one) {
        return one + 1;
    }

    @ModifyExpressionValue(method = "stock", at = @At(value = "CONSTANT", args = "intValue=2"))
    private int pantry$triple(int two) {
        return two + 1;
    }

    /** A call's arguments all at once: the second one, the 1 (already 2), times ten. */
    @ModifyArgs(method = "stock", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Pantry;add(II)I"))
    private void pantry$addMore(Args args) {
        int b = args.get(1);
        args.set(1, b * 10);
    }

    /** News: one wrapped (its constructor named as a factory), one replaced (only its class named). */
    @WrapOperation(method = "bag", at = @At(value = "NEW", target = "(Ljava/lang/String;)Ljava/lang/StringBuilder;"))
    private StringBuilder pantry$bigBag(String what, Operation<StringBuilder> original) {
        return original.call(what.toUpperCase());
    }

    /** A call's receiver changed: what's appended to gets a tilde first. */
    @ModifyReceiver(method = "bag", at = @At(value = "INVOKE", target = "Ljava/lang/StringBuilder;append(Ljava/lang/String;)Ljava/lang/StringBuilder;"))
    private StringBuilder pantry$tilde(StringBuilder sb, String what) {
        return sb.append("~");
    }

    @Redirect(method = "box", at = @At(value = "NEW", target = "java/lang/StringBuilder"))
    private StringBuilder pantry$crate() {
        return new StringBuilder("crate:");
    }

    /** The whole method wrapped: its injections are inside what original calls. */
    @WrapMethod(method = "count")
    private String pantry$wholeCount(String what, Operation<String> original) {
        return "[" + original.call(what) + "]";
    }

    @WrapMethod(method = "reveal")
    private String pantry$wholeReveal(Operation<String> original) {
        return original.call() + original.call();
    }

    /** Expressions: before a sum (right after the 1 it takes), the field read inside it, after a store, a lambda made. */
    @Inject(method = "shelf", at = @At("MIXINEXTRAS:EXPRESSION"))
    @Definition(id = "jars", field = "Lnet/minecraft/world/level/Pantry;jars:I")
    @Expression("this.jars / 2 - 1")
    private void pantry$beforeRoom(int n, CallbackInfoReturnable<String> cir) {
        System.out.println("[shelfmod] pantry: before the room's sum, n " + n);
    }

    @ModifyExpressionValue(method = "shelf", at = @At("MIXINEXTRAS:EXPRESSION"))
    @Definition(id = "jars", field = "Lnet/minecraft/world/level/Pantry;jars:I")
    @Expression("@(this.jars) / 2 - ?")
    private int pantry$moreJars(int jars) {
        return jars * 2;
    }

    @Inject(method = "shelf", at = @At(value = "MIXINEXTRAS:EXPRESSION", shift = At.Shift.AFTER))
    @Definition(id = "room", local = @Local(type = int.class, name = "room"))
    @Expression("room = ?")
    private void pantry$afterRoom(int n, CallbackInfoReturnable<String> cir, @Local(name = "room") LocalIntRef room) {
        room.set(room.get() + 100);
    }

    /** A local changed as it's loaded, in a constructor, after super(): the handler is the object's own. */
    @ModifyVariable(method = "<init>", at = @At("LOAD"), name = "flavor")
    private String pantry$flavor(String flavor) {
        return flavor + (this instanceof Object ? "!" : "?");
    }

    /** A local changed as it's loaded. */
    @ModifyVariable(method = "shelf", at = @At("LOAD"), name = "room")
    private int pantry$roomAsRead(int room) {
        return room + 1;
    }

    /** A local changed as it's stored. */
    @ModifyVariable(method = "shelf", at = @At("STORE"), name = "room")
    private int pantry$bigRoom(int room) {
        return room + 1000;
    }

    @ModifyExpressionValue(method = "shelf", at = @At("MIXINEXTRAS:EXPRESSION"))
    @Definition(id = "jarName", method = "Lnet/minecraft/world/level/Pantry;jarName(I)Ljava/lang/String;")
    @Expression("this::jarName")
    private java.util.function.IntFunction<String> pantry$nameAngled(java.util.function.IntFunction<String> name) {
        return k -> "<" + name.apply(k) + ">";
    }

    /** Static code reaching an instance's inherited members, through the mixin's type. */
    private static String doorsOf(Pantry p) {
        return ((PantryMixin) (Object) p).doors + " doors";
    }
}
