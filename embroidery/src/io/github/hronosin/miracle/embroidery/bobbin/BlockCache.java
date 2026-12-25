package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Fabric API's block lookup cache: the block entity kept until a block entity comes to or leaves
 * its place (the lifecycle events, as Fabric listens), the provider until the block's state changes.
 * The caches of a level are kept by place, weakly, as Fabric keeps them in the level itself.
 */
public final class BlockCache<A, C> implements BlockApiCache<A, C> {

    /** One level's caches, by place: dead ones swept as they're met, and all of them now and then. */
    private static final class Shelf {
        final Map<BlockPos, List<WeakReference<BlockCache<?, ?>>>> byPos = new HashMap<>();
        int sinceSweep;
    }

    private static final Map<ServerLevel, Shelf> SHELVES = Collections.synchronizedMap(new WeakHashMap<>());

    static {
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((blockEntity, level) -> invalidate(level, blockEntity.getBlockPos()));
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((blockEntity, level) -> invalidate(level, blockEntity.getBlockPos()));
    }

    private final BlockLookup<A, C> lookup;
    private final ServerLevel level;
    private final BlockPos pos;
    private boolean blockEntityKnown;
    private BlockEntity blockEntity;
    private BlockState lastState;
    private BlockApiLookup.BlockApiProvider<A, C> provider;

    public BlockCache(BlockLookup<A, C> lookup, ServerLevel level, BlockPos pos) {
        keep(level, pos, this);
        this.lookup = lookup;
        this.level = level;
        this.pos = pos.immutable();
    }

    private static void keep(ServerLevel level, BlockPos pos, BlockCache<?, ?> cache) {
        Shelf shelf = SHELVES.computeIfAbsent(level, l -> new Shelf());
        synchronized (shelf) {
            List<WeakReference<BlockCache<?, ?>>> here = shelf.byPos.computeIfAbsent(pos.immutable(), p -> new ArrayList<>());
            here.removeIf(r -> r.get() == null);
            here.add(new WeakReference<>(cache));
            shelf.sinceSweep++;
        }
    }

    /** Every cache at {@code pos} of {@code level} forgets what it knew. */
    public static void invalidate(ServerLevel level, BlockPos pos) {
        Shelf shelf = SHELVES.get(level);
        if (shelf == null) {
            return;
        }
        synchronized (shelf) {
            List<WeakReference<BlockCache<?, ?>>> here = shelf.byPos.get(pos);
            if (here != null) {
                here.removeIf(r -> r.get() == null);
                if (here.isEmpty()) {
                    shelf.byPos.remove(pos);
                } else {
                    for (WeakReference<BlockCache<?, ?>> r : here) {
                        BlockCache<?, ?> cache = r.get();
                        if (cache != null) {
                            cache.invalidate();
                        }
                    }
                }
            }
            shelf.sinceSweep++;
            if (shelf.sinceSweep > 2 * shelf.byPos.size()) {
                shelf.byPos.entrySet().removeIf(e -> {
                    e.getValue().removeIf(r -> r.get() == null);
                    return e.getValue().isEmpty();
                });
                shelf.sinceSweep = 0;
            }
        }
    }

    public void invalidate() {
        blockEntityKnown = false;
        blockEntity = null;
        lastState = null;
        provider = null;
    }

    @Override
    public A find(BlockState state, C context) {
        getBlockEntity();
        if (state == null) {
            state = blockEntity != null ? blockEntity.getBlockState() : level.getBlockState(pos);
        }
        if (state != lastState) {
            provider = lookup.getProvider(state.getBlock());
            lastState = state;
        }
        if (provider != null) {
            A found = provider.find(level, pos, state, blockEntity, context);
            if (found != null) {
                return found;
            }
        }
        for (BlockApiLookup.BlockApiProvider<A, C> fallback : lookup.getFallbackProviders()) {
            A found = fallback.find(level, pos, state, blockEntity, context);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @Override
    public BlockEntity getBlockEntity() {
        if (!blockEntityKnown) {
            blockEntity = level.getBlockEntity(pos);
            blockEntityKnown = true;
        }
        return blockEntity;
    }

    @Override
    public BlockLookup<A, C> getLookup() {
        return lookup;
    }

    @Override
    public ServerLevel getLevel() {
        return level;
    }

    @Override
    public BlockPos getPos() {
        return pos;
    }
}
