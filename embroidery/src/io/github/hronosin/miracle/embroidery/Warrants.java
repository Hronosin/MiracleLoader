package io.github.hronosin.miracle.embroidery;

import com.google.common.collect.Sets;
import com.mojang.serialization.Codec;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.permission.v1.MutablePermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Fabric API's permission API (fabric-permission-api-v1) behind its face: contexts, keys, nodes
 * and the commands' checks, as Fabric's impl classes and mixins have them. Entities and command
 * sources own a context each, kept here (Fabric keeps them in fields its mixins add); a command
 * source made from another keeps the first one's type and uuid, as Fabric's does.
 */
public final class Warrants {

    public static final PermissionContext.Key<String> NAME = fabricKey("name");
    public static final PermissionContext.Key<Vec3> POSITION = fabricKey("position");
    public static final PermissionContext.Key<BlockPos> BLOCK_POSITION = fabricKey("block_position");
    public static final PermissionContext.Key<Entity> ENTITY = fabricKey("entity");
    public static final PermissionContext.Key<CommandSourceStack> COMMAND_SOURCE_STACK = fabricKey("command_source_stack");
    public static final PermissionContext.Key<Level> LEVEL = fabricKey("level");
    public static final PermissionContext.Key<MinecraftServer> SERVER = fabricKey("server");

    static final Set<PermissionContext.Key<?>> COMMON_KEYS = Set.of(POSITION, BLOCK_POSITION, LEVEL, NAME);
    static final Set<PermissionContext.Key<?>> ENTITY_KEYS = Sets.union(COMMON_KEYS, Set.of(ENTITY));
    static final Set<PermissionContext.Key<?>> SERVER_ENTITY_KEYS = Sets.union(COMMON_KEYS, Set.of(ENTITY, SERVER));
    static final Set<PermissionContext.Key<?>> COMMAND_KEYS = Sets.union(COMMON_KEYS, Set.of(COMMAND_SOURCE_STACK, SERVER));
    static final Set<PermissionContext.Key<?>> COMMAND_ENTITY_KEYS = Sets.union(COMMON_KEYS, Set.of(ENTITY, COMMAND_SOURCE_STACK, SERVER));

    public static final Predicate<Object> BOOLEAN = o -> o.getClass() == Boolean.class;
    public static final Predicate<Object> INTEGER = o -> o.getClass() == Integer.class;
    public static final Predicate<Object> STRING = o -> o.getClass() == String.class;

    private static final List<Map.Entry<PermissionLevel, Permission>> LEVEL_CHECKS = List.of(
            Map.entry(PermissionLevel.MODERATORS, Permissions.COMMANDS_MODERATOR),
            Map.entry(PermissionLevel.GAMEMASTERS, Permissions.COMMANDS_GAMEMASTER),
            Map.entry(PermissionLevel.ADMINS, Permissions.COMMANDS_ADMIN),
            Map.entry(PermissionLevel.OWNERS, Permissions.COMMANDS_OWNER));

    /** By identity: an entity is equal to any other with its number (a respawned player, say). */
    private static final Pockets.Weakly<PermissionContext> ENTITIES = new Pockets.Weakly<>();
    private static final Pockets.Weakly<Command> SOURCES = new Pockets.Weakly<>();

    private Warrants() {
    }

    private static <T> PermissionContext.Key<T> fabricKey(String path) {
        return new KeyOf<>(Identifier.fromNamespaceAndPath("fabric", path));
    }

    /** The vanilla level a set of permissions comes to (Fabric's CommandPermissionContext.extractPermissionLevel). */
    public static PermissionLevel levelOf(PermissionSet set) {
        if (set instanceof LevelBasedPermissionSet l) {
            return l.level();
        }
        if (set == PermissionSet.ALL_PERMISSIONS) {
            return PermissionLevel.OWNERS;
        }
        if (set == PermissionSet.NO_PERMISSIONS) {
            return PermissionLevel.ALL;
        }
        PermissionLevel level = PermissionLevel.ALL;
        for (Map.Entry<PermissionLevel, Permission> check : LEVEL_CHECKS) {
            if (!set.hasPermission(check.getValue())) {
                break;
            }
            level = check.getKey();
        }
        return level;
    }

    /** An offline player's context once its preparers are done. */
    public static MutablePermissionContext prepared(Custom context, Consumer<MutablePermissionContext> prepare) {
        if (prepare != null) {
            prepare.accept(context);
        }
        return context;
    }

