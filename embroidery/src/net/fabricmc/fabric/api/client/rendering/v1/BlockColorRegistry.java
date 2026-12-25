package net.fabricmc.fabric.api.client.rendering.v1;

import io.github.hronosin.miracle.embroidery.Dyes;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Miracle Embroidery's stand-in for Fabric API's: blocks' tints, either the game's way (a list of
 * tint sources, given to the game's {@code BlockColors} once it's made) or all at once by a
 * factory, which the game's block renderer asks for a block with no sources. One way per block.
 */
public final class BlockColorRegistry {

    private BlockColorRegistry() {
    }

    /** The blocks tinted by {@code sources}, one per tint index. */
    public static void register(List<BlockTintSource> sources, Block... blocks) {
        Dyes.register(sources, blocks);
    }

    /** The blocks tinted by {@code factory}. */
    public static void register(BlockTintsFactory factory, Block... blocks) {
        Dyes.register(factory, blocks);
    }

    /** The factory registered for the state's block, or null. */
    public static BlockTintsFactory getFactory(BlockState state) {
        return Dyes.factory(state);
    }
}
