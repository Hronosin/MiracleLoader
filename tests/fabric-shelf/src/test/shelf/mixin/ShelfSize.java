package test.shelf.mixin;

import net.minecraft.world.level.Shelf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** CrockAccess's accessor name on another class, another field: two methods, as under Mixin. */
@Mixin(Shelf.class)
public interface ShelfSize {
    @Accessor("weight")
    int shelfmod$size();
}
