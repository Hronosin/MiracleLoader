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
        if (Boolean.getBoolean("wrap.new")) {
            rgct.target("net.minecraft.client.main.Main")
                    .method("main")
                    .wrap(Player::new, (String n, Redirect.Call1<String, Player> original) -> {   // every new Player
                        Player p = original.call(n.isEmpty() ? "Ghost" : n);
                        System.out.println("[wrap] made " + p.getName());
                        return p;
                    })
                    .modifyArg(Rgct.call((Redirect.Call1<String, Player>) Player::new).encore(0), 0, (String n) -> n + "y");
            rgct.target(PLAYER)
                    .method("<init>", "(Ljava/lang/String;)V")
                    .wrapVoid((Redirect.Do2<PrintStream, String>) PrintStream::println, (out, s, original) ->
                            // past super(): the object is there (1.24)
                            original.call(out, s + " as a " + original.here().self().getClass().getSimpleName()));
            return;
        }
        if (Boolean.getBoolean("wrap.store")) {
            rgct.target("net.minecraft.world.level.Pantry")
                    .method("stock", "(I)Ljava/lang/String;")
                    .interceptCall(Rgct.store("note", "Ljava/lang/String;"), ctx ->              // before: not stored yet
                            System.out.println("[wrap] before the note's store, total " + ctx.local("total")))
                    .interceptAfterCall(Rgct.store("total", "I").encore(0), ctx ->               // after: there
                            ctx.setLocal("total", (Integer) ctx.local("total") + 100));
            rgct.target("net.minecraft.client.main.Main")
                    .method("main")
                    .modifyResult(Rgct.lambda("java.lang.String", "valueOf", "(Ljava/lang/Object;)Ljava/lang/String;"),
                            (java.util.function.Function<Object, String> f) -> (java.util.function.Function<Object, String>) o -> "<" + f.apply(o) + ">");
            return;
        }
        if (Boolean.getBoolean("wrap.constant")) {
            rgct.target(PLAYER)
                    .method("getJumpPower", "()F")
                    .modifyResult(Rgct.constant(0.42f), (Float f) -> f * 2)          // ldc 0.42f
                    .and()
                    .method("getScore", "()I")
                    .modifyResult(Rgct.constant(42), (Integer s) -> s + 1)           // bipush 42
                    .wrap(Rgct.constant(0), (Redirect.Call0<Integer> original) -> original.call() - 1)   // iconst_0
                    .and()
                    .method("motd", "()Ljava/lang/String;")
                    .modifyResult(Rgct.constant("vanilla"), (String s) -> s + "+")   // ldc "vanilla"
                    .and()
                    .method("title", "()Ljava/lang/String;")
                    .modifyResult(Rgct.constant(7L), (Long l) -> l);                  // never loaded: warned about
            return;
        }
        if (Boolean.getBoolean("wrap.whole")) {
            whole(rgct, bad);
            return;
        }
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

    /** Whole methods wrapped (since 1.24): nested in load order, around what other hooks did inside. */
    private static void whole(Rgct rgct, String bad) {
        rgct.target(PLAYER)
                .method("getScore", "()I")
                .interceptReturn(ctx -> ctx.addToReturnValue(5))           // inside the body: 42 + 5
                .wrapMethod((Player p, Redirect.Call1<Player, Integer> original) -> {
                    System.out.println("[whole] outer, around " + p.getName());
                    return original.call(p) * 10;
                })
                .wrapMethod((Player p, Redirect.Call1<Player, Integer> original) -> original.call(p) + 1)
                .and()
                .method("jumpFromGround", "()V")
                .wrapMethodVoid((Player p, Redirect.Do1<Player> original) -> {
                    original.call(p);
                    original.call(p);                                         // twice: the body is a method of its own
                })
                .and()
                .method("motd", "()Ljava/lang/String;")
                .wrapMethod((Redirect.Call0<String> original) -> "<" + original.call() + ">");   // static: no object
        switch (bad) {
            case "ctor" -> rgct.target(PLAYER).method("<init>", "(Ljava/lang/String;)V")
                    .wrapMethodVoid((Player p, String s, Redirect.Do2<Player, String> o) -> o.call(p, s));
            case "nodesc" -> rgct.target(PLAYER).method("getScore")
                    .wrapMethod((Player p, Redirect.Call1<Player, Integer> o) -> o.call(p));
            case "missing" -> rgct.target(PLAYER).method("fly", "(I)V")
                    .wrapMethodVoid((Player p, Integer i, Redirect.Do2<Player, Integer> o) -> o.call(p, i));
            default -> {
            }
        }
    }
}
