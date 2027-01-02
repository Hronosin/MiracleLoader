package net.fabricmc.fabric.api.biome.v1;

import io.github.hronosin.miracle.embroidery.Quilts;
import net.minecraft.resources.Identifier;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a named biome modification, its parts added per
 * phase, each applied to every biome its selector picks when a server's biomes are loaded.
 */
public class BiomeModification {
    private final Identifier id;

    BiomeModification(Identifier id) {
        this.id = id;
    }

    public BiomeModification add(ModificationPhase phase, Predicate<BiomeSelectionContext> selector, Consumer<BiomeModificationContext> modifier) {
        Quilts.add(id, phase, selector, modifier);
        return this;
    }

    public BiomeModification add(ModificationPhase phase, Predicate<BiomeSelectionContext> selector,
                                 BiConsumer<BiomeSelectionContext, BiomeModificationContext> modifier) {
        Quilts.add(id, phase, selector, modifier);
        return this;
    }
}
