package io.github.hronosin.miracle.embroidery;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.recipe.v1.sync.ClientRecipeSynchronizedEvent;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.recipe.v1.sync.SynchronizedRecipes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.SkipPacketDecoderException;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeMap;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.stream.Stream;

/**
 * Recipes the server shares with the client, for Fabric API's recipe sync
 * ({@code RecipeSynchronization}, {@code SynchronizedRecipes}, {@code ClientRecipeSynchronizedEvent}),
 * as Fabric does it and on the wire as Fabric's: in the configuration phase, the client says which of
 * the serializers mods asked to sync it can read ({@code fabric:recipe_sync/supported_serializers});
 * as the server syncs its datapacks' contents to a player (joining, or after a reload), after every
 * listener of the default phase, it sends that player's client the recipes of those serializers
 * ({@code fabric:recipe_sync}), which the client keeps with its recipe container, sorted by id, and
 * tells {@code ClientRecipeSynchronizedEvent}. The server's own recipe manager answers with all its
 * recipes. Its hooks are what {@link Stitches} stitches: the client's configuration and recipe
 * container, the server's configuration payloads; the payloads travel through {@link Wire}.
 */
public final class Swatches {

    /** The phase of {@code SYNC_DATA_PACK_CONTENTS} the recipes are sent in: after the default one. */
    public static final Identifier PHASE = Identifier.fromNamespaceAndPath("fabric", "recipe_sync");

    private static final Set<RecipeSerializer<?>> SYNCED = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    /** What each connection's client said it can read (Fabric keeps it on the Connection). */
    private static final Map<Connection, Set<RecipeSerializer<?>>> READABLE = Collections.synchronizedMap(new WeakHashMap<>());
    /** The client's synced recipes, kept with each recipe container (Fabric's field on ClientRecipeContainer). */
    private static final Map<Object, SynchronizedRecipes> CONTAINERS = Collections.synchronizedMap(new WeakHashMap<>());
    /** The server's recipe managers' recipes, all of them (Fabric's field on RecipeManager, made as it's made). */
    private static final Map<RecipeManager, SynchronizedRecipes> MANAGERS = Collections.synchronizedMap(new WeakHashMap<>());

    private static boolean wired;

    private Swatches() {
    }

    // --- the payloads, Fabric's --------------------------------------------------------------------

