package test.shelf.mixin;

import net.minecraft.world.level.Kiln;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ImmediatelyFast's MixinFontTexture: a size cached at the constructor's head (CTOR_HEAD), then
 * every 256 of the class changed to it, method = "*". Mixin's "*" takes the constructor too, and
 * leaves the static methods to a static handler: this one isn't.
 */
@Mixin(Kiln.class)
public abstract class KilnMixin {
    @Unique
    private int shelfmod$kilnSize;

    @Inject(method = "<init>", at = @At("CTOR_HEAD"))
    private void shelfmod$cacheSize(CallbackInfo ci) {
        this.shelfmod$kilnSize = 512;
    }

    @ModifyConstant(method = "*", constant = @Constant(intValue = 256))
    private int shelfmod$bigger(int original) {
        return this.shelfmod$kilnSize;
    }
}
