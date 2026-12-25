package test.shelf.mixin;

import net.minecraft.world.level.Crock;
import test.shelf.CrockDuck;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A constructor's own this(...) at INVOKE, as Mixin takes it: its arguments changed (Lithium's
 * CompoundTagMixin, the object not made yet: static handlers), an injection right after it, the
 * object made (Lithium's EntityCollisionContextMixin); and the same constructor's call made by a
 * new, an argument changed (CompoundTagMixin's shallowCopy). And a duck interface answered by
 * the mixin's abstract @Accessor and @Invoker methods (Lithium's InventoryAccessors). And Mixin's
 * {@code @At("CTOR_HEAD")} (ImmediatelyFast's MixinFontTexture): right after super(...), before the
 * field initialisers and the body (what and seen still null); with enforce=POST_DELEGATE, right
 * after this(...), the object made by it; in a method that isn't a constructor, its head.
 */
@Mixin(Crock.class)
public abstract class CrockMixin implements CrockDuck {
    @Override
    @Accessor("seen")
    public abstract String shelfmod$seen();

    @Override
    @Accessor("seen")
    public abstract void shelfmod$setSeen(String seen);

    @Override
    @Invoker("copy")
    public abstract Crock shelfmod$copy();

    @Shadow
    protected String seen;

    @Shadow
    @Final
    protected int size;

    @Shadow
    @Final
    protected String what;

    @Inject(method = "<init>(Ljava/lang/String;I)V", at = @At("CTOR_HEAD"))
    private void shelfmod$headStart(String what, int size, CallbackInfo ci) {
        test.shelf.Heads.SEEN.add("head:" + this.what + "/" + this.seen + "/" + what);
    }

    @Inject(method = "<init>(Ljava/lang/String;)V", at = @At(value = "CTOR_HEAD", args = "enforce=POST_DELEGATE"))
    private void shelfmod$postDelegate(String what, CallbackInfo ci) {
        test.shelf.Heads.SEEN.add("post:" + this.what + "/" + this.size);
    }

    /** A wrap of a call of thirteen values, a local beside them (ImmediatelyFast's MixinGuiGraphicsExtractor): the map's corner of an atlas. */
    @WrapOperation(method = "drawn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Crock;blit(Ljava/lang/String;IIIIFFFFIIZ)Ljava/lang/String;"))
    private String shelfmod$atlas(Crock crock, String label, int x0, int y0, int x1, int y1, float u0, float v0, float u1, float v1,
                                  int color, int z, boolean lit, Operation<String> original, @Local String local) {
        return original.call(crock, label + "@" + local.length(), x0, y0, x1, y1, 0.25f, 0.5f, 0.75f, 1f, color, z + 1, !lit);
    }

    @Inject(method = "copy", at = @At("CTOR_HEAD"))
    private void shelfmod$copyHead(CallbackInfoReturnable<Crock> cir) {
        test.shelf.Heads.SEEN.add("copy-head:" + this.what);
    }

    @ModifyArg(method = "<init>()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Crock;<init>(Ljava/lang/String;I)V"))
    private static String damson(String what) {
        return "damson";
    }

    @ModifyArg(method = "<init>()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Crock;<init>(Ljava/lang/String;I)V"),
            index = 1)
    private static int tenfold(int size) {
        return size * 10;
    }

    @Inject(method = "<init>(Ljava/lang/String;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Crock;<init>(Ljava/lang/String;I)V", shift = At.Shift.AFTER))
    private void sealed(String what, CallbackInfo ci) {
        this.seen = "sealed:" + this.size;
    }

    @ModifyArg(method = "copy", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Crock;<init>(Ljava/lang/String;I)V"),
            index = 1)
    private int doubled(int size) {
        return size * 2;
    }
}
