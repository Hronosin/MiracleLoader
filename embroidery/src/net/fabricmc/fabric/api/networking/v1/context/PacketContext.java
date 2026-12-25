package net.fabricmc.fabric.api.networking.v1.context;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.impl.networking.context.PacketContextImpl;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what a connection knows of itself (its server,
 * registries, profile), one per connection; and the one in scope while a packet is encoded or
 * decoded, or while a mod runs code with one ({@link #runWithContext}).
 */
public interface PacketContext {
    // made here, not read from PacketContextImpl as Fabric's are: whichever class starts first, both have them (with
    // Fabric's, a context made before anything named PacketContext leaves these null; see PacketContextImpl)
    ReadKey<MinecraftServer> SERVER_INSTANCE = PacketContextImpl.KeyImpl.fabric("server_instance");
    ReadKey<RegistryAccess> REGISTRY_ACCESS = PacketContextImpl.KeyImpl.fabric("registry_access");
    ReadKey<GameProfile> GAME_PROFILE = PacketContextImpl.KeyImpl.fabric("game_profile");
    ReadKey<Connection> CONNECTION = PacketContextImpl.KeyImpl.fabric("connection");

    /** The value under {@code key}, or null. */
    <T> T get(ReadKey<T> key);

    default <T> T orElseThrow(ReadKey<T> key) {
        return Objects.requireNonNull(get(key), () -> "Packet Context is missing the '" + ((PacketContextImpl.KeyImpl<?>) key).key() + "' value!");
    }

    default <T> T orElse(ReadKey<T> key, T fallback) {
        return Objects.requireNonNullElse(get(key), fallback);
    }

    /** Sets (null: removes) the value under {@code key}. */
    <T> void set(Key<T> key, T value);

    /** The context in scope here, or null (none, or none on purpose). */
    static PacketContext get() {
        return PacketContextImpl.VALUE.isBound() ? PacketContextImpl.VALUE.get() : null;
    }

    /** The context in scope here; throws without one. */
    static PacketContext orElseThrow() {
        PacketContext context = PacketContextImpl.VALUE.orElseThrow(() -> new RuntimeException("PacketContext is required, but it wasn't set up!"));
        if (context == null) {
            throw new RuntimeException("PacketContext is required, but it was disabled!");
        }
        return context;
    }

    static void runWithContext(PacketContextProvider provider, Runnable runnable) {
        ScopedValue.where(PacketContextImpl.VALUE, provider.getPacketContext()).run(runnable);
    }

    static <T> T supplyWithContext(PacketContextProvider provider, Supplier<T> supplier) {
        return ScopedValue.where(PacketContextImpl.VALUE, provider.getPacketContext()).call(supplier::get);
    }

    /** Runs with no context in scope (one in scope hidden). */
    static void runWithoutContext(Runnable runnable) {
        if (PacketContextImpl.VALUE.isBound()) {
            ScopedValue.where(PacketContextImpl.VALUE, null).run(runnable);
        } else {
            runnable.run();
        }
    }

    static <T> T supplyWithoutContext(Supplier<T> supplier) {
        if (PacketContextImpl.VALUE.isBound()) {
            return ScopedValue.where(PacketContextImpl.VALUE, null).call(supplier::get);
        }
        return supplier.get();
    }

    /** A key of a mod's own, to set and read. */
    static <T> Key<T> key(Identifier id) {
        return new PacketContextImpl.KeyImpl<>(id);
    }

    /** A key to read by. */
    interface ReadKey<T> {
    }

    /** A key to read and set by. */
    interface Key<T> extends ReadKey<T> {
    }
}
