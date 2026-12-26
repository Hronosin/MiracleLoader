package test.shelf.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.level.Jug;

/**
 * MixinExtras' {@code @WrapMethod} with {@code @Share} (1.44): the wrapper declared last outermost; a
 * share the wrapper makes is shared with the inner wrappers and the injections into the body, each
 * call of the original; one only the body has, fresh each call. A recursive method: each call its own.
 */
@Mixin(Jug.class)
public abstract class JugMixin {
    @WrapMethod(method = "fill")
    private String shelfmod$first(String what, Operation<String> original, @Share("k") LocalIntRef k, @Share("w") LocalRef<String> w) {
        Jug.LOG.add("first:k=" + k.get() + ",w=" + w.get());
        k.set(k.get() + 1);
        w.set("first");
        String r = original.call(what);
        String r2 = original.call(what + "2");
        Jug.LOG.add("first-after:k=" + k.get() + ",w=" + w.get());
        return r + "+" + r2 + "|k=" + k.get();
    }

    @WrapMethod(method = "fill")
    private String shelfmod$second(String what, Operation<String> original, @Share("k") LocalIntRef k) {
        Jug.LOG.add("second:k=" + k.get());
        k.set(k.get() + 100);
        return original.call(what);
    }

    @Inject(method = "fill", at = @At("HEAD"))
    private void shelfmod$head(String what, CallbackInfoReturnable<String> cir, @Share("k") LocalIntRef k, @Share("w") LocalRef<String> w,
                             @Share("b") LocalIntRef b) {
        Jug.LOG.add("head:k=" + k.get() + ",w=" + w.get() + ",b=" + b.get());
        k.set(k.get() * 10);
        b.set(b.get() + 7);
    }

    @Inject(method = "fill", at = @At("RETURN"))
    private void shelfmod$ret(String what, CallbackInfoReturnable<String> cir, @Share("k") LocalIntRef k, @Share("b") LocalIntRef b) {
        Jug.LOG.add("return:k=" + k.get() + ",b=" + b.get());
    }

    @WrapMethod(method = "depth")
    private int shelfmod$depth(int n, Operation<Integer> original, @Share("d") LocalIntRef d) {
        d.set(n * 10);
        int r = original.call(n);
        Jug.LOG.add("depth-wrap:" + n + ",d=" + d.get());
        return r;
    }

    @Inject(method = "depth", at = @At("HEAD"))
    private void shelfmod$depthHead(int n, CallbackInfoReturnable<Integer> cir, @Share("d") LocalIntRef d) {
        Jug.LOG.add("depth-head:" + n + ",d=" + d.get());
        d.set(d.get() + 1);
    }
}
