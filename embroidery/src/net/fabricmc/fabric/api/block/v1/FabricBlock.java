package net.fabricmc.fabric.api.block.v1;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Fabric API's face of a block ({@code Block}, which Embroidery makes extend it). */
public interface FabricBlock {
    /** What the block looks like from {@code side}, to a block that asks (connected textures): itself, unless it says otherwise. */
    default BlockState getAppearance(BlockState state, BlockAndLightGetter level, BlockPos pos, Direction side,
                                     BlockState sourceState, BlockPos sourcePos) {
        return state;
    }

    /** How much it powers an enchanting table: a bookshelf's 1 (as the game counts them), else nothing. */
    default float getProvidedEnchantmentPower(BlockState state, BlockGetter level, BlockPos pos) {
        return state.is(net.minecraft.tags.BlockTags.ENCHANTMENT_POWER_PROVIDER) ? 1 : 0;
    }

    /** Fabric API's face of a block's properties ({@code BlockBehaviour.Properties}, which Embroidery makes extend it). */
    interface FabricProperties {
        /** The block's id, once {@code setId} gave one; else null. */
        @SuppressWarnings("unchecked")
        default net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.Block> blockId() {
            try {
                java.lang.reflect.Field f = net.minecraft.world.level.block.state.BlockBehaviour.Properties.class.getDeclaredField("id");
                f.setAccessible(true);
                return (net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.Block>) f.get(this);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        default net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.Block> blockIdOrThrow() {
            var id = blockId();
            if (id == null) {
                throw new IllegalStateException("The block's properties have no id yet (setId)");
            }
            return id;
        }
    }
}
