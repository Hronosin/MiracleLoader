package net.fabricmc.fabric.api.client.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/** Miracle Embroidery's stand-in for Fabric API's: the client's ticks, and its level's. */
public final class ClientTickEvents {

    /** Before the client ticks. */
    public static final Event<StartTick> START_CLIENT_TICK = EventFactory.createArrayBacked(StartTick.class,
            callbacks -> (client) -> {
                for (StartTick c : callbacks) {
                    c.onStartTick(client);
                }
            });

    /** After the client ticked. */
    public static final Event<EndTick> END_CLIENT_TICK = EventFactory.createArrayBacked(EndTick.class,
            callbacks -> (client) -> {
                for (EndTick c : callbacks) {
                    c.onEndTick(client);
                }
            });

    /** Before the client's level ticks. */
    public static final Event<StartLevelTick> START_LEVEL_TICK = EventFactory.createArrayBacked(StartLevelTick.class,
            callbacks -> (level) -> {
                for (StartLevelTick c : callbacks) {
                    c.onStartTick(level);
                }
            });

    /** After the client's level ticked. */
    public static final Event<EndLevelTick> END_LEVEL_TICK = EventFactory.createArrayBacked(EndLevelTick.class,
            callbacks -> (level) -> {
                for (EndLevelTick c : callbacks) {
                    c.onEndTick(level);
                }
            });

    private ClientTickEvents() {
    }

    @FunctionalInterface
    public interface StartTick {
        void onStartTick(Minecraft client);
    }

    @FunctionalInterface
    public interface EndTick {
        void onEndTick(Minecraft client);
    }

    @FunctionalInterface
    public interface StartLevelTick {
        void onStartTick(ClientLevel level);
    }

    @FunctionalInterface
    public interface EndLevelTick {
        void onEndTick(ClientLevel level);
    }
}
