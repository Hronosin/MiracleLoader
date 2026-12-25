package test.body;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;

/** replaceBody (since 1.41): a body on the object, through a graft, and a static one; a hook around it; and the mistakes. */
public final class BodyMod implements MiracleMod {

    static final String PLAYER = "net.minecraft.world.entity.player.Player";

    /** The static body of Player.motd. */
    public static String motd() {
        return "bodied";
    }

    public static String motdToo() {
        return "bodied again";
    }

    @Override
    public void transform(Rgct rgct) {
        rgct.target(PLAYER).graft(Body.class)
                .method("getJumpPower", "()F")
                .replaceBody("test.body.Body", "body_mod$jumpPower", "()F", true)
                .interceptReturn(ctx -> ctx.setReturnValue((Float) ctx.returnValue() + 1))   // around the new body
                .and()
                .method("motd", "()Ljava/lang/String;")
                .replaceBody("test.body.BodyMod", "motd", "()Ljava/lang/String;", false)
                .and()
                .method("heal", "(I)I")
                .wrapCompiled(Rgct.call((Redirect.Call2<Integer, Integer, Integer>) Math::min),
                        (Redirect.WrapCall2<Integer, Integer, Integer>) (a, b, original) -> 7000 + Math.max(a, b),   // where it can't be compiled in
                        "test.body.Body", "body_mod$min", "(III)I", true);
        switch (System.getProperty("body.bad", "")) {
            case "twice" -> rgct.target(PLAYER).method("motd", "()Ljava/lang/String;")
                    .replaceBody("test.body.BodyMod", "motdToo", "()Ljava/lang/String;", false);
            case "higher" -> rgct.target(PLAYER).method("motd", "()Ljava/lang/String;").priority(5)
                    .replaceBody("test.body.BodyMod", "motdToo", "()Ljava/lang/String;", false);
            case "kinds" -> rgct.target(PLAYER).method("heal", "(I)I")
                    .replaceBody("test.body.BodyMod", "motd", "()Ljava/lang/String;", false);
            case "nodesc" -> rgct.target(PLAYER).method("heal")
                    .replaceBody("test.body.BodyMod", "motd", "()Ljava/lang/String;", false);
            case "stacked" -> rgct.target(PLAYER).method("heal", "(I)I")
                    .wrap(Rgct.call((Redirect.Call2<Integer, Integer, Integer>) Math::min),
                            (Integer a, Integer b, Redirect.Call2<Integer, Integer, Integer> original) -> original.call(a, b) + 1);
            case "ctor" -> rgct.target(PLAYER).method("<init>", "(Ljava/lang/String;)V")
                    .replaceBody("test.body.BodyMod", "motd", "()Ljava/lang/String;", false);
            default -> {
            }
        }
    }
}
