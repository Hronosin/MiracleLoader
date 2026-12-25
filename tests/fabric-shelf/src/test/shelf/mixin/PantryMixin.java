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
import net.minecraft.world.level.Labelled;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReceiver;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

/**
 * Locals (by type and ordinal, set through a LocalRef, shared with @Share, captured old-style), a
 * changed argument, injections around a call, static @Shadows and what the target inherits.
 */
@Mixin(Pantry.class)
public abstract class PantryMixin extends Cupboard implements Labelled, test.shelf.Stamped {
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

    /** A comparison against null, javac jumping on the opposite (Lithium's and Iris's case): always labelled. */
    @ModifyExpressionValue(method = "sort", at = @At("MIXINEXTRAS:EXPRESSION"))
    @Definition(id = "label", field = "Lnet/minecraft/world/level/Pantry;label:Ljava/lang/String;")
    @Expression("this.label != null")
    private boolean pantry$labelled(boolean labelled) {
        return true;
    }

    /** A loop's comparison of two ints: two rounds fewer. */
    @ModifyExpressionValue(method = "sort", at = @At("MIXINEXTRAS:EXPRESSION"))
    @Definition(id = "i", local = @Local(type = int.class, name = "i"))
    @Definition(id = "jars", field = "Lnet/minecraft/world/level/Pantry;jars:I")
    @Expression("i < this.jars")
    private boolean pantry$fewer(boolean more, @Local(name = "i") int i) {
        return more && i < 5;
    }

