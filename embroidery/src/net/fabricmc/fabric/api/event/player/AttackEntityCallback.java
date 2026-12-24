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
 * Miracle Embroidery's stand-in for Fabric API's: a player hits an entity, on the server (any
 * player's attack) and on the client (before the attack is sent). The first listener not answering
 * {@link InteractionResult#PASS} decides: anything else stops the attack; on the client, SUCCESS
 * still sends it to the server. The hit result is always null.
 */
@FunctionalInterface
public interface AttackEntityCallback {

    Event<AttackEntityCallback> EVENT = EventFactory.createArrayBacked(AttackEntityCallback.class,
            listeners -> (player, level, hand, entity, hitResult) -> {
                for (AttackEntityCallback l : listeners) {
                    InteractionResult r = l.interact(player, level, hand, entity, hitResult);
                    if (r != InteractionResult.PASS) {
                        return r;
                    }
                }
                return InteractionResult.PASS;
            });

    InteractionResult interact(Player player, Level level, InteractionHand hand, Entity entity, EntityHitResult hitResult);
}
