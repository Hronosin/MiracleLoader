package net.fabricmc.fabric.api.networking.v1;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Which players a server would send something to: all, one level's, those who see a place or an entity, those near. */
public final class PlayerLookup {

    private PlayerLookup() {
    }

    public static Collection<ServerPlayer> all(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        return List.copyOf(server.getPlayerList().getPlayers());
    }

    public static Collection<ServerPlayer> level(ServerLevel level) {
        Objects.requireNonNull(level, "level");
        return List.copyOf(level.players());
    }

    /** The players the chunk is sent to. */
    public static Collection<ServerPlayer> tracking(ServerLevel level, ChunkPos pos) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(pos, "pos");
        return List.copyOf(level.getChunkSource().chunkMap.getPlayers(pos, false));
    }

    public static Collection<ServerPlayer> tracking(ServerLevel level, BlockPos pos) {
        Objects.requireNonNull(pos, "pos");
        return tracking(level, ChunkPos.containing(pos));
    }

    public static Collection<ServerPlayer> tracking(BlockEntity blockEntity) {
        Objects.requireNonNull(blockEntity, "block entity");
        if (!(blockEntity.getLevel() instanceof ServerLevel level)) {
            throw new IllegalArgumentException("Only supported on server worlds!");
        }
        return tracking(level, blockEntity.getBlockPos());
    }

    /** The players who see the entity, as the server's entity tracker has them (not the entity itself). */
    @SuppressWarnings("unchecked")
    public static Collection<ServerPlayer> tracking(Entity entity) {
        Objects.requireNonNull(entity, "entity");
        if (!(entity.level() instanceof ServerLevel level)) {
            throw new IllegalArgumentException("Only supported on server worlds!");
        }
        Object tracked = ((Int2ObjectMap<?>) Tracker.ENTITY_MAP.get(level.getChunkSource().chunkMap)).get(entity.getId());
        if (tracked == null) {
            return List.of();
        }
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayerConnection c : (Set<ServerPlayerConnection>) Tracker.SEEN_BY.get(tracked)) {
            out.add(c.getPlayer());
        }
        return out;
    }

    public static Collection<ServerPlayer> around(ServerLevel level, Vec3 pos, double radius) {
        double r2 = radius * radius;
        return level(level).stream().filter(p -> p.distanceToSqr(pos) <= r2).toList();
    }

    public static Collection<ServerPlayer> around(ServerLevel level, Vec3i pos, double radius) {
        double r2 = radius * radius;
        return level(level).stream().filter(p -> p.distanceToSqr(pos.getX(), pos.getY(), pos.getZ()) <= r2).toList();
    }

    /** The entity tracker's insides, reached once. */
    private static final class Tracker {
        static final VarHandle ENTITY_MAP;
        static final VarHandle SEEN_BY;

        static {
            try {
                MethodHandles.Lookup l = MethodHandles.privateLookupIn(ChunkMap.class, MethodHandles.lookup());
                ENTITY_MAP = l.findVarHandle(ChunkMap.class, "entityMap", Int2ObjectMap.class);
                Class<?> tracked = Class.forName(ChunkMap.class.getName() + "$TrackedEntity");
                SEEN_BY = MethodHandles.privateLookupIn(tracked, MethodHandles.lookup()).findVarHandle(tracked, "seenBy", Set.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }
}
