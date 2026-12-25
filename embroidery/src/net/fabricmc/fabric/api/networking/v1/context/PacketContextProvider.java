package net.fabricmc.fabric.api.networking.v1.context;

import io.github.hronosin.miracle.embroidery.Contexts;

/**
 * Miracle Embroidery's stand-in for Fabric API's face of what has a connection (the connection,
 * its listeners, the players), which Embroidery makes the game's classes implement: its
 * connection's {@link PacketContext}.
 */
public interface PacketContextProvider {

    /** The connection's context; anything else than the game's classes has none (Fabric's says "Implemented via mixin"). */
    default PacketContext getPacketContext() {
        return Contexts.of(this);
    }
}
