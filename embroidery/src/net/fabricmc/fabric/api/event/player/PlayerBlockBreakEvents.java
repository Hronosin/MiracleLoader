package net.fabricmc.fabric.api.event.player;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Miracle Embroidery's stand-in for Fabric API's: a player breaking a block, on the server. */
public final class PlayerBlockBreakEvents {

    /** Before the block breaks: any listener answering false keeps it whole (and the others aren't asked). */
    public static final Event<Before> BEFORE = EventFactory.createArrayBacked(Before.class,
            listeners -> (level, player, pos, state, blockEntity) -> {
                for (Before l : listeners) {
                    if (!l.beforeBlockBreak(level, player, pos, state, blockEntity)) {
                        return false;
                    }
                }
                return true;
            });

    /** The block broke. */
    public static final Event<After> AFTER = EventFactory.createArrayBacked(After.class,
            listeners -> (level, player, pos, state, blockEntity) -> {
                for (After l : listeners) {
                    l.afterBlockBreak(level, player, pos, state, blockEntity);
                }
            });

    /** A listener of {@link #BEFORE} kept the block whole. */
    public static final Event<Canceled> CANCELED = EventFactory.createArrayBacked(Canceled.class,
            listeners -> (level, player, pos, state, blockEntity) -> {
                for (Canceled l : listeners) {
                    l.onBlockBreakCanceled(level, player, pos, state, blockEntity);
                }
            });

    static {
        // as Fabric's own: the client may have broken more than the one block (a whole bed, a door): all of it is sent back
        CANCELED.register(io.github.hronosin.miracle.embroidery.Grips::sendBackAround);
    }

    private PlayerBlockBreakEvents() {
    }

    @FunctionalInterface
    public interface Before {
        boolean beforeBlockBreak(Level level, Player player, BlockPos pos, BlockState state, BlockEntity blockEntity);
    }

    @FunctionalInterface
    public interface After {
        void afterBlockBreak(Level level, Player player, BlockPos pos, BlockState state, BlockEntity blockEntity);
    }

    @FunctionalInterface
    public interface Canceled {
        void onBlockBreakCanceled(Level level, Player player, BlockPos pos, BlockState state, BlockEntity blockEntity);
    }
}
