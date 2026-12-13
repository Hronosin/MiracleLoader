package net.fabricmc.fabric.api.blockgetter.v2;

import io.github.hronosin.miracle.embroidery.Getters;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

/**
 * Fabric API's face of what blocks are read from ({@code BlockGetter}, which Embroidery makes
 * extend it): a block entity's render data, and the biome, where there's a level to ask (a level,
 * or the region a chunk section is drawn from).
 */
public interface FabricBlockGetter {
    default Object getBlockEntityRenderData(BlockPos pos) {
        return Getters.renderData(this, pos);
    }

    default boolean hasBiomes() {
        return Getters.hasBiomes(this);
    }

    /** The biome there; only where {@link #hasBiomes()}. */
    default Holder<Biome> getBiomeFabric(BlockPos pos) {
        return Getters.biome(this, pos);
    }
}
