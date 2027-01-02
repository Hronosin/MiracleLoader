package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.WorldGenContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.concurrent.CompletableFuture;

/**
 * The edges of the game's life that Fabric API's lifecycle events hang from, as Fabric's mixins
 * see them: what an entity was made for and whether it came from disk ({@code EntityLoadData}),
 * the registries a server's tags were bound with, and the events' own arguments made from what
 * the game's methods have at hand.
 */
public final class Selvage {

    /** Per entity: why it was made, as {@code EntityType.create} was asked; whether it came with its chunk. */
    private record Load(EntitySpawnReason reason, boolean fromDisk) {
    }

    // by identity: an entity's hashCode is its id, which it hasn't been given yet as it's made
    private static final Weak<Entity, Load> LOADS = new Weak<>();
    private static final Weak<Object, RegistryAccess> TAG_REGISTRIES = new Weak<>();

    /** A map that holds its keys weakly and tells them apart by identity, as Fabric's fields on the objects would. */
    static final class Weak<K, V> {
        private final ReferenceQueue<K> gone = new ReferenceQueue<>();
        private final Map<Key<K>, V> map = new HashMap<>();

        private static final class Key<K> extends WeakReference<K> {
            private final int hash;

            Key(K k, ReferenceQueue<K> q) {
                super(k, q);
                hash = System.identityHashCode(k);
            }

            @Override
            public int hashCode() {
                return hash;
            }

            @Override
            public boolean equals(Object o) {
                return o == this || o instanceof Key<?> other && other.hash == hash && other.get() != null && other.get() == get();
            }
        }

        synchronized V get(Object k) {
            expunge();
            return k == null ? null : map.get(probe(k));
        }

        synchronized void put(K k, V v) {
            expunge();
            map.put(new Key<>(k, gone), v);
        }

        synchronized V merge(K k, V v, java.util.function.BinaryOperator<V> f) {
            V old = get(k);
            V now = old == null ? v : f.apply(old, v);
            put(k, now);
            return now;
        }

        synchronized V remove(Object k) {
            expunge();
            return k == null ? null : map.remove(probe(k));
        }

        synchronized int size() {
            expunge();
            return map.size();
        }

        @SuppressWarnings("unchecked")
        private Key<K> probe(Object k) {
            return new Key<>((K) k, null);
        }

        private void expunge() {
            for (Object r; (r = gone.poll()) != null; ) {
                map.remove(r);
            }
        }
    }

    /** {@code tickServer} reached {@code tickChildren} this time round (a server paused while empty doesn't). */
    static volatile boolean serverTicking;

    private Selvage() {
    }

    // ---- EntityLoadData

    public static EntitySpawnReason spawnReason(Object entity) {
        Load l = LOADS.get(entity);
        return l == null ? null : l.reason();
    }

    public static boolean isLoadedFromDisk(Object entity) {
        Load l = LOADS.get(entity);
        return l != null && l.fromDisk();
    }

    static void made(Object entity, EntitySpawnReason reason) {
        if (entity instanceof Entity e) {
            LOADS.merge(e, new Load(reason, false), (old, now) -> new Load(reason, old.fromDisk()));
        }
    }

    static void adding(Object entity, boolean fromDisk) {
        if (entity instanceof Entity e) {
            LOADS.merge(e, new Load(null, fromDisk), (old, now) -> new Load(old.reason(), fromDisk));
        }
    }

    /** {@code PersistentEntitySectionManager.addEntity}: false keeps the entity out. */
    static boolean allowLoad(Object entity, boolean fromDisk) {
        Entity e = (Entity) entity;
        return ServerEntityEvents.ALLOW_LOAD.invoker().onAllowLoad(e, (ServerLevel) e.level(), spawnReason(e), fromDisk);
    }

    // ---- server lifecycle

    static void startReload(Object server) {
        MinecraftServer s = (MinecraftServer) server;
        ServerLifecycleEvents.START_DATA_PACK_RELOAD.invoker().startDataPackReload(s, manager(s));
    }

    /** The reload's future, ending with {@code END_DATA_PACK_RELOAD} on the server's thread, as Fabric's does. */
    static CompletableFuture<Void> endReload(Object server, Object future) {
        MinecraftServer s = (MinecraftServer) server;
        @SuppressWarnings("unchecked")
        CompletableFuture<Void> f = (CompletableFuture<Void>) future;
        return f.handleAsync((v, t) -> {
            ServerLifecycleEvents.END_DATA_PACK_RELOAD.invoker().endDataPackReload(s, manager(s), t == null);
            return null;
        }, s);
    }