    /** {@link PermissionContextOwner#getPermissionContext()} of the game's owners: an entity, a command source, else the version's own. */
    public static PermissionContext contextOf(Object owner) {
        if (owner instanceof Entity e) {
            synchronized (ENTITIES) {
                PermissionContext c = ENTITIES.get(e);
                if (c == null) {
                    c = new EntityContext(e);
                    ENTITIES.put(e, c);
                }
                return c;
            }
        }
        if (owner instanceof CommandSourceStack s) {
            return command(s);
        }
        PermissionContext other = Parses.other(owner);
        if (other == null) {
            throw new IllegalStateException("Implemented via Mixin");
        }
        return other;
    }

    private static Command command(CommandSourceStack s) {
        synchronized (SOURCES) {
            Command c = SOURCES.get(s);
            if (c == null) {
                c = new Command(s, PermissionContext.Type.SYSTEM, Util.NIL_UUID);
                SOURCES.put(s, c);
            }
            return c;
        }
    }

    /** As Fabric's CommandSourceStack mixin: a source's type and uuid are its entity's when made. */
    public static void made(Object source, Object entity) {
        if (entity != null) {
            CommandSourceStack s = (CommandSourceStack) source;
            Entity e = (Entity) entity;
            PermissionContext.Type type = e instanceof Player ? PermissionContext.Type.PLAYER : PermissionContext.Type.ENTITY;
            synchronized (SOURCES) {
                SOURCES.put(s, new Command(s, type, e.getUUID()));
            }
        }
    }

    /** ... and one made from another (its {@code with}s) keeps the other's. */
    public static void copied(Object from, Object to) {
        if (to != null && from != to) {
            synchronized (SOURCES) {
                Command origin = SOURCES.get(from);
                Command now = SOURCES.get(to);
                if (origin != null || now != null) {
                    CommandSourceStack s = (CommandSourceStack) to;
                    SOURCES.put(s, origin == null ? new Command(s, PermissionContext.Type.SYSTEM, Util.NIL_UUID)
                            : new Command(s, origin.type, origin.uuid));
                }
            }
        }
    }

    /** What the game asks of a command's requirement where it only knows its own (26.4's CommandBox): ours answer. */
    public static Boolean canRun(Object requirement, Object source) {
        return requirement instanceof CommandCheck<?> check ? check.test(source) : null;
    }

    // --- Fabric's impl classes ---------------------------------------------------------------------

    /** Fabric's PermissionContextKey. */
    public record KeyOf<T>(Identifier id) implements PermissionContext.Key<T> {
        @Override
        public String toString() {
            return "PermissionContextKey[id=" + id + "]";
        }
    }

