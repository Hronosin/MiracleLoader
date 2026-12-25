package net.fabricmc.fabric.impl.networking.context;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/** A connection's {@link PacketContext}, as Fabric API's: its values by key, the connection's own from the start. */
@SuppressWarnings("unchecked")
public final class PacketContextImpl implements PacketContext {
    public static final ScopedValue<PacketContext> VALUE = ScopedValue.newInstance();
    // PacketContext's own keys (made there, so they're set whichever of the two classes starts first)
    public static final Key<MinecraftServer> SERVER_INSTANCE = (Key<MinecraftServer>) PacketContext.SERVER_INSTANCE;
    public static final Key<RegistryAccess> REGISTRY_ACCESS = (Key<RegistryAccess>) PacketContext.REGISTRY_ACCESS;
    public static final Key<GameProfile> GAME_PROFILE = (Key<GameProfile>) PacketContext.GAME_PROFILE;
    public static final Key<Connection> CONNECTION = (Key<Connection>) PacketContext.CONNECTION;

    private final ReadWriteLock lock = new ReentrantReadWriteLock();
    private final Map<Key<?>, Object> contextMap = new IdentityHashMap<>();

    public PacketContextImpl(Connection connection) {
        contextMap.put(CONNECTION, connection);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(ReadKey<T> key) {
        lock.readLock().lock();
        try {
            return (T) contextMap.get(key);
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public <T> void set(Key<T> key, T value) {
        lock.writeLock().lock();
        try {
            if (value == null) {
                contextMap.remove(key);
            } else {
                contextMap.put(key, value);
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** A key, by its id. */
    public static final class KeyImpl<T> implements Key<T> {
        private final Identifier key;

        public KeyImpl(Identifier key) {
            this.key = key;
        }

        @Override
        public String toString() {
            return "PacketContext.Key[" + key + "]";
        }

        public Identifier key() {
            return key;
        }

        /** One of Fabric's keys ({@code fabric:<path>}): made by this class, which needs neither PacketContext nor its implementation started. */
        public static <T> Key<T> fabric(String path) {
            return new KeyImpl<>(Identifier.fromNamespaceAndPath("fabric", path));
        }
    }
}
