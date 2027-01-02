package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.toolchain.Canon;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.fabric.api.resource.v1.reloader.ResourceReloaderKeys;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ReloadableResourceManager;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Mods' reload listeners: the client's join its resource manager's, the server's its data's; after
 * the game's, unless ordered otherwise ({@code addListenerOrdering}, by the ids of mods' listeners
 * and of the game's own, {@code ResourceReloaderKeys}).
 */
public final class Reloads implements ResourceLoader {

    private static final Reloads CLIENT = new Reloads();
    private static final Reloads SERVER = new Reloads();

    /** The game's own listeners, by their class's simple name. */
    private static final Map<String, Identifier> GAME = Map.ofEntries(
            Map.entry("BlockEntityRenderDispatcher", ResourceReloaderKeys.Client.BLOCK_ENTITY_RENDER_DISPATCHER),
            Map.entry("CloudRenderer", ResourceReloaderKeys.Client.CLOUD_RENDERER),
            Map.entry("EquipmentAssetManager", ResourceReloaderKeys.Client.EQUIPMENT_ASSETS),
            Map.entry("EntityRenderDispatcher", ResourceReloaderKeys.Client.ENTITY_RENDER_DISPATCHER),
            Map.entry("DryFoliageColorReloadListener", ResourceReloaderKeys.Client.DRY_FOLIAGE_COLOR),
            Map.entry("FoliageColorReloadListener", ResourceReloaderKeys.Client.FOLIAGE_COLOR),
            Map.entry("FontManager", ResourceReloaderKeys.Client.FONTS),
            Map.entry("GameRenderer", ResourceReloaderKeys.Client.GAME_RENDERER),
            Map.entry("GrassColorReloadListener", ResourceReloaderKeys.Client.GRASS_COLOR),
            Map.entry("AtlasManager", ResourceReloaderKeys.Client.ATLAS),
            Map.entry("LanguageManager", ResourceReloaderKeys.Client.LANGUAGES),
            Map.entry("ModelManager", ResourceReloaderKeys.Client.MODELS),
            Map.entry("ParticleResources", ResourceReloaderKeys.Client.PARTICLES),
            Map.entry("ShaderManager", ResourceReloaderKeys.Client.SHADERS),
            Map.entry("SoundManager", ResourceReloaderKeys.Client.SOUNDS),
            Map.entry("SplashManager", ResourceReloaderKeys.Client.SPLASH_TEXTS),
            Map.entry("TextureManager", ResourceReloaderKeys.Client.TEXTURES),
            Map.entry("WaypointStyleManager", ResourceReloaderKeys.Client.WAYPOINT_STYLE),
            Map.entry("ServerFunctionLibrary", ResourceReloaderKeys.Server.FUNCTIONS));

    private final Map<Identifier, PreparableReloadListener> listeners = new LinkedHashMap<>();
    private final List<Identifier[]> orderings = new ArrayList<>();

    /** A loader of its own: for the self-test. */
    Reloads() {
    }

    public static ResourceLoader of(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? CLIENT : SERVER;
    }

    @Override
    public synchronized void registerReloadListener(Identifier id, PreparableReloadListener listener) {
        if (listeners.containsKey(id)) {
            throw new IllegalArgumentException("A reload listener " + id + " is there already");
        }
        listeners.put(id, java.util.Objects.requireNonNull(listener, "listener"));
    }

    @Override
    public synchronized void addListenerOrdering(Identifier first, Identifier second) {
        if (first.equals(second)) {
            throw new IllegalArgumentException("A reload listener can't come before itself: " + first);
        }
        orderings.add(new Identifier[] {first, second});
    }

