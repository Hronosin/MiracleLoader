package test.shelf.mixin;

import net.minecraft.world.level.Crock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * An accessor whose name another accessor mixin has too: on this class the same (one limb, as
 * Lithium's two getEntityManager), on another class another field (Lithium's getCache).
 */
@Mixin(Crock.class)
public interface CrockAccess {
    @Accessor("size")
    int shelfmod$size();
}
