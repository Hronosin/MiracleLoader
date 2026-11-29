package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.toolchain.Scroll;
import io.github.hronosin.miracle.toolchain.Telepathy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Nebulae on entities, server to client: a particle type can't carry an entity, so
 * {@link Nebula#play(Entity)} and {@link Nebula#stop(Entity)} go by the library's Telepathy, as
 * the nebula's id, the entity's network id, and whether to stop.
 */
final class NebulaWire {

    static final Telepathy.Channel CHANNEL = Telepathy.channel("event-horizon:nebula");

    /** How near a player must be to be told (the game shows particles to 32 blocks, forced ones to 512). */
    static final double REACH = 64;

    private NebulaWire() {
    }

    /** Both sides, in onLaunch: what a client does when told. */
    static void wire() {
        CHANNEL.onClient(scroll -> NebulaClient.received(scroll));
    }

    static void send(Nebula n, Entity e, boolean stop) {
        if (!(e.level() instanceof ServerLevel level)) {
            throw new IllegalStateException(n + (stop ? ".stop(entity)" : ".play(entity)") + " is for the server;"
                    + " on a client, " + (stop ? "stopHere(entity)" : "here(entity)") + ".");
        }
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(e) <= REACH * REACH) {
                CHANNEL.toPlayer(p, new Scroll().writeString(n.id).writeInt(e.getId()).writeBoolean(stop));
            }
        }
    }
}
