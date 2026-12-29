package io.github.hronosin.miracle.embroidery;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.hronosin.miracle.rgct.Redirect;
import net.fabricmc.fabric.api.resource.conditions.v1.FabricOverlayMetadataSection;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditionType;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceManagerRegistryLoadTask;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import org.slf4j.Logger;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fabric's resource conditions (since Embroidery 0.22): a resource whose JSON says
 * {@code "fabric:load_conditions"} is loaded only when they hold, as if its file weren't there
 * otherwise; a pack's {@code "fabric:overlays"} are laid over when theirs do. Data asks for them,
 * not code, so they work whenever a Fabric mod is there.
 */
public final class Provisos {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<Identifier, ResourceConditionType<?>> TYPES = new ConcurrentHashMap<>();

    /** What a resource left out is parsed to, so that nothing is said of it. */
    private static final Object LEFT_OUT = new Object();

    /** The features of the server resources being loaded: the game doesn't hand them down to where files are read. */
    private static volatile FeatureFlagSet features;

    /** The registry file this thread is loading: where its registry's other files are, and whether it's left out. */
    private static final class Reading {
        ResourceManager resources;
        boolean leftOut;
    }

    private static final ThreadLocal<Reading> READING = ThreadLocal.withInitial(Reading::new);

    private static final ResourceConditionType<Always> TRUE = own("true", MapCodec.unit(new Always()));
    private static final ResourceConditionType<Never> FALSE = own("false", MapCodec.unit(new Never()));
    private static final ResourceConditionType<Not> NOT = own("not", RecordCodecBuilder.mapCodec(i -> i.group(
            ResourceCondition.CODEC.fieldOf("value").forGetter(Not::condition)).apply(i, Not::new)));
    private static final ResourceConditionType<And> AND = own("and", RecordCodecBuilder.mapCodec(i -> i.group(
            ResourceCondition.CODEC.listOf().fieldOf("values").forGetter(And::conditions)).apply(i, And::new)));
    private static final ResourceConditionType<Or> OR = own("or", RecordCodecBuilder.mapCodec(i -> i.group(
            ResourceCondition.CODEC.listOf().fieldOf("values").forGetter(Or::conditions)).apply(i, Or::new)));
    private static final ResourceConditionType<AllMods> ALL_MODS = own("all_mods_loaded", RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.STRING.listOf().fieldOf("values").forGetter(AllMods::modIds)).apply(i, AllMods::new)));
    private static final ResourceConditionType<AnyMods> ANY_MODS = own("any_mods_loaded", RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.STRING.listOf().fieldOf("values").forGetter(AnyMods::modIds)).apply(i, AnyMods::new)));
    private static final ResourceConditionType<Tags> TAGS = own("tags_populated", RecordCodecBuilder.mapCodec(i -> i.group(
            Identifier.CODEC.fieldOf("registry").orElse(Registries.ITEM.identifier()).forGetter(Tags::registry),
            Identifier.CODEC.listOf().fieldOf("values").forGetter(Tags::tags)).apply(i, Tags::new)));
    private static final ResourceConditionType<Features> FEATURES = own("features_enabled", RecordCodecBuilder.mapCodec(i -> i.group(
            Identifier.CODEC.listOf().fieldOf("features").forGetter(Features::features)).apply(i, Features::new)));
    private static final ResourceConditionType<Entries> ENTRIES = own("registry_contains", RecordCodecBuilder.mapCodec(i -> i.group(
            Identifier.CODEC.fieldOf("registry").orElse(Registries.ITEM.identifier()).forGetter(Entries::registry),
            Identifier.CODEC.listOf().fieldOf("values").forGetter(Entries::entries)).apply(i, Entries::new)));

    private Provisos() {
    }

    private static <T extends ResourceCondition> ResourceConditionType<T> own(String name, MapCodec<T> codec) {
        ResourceConditionType<T> type = ResourceConditionType.create(Identifier.fromNamespaceAndPath("fabric", name), codec);
        TYPES.put(type.id(), type);
        return type;
    }

    public static void register(ResourceConditionType<?> type) {
        if (TYPES.put(type.id(), type) != null) {
            throw new IllegalArgumentException("Duplicate resource condition registered with id " + type.id());
        }
    }

    public static ResourceConditionType<?> type(Identifier id) {
        return TYPES.get(id);
    }

    // --- where the game reads files ------------------------------------------------------------------

    /** ReloadableServerResources.loadResources, at its head. */
    static void features(Object enabled) {
        features = (FeatureFlagSet) enabled;
    }

    /** Whether {@code json} is loaded: true when it says no conditions, or ones that can't be read (said in the log, as Fabric does). */
    static boolean loads(Object json, Object ops, Object file) {
        if (!(json instanceof JsonObject o)) {
            return true;
        }
        JsonElement conditions = o.get(ResourceConditions.CONDITIONS_KEY);
        if (conditions == null) {
            return true;
        }
        DataResult<ResourceCondition> read = ResourceCondition.CONDITION_CODEC.parse(JsonOps.INSTANCE, conditions);
        if (read.isError()) {
            LOGGER.error("Failed to parse resource conditions of {}, skipping: {}", file, read.error().orElseThrow().message());
            return true;
        }
        boolean holds = Proviso.holds(read.getOrThrow(), registries(ops));
        LOGGER.debug("{} {}", holds ? "Allowed" : "Rejected", file);
        return holds;
    }

    /** SimpleJsonResourceReloadListener.prepare, where it parses each file. */
    static Object parse(Object codec, Object ops, Object json, Object file, Redirect.Call3<Object, Object, Object, Object> original) {
        return loads(json, ops, ((Map.Entry<?, ?>) file).getKey()) ? original.call(codec, ops, json) : DataResult.success(LEFT_OUT);
    }

    /** ... and where it keeps what it parsed. */
    static boolean leftOut(Object parsed) {
        return parsed == LEFT_OUT;
    }

    /** ResourceManagerRegistryLoadTask, one file of a registry about to be read. */
    static void reading(Object task) {
        Reading r = READING.get();
        r.resources = Reach.resources(task);
        r.leftOut = false;
    }

    /** RegistryLoadTask.PendingRegistration.loadFromResource, where it parses the file: an error for one left out, which {@link #read} takes back. */
    static Object parseEntry(Object decoder, Object ops, Object json, Object key, Redirect.Call3<Object, Object, Object, Object> original) {
        if (loads(json, ops, key)) {
            return original.call(decoder, ops, json);
        }
        READING.get().leftOut = true;
        return DataResult.error(() -> "Disabled resource");
    }

    /** That file read: whether it's left out (its registration is then none at all). */
    static boolean read() {
        Reading r = READING.get();
        r.resources = null;
        return r.leftOut;
    }

    /** Pack.readPackMetadata: the overlays for this version, and Fabric's whose conditions hold. */
    static List<String> overlays(Object overlays, Object pack) {
        @SuppressWarnings("unchecked")
        List<String> game = (List<String>) overlays;
        FabricOverlayMetadataSection section;
        try {
            section = ((PackMetadataResources) pack).getMetadataSection(FabricOverlayMetadataSection.TYPE);
        } catch (IOException e) {
            throw Provisos.<RuntimeException>asIs(e);     // the game catches it, and leaves the pack out
        }
        if (section == null) {
            return game;
        }
        List<String> all = new ArrayList<>(game);
        for (FabricOverlayMetadataSection.Entry e : section.overlays()) {
            if (Proviso.holds(e.condition(), null)) {
                all.add(e.overlay());
            }
        }
        return List.copyOf(all);
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> E asIs(Throwable t) throws E {
        throw (E) t;
    }

    /** What {@code ops} finds registries with, or null when it's plain. */
    private static Object registries(Object ops) {
        return ops instanceof RegistryOps<?> r ? Reach.registries(r) : null;
    }

    // --- the conditions ------------------------------------------------------------------------------

    public record Always() implements Proviso {
        @Override
        public ResourceConditionType<?> getType() {
            return TRUE;
        }

        @Override
        public boolean met(Object registries) {
            return true;
        }
    }

    public record Never() implements Proviso {
        @Override
        public ResourceConditionType<?> getType() {
            return FALSE;
        }

        @Override
        public boolean met(Object registries) {
            return false;
        }
    }

    public record Not(ResourceCondition condition) implements Proviso {
        @Override
        public ResourceConditionType<?> getType() {
            return NOT;
        }

        @Override
        public boolean met(Object registries) {
            return !Proviso.holds(condition, registries);
        }
    }

    public record And(List<ResourceCondition> conditions) implements Proviso {
        @Override
        public ResourceConditionType<?> getType() {
            return AND;
        }

        @Override
        public boolean met(Object registries) {
            return conditions.stream().allMatch(c -> Proviso.holds(c, registries));
        }
    }

    public record Or(List<ResourceCondition> conditions) implements Proviso {
        @Override
        public ResourceConditionType<?> getType() {
            return OR;
        }

        @Override
        public boolean met(Object registries) {
            return conditions.stream().anyMatch(c -> Proviso.holds(c, registries));
        }
    }

    public record AllMods(List<String> modIds) implements Proviso {
        @Override
        public ResourceConditionType<?> getType() {
            return ALL_MODS;
        }

        @Override
        public boolean met(Object registries) {
            return modIds.stream().allMatch(FabricLoader.getInstance()::isModLoaded);
        }
    }

    public record AnyMods(List<String> modIds) implements Proviso {
        @Override
        public ResourceConditionType<?> getType() {
            return ANY_MODS;
        }

        @Override
        public boolean met(Object registries) {
            return modIds.stream().anyMatch(FabricLoader.getInstance()::isModLoaded);
        }
    }

    public record Tags(Identifier registry, List<Identifier> tags) implements Proviso {
        @Override
        public ResourceConditionType<?> getType() {
            return TAGS;
        }

        @Override
        public boolean met(Object registries) {
            if (registries == null) {
                LOGGER.warn("Can't retrieve registry {}, failing tags_populated resource condition check", registry);
                return false;
            }
            ResourceKey<Registry<Object>> key = ResourceKey.createRegistryKey(registry);
            var found = Proviso.registry(registries, key);
            return found.isPresent() ? tags.stream().allMatch(t -> found.get().get(TagKey.create(key, t)).isPresent()) : tags.isEmpty();
        }
    }

    public record Features(List<Identifier> features) implements Proviso {
        @Override
        public ResourceConditionType<?> getType() {
            return FEATURES;
        }

        @Override
        public boolean met(Object registries) {
            boolean[] unknown = {false};
            FeatureFlagSet asked = FeatureFlags.REGISTRY.fromNames(features, id -> {
                LOGGER.info("Found unknown feature {}, treating it as failure", id);
                unknown[0] = true;
            });
            if (unknown[0]) {
                return false;
            }
            FeatureFlagSet on = Provisos.features;
            if (on == null) {
                LOGGER.warn("Can't retrieve current features, failing features_enabled resource condition check.");
                return false;
            }
            return asked.isSubsetOf(on);
        }
    }

    public record Entries(Identifier registry, List<Identifier> entries) implements Proviso {
        @Override
        public ResourceConditionType<?> getType() {
            return ENTRIES;
        }

        @Override
        public boolean met(Object registries) {
            if (registries == null) {
                LOGGER.warn("Can't retrieve registry {}, failing registry_contains resource condition check", registry);
                return false;
            }
            ResourceKey<Registry<Object>> key = ResourceKey.createRegistryKey(registry);
            var found = Proviso.registry(registries, key);
            if (found.isEmpty()) {
                return entries.isEmpty();
            }
            // a registry still loading gives a reference for anything asked, there or not: its files tell
            ResourceManager files = found.get() instanceof HolderLookup<?> ? null : READING.get().resources;
            return entries.stream().allMatch(e -> files != null
                    ? files.getResource(FileToIdConverter.registry(key).idToFile(e)).isPresent()
                    : found.get().get(ResourceKey.create(key, e)).isPresent());
        }
    }

    /** The game's private fields, by their type: 26.4 names one otherwise. */
    private static final class Reach {
        private static final Field REGISTRIES = only(RegistryOps.class, null);
        private static final Field RESOURCES = only(ResourceManagerRegistryLoadTask.class, ResourceManager.class);

        private static Field only(Class<?> in, Class<?> type) {
            for (Field f : in.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && (type == null || f.getType() == type)) {
                    f.setAccessible(true);
                    return f;
                }
            }
            throw new IllegalStateException("Miracle Embroidery: " + in.getName() + " has no such field");
        }

        static Object registries(RegistryOps<?> ops) {
            return get(REGISTRIES, ops);
        }

        static ResourceManager resources(Object task) {
            return (ResourceManager) get(RESOURCES, task);
        }

        private static Object get(Field f, Object of) {
            try {
                return f.get(of);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
