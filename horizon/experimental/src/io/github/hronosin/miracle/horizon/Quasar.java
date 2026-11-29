package io.github.hronosin.miracle.horizon;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Predicate;

/**
 * Light that moves and changes (boring name: Lights): a torch in a hand lighting the cave
 * around it, a glowing boss, a lamp that flickers, a spot that pulses. Drawn through the game's
 * own light, so blocks, entities, particles and block entities all take it, and nothing of the
 * game's light engine is replaced: the world's light stays as it was, and mobs still spawn
 * where it's dark. On the client only, for the eye.
 *
 * <pre>{@code
 * TORCH = Quasar.light("mymod:torch", 14).flicker(1).held("minecraft:torch");   // onLaunch(), both sides
 * HALO = Quasar.light("mymod:halo", 10).pulse(40, 3).fade(20, 40);
 * HALO.on(boss);                                // server: everyone near sees it follow the boss
 * HALO.at(level, altar);                        // server: a glowing spot, until .off()
 * }</pre>
 *
 * <p>How bright a light is at a block: its level now, minus its distance from the light (in
 * blocks, from the light to the block's middle) times its falloff, as near as a whole level gets;
 * the brightest light there wins, and the world's own light where it's brighter. It goes through
 * walls (the world's light doesn't), and blocks are drawn again when a light moves to another
 * block or changes its level, so a light that flickers costs more than one that doesn't.
 */
@Experimental
public final class Quasar {

    static final Map<String, Light> LIGHTS = new ConcurrentHashMap<>();
    /** Lights that glow on entities they're true for, checked on clients. */
    static final List<Light> RULED = new CopyOnWriteArrayList<>();

    private Quasar() {
    }

