package net.fabricmc.fabric.api.biome.v1;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.attribute.modifier.AttributeModifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what a biome modification may change of a biome,
 * by part. Changes are made to the server's biome itself, as Fabric makes them.
 */
public interface BiomeModificationContext {
    WeatherContext getWeather();

    AttributesContext getAttributes();

    EffectsContext getEffects();

    GenerationSettingsContext getGenerationSettings();

    MobSpawnSettingsContext getMobSpawnSettings();

    /** The biome's climate. */
    interface WeatherContext {
        void setPrecipitation(boolean hasPrecipitation);

        void setTemperature(float temperature);

        void setTemperatureModifier(Biome.TemperatureModifier temperatureModifier);

        void setDownfall(float downfall);

        boolean hasPrecipitation();

        float getTemperature();

        Biome.TemperatureModifier getTemperatureModifier();

        float getDownfall();
    }

    /** The biome's environment attributes (fog and sky colours, music, natural spawns and the rest). */
    interface AttributesContext {
        void addAll(EnvironmentAttributeMap map);

        default void addAll(EnvironmentAttributeMap.Builder builder) {
            addAll(builder.build());
        }

        <T> void set(EnvironmentAttribute<T> attribute, T value);

        <T, M> void setModifier(EnvironmentAttribute<T> attribute, AttributeModifier<T, M> modifier, M argument);

        <T> EnvironmentAttributeMap.Entry<T, ?> get(EnvironmentAttribute<T> attribute);

        default boolean contains(EnvironmentAttribute<?> attribute) {
            return get(attribute) != null;
        }

        default <T> T getValue(EnvironmentAttribute<T> attribute) {
            return applyModifier(attribute, attribute.defaultValue());
        }

        <T> T applyModifier(EnvironmentAttribute<T> attribute, T value);
    }

    /** The biome's colours (some kept as attributes now) and music's volume. */
    interface EffectsContext {
        void setFogColor(int color);

        void setWaterColor(int color);

        void setWaterFogColor(int color);

        void setSkyColor(int color);

        void setFoliageColorOverride(Optional<Integer> color);

        default void setFoliageColorOverride(int color) {
            setFoliageColorOverride(Optional.of(color));
        }

        default void setFoliageColorOverride(OptionalInt color) {
            color.ifPresentOrElse(this::setFoliageColorOverride, this::clearFoliageColorOverride);
        }

        default void clearFoliageColorOverride() {
            setFoliageColorOverride(Optional.empty());
        }

        void setDryFoliageColorOverride(Optional<Integer> color);

        default void setDryFoliageColorOverride(int color) {
            setDryFoliageColorOverride(Optional.of(color));
        }

        default void setDryFoliageColorOverride(OptionalInt color) {
            color.ifPresentOrElse(this::setDryFoliageColorOverride, this::clearDryFoliageColorOverride);
        }

        default void clearDryFoliageColorOverride() {
            setDryFoliageColorOverride(Optional.empty());
        }

        void setGrassColorOverride(Optional<Integer> color);

        default void setGrassColorOverride(int color) {
            setGrassColorOverride(Optional.of(color));
        }

        default void setGrassColorOverride(OptionalInt color) {
            color.ifPresentOrElse(this::setGrassColorOverride, this::clearGrassColorOverride);
        }

        default void clearGrassColorOverride() {
            setGrassColorOverride(Optional.empty());
        }

        void setGrassColorModifier(BiomeSpecialEffects.GrassColorModifier colorModifier);

        void setMusicVolume(float volume);

        int getWaterColor();

        Optional<Integer> getFoliageColorOverride();

        Optional<Integer> getDryFoliageColorOverride();

        Optional<Integer> getGrassColorOverride();

        BiomeSpecialEffects.GrassColorModifier getGrassColorModifier();
    }

    /** The biome's placed features, by step, and its carvers. */
    interface GenerationSettingsContext {
        boolean removeFeature(GenerationStep.Decoration step, ResourceKey<PlacedFeature> placedFeatureKey);

        default boolean removeFeature(ResourceKey<PlacedFeature> placedFeatureKey) {
            boolean anyFound = false;
            for (GenerationStep.Decoration step : GenerationStep.Decoration.values()) {
                if (removeFeature(step, placedFeatureKey)) {
                    anyFound = true;
                }
            }
            return anyFound;
        }

        void addFeature(GenerationStep.Decoration step, ResourceKey<PlacedFeature> placedFeatureKey);

        void addCarver(ResourceKey<WorldCarver> carverKey);

        boolean removeCarver(ResourceKey<WorldCarver> carverKey);

        List<Holder<PlacedFeature>> getFeatures(GenerationStep.Decoration step);

        boolean hasFeature(GenerationStep.Decoration step, Holder<PlacedFeature> feature);

        default boolean hasFeature(Holder<PlacedFeature> feature) {
            for (GenerationStep.Decoration step : GenerationStep.Decoration.values()) {
                if (hasFeature(step, feature)) {
                    return true;
                }
            }
            return false;
        }

        List<Holder<WorldCarver>> getCarvers();

        boolean hasCarver(Holder<WorldCarver> carver);
    }

    /** The biome's natural spawns (an environment attribute now) and their costs. */
    interface MobSpawnSettingsContext {
        void setCreatureGenerationProbability(float probability);

        List<Weighted<MobSpawnSettings.SpawnerData>> getMobs(MobCategory category);

        void addSpawn(MobCategory spawnGroup, MobSpawnSettings.SpawnerData spawnEntry, int weight);

        default void addSpawn(EntityType<?> entityType, int weight, IntProvider count) {
            addSpawn(entityType.getCategory(), new MobSpawnSettings.SpawnerData(entityType, count), weight);
        }

        default void addSpawn(EntityType<?> entityType, int weight, int minCount, int maxCount) {
            addSpawn(entityType, weight, minCount == maxCount ? new ConstantInt(minCount) : new UniformInt(minCount, maxCount));
        }

        boolean removeSpawns(BiPredicate<MobCategory, MobSpawnSettings.SpawnerData> predicate);

        default boolean removeSpawnsOfEntityType(EntityType<?> entityType) {
            return removeSpawns((category, entry) -> entry.type() == entityType);
        }

        default void clearSpawns(MobCategory group) {
            removeSpawns((category, entry) -> category == group);
        }

        default void clearSpawns() {
            removeSpawns((category, entry) -> true);
        }

        void addMobCharge(EntityType<?> entityType, double mass, double gravityLimit);

        void clearMobCharge(EntityType<?> entityType);

        MobSpawnSettings.MobSpawnCost getMobCharge(EntityType<?> entityType);

        Map<EntityType<?>, MobSpawnSettings.MobSpawnCost> getMobCharges();

        Set<MobCategory> getMobCategories();

        Map<MobCategory, List<Weighted<MobSpawnSettings.SpawnerData>>> getMobs();
    }
}
