package net.fabricmc.fabric.api.event.player;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a player starts hitting a block, on the server
 * and on the client. The first listener not answering {@link InteractionResult#PASS} decides:
 * anything else stops the hit there. As Fabric's, the first listener asks the block, if it's
 * {@link net.fabricmc.fabric.api.block.BlockAttackInteractionAware} (its state first, then the block).
 */
@FunctionalInterface
public interface AttackBlockCallback {

    Event<AttackBlockCallback> EVENT = io.github.hronosin.miracle.embroidery.Grips.aware(EventFactory.createArrayBacked(AttackBlockCallback.class,
            listeners -> (player, level, hand, pos, direction) -> {
                for (AttackBlockCallback l : listeners) {
                    InteractionResult r = l.interact(player, level, hand, pos, direction);
                    if (r != InteractionResult.PASS) {
                        return r;
                    }
                }
                return InteractionResult.PASS;
            }));

    InteractionResult interact(Player player, Level level, InteractionHand hand, BlockPos pos, Direction direction);
}
