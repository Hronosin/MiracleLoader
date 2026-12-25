package test.fabric.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A client mixin, named by a string target, in a config with a plugin. */
@Mixin(targets = "net.minecraft.client.main.Main")
public abstract class MainMixin {
    /** Added to Main, not to the player. */
    public void fixture$elsewhere() {
    }

    @Inject(method = "main", at = @At("HEAD"))
    private static void fixture$main(String[] args, CallbackInfo ci) {
    }
}
