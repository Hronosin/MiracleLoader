package test.shelf.mixin;

import net.minecraft.world.level.Till;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * An @Invoker named as the class's own public method (1.46): Mixin merges the invoker over it too,
 * so the invoker calls itself, and so does the class: a StackOverflowError either way, as under Fabric.
 */
@Mixin(Till.class)
public interface TillAccess {
    @Invoker("count")
    String count();
}
