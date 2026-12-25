package test.shelf.mixin;

import net.minecraft.world.level.Stocked;
import org.spongepowered.asm.mixin.Mixin;

/** Nothing at all, not even the mod's interface: still the target's, as Mixin has it (Sodium's GameRendererAccessor, cast to). */
@Mixin(Stocked.class)
public interface BareMixin {
}
