package net.fabricmc.fabric.api.biome.v1;

import com.google.common.base.Preconditions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import java.util.function.Predicate;

/** Miracle Embroidery's stand-in for Fabric API's: biome modifications, and the common ones in one call. */
public final class BiomeModifications {

    private BiomeModifications() {
    }

    /** {@code feature} placed in {@code step} of every biome {@code selector} picks (a modification named after the feature). */
    public static void addFeature(Predicate<BiomeSelectionContext> selector, GenerationStep.Decoration step, ResourceKey<PlacedFeature> feature) {
        create(feature.identifier()).add(ModificationPhase.ADDITIONS, selector,
                context -> context.getGenerationSettings().addFeature(step, feature));
    }

    public static void addCarver(Predicate<BiomeSelectionContext> selector, ResourceKey<WorldCarver> carver) {
        create(carver.identifier()).add(ModificationPhase.ADDITIONS, selector,
                context -> context.getGenerationSettings().addCarver(carver));
    }

    /** {@code entityType} spawning in groups of {@code minGroupSize} to {@code maxGroupSize}; not for MISC entities. */
    public static void addSpawn(Predicate<BiomeSelectionContext> selector, MobCategory spawnGroup, EntityType<?> entityType,
                                int weight, int minGroupSize, int maxGroupSize) {
        Preconditions.checkArgument(entityType.getCategory() != MobCategory.MISC,
                "Cannot add spawns for entities with category=MISC since they'd be replaced by pigs.");
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(entityType);
        Preconditions.checkState(BuiltInRegistries.ENTITY_TYPE.getResourceKey(entityType).isPresent(), "Unregistered entity type: %s", entityType);
        create(id).add(ModificationPhase.ADDITIONS, selector, context -> context.getMobSpawnSettings().addSpawn(spawnGroup,
                new MobSpawnSettings.SpawnerData(entityType, minGroupSize == maxGroupSize
                        ? ConstantInt.of(minGroupSize) : UniformInt.of(minGroupSize, maxGroupSize)), weight));
    }

    public static BiomeModification create(Identifier id) {
        return new BiomeModification(id);
    }
}
