package net.fabricmc.fabric.api.event.player;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a player uses (right-clicks) an entity, on the
 * client and then on the server. The first listener not answering {@link InteractionResult#PASS}
 * decides: anything else stops the use; on the client, an answer that consumes the action still
 * sends it to the server.
 */
@FunctionalInterface
public interface UseEntityCallback {

    Event<UseEntityCallback> EVENT = EventFactory.createArrayBacked(UseEntityCallback.class,
            listeners -> (player, level, hand, entity, hitResult) -> {
                for (UseEntityCallback l : listeners) {
                    InteractionResult r = l.interact(player, level, hand, entity, hitResult);
                    if (r != InteractionResult.PASS) {
                        return r;
                    }
                }
                return InteractionResult.PASS;
            });

    InteractionResult interact(Player player, Level level, InteractionHand hand, Entity entity, EntityHitResult hitResult);
}
