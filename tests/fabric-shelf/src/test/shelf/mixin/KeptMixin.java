package test.shelf.mixin;

import net.minecraft.world.level.Stocked;
import org.spongepowered.asm.mixin.Mixin;

/** No methods at all: only the mod's interface for the game's Stocked, and so for everything that's stocked. */
@Mixin(Stocked.class)
public interface KeptMixin extends test.shelf.Kept {
}
