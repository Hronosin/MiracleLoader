package test.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.llamalad7.mixinextras.sugar.Local;
import test.fabric.Duck;

/** Something of every verdict: what translates, what with a caveat, what not yet. */
@Mixin(Player.class)
public abstract class PlayerMixin implements Duck {
    @Shadow
    private int health;

    @Shadow
    private static int ticks;

    @Unique
    private int fixture$count = 5;

    @Override
    public int fixture$count() {
        return fixture$count + health;
    }

    @Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
    private void fixture$jump(CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = "hurt", at = @At("TAIL"))
    private void fixture$hurt(int dmg, CallbackInfo ci) {
    }

    @Redirect(method = "title", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;motd()Ljava/lang/String;"))
    private String fixture$motd() {
        return "fabric";
    }

    @WrapOperation(method = "hurt", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/player/Player;health:I", opcode = 180, ordinal = 1))
    private int fixture$health(Player self, Operation<Integer> original) {
        return original.call(self);
    }

    @Inject(method = "heal", at = @At(value = "INVOKE", target = "Ljava/io/PrintStream;println(Ljava/lang/String;)V", shift = At.Shift.AFTER))
    private void fixture$afterPrint(int amount, CallbackInfo ci) {
    }

    @Inject(method = "heal", at = @At(value = "INVOKE", target = "Ljava/io/PrintStream;println(Ljava/lang/String;)V", ordinal = 0))
    private void fixture$noSuchLocal(int amount, CallbackInfoReturnable<Integer> cir, @Local(ordinal = 4) int nope) {
    }

    @ModifyVariable(method = "heal", at = @At("STORE"))
    private int fixture$var(int x) {
        return x;
    }

    @Inject(method = "nothingLikeThis", at = @At("HEAD"))
    private void fixture$missing(CallbackInfo ci) {
    }

    @Inject(method = "fromAnotherVersion", at = @At("HEAD"), require = 0)
    private void fixture$optional(CallbackInfo ci) {
    }
}
