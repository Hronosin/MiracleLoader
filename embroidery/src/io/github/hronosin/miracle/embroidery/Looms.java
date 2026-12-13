package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.model.loading.v1.PreparableModelLoadingPlugin;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4fc;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;

/**
 * Model loading, for Fabric API's {@link ModelLoadingPlugin}s: at each reload the plugins' data
 * starts loading (with the reload), the plugins are made anew when the game's model bakery is,
 * and each model the bakery bakes goes through their modifiers.
 */
public final class Looms {
    private static final List<ModelLoadingPlugin> PLUGINS = new CopyOnWriteArrayList<>();
    private static final List<PreparableModelLoadingPlugin.Holder<?>> PREPARABLE = new CopyOnWriteArrayList<>();
    private static volatile List<CompletableFuture<?>> loading = List.of();
    private static volatile Loom current;
    private static final ThreadLocal<Identifier> ITEM = new ThreadLocal<>();

    private Looms() {
    }

    public static void register(ModelLoadingPlugin plugin) {
        PLUGINS.add(plugin);
    }

    public static void register(PreparableModelLoadingPlugin.Holder<?> holder) {
        PREPARABLE.add(holder);
    }

    public static List<ModelLoadingPlugin> plugins() {
        return List.copyOf(PLUGINS);
    }

    public static List<PreparableModelLoadingPlugin.Holder<?>> preparable() {
        return List.copyOf(PREPARABLE);
    }

    /** One reload's events. */
    private static final class Loom implements ModelLoadingPlugin.Context {
        final Event<ModelModifier.OnLoadBlock> onLoadBlock = EventFactory.createWithPhases(ModelModifier.OnLoadBlock.class,
                all -> (model, ctx) -> {
                    for (ModelModifier.OnLoadBlock m : all) {
                        model = m.modifyModelOnLoad(model, ctx);
                    }
                    return model;
                }, ModelModifier.OVERRIDE_PHASE, ModelModifier.DEFAULT_PHASE, ModelModifier.WRAP_PHASE, ModelModifier.WRAP_LAST_PHASE);
        final Event<ModelModifier.BeforeBakeBlock> beforeBakeBlock = EventFactory.createWithPhases(ModelModifier.BeforeBakeBlock.class,
                all -> (model, ctx) -> {
                    for (ModelModifier.BeforeBakeBlock m : all) {
                        model = m.modifyModelBeforeBake(model, ctx);
                    }
                    return model;
                }, ModelModifier.OVERRIDE_PHASE, ModelModifier.DEFAULT_PHASE, ModelModifier.WRAP_PHASE, ModelModifier.WRAP_LAST_PHASE);
        final Event<ModelModifier.AfterBakeBlock> afterBakeBlock = EventFactory.createWithPhases(ModelModifier.AfterBakeBlock.class,
                all -> (model, ctx) -> {
                    for (ModelModifier.AfterBakeBlock m : all) {
                        model = m.modifyModelAfterBake(model, ctx);
                    }
                    return model;
                }, ModelModifier.OVERRIDE_PHASE, ModelModifier.DEFAULT_PHASE, ModelModifier.WRAP_PHASE, ModelModifier.WRAP_LAST_PHASE);
        final Event<ModelModifier.BeforeBakeItem> beforeBakeItem = EventFactory.createWithPhases(ModelModifier.BeforeBakeItem.class,
                all -> (model, ctx) -> {
                    for (ModelModifier.BeforeBakeItem m : all) {
                        model = m.modifyModelBeforeBake(model, ctx);
                    }
                    return model;
                }, ModelModifier.OVERRIDE_PHASE, ModelModifier.DEFAULT_PHASE, ModelModifier.WRAP_PHASE, ModelModifier.WRAP_LAST_PHASE);
        final Event<ModelModifier.AfterBakeItem> afterBakeItem = EventFactory.createWithPhases(ModelModifier.AfterBakeItem.class,
                all -> (model, ctx) -> {
                    for (ModelModifier.AfterBakeItem m : all) {
                        model = m.modifyModelAfterBake(model, ctx);
                    }
                    return model;
                }, ModelModifier.OVERRIDE_PHASE, ModelModifier.DEFAULT_PHASE, ModelModifier.WRAP_PHASE, ModelModifier.WRAP_LAST_PHASE);

        @Override
        public Event<ModelModifier.OnLoadBlock> modifyBlockModelOnLoad() {
            return onLoadBlock;
        }

