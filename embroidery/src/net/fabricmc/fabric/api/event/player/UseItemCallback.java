package net.fabricmc.fabric.api.event.player;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a player uses (right-clicks) the item in a hand,
 * on the client and then on the server. The first listener not answering
 * {@link InteractionResult#PASS} decides, and is what the use returns; on the client, SUCCESS
 * still sends it to the server.
 */
@FunctionalInterface
public interface UseItemCallback {

    Event<UseItemCallback> EVENT = EventFactory.createArrayBacked(UseItemCallback.class,
            listeners -> (player, level, hand) -> {
                for (UseItemCallback l : listeners) {
                    InteractionResult r = l.interact(player, level, hand);
                    if (r != InteractionResult.PASS) {
                        return r;
                    }
                }
                return InteractionResult.PASS;
            });

    InteractionResult interact(Player player, Level level, InteractionHand hand);
}
