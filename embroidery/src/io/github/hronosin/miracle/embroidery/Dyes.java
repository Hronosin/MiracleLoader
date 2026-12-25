package io.github.hronosin.miracle.embroidery;

import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2BooleanMap;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRendering;
import net.fabricmc.fabric.api.client.rendering.v1.BlockTintsFactory;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.sprite.MaterialBaker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What colors the world: fluids drawn by their handlers (Fabric API's fluid rendering, whole) and
 * blocks' tints (its {@code BlockColorRegistry}). Fabric's own rules, read from its jar: every
 * fluid the game draws goes through its handler, the default one drawing it the game's way; a
 * mod's renderer can hand over its own default for a while ({@link FluidRendering#render}).
 */
public final class Dyes {

    private static final Map<Fluid, FluidRenderHandler> HANDLERS = new IdentityHashMap<>();
    private static final Map<Fluid, FluidModel.Unbaked> MODELS = new IdentityHashMap<>();
    private static final Object2BooleanMap<Block> TRANSPARENT = new Object2BooleanOpenHashMap<>();
    private static final FluidRenderHandler DEFAULT = new FluidRenderHandler() {
    };
    /** The default renderer a mod's renderer handed over, while it draws. */
    private static final ScopedValue<FluidRendering.DefaultRenderer> HANDED = ScopedValue.newInstance();
    /** Bound while the game's own renderer draws a fluid for a handler: its head is then left alone. */
    private static final ScopedValue<Void> VANILLA = ScopedValue.newInstance();

    // the game's BlockColors once made; until then, what's registered the game's way waits here
    private static BlockColors blockColors;
    private static Map<Block, List<BlockTintSource>> waiting = new IdentityHashMap<>();
    private static final Map<Block, BlockTintsFactory> FACTORIES = new IdentityHashMap<>();

    private Dyes() {
    }

    // --- fluids

    public static FluidRenderHandler handler(Fluid fluid) {
        return HANDLERS.getOrDefault(fluid, DEFAULT);
    }

    public static FluidRenderHandler override(Fluid fluid) {
        return HANDLERS.get(fluid);
    }

    public static void register(Fluid fluid, FluidModel.Unbaked model, FluidRenderHandler renderer) {
        Objects.requireNonNull(fluid, "fluid cannot be null");
        Objects.requireNonNull(model, "model cannot be null");
        Objects.requireNonNull(renderer, "renderer cannot be null");
        HANDLERS.put(fluid, renderer);
        MODELS.put(fluid, model);
    }

    public static void register(Fluid fluid, FluidModel.Unbaked model) {
        Objects.requireNonNull(fluid, "fluid cannot be null");
        Objects.requireNonNull(model, "model cannot be null");
        MODELS.put(fluid, model);
    }

    public static void setBlockTransparency(Block block, boolean transparent) {
        TRANSPARENT.put(block, transparent);
    }

    public static boolean isBlockTransparent(Block block) {
        return TRANSPARENT.getOrDefault(block, block instanceof HalfTransparentBlock || block instanceof LeavesBlock);
    }

    public static void render(FluidRenderer renderer, FluidRenderHandler handler, BlockAndTintGetter level, BlockPos pos,
                              FluidRenderer.Output output, BlockState state, FluidState fluid, FluidRendering.DefaultRenderer defaults) {
        ScopedValue.where(HANDED, defaults).run(() -> handler.renderFluid(renderer, pos, level, output, state, fluid));
    }

    public static void renderDefault(FluidRenderer renderer, FluidRenderHandler handler, BlockAndTintGetter level, BlockPos pos,
                                     FluidRenderer.Output output, BlockState state, FluidState fluid) {
        if (HANDED.isBound()) {
            HANDED.get().render(renderer, handler, level, pos, output, state, fluid);
        } else {
            renderVanillaDefault(renderer, level, pos, output, state, fluid);
        }
    }

    public static void renderVanillaDefault(FluidRenderer renderer, BlockAndTintGetter level, BlockPos pos,
                                            FluidRenderer.Output output, BlockState state, FluidState fluid) {
        ScopedValue.where(VANILLA, null).run(() -> renderer.tesselate(level, pos, output, state, fluid));
    }

    /**
     * At the head of {@code FluidRenderer.tesselate}: the fluid's handler draws it, unless it's the
     * game's renderer drawing for one. Whether it was drawn (the game's code then skipped).
     */
    static boolean tesselate(FluidRenderer renderer, BlockAndTintGetter level, BlockPos pos, FluidRenderer.Output output,
                             BlockState state, FluidState fluid) {
        if (VANILLA.isBound()) {
            return false;
        }
        FluidRenderHandler handler = handler(fluid.getType());
        if (handler == null) {
            return false;
        }
        handler.renderFluid(renderer, pos, level, output, state, fluid);
        return true;
    }

    /** The game's test, in {@code tesselate}, whether the block beside shows the overlay: ours instead. */
    static boolean overlaid(Object block) {
        return isBlockTransparent((Block) block);
    }

    /** {@code FluidStateModelSet.bake}'s models, with the ones registered baked too (a model given twice baked once). */
    @SuppressWarnings("unchecked")
    static Object baked(Object theirs, Object baker) {
        Map<Fluid, FluidModel> all = new IdentityHashMap<>((Map<Fluid, FluidModel>) theirs);
        Map<FluidModel.Unbaked, FluidModel> made = new IdentityHashMap<>();
        for (Map.Entry<Fluid, FluidModel.Unbaked> e : MODELS.entrySet()) {
            FluidModel model = made.get(e.getValue());
            if (model == null) {
                model = e.getValue().bake((MaterialBaker) baker, () -> e.getKey().toString());
                made.put(e.getValue(), model);
            }
            all.put(e.getKey(), model);
        }
        return Collections.unmodifiableMap(all);
    }

    // --- blocks' tints

    public static synchronized void register(List<BlockTintSource> sources, Block... blocks) {
        for (Block b : blocks) {
            if (FACTORIES.containsKey(b)) {
                throw new IllegalStateException(("A dynamic block color factory for the block %s has already been registered"
                        + " and as such no static usage is allowed!").formatted(b));
            }
        }
        if (blockColors != null) {
            blockColors.register(sources, blocks);
        } else {
            for (Block b : blocks) {
                waiting.put(b, sources);
            }
        }
    }

    public static synchronized void register(BlockTintsFactory factory, Block... blocks) {
        for (Block b : blocks) {
            if (waiting != null && waiting.containsKey(b)
                    || blockColors != null && !blockColors.getTintSources(b.defaultBlockState()).isEmpty()) {
                throw new IllegalStateException(("A static block color provider for the block: %s has already been registered"
                        + " and as such no dynamic usage is allowed!").formatted(b));
            }
            FACTORIES.put(b, factory);
        }
    }

    public static BlockTintsFactory factory(BlockState state) {
        return FACTORIES.get(state.getBlock());
    }

    /** At the return of {@code BlockColors.createDefault}: the first one made gets what waited. */
    static synchronized void colors(Object made) {
        if (blockColors != null) {
            return;
        }
        BlockColors colors = (BlockColors) made;
        blockColors = colors;
        waiting.forEach((b, sources) -> colors.register(sources, b));
        waiting = null;
    }

    /**
     * In {@code ModelBlockRenderer.computeTintColor}, once it has a block's tint sources: a block
     * with none but a factory has its tints from the factory, each index's source left null so
     * the game takes the tint it was given.
     */
    static void tints(Object self, Object level, Object state, Object pos) {
        ModelBlockRenderer r = (ModelBlockRenderer) self;
        if (!r.tintSources.isEmpty()) {
            return;
        }
        BlockTintsFactory f = factory((BlockState) state);
        IntList values = r.computedTintValues;
        if (f != null) {
            f.collect((BlockState) state, (BlockAndTintGetter) level, (BlockPos) pos, values);
        }
        for (int i = 0; i < values.size(); i++) {
            r.tintSources.add(null);
        }
    }
}