    private static CloseableResourceManager manager(MinecraftServer s) {
        return (CloseableResourceManager) s.getResourceManager();
    }

    static void beforeSave(Object server, Object flush, Object force) {
        ServerLifecycleEvents.BEFORE_SAVE.invoker().onBeforeSave((MinecraftServer) server, (Boolean) flush, (Boolean) force);
    }

    static void afterSave(Object server, Object flush, Object force) {
        ServerLifecycleEvents.AFTER_SAVE.invoker().onAfterSave((MinecraftServer) server, (Boolean) flush, (Boolean) force);
    }

    static void synced(Object player, boolean joined) {
        ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.invoker().onSyncDataPackContents((ServerPlayer) player, joined);
    }

    /** {@code PlayerList.reloadResources}: every player is sent the new contents. */
    static void syncedAll(Object playerList) {
        for (ServerPlayer p : List.copyOf(((net.minecraft.server.players.PlayerList) playerList).getPlayers())) {
            synced(p, false);
        }
    }

    // ---- tags

    /** {@code ReloadableServerResources}' constructor: the registries its tags will be bound in. */
    static void resources(Object resources, Object loadResult) {
        TAG_REGISTRIES.put(resources, ((ReloadableServerRegistries.LoadResult) loadResult).layers().compositeAccess());
    }

    static void serverTags(Object resources) {
        CommonLifecycleEvents.TAGS_LOADED.invoker().onTagsLoaded(TAG_REGISTRIES.get(resources), false);
    }

    static void clientTags(Object registries) {
        CommonLifecycleEvents.TAGS_LOADED.invoker().onTagsLoaded((RegistryAccess) registries, true);
    }

    // ---- players

    static void joined(Object player) {
        ServerPlayerEvents.JOIN.invoker().onJoin((ServerPlayer) player);
    }

    static void leaving(Object player) {
        ServerPlayerEvents.LEAVE.invoker().onLeave((ServerPlayer) player);
    }

    static void respawned(Object oldPlayer, Object newPlayer, Object alive) {
        ServerPlayerEvents.AFTER_RESPAWN.invoker().afterRespawn((ServerPlayer) oldPlayer, (ServerPlayer) newPlayer, (Boolean) alive);
    }

    /**
     * The second {@code isDeadOrDying()} of {@code hurtServer}: an entity dies only if every
     * listener lets it (a player's own listeners among them: ServerPlayerEvents listens here).
     */
    static boolean dying(Object self, boolean dying, Object source, Object damage) {
        if (dying && self instanceof LivingEntity e) {
            return ServerLivingEntityEvents.ALLOW_DEATH.invoker().allowDeath(e, (DamageSource) source, (Float) damage);
        }
        return dying;
    }

    // ---- equipment

    static void equipment(Object entity, Object slot, Object previous, Object current) {
        ServerEntityEvents.EQUIPMENT_CHANGE.invoker().onChange((LivingEntity) entity, (EquipmentSlot) slot,
                (ItemStack) previous, (ItemStack) current);
    }

    // ---- client entities

    static void clientLoad(Object entity) {
        Entity e = (Entity) entity;
        ClientEntityEvents.ENTITY_LOAD.invoker().onLoad(e, (ClientLevel) e.level());
    }

    static void clientUnload(Object entity) {
        Entity e = (Entity) entity;
        ClientEntityEvents.ENTITY_UNLOAD.invoker().onUnload(e, (ClientLevel) e.level());
    }

    // ---- client chunks

    static void chunkLoaded(Object chunk) {
        LevelChunk c = (LevelChunk) chunk;
        ClientChunkEvents.CHUNK_LOAD.invoker().onChunkLoad((ClientLevel) c.getLevel(), c);
    }

    /** A chunk let go of; none (an empty slot replaced) says nothing. */
    static void chunkUnloaded(Object chunk) {
        if (chunk instanceof LevelChunk c) {
            ClientChunkEvents.CHUNK_UNLOAD.invoker().onChunkUnload((ClientLevel) c.getLevel(), c);
        }
    }

