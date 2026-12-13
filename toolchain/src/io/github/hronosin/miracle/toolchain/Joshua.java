package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;
import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTickRateManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Joshua (boring name: {@link TickRate}): the whole game faster or slower for a while, or
 * standing still. "Sun, stand thou still", and it did, for about a day. The same as the game's
 * {@code /tick rate} and {@code /tick freeze}, for code, and shared between mods.
 *
 * <pre>{@code
 * Joshua.rate(0.5, 200);          // half speed, for the next 200 ticks
 * Joshua.rate(3, 100);            // three times as fast
 * Decree d = Joshua.standStill(60);  // everything but players stops; d.end() ends it early
 * }</pre>
 *
 * <p><b>Merge rules</b>, the same as Blessings' and Event Horizon's Penrose: the game runs at
 * {@code base × Π factors} ticks a second, the factors multiplied in an order fixed by mod id, so
 * the result is the same whatever order mods asked in; any decree to stand still wins over every
 * rate. The base is the rate the game had when the first decree began (20, unless an operator
 * set another), and an operator's {@code /tick rate} while decrees last becomes the new base. The
 * game's limits apply: at least 1 tick a second, at most 10000.
 *
 * <p>A decree lasts its ticks as the server runs them: half speed for 200 ticks is 20 seconds.
 * Ticks count while the game stands still too, so 60 ticks of it is 3 seconds. When the last
 * decree ends, the game goes back to the base, and thaws if it was a decree that froze it.
 * Server side only; everything ends with the world.
 */
public class Joshua {

    static final String KEY = "joshua";
    private static final List<Decree> DECREES = new CopyOnWriteArrayList<>();
    private static final AtomicLong SEQ = new AtomicLong();

    // the server thread's own state
    private static boolean ruling;
    private static float base;
    private static float lastSet;
    private static boolean froze;

    protected Joshua() {
    }

    /**
     * The game at {@code factor} times its speed (0.5 half, 2 double) for {@code ticks}. Factors
     * from several decrees multiply.
     */
    public static Decree rate(double factor, int ticks) {
        if (!(factor > 0) || Double.isInfinite(factor)) {
            throw new IllegalArgumentException("Joshua.rate(" + factor + ", ...): a factor above 0; to stop time, standStill()");
        }
        return decree("Joshua.rate", factor, false, ticks);
    }

    /** Everything but players stops for {@code ticks}, as with {@code /tick freeze}. */
    public static Decree standStill(int ticks) {
        return decree("Joshua.standStill", 1, true, ticks);
    }

    /** The factor all decrees make now (1 with none), and 0 while one stands the game still. */
    public static double factor() {
        double f = 1;
        for (Decree d : ordered()) {
            if (d.still) {
                return 0;
            }
            f *= d.factor;
        }
        return f;
    }

    private static Decree decree(String what, double factor, boolean still, int ticks) {
        Mods.Mod mod = Faithful.check(what, KEY);
        if (ticks <= 0) {
            throw new IllegalArgumentException(what + "(..., " + ticks + "): for at least a tick");
        }
        Decree d = new Decree(mod.id(), factor, still, ticks, SEQ.incrementAndGet());
        DECREES.add(d);
        return d;
    }

    private static List<Decree> ordered() {
        List<Decree> all = new ArrayList<>(DECREES);
        all.sort(Comparator.comparing((Decree d) -> d.mod).thenComparingLong(d -> d.seq));
        return all;
    }

    /** A decree in force: how long it has left, and a way to end it early. */
    public static final class Decree {
        final String mod;
        final double factor;
        final boolean still;
        final long seq;
        volatile int left;

        private Decree(String mod, double factor, boolean still, int ticks, long seq) {
            this.mod = mod;
            this.factor = factor;
            this.still = still;
            this.left = ticks;
            this.seq = seq;
        }

        /** Ends it now; the game takes the others' word from the next tick. */
        public void end() {
            left = 0;
        }

        /** True until its ticks run out or it's ended. */
        public boolean active() {
            return left > 0;
        }

        /** Ticks left. */
        public int left() {
            return Math.max(0, left);
        }

        @Override
        public String toString() {
            return mod + (still ? " stands still" : " ×" + factor) + " (" + left() + " ticks left)";
        }
    }

    // --- installation (startup, in the library's name) ------------------------------------------

    static void install(Rgct rgct) {
        rgct.target("net.minecraft.server.MinecraftServer")
                .method("tickServer", "(Ljava/util/function/BooleanSupplier;)V")
                .atReturn(self -> tick((MinecraftServer) self));
        rgct.target("net.minecraft.server.MinecraftServer")
                .method("stopServer", "()V")
                .atHead(self -> forget());
    }

    /** After each server tick: count down, then make the game's rate what the decrees say. */
    static void tick(MinecraftServer server) {
        for (Decree d : DECREES) {
            if (--d.left <= 0) {
                DECREES.remove(d);
            }
        }
        ServerTickRateManager trm = server.tickRateManager();
        if (DECREES.isEmpty()) {
            if (ruling) {
                // the last decree is over: back to how the game was
                if (Math.abs(trm.tickrate() - lastSet) < 1e-3f) {
                    trm.setTickRate(base);
                }
                if (froze && trm.isFrozen()) {
                    trm.setFrozen(false);
                }
                ruling = false;
                froze = false;
            }
            return;
        }
        double factor = 1;
        boolean still = false;
        for (Decree d : ordered()) {
            factor *= d.factor;
            still |= d.still;
        }
        if (!ruling) {
            ruling = true;
            base = trm.tickrate();
            lastSet = base;
            froze = false;
        } else if (Math.abs(trm.tickrate() - lastSet) >= 1e-3f) {
            // an operator set a rate while decrees last: that's the base now
            base = trm.tickrate();
            Log.info("MiracleToolChain: the tick rate was set to " + base + " while Joshua's decrees last; that's their base now.");
        }
        float want = (float) Math.clamp(base * factor, 1.0, 10000.0);
        if (Math.abs(want - trm.tickrate()) >= 1e-3f) {
            trm.setTickRate(want);
        }
        lastSet = trm.tickrate();
        if (still && !trm.isFrozen()) {
            trm.setFrozen(true);
            froze = true;
        } else if (!still && froze && trm.isFrozen()) {
            trm.setFrozen(false);
            froze = false;
        }
    }

    /** Everything ends with the world. */
    static void forget() {
        DECREES.clear();
        ruling = false;
        froze = false;
    }

    /** Decrees in force, for the self-test. */
    static int count() {
        return DECREES.size();
    }
}
