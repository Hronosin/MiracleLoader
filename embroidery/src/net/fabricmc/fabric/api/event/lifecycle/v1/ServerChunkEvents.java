package net.fabricmc.fabric.api.event.lifecycle.v1;

import io.github.hronosin.miracle.embroidery.Selvage;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/** Miracle Embroidery's stand-in for Fabric API's: a server level's chunks loaded, made, let go of, and how far they tick. */
public final class ServerChunkEvents {

    /** A chunk is whole and in its level: read from disk, or just made ({@code generated}). */
    public static final Event<Load> CHUNK_LOAD = EventFactory.create(Load.class);

    /** A chunk was just made, right after its {@link #CHUNK_LOAD}. */
    public static final Event<Generate> CHUNK_GENERATE = EventFactory.create(Generate.class);

    /**
     * A chunk is let go of, before it's saved. Fabric's own listener tells its block entities they
     * unload; here it's registered before any mod's, one of the orders Fabric allows.
     */
    public static final Event<Unload> CHUNK_UNLOAD = EventFactory.create(Unload.class);

    /** A loaded chunk's status changes, one step at a time, up or down. */
    public static final Event<FullChunkStatusChange> FULL_CHUNK_STATUS_CHANGE = EventFactory.create(FullChunkStatusChange.class);

    static {
        // Fabric's own listeners (its module's initializer registers them among the mods', in no promised order): here
        // first, which chunks are loaded, and their block entities going with them
        CHUNK_LOAD.register((level, chunk, generated) -> Selvage.markLoaded(level, chunk));
        CHUNK_UNLOAD.register(Selvage::markUnloaded);
        CHUNK_UNLOAD.register(Selvage::blockEntitiesGo);
    }

    private ServerChunkEvents() {
    }

    @FunctionalInterface
    public interface Load {
        void onChunkLoad(ServerLevel level, LevelChunk chunk, boolean generated);
    }

    @FunctionalInterface
    public interface Generate {
        void onChunkGenerate(ServerLevel level, LevelChunk chunk);
    }

    @FunctionalInterface
    public interface Unload {
        void onChunkUnload(ServerLevel level, LevelChunk chunk);
    }

    @FunctionalInterface
    public interface FullChunkStatusChange {
        void onFullChunkStatusChange(ServerLevel level, LevelChunk chunk, FullChunkStatus oldStatus, FullChunkStatus newStatus);
    }
}
