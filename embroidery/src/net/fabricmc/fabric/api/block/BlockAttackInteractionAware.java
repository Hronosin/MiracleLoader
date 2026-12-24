package net.fabricmc.fabric.api.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a block (or its state) that hears a player start
 * hitting it, through {@link net.fabricmc.fabric.api.event.player.AttackBlockCallback}. Answering
 * true stops the hit there, as a listener answering FAIL would.
 */
public interface BlockAttackInteractionAware {

    boolean onAttackInteraction(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, Direction direction);
}
