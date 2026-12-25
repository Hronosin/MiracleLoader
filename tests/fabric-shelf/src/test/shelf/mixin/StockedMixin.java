package test.shelf.mixin;

import net.minecraft.world.level.Stocked;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * An interface mixin with shadows (Lithium's BlockGetterMixin and LevelReaderMixin): the target's
 * abstract method, and the private method javac made of its default method's lambda, called from
 * an overwrite, one through a method reference.
 */
@Mixin(Stocked.class)
public interface StockedMixin {
    @Shadow
    int stock();

    @Shadow
    String lambda$report$0(int n);

    /**
     * @author shelf
     * @reason the shadows called, as Lithium's clip calls its
     */
    @Overwrite
    default String report() {
        java.util.function.IntFunction<String> say = this::lambda$report$0;
        return "audited " + say.apply(stock() * 2);
    }

    /** A private handler of an interface mixin (Lithium's EntityGetterMixin): OPWGB's runtime must still reach it. */
    @Redirect(method = "shelfLife", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Stocked;age(I)I"))
    private int shelf$older(Stocked self, int n) {
        return n * 10;
    }

    /** Static shadows of an interface mixin (Lithium's BlockGetterMixin.traverseBlocks): the game's own are called, not these. */
    @Shadow
    static String tag(int n) {
        throw new AssertionError();
    }

    @Shadow
    static String lambda$shelfTag$0(int n) {
        throw new AssertionError();
    }

    /**
     * @author shelf
     * @reason the static shadows called, one through a method reference, as Lithium's clip calls its
     */
    @Overwrite
    default String shelfTag() {
        java.util.function.IntFunction<String> plain = StockedMixin::lambda$shelfTag$0;
        return tag(stock() + 1) + plain.apply(stock() + 2) + "!";
    }
}
