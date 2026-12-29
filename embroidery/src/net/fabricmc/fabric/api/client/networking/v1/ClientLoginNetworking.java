package net.fabricmc.fabric.api.client.networking.v1;

import io.github.hronosin.miracle.embroidery.Doorbell;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Miracle Embroidery's stand-in for Fabric API's: what a server asks this client while it's logging in. */
public final class ClientLoginNetworking {

    private ClientLoginNetworking() {
    }

    /** Answers {@code channelName} of every server; false if something already does. */
    public static boolean registerGlobalReceiver(Identifier channelName, LoginQueryRequestHandler queryHandler) {
        return Doorbell.CLIENT.register(channelName, queryHandler);
    }

    /** What answered {@code channelName}, no longer; null if nothing did. */
    public static LoginQueryRequestHandler unregisterGlobalReceiver(Identifier channelName) {
        return Doorbell.CLIENT.unregister(channelName);
    }

    public static Set<Identifier> getGlobalReceivers() {
        return Doorbell.CLIENT.channels();
    }

    /** The same, for the login going on now. */
    public static boolean registerReceiver(Identifier channelName, LoginQueryRequestHandler queryHandler) throws IllegalStateException {
        return Doorbell.Client.now("register").register(channelName, queryHandler);
    }

    public static LoginQueryRequestHandler unregisterReceiver(Identifier channelName) throws IllegalStateException {
        return Doorbell.Client.now("unregister").unregister(channelName);
    }

    @FunctionalInterface
    public interface LoginQueryRequestHandler {
        /**
         * Answers a question, on the network's thread: the future's buffer goes back, null saying it
         * wasn't understood. What {@code callbacksConsumer} is given hears when the answer is gone.
         */
        CompletableFuture<FriendlyByteBuf> receive(Minecraft client, ClientHandshakePacketListenerImpl listener, FriendlyByteBuf buf,
                                                   Consumer<ChannelFutureListener> callbacksConsumer);
    }
}
