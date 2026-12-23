package net.fabricmc.fabric.api.client.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Miracle Embroidery's stand-in for Fabric API's: block entities coming into the client's level and leaving it. */
public final class ClientBlockEntityEvents {

    /** A block entity is now in a chunk the client has. */
    public static final Event<Load> BLOCK_ENTITY_LOAD = EventFactory.create(Load.class);

    /** A block entity leaves: replaced, removed, or gone with its chunk or the level. */
    public static final Event<Unload> BLOCK_ENTITY_UNLOAD = EventFactory.create(Unload.class);

    private ClientBlockEntityEvents() {
    }

    @FunctionalInterface
    public interface Load {
        void onLoad(BlockEntity blockEntity, ClientLevel level);
    }

    @FunctionalInterface
    public interface Unload {
        void onUnload(BlockEntity blockEntity, ClientLevel level);
    }
}
