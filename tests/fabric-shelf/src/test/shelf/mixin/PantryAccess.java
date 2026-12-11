package test.shelf.mixin;

import net.minecraft.world.level.Pantry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Static accessors and invokers: a private static field, a private static method, the constructor. */
@Mixin(Pantry.class)
public interface PantryAccess {
    @Accessor("made")
    static int pantry$made() {
        throw new AssertionError();
    }

    @Accessor("made")
    static void pantry$setMade(int made) {
        throw new AssertionError();
    }

    @Invoker("brand")
    static String pantry$brand() {
        throw new AssertionError();
    }

    @Invoker("<init>")
    static Pantry pantry$create() {
        throw new AssertionError();
    }
}
