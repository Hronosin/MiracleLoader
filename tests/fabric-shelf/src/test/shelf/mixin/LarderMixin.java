package test.shelf.mixin;

import net.minecraft.world.level.Cupboard;
import net.minecraft.world.level.Heighted;
import net.minecraft.world.level.Larder;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Methods Mixin merges into the larder as its own: one that an interface it implements asks for,
 * which another interface's default (Cellar's) would otherwise meet, as Lithium's
 * inline_height.LevelMixin.getMinY meets LevelReader's; one a superclass declares (Cupboard's), as
 * Lithium's AbstractChestBoatMixin.rideTick overrides Entity's; and one the larder declares itself,
 * which an interface the mixin implements also asks for: an overwrite (Lithium's
 * PathNavigationRegionMixin.getBlockState).
 */
@Mixin(Larder.class)
public abstract class LarderMixin extends Cupboard implements Heighted {
    @Override
    public int floor() {
        return 64;
    }

    @Override
    public int top() {
        return floor() + 100;
    }

    @Override
    public String label() {
        return "larder:" + super.label();
    }
}
