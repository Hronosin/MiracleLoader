package net.fabricmc.fabric.api.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.MinecraftServer;

/** Miracle Embroidery's stand-in for Fabric API's: the server's life, from start to stop. */
public final class ServerLifecycleEvents {

    /** Right before the server loads its levels. */
    public static final Event<ServerStarting> SERVER_STARTING = EventFactory.createArrayBacked(ServerStarting.class,
            callbacks -> (server) -> {
                for (ServerStarting c : callbacks) {
                    c.onServerStarting(server);
                }
            });

    /** The levels are loaded; the server is about to tick. */
    public static final Event<ServerStarted> SERVER_STARTED = EventFactory.createArrayBacked(ServerStarted.class,
            callbacks -> (server) -> {
                for (ServerStarted c : callbacks) {
                    c.onServerStarted(server);
                }
            });

    /** The server begins to stop. */
    public static final Event<ServerStopping> SERVER_STOPPING = EventFactory.createArrayBacked(ServerStopping.class,
            callbacks -> (server) -> {
                for (ServerStopping c : callbacks) {
                    c.onServerStopping(server);
                }
            });

    /** The server has stopped. */
    public static final Event<ServerStopped> SERVER_STOPPED = EventFactory.createArrayBacked(ServerStopped.class,
            callbacks -> (server) -> {
                for (ServerStopped c : callbacks) {
                    c.onServerStopped(server);
                }
            });

    private ServerLifecycleEvents() {
    }

    @FunctionalInterface
    public interface ServerStarting {
        void onServerStarting(MinecraftServer server);
    }

    @FunctionalInterface
    public interface ServerStarted {
        void onServerStarted(MinecraftServer server);
    }

    @FunctionalInterface
    public interface ServerStopping {
        void onServerStopping(MinecraftServer server);
    }

    @FunctionalInterface
    public interface ServerStopped {
        void onServerStopped(MinecraftServer server);
    }
}