    /**
     * {@code current} (the game's listeners, and maybe mods' already among them) and the mods',
     * in order: the game's as they are, between {@code BEFORE_VANILLA} and {@code AFTER_VANILLA};
     * a mod's after {@code AFTER_VANILLA} unless ordered before something of the game's (then
     * where its orderings put it, else as early as it can); each
     * ordering kept. Ties go to the order they came in; a cycle leaves the mods' after the game's.
     */
    synchronized List<PreparableReloadListener> order(List<PreparableReloadListener> current) {
        Map<PreparableReloadListener, Identifier> mods = new IdentityHashMap<>();
        listeners.forEach((id, l) -> mods.put(l, id));
        List<Identifier> nodes = new ArrayList<>();
        Map<Identifier, PreparableReloadListener> byId = new HashMap<>();
        nodes.add(ResourceReloaderKeys.BEFORE_VANILLA);
        List<Identifier> game = new ArrayList<>();
        for (PreparableReloadListener l : current) {
            if (mods.containsKey(l)) {
                continue;
            }
            Identifier id = GAME.getOrDefault(l.getClass().getSimpleName(),
                    Identifier.fromNamespaceAndPath("miracle", "listener/" + game.size() + "/" + l.getClass().getSimpleName().toLowerCase()));
            while (byId.containsKey(id)) {
                id = Identifier.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "_");
            }
            byId.put(id, l);
            game.add(id);
            nodes.add(id);
        }
        nodes.add(ResourceReloaderKeys.AFTER_VANILLA);
        listeners.forEach((id, l) -> {
            byId.put(id, l);
            nodes.add(id);
        });
        Map<Identifier, List<Identifier>> after = new HashMap<>();
        Map<Identifier, Integer> waiting = new HashMap<>();
        nodes.forEach(n -> waiting.put(n, 0));
        java.util.function.BiConsumer<Identifier, Identifier> edge = (a, b) -> {
            after.computeIfAbsent(a, k -> new ArrayList<>()).add(b);
            waiting.merge(b, 1, Integer::sum);
        };
        Identifier previous = ResourceReloaderKeys.BEFORE_VANILLA;
        for (Identifier g : game) {
            edge.accept(previous, g);
            previous = g;
        }
        edge.accept(previous, ResourceReloaderKeys.AFTER_VANILLA);
        for (Identifier mod : listeners.keySet()) {
            boolean beforeGame = orderings.stream().anyMatch(o -> o[0].equals(mod)
                    && (game.contains(o[1]) || o[1].equals(ResourceReloaderKeys.BEFORE_VANILLA) || o[1].equals(ResourceReloaderKeys.AFTER_VANILLA)));
            if (!beforeGame) {
                edge.accept(ResourceReloaderKeys.AFTER_VANILLA, mod);   // else only its orderings place it
            }
        }
        for (Identifier[] o : orderings) {
            if (waiting.containsKey(o[0]) && waiting.containsKey(o[1])) {
                edge.accept(o[0], o[1]);
            }
        }
        Map<Identifier, Integer> rank = new HashMap<>();
        for (int i = 0; i < nodes.size(); i++) {
            rank.put(nodes.get(i), i);
        }
        PriorityQueue<Identifier> ready = new PriorityQueue<>(java.util.Comparator.comparingInt(rank::get));
        waiting.forEach((n, w) -> {
            if (w == 0) {
                ready.add(n);
            }
        });
        List<PreparableReloadListener> out = new ArrayList<>();
        int placed = 0;
        while (!ready.isEmpty()) {
            Identifier n = ready.poll();
            placed++;
            PreparableReloadListener l = byId.get(n);
            if (l != null) {
                out.add(l);
            }
            for (Identifier next : after.getOrDefault(n, List.of())) {
                if (waiting.merge(next, -1, Integer::sum) == 0) {
                    ready.add(next);
                }
            }
        }
        if (placed < nodes.size()) {
            io.github.hronosin.miracle.Log.warn("Miracle Embroidery: the reload listeners' orderings go round in a circle;"
                    + " the mods' listeners go after the game's, as registered.");
            out.clear();
            for (Identifier g : game) {
                out.add(byId.get(g));
            }
            out.addAll(listeners.values());
        }
        return out;
    }

    /** A resource manager about to reload: a client one's listeners, the mods' among them, in order. */
    @SuppressWarnings("unchecked")
    static void beforeReload(Object manager) {
        ReloadableResourceManager m = (ReloadableResourceManager) manager;
        if (Reach.type(m) != PackType.CLIENT_RESOURCES) {
            return;
        }
        List<PreparableReloadListener> list = Reach.listeners(m);
        List<PreparableReloadListener> ordered = CLIENT.order(list);
        list.clear();
        list.addAll(ordered);
    }

    /** The registries and features of the server reload being set up on this thread (Fabric's SetupMarkerResourceReloader's). */
    private static final ThreadLocal<Object[]> RELOADING = new ThreadLocal<>();

    /** A server reload is being set up on this thread: its registries (with their tags) and features kept for its listeners. */
    static void serverReloading(Object loadResult, Object features) {
        stash(((net.minecraft.server.ReloadableServerRegistries.LoadResult) loadResult).lookupWithUpdatedTags(),
                (net.minecraft.world.flag.FeatureFlagSet) features);
    }

    static void stash(net.minecraft.core.HolderLookup.Provider registries, net.minecraft.world.flag.FeatureFlagSet features) {
        RELOADING.set(new Object[] {registries, features});
    }

    /**
     * The server's data listeners, with the mods' in order; first, one that puts the reload's
     * registries and features into its shared state ({@code ResourceLoader.REGISTRY_LOOKUP_KEY},
     * {@code FEATURE_FLAG_SET_KEY}), as Fabric's marker does.
     */
    @SuppressWarnings("unchecked")
    static Object serverListeners(Object list) {
        Object[] reloading = RELOADING.get();
        RELOADING.remove();
        if (SERVER.listeners.isEmpty()) {
            return list;
        }
        List<PreparableReloadListener> ordered = new ArrayList<>(SERVER.order((List<PreparableReloadListener>) list));
        if (reloading != null) {
            ordered.addFirst(new Marker((net.minecraft.core.HolderLookup.Provider) reloading[0], (net.minecraft.world.flag.FeatureFlagSet) reloading[1]));
        }
        return ordered;
    }

    /** What sets a server reload's shared state up for the listeners after it; reloads nothing itself. */
    private record Marker(net.minecraft.core.HolderLookup.Provider registries, net.minecraft.world.flag.FeatureFlagSet features)
            implements PreparableReloadListener {
        @Override
        public void prepareSharedState(SharedState state) {
            state.set(ResourceLoader.REGISTRY_LOOKUP_KEY, registries);
            state.set(ResourceLoader.FEATURE_FLAG_SET_KEY, features);
        }

        @Override
        public java.util.concurrent.CompletableFuture<Void> reload(SharedState state, java.util.concurrent.Executor prepare,
                                                                  PreparationBarrier barrier, java.util.concurrent.Executor apply) {
            return barrier.wait(null);
        }
    }

    private static final Map<PackType, net.fabricmc.fabric.api.resource.ResourceManagerHelper> HELPERS = new java.util.EnumMap<>(PackType.class);

    /** Fabric's resource loader v0 helper for {@code type}: each call goes to v1's loader, as in Fabric's ResourceManagerHelperImpl. */
    public static synchronized net.fabricmc.fabric.api.resource.ResourceManagerHelper helper(PackType type) {
        return HELPERS.computeIfAbsent(type, Helper::new);
    }

    /** Fabric's ResourceManagerHelperImpl. */
    private static final class Helper implements net.fabricmc.fabric.api.resource.ResourceManagerHelper {
        private final ResourceLoader loader;

        Helper(PackType type) {
            this.loader = ResourceLoader.get(type);
        }

        @Override
        public void registerReloadListener(net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener listener) {
            loader.registerReloadListener(listener.getFabricId(), listener);
            listener.getFabricDependencies().forEach(dependency -> loader.addListenerOrdering(dependency, listener.getFabricId()));
        }

        @Override
        public void registerReloadListener(Identifier identifier,
                                           java.util.function.Function<net.minecraft.core.HolderLookup.Provider,
                                                   net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener> factory) {
            java.util.Objects.requireNonNull(factory);
            loader.registerReloadListener(identifier, new PreparableReloadListener() {
                @Override
                public java.util.concurrent.CompletableFuture<Void> reload(SharedState state, java.util.concurrent.Executor prepare,
                                                                          PreparationBarrier barrier, java.util.concurrent.Executor apply) {
                    net.minecraft.core.HolderLookup.Provider registries = state.get(ResourceLoader.REGISTRY_LOOKUP_KEY);
                    return factory.apply(registries).reload(state, prepare, barrier, apply);
                }
            });
        }
    }

    /**
     * A mod's built-in pack: always on ({@code ALWAYS_ENABLED}), or in the resource pack menu, on
     * the first time it's seen ({@code DEFAULT_ENABLED}) or off ({@code NORMAL}); false without the
     * folder, or (in the menu) without its {@code pack.mcmeta}.
     */
    public static boolean builtinPack(Identifier id, String subPath, ModContainer container, Component name, PackActivationType activation) {
        Path root = container.findPath(subPath).orElse(null);
        if (root == null || !Files.isDirectory(root)) {
            return false;
        }
        if (activation == PackActivationType.ALWAYS_ENABLED) {
            Canon.add(id.toString(), name, root);
        } else if (Files.isRegularFile(root.resolve("pack.mcmeta"))) {
            Canon.offer(id.toString(), name, root, activation == PackActivationType.DEFAULT_ENABLED);
        } else {
            return false;
        }
        return true;
    }

    private static final class Reach {
        private static final Field TYPE;
        private static final Field LISTENERS;

        static {
            try {
                TYPE = ReloadableResourceManager.class.getDeclaredField("type");
                TYPE.setAccessible(true);
                LISTENERS = ReloadableResourceManager.class.getDeclaredField("listeners");
                LISTENERS.setAccessible(true);
            } catch (NoSuchFieldException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        static PackType type(ReloadableResourceManager m) {
            try {
                return (PackType) TYPE.get(m);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }

        @SuppressWarnings("unchecked")
        static List<PreparableReloadListener> listeners(ReloadableResourceManager m) {
            try {
                return (List<PreparableReloadListener>) LISTENERS.get(m);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
