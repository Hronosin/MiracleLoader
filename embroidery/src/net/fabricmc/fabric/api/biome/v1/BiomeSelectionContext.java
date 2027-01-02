package net.fabricmc.fabric.api.biome.v1;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.Optional;

/** Miracle Embroidery's stand-in for Fabric API's: a biome, as a modification's selector sees it. */
public interface BiomeSelectionContext {
    ResourceKey<Biome> getBiomeKey();

    Biome getBiome();

    Holder<Biome> getBiomeHolder();

    RegistryAccess getRegistryAccess();

    /** Whether any placed feature of the biome places {@code key}. */
    default boolean hasFeature(ResourceKey<Feature> key) {
        for (HolderSet<PlacedFeature> step : getBiome().getGenerationSettings().features()) {
            for (Holder<PlacedFeature> placed : step) {
                if (placed.value().getFeatures().anyMatch(f -> getFeatureKey(f.value()).orElse(null) == key)) {
                    return true;
                }
            }
        }
        return false;
    }

    default boolean hasPlacedFeature(ResourceKey<PlacedFeature> key) {
        for (HolderSet<PlacedFeature> step : getBiome().getGenerationSettings().features()) {
            for (Holder<PlacedFeature> placed : step) {
                if (getPlacedFeatureKey(placed.value()).orElse(null) == key) {
                    return true;
                }
            }
        }
        return false;
    }

    Optional<ResourceKey<Feature>> getFeatureKey(Feature feature);

    Optional<ResourceKey<PlacedFeature>> getPlacedFeatureKey(PlacedFeature feature);

    boolean validForStructure(ResourceKey<Structure> key);

    Optional<ResourceKey<Structure>> getStructureKey(Structure structure);

    boolean canGenerateIn(ResourceKey<LevelStem> dimension);

    boolean hasTag(TagKey<Biome> tag);
}
