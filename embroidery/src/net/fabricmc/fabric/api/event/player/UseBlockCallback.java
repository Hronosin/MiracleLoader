package net.fabricmc.fabric.api.event.player;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a player uses (right-clicks) a block, on the
 * client (not a spectator) and then on the server. The first listener not answering
 * {@link InteractionResult#PASS} decides, and is what the use returns; on the client, an answer
 * that consumes the action still sends it to the server.
 */
@FunctionalInterface
public interface UseBlockCallback {

    Event<UseBlockCallback> EVENT = EventFactory.createArrayBacked(UseBlockCallback.class,
            listeners -> (player, level, hand, hitResult) -> {
                for (UseBlockCallback l : listeners) {
                    InteractionResult r = l.interact(player, level, hand, hitResult);
                    if (r != InteractionResult.PASS) {
                        return r;
                    }
                }
                return InteractionResult.PASS;
            });

    InteractionResult interact(Player player, Level level, InteractionHand hand, BlockHitResult hitResult);
}