    /** The serializers a client can read, by id ({@code fabric:recipe_sync/supported_serializers}). */
    public record Readable(Set<Identifier> synchronizedSerializers) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<Readable> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("fabric", "recipe_sync/supported_serializers"));
        public static final StreamCodec<FriendlyByteBuf, Readable> CODEC = StreamCodec.composite(
                ByteBufCodecs.collection(HashSet::new, Identifier.STREAM_CODEC, 8192), Readable::synchronizedSerializers, Readable::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The recipes of each synced serializer the client can read ({@code fabric:recipe_sync}). */
    public record Shared(List<Entry> entries) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<Shared> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("fabric", "recipe_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Shared> CODEC =
                Entry.CODEC.apply(ByteBufCodecs.list()).map(Shared::new, Shared::entries);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One serializer's recipes: its id, how many, then each one's key and the serializer's own encoding of it. */
    public record Entry(RecipeSerializer<?> serializer, List<RecipeHolder<?>> recipes) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.ofMember(Entry::write, Entry::read);

        @SuppressWarnings("deprecation")                // the stream codec Fabric's sync writes with, still the game's
        private static Entry read(RegistryFriendlyByteBuf buf) {
            Identifier id = buf.readIdentifier();
            RecipeSerializer<?> serializer = BuiltInRegistries.RECIPE_SERIALIZER.getValue(id);
            if (serializer == null || !SYNCED.contains(serializer)) {
                throw new SkipPacketDecoderException("Tried syncing unsupported packet serializer '" + id + "'!");
            }
            int n = buf.readVarInt();
            List<RecipeHolder<?>> recipes = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                ResourceKey<Recipe<?>> key = buf.readResourceKey(Registries.RECIPE);
                Recipe<?> recipe = (Recipe<?>) serializer.streamCodec().decode(buf);
                recipes.add(new RecipeHolder<>(key, recipe));
            }
            return new Entry(serializer, recipes);
        }

        @SuppressWarnings({"unchecked", "rawtypes", "deprecation"})
        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeIdentifier(BuiltInRegistries.RECIPE_SERIALIZER.getKey(serializer));
            buf.writeVarInt(recipes.size());
            StreamCodec codec = serializer.streamCodec();
            for (RecipeHolder<?> h : recipes) {
                buf.writeResourceKey(h.id());
                codec.encode(buf, h.value());
            }
        }
    }

    // --- what the API asks ---------------------------------------------------------------------------

    /** {@code RecipeSynchronization.synchronizeRecipeSerializer}: one more serializer whose recipes go to the client. */
    public static void synchronize(RecipeSerializer<?> serializer) {
        wire();
        SYNCED.add(serializer);
    }

    /**
     * The payloads registered and the server's listener in its phase: once, the first time the API
     * is touched or a client meets a server (Fabric's initializers). The client's receiver is the client's.
     */
    public static synchronized void wire() {
        if (wired) {
            return;
        }
        wired = true;
        Wire.CONFIG_TO_SERVER.register(Readable.TYPE, Readable.CODEC);
        Wire.SERVER_CONFIG_HEARS.add(Readable.TYPE.id());
        Wire.PLAY_TO_CLIENT.register(Shared.TYPE, Shared.CODEC);
        Event<ServerLifecycleEvents.SyncDataPackContents> sync = ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS;
        sync.addPhaseOrdering(Event.DEFAULT_PHASE, PHASE);
        sync.register(PHASE, (player, joined) -> send(player));
    }

    /** The server's recipe manager's recipes, all of them; a client container's, those the server sent; else none. */
    public static SynchronizedRecipes of(Object access) {
        if (access instanceof RecipeManager m) {
            return MANAGERS.computeIfAbsent(m, k -> Synced.of(k.getRecipes()));
        }
        SynchronizedRecipes s = CONTAINERS.get(access);
        return s == null ? Synced.EMPTY : s;
    }

    /** {@code FabricRecipeManager.getAllOfType}: the manager's recipe map's, as the game keeps them. */
    @SuppressWarnings("unchecked")
    public static <I extends RecipeInput, T extends Recipe<I>> Collection<RecipeHolder<T>> allOfType(RecipeManager m, RecipeType<T> type) {
        return map(m).byType(type);
    }

    /** {@code FabricRecipeManager.getAllMatches}: the manager's recipe map's matches, as the game finds them. */
    public static <I extends RecipeInput, T extends Recipe<I>> Stream<RecipeHolder<T>> allMatches(RecipeManager m, RecipeType<T> type,
                                                                                                    I input, Level level) {
        return map(m).getRecipesFor(type, input, level);
    }

    private static final Field RECIPES;

    static {
        try {
            RECIPES = RecipeManager.class.getDeclaredField("recipes");
            RECIPES.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Miracle Embroidery: the game's RecipeManager has no recipes", e);
        }
    }

    private static RecipeMap map(RecipeManager m) {
        try {
            return (RecipeMap) RECIPES.get(m);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    // --- the server ----------------------------------------------------------------------------------

    /**
     * A payload a client sent while configuring ({@code ServerCommonPacketListenerImpl.handleCustomPayload}):
     * true when it was the serializers it can read, kept for its connection, as Fabric's receiver keeps them.
     */
    static boolean configured(Object listener, Object packet) {
        if (!(listener instanceof net.minecraft.server.network.ServerConfigurationPacketListenerImpl)
                || !(((ServerboundCustomPayloadPacket) packet).payload() instanceof Readable r)) {
            return false;
        }
        Set<RecipeSerializer<?>> readable = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Identifier id : r.synchronizedSerializers()) {
            BuiltInRegistries.RECIPE_SERIALIZER.getOptional(id).ifPresent(readable::add);
        }
        READABLE.put(connection(listener), readable);
        return true;
    }

    /** Whether the server sends recipes to a client that said it hears these (Fabric's {@code ServerPlayNetworking.canSend}). */
    static boolean sends(Set<Identifier> clientHears) {
        return clientHears.contains(Shared.TYPE.id());
    }

    /** Whether the client says what it reads to a server it may send these to (Fabric's {@code ClientConfigurationNetworking.canSend}). */
    static boolean answers(java.util.function.Predicate<Identifier> canSend) {
        return canSend.test(Readable.TYPE.id());
    }

    /** {@code SYNC_DATA_PACK_CONTENTS}, in its phase: the player's client gets the recipes it can read, if any. */
    static void send(ServerPlayer player) {
        if (!sends(Wire.playerHears(player.connection))) {
            return;                                     // a client that didn't say it hears the sync (Fabric's canSend)
        }
        Set<RecipeSerializer<?>> readable = READABLE.getOrDefault(connection(player.connection), Set.of());
        if (readable.isEmpty()) {
            return;                                     // a client that said nothing (the game's, or one without the sync)
        }
        Map<RecipeSerializer<?>, List<RecipeHolder<?>>> bySerializer = new IdentityHashMap<>();
        for (RecipeHolder<?> h : player.level().recipeAccess().getRecipes()) {
            RecipeSerializer<?> s = h.value().getSerializer();
            if (SYNCED.contains(s)) {
                bySerializer.computeIfAbsent(s, k -> new ArrayList<>()).add(h);
            }
        }
        List<Entry> entries = new ArrayList<>();
        for (RecipeSerializer<?> s : readable) {
            List<RecipeHolder<?>> recipes = bySerializer.get(s);
            if (recipes != null && !recipes.isEmpty()) {
                entries.add(new Entry(s, recipes));
            }
        }
        if (!entries.isEmpty()) {
            player.connection.send(new net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket(new Shared(entries)));
        }
    }

    private static final Field CONNECTION;

    static {
        try {
            CONNECTION = net.minecraft.server.network.ServerCommonPacketListenerImpl.class.getDeclaredField("connection");
            CONNECTION.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Miracle Embroidery: the game's ServerCommonPacketListenerImpl has no connection", e);
        }
    }

    private static Connection connection(Object listener) {
        try {
            return (Connection) CONNECTION.get(listener);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    // --- the recipes, as Fabric's SynchronizedRecipesImpl keeps them ---------------------------------

    /** Recipes by type and by key, in the order given. */
    record Synced(Multimap<RecipeType<?>, RecipeHolder<?>> byType, Map<ResourceKey<Recipe<?>>, RecipeHolder<?>> byKey)
            implements SynchronizedRecipes {

        static final Synced EMPTY = of(List.of());

        static Synced of(Iterable<RecipeHolder<?>> recipes) {
            List<RecipeHolder<?>> all = new ArrayList<>();
            recipes.forEach(all::add);
            ImmutableMultimap.Builder<RecipeType<?>, RecipeHolder<?>> types = ImmutableMultimap.builder();
            ImmutableMap.Builder<ResourceKey<Recipe<?>>, RecipeHolder<?>> keys = ImmutableMap.builder();
            for (RecipeHolder<?> h : all) {
                types.put(h.value().getType(), h);
            }
            for (RecipeHolder<?> h : all) {
                keys.put(h.id(), h);
            }
            return new Synced(types.build(), keys.build());
        }

        @Override
        public <I extends RecipeInput, T extends Recipe<I>> Stream<RecipeHolder<T>> getAllMatches(RecipeType<T> type, I input, Level level) {
            return input.isEmpty() ? Stream.empty() : this.getAllOfType(type).stream().filter(h -> h.value().matches(input, level));
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public <I extends RecipeInput, T extends Recipe<I>> Collection<RecipeHolder<T>> getAllOfType(RecipeType<T> type) {
            return (Collection) byType.get(type);
        }

        @Override
        public <I extends RecipeInput, T extends Recipe<I>> Optional<RecipeHolder<T>> getFirstMatch(RecipeType<T> type, I input, Level level) {
            return getAllMatches(type, input, level).findFirst();
        }

        @Override
        public RecipeHolder<?> get(ResourceKey<Recipe<?>> key) {
            return byKey.get(key);
        }

        @Override
        public Collection<RecipeHolder<?>> recipes() {
            return byKey.values();
        }
    }

    // --- the client: loaded only on a client ---------------------------------------------------------

    static final class Client {
        private Client() {
        }

        private static boolean wired;

        static synchronized void wire() {
            Swatches.wire();
            if (!wired) {
                wired = true;
                ClientPlayNetworking.registerGlobalReceiver(Shared.TYPE, (payload, context) -> received(payload, context.client()));
            }
        }

        /**
         * {@code ClientConfigurationPacketListenerImpl.handleSelectKnownPacks}, at its end: the client
         * says which synced serializers it reads, when there are any (Fabric's then).
         */
        static void configuring(Object listener) {
            wire();
            if (!answers(id -> Wire.Client.canSend(listener, id))) {
                return;                                 // a server that didn't say it hears it (Fabric's canSend)
            }
            Set<Identifier> ids = new LinkedHashSet<>();
            synchronized (SYNCED) {
                for (RecipeSerializer<?> s : SYNCED) {
                    ids.add(BuiltInRegistries.RECIPE_SERIALIZER.getKey(s));
                }
            }
            if (!ids.isEmpty()) {
                ((net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl) listener).send(new ServerboundCustomPayloadPacket(new Readable(ids)));
            }
        }

        /** The server's recipes: kept with the recipe container, sorted by id, and told. */
        static void received(Shared payload, Minecraft client) {
            SynchronizedRecipes recipes;
            if (payload.entries().isEmpty()) {
                recipes = Synced.EMPTY;
            } else {
                List<RecipeHolder<?>> all = new ArrayList<>();
                for (Entry e : payload.entries()) {
                    all.addAll(e.recipes());
                }
                all.sort(Comparator.comparing(h -> h.id().identifier()));
                recipes = Synced.of(all);
            }
            ClientPacketListener listener = client.player.connection;
            CONTAINERS.put(listener.recipes(), recipes);
            ClientRecipeSynchronizedEvent.EVENT.invoker().onRecipesSynchronized(client, recipes);
        }

        private static SynchronizedRecipes kept;

        /** {@code handleUpdateRecipes}, first thing: the synced recipes of the container it's about to replace. */
        static void replacing(Object listener) {
            kept = of(((ClientPacketListener) listener).recipes());
        }

        /** {@code handleUpdateRecipes}, at its end: the synced recipes go on to the new container, as Fabric's. */
        static void replaced(Object listener) {
            if (kept != null) {
                CONTAINERS.put(((ClientPacketListener) listener).recipes(), kept);
                kept = null;
            }
        }
    }
}
