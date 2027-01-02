package io.github.hronosin.miracle.embroidery;

import com.mojang.serialization.Lifecycle;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectionContext;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.event.registry.RegistryAttributeHolder;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityDataRegistry;
import net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.fabric.api.resource.ResourceReloadListenerKeys;
import net.fabricmc.fabric.api.resource.SimpleResourceReloadListener;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.ResourceReloaderKeys;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.tags.TagKey;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

/**
 * The self-test of Fabric API's biome, registry, object builder and (old) resource loader modules,
 * as far as they go without a running game (its registries bootstrapped, nothing opened): what
 * changes the game's classes in place is tried in the real game, by test.sh's probe.
 */
final class SelfTestPleats {

    private SelfTestPleats() {
    }

    static void run(BiConsumer<String, Boolean> check) {
        // Fabric's inside ModResourcePackCreator (REI gathers the mods' data packs with it): the mods' packs, each whole
        try {
            java.nio.file.Path root = java.nio.file.Files.createTempDirectory("embroidery-pack");
            java.nio.file.Files.createDirectories(root.resolve("data/selftest/recipe"));
            java.nio.file.Files.writeString(root.resolve("data/selftest/recipe/cake.json"), "{}");
            io.github.hronosin.miracle.toolchain.Canon.add("selftest/book", net.minecraft.network.chat.Component.literal("book"), root);
            java.util.List<net.minecraft.server.packs.repository.Pack> packs = new java.util.ArrayList<>();
            new net.fabricmc.fabric.impl.resource.pack.ModResourcePackCreator(net.minecraft.server.packs.PackType.SERVER_DATA).loadPacks(packs::add);
            net.minecraft.server.packs.repository.Pack book = packs.stream().filter(p -> p.getId().equals("selftest/book")).findFirst().orElse(null);
            java.util.List<net.minecraft.server.packs.PackResources> opened = book == null ? java.util.List.of() : book.open().toList();
            check.accept("mod packs (Fabric's ModResourcePackCreator): each a pack, opening to its files, always on",
                    book != null && book.isRequired() && opened.size() == 1
                            && opened.getFirst().getNamespaces(net.minecraft.server.packs.PackType.SERVER_DATA).equals(java.util.Set.of("selftest"))
                            && opened.getFirst().getResource(net.minecraft.server.packs.PackType.SERVER_DATA,
                                    net.minecraft.resources.Identifier.fromNamespaceAndPath("selftest", "recipe/cake.json")) != null);
        } catch (java.io.IOException | RuntimeException e) {
            check.accept("mod packs (Fabric's ModResourcePackCreator): " + e, false);
        }
        // --- biomes
        check.accept("biomes: the phases run additions, removals, replacements, post-processing",
                Arrays.asList(ModificationPhase.values()).equals(List.of(ModificationPhase.ADDITIONS, ModificationPhase.REMOVALS,
                        ModificationPhase.REPLACEMENTS, ModificationPhase.POST_PROCESSING)));
        check.accept("biomes: spawns of a MISC entity are refused, as Fabric's",
                throwsWith(() -> BiomeModifications.addSpawn(BiomeSelectors.all(), MobCategory.MISC, net.minecraft.world.entity.EntityTypes.ARMOR_STAND, 1, 1, 1),
                        "Cannot add spawns for entities with category=MISC"));
        check.accept("biomes: a modification without a selector or a modifier is refused",
                throwsAny(() -> BiomeModifications.create(id("none")).add(ModificationPhase.ADDITIONS, null, c -> { }))
                        && throwsAny(() -> BiomeModifications.create(id("none")).add(ModificationPhase.ADDITIONS, BiomeSelectors.all(),
                        (java.util.function.Consumer<net.fabricmc.fabric.api.biome.v1.BiomeModificationContext>) null)));
        BiomeSelectionContext plains = selection(Biomes.PLAINS);
        BiomeSelectionContext desert = selection(Biomes.DESERT);
        check.accept("biomes: selectors by key pick those named, or all but those",
                BiomeSelectors.includeByKey(Biomes.PLAINS).test(plains) && !BiomeSelectors.includeByKey(Biomes.PLAINS).test(desert)
                        && !BiomeSelectors.excludeByKey(List.of(Biomes.PLAINS)).test(plains) && BiomeSelectors.excludeByKey(Biomes.PLAINS).test(desert)
                        && BiomeSelectors.all().test(desert));
        check.accept("biomes: the game's own biomes are vanilla, another's not",
                BiomeSelectors.vanilla().test(plains) && !BiomeSelectors.vanilla().test(selection(ResourceKey.create(
                        net.minecraft.core.registries.Registries.BIOME, id("plains")))));

        // --- registries
        check.accept("registries: a registry not under the root is refused, as Fabric's", throwsWith(
                () -> FabricRegistryBuilder.create(ResourceKey.<Registry<String>>create(
                        ResourceKey.createRegistryKey(id("somewhere")), id("things"))),
                "Registry key must use minecraft:root as its root"));
        ResourceKey<Registry<String>> key = ResourceKey.createRegistryKey(id("selftest_things"));
        RegistryAttributeHolder attributes = RegistryAttributeHolder.get(key).addAttribute(RegistryAttribute.SYNCED);
        check.accept("registries: attributes are kept by the registry's key",
                RegistryAttributeHolder.get(key) == attributes && attributes.hasAttribute(RegistryAttribute.SYNCED)
                        && !attributes.hasAttribute(RegistryAttribute.OPTIONAL));
        // (the game's registry of registries is frozen here: a mod's registry is put into it in the real game, by test.sh's probe)
        MappedRegistry<String> things = new MappedRegistry<>(key, Lifecycle.stable(), false);
        check.accept("registries: a registry under the root is taken; its event is one, the same each time asked",
                FabricRegistryBuilder.from(things) != null
                        && RegistryEntryAddedCallback.event(things) == RegistryEntryAddedCallback.event(things));
        check.accept("registries: a registry not a MappedRegistry has no entry-added event (Fabric's message)",
                throwsWith(() -> RegistryEntryAddedCallback.event(notMapped(things)), "Unsupported registry: miracle:selftest_things"));
        List<String> heard = new ArrayList<>();
        things.register(ResourceKey.create(key, id("first")), "first", RegistrationInfo.BUILT_IN);
        RegistryEntryAddedCallback.allEntries(things, h -> heard.add("all " + h.key().identifier().getPath()));
        RegistryEntryAddedCallback.event(things).register((raw, name, value) -> heard.add(raw + " " + name + " " + value));
        things.register(ResourceKey.create(key, id("second")), "second", RegistrationInfo.BUILT_IN);
        Spools.added(things, ResourceKey.create(key, id("second")), "second");   // what the hook at register's return does
        check.accept("registries: allEntries hears those there and those added; the event has the raw id and the id",
                heard.equals(List.of("all first", "all second", "1 miracle:second second")));

        // --- object builder
        check.accept("entity data serializers: a null id or serializer is refused (Fabric's messages)",
                throwsWith(() -> FabricEntityDataRegistry.register(null, null), "Entity data serializer ID cannot be null!")
                        && throwsWith(() -> FabricEntityDataRegistry.register(id("x"), null), "Entity data serializer cannot be null!"));

        // --- resource loader v0
        check.accept("resource v0: one helper a pack type, the same each time asked",
                ResourceManagerHelper.get(PackType.SERVER_DATA) == ResourceManagerHelper.get(PackType.SERVER_DATA)
                        && ResourceManagerHelper.get(PackType.SERVER_DATA) != ResourceManagerHelper.get(PackType.CLIENT_RESOURCES));
        check.accept("resource v0: activation types are v1's, enabled by default when DEFAULT_ or ALWAYS_ENABLED",
                !ResourcePackActivationType.NORMAL.isEnabledByDefault() && ResourcePackActivationType.DEFAULT_ENABLED.isEnabledByDefault()
                        && ResourcePackActivationType.ALWAYS_ENABLED.isEnabledByDefault());
        check.accept("resource v0: the listener keys are v1's",
                ResourceReloadListenerKeys.MODELS.equals(ResourceReloaderKeys.Client.MODELS)
                        && ResourceReloadListenerKeys.FUNCTIONS.equals(ResourceReloaderKeys.Server.FUNCTIONS));
        List<String> reloaded = new ArrayList<>();
        SimpleResourceReloadListener<String> simple = new SimpleResourceReloadListener<>() {
            @Override
            public Identifier getFabricId() {
                return id("simple");
            }

            @Override
            public CompletableFuture<String> load(ResourceManager manager, Executor executor) {
                reloaded.add("load");
                return CompletableFuture.completedFuture("data");
            }

            @Override
            public CompletableFuture<Void> apply(String data, ResourceManager manager, Executor executor) {
                reloaded.add("apply " + data);
                return CompletableFuture.completedFuture(null);
            }
        };
        PreparableReloadListener.PreparationBarrier barrier = new PreparableReloadListener.PreparationBarrier() {
            @Override
            public <T> CompletableFuture<T> wait(T value) {
                reloaded.add("barrier");
                return CompletableFuture.completedFuture(value);
            }
        };
        simple.reload(new PreparableReloadListener.SharedState(null), Runnable::run, barrier, Runnable::run).join();
        check.accept("resource v0: a simple listener loads, waits at the barrier, then applies what it loaded",
                reloaded.equals(List.of("load", "barrier", "apply data")));

        List<HolderLookup.Provider> made = new ArrayList<>();
        Identifier factoryId = id("selftest_factory");
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(factoryId, registries -> {
            made.add(registries);
            return simple;
        });
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(new IdentifiableResourceReloadListener() {
            @Override
            public Identifier getFabricId() {
                return id("selftest_after");
            }

            @Override
            public java.util.Collection<Identifier> getFabricDependencies() {
                return List.of(factoryId);
            }

            @Override
            public CompletableFuture<Void> reload(SharedState state, Executor prepare, PreparationBarrier b, Executor apply) {
                return b.wait(null);
            }
        });
        Reloads.stash(RegistryAccess.EMPTY, FeatureFlags.VANILLA_SET);
        @SuppressWarnings("unchecked")
        List<PreparableReloadListener> listeners = (List<PreparableReloadListener>) Reloads.serverListeners(new ArrayList<PreparableReloadListener>());
        PreparableReloadListener.SharedState state = new PreparableReloadListener.SharedState(null);
        listeners.forEach(l -> l.prepareSharedState(state));
        check.accept("resource v0: a server reload's registries and features are in its shared state, set by the first listener",
                listeners.size() == 3 && state.get(ResourceLoader.REGISTRY_LOOKUP_KEY) == RegistryAccess.EMPTY
                        && state.get(ResourceLoader.FEATURE_FLAG_SET_KEY) == FeatureFlags.VANILLA_SET
                        && listeners.get(2) instanceof IdentifiableResourceReloadListener after && after.getFabricId().equals(id("selftest_after")));
        reloaded.clear();
        listeners.get(1).reload(state, Runnable::run, barrier, Runnable::run).join();
        check.accept("resource v0: a listener made per reload gets the reload's registries",
                made.equals(List.of(RegistryAccess.EMPTY)) && reloaded.equals(List.of("load", "barrier", "apply data")));
    }

