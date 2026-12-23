package net.fabricmc.fabric.api.registry;

import io.github.hronosin.miracle.embroidery.Sampler;
import net.fabricmc.fabric.api.util.Block2ObjectMap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * Miracle Embroidery's stand-in for Fabric API's: how readily fire spreads to a block and burns it
 * away. Written into MiracleToolChain's {@code Sacraments} in the calling mod's name, so mods merge
 * there by id with every other mod's word, Fabric's or not. Every fire block reads one book: the
 * game's fire is the only one that asks.
 */
public interface FlammableBlockRegistry extends Block2ObjectMap<FlammableBlockRegistry.Entry> {

    /** The book the game's fire reads. */
    static FlammableBlockRegistry getDefaultInstance() {
        return Sampler.flammable();
    }

    /** The book {@code fireBlock} reads: the same one, for any fire block. */
    static FlammableBlockRegistry getInstance(Block fireBlock) {
        return Sampler.flammable(fireBlock);
    }

    /** {@code block}: fire spreads to it with odds {@code igniteOdds} and burns it with {@code burnOdds} (planks: 5, 20). */
    default void add(Block block, int igniteOdds, int burnOdds) {
        add(block, new Entry(igniteOdds, burnOdds));
    }

    /** Every block of {@code tag}, as the data says at the time: {@link #add(Block, int, int)}. */
    default void add(TagKey<Block> tag, int igniteOdds, int burnOdds) {
        add(tag, new Entry(igniteOdds, burnOdds));
    }

    /** A block's two odds, as fire reads them. */
    final class Entry {
        private final int igniteOdds;
        private final int burnOdds;

        public Entry(int igniteOdds, int burnOdds) {
            this.igniteOdds = igniteOdds;
            this.burnOdds = burnOdds;
        }

        public int getIgniteOdds() {
            return igniteOdds;
        }

        public int getBurnOdds() {
            return burnOdds;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Entry e && e.igniteOdds == igniteOdds && e.burnOdds == burnOdds;
        }

        @Override
        public int hashCode() {
            return 31 * igniteOdds + burnOdds;
        }
    }
}
