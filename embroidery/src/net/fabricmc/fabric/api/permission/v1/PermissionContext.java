package net.fabricmc.fabric.api.permission.v1;

import io.github.hronosin.miracle.embroidery.Warrants;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Who (or what) a permission is asked for, as Fabric API's: a uuid, a type, a vanilla level, and
 * keyed values a permissions mod may read. Entities and command sources have one each.
 */
public interface PermissionContext extends PermissionContextOwner {

    Key<String> NAME = Warrants.NAME;
    Key<Vec3> POSITION = Warrants.POSITION;
    Key<BlockPos> BLOCK_POSITION = Warrants.BLOCK_POSITION;
    Key<Entity> ENTITY = Warrants.ENTITY;
    Key<CommandSourceStack> COMMAND_SOURCE_STACK = Warrants.COMMAND_SOURCE_STACK;
    Key<Level> LEVEL = Warrants.LEVEL;
    Key<MinecraftServer> SERVER = Warrants.SERVER;

    /** A context of one's own making. */
    static MutablePermissionContext create(UUID uuid, Type type, PermissionLevel permissionLevel) {
        Objects.requireNonNull(uuid, "uuid cannot be null");
        Objects.requireNonNull(type, "type cannot be null");
        Objects.requireNonNull(permissionLevel, "permissionLevel cannot be null");
        return new Warrants.Custom(uuid, type, permissionLevel);
    }

    /** A player who may be offline, at the level the server gives their profile; mods prepare it first. */
    static CompletableFuture<MutablePermissionContext> offlinePlayer(UUID uuid, MinecraftServer server) {
        Objects.requireNonNull(uuid, "uuid cannot be null");
        Objects.requireNonNull(server, "server cannot be null");
        PermissionLevel level = server.getProfilePermissions(new NameAndId(uuid, "")).level();
        Warrants.Custom context = new Warrants.Custom(uuid, Type.PLAYER, level);
        context.set(SERVER, server);
        return PermissionEvents.PREPARE_OFFLINE_PLAYER.invoker().prepareOfflinePlayer(context, server)
                .thenApply(prepare -> Warrants.prepared(context, prepare));
    }

    /** The same, by name and id (the name is the context's {@link #NAME}). */
    static CompletableFuture<MutablePermissionContext> offlinePlayer(NameAndId nameAndId, MinecraftServer server) {
        Objects.requireNonNull(nameAndId, "nameAndId cannot be null");
        Objects.requireNonNull(server, "server cannot be null");
        PermissionLevel level = server.getProfilePermissions(nameAndId).level();
        Warrants.Custom context = new Warrants.Custom(nameAndId.id(), Type.PLAYER, level);
        context.set(NAME, nameAndId.name());
        context.set(SERVER, server);
        return PermissionEvents.PREPARE_OFFLINE_PLAYER.invoker().prepareOfflinePlayer(context, server)
                .thenApply(prepare -> Warrants.prepared(context, prepare));
    }

    /** A key of one's own. */
    static <T> Key<T> key(Identifier identifier) {
        Objects.requireNonNull(identifier, "identifier cannot be null");
        return new Warrants.KeyOf<>(identifier);
    }

    UUID uuid();

    Type type();

    <T> T get(Key<T> key);

    default <T> T orElse(Key<T> key, T fallback) {
        T value = get(key);
        return value != null ? value : fallback;
    }

    /** A copy whose keys can be set over this one's. */
    default MutablePermissionContext mutable() {
        return new Warrants.Overridden(this);
    }

    PermissionLevel permissionLevel();

    Set<Key<?>> keys();

    @Override
    default PermissionContext getPermissionContext() {
        return this;
    }

    /** A key to a context's values. */
    interface Key<T> {
        Identifier id();
    }

    /** What a context stands for. */
    enum Type {
        PLAYER,
        ENTITY,
        SYSTEM,
        OTHER
    }
}
