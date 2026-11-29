package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.toolchain.Scroll;
import io.github.hronosin.miracle.toolchain.Telepathy;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Quasar on the server: which lights glow on which entities and spots, and every player told
 * the ones near them. Not as changes but as a whole: every few ticks each player's set is worked
 * out again and sent when it's different (and once in a while anyway), so a player who comes
 * near, changes worlds or joins late sees what's there, and nothing is left glowing by mistake.
 */
final class QuasarWire {

    static final Telepathy.Channel CHANNEL = Telepathy.channel("event-horizon:quasar");

    /** How near a light must be to a player for them to be told. */
    static final double REACH = 64;
    /** How often each player's set is worked out again, and sent at least this often x 20. */
    static final int EVERY = 5;

    record OnEntity(Quasar.Light light, Entity entity) {
    }

    record OnSpot(Quasar.Light light, ServerLevel level, Vec where, long id) {
    }

    private static final Set<OnEntity> ENTITIES = ConcurrentHashMap.newKeySet();
    private static final Map<Long, OnSpot> SPOTS = new ConcurrentHashMap<>();
    private static final AtomicLong IDS = new AtomicLong(1);
    /** What each player was told last, and when. */
    private static final Map<UUID, List<Object>> TOLD = new HashMap<>();
    private static final Map<UUID, Long> TOLD_AT = new HashMap<>();
    private static long tick;

    private QuasarWire() {
    }

    static void wire() {
        CHANNEL.onClient(scroll -> QuasarClient.received(scroll));   // a lambda: a server never loads QuasarClient
    }

    static void on(Quasar.Light light, Entity e) {
        server(e, light + ".on(entity)", "here(entity)");
        ENTITIES.add(new OnEntity(light, e));
    }

    static void off(Quasar.Light light, Entity e) {
        server(e, light + ".off(entity)", "stopHere(entity)");
        ENTITIES.remove(new OnEntity(light, e));
    }

    static Quasar.Spot at(Quasar.Light light, ServerLevel level, Vec where) {
        long id = IDS.getAndIncrement();
        SPOTS.put(id, new OnSpot(light, level, where, id));
        return new Quasar.Spot(light, id, where, () -> SPOTS.remove(id));
    }

    private static void server(Entity e, String what, String instead) {
        if (!(e.level() instanceof ServerLevel)) {
            throw new IllegalStateException(what + " is for the server; on a client, " + instead + ".");
        }
    }

    static void tick(MinecraftServer server) {
        tick++;
        if (tick % EVERY != 0) {
            return;
        }
        ENTITIES.removeIf(o -> o.entity().isRemoved());
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            List<Object> near = new ArrayList<>();
            for (OnEntity o : ENTITIES) {
                if (o.entity().level() == p.level() && o.entity().distanceToSqr(p) <= REACH * REACH) {
                    near.add(o);
                }
            }
            Vec eye = Geodesic.position(p);
            for (OnSpot o : SPOTS.values()) {
                if (o.level() == p.level() && o.where().distance(eye) <= REACH) {
                    near.add(o);
                }
            }
            UUID who = p.getUUID();
            boolean due = tick - TOLD_AT.getOrDefault(who, Long.MIN_VALUE / 2) >= EVERY * 20L;
            if (!due && near.equals(TOLD.get(who))) {
                continue;
            }
            if (near.isEmpty() && !TOLD.containsKey(who)) {
                continue;   // never told anything, nothing to tell
            }
            Scroll s = new Scroll().writeInt(near.size());
            for (Object o : near) {
                if (o instanceof OnEntity e) {
                    s.writeBoolean(false).writeString(e.light().id).writeInt(e.entity().getId());
                } else {
                    OnSpot sp = (OnSpot) o;
                    s.writeBoolean(true).writeString(sp.light().id).writeLong(sp.id())
                            .writeDouble(sp.where().x()).writeDouble(sp.where().y()).writeDouble(sp.where().z());
                }
            }
            CHANNEL.toPlayer(p, s);
            TOLD.put(who, near);
            TOLD_AT.put(who, tick);
        }
    }

    static void left(ServerPlayer p) {
        TOLD.remove(p.getUUID());
        TOLD_AT.remove(p.getUUID());
    }

    static void reset() {
        ENTITIES.clear();
        SPOTS.clear();
        TOLD.clear();
        TOLD_AT.clear();
        tick = 0;
    }

    static int count() {
        return ENTITIES.size() + SPOTS.size();
    }

    static Map<String, Integer> byLight() {
        Map<String, Integer> m = new HashMap<>();
        ENTITIES.forEach(o -> m.merge(o.light().id, 1, Integer::sum));
        SPOTS.values().forEach(o -> m.merge(o.light().id, 1, Integer::sum));
        return m;
    }
}