    /**
     * The client's level is going (a new one made, or none): each of its entities unloads, then the
     * block entities of its loaded chunks, as Fabric's {@code ClientPacketListener} mixin has them.
     */
    static void levelGoing(Object listener) {
        ClientLevel level = ((ClientPacketListener) listener).getLevel();
        if (level == null) {
            return;
        }
        List<Entity> all = new ArrayList<>();
        level.entitiesForRendering().forEach(all::add);
        for (Entity e : all) {
            ClientEntityEvents.ENTITY_UNLOAD.invoker().onUnload(e, level);
        }
        Client.levelGoing(level);
    }

    // ---- levels, chunks and block entities (since 0.12)

    /** Per level, the chunks loaded in it, in the order they came: Fabric's {@code LoadedChunksCache}. */
    private static final Weak<Level, java.util.Set<LevelChunk>> LOADED = new Weak<>();

    /** Per chunk holder, the status its chunk was last said to have: Fabric's {@code FullChunkStatusEventTracker}. */
    private static final Weak<Object, FullChunkStatus> SAID = new Weak<>();

    private static final FullChunkStatus[] STATUSES = FullChunkStatus.values();

    /** {@code createLevels} put a level in the server's list: it's made. */
    static void levelMade(Object level) {
        ServerLevel l = (ServerLevel) level;
        ServerLevelEvents.LOAD.invoker().onLevelLoad(l.getServer(), l);
    }

    /** {@code stopServer} is about to close a level. */
    static void levelClosing(Object server, Object level) {
        ServerLevelEvents.UNLOAD.invoker().onLevelUnload((MinecraftServer) server, (ServerLevel) level);
    }

    /**
     * Fabric's own first listener of a level's unloading, for the stand-in: the block entities of
     * its loaded chunks unload, then its entities.
     */
    public static void levelEmptied(MinecraftServer server, ServerLevel level) {
        for (LevelChunk chunk : loaded(level)) {
            for (BlockEntity be : List.copyOf(chunk.getBlockEntities().values())) {
                ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.invoker().onUnload(be, level);
            }
        }
        List<Entity> all = new ArrayList<>();
        level.getAllEntities().forEach(all::add);
        for (Entity e : all) {
            ServerEntityEvents.ENTITY_UNLOAD.invoker().onUnload(e, level);
        }
    }

    /** Fabric's own listener of chunks loading, for the stand-ins: the level's loaded chunks. */
    public static void markLoaded(Level level, LevelChunk chunk) {
        java.util.Set<LevelChunk> set = LOADED.merge(level, new java.util.LinkedHashSet<>(), (a, b) -> a);
        synchronized (set) {
            set.add(chunk);
        }
    }

    /** ...and of their unloading. */
    public static void markUnloaded(Level level, LevelChunk chunk) {
        java.util.Set<LevelChunk> set = LOADED.get(level);
        if (set != null) {
            synchronized (set) {
                set.remove(chunk);
            }
        }
    }

    /** Fabric's own listener of a chunk's unloading: its block entities unload with it. */
    public static void blockEntitiesGo(Level level, LevelChunk chunk) {
        for (BlockEntity be : List.copyOf(chunk.getBlockEntities().values())) {
            blockEntityGone(level, be);
        }
    }

    /** A level's loaded chunks, as they are now. */
    static List<LevelChunk> loaded(Level level) {
        java.util.Set<LevelChunk> set = LOADED.get(level);
        if (set == null) {
            return List.of();
        }
        synchronized (set) {
            return List.copyOf(set);
        }
    }

    /**
     * The full chunk step's lambda in {@code ChunkStatusTasks} returned: the chunk is whole. New
     * unless it was already a level chunk (wrapped), then made; then its status, step by step, up to
     * where its holder already is ({@code statuses}: only when a mod listens for them).
     */
    static void chunkWhole(Object from, Object context, Object holder, Object made, boolean statuses) {
        LevelChunk chunk = (LevelChunk) made;
        ServerLevel level = ((WorldGenContext) context).level();
        boolean generated = !(from instanceof ImposterProtoChunk);
        ServerChunkEvents.CHUNK_LOAD.invoker().onChunkLoad(level, chunk, generated);
        if (generated) {
            ServerChunkEvents.CHUNK_GENERATE.invoker().onChunkGenerate(level, chunk);
        }
        if (statuses) {
            net.minecraft.server.level.GenerationChunkHolder h = (net.minecraft.server.level.GenerationChunkHolder) holder;
            for (int i = said(h).ordinal(); i < h.getFullStatus().ordinal(); i++) {
                step(h, level, chunk, STATUSES[i], STATUSES[i + 1]);
            }
        }
    }