    @SuppressWarnings("unchecked")
    private static <T> Registry<T> notMapped(Registry<T> mapped) {
        return (Registry<T>) java.lang.reflect.Proxy.newProxyInstance(SelfTestPleats.class.getClassLoader(), new Class<?>[] {Registry.class},
                (proxy, method, args) -> method.invoke(mapped, args));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("miracle", path);
    }

    /** A selection of just a key (what the key selectors and vanilla look at). */
    private static BiomeSelectionContext selection(ResourceKey<Biome> key) {
        return new BiomeSelectionContext() {
            @Override
            public ResourceKey<Biome> getBiomeKey() {
                return key;
            }

            @Override
            public Biome getBiome() {
                return null;
            }

            @Override
            public Holder<Biome> getBiomeHolder() {
                return null;
            }

            @Override
            public RegistryAccess getRegistryAccess() {
                return RegistryAccess.EMPTY;
            }

            @Override
            public Optional<ResourceKey<Feature>> getFeatureKey(Feature feature) {
                return Optional.empty();
            }

            @Override
            public Optional<ResourceKey<PlacedFeature>> getPlacedFeatureKey(PlacedFeature feature) {
                return Optional.empty();
            }

            @Override
            public boolean validForStructure(ResourceKey<Structure> structure) {
                return false;
            }

            @Override
            public Optional<ResourceKey<Structure>> getStructureKey(Structure structure) {
                return Optional.empty();
            }

            @Override
            public boolean canGenerateIn(ResourceKey<LevelStem> dimension) {
                return false;
            }

            @Override
            public boolean hasTag(TagKey<Biome> tag) {
                return false;
            }
        };
    }

    private static boolean throwsWith(Runnable r, String part) {
        try {
            r.run();
            return false;
        } catch (RuntimeException e) {
            return String.valueOf(e.getMessage()).contains(part);
        }
    }

    private static boolean throwsAny(Runnable r) {
        try {
            r.run();
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }
}
