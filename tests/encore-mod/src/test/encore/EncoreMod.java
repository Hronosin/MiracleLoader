package test.encore;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;

import java.io.PrintStream;

/** Encores: one time of a call or a field, for redirect, wrap, modifyResult and atCall; and the mistakes. */
public final class EncoreMod implements MiracleMod {

    static final String PLAYER = "net.minecraft.world.entity.player.Player";

    @Override
    public void transform(Rgct rgct) {
        Rgct.Call println = Rgct.call((Redirect.Do2<PrintStream, String>) PrintStream::println);
        rgct.target(PLAYER)
                .method("heal")
                .redirectVoid(println.encore(1), (PrintStream out, String s) -> out.println("[encore] the second: " + s))
                .wrapVoid(println.encore(0), (PrintStream out, String s, Redirect.Do2<PrintStream, String> original) ->
                        original.call(out, s + " (the performance itself)"))
                .atCall(println.encore(1), self -> System.out.println("[encore] before the first encore"))
                .wrapVoid(println.encore(5), (PrintStream out, String s, Redirect.Do2<PrintStream, String> original) -> { })
                .and()
                .method("hurt")
                .modifyResult(Rgct.harvest(PLAYER, "health", "I").encore(1), (Integer h) -> h + 100);   // only the return's read
        switch (System.getProperty("encore.bad", "")) {
            case "negative" -> println.encore(-1);
            case "twice" -> println.encore(1).encore(2);
            case "nth" -> rgct.target(PLAYER).method("heal").atCall(println.encore(1), 0, self -> { });
            case "conflict" -> rgct.target(PLAYER).method("heal").redirectVoid(println, (PrintStream out, String s) -> { });
            default -> {
            }
        }
    }
}
