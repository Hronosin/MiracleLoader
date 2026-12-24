package net.fabricmc.fabric.api.event.player;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a block being used, asked where the block
 * itself would be (after the player's and the item's turn), on either side. The first listener
 * answering other than null is what the block answers, in place of the block's own.
 */
public interface BlockEvents {

    /** A block used with an item in hand. */
    Event<UseItemOnCallback> USE_ITEM_ON = EventFactory.createArrayBacked(UseItemOnCallback.class,
            listeners -> (stack, state, level, pos, player, hand, hitResult) -> {
                for (UseItemOnCallback l : listeners) {
                    InteractionResult r = l.useItemOn(stack, state, level, pos, player, hand, hitResult);
                    if (r != null) {
                        return r;
                    }
                }
                return null;
            });

    /** A block used with nothing in hand that the block takes (or the item passed). */
    Event<UseWithoutItemCallback> USE_WITHOUT_ITEM = EventFactory.createArrayBacked(UseWithoutItemCallback.class,
            listeners -> (state, level, pos, player, hitResult) -> {
                for (UseWithoutItemCallback l : listeners) {
                    InteractionResult r = l.useWithoutItem(state, level, pos, player, hitResult);
                    if (r != null) {
                        return r;
                    }
                }
                return null;
            });

    @FunctionalInterface
    interface UseItemOnCallback {
        InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hitResult);
    }

    @FunctionalInterface
    interface UseWithoutItemCallback {
        InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult);
    }
}
