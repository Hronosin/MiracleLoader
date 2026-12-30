package test.locals;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Here;
import io.github.hronosin.miracle.rgct.HookContext;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;

import java.io.PrintStream;

/** Locals: by name, by type and number, in scope or not, at calls and returns; and a hook RGCT can't see read them. */
public final class LocalsMod implements MiracleMod {

    private static void deep1(HookContext ctx) {
        deep2(ctx);
    }

    private static void deep2(HookContext ctx) {
        deep3(ctx);
    }

    private static void deep3(HookContext ctx) {
        deep4(ctx);
    }

    private static void deep4(HookContext ctx) {
        deep5(ctx);
    }

    private static void deep5(HookContext ctx) {
        deep6(ctx);
    }

    private static void deep6(HookContext ctx) {
        System.out.println("[locals] deep: before=" + ctx.local("before"));
    }

    @Override
    public void transform(Rgct rgct) {
        Rgct.Call println = Rgct.call((Redirect.Do2<PrintStream, String>) PrintStream::println);
        rgct.target("net.minecraft.world.entity.player.Player")
                .method("heal")
                .interceptCall(println, 0, ctx -> {
                    System.out.println("[locals] in scope: " + ctx.localNames());
                    System.out.println("[locals] amount=" + ctx.local("amount") + " before=" + ctx.local("before")
                            + " after=" + ctx.local(int.class, 1) + " note=" + ctx.local(String.class));
                    try {
                        ctx.local(int.class);
                    } catch (IllegalArgumentException e) {
                        System.out.println("[locals] " + e.getMessage());
                    }
                    try {
                        ctx.local("ratio");
                    } catch (IllegalArgumentException e) {
                        System.out.println("[locals] " + e.getMessage());
                    }
                })
                .interceptCall(println, 1, ctx -> System.out.println("[locals] ratio=" + ctx.local(double.class)))
                .interceptReturn(ctx -> System.out.println("[locals] at return: " + ctx.localNames()
                        + ", returns " + ctx.returnValue()))
                .interceptCall(Rgct.call("java.lang.Math", "min", "(II)I"), ctx -> deep1(ctx))   // (1.50) six calls down, alone there
                .and()
                .method("move")
                .interceptReturn(ctx -> Elsewhere.read(ctx));       // a lambda calling into another class: not followed
        if (Boolean.getBoolean("locals.set")) {
            rgct.target("net.minecraft.world.entity.player.Player")
                    .method("heal")
                    .interceptCall(Rgct.call("java.lang.Math", "min", "(II)I"), ctx -> {
                        ctx.setLocal("before", 7);                       // before the sum is made: it shows
                        try {
                            ctx.setLocal("amount", 1);
                        } catch (IllegalArgumentException e) {
                            System.out.println("[locals] " + e.getMessage());
                        }
                        try {
                            ctx.setLocal("before", "seven");
                        } catch (IllegalArgumentException e) {
                            System.out.println("[locals] " + e.getMessage());
                        }
                    })
                    .interceptCall(println, 0, ctx -> ctx.setLocal(int.class, 1, 19))   // after: 19, so not "full"
                    .interceptReturn(ctx -> {
                        try {
                            ctx.setLocal("after", 0);
                        } catch (IllegalStateException e) {
                            System.out.println("[locals] " + e.getMessage());
                        }
                    });
        }
        if (Boolean.getBoolean("locals.wrap")) {
            rgct.target("net.minecraft.world.entity.player.Player")
                    .method("heal")
                    .wrap(Rgct.call("java.lang.Math", "min", "(II)I"),
                            (Integer a, Integer b, Redirect.Call2<Integer, Integer, Integer> original) -> {
                                Here here = original.here();
                                System.out.println("[locals] wrap min, locals " + here.localNames() + ", before=" + here.local("before"));
                                here.setLocal("before", 3);
                                return original.call(a, b);
                            })
                    .modifyResult(Rgct.call("java.lang.Math", "min", "(II)I"),
                            (Integer r, Here here) -> r - (int) here.local("before"))    // 20 - 3: after the wrap set it
                    .modifyArg(println, 0, (String s, Here here) -> s + " (amount " + here.local("amount") + ")");
        }
        if (Boolean.getBoolean("locals.blind")) {
            rgct.target("net.minecraft.world.entity.player.Player")
                    .method("heal")
                    .interceptCall(println, 0, ctx -> Elsewhere.set(ctx));
        }
    }

    /** Reads locals from a class of its own: RGCT can't follow it there. */
    static final class Elsewhere {
        static void set(HookContext ctx) {
            try {
                ctx.setLocal("after", 1);
            } catch (IllegalStateException e) {
                System.out.println("[locals] " + e.getMessage());
            }
        }

        static void read(HookContext ctx) {
            try {
                ctx.local("result");
            } catch (IllegalStateException e) {
                System.out.println("[locals] " + e.getMessage());
            }
        }
    }
}
