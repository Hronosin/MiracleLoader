package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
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
import net.minecraft.world.level.chunk.LevelChunk;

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

    /** The second {@code isDeadOrDying()} of {@code hurtServer}: a player dies only if every listener lets them. */
    static boolean dying(Object self, boolean dying, Object source, Object damage) {
        if (dying && self instanceof ServerPlayer p) {
            return ServerPlayerEvents.ALLOW_DEATH.invoker().allowDeath(p, (DamageSource) source, (Float) damage);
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

    /** The client's level is going (a new one made, or none): each of its entities unloads. */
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
    }
}
