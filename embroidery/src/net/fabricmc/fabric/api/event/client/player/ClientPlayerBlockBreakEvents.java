package net.fabricmc.fabric.api.event.client.player;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Miracle Embroidery's stand-in for Fabric API's: the client's player broke a block (as the client predicts it). */
public final class ClientPlayerBlockBreakEvents {

    /** The block is gone from the client's level; {@code state} is what it was. */
    public static final Event<After> AFTER = EventFactory.createArrayBacked(After.class,
            listeners -> (level, player, pos, state) -> {
                for (After l : listeners) {
                    l.afterBlockBreak(level, player, pos, state);
                }
            });

    private ClientPlayerBlockBreakEvents() {
    }

    @FunctionalInterface
    public interface After {
        void afterBlockBreak(ClientLevel level, LocalPlayer player, BlockPos pos, BlockState state);
    }
}
