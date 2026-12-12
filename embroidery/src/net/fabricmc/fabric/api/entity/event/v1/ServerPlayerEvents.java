package net.fabricmc.fabric.api.entity.event.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerPlayer;

/** Miracle Embroidery's stand-in for Fabric API's: a server player's life. */
public final class ServerPlayerEvents {

    /** A player is made anew (respawn, back from the End) from the old one: copy what's yours over. */
    public static final Event<CopyFrom> COPY_FROM = EventFactory.createArrayBacked(CopyFrom.class,
            callbacks -> (oldPlayer, newPlayer, alive) -> {
                for (CopyFrom c : callbacks) {
                    c.copyFromPlayer(oldPlayer, newPlayer, alive);
                }
            });

    private ServerPlayerEvents() {
    }

    @FunctionalInterface
    public interface CopyFrom {
        void copyFromPlayer(ServerPlayer oldPlayer, ServerPlayer newPlayer, boolean alive);
    }
}
