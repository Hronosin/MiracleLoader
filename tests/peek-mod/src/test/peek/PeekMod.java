package test.peek;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.world.level.Cupboard;

/**
 * Bends the one rule: reads a game class inside transform() that nobody patches. The game starts,
 * but the loader says so: a mod patching that class would not.
 */
public final class PeekMod implements MiracleMod {
    @Override
    public void transform(Rgct rgct) {
        System.out.println("[peek-mod] peeking early: " + new Cupboard().label());
    }
}