        @Override
        public Event<ModelModifier.BeforeBakeBlock> modifyBlockModelBeforeBake() {
            return beforeBakeBlock;
        }

        @Override
        public Event<ModelModifier.AfterBakeBlock> modifyBlockModelAfterBake() {
            return afterBakeBlock;
        }

        @Override
        public Event<ModelModifier.BeforeBakeItem> modifyItemModelBeforeBake() {
            return beforeBakeItem;
        }

        @Override
        public Event<ModelModifier.AfterBakeItem> modifyItemModelAfterBake() {
            return afterBakeItem;
        }
    }

    // --- the hooks ---------------------------------------------------------------------------------

    /** {@code ModelManager.reload}, first: the preparable plugins' data starts loading. */
    static void reloading(Object state, Object executor) {
        List<CompletableFuture<?>> futures = new ArrayList<>();
        for (PreparableModelLoadingPlugin.Holder<?> h : PREPARABLE) {
            futures.add(h.loader().load((PreparableReloadListener.SharedState) state, (Executor) executor));
        }
        loading = futures;
    }

    /** A model bakery made: the plugins, made anew. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void bakery() {
        Loom loom = new Loom();
        for (ModelLoadingPlugin p : PLUGINS) {
            p.initialize(loom);
        }
        List<CompletableFuture<?>> futures = loading;
        for (int i = 0; i < PREPARABLE.size() && i < futures.size(); i++) {
            PreparableModelLoadingPlugin plugin = PREPARABLE.get(i).plugin();
            plugin.initialize(futures.get(i).join(), loom);
        }
        current = loom;
    }

    /** A block state's model, baked through the modifiers. */
    static Object bakeBlock(Object root, Object state, Object baker, java.util.function.BiFunction<Object, Object, Object> bake) {
        Loom loom = current;
        if (loom == null) {
            return bake.apply(root, baker);
        }
        BlockState s = (BlockState) state;
        ModelBaker b = (ModelBaker) baker;
        BlockStateModel.UnbakedRoot r = loom.onLoadBlock.invoker().modifyModelOnLoad((BlockStateModel.UnbakedRoot) root, () -> s);
        r = loom.beforeBakeBlock.invoker().modifyModelBeforeBake(r, new BeforeBlock(s, b));
        BlockStateModel model = (BlockStateModel) bake.apply(r, baker);
        return loom.afterBakeBlock.invoker().modifyModelAfterBake(model, new AfterBlock(s, r, b));
    }

    /** {@code lambda$bakeModels$1}, first: which item's model is being baked, on this thread. */
    static void item(Object id) {
        ITEM.set((Identifier) id);
    }

    /** An item's model, baked through the modifiers. */
    static Object bakeItem(Object unbaked, Object context, Object transformation,
                           Bake3 bake) {
        Loom loom = current;
        Identifier id = ITEM.get();
        if (loom == null || id == null) {
            return bake.apply(unbaked, context, transformation);
        }
        ItemModel.BakingContext c = (ItemModel.BakingContext) context;
        Matrix4fc t = (Matrix4fc) transformation;
        ItemModel.Unbaked u = loom.beforeBakeItem.invoker().modifyModelBeforeBake((ItemModel.Unbaked) unbaked, new BeforeItem(id, c, t));
        ItemModel model = (ItemModel) bake.apply(u, c, t);
        return loom.afterBakeItem.invoker().modifyModelAfterBake(model, new AfterItem(id, u, c, t));
    }

    @FunctionalInterface
    interface Bake3 {
        Object apply(Object unbaked, Object context, Object transformation);
    }

    private record BeforeBlock(BlockState state, ModelBaker baker) implements ModelModifier.BeforeBakeBlock.Context {
    }

    private record AfterBlock(BlockState state, BlockStateModel.UnbakedRoot sourceModel, ModelBaker baker)
            implements ModelModifier.AfterBakeBlock.Context {
    }

    private record BeforeItem(Identifier itemId, ItemModel.BakingContext bakingContext, Matrix4fc transformation)
            implements ModelModifier.BeforeBakeItem.Context {
    }

    private record AfterItem(Identifier itemId, ItemModel.Unbaked sourceModel, ItemModel.BakingContext bakingContext,
                             Matrix4fc transformation) implements ModelModifier.AfterBakeItem.Context {
    }
}
