package net.fabricmc.fabric.api.client.event.lifecycle.v1;

import io.github.hronosin.miracle.embroidery.Selvage;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/** Miracle Embroidery's stand-in for Fabric API's: chunks the client is sent and lets go of. */
public final class ClientChunkEvents {

    /** A chunk was filled from what the server sent. */
    public static final Event<Load> CHUNK_LOAD = EventFactory.create(Load.class);

    /**
     * A chunk is let go of: dropped, out of the view distance, or replaced by a new one. Fabric's own
     * listener tells its block entities they unload; here it's registered before any mod's, one of the
     * orders Fabric allows.
     */
    public static final Event<Unload> CHUNK_UNLOAD = EventFactory.create(Unload.class);

    static {
        // Fabric's own listeners (its module's initializer registers them among the mods', in no promised order): here
        // first, which chunks are loaded, and their block entities going with them
        CHUNK_LOAD.register(Selvage::markLoaded);
        CHUNK_UNLOAD.register(Selvage::markUnloaded);
        CHUNK_UNLOAD.register(Selvage::blockEntitiesGo);
    }

    private ClientChunkEvents() {
    }

    @FunctionalInterface
    public interface Load {
        void onChunkLoad(ClientLevel level, LevelChunk chunk);
    }

    @FunctionalInterface
    public interface Unload {
        void onChunkUnload(ClientLevel level, LevelChunk chunk);
    }
}
