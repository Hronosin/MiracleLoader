package test.rack.mixin;

import net.minecraft.world.level.Rack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * An accessor named like the rack's own method that isn't public (Iris's EnumOptionBuilderImplAccessor),
 * and a setter of a final field the class tweaker made mutable, no @Mutable (Iris's LevelRendererAccessor).
 */
@Mixin(Rack.class)
public interface RackAccess {
    @Accessor("maker")
    String getMaker();

    @Accessor("maker")
    void setMaker(String maker);
}
