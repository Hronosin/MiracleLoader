package net.fabricmc.fabric.api.permission.v1;

import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.MinecraftServer;

/** Where a permissions mod answers, as Fabric API's. */
public final class PermissionEvents {

    /** A permission asked for: the first listener with an answer (not null) gives it. */
    public static final Event<OnRequest> ON_REQUEST = EventFactory.createArrayBacked(OnRequest.class, listeners -> new OnRequest() {
        @Override
        public <T> T handlePermissionRequest(PermissionContext context, PermissionNode<T> node) {
            for (OnRequest listener : listeners) {
                T value = listener.handlePermissionRequest(context, node);
                if (value != null) {
                    return value;
                }
            }
            return null;
        }
    });

    /** An offline player's context, before it's handed out: each listener may load what it needs, then set it. */
    public static final Event<PrepareOfflinePlayer> PREPARE_OFFLINE_PLAYER = EventFactory.createArrayBacked(PrepareOfflinePlayer.class,
            (context, server) -> CompletableFuture.completedFuture(null),
            listeners -> (context, server) -> {
                ArrayList<CompletableFuture<Consumer<MutablePermissionContext>>> futures = new ArrayList<>();
                for (PrepareOfflinePlayer listener : listeners) {
                    futures.add(listener.prepareOfflinePlayer(context, server));
                }
                return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).thenApply(done -> mutable -> {
                    for (CompletableFuture<Consumer<MutablePermissionContext>> future : futures) {
                        Consumer<MutablePermissionContext> consumer = future.getNow(null);
                        if (consumer != null) {
                            consumer.accept(mutable);
                        }
                    }
                });
            });

    private PermissionEvents() {
    }

    public interface OnRequest {
        <T> T handlePermissionRequest(PermissionContext context, PermissionNode<T> node);
    }

    public interface PrepareOfflinePlayer {
        CompletableFuture<Consumer<MutablePermissionContext>> prepareOfflinePlayer(PermissionContext context, MinecraftServer server);
    }
}
