package test.rack.mixin;

import net.minecraft.world.level.Jam;
import org.spongepowered.asm.mixin.Mixin;

/** An enum mixin: its constant joins the game's enum, made with the enum's own constructor (Iris's MixinGpuFormat). */
@Mixin(Jam.class)
public enum JamMixin {
    RACKMOD_QUINCE(9);

    JamMixin(int sweet) {
    }
}
