package test.shelf.off;

import net.minecraft.world.level.Shelf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** What the plugin lets in: a static redirect handler. */
@Mixin(Shelf.class)
public class OnMixin {
    @Redirect(method = "shout", at = @At(value = "INVOKE", target = "Ljava/lang/String;toUpperCase()Ljava/lang/String;"))
    private static String shelfmod$loud(String s) {
        return s.toUpperCase() + s.length();
    }
}
