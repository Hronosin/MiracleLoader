package test.shelf.mixin;

import net.minecraft.world.level.Labelled;
import org.spongepowered.asm.mixin.Mixin;

/** A mixin into the game's interface, default methods only (Fabric API's serialization module's case): the graft is its superinterface. */
@Mixin(Labelled.class)
public interface LabelledMixin {
    default String shelf$loud() {
        return ((Labelled) this).tag().toUpperCase();
    }
}
