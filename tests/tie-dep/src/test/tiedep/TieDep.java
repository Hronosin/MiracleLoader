package test.tiedep;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.Ties;
import io.github.hronosin.miracle.rgct.HookContext;
import io.github.hronosin.miracle.rgct.Rgct;

/**
 * A mod for the tie tests (1.45): what it says about Player#motd and Player#getJumpPower comes
 * from -Dtie.tie-dep=<how>:<value>[@<priority>] and -Dtie.tie-dep.jump=..., how being set,
 * suggest, insist, or a merge its set gives (max, min, mean); -Dtie.tie-dep.yield=<mod> yields.
 * tie-a, tie-b, tie-c and tie-dep (which depends on tie-a) are the same mod under four ids, so a
 * test can hand the same words to them in every order.
 */
public final class TieDep implements MiracleMod {
    private static final String ID = "tie-dep";

    @Override
    public void transform(Rgct rgct) {
        String yield = System.getProperty("tie." + ID + ".yield");
        if (yield != null) {
            rgct.yieldTo(yield);
        }
        if (Boolean.getBoolean("tie." + ID + ".dice")) {
            rgct.diceOnTies();
        }
        String motd = System.getProperty("tie." + ID);
        if (motd != null) {
            rgct.target("net.minecraft.world.entity.player.Player").method("motd")
                    .priority(priority(motd)).interceptReturn(ctx -> say(ctx, motd, false));
        }
        String jump = System.getProperty("tie." + ID + ".jump");
        if (jump != null) {
            rgct.target("net.minecraft.world.entity.player.Player").method("getJumpPower")
                    .priority(priority(jump)).interceptReturn(ctx -> say(ctx, jump, true));
        }
    }

    private static int priority(String word) {
        int at = word.indexOf('@');
        return at < 0 ? 0 : Integer.parseInt(word.substring(at + 1));
    }

    private static void say(HookContext ctx, String word, boolean number) {
        int at = word.indexOf('@');
        String w = at < 0 ? word : word.substring(0, at);
        String how = w.substring(0, w.indexOf(':'));
        String text = w.substring(w.indexOf(':') + 1);
        Object v = number ? (Object) Float.parseFloat(text) : text;
        switch (how) {
            case "set" -> ctx.setReturnValue(v);
            case "suggest" -> ctx.suggestReturnValue(v);
            case "insist" -> ctx.insistReturnValue(v);
            default -> ctx.setReturnValue(v, Ties.Merge.valueOf(how.toUpperCase(java.util.Locale.ROOT)));
        }
    }
}
