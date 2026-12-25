package net.fabricmc.fabric.api.lookup.v1.block;

import io.github.hronosin.miracle.embroidery.bobbin.BlockLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.BiFunction;

/**
 * Miracle Embroidery's stand-in for Fabric API's: an API of type {@code A} found in the world at a
 * block, given a context {@code C} (a side, often): first the provider of the block, then the
 * fallbacks, in the order they came.
 */
public interface BlockApiLookup<A, C> {

    /** The lookup of {@code lookupId}, the same object each time it's asked with the same classes. */
    static <A, C> BlockApiLookup<A, C> get(Identifier lookupId, Class<A> apiClass, Class<C> contextClass) {
        return BlockLookup.get(lookupId, apiClass, contextClass);
    }

    default A find(Level level, BlockPos pos, C context) {
        return find(level, pos, null, null, context);
    }

    /** The API at {@code pos}, or null; the state and block entity, if known, spare their lookups. */
    A find(Level level, BlockPos pos, BlockState state, BlockEntity blockEntity, C context);

    /** The block entities of these types are the API themselves. */
    void registerSelf(BlockEntityType<?>... blockEntityTypes);

    void registerForBlocks(BlockApiProvider<A, C> provider, Block... blocks);

    @SuppressWarnings("unchecked")
    default <T extends BlockEntity> void registerForBlockEntity(BiFunction<? super T, C, A> provider, BlockEntityType<T> blockEntityType) {
        registerForBlockEntities((blockEntity, context) -> provider.apply((T) blockEntity, context), blockEntityType);
    }

    void registerForBlockEntities(BlockEntityApiProvider<A, C> provider, BlockEntityType<?>... blockEntityTypes);

    /** Asked, in the order registered, of any block whose provider found nothing (or that has none). */
    void registerFallback(BlockApiProvider<A, C> fallbackProvider);

    Identifier getId();

    Class<A> apiClass();

    Class<C> contextClass();

    /** The provider registered for {@code block}, or null; fallbacks aren't. */
    BlockApiProvider<A, C> getProvider(Block block);

    @FunctionalInterface
    interface BlockApiProvider<A, C> {
        A find(Level level, BlockPos pos, BlockState state, BlockEntity blockEntity, C context);
    }

    @FunctionalInterface
    interface BlockEntityApiProvider<A, C> {
        A find(BlockEntity blockEntity, C context);
    }
}
