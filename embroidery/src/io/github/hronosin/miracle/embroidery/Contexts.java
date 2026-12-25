package io.github.hronosin.miracle.embroidery;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.fabricmc.fabric.impl.networking.context.PacketContextImpl;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fabric API's packet contexts ({@code PacketContext}): one per connection, which the connection,
 * its listeners and its player answer with ({@code PacketContextProvider}); what the game knows
 * of the connection set in it where Fabric's mixins set it; and the context in scope while the
 * connection encodes or decodes a packet.
 */
public final class Contexts {

    private static final Map<Connection, PacketContext> CONTEXTS = Collections.synchronizedMap(new WeakHashMap<>());
    /** Per class: its field holding a Connection (or a listener, for the players), or none. */
    private static final Map<Class<?>, Field> WAYS = new ConcurrentHashMap<>();

    private Contexts() {
    }

    /**
     * The context of what {@code provider} is or has: a connection's own, or its connection's (a
     * listener's, a player's through its listener). Throws for anything else, as Fabric's
     * {@code PacketContextProvider} does.
     */
    public static PacketContext of(Object provider) {
        Connection connection = connection(provider);
        if (connection == null) {
            throw new UnsupportedOperationException("Implemented via mixin");
        }
        return CONTEXTS.computeIfAbsent(connection, PacketContextImpl::new);
    }

    /** The connection {@code o} is or has, or null. */
    static Connection connection(Object o) {
        for (int i = 0; i < 3 && o != null; i++) {
            if (o instanceof Connection c) {
                return c;
            }
            Field f = WAYS.computeIfAbsent(o.getClass(), Contexts::way);
            if (f == NONE) {
                return null;
            }
            try {
                o = f.get(o);
            } catch (IllegalAccessException e) {
                return null;
            }
        }
        return o instanceof Connection c ? c : null;
    }

    private static final Field NONE;

    static {
        try {
            NONE = Contexts.class.getDeclaredField("NONE");
        } catch (NoSuchFieldException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** The field leading to the connection: one of type Connection, else the player's {@code connection} (its listener). */
    private static Field way(Class<?> type) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType() == Connection.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getName().equals("connection") && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return NONE;
    }

    // --- what the game knows of a connection, set where Fabric's mixins set it -------------------

    /** A login begins on a server (ServerLoginPacketListenerImpl's constructor): its server and registries. */
    static void login(Object server, Object connection) {
        PacketContext c = of(connection);
        MinecraftServer s = (MinecraftServer) server;
        c.set(PacketContextImpl.SERVER_INSTANCE, s);
        c.set(PacketContextImpl.REGISTRY_ACCESS, s.registryAccess());
    }

    /** The player's profile, as the server finishes the login (or the client hears it has). */
    static void profile(Object provider, Object profile) {
        of(provider).set(PacketContextImpl.GAME_PROFILE, (GameProfile) profile);
    }

    /** The client's registries, as its configuration finishes. */
    static void registries(Object listener, Object registries) {
        of(listener).set(PacketContextImpl.REGISTRY_ACCESS, (net.minecraft.core.RegistryAccess) registries);
    }

    /** The client hears its login finished (ClientHandshakePacketListenerImpl.handleLoginFinished): its profile. */
    static void loginFinished(Object listener, Object packet) {
        profile(listener, ((net.minecraft.network.protocol.login.ClientboundLoginFinishedPacket) packet).gameProfile());
    }

    /** {@code body}, with the context of the connection whose pipeline {@code handler} is in, in scope. */
    static void scoped(Object handlerContext, Runnable body) {
        Object handler = ((ChannelHandlerContext) handlerContext).pipeline().get("packet_handler");
        if (handler instanceof Connection c) {
            ScopedValue.where(PacketContextImpl.VALUE, of(c)).run(body);
        } else {
            body.run();
        }
    }
}
