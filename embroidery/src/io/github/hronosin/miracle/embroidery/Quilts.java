package io.github.hronosin.miracle.embroidery;

import com.google.common.base.Suppliers;
import com.google.common.collect.ImmutableList;
import net.fabricmc.fabric.api.biome.v1.BiomeModificationContext;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectionContext;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FeatureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ARGB;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.attribute.modifier.AttributeModifier;
import net.minecraft.world.attribute.modifier.MobSpawnSettingsModifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Fabric API's biome modifications (fabric-biome-api-v1), applied as Fabric's BiomeModificationImpl
 * applies them: once a server is made (at the return of {@code MinecraftServer}'s constructor, where
 * Fabric's MinecraftServerMixin is), every modification whose selector picks a biome changes the
 * server's biome itself, in phase order, then by id. A changed biome loses its known pack, so the
 * server sends it to clients whole instead of letting them read their own copy; changed features
 * make every dimension's generator sort its features again. The contexts are Fabric's, member for
 * member (BiomeModificationContextImpl, BiomeSelectionContextImpl).
 */
public final class Quilts {

    /** One part of a modification: its phase, id, selector and what it does. */
    private record Part(ModificationPhase phase, Identifier id, Predicate<BiomeSelectionContext> selector,
                        BiConsumer<BiomeSelectionContext, BiomeModificationContext> modifier) {

        void apply(BiomeSelectionContext selection, Context context) {
            modifier.accept(selection, context);
        }
    }

    private static final Comparator<Part> ORDER = Comparator.<Part>comparingInt(p -> p.phase().ordinal())
            .thenComparing(Part::id);

    private static final List<Part> PARTS = new ArrayList<>();

    /** The registry accesses modified already: each once, as Fabric's marker allows. */
    private static final Set<RegistryAccess> MODIFIED = Collections.newSetFromMap(new WeakHashMap<>());

    private static volatile HolderLookup.Provider vanilla;

    private Quilts() {
    }

    public static synchronized void add(Identifier id, ModificationPhase phase, Predicate<BiomeSelectionContext> selector,
                                        Consumer<BiomeModificationContext> modifier) {
        Objects.requireNonNull(selector);
        Objects.requireNonNull(modifier);
        PARTS.add(new Part(phase, id, selector, (s, c) -> modifier.accept(c)));
    }

    public static synchronized void add(Identifier id, ModificationPhase phase, Predicate<BiomeSelectionContext> selector,
                                        BiConsumer<BiomeSelectionContext, BiomeModificationContext> modifier) {
        Objects.requireNonNull(selector);
        Objects.requireNonNull(modifier);
        PARTS.add(new Part(phase, id, selector, modifier));
    }

    /** Whether {@code key} is one of the game's built-in biomes (its own, not a data pack's of the same namespace). */
    public static boolean builtinBiome(ResourceKey<Biome> key) {
        HolderLookup.Provider v = vanilla;
        if (v == null) {
            v = VanillaRegistries.createWorldLookup();
            vanilla = v;
        }
        HolderGetter<Biome> biomes = v.lookupOrThrow(Registries.BIOME);
        return biomes.get(key).isPresent();
    }

    /** A server was made: its biomes modified (Fabric's finalizeWorldGen). */
    static void serverMade(Object server) {
        finalizeWorldGen(((net.minecraft.server.MinecraftServer) server).registryAccess());
    }

    /** Every modification applied to the biomes of {@code registries}, once. */
    static void finalizeWorldGen(RegistryAccess registries) {
        List<Part> parts;
        synchronized (Quilts.class) {
            if (!MODIFIED.add(registries)) {
                throw new IllegalStateException("This dynamic registries instance has already been modified");
            }
            parts = new ArrayList<>(PARTS);
        }
        long start = System.nanoTime();
        parts.sort(ORDER);
        Registry<Biome> biomes = registries.lookupOrThrow(Registries.BIOME);
        List<ResourceKey<Biome>> keys = biomes.entrySet().stream().map(Map.Entry::getKey)
                .sorted(Comparator.comparingInt(k -> biomes.getId(biomes.getValueOrThrow(k)))).toList();
        int biomesChanged = 0;
        int biomesProcessed = 0;
        int modifiersApplied = 0;
        for (ResourceKey<Biome> key : keys) {
            Biome biome = biomes.getValueOrThrow(key);
            biomesProcessed++;
            BiomeSelectionContext selection = new Selection(registries, key, biome);
            Context context = null;
            for (Part part : parts) {
                if (part.selector().test(selection)) {
                    if (context == null) {
                        biomesChanged++;
                        context = new Context(registries, biome);
                    }
                    part.apply(selection, context);
                    modifiersApplied++;
                }
            }
            if (context != null) {
                context.freeze();
                if (context.generation.rebuildFeatures) {
                    registries.lookupOrThrow(Registries.LEVEL_STEM).stream().forEach(Quilts::resortFeatures);
                }
                if (biomes instanceof MappedRegistry<Biome> mapped) {
                    RegistrationInfo info = mapped.registrationInfos.get(key);
                    mapped.registrationInfos.put(key, new RegistrationInfo(Optional.empty(), info.lifecycle()));
                }
            }
        }
        if (biomesProcessed > 0) {
            io.github.hronosin.miracle.Log.info("Miracle Embroidery: applied " + modifiersApplied + " biome modifications to "
                    + biomesChanged + " of " + biomesProcessed + " new biomes in " + (System.nanoTime() - start) / 1_000_000 + " ms");
        }
    }

    /** A dimension's generator sorts its biomes' features again, when next asked (Fabric's lambda, as it is). */
    @SuppressWarnings("deprecation")
    private static void resortFeatures(LevelStem stem) {
        stem.generator().featuresPerStep = Suppliers.memoize(() -> FeatureSorter.buildFeaturesPerStep(
                List.copyOf(stem.generator().getBiomeSource().possibleBiomes()),
                holder -> stem.generator().getBiomeGenerationSettings(holder).features(), true));
    }

    /** Fabric's BiomeSelectionContextImpl. */
    private static final class Selection implements BiomeSelectionContext {
        private final RegistryAccess registries;
        private final ResourceKey<Biome> key;
        private final Biome biome;
        private final Holder<Biome> entry;

        Selection(RegistryAccess registries, ResourceKey<Biome> key, Biome biome) {
            this.registries = registries;
            this.key = key;
            this.biome = biome;
            this.entry = registries.lookupOrThrow(Registries.BIOME).getOrThrow(key);
        }

        @Override
        public ResourceKey<Biome> getBiomeKey() {
            return key;
        }

        @Override
        public Biome getBiome() {
            return biome;
        }

        @Override
        public Holder<Biome> getBiomeHolder() {
            return entry;
        }

        @Override
        public RegistryAccess getRegistryAccess() {
            return registries;
        }

        @Override
        public Optional<ResourceKey<Feature>> getFeatureKey(Feature feature) {
            return registries.lookupOrThrow(Registries.FEATURE).getResourceKey(feature);
        }

        @Override
        public Optional<ResourceKey<PlacedFeature>> getPlacedFeatureKey(PlacedFeature feature) {
            return registries.lookupOrThrow(Registries.PLACED_FEATURE).getResourceKey(feature);
        }

        @Override
        public boolean validForStructure(ResourceKey<Structure> key) {
            Structure structure = registries.lookupOrThrow(Registries.STRUCTURE).getValue(key);
            return structure != null && structure.biomes().contains(getBiomeHolder());
        }

        @Override
        public Optional<ResourceKey<Structure>> getStructureKey(Structure structure) {
            return registries.lookupOrThrow(Registries.STRUCTURE).getResourceKey(structure);
        }

        @Override
        public boolean canGenerateIn(ResourceKey<LevelStem> dimensionKey) {
            LevelStem stem = registries.lookupOrThrow(Registries.LEVEL_STEM).getValue(dimensionKey);
            return stem != null && stem.generator().getBiomeSource().possibleBiomes().stream().anyMatch(h -> h.value() == biome);
        }

        @Override
        public boolean hasTag(TagKey<Biome> tag) {
            return registries.lookupOrThrow(Registries.BIOME).getOrThrow(getBiomeKey()).is(tag);
        }
    }

    /** Fabric's BiomeModificationContextImpl: each part changes the biome in place. */
    private static final class Context implements BiomeModificationContext {
        private final RegistryAccess registries;
        private final Biome biome;
        private final Weather weather;
        private final Attributes attributes;
        private final Effects effects;
        private final Generation generation;
        private final Spawns spawns;

        Context(RegistryAccess registries, Biome biome) {
            this.registries = registries;
            this.biome = biome;
            this.weather = new Weather();
            this.attributes = new Attributes();
            this.effects = new Effects();
            this.generation = new Generation();
            this.spawns = new Spawns();
        }

        @Override
        public WeatherContext getWeather() {
            return weather;
        }

        @Override
        public AttributesContext getAttributes() {
            return attributes;
        }

        @Override
        public EffectsContext getEffects() {
            return effects;
        }

        @Override
        public GenerationSettingsContext getGenerationSettings() {
            return generation;
        }

        @Override
        public MobSpawnSettingsContext getMobSpawnSettings() {
            return spawns;
        }

        void freeze() {
            generation.freeze();
            spawns.freeze();
        }

        private static <T> Holder.Reference<T> holder(Registry<T> registry, ResourceKey<T> key) {
            Holder.Reference<T> entry = registry.get(key).orElse(null);
            if (entry == null) {
                throw new IllegalArgumentException("Couldn't find holder for " + key);
            }
            return entry;
        }

        private final class Weather implements WeatherContext {
            @Override
            public void setPrecipitation(boolean hasPrecipitation) {
                Biome.ClimateSettings c = biome.climateSettings;
                biome.climateSettings = new Biome.ClimateSettings(hasPrecipitation, c.temperature(), c.temperatureModifier(), c.downfall());
            }

            @Override
            public void setTemperature(float temperature) {
                Biome.ClimateSettings c = biome.climateSettings;
                biome.climateSettings = new Biome.ClimateSettings(c.hasPrecipitation(), temperature, c.temperatureModifier(), c.downfall());
            }

            @Override
            public void setTemperatureModifier(Biome.TemperatureModifier temperatureModifier) {
                Biome.ClimateSettings c = biome.climateSettings;
                biome.climateSettings = new Biome.ClimateSettings(c.hasPrecipitation(), c.temperature(),
                        Objects.requireNonNull(temperatureModifier), c.downfall());
            }

            @Override
            public void setDownfall(float downfall) {
                Biome.ClimateSettings c = biome.climateSettings;
                biome.climateSettings = new Biome.ClimateSettings(c.hasPrecipitation(), c.temperature(), c.temperatureModifier(), downfall);
            }

            @Override
            public boolean hasPrecipitation() {
                return biome.climateSettings.hasPrecipitation();
            }

            @Override
            public float getTemperature() {
                return biome.climateSettings.temperature();
            }

            @Override
            public Biome.TemperatureModifier getTemperatureModifier() {
                return biome.climateSettings.temperatureModifier();
            }

            @Override
            public float getDownfall() {
                return biome.climateSettings.downfall();
            }
        }

        private final class Attributes implements AttributesContext {
            @Override
            public void addAll(EnvironmentAttributeMap map) {
                if (map.contains(EnvironmentAttributes.NATURAL_MOB_SPAWNS)) {
                    updateSpawnSettings(() -> addAllRaw(map));
                } else {
                    addAllRaw(map);
                }
            }

            private void addAllRaw(EnvironmentAttributeMap map) {
                biome.attributes = EnvironmentAttributeMap.builder().putAll(biome.getAttributes()).putAll(map).build();
            }

            @Override
            public <T> void set(EnvironmentAttribute<T> attribute, T value) {
                if (attribute.equals(EnvironmentAttributes.NATURAL_MOB_SPAWNS)) {
                    updateSpawnSettings(() -> setRaw(attribute, value));
                } else {
                    setRaw(attribute, value);
                }
            }

            <T> void setRaw(EnvironmentAttribute<T> attribute, T value) {
                biome.attributes = EnvironmentAttributeMap.builder().putAll(biome.getAttributes()).set(attribute, value).build();
            }

            @Override
            public <T, M> void setModifier(EnvironmentAttribute<T> attribute, AttributeModifier<T, M> modifier, M argument) {
                if (attribute.equals(EnvironmentAttributes.NATURAL_MOB_SPAWNS)) {
                    updateSpawnSettings(() -> setModifierRaw(attribute, modifier, argument));
                } else {
                    setModifierRaw(attribute, modifier, argument);
                }
            }

            <T, M> void setModifierRaw(EnvironmentAttribute<T> attribute, AttributeModifier<T, M> modifier, M argument) {
                biome.attributes = EnvironmentAttributeMap.builder().putAll(biome.getAttributes()).modify(attribute, modifier, argument).build();
            }

            @Override
            public <T> EnvironmentAttributeMap.Entry<T, ?> get(EnvironmentAttribute<T> attribute) {
                return biome.getAttributes().get(attribute);
            }

            @Override
            public <T> T applyModifier(EnvironmentAttribute<T> attribute, T value) {
                return biome.getAttributes().applyModifier(attribute, value);
            }

            /** The spawns' pending changes in first, then the change, then the spawns read again from the attribute. */
            private void updateSpawnSettings(Runnable change) {
                spawns.applyPendingChanges();
                change.run();
                spawns.reload();
            }
        }

        private final class Effects implements EffectsContext {
            private void effects(int water, Optional<Integer> foliage, Optional<Integer> dryFoliage, Optional<Integer> grass,
                                 BiomeSpecialEffects.GrassColorModifier modifier) {
                biome.specialEffects = new BiomeSpecialEffects(water, foliage, dryFoliage, grass, modifier);
            }

            @Override
            public void setFogColor(int color) {
                attributes.set(EnvironmentAttributes.FOG_COLOR, ARGB.vector3fFromRGB24(color));
            }

            @Override
            public void setWaterColor(int color) {
                BiomeSpecialEffects e = biome.getSpecialEffects();
                effects(color, e.foliageColorOverride(), e.dryFoliageColorOverride(), e.grassColorOverride(), e.grassColorModifier());
            }

            @Override
            public void setWaterFogColor(int color) {
                attributes.set(EnvironmentAttributes.WATER_FOG_COLOR, ARGB.vector3fFromRGB24(color));
            }

            @Override
            public void setSkyColor(int color) {
                attributes.set(EnvironmentAttributes.SKY_COLOR, ARGB.vector3fFromRGB24(color));
            }

            @Override
            public void setFoliageColorOverride(Optional<Integer> color) {
                BiomeSpecialEffects e = biome.getSpecialEffects();
                effects(e.waterColor(), Objects.requireNonNull(color), e.dryFoliageColorOverride(), e.grassColorOverride(), e.grassColorModifier());
            }

            @Override
            public void setDryFoliageColorOverride(Optional<Integer> color) {
                BiomeSpecialEffects e = biome.getSpecialEffects();
                effects(e.waterColor(), e.foliageColorOverride(), Objects.requireNonNull(color), e.grassColorOverride(), e.grassColorModifier());
            }

            @Override
            public void setGrassColorOverride(Optional<Integer> color) {
                BiomeSpecialEffects e = biome.getSpecialEffects();
                effects(e.waterColor(), e.foliageColorOverride(), e.dryFoliageColorOverride(), Objects.requireNonNull(color), e.grassColorModifier());
            }

            @Override
            public void setGrassColorModifier(BiomeSpecialEffects.GrassColorModifier colorModifier) {
                BiomeSpecialEffects e = biome.getSpecialEffects();
                effects(e.waterColor(), e.foliageColorOverride(), e.dryFoliageColorOverride(), e.grassColorOverride(),
                        Objects.requireNonNull(colorModifier));
            }

            @Override
            public void setMusicVolume(float volume) {
                attributes.set(EnvironmentAttributes.MUSIC_VOLUME, volume);
            }

            @Override
            public int getWaterColor() {
                return biome.getSpecialEffects().waterColor();
            }

            @Override
            public Optional<Integer> getFoliageColorOverride() {
                return biome.getSpecialEffects().foliageColorOverride();
            }

            @Override
            public Optional<Integer> getDryFoliageColorOverride() {
                return biome.getSpecialEffects().dryFoliageColorOverride();
            }

            @Override
            public Optional<Integer> getGrassColorOverride() {
                return biome.getSpecialEffects().grassColorOverride();
            }

            @Override
            public BiomeSpecialEffects.GrassColorModifier getGrassColorModifier() {
                return biome.getSpecialEffects().grassColorModifier();
            }
        }

        private final class Generation implements GenerationSettingsContext {
            private final Registry<WorldCarver> carvers = registries.lookupOrThrow(Registries.CARVER);
            private final Registry<PlacedFeature> features = registries.lookupOrThrow(Registries.PLACED_FEATURE);
            private final BiomeGenerationSettings settings = biome.getGenerationSettings();
            boolean rebuildFeatures;

            Generation() {
                settings.features = new ArrayList<>(settings.features);    // unfrozen while modifications run
            }

            void freeze() {
                settings.features = ImmutableList.copyOf(settings.features);
                settings.featureSet = Suppliers.memoize(() -> settings.features.stream().flatMap(HolderSet::stream)
                        .map(Holder::value).collect(Collectors.toSet()));
                if (rebuildFeatures) {
                    settings.boneMealFeatures = Suppliers.memoize(() -> settings.features.stream().flatMap(HolderSet::stream)
                            .flatMap(h -> h.value().getFeatures()).filter(h -> h.is(FeatureTags.CAN_SPAWN_FROM_BONE_MEAL))
                            .map(Holder::value).collect(ImmutableList.toImmutableList()));
                }
            }

            @Override
            public boolean removeFeature(GenerationStep.Decoration step, ResourceKey<PlacedFeature> placedFeatureKey) {
                PlacedFeature feature = holder(features, placedFeatureKey).value();
                int index = step.ordinal();
                List<HolderSet<PlacedFeature>> steps = settings.features;
                if (index >= steps.size()) {
                    return false;
                }
                List<Holder<PlacedFeature>> list = new ArrayList<>(steps.get(index).stream().toList());
                if (list.removeIf(h -> h.value() == feature)) {
                    steps.set(index, HolderSet.direct(list));
                    rebuildFeatures = true;
                    return true;
                }
                return false;
            }

            @Override
            public void addFeature(GenerationStep.Decoration step, ResourceKey<PlacedFeature> placedFeatureKey) {
                List<HolderSet<PlacedFeature>> steps = settings.features;
                int index = step.ordinal();
                while (index >= steps.size()) {
                    steps.add(HolderSet.direct(Collections.emptyList()));
                }
                Holder.Reference<PlacedFeature> entry = holder(features, placedFeatureKey);
                if (steps.get(index).contains(entry)) {
                    return;
                }
                steps.set(index, plus(steps.get(index), entry));
                rebuildFeatures = true;
            }

            @Override
            public void addCarver(ResourceKey<WorldCarver> carverKey) {
                settings.carvers = plus(settings.carvers, holder(carvers, carverKey));
            }

            @Override
            public boolean removeCarver(ResourceKey<WorldCarver> carverKey) {
                WorldCarver carver = holder(carvers, carverKey).value();
                List<Holder<WorldCarver>> list = new ArrayList<>(settings.carvers.stream().toList());
                if (list.removeIf(h -> h.value() == carver)) {
                    settings.carvers = HolderSet.direct(list);
                    return true;
                }
                return false;
            }

            @Override
            public List<Holder<PlacedFeature>> getFeatures(GenerationStep.Decoration step) {
                int index = step.ordinal();
                if (index >= settings.features.size()) {
                    return List.of();
                }
                return settings.features.get(index).stream().toList();
            }

            @Override
            public boolean hasFeature(GenerationStep.Decoration step, Holder<PlacedFeature> feature) {
                int index = step.ordinal();
                return index < settings.features.size() && settings.features.get(index).contains(feature);
            }

            @Override
            public List<Holder<WorldCarver>> getCarvers() {
                return settings.carvers.stream().toList();
            }

            @Override
            public boolean hasCarver(Holder<WorldCarver> carver) {
                return settings.carvers.contains(carver);
            }

            private <T> HolderSet<T> plus(HolderSet<T> values, Holder<T> entry) {
                if (values == null) {
                    return HolderSet.direct(List.of(entry));
                }
                List<Holder<T>> list = new ArrayList<>(values.stream().toList());
                list.add(entry);
                return HolderSet.direct(list);
            }
        }

        private final class Spawns implements MobSpawnSettingsContext {
            private final EnumMap<MobCategory, List<Weighted<MobSpawnSettings.SpawnerData>>> spawners = new EnumMap<>(MobCategory.class);
            private final EnumSet<MobCategory> definedCategories = EnumSet.noneOf(MobCategory.class);
            private final Map<EntityType<?>, MobSpawnSettings.MobSpawnCost> costs = new HashMap<>();
            private boolean overlay;
            private boolean rebuild;

            Spawns() {
                reload();
            }

            /** The spawns as the biome's attribute has them now (an overlay of the default, or the default). */
            void reload() {
                EnvironmentAttributeMap.Entry<MobSpawnSettings, ?> entry = biome.getAttributes().get(EnvironmentAttributes.NATURAL_MOB_SPAWNS);
                overlay = entry != null && entry.modifier() == MobSpawnSettingsModifier.overlay();
                MobSpawnSettings settings = entry == null ? EnvironmentAttributes.NATURAL_MOB_SPAWNS.defaultValue()
                        : entry.applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS.defaultValue());
                definedCategories.clear();
                for (MobCategory category : MobCategory.values()) {
                    WeightedList<MobSpawnSettings.SpawnerData> mobs = settings.getMobsInCategory(category);
                    List<Weighted<MobSpawnSettings.SpawnerData>> list = spawners.computeIfAbsent(category, c -> new ArrayList<>());
                    list.clear();
                    if (mobs != null) {
                        definedCategories.add(category);
                        list.addAll(mobs.unwrap());
                    }
                }
                costs.clear();
                costs.putAll(settings.allSpawnCosts());
                rebuild = false;
            }

            void freeze() {
                applyPendingChanges();
            }

            /** The spawns changed here written back into the attribute, as an overlay if it was one. */
            void applyPendingChanges() {
                if (!rebuild) {
                    return;
                }
                MobSpawnSettings.Builder builder = new MobSpawnSettings.Builder();
                for (MobCategory category : definedCategories) {
                    builder.addAllSpawns(category, WeightedList.of(spawners.get(category)));
                }
                MobSpawnSettings built = builder.addAllCosts(costs).build();
                if (overlay) {
                    attributes.setModifierRaw(EnvironmentAttributes.NATURAL_MOB_SPAWNS, MobSpawnSettingsModifier.overlay(), built);
                } else {
                    attributes.setRaw(EnvironmentAttributes.NATURAL_MOB_SPAWNS, built);
                }
                rebuild = false;
            }

            @Override
            public void setCreatureGenerationProbability(float probability) {
                attributes.set(EnvironmentAttributes.CREATURE_WORLD_GEN_SPAWN_PROBABILITY, probability);
            }

            @Override
            public List<Weighted<MobSpawnSettings.SpawnerData>> getMobs(MobCategory category) {
                Objects.requireNonNull(category);
                return Collections.unmodifiableList(spawners.get(category));
            }

            @Override
            public void addSpawn(MobCategory spawnGroup, MobSpawnSettings.SpawnerData spawnEntry, int weight) {
                Objects.requireNonNull(spawnGroup);
                Objects.requireNonNull(spawnEntry);
                definedCategories.add(spawnGroup);
                spawners.get(spawnGroup).add(new Weighted<>(spawnEntry, weight));
                rebuild = true;
            }

            @Override
            public boolean removeSpawns(BiPredicate<MobCategory, MobSpawnSettings.SpawnerData> predicate) {
                boolean anyRemoved = false;
                for (MobCategory category : MobCategory.values()) {
                    if (spawners.get(category).removeIf(w -> predicate.test(category, w.value()))) {
                        anyRemoved = true;
                    }
                }
                rebuild |= anyRemoved;
                return anyRemoved;
            }

            @Override
            public void addMobCharge(EntityType<?> entityType, double mass, double gravityLimit) {
                Objects.requireNonNull(entityType);
                costs.put(entityType, new MobSpawnSettings.MobSpawnCost(gravityLimit, mass));
                rebuild = true;
            }

            @Override
            public void clearMobCharge(EntityType<?> entityType) {
                rebuild |= costs.remove(entityType) != null;
            }

            @Override
            public MobSpawnSettings.MobSpawnCost getMobCharge(EntityType<?> entityType) {
                Objects.requireNonNull(entityType);
                return costs.get(entityType);
            }

            @Override
            public Map<EntityType<?>, MobSpawnSettings.MobSpawnCost> getMobCharges() {
                return Collections.unmodifiableMap(costs);
            }

            @Override
            public Set<MobCategory> getMobCategories() {
                Set<MobCategory> set = EnumSet.noneOf(MobCategory.class);
                for (MobCategory category : MobCategory.values()) {
                    if (!spawners.get(category).isEmpty()) {
                        set.add(category);
                    }
                }
                return Collections.unmodifiableSet(set);
            }

            @Override
            public Map<MobCategory, List<Weighted<MobSpawnSettings.SpawnerData>>> getMobs() {
                Map<MobCategory, List<Weighted<MobSpawnSettings.SpawnerData>>> map = new EnumMap<>(MobCategory.class);
                for (MobCategory category : MobCategory.values()) {
                    List<Weighted<MobSpawnSettings.SpawnerData>> list = spawners.get(category);
                    if (!list.isEmpty()) {
                        map.put(category, Collections.unmodifiableList(list));
                    }
                }
                return Collections.unmodifiableMap(map);
            }
        }
    }
}
