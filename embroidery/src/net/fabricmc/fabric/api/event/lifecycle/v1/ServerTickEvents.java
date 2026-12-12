package net.fabricmc.fabric.api.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Miracle Embroidery's stand-in for Fabric API's: the server's ticks, and each level's. */
public final class ServerTickEvents {

    /** Before the server ticks. */
    public static final Event<StartTick> START_SERVER_TICK = EventFactory.createArrayBacked(StartTick.class,
            callbacks -> (server) -> {
                for (StartTick c : callbacks) {
                    c.onStartTick(server);
                }
            });

    /** After the server ticked. */
    public static final Event<EndTick> END_SERVER_TICK = EventFactory.createArrayBacked(EndTick.class,
            callbacks -> (server) -> {
                for (EndTick c : callbacks) {
                    c.onEndTick(server);
                }
            });

    /** Before a level ticks. */
    public static final Event<StartLevelTick> START_LEVEL_TICK = EventFactory.createArrayBacked(StartLevelTick.class,
            callbacks -> (level) -> {
                for (StartLevelTick c : callbacks) {
                    c.onStartTick(level);
                }
            });

    /** After a level ticked. */
    public static final Event<EndLevelTick> END_LEVEL_TICK = EventFactory.createArrayBacked(EndLevelTick.class,
            callbacks -> (level) -> {
                for (EndLevelTick c : callbacks) {
                    c.onEndTick(level);
                }
            });

    private ServerTickEvents() {
    }

    @FunctionalInterface
    public interface StartTick {
        void onStartTick(MinecraftServer server);
    }

    @FunctionalInterface
    public interface EndTick {
        void onEndTick(MinecraftServer server);
    }

    @FunctionalInterface
    public interface StartLevelTick {
        void onStartTick(ServerLevel level);
    }

    @FunctionalInterface
    public interface EndLevelTick {
        void onEndTick(ServerLevel level);
    }
}
