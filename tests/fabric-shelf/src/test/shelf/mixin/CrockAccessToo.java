package test.shelf.mixin;

import net.minecraft.world.level.Crock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** CrockAccess's accessor again, in a mixin of its own: one limb on the crock, not two. */
@Mixin(Crock.class)
public interface CrockAccessToo {
    @Accessor("size")
    int shelfmod$size();
}
