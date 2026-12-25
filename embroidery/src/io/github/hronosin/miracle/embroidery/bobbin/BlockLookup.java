package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.fabricmc.fabric.api.lookup.v1.custom.ApiLookupMap;
import net.fabricmc.fabric.api.lookup.v1.custom.ApiProviderMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/** Fabric API's block lookups: a provider per block, then the fallbacks. */
public final class BlockLookup<A, C> implements BlockApiLookup<A, C> {

    private static final Logger LOGGER = LoggerFactory.getLogger("fabric-api-lookup-api-v1/block");
    private static final ApiLookupMap<BlockApiLookup<?, ?>> LOOKUPS = ApiLookupMap.create(BlockLookup::new);
    private static volatile Field validBlocks;

    private final Identifier id;
    private final Class<A> apiClass;
    private final Class<C> contextClass;
    private final ApiProviderMap<Block, BlockApiProvider<A, C>> providers = ApiProviderMap.create();
    private final List<BlockApiProvider<A, C>> fallbacks = new CopyOnWriteArrayList<>();

    @SuppressWarnings("unchecked")
    private BlockLookup(Identifier id, Class<?> apiClass, Class<?> contextClass) {
        this.id = id;
        this.apiClass = (Class<A>) apiClass;
        this.contextClass = (Class<C>) contextClass;
    }

    @SuppressWarnings("unchecked")
    public static <A, C> BlockApiLookup<A, C> get(Identifier id, Class<A> apiClass, Class<C> contextClass) {
        return (BlockApiLookup<A, C>) LOOKUPS.getLookup(id, apiClass, contextClass);
    }

    @Override
    public A find(Level level, BlockPos pos, BlockState state, BlockEntity blockEntity, C context) {
        Objects.requireNonNull(level, "Level may not be null.");
        Objects.requireNonNull(pos, "BlockPos may not be null.");
        if (blockEntity == null) {
            if (state == null) {
                state = level.getBlockState(pos);
            }
            if (state.hasBlockEntity()) {
                blockEntity = level.getBlockEntity(pos);
            }
        } else if (state == null) {
            state = blockEntity.getBlockState();
        }
        BlockApiProvider<A, C> provider = getProvider(state.getBlock());
        if (provider != null) {
            A found = provider.find(level, pos, state, blockEntity, context);
            if (found != null) {
                return found;
            }
        }
        for (BlockApiProvider<A, C> fallback : fallbacks) {
            A found = fallback.find(level, pos, state, blockEntity, context);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void registerSelf(BlockEntityType<?>... blockEntityTypes) {
        for (BlockEntityType<?> type : blockEntityTypes) {
            Block support = Objects.requireNonNull(blocksOf(type).iterator().next(), "Could not get a support block for block entity type.");
            BlockEntity made = Objects.requireNonNull(type.create(BlockPos.ZERO, support.defaultBlockState()),
                    "Instantiated block entity may not be null.");
            if (!apiClass.isAssignableFrom(made.getClass())) {
                throw new IllegalArgumentException(String.format("Failed to register self-implementing block entities."
                                + " API class %s is not assignable from block entity class %s.",
                        apiClass.getCanonicalName(), made.getClass().getCanonicalName()));
            }
        }
        registerForBlockEntities((blockEntity, context) -> (A) blockEntity, blockEntityTypes);
    }

    @Override
    public void registerForBlocks(BlockApiProvider<A, C> provider, Block... blocks) {
        Objects.requireNonNull(provider, "BlockApiProvider may not be null.");
        if (blocks.length == 0) {
            throw new IllegalArgumentException("Must register at least one Block instance with a BlockApiProvider.");
        }
        for (Block block : blocks) {
            Objects.requireNonNull(block, "Encountered null block while registering a block API provider mapping.");
            if (providers.putIfAbsent(block, provider) != null) {
                LOGGER.warn("Encountered duplicate API provider registration for block: " + BuiltInRegistries.BLOCK.getKey(block));
            }
        }
    }

    @Override
    public void registerForBlockEntities(BlockEntityApiProvider<A, C> provider, BlockEntityType<?>... blockEntityTypes) {
        Objects.requireNonNull(provider, "BlockEntityApiProvider may not be null.");
        if (blockEntityTypes.length == 0) {
            throw new IllegalArgumentException("Must register at least one BlockEntityType instance with a BlockEntityApiProvider.");
        }
        for (BlockEntityType<?> type : blockEntityTypes) {
            Objects.requireNonNull(type, "Encountered null block entity type while registering a block entity API provider mapping.");
            BlockApiProvider<A, C> forType = (level, pos, state, blockEntity, context) ->
                    blockEntity == null || blockEntity.getType() != type ? null : provider.find(blockEntity, context);
            registerForBlocks(forType, blocksOf(type).toArray(new Block[0]));
        }
    }

    @Override
    public void registerFallback(BlockApiProvider<A, C> fallbackProvider) {
        Objects.requireNonNull(fallbackProvider, "BlockApiProvider may not be null.");
        fallbacks.add(fallbackProvider);
    }

    @Override
    public Identifier getId() {
        return id;
    }

    @Override
    public Class<A> apiClass() {
        return apiClass;
    }

    @Override
    public Class<C> contextClass() {
        return contextClass;
    }

    @Override
    public BlockApiProvider<A, C> getProvider(Block block) {
        return providers.get(block);
    }

    public List<BlockApiProvider<A, C>> getFallbackProviders() {
        return fallbacks;
    }

    /** The blocks a block entity type may stand on (the game keeps them to itself). */
    @SuppressWarnings("unchecked")
    static Set<Block> blocksOf(BlockEntityType<?> type) {
        try {
            Field f = validBlocks;
            if (f == null) {
                f = BlockEntityType.class.getDeclaredField("validBlocks");
                f.setAccessible(true);
                validBlocks = f;
            }
            return (Set<Block>) f.get(type);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Embroidery: a block entity type's blocks can't be read", e);
        }
    }
}
