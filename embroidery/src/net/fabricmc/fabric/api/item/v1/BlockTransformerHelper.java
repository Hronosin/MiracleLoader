package net.fabricmc.fabric.api.item.v1;

import io.github.hronosin.miracle.embroidery.Sampler;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what an axe, a hoe or a shovel makes of a block,
 * through MiracleToolChain's {@code Sacraments}, with the game's sounds and particles. Blocks and
 * tags of blocks, into a block or its default state: words in the Sacraments' book, over the
 * game's own, merged by mod id. A state that isn't its block's default is refused, saying so:
 * Embroidery makes the default state (a stripped block keeps the properties it shares with the
 * original, as Fabric's does).
 *
 * <p>Since 0.9 the rest of Fabric's: predicates, providers, and whole transforms
 * ({@code registerAxe}, {@code registerHoe}, {@code registerShovel}). Those are the game's own
 * block transforms, as Fabric makes them, tried after the game's (and the Sacraments'), the mods'
 * in id order and each mod's in the order given: a predicate can't be merged block by block.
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

    /** As Fabric's: {@code provider} where {@code predicate} holds, after the game's own transforms. */
    public static void registerStripping(BlockPredicate predicate, BlockStateProvider provider) {
        Sampler.transform("BlockTransformerHelper.registerStripping", "axe", Sampler.stripping("BlockTransformerHelper.registerStripping", predicate, provider));
    }

    /** {@link #registerStripping(BlockPredicate, BlockStateProvider)} for {@code block}. */
    public static void registerStripping(Block block, BlockStateProvider provider) {
        registerStripping(BlockPredicate.matchesBlocks(Sampler.block("BlockTransformerHelper.registerStripping", block)), provider);
    }

    /** {@link #registerStripping(BlockPredicate, BlockStateProvider)} for each of {@code blocks}. */
    public static void registerStripping(Block[] blocks, BlockStateProvider provider) {
        registerStripping(BlockPredicate.matchesBlocks(Sampler.blocks("BlockTransformerHelper.registerStripping", blocks)), provider);
    }

    /** {@link #registerStripping(BlockPredicate, BlockStateProvider)} for the blocks of {@code tag}. */
    public static void registerStripping(TagKey<Block> tag, BlockStateProvider provider) {
        registerStripping(BlockPredicate.matchesTag(Sampler.tag("BlockTransformerHelper.registerStripping", tag)), provider);
    }

    /** {@link #registerStripping(BlockPredicate, BlockStateProvider)} into {@code state}. */
    public static void registerStripping(BlockPredicate predicate, BlockState state) {
        registerStripping(predicate, BlockStateProvider.of(Sampler.state("BlockTransformerHelper.registerStripping", state)));
    }

    /** {@link #registerStripping(BlockPredicate, BlockStateProvider)} into {@code block}'s default state. */
    public static void registerStripping(BlockPredicate predicate, Block block) {
        registerStripping(predicate, BlockStateProvider.of(Sampler.block("BlockTransformerHelper.registerStripping", block)));
    }

    /** As Fabric's: {@code provider} where {@code predicate} holds, after the game's own transforms. */
    public static void registerTilling(BlockPredicate predicate, BlockStateProvider provider) {
        Sampler.transform("BlockTransformerHelper.registerTilling", "hoe", Sampler.tilling("BlockTransformerHelper.registerTilling", predicate, provider));
    }

    /** {@link #registerTilling(BlockPredicate, BlockStateProvider)} for {@code block}. */
    public static void registerTilling(Block block, BlockStateProvider provider) {
        registerTilling(BlockPredicate.matchesBlocks(Sampler.block("BlockTransformerHelper.registerTilling", block)), provider);
    }

    /** {@link #registerTilling(BlockPredicate, BlockStateProvider)} for each of {@code blocks}. */
    public static void registerTilling(Block[] blocks, BlockStateProvider provider) {
        registerTilling(BlockPredicate.matchesBlocks(Sampler.blocks("BlockTransformerHelper.registerTilling", blocks)), provider);
    }

    /** {@link #registerTilling(BlockPredicate, BlockStateProvider)} for the blocks of {@code tag}. */
    public static void registerTilling(TagKey<Block> tag, BlockStateProvider provider) {
        registerTilling(BlockPredicate.matchesTag(Sampler.tag("BlockTransformerHelper.registerTilling", tag)), provider);
    }

    /** {@link #registerTilling(BlockPredicate, BlockStateProvider)} into {@code state}. */
    public static void registerTilling(BlockPredicate predicate, BlockState state) {
        registerTilling(predicate, BlockStateProvider.of(Sampler.state("BlockTransformerHelper.registerTilling", state)));
    }

    /** {@link #registerTilling(BlockPredicate, BlockStateProvider)} into {@code block}'s default state. */
    public static void registerTilling(BlockPredicate predicate, Block block) {
        registerTilling(predicate, BlockStateProvider.of(Sampler.block("BlockTransformerHelper.registerTilling", block)));
    }

    /** As Fabric's: {@code provider} where {@code predicate} holds, after the game's own transforms. */
    public static void registerFlattening(BlockPredicate predicate, BlockStateProvider provider) {
        Sampler.transform("BlockTransformerHelper.registerFlattening", "shovel", Sampler.flattening("BlockTransformerHelper.registerFlattening", predicate, provider));
    }

    /** {@link #registerFlattening(BlockPredicate, BlockStateProvider)} for {@code block}. */
    public static void registerFlattening(Block block, BlockStateProvider provider) {
        registerFlattening(BlockPredicate.matchesBlocks(Sampler.block("BlockTransformerHelper.registerFlattening", block)), provider);
    }

    /** {@link #registerFlattening(BlockPredicate, BlockStateProvider)} for each of {@code blocks}. */
    public static void registerFlattening(Block[] blocks, BlockStateProvider provider) {
        registerFlattening(BlockPredicate.matchesBlocks(Sampler.blocks("BlockTransformerHelper.registerFlattening", blocks)), provider);
    }

    /** {@link #registerFlattening(BlockPredicate, BlockStateProvider)} for the blocks of {@code tag}. */
    public static void registerFlattening(TagKey<Block> tag, BlockStateProvider provider) {
        registerFlattening(BlockPredicate.matchesTag(Sampler.tag("BlockTransformerHelper.registerFlattening", tag)), provider);
    }

    /** {@link #registerFlattening(BlockPredicate, BlockStateProvider)} into {@code state}. */
    public static void registerFlattening(BlockPredicate predicate, BlockState state) {
        registerFlattening(predicate, BlockStateProvider.of(Sampler.state("BlockTransformerHelper.registerFlattening", state)));
    }

    /** {@link #registerFlattening(BlockPredicate, BlockStateProvider)} into {@code block}'s default state. */
    public static void registerFlattening(BlockPredicate predicate, Block block) {
        registerFlattening(predicate, BlockStateProvider.of(Sampler.block("BlockTransformerHelper.registerFlattening", block)));
    }

    /** Each of {@code transformer}'s transforms, after the game's own for the axe. */
    public static void registerAxe(BlockTransformer transformer) {
        java.util.Objects.requireNonNull(transformer, "BlockTransformerHelper.registerAxe(null)");
        var vicar = Sampler.vicar("BlockTransformerHelper.registerAxe");
        transformer.transforms().forEach(d -> vicar.transform("axe", d));
    }

    /** {@code data}, after the game's own transforms for the axe. */
    public static void registerAxe(BlockTransformer.BlockTransformData data) {
        Sampler.transform("BlockTransformerHelper.registerAxe", "axe", java.util.Objects.requireNonNull(data, "BlockTransformerHelper.registerAxe(null)"));
    }

    /** Each of {@code transformer}'s transforms, after the game's own for the hoe. */
    public static void registerHoe(BlockTransformer transformer) {
        java.util.Objects.requireNonNull(transformer, "BlockTransformerHelper.registerHoe(null)");
        var vicar = Sampler.vicar("BlockTransformerHelper.registerHoe");
        transformer.transforms().forEach(d -> vicar.transform("hoe", d));
    }

    /** {@code data}, after the game's own transforms for the hoe. */
    public static void registerHoe(BlockTransformer.BlockTransformData data) {
        Sampler.transform("BlockTransformerHelper.registerHoe", "hoe", java.util.Objects.requireNonNull(data, "BlockTransformerHelper.registerHoe(null)"));
    }

    /** Each of {@code transformer}'s transforms, after the game's own for the shovel. */
    public static void registerShovel(BlockTransformer transformer) {
        java.util.Objects.requireNonNull(transformer, "BlockTransformerHelper.registerShovel(null)");
        var vicar = Sampler.vicar("BlockTransformerHelper.registerShovel");
        transformer.transforms().forEach(d -> vicar.transform("shovel", d));
    }

    /** {@code data}, after the game's own transforms for the shovel. */
    public static void registerShovel(BlockTransformer.BlockTransformData data) {
        Sampler.transform("BlockTransformerHelper.registerShovel", "shovel", java.util.Objects.requireNonNull(data, "BlockTransformerHelper.registerShovel(null)"));
    }
}
