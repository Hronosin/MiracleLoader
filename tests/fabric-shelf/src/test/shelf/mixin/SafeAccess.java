package test.shelf.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import net.minecraft.world.level.Safe;

/**
 * An @Invoker named as the class's own private method (1.44): Mixin merges the invoker over it, so
 * the invoker calls itself, and so does the class: a StackOverflowError either way, as under Fabric.
 */
@Mixin(Safe.class)
public interface SafeAccess {
    @Invoker("secret")
    String secret();
}
