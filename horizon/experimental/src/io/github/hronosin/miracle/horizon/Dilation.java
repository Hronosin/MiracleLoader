package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.api.Mods;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Dilation (boring name: Local time): time that runs at its own speed in one place, or for one
 * entity, as it does near a black hole. A stasis field where mobs hang in the air and furnaces
 * stop; a mob that lives at triple speed; a greenhouse where crops grow twice as fast. The rest
 * of the world runs on as usual. For the whole game at once, MiracleToolChain's {@code Joshua}.
 *
 * <pre>{@code
 * Dilation.around(level, center, 8, 0).lasting(100);   // 8 blocks of stopped time, for 5 seconds
 * Dilation.around(wizard, 6, 0.25);                    // everything near the wizard at quarter speed
 * Dilation.of(zombie, 3);                              // one zombie at triple speed, until .end()
 * }</pre>
 *
 * <p>A factor of 1 is normal time, 0 stopped, 0.5 half speed, 2 double (8 at most). What it
 * slows, speeds up or stops: entities other than players (players' time is their own: their
 * game moves them), block entities (furnaces, hoppers, spawners...), and the random ticks that
 * grow crops, spread grass and melt ice. Not scheduled block ticks (redstone, fluids): those keep
 * the world's time. A slowed thing ticks some ticks and skips others; a sped-up one ticks
 * several times in one; time stopped is no ticks at all.
 *
 * <p><b>Merge rules</b>, Penrose's: where several bubbles overlap, their factors multiply, in an
 * order fixed by mod id, and any 0 stops time there. A bubble around an entity doesn't touch the
 * entity itself; one {@link #of} it does. Server side; every bubble ends with the world, and one
 * tied to an entity ends when the entity is gone.
 */
@Experimental
public final class Dilation {

    static final double MAX = 8;
    private static final List<Bubble> BUBBLES = new CopyOnWriteArrayList<>();
    private static final AtomicLong SEQ = new AtomicLong();
    private static final Comparator<Bubble> ORDER = Comparator.comparing((Bubble x) -> x.mod).thenComparingLong(x -> x.seq);
    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    /** What each slowed or sped-up thing has saved up of a tick: the fractions of ticks it's owed. */
    private static final Map<Object, double[]> OWED = new WeakHashMap<>();
    /** Fast path for the hooks: false while there's no bubble anywhere. */
    static volatile boolean any;

    private Dilation() {
    }

    /** Time at {@code factor} within {@code radius} blocks of a point. */
    public static Bubble around(ServerLevel level, Vec3 center, double radius, double factor) {
        return add(new Bubble(owner(), factor(factor), level, () -> center, radius, null, null));
    }

    /** Time at {@code factor} within {@code radius} blocks of a block's middle. */
    public static Bubble around(ServerLevel level, BlockPos center, double radius, double factor) {
        return around(level, Vec3.atCenterOf(center), radius, factor);
    }

    /** Time at {@code factor} around an entity, following it; the entity's own time stays as it was. */
    public static Bubble around(Entity holder, double radius, double factor) {
        if (!(holder.level() instanceof ServerLevel level)) {
            throw new IllegalArgumentException("Dilation.around: on the server, with a server's entity");
        }
        return add(new Bubble(owner(), factor(factor), level, holder::position, radius, holder, null));
    }

    /** One entity's time at {@code factor} (players' isn't the server's to change: it does nothing to them). */
    public static Bubble of(Entity entity, double factor) {
        return add(new Bubble(owner(), factor(factor), null, null, 0, null, entity));
    }

    /** The factor an entity's time runs at now, all bubbles merged. */
    public static double factorOf(Entity e) {
        if (!any || e instanceof Player) {
            return 1;
        }
        double f = 1;
        Vec3 at = null;
        for (Bubble b : BUBBLES) {
            if (b.target != null) {
                if (b.target == e) {
                    f *= b.factor;
                }
            } else if (b.holder != e && b.level == e.level()) {
                if (at == null) {
                    at = e.position();
                }
                if (b.contains(at)) {
                    f *= b.factor;
                }
            }
        }
        return f;
    }

    /** The factor time runs at at a block now. */
    public static double factorAt(ServerLevel level, BlockPos pos) {
        if (!any) {
            return 1;
        }
        double f = 1;
        Vec3 at = null;
        for (Bubble b : BUBBLES) {
            if (b.target == null && b.level == level) {
                if (at == null) {
                    at = Vec3.atCenterOf(pos);
                }
                if (b.contains(at)) {
                    f *= b.factor;
                }
            }
        }
        return f;
    }

    /** A stretch of time of its own: how long it lasts, and a way to end it. */
    public static final class Bubble {
        final String mod;
        final long seq;
        final double factor;
        final ServerLevel level;
        final Supplier<Vec3> center;
        final double radius2;
        final Entity holder;
        final Entity target;
        volatile int left = -1;
        volatile boolean ended;

        private Bubble(String mod, double factor, ServerLevel level, Supplier<Vec3> center, double radius,
                       Entity holder, Entity target) {
            this.mod = mod;
            this.seq = SEQ.incrementAndGet();
            this.factor = factor;
            this.level = level;
            this.center = center;
            this.radius2 = radius * radius;
            this.holder = holder;
            this.target = target;
        }

        /** Ends it after {@code ticks} of the server's ticks (it lasts until {@link #end} otherwise). */
        public Bubble lasting(int ticks) {
            this.left = Math.max(1, ticks);
            return this;
        }

        /** Ends it now. */
        public void end() {
            ended = true;
            BUBBLES.remove(this);
            any = !BUBBLES.isEmpty();
        }

        /** True until it ends. */
        public boolean active() {
            return !ended;
        }

        public double factor() {
            return factor;
        }

        boolean contains(Vec3 p) {
            return p.distanceToSqr(center.get()) <= radius2;
        }

        @Override
        public String toString() {
            return mod + " ×" + factor + (target != null ? " for " + target.getName().getString() : " around "
                    + center.get()) + (left > 0 ? " (" + left + " ticks left)" : "");
        }
    }

    // --- the hooks' side ------------------------------------------------------------------------

    /** How many times something at {@code factor} ticks this tick: what it's owed, whole ticks of it. */
    static int steps(Object who, double factor) {
        if (factor <= 0) {
            return 0;
        }
        double[] owed = OWED.computeIfAbsent(who, k -> new double[1]);
        owed[0] += factor;
        int n = (int) owed[0];
        owed[0] -= n;
        return n;
    }

    /** For things with no identity to owe to (a random tick): whole ticks, and a fraction by chance. */
    static int stepsByChance(double factor) {
        if (factor <= 0) {
            return 0;
        }
        int n = (int) factor;
        return ThreadLocalRandom.current().nextDouble() < factor - n ? n + 1 : n;
    }

    /** Every server tick: bubbles count down, and end when their time or their entity is gone. */
    static void tick() {
        for (Bubble b : BUBBLES) {
            if (b.left > 0 && --b.left == 0
                    || b.holder != null && b.holder.isRemoved()
                    || b.target != null && b.target.isRemoved()) {
                b.end();
            }
        }
    }

    static void reset() {
        BUBBLES.clear();
        OWED.clear();
        any = false;
    }

    static List<Bubble> all() {
        return List.copyOf(BUBBLES);
    }

    /** In its place in the order (by mod id, then as made), so factors multiply the same way every time. */
    private static synchronized Bubble add(Bubble b) {
        int i = 0;
        for (Bubble x : BUBBLES) {
            if (ORDER.compare(x, b) > 0) {
                break;
            }
            i++;
        }
        BUBBLES.add(i, b);
        any = true;
        return b;
    }

    private static double factor(double f) {
        if (Double.isNaN(f) || f < 0) {
            throw new IllegalArgumentException("Dilation: a factor of 0 (stopped) or more, not " + f);
        }
        return Math.min(f, MAX);
    }

    private static String owner() {
        Class<?> cls = WALKER.walk(frames -> frames.map(StackWalker.StackFrame::getDeclaringClass)
                .filter(c -> c != Dilation.class).findFirst().orElse(Dilation.class));
        return Mods.owner(cls).map(Mods.Mod::id).orElse("?");
    }
}
