package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.toolchain.Scroll;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Quasar on the client. Once a tick: which lights glow where (told by the server, asked for
 * here, or by a light's rules on the entities near), how bright each is now, and which blocks
 * need drawing again because one moved or changed. What the game's light lookups read is
 * {@link #glow}, from an array swapped in whole, so the threads that build the world's sections
 * read it without a lock.
 */
final class QuasarClient {

    /** Rules are tried on entities this near the camera; lights farther away don't show anyway. */
    static final double NEAR = 64;

    /** Which light where: on an entity (by its network id), or a spot. */
    record Key(Quasar.Light light, int entity, long spot) {
    }

    /** One that's glowing (or fading out), and since when. */
    static final class Lit {
        final long since;
        long gone = -1;
        Entity entity;
        Vec spot;
        int x;          // the block it was in, its whole level and how far that reached, as last drawn
        int y;
        int z;
        int shown;
        double reach;

        Lit(long since) {
            this.since = since;
        }
    }

    private static volatile QuasarMath.Glow[] glows = new QuasarMath.Glow[0];

    /** Asked for here, on this screen. */
    private static final Map<Key, Entity> HERE_ENTITIES = new ConcurrentHashMap<>();
    private static final Map<Key, Vec> HERE_SPOTS = new ConcurrentHashMap<>();
    /** Told by the server: the whole set, replaced by each state it sends. */
    private static volatile Map<Key, Vec> told = Map.of();
    private static final AtomicLong SPOTS = new AtomicLong(-1);

    /** Everything glowing or fading out, and how it was drawn last: the client thread's alone. */
    private static final Map<Key, Lit> LIT = new HashMap<>();
    private static long tick;
    private static ClientLevel lastLevel;

    private QuasarClient() {
    }

    // --- what the game's light lookups ask -------------------------------------------------------

    /** Whether anything glows at all: the lookups' way out, nearly free. */
    static boolean any() {
        return glows.length != 0;
    }

    /** The block light Quasar gives at this block, 0 if none: any thread. */
    static int glow(int x, int y, int z) {
        return QuasarMath.glow(glows, x, y, z);
    }

    /** Packed light coordinates with Quasar's block light where it's brighter. */
    static int coords(int packed, int x, int y, int z) {
        return QuasarMath.coords(packed, glow(x, y, z));
    }

    // --- what mods ask for -------------------------------------------------------------------------

    static void here(Quasar.Light light, Entity e, boolean on) {
        Key k = new Key(light, e.getId(), 0);
        if (on) {
            HERE_ENTITIES.put(k, e);
        } else {
            HERE_ENTITIES.remove(k);
        }
    }

    static Quasar.Spot spot(Quasar.Light light, Vec where) {
        long id = SPOTS.getAndDecrement();   // negative: never one of the server's
        Key k = new Key(light, 0, id);
        HERE_SPOTS.put(k, where);
        return new Quasar.Spot(light, id, where, () -> HERE_SPOTS.remove(k));
    }

    /** The server's state: every light it wants this player to see. */
    static void received(Scroll s) {
        int n = s.readInt();
        Map<Key, Vec> next = new HashMap<>();
        for (int i = 0; i < n; i++) {
            boolean spot = s.readBoolean();
            Quasar.Light light = Quasar.byId(s.readString());
            if (spot) {
                long id = s.readLong();
                Vec at = new Vec(s.readDouble(), s.readDouble(), s.readDouble());
                if (light != null) {
                    next.put(new Key(light, 0, id), at);
                }
            } else {
                int entity = s.readInt();
                if (light != null) {
                    next.put(new Key(light, entity, 0), Vec.ZERO);
                }
            }
        }
        told = next;
    }

    // --- once a tick --------------------------------------------------------------------------------

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != lastLevel) {
            // another world (or none): nothing carries over, and the server tells this one anew
            LIT.clear();
            HERE_ENTITIES.clear();
            HERE_SPOTS.clear();
            told = Map.of();
            glows = new QuasarMath.Glow[0];
            lastLevel = level;
        }
        if (level == null) {
            return;
        }
        tick++;

        // what should glow now
        Map<Key, Object> wanted = new HashMap<>();
        HERE_ENTITIES.forEach((k, e) -> {
            if (!e.isRemoved() && e.level() == level) {
                wanted.put(k, e);
            }
        });
        HERE_SPOTS.forEach(wanted::put);
        told.forEach((k, at) -> {
            if (k.spot() != 0) {
                wanted.put(k, at);
            } else {
                Entity e = level.getEntity(k.entity());
                if (e != null) {
                    wanted.put(k, e);
                }
            }
        });
        if (!Quasar.RULED.isEmpty() && mc.getCameraEntity() != null) {
            Entity eye = mc.getCameraEntity();
            for (Entity e : level.entitiesForRendering()) {
                if (e.distanceToSqr(eye) > NEAR * NEAR) {
                    continue;
                }
                for (Quasar.Light l : Quasar.RULED) {
                    if (ruled(l, e)) {
                        wanted.put(new Key(l, e.getId(), 0), e);
                    }
                }
            }
        }

        // start what's new, fade out what's gone, forget what's done fading
        wanted.forEach((k, what) -> {
            Lit lit = LIT.get(k);
            if (lit == null || lit.gone >= 0) {
                Lit fresh = new Lit(tick);
                if (lit != null) {
                    fresh.x = lit.x;           // what was drawn there still needs undrawing
                    fresh.y = lit.y;
                    fresh.z = lit.z;
                    fresh.shown = lit.shown;
                    fresh.reach = lit.reach;
                }
                lit = fresh;
                LIT.put(k, lit);
            }
            if (what instanceof Entity e) {
                lit.entity = e;
            } else {
                lit.spot = (Vec) what;
            }
        });
        List<QuasarMath.Glow> now = new ArrayList<>();
        var it = LIT.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            Key k = en.getKey();
            Lit lit = en.getValue();
            if (!wanted.containsKey(k) && lit.gone < 0) {
                lit.gone = tick;
            }
            Vec at = lit.entity != null ? Geodesic.middle(lit.entity) : lit.spot;
            double fade = k.light().fadeAt(tick - lit.since, lit.gone < 0 ? -1 : tick - lit.gone);
            double v = lit.gone >= 0 && fade <= 0 ? 0
                    : Math.max(0, Math.min(15, k.light().levelAt(tick - lit.since, Objects.hash(k)) * fade));
            boolean done = lit.gone >= 0 && fade <= 0;
            redraw(level, lit, at, done ? 0 : v, k.light().falloff);
            if (done) {
                it.remove();
            } else if (v > 0) {
                now.add(new QuasarMath.Glow(at.x(), at.y(), at.z(), v, k.light().falloff));
            }
        }
        glows = now.toArray(new QuasarMath.Glow[0]);
    }

    private static boolean ruled(Quasar.Light l, Entity e) {
        for (var test : l.rules) {
            try {
                if (test.test(e)) {
                    return true;
                }
            } catch (RuntimeException broken) {
                EventHorizon.LOG.accept(l + ": a rule threw " + broken + " on " + e + "; it's taken off");
                l.rules.remove(test);
            }
        }
        return false;
    }

    /**
     * When the light moved to another block or its whole level changed, the sections it lit
     * before and lights now are drawn again: they're where what the world shows changes.
     */
    private static void redraw(ClientLevel level, Lit lit, Vec at, double v, double falloff) {
        int shown = (int) Math.round(v);
        int[] b = at.block();
        boolean moved = b[0] != lit.x || b[1] != lit.y || b[2] != lit.z;
        if (shown == lit.shown && (shown == 0 || !moved)) {
            return;
        }
        if (lit.shown > 0) {
            dirtyAround(level, lit.x, lit.y, lit.z, lit.reach);
        }
        lit.x = b[0];
        lit.y = b[1];
        lit.z = b[2];
        lit.shown = shown;
        lit.reach = shown / falloff + 1;
        if (shown > 0) {
            dirtyAround(level, b[0], b[1], b[2], lit.reach);
        }
    }

    private static void dirtyAround(ClientLevel level, int x, int y, int z, double reach) {
        int r = (int) Math.ceil(reach);
        level.setSectionRangeDirty((x - r) >> 4, (y - r) >> 4, (z - r) >> 4, (x + r) >> 4, (y + r) >> 4, (z + r) >> 4);
    }

    /** How many lights glow on this screen right now (for /horizon). */
    static int count() {
        return glows.length;
    }
}
