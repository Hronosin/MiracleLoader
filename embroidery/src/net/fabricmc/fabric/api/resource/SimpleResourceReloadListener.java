package net.fabricmc.fabric.api.resource;

import net.minecraft.server.packs.resources.ResourceManager;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Miracle Embroidery's stand-in for Fabric API's (resource loader v0): a listener that loads, waits for the others, then applies. */
public interface SimpleResourceReloadListener<T> extends IdentifiableResourceReloadListener {
    @Override
    default CompletableFuture<Void> reload(SharedState state, Executor prepareExecutor, PreparationBarrier barrier, Executor applyExecutor) {
        return load(state.resourceManager(), prepareExecutor).thenCompose(barrier::wait)
                .thenCompose(data -> apply(data, state.resourceManager(), applyExecutor));
    }

    CompletableFuture<T> load(ResourceManager manager, Executor executor);

    CompletableFuture<Void> apply(T data, ResourceManager manager, Executor executor);
}