    /** Three instructions past the call (the cast, the store): the local kept (Architectury's case). */
    @Inject(method = "pail", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Pantry;pick()Ljava/lang/Object;",
            shift = At.Shift.BY, by = 3), cancellable = true)
    private void pantry$picked(CallbackInfoReturnable<String> cir, @Local String held) {
        cir.setReturnValue(held + " picked");
    }

    /** Only the calls between the mark and the second valueOf (Lithium's case): b's alone. */
    @Redirect(method = "tins", at = @At(value = "INVOKE", target = "Ljava/lang/String;valueOf(I)Ljava/lang/String;"),
            slice = @Slice(from = @At(value = "INVOKE", target = "Ljava/lang/String;trim()Ljava/lang/String;"),
                    to = @At(value = "INVOKE", target = "Ljava/lang/String;valueOf(I)Ljava/lang/String;", ordinal = 1)))
    private String pantry$tin(int n) {
        return "t" + n;
    }

    /** A constant after the mark: c's 3. */
    @ModifyExpressionValue(method = "tins", at = @At(value = "CONSTANT", args = "intValue=3"),
            slice = @Slice(from = @At(value = "INVOKE", target = "Ljava/lang/String;trim()Ljava/lang/String;")))
    private int pantry$thirty(int three) {
        return three * 10;
    }

    /** Before a new (its constructor's call): More Culling's and Lithium's case. */
    @Inject(method = "crate", at = @At(value = "NEW", target = "java/util/ArrayList"))
    private void pantry$beforeList(CallbackInfoReturnable<String> cir) {
        System.out.println("[shelfmod] pantry: a list about to be made");
    }

    /** After it, the object made: cancelled with a value of its own. */
    @Inject(method = "crate", at = @At(value = "NEW", target = "()Ljava/util/ArrayList;", shift = At.Shift.AFTER), cancellable = true)
    private void pantry$afterList(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue("list made");
    }

    /** An inherited default of the game's interface, overridden, and called as super (Sodium's putBakedQuad). */
    @Override
    public String tag() {
        return "fancy " + Labelled.super.tag();
    }

    /** The mod's own interface's default, overridden, and called as super (Lithium's case). */
    @Override
    public String stamp() {
        return test.shelf.Stamped.super.stamp() + "ed";
    }

    /** Every method that calls it (Sodium's case): jars and lids, written in octal instead. */
    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Ljava/lang/Integer;toHexString(I)Ljava/lang/String;"))
    private String pantry$octal(int n) {
        return Integer.toOctalString(n);
    }

    /** Every method that has the constant (ImmediatelyFast's case): only lids. */
    @ModifyConstant(method = "*", constant = @Constant(intValue = 9))
    private int pantry$ten(int nine) {
        return 10;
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

    /** A class constant at an instanceof (Lithium's case): the handler's test instead, given the object and the class. */
    @ModifyConstant(method = "sniff", constant = @Constant(classValue = Integer.class, ordinal = 0))
    private boolean pantry$isText(Object o, Class<?> tested) {
        return o instanceof String && tested == Integer.class;
    }

    /** A class literal: changed, as Mixin changes it. */
    @ModifyConstant(method = "sniff", constant = @Constant(classValue = Number.class))
    private static Class<?> pantry$exactly(Class<?> number) {
        return Integer.class;
    }

    /** A class constant's handler giving a class: the object tested against that one, as Mixin does (null isn't one). */
    @ModifyConstant(method = "loose", constant = @Constant(classValue = Long.class))
    private static Class<?> pantry$anyNumber(Object o, Class<?> tested) {
        return Number.class;
    }

    /** A local changed before the new it's made into (Lithium's case): Mixin's NEW, before the constructor's arguments. */
    @ModifyVariable(method = "parcel", at = @At(value = "NEW", target = "java/lang/StringBuilder"), name = "weight")
    private int pantry$heavier(int weight) {
        return weight + 100;
    }

    /** Into a method another mixin adds (TallyMixin's): Mixin merges them all before it injects. */
    @Inject(method = "tally", at = @At("RETURN"), cancellable = true)
    private void pantry$tallied(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue(cir.getReturnValue() + "!");
    }

    /**
     * Old-style local capture past a local the table doesn't name (Lithium's BrainMixin): a for-each
     * loop's iterator, which Mixin sees from the frames, as RGCT does now (#slot).
     */
    @Inject(method = "tour", at = @At(value = "INVOKE", target = "Ljava/lang/StringBuilder;append(Ljava/lang/String;)Ljava/lang/StringBuilder;"),
            locals = LocalCapture.CAPTURE_FAILHARD)
    private void pantry$touring(java.util.List<String> rooms, CallbackInfoReturnable<String> cir, StringBuilder sb,
                                java.util.Iterator<?> it, String room) {
        sb.append(it.hasNext() ? "<" : "[").append(room.length()).append(">");
    }

    /** A constant changed with a local in sight (Lithium's lithiumRandomTick): @Local at a constant. */
    @ModifyExpressionValue(method = "quota", at = @At(value = "CONSTANT", args = "intValue=7"))
    private int pantry$quota(int seven, @Local(name = "extra") int extra) {
        return seven + extra * 100;
    }

    /** Static code reaching an instance's inherited members, through the mixin's type. */
    private static String doorsOf(Pantry p) {
        return ((PantryMixin) (Object) p).doors + " doors";
    }

    /**
     * An anonymous class made in a handler (Lithium's EntitySectionStorageMixin's iterator): javac gives it
     * the mixin's object, which is the game's object now, so it takes the graft's type.
     */
    @ModifyReturnValue(method = "parcel", at = @At("RETURN"))
    private String pantry$wrapped(String original) {
        java.util.Iterator<String> it = new java.util.Iterator<>() {
            private boolean done;

            @Override
            public boolean hasNext() {
                return !done;
            }

            @Override
            public String next() {
                done = true;
                return "[" + original + "]";
            }
        };
        return it.next();
    }

    /** The value a field is given, changed before the store (Sodium's VertexSortingMixin, a static's). */
    @ModifyExpressionValue(method = "shelve", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/Pantry;shelved:Ljava/lang/String;",
            opcode = 181, shift = At.Shift.BEFORE))
    private String pantry$shelved(String value) {
        return value + "+";
    }
}
