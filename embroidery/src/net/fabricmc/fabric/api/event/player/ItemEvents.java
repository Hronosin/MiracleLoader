package net.fabricmc.fabric.api.event.player;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Miracle Embroidery's stand-in for Fabric API's: an item being used, asked where the item itself
 * would be, on either side. The first listener answering other than null is what the item answers,
 * in place of its own (and what follows a success, the item's transformation, still follows).
 */
public interface ItemEvents {

    /** The item used on a block. */
    Event<UseOnCallback> USE_ON = EventFactory.createArrayBacked(UseOnCallback.class,
            listeners -> context -> {
                for (UseOnCallback l : listeners) {
                    InteractionResult r = l.useOn(context);
                    if (r != null) {
                        return r;
                    }
                }
                return null;
            });

    /** The item used in the air (or where nothing else took it). */
    Event<UseCallback> USE = EventFactory.createArrayBacked(UseCallback.class,
            listeners -> (level, player, hand) -> {
                for (UseCallback l : listeners) {
                    InteractionResult r = l.use(level, player, hand);
                    if (r != null) {
                        return r;
                    }
                }
                return null;
            });

    @FunctionalInterface
    interface UseOnCallback {
        InteractionResult useOn(UseOnContext context);
    }

    @FunctionalInterface
    interface UseCallback {
        InteractionResult use(Level level, Player player, InteractionHand hand);
    }
}
