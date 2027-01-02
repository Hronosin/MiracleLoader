package net.fabricmc.fabric.api.biome.v1;

import com.google.common.collect.ImmutableSet;
import io.github.hronosin.miracle.embroidery.Quilts;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.random.Weighted;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.dimension.LevelStem;

import java.util.Collection;
import java.util.Set;
import java.util.function.Predicate;

/** Miracle Embroidery's stand-in for Fabric API's: the usual selectors of biomes to modify. */
public final class BiomeSelectors {

    private BiomeSelectors() {
    }

    public static Predicate<BiomeSelectionContext> all() {
        return context -> true;
    }

    /** The game's own biomes (in its namespace, and among its built-in ones), not a data pack's. */
    public static Predicate<BiomeSelectionContext> vanilla() {
        return context -> context.getBiomeKey().identifier().getNamespace().equals("minecraft")
                && Quilts.builtinBiome(context.getBiomeKey());
    }

    public static Predicate<BiomeSelectionContext> foundInOverworld() {
        return context -> context.canGenerateIn(LevelStem.OVERWORLD);
    }

    public static Predicate<BiomeSelectionContext> foundInTheNether() {
        return context -> context.canGenerateIn(LevelStem.NETHER);
    }

    public static Predicate<BiomeSelectionContext> foundInTheEnd() {
        return context -> context.canGenerateIn(LevelStem.END);
    }

    public static Predicate<BiomeSelectionContext> tag(TagKey<Biome> tag) {
        return context -> context.hasTag(tag);
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static Predicate<BiomeSelectionContext> excludeByKey(ResourceKey<Biome>... keys) {
        return excludeByKey(ImmutableSet.copyOf(keys));
    }

    public static Predicate<BiomeSelectionContext> excludeByKey(Collection<ResourceKey<Biome>> keys) {
        return context -> !keys.contains(context.getBiomeKey());
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static Predicate<BiomeSelectionContext> includeByKey(ResourceKey<Biome>... keys) {
        return includeByKey(ImmutableSet.copyOf(keys));
    }

    public static Predicate<BiomeSelectionContext> includeByKey(Collection<ResourceKey<Biome>> keys) {
        return context -> keys.contains(context.getBiomeKey());
    }

    public static Predicate<BiomeSelectionContext> spawnsOneOf(EntityType<?>... entityTypes) {
        return spawnsOneOf(ImmutableSet.copyOf(entityTypes));
    }

    /** Biomes where one of {@code entityTypes} spawns naturally, in any category. */
    public static Predicate<BiomeSelectionContext> spawnsOneOf(Set<EntityType<?>> entityTypes) {
        return context -> {
            MobSpawnSettings spawns = context.getBiome().getAttributes().applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS,
                    EnvironmentAttributes.NATURAL_MOB_SPAWNS.defaultValue());
            for (MobCategory category : MobCategory.values()) {
                for (Weighted<MobSpawnSettings.SpawnerData> entry : spawns.getMobsToSpawn(category).unwrap()) {
                    if (entityTypes.contains(entry.value().type())) {
                        return true;
                    }
                }
            }
            return false;
        };
    }
}
