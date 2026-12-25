package test.shelf.mixin;

import net.minecraft.world.level.Crock;
import test.shelf.CrockDuck;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A constructor's own this(...) at INVOKE, as Mixin takes it: its arguments changed (Lithium's
 * CompoundTagMixin, the object not made yet: static handlers), an injection right after it, the
 * object made (Lithium's EntityCollisionContextMixin); and the same constructor's call made by a
 * new, an argument changed (CompoundTagMixin's shallowCopy). And a duck interface answered by
 * the mixin's abstract @Accessor and @Invoker methods (Lithium's InventoryAccessors).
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
