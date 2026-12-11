package test.callsite;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.world.entity.player.Player;

import java.io.PrintStream;

/** Hooks at calls: before, after, the nth one, and intercepting (callsite.cancel=true cancels the jump before its println, callsite.cancelAfter=true after it). */
public final class CallSiteMod implements MiracleMod {

    @Override
    public void transform(Rgct rgct) {
        boolean cancel = Boolean.getBoolean("callsite.cancel");
        boolean cancelAfter = Boolean.getBoolean("callsite.cancelAfter");
        rgct.target("net.minecraft.client.main.Main")
                .method("main")
                // main asks for two scores: Steve's (#0) and nobody's (#1)
                .atCall(Rgct.call(Player::getScore), 1, self -> System.out.println("[callsite] before nobody's score, self=" + self))
                .afterCall(Rgct.call(Player::explode), self -> System.out.println("[callsite] after the BOOM"))
                .atCall(Rgct.call(Player::explode), 5, self -> System.out.println("[callsite] never"));
        rgct.target("net.minecraft.world.entity.player.Player")
                .method("title")
                .atCall(Rgct.call(Player::getName), self -> System.out.println("[callsite] title asks a "
                        + self.getClass().getSimpleName() + " for its name"))
                .and()
                .method("jumpFromGround")
                .interceptCall(Rgct.call((Redirect.Do2<PrintStream, String>) PrintStream::println), ctx -> {   // println is overloaded: say which
                    System.out.println();
                    System.out.println("[callsite] between print and println, cancel=" + cancel);
                    if (cancel) {
                        ctx.cancel();
                    }
                })
                .interceptAfterCall(Rgct.call((Redirect.Do2<PrintStream, String>) PrintStream::println), ctx -> {
                    System.out.println("[callsite] after println, " + (cancelAfter ? "cancelling" : "going on"));
                    if (cancelAfter) {
                        ctx.cancel();
                    }
                })
                .and()
                .method("damage")
                .interceptCall(Rgct.call("java.io.PrintStream", "println", "(Ljava/lang/String;)V"), ctx -> System.out.println(
                        "[callsite] damage is about to be told: " + ctx.arg(0) + " from " + ctx.arg(1)));
    }
}
