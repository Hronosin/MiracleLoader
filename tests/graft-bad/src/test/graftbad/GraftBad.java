package test.graftbad;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Rgct;

/** Grafts that RGCT turns down, each named by a system property. */
public final class GraftBad implements MiracleMod {

    public interface NoPrefix {
        int jumps();
    }

    public interface NotAnAccessor {
        int graft_bad$add(int a, int b);
    }

    public interface Mismatch {
        int graft_bad$size();

        void graft_bad$size(long value);
    }

    public interface Extends extends Runnable {
    }

    public interface Fine {
        int graft_bad$n();

        void graft_bad$n(int value);
    }

    @Override
    public void transform(Rgct rgct) {
        Class<?> which = switch (System.getProperty("graft.bad", "prefix")) {
            case "accessor" -> NotAnAccessor.class;
            case "mismatch" -> Mismatch.class;
            case "extends" -> Extends.class;
            case "twice" -> {
                rgct.target("net.minecraft.world.entity.Entity").graft(Fine.class);
                yield Fine.class;
            }
            default -> NoPrefix.class;
        };
        rgct.target("net.minecraft.world.entity.Entity").graft(which);
    }
}
