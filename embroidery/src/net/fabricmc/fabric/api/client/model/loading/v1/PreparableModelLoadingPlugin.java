package net.fabricmc.fabric.api.client.model.loading.v1;

import io.github.hronosin.miracle.embroidery.Looms;
import net.minecraft.server.packs.resources.PreparableReloadListener;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Miracle Embroidery's stand-in for Fabric API's: a model loading plugin that loads its data first, alongside the reload. */
@FunctionalInterface
public interface PreparableModelLoadingPlugin<T> {

    static <T> void register(DataLoader<T> loader, PreparableModelLoadingPlugin<T> plugin) {
        Looms.register(new Holder<T>() {
            @Override
            public DataLoader<T> loader() {
                return loader;
            }

            @Override
            public PreparableModelLoadingPlugin<T> plugin() {
                return plugin;
            }
        });
    }

    static List<Holder<?>> getAll() {
        return Looms.preparable();
    }

    void initialize(T data, ModelLoadingPlugin.Context context);

    @FunctionalInterface
    interface DataLoader<T> {
        CompletableFuture<T> load(PreparableReloadListener.SharedState state, Executor executor);
    }

    interface Holder<T> {
        DataLoader<T> loader();

        PreparableModelLoadingPlugin<T> plugin();
    }
}
