package net.fabricmc.fabric.api.resource.conditions.v1;

import io.github.hronosin.miracle.embroidery.Provisos;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.flag.FeatureFlag;
import net.minecraft.world.flag.FeatureFlags;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** Miracle Embroidery's stand-in for Fabric API's: the conditions there are, and mods' own kinds. */
public final class ResourceConditions {

    /** The key of a resource's conditions in its JSON. */
    public static final String CONDITIONS_KEY = "fabric:load_conditions";

    /** The key of a pack's conditional overlays in its {@code pack.mcmeta}. */
    public static final String OVERLAYS_KEY = "fabric:overlays";

    private ResourceConditions() {
    }

    public static void register(ResourceConditionType<?> condition) {
        Provisos.register(Objects.requireNonNull(condition, "Condition may not be null."));
    }

    /** The kind registered as {@code id}, or null. */
    public static ResourceConditionType<?> getConditionType(Identifier id) {
        return Provisos.type(id);
    }

    public static ResourceCondition alwaysTrue() {
        return new Provisos.Always();
    }

    public static ResourceCondition alwaysFalse() {
        return new Provisos.Never();
    }

    public static ResourceCondition not(ResourceCondition condition) {
        return new Provisos.Not(condition);
    }

    public static ResourceCondition and(ResourceCondition... conditions) {
        return new Provisos.And(List.of(conditions));
    }

    public static ResourceCondition or(ResourceCondition... conditions) {
        return new Provisos.Or(List.of(conditions));
    }

    public static ResourceCondition allModsLoaded(String... modIds) {
        return new Provisos.AllMods(List.of(modIds));
    }

    public static ResourceCondition anyModsLoaded(String... modIds) {
        return new Provisos.AnyMods(List.of(modIds));
    }

    /** Whether every tag is there and bound; the registry is the first tag's. */
    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <T> ResourceCondition tagsPopulated(TagKey<T>... tags) {
        return new Provisos.Tags(tags[0].registry().identifier(), Arrays.stream(tags).map(TagKey::location).toList());
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <T> ResourceCondition tagsPopulated(ResourceKey<? extends Registry<T>> registry, TagKey<T>... tags) {
        return new Provisos.Tags(registry.identifier(), Arrays.stream(tags).map(TagKey::location).toList());
    }

    public static ResourceCondition featuresEnabled(Identifier... features) {
        return new Provisos.Features(List.of(features));
    }

    public static ResourceCondition featuresEnabled(FeatureFlag... features) {
        return new Provisos.Features(List.copyOf(FeatureFlags.REGISTRY.toNames(FeatureFlags.REGISTRY.subset(features))));
    }

    /** Whether the registry has every entry; the registry is the first entry's. */
    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <T> ResourceCondition registryContains(ResourceKey<T>... entries) {
        return new Provisos.Entries(entries[0].registry(), Arrays.stream(entries).map(ResourceKey::identifier).toList());
    }

    public static <T> ResourceCondition registryContains(ResourceKey<? extends Registry<T>> registry, Identifier... entries) {
        return new Provisos.Entries(registry.identifier(), List.of(entries));
    }
}
