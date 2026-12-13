package net.fabricmc.fabric.api.block.v1;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Fabric API's face of a block state ({@code BlockState}, which Embroidery makes extend it): its block's, asked. */
public interface FabricBlockState {
    default BlockState getAppearance(BlockAndLightGetter level, BlockPos pos, Direction side, BlockState sourceState, BlockPos sourcePos) {
        BlockState self = (BlockState) this;
        Object block = self.getBlock();
        return block instanceof FabricBlock fabric ? fabric.getAppearance(self, level, pos, side, sourceState, sourcePos) : self;
    }

    default float getProvidedEnchantmentPower(BlockGetter level, BlockPos pos) {
        BlockState self = (BlockState) this;
        Object block = self.getBlock();
        return block instanceof FabricBlock fabric ? fabric.getProvidedEnchantmentPower(self, level, pos)
                : self.is(net.minecraft.tags.BlockTags.ENCHANTMENT_POWER_PROVIDER) ? 1 : 0;
    }
}
