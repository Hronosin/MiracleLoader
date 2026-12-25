package net.fabricmc.fabric.api.lookup.v1.block;

import io.github.hronosin.miracle.embroidery.bobbin.BlockCache;
import io.github.hronosin.miracle.embroidery.bobbin.BlockLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a lookup asked again and again at one place of a
 * server level, keeping the block entity and the provider until the block or its entity changes.
 */
public interface BlockApiCache<A, C> {

    default A find(C context) {
        return find(null, context);
    }

    A find(BlockState state, C context);

    BlockEntity getBlockEntity();

    BlockApiLookup<A, C> getLookup();

    ServerLevel getLevel();

    BlockPos getPos();

    static <A, C> BlockApiCache<A, C> create(BlockApiLookup<A, C> lookup, ServerLevel level, BlockPos pos) {
        Objects.requireNonNull(pos, "BlockPos may not be null.");
        Objects.requireNonNull(level, "ServerLevel may not be null.");
        if (!(lookup instanceof BlockLookup<A, C> ours)) {
            throw new IllegalArgumentException("Cannot cache foreign implementation of BlockApiLookup. "
                    + "Use `BlockApiLookup#get(Identifier, Class<A>, Class<C>);` to get instances.");
        }
        return new BlockCache<>(ours, level, pos);
    }
}