    /** Fabric's CustomPermissionContext. */
    public record Custom(UUID uuid, PermissionContext.Type type, PermissionLevel permissionLevel,
            Map<PermissionContext.Key<?>, Object> overrides) implements MutablePermissionContext {

        public Custom(UUID uuid, PermissionContext.Type type, PermissionLevel permissionLevel) {
            this(uuid, type, permissionLevel, new HashMap<>());
        }

        @Override
        public <T> MutablePermissionContext set(PermissionContext.Key<T> key, T value) {
            if (value != null) {
                overrides.put(key, value);
            } else {
                overrides.remove(key);
            }
            return this;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T get(PermissionContext.Key<T> key) {
            return (T) overrides.get(key);
        }

        @Override
        public Set<PermissionContext.Key<?>> keys() {
            return Collections.unmodifiableSet(overrides.keySet());
        }
    }

    /** Fabric's OverriddenPermissionContext. */
    public record Overridden(PermissionContext context, Map<PermissionContext.Key<?>, Object> overrides)
            implements MutablePermissionContext {

        public Overridden(PermissionContext context) {
            this(context, new HashMap<>());
        }

        @Override
        public <T> MutablePermissionContext set(PermissionContext.Key<T> key, T value) {
            if (value != null) {
                overrides.put(key, value);
            } else {
                overrides.remove(key);
            }
            return this;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T get(PermissionContext.Key<T> key) {
            return overrides.containsKey(key) ? (T) overrides.get(key) : context.get(key);
        }

        @Override
        public UUID uuid() {
            return context.uuid();
        }

        @Override
        public PermissionContext.Type type() {
            return context.type();
        }

        @Override
        public PermissionLevel permissionLevel() {
            return context.permissionLevel();
        }

        @Override
        public Set<PermissionContext.Key<?>> keys() {
            return Sets.union(overrides.keySet(), context.keys());
        }
    }

    /** Fabric's PermissionNodeImpl. */
    public record Node<T>(Identifier key, Codec<T> codec, Predicate<Object> castPredicate) implements PermissionNode<T> {
        @Override
        @SuppressWarnings("unchecked")
        public T cast(Object value) {
            if (value == null) {
                return null;
            }
            if (castPredicate.test(value)) {
                return (T) value;
            }
            throw new IllegalArgumentException("The provided value is not compatible with this node's type!");
        }
    }

    /** Fabric's FabricPermissionCommandCheck: an owner is asked, anyone else gets the fallback. */
    public record CommandCheck<T>(Predicate<PermissionContextOwner> predicate, Predicate<Object> fallback) implements Predicate<T> {
        @Override
        public boolean test(Object o) {
            return o instanceof PermissionContextOwner owner ? predicate.test(owner) : fallback.test(o);
        }

        @SuppressWarnings("unchecked")
        public <S> CommandCheck<S> cast() {
            return (CommandCheck<S>) this;
        }
    }

    /** Fabric's CommandPermissionContext. */
    static final class Command implements PermissionContext {
        private final CommandSourceStack source;
        final PermissionContext.Type type;
        final UUID uuid;
        private PermissionLevel level;

        Command(CommandSourceStack source, PermissionContext.Type type, UUID uuid) {
            this.source = source;
            this.type = type;
            this.uuid = uuid;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T get(PermissionContext.Key<T> key) {
            Object v;
            if (key == NAME) {
                v = source.getTextName();
            } else if (key == POSITION) {
                v = source.getPosition();
            } else if (key == BLOCK_POSITION) {
                v = BlockPos.containing(source.getPosition());
            } else if (key == LEVEL) {
                v = source.getLevel();
            } else if (key == ENTITY) {
                v = source.getEntity();
            } else if (key == COMMAND_SOURCE_STACK) {
                v = source;
            } else if (key == SERVER) {
                v = source.getServer();
            } else {
                v = null;
            }
            return (T) v;
        }

        @Override
        public PermissionLevel permissionLevel() {
            if (level == null) {
                level = levelOf(source.permissions());
            }
            return level;
        }

        @Override
        public Set<PermissionContext.Key<?>> keys() {
            return source.getEntity() != null ? COMMAND_ENTITY_KEYS : COMMAND_KEYS;
        }

        @Override
        public PermissionContext.Type type() {
            return type;
        }

        @Override
        public UUID uuid() {
            return uuid;
        }
    }

    /** Fabric's EntityPermissionContext. */
    static final class EntityContext implements PermissionContext {
        private final Entity entity;
        private final PermissionContext.Type type;
        private final Set<PermissionContext.Key<?>> keys;
        private final MinecraftServer server;

        EntityContext(Entity entity) {
            this.entity = entity;
            this.type = entity instanceof Player ? PermissionContext.Type.PLAYER : PermissionContext.Type.ENTITY;
            this.server = entity.level() != null ? entity.level().getServer() : null;
            this.keys = entity instanceof ServerPlayer ? COMMAND_ENTITY_KEYS : server != null ? SERVER_ENTITY_KEYS : ENTITY_KEYS;
        }

        @Override
        public UUID uuid() {
            return entity.getUUID();
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T get(PermissionContext.Key<T> key) {
            Object v;
            if (key == NAME) {
                v = entity.getPlainTextName();
            } else if (key == POSITION) {
                v = entity.position();
            } else if (key == BLOCK_POSITION) {
                v = entity.blockPosition();
            } else if (key == LEVEL) {
                v = entity.level();
            } else if (key == ENTITY) {
                v = entity;
            } else if (key == COMMAND_SOURCE_STACK) {
                v = entity instanceof ServerPlayer sp ? sp.createCommandSourceStack() : null;
            } else if (key == SERVER) {
                v = server;
            } else {
                v = null;
            }
            return (T) v;
        }

        @Override
        public PermissionLevel permissionLevel() {
            return entity instanceof Player p ? levelOf(p.permissions()) : PermissionLevel.ALL;
        }

        @Override
        public Set<PermissionContext.Key<?>> keys() {
            return keys;
        }

        @Override
        public PermissionContext.Type type() {
            return type;
        }
    }
}
