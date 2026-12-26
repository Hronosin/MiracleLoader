package test.shelf.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.level.Pot;

/**
 * Mixin's {@code @At("CTOR_HEAD")} three ways (1.44): DEFAULT, after super(...) or this(...), before the
 * field initialisers; POST_DELEGATE, after this(...); PRE_BODY, after the field initialisers, where the
 * line numbers say the body starts. In a constructor that makes a new one of its own class after its
 * this(...), DEFAULT lands after that new's constructor call, as under Mixin (its last INVOKESPECIAL
 * &lt;init&gt; of the class, past the delegate's).
 */
@Mixin(Pot.class)
public abstract class PotMixin {
    @Shadow String a;
    @Shadow int n;
    @Shadow String b;

    @Inject(method = "<init>(Ljava/lang/String;)V", at = @At("CTOR_HEAD"))
    private void shelfmod$default(String b, CallbackInfo ci) {
        Pot.SEEN.add("default:" + a + "/" + n + "/" + this.b);
    }

    @Inject(method = "<init>(Ljava/lang/String;)V", at = @At(value = "CTOR_HEAD", args = "enforce=POST_DELEGATE"))
    private void shelfmod$postDelegate(String b, CallbackInfo ci) {
        Pot.SEEN.add("post:" + a + "/" + n + "/" + this.b);
    }

    @Inject(method = "<init>(Ljava/lang/String;)V", at = @At(value = "CTOR_HEAD", args = "enforce=PRE_BODY"))
    private void shelfmod$preBody(String b, CallbackInfo ci) {
        Pot.SEEN.add("pre-body:" + a + "/" + n + "/" + this.b);
    }

    @Inject(method = "<init>()V", at = @At(value = "CTOR_HEAD", args = "enforce=PRE_BODY"))
    private void shelfmod$preBodyThis(CallbackInfo ci) {
        Pot.SEEN.add("pre-body-this:" + b);
    }

    @Inject(method = "<init>(I)V", at = @At("CTOR_HEAD"))
    private void shelfmod$defaultInt(int x, CallbackInfo ci) {
        Pot.SEEN.add("default-int:" + b);
    }

    @Inject(method = "<init>(I)V", at = @At(value = "CTOR_HEAD", args = "enforce=POST_DELEGATE"))
    private void shelfmod$postInt(int x, CallbackInfo ci) {
        Pot.SEEN.add("post-int:" + b);
    }
}