    /** {@code ChunkMap} is about to save a chunk it lets go of. */
    static void chunkLetGo(Object chunk) {
        if (chunk instanceof LevelChunk c) {
            ServerChunkEvents.CHUNK_UNLOAD.invoker().onChunkUnload((ServerLevel) c.getLevel(), c);
        }
    }

    /**
     * {@code ChunkHolder.updateFutures} scheduled a promotion ({@code to}: the {@code n}th of full,
     * block ticking, entity ticking): said, if the chunk was last said one step below. The first
     * only for a chunk already whole; the others follow from it.
     */
    static void promoted(Object holder, int to) {
        ChunkHolder h = (ChunkHolder) holder;
        if (said(h) != STATUSES[to - 1]) {
            return;
        }
        ChunkAccess c = h.getChunkIfPresentUnchecked(ChunkStatus.FULL);
        if (c instanceof LevelChunk chunk) {
            step(h, (ServerLevel) chunk.getLevel(), chunk, STATUSES[to - 1], STATUSES[to]);
        }
    }

    /** {@code updateFutures} demotes a chunk from {@code from} to {@code to}: said step by step down, as far as it was said up. */
    static void demoted(Object holder, Object from, Object to) {
        ChunkHolder h = (ChunkHolder) holder;
        for (int i = ((FullChunkStatus) from).ordinal(); i > ((FullChunkStatus) to).ordinal(); i--) {
            if (said(h).isOrAfter(STATUSES[i])) {
                LevelChunk chunk = (LevelChunk) h.getChunkIfPresentUnchecked(ChunkStatus.FULL);
                step(h, (ServerLevel) chunk.getLevel(), chunk, STATUSES[i], STATUSES[i - 1]);
            }
        }
    }

    private static FullChunkStatus said(Object holder) {
        FullChunkStatus s = SAID.get(holder);
        return s == null ? FullChunkStatus.INACCESSIBLE : s;
    }

    private static void step(Object holder, ServerLevel level, LevelChunk chunk, FullChunkStatus from, FullChunkStatus to) {
        ServerChunkEvents.FULL_CHUNK_STATUS_CHANGE.invoker().onFullChunkStatusChange(level, chunk, from, to);
        if (to == FullChunkStatus.INACCESSIBLE) {
            SAID.remove(holder);
        } else {
            SAID.put(holder, to);
        }
    }

    /** {@code LevelChunk.setBlockEntity} put one in: if it isn't the one that was there, it loads. */
    static void blockEntitySet(Object chunk, Object be, Object was) {
        if (be != null && be != was) {
            Level level = ((LevelChunk) chunk).getLevel();
            if (level instanceof ServerLevel s) {
                ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.invoker().onLoad((BlockEntity) be, s);
            } else if (level.isClientSide()) {
                Client.loaded(level, be);
            }
        }
    }

    /** A block entity leaves its chunk: replaced, removed, found removed, or unloaded with it. */
    static void blockEntityGone(Object level, Object be) {
        if (be instanceof BlockEntity b) {
            if (level instanceof ServerLevel s) {
                ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.invoker().onUnload(b, s);
            } else if (level instanceof Level l && l.isClientSide()) {
                Client.gone(level, b);
            }
        }
    }

    /** What touches the client's classes, loaded only on a client (a dedicated server has none to check this against). */
    private static final class Client {
        static void loaded(Object level, Object be) {
            if (level instanceof ClientLevel c) {
                ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.invoker().onLoad((BlockEntity) be, c);
            }
        }

        /** The block entities of a client level's loaded chunks, as it goes. */
        static void levelGoing(ClientLevel level) {
            for (LevelChunk chunk : Selvage.loaded(level)) {
                for (BlockEntity be : List.copyOf(chunk.getBlockEntities().values())) {
                    ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.invoker().onUnload(be, level);
                }
            }
        }

        static void gone(Object level, BlockEntity be) {
            if (level instanceof ClientLevel c) {
                ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.invoker().onUnload(be, c);
            }
        }
    }

    /** {@code Minecraft.updateLevelInEngines} is done with a new level. */
    static void levelChanged(Object level) {
        if (level != null) {
            ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.invoker().afterLevelChange(Minecraft.getInstance(), (ClientLevel) level);
        }
    }
}
