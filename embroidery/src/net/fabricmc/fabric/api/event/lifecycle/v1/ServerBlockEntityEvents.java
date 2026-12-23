package net.fabricmc.fabric.api.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Miracle Embroidery's stand-in for Fabric API's: block entities coming into a server level and leaving it. */
public final class ServerBlockEntityEvents {

    /** A block entity is now in a loaded chunk: placed, or loaded with it. */
    public static final Event<Load> BLOCK_ENTITY_LOAD = EventFactory.create(Load.class);

    /** A block entity leaves: replaced, removed, or unloaded with its chunk or its level. */
    public static final Event<Unload> BLOCK_ENTITY_UNLOAD = EventFactory.create(Unload.class);

    private ServerBlockEntityEvents() {
    }

    @FunctionalInterface
    public interface Load {
        void onLoad(BlockEntity blockEntity, ServerLevel level);
    }

    @FunctionalInterface
    public interface Unload {
        void onUnload(BlockEntity blockEntity, ServerLevel level);
    }
}
