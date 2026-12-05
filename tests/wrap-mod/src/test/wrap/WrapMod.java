package test.wrap;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.io.PrintStream;

/** Wraps: stacked, void, by strings, private and super calls, around a redirect; modifyArg and modifyResult. */
public final class WrapMod implements MiracleMod {

    static final String PLAYER = "net.minecraft.world.entity.player.Player";

    @Override
    public void transform(Rgct rgct) {
        boolean skip = Boolean.getBoolean("wrap.skip");
        String bad = System.getProperty("wrap.bad", "");
        rgct.target("net.minecraft.client.main.Main")
                .method("main")
                // two wraps of one call: the first is outermost, (0.42 + 1) * 2
                .wrap(Player::getJumpPower, (p, original) -> {
                    System.out.println("[wrap] outer, around " + p.getName());
                    return original.call(p) * 2;
                })
                .wrap(Player::getJumpPower, (p, original) -> {
                    System.out.println("[wrap] inner");
                    return original.call(p) + 1;
                })
                .modifyArg(Rgct.call(Player::damage), 0, (Float f) -> f * 3)
                .modifyArg(Rgct.call(Player::damage), 1, (String s) -> "creeper")
                .modifyResult(Rgct.call(Player::getScore), (Integer s) -> s + 1)
                .modifyResult(Rgct.call(Player::getScore), (Integer s) -> s * 10);   // stacks: (42 + 1) * 10
        rgct.target(PLAYER)
                .method("jumpFromGround")
                .wrapVoid((Redirect.Do2<PrintStream, String>) PrintStream::println, (out, s, original) -> {
                    if (!skip) {
                        original.call(out, s + "!");
                    }
                })
                .and()
                .method("title")
                .redirect(Player::motd, () -> "modded")
                .wrap(Player::motd, original -> "[" + original.call() + "]")       // around the redirect
                .wrap(Rgct.call(PLAYER, "getName", "()Ljava/lang/String;"),
                        (Player p, Redirect.Call1<Player, String> original) -> original.call(p).toUpperCase())
                .wrap(Player::getScore, (p, original) -> 7)                          // never made here: warned about
                .and()
                .method("secret")
                .wrap(Rgct.call(PLAYER, "whisper", "(Ljava/lang/String;)Ljava/lang/String;"),
                        (Player p, String s, Redirect.Call2<Player, String, String> original) -> original.call(p, s + "!"))
                .and()
                .method("describe")
                .wrap(Rgct.superCall("net.minecraft.world.entity.Entity", "describe", "()Ljava/lang/String;"),
                        (Entity e, Redirect.Call1<Entity, String> original) -> "(" + original.call(e) + ")");
        switch (bad) {
            case "void" -> rgct.target(PLAYER).method("title")
                    .wrap(Rgct.call(PLAYER, "explode", "()V"), (Player p, Redirect.Call1<Player, Object> o) -> null);
            case "arg" -> rgct.target(PLAYER).method("title")
                    .modifyArg(Rgct.call(Player::damage), 2, (Object o) -> o);
            case "shape" -> rgct.target(PLAYER).method("status")
                    .wrap(Rgct.call(Entity::isAlive), (Redirect.Call0<Boolean> o) -> true);
            default -> {
            }
        }
    }
}
