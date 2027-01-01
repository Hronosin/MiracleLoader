package test.many;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.world.entity.player.Player;

import java.util.Arrays;

/**
 * Wraps of any number of values (wrapMany, wrapManyVoid) written as lambdas, the way a mod writes
 * them. Before 1.55 the loader relinked these lambdas like the fixed shapes' and the first use
 * failed with a ClassCastException (Shapes$NamedDo is no WrapDoMany).
 */
public final class ManyMod implements MiracleMod {

    @Override
    public void transform(Rgct rgct) {
        rgct.target("net.minecraft.client.main.Main")
                .method("main")
                .wrapManyVoid(Rgct.call(Player::damage), (values, original) -> {
                    System.out.println("[many] damage wrapped: " + values.length + " values, " + values[1] + " from " + values[2]);
                    values[1] = 3f;
                    original.call(values);
                })
                .wrapMany(Rgct.call(Player::move), (values, original) -> {
                    System.out.println("[many] move wrapped: " + Arrays.toString(Arrays.copyOfRange(values, 1, values.length)));
                    return (Double) original.call(values) * 2;
                });
    }
}
