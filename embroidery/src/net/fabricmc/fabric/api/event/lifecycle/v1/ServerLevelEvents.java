package net.fabricmc.fabric.api.event.lifecycle.v1;

import io.github.hronosin.miracle.embroidery.Selvage;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Miracle Embroidery's stand-in for Fabric API's: a server's levels made and closed. */
public final class ServerLevelEvents {

    /** A level is made and in the server's list, as the server starts. */
    public static final Event<Load> LOAD = EventFactory.create(Load.class);

    /**
     * A level is about to close, as the server stops. Fabric's own listener tells its block entities
     * and entities they unload; here it's registered before any mod's, one of the orders Fabric allows
     * (it registers its own in its module's initializer, among the mods', which it doesn't order).
     */
    public static final Event<Unload> UNLOAD = EventFactory.create(Unload.class);

    static {
        UNLOAD.register(Selvage::levelEmptied);
    }

    private ServerLevelEvents() {
    }

    @FunctionalInterface
    public interface Load {
        void onLevelLoad(MinecraftServer server, ServerLevel level);
    }

    @FunctionalInterface
    public interface Unload {
        void onLevelUnload(MinecraftServer server, ServerLevel level);
    }
}
