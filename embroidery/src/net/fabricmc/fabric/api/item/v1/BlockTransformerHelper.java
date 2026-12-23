package net.fabricmc.fabric.api.item.v1;

import io.github.hronosin.miracle.embroidery.Sampler;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what an axe, a hoe or a shovel makes of a block,
 * through MiracleToolChain's {@code Sacraments}, with the game's sounds and particles. Blocks and
 * tags of blocks, into a block or its default state; Fabric's predicates, providers and whole
 * transformers aren't here yet, and OPWGB says so of a mod that calls them. A state that isn't its block's default is
 * refused, saying so: Embroidery makes the default state (a stripped block keeps the properties it
 * shares with the original, as Fabric's does).
 */
public final class BlockTransformerHelper {

    private BlockTransformerHelper() {
    }

    /** An axe makes {@code from} into {@code to}, keeping the properties the two share (a log's axis). */
    public static void registerStripping(Block from, Block to) {
        Sampler.strip("BlockTransformerHelper.registerStripping", from, to);
    }

    /** {@link #registerStripping(Block, Block)} for each of {@code from}. */
    public static void registerStripping(Block[] from, Block to) {
        Sampler.strip("BlockTransformerHelper.registerStripping", from, to);
    }

    /** {@link #registerStripping(Block, Block)}, into {@code to}'s block: {@code to} must be its default state. */
    public static void registerStripping(Block from, BlockState to) {
        Sampler.strip("BlockTransformerHelper.registerStripping", from, Sampler.byDefault("BlockTransformerHelper.registerStripping", to));
    }

    /** {@link #registerStripping(Block, Block)} for every block of {@code from}, as the data says at the time. */
    public static void registerStripping(TagKey<Block> from, Block to) {
        Sampler.strip("BlockTransformerHelper.registerStripping", from, to);
    }

    /** {@link #registerStripping(TagKey, Block)}, into {@code to}'s block: {@code to} must be its default state. */
    public static void registerStripping(TagKey<Block> from, BlockState to) {
        Sampler.strip("BlockTransformerHelper.registerStripping", from, Sampler.byDefault("BlockTransformerHelper.registerStripping", to));
    }

    /** {@link #registerStripping(Block, BlockState)} for each of {@code from}. */
    public static void registerStripping(Block[] from, BlockState to) {
        Sampler.strip("BlockTransformerHelper.registerStripping", from, Sampler.byDefault("BlockTransformerHelper.registerStripping", to));
    }

    /** A hoe makes {@code from} into {@code to}, with air above it, not from below. */
    public static void registerTilling(Block from, Block to) {
        Sampler.till("BlockTransformerHelper.registerTilling", from, to);
    }

    /** {@link #registerTilling(Block, Block)} for each of {@code from}. */
    public static void registerTilling(Block[] from, Block to) {
        Sampler.till("BlockTransformerHelper.registerTilling", from, to);
    }

    /** {@link #registerTilling(Block, Block)}, into {@code to}'s block: {@code to} must be its default state. */
    public static void registerTilling(Block from, BlockState to) {
        Sampler.till("BlockTransformerHelper.registerTilling", from, Sampler.byDefault("BlockTransformerHelper.registerTilling", to));
    }

    /** {@link #registerTilling(Block, Block)} for every block of {@code from}, as the data says at the time. */
    public static void registerTilling(TagKey<Block> from, Block to) {
        Sampler.till("BlockTransformerHelper.registerTilling", from, to);
    }

    /** {@link #registerTilling(TagKey, Block)}, into {@code to}'s block: {@code to} must be its default state. */
    public static void registerTilling(TagKey<Block> from, BlockState to) {
        Sampler.till("BlockTransformerHelper.registerTilling", from, Sampler.byDefault("BlockTransformerHelper.registerTilling", to));
    }

    /** {@link #registerTilling(Block, BlockState)} for each of {@code from}. */
    public static void registerTilling(Block[] from, BlockState to) {
        Sampler.till("BlockTransformerHelper.registerTilling", from, Sampler.byDefault("BlockTransformerHelper.registerTilling", to));
    }

    /** A shovel makes {@code from} into {@code to}, with air above it, not from below. */
    public static void registerFlattening(Block from, Block to) {
        Sampler.flatten("BlockTransformerHelper.registerFlattening", from, to);
    }

    /** {@link #registerFlattening(Block, Block)} for each of {@code from}. */
    public static void registerFlattening(Block[] from, Block to) {
        Sampler.flatten("BlockTransformerHelper.registerFlattening", from, to);
    }

    /** {@link #registerFlattening(Block, Block)}, into {@code to}'s block: {@code to} must be its default state. */
    public static void registerFlattening(Block from, BlockState to) {
        Sampler.flatten("BlockTransformerHelper.registerFlattening", from, Sampler.byDefault("BlockTransformerHelper.registerFlattening", to));
    }

    /** {@link #registerFlattening(Block, Block)} for every block of {@code from}, as the data says at the time. */
    public static void registerFlattening(TagKey<Block> from, Block to) {
        Sampler.flatten("BlockTransformerHelper.registerFlattening", from, to);
    }

    /** {@link #registerFlattening(TagKey, Block)}, into {@code to}'s block: {@code to} must be its default state. */
    public static void registerFlattening(TagKey<Block> from, BlockState to) {
        Sampler.flatten("BlockTransformerHelper.registerFlattening", from, Sampler.byDefault("BlockTransformerHelper.registerFlattening", to));
    }

    /** {@link #registerFlattening(Block, BlockState)} for each of {@code from}. */
    public static void registerFlattening(Block[] from, BlockState to) {
        Sampler.flatten("BlockTransformerHelper.registerFlattening", from, Sampler.byDefault("BlockTransformerHelper.registerFlattening", to));
    }
}