    /**
     * A light, {@code level} 0 to 15 (a torch is 14, glowstone 15). Both sides, in onLaunch:
     * the server only sends its id, so the client must know it by the same one.
     */
    public static Light light(String id, int level) {
        if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
            throw new IllegalArgumentException("Quasar.light(\"" + id + "\"): an id looks like mymod:torch");
        }
        Light l = new Light(id, check(level, "level"));
        if (LIGHTS.putIfAbsent(id, l) != null) {
            throw new IllegalArgumentException("Quasar.light(\"" + id + "\") twice: one light per id");
        }
        return l;
    }

    /** Smooth noise, -1 to 1, about three wavers a second: the same for the same seed and tick. */
    static double wobble(long seed, long ticks) {
        Noise n = NOISE.computeIfAbsent(seed & 1023, Noise::new);
        return Math.max(-1, Math.min(1, n.at(ticks / 7.0) * 1.6));
    }

    private static final Map<Long, Noise> NOISE = new ConcurrentHashMap<>();

    /** In either hand, or lying on the ground: by id, each item's answer kept. */
    static boolean holds(Entity e, Set<String> ids, Map<Item, Boolean> known) {
        if (e instanceof net.minecraft.world.entity.LivingEntity l) {
            return one(l.getMainHandItem().getItem(), ids, known) || one(l.getOffhandItem().getItem(), ids, known);
        }
        if (e instanceof net.minecraft.world.entity.item.ItemEntity d) {
            return one(d.getItem().getItem(), ids, known);
        }
        return false;
    }

    private static boolean one(Item item, Set<String> ids, Map<Item, Boolean> known) {
        Boolean b = known.get(item);
        if (b == null) {
            b = ids.contains(String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item)));
            known.put(item, b);
        }
        return b;
    }

    static Light byId(String id) {
        return LIGHTS.get(id);
    }

    private static int check(int level, String what) {
        if (level < 0 || level > 15) {
            throw new IllegalArgumentException("Quasar: " + what + " " + level + " isn't 0 to 15");
        }
        return level;
    }

    /** A kind of light: how bright, how it changes, and where it glows. */
    @Experimental
    public static final class Light {

        final String id;
        volatile int level;
        volatile double falloff = 1;
        volatile double flicker;
        volatile int pulseTicks;
        volatile double pulse;
        volatile int blinkOn;
        volatile int blinkOff;
        volatile int fadeIn;
        volatile int fadeOut;
        volatile DoubleUnaryOperator shine;
        final List<Predicate<Entity>> rules = new CopyOnWriteArrayList<>();

        Light(String id, int level) {
            this.id = id;
            this.level = level;
        }

        public String id() {
            return id;
        }

        /** Wavers by up to {@code levels} either way, smoothly, like a flame. */
        public Light flicker(double levels) {
            flicker = Math.max(0, levels);
            return this;
        }

        /** Swells and fades by {@code levels} either way, once every {@code ticks}. */
        public Light pulse(int ticks, double levels) {
            if (ticks < 2) {
                throw new IllegalArgumentException(this + ": pulse(" + ticks + ", ...) wants 2 ticks or more");
            }
            pulseTicks = ticks;
            pulse = Math.max(0, levels);
            return this;
        }

        /** On for {@code on} ticks, off for {@code off}, again and again: a strobe, a warning lamp. */
        public Light blink(int on, int off) {
            if (on < 1 || off < 1) {
                throw new IllegalArgumentException(this + ": blink(" + on + ", " + off + ") wants a tick or more of each");
            }
            blinkOn = on;
            blinkOff = off;
            return this;
        }

        /** Comes up over {@code in} ticks when it starts, and dies down over {@code out} when it stops. */
        public Light fade(int in, int out) {
            fadeIn = Math.max(0, in);
            fadeOut = Math.max(0, out);
            return this;
        }

        /** How far it reaches at its level, in blocks (its level by default, as the world's light). */
        public Light reach(double blocks) {
            if (!(blocks > 0)) {
                throw new IllegalArgumentException(this + ": reach(" + blocks + ") wants more than 0 blocks");
            }
            falloff = level / blocks;
            return this;
        }

        /**
         * Its level as you like it: {@code level} of the seconds since it came on, 0 to 15 (more
         * or less is cut off). Takes the place of its level, flicker, pulse and blink; fade still
         * applies.
         */
        public Light shine(DoubleUnaryOperator level) {
            shine = level;
            return this;
        }

        /**
         * Client: glows on any entity holding one of these items (either hand), and on them lying
         * on the ground: ids like {@code "minecraft:torch"}, so nothing of the game is touched
         * before it's ready. Say it on both sides anyway: it's harmless on a server.
         */
        public Light held(String... items) {
            for (String id : items) {
                if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
                    throw new IllegalArgumentException(this + ": held(\"" + id + "\"): an item id looks like minecraft:torch");
                }
            }
            Set<String> ids = Set.of(items);
            Map<Item, Boolean> known = new ConcurrentHashMap<>();
            return whenever(e -> holds(e, ids, known));
        }

        /** Client: glows on any entity near that {@code test} is true for, such as {@code Entity::isOnFire}. */
        public Light whenever(Predicate<Entity> test) {
            rules.add(test);
            if (!RULED.contains(this)) {
                RULED.add(this);
            }
            return this;
        }

        /** Server: glows on {@code entity}, following it, for every player near, until {@link #off} or it's gone. */
        public void on(Entity entity) {
            QuasarWire.on(this, entity);
        }

        /** Server: stops glowing on {@code entity}. */
        public void off(Entity entity) {
            QuasarWire.off(this, entity);
        }

        /** Server: a glowing spot at {@code where}, for every player near, until its {@link Spot#off}. */
        public Spot at(ServerLevel level, Vec where) {
            return QuasarWire.at(this, level, where);
        }

        /** Client: {@link #on(Entity)}, on this screen only. */
        public void here(Entity entity) {
            QuasarClient.here(this, entity, true);
        }

        /** Client: {@link #off(Entity)}, on this screen only. */
        public void stopHere(Entity entity) {
            QuasarClient.here(this, entity, false);
        }

        /** Client: {@link #at}, on this screen only. */
        public Spot here(Vec where) {
            return QuasarClient.spot(this, where);
        }

        /** Its level {@code ticks} after it came on, before fading; {@code seed} keeps two flickers apart. */
        double levelAt(long ticks, long seed) {
            DoubleUnaryOperator f = shine;
            if (f != null) {
                return f.applyAsDouble(ticks / 20.0);
            }
            if (blinkOn > 0 && ticks % (blinkOn + blinkOff) >= blinkOn) {
                return 0;
            }
            double v = level;
            if (pulseTicks > 0) {
                v += pulse * Math.sin(2 * Math.PI * ticks / pulseTicks);
            }
            if (flicker > 0) {
                v += flicker * wobble(seed, ticks);
            }
            return v;
        }

        /** How much of it shows {@code ticks} after it came on, and {@code goneFor} ticks after it stopped (-1: it hasn't). */
        double fadeAt(long ticks, long goneFor) {
            double in = fadeIn > 0 ? Math.min(1, (double) ticks / fadeIn) : 1;
            if (goneFor < 0) {
                return in;
            }
            return fadeOut > 0 ? in * Math.max(0, 1 - (double) goneFor / fadeOut) : 0;
        }

        @Override
        public String toString() {
            return "light " + id;
        }
    }

    /** A glowing spot, from {@link Light#at} or {@link Light#here(Vec)}. */
    @Experimental
    public static final class Spot {

        final Light light;
        final long id;
        final Vec where;
        volatile boolean on = true;
        final Runnable stop;

        Spot(Light light, long id, Vec where, Runnable stop) {
            this.light = light;
            this.id = id;
            this.where = where;
            this.stop = stop;
        }

        /** Stops it (with its fade out). */
        public void off() {
            if (on) {
                on = false;
                stop.run();
            }
        }

        public boolean on() {
            return on;
        }

        public Vec where() {
            return where;
        }

        @Override
        public String toString() {
            return light + " at " + where;
        }
    }
}
