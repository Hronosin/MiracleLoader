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

    /** A player is sent the datapacks' contents: as they join ({@code joined}), or after a {@code /reload}. */
    public static final Event<SyncDataPackContents> SYNC_DATA_PACK_CONTENTS = EventFactory.createArrayBacked(SyncDataPackContents.class,
            callbacks -> (player, joined) -> {
                for (SyncDataPackContents c : callbacks) {
                    c.onSyncDataPackContents(player, joined);
                }
            });

    /** The server starts reloading its datapacks, with the resource manager it had. */
    public static final Event<StartDataPackReload> START_DATA_PACK_RELOAD = EventFactory.createArrayBacked(StartDataPackReload.class,
            callbacks -> (server, resourceManager) -> {
                for (StartDataPackReload c : callbacks) {
                    c.startDataPackReload(server, resourceManager);
                }
            });

    /** The reload is over, on the server's thread: {@code success}, or the old resources kept. */
    public static final Event<EndDataPackReload> END_DATA_PACK_RELOAD = EventFactory.createArrayBacked(EndDataPackReload.class,
            callbacks -> (server, resourceManager, success) -> {
                for (EndDataPackReload c : callbacks) {
                    c.endDataPackReload(server, resourceManager, success);
                }
            });

    /** The server is about to save every level ({@code flush}: to disk at once; {@code force}: even those that don't ask). */
    public static final Event<BeforeSave> BEFORE_SAVE = EventFactory.createArrayBacked(BeforeSave.class,
            callbacks -> (server, flush, force) -> {
                for (BeforeSave c : callbacks) {
                    c.onBeforeSave(server, flush, force);
                }
            });

    /** The server has saved every level. */
    public static final Event<AfterSave> AFTER_SAVE = EventFactory.createArrayBacked(AfterSave.class,
            callbacks -> (server, flush, force) -> {
                for (AfterSave c : callbacks) {
                    c.onAfterSave(server, flush, force);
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

    @FunctionalInterface
    public interface SyncDataPackContents {
        void onSyncDataPackContents(net.minecraft.server.level.ServerPlayer player, boolean joined);
    }

    @FunctionalInterface
    public interface StartDataPackReload {
        void startDataPackReload(MinecraftServer server, net.minecraft.server.packs.resources.CloseableResourceManager resourceManager);
    }

    @FunctionalInterface
    public interface EndDataPackReload {
        void endDataPackReload(MinecraftServer server, net.minecraft.server.packs.resources.CloseableResourceManager resourceManager, boolean success);
    }

    @FunctionalInterface
    public interface BeforeSave {
        void onBeforeSave(MinecraftServer server, boolean flush, boolean force);
    }

    @FunctionalInterface
    public interface AfterSave {
        void onAfterSave(MinecraftServer server, boolean flush, boolean force);
    }
}
