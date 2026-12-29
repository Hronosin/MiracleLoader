package io.github.hronosin.miracle.embroidery;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.serialization.JsonOps;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagEntry;
import net.minecraft.tags.TagFile;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StrictJsonParser;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Tags as the client reads them itself (Fabric's client tags): the {@code data/<ns>/tags/...}
 * files of the game and of every mod together, once a tag. Fabric's {@code fabric:remove} in them
 * is taken too.
 */
public final class Labels {

    /** A tag by the files: all that's in it, what they take out, and the ids and tags it names itself. */
    public record Label(Set<Identifier> all, Set<Identifier> out, Set<Identifier> ids, Set<TagKey<?>> tags) {
    }

    private static final Label NONE = new Label(Set.of(), Set.of(), Set.of(), Set.of());
    private static final Map<TagKey<?>, Label> READ = new ConcurrentHashMap<>();
    /** The tags being read on this thread: one that comes back to itself is empty there, not endless. */
    private static final ThreadLocal<Set<TagKey<?>>> READING = ThreadLocal.withInitial(LinkedHashSet::new);

    private Labels() {
    }

    public static Label read(TagKey<?> tag) {
        Label l = READ.get(tag);
        if (l != null) {
            return l;
        }
        Set<TagKey<?>> reading = READING.get();
        if (!reading.add(tag)) {
            return NONE;
        }
        try {
            l = files(tag);
        } finally {
            reading.remove(tag);
        }
        if (reading.isEmpty()) {
            READ.put(tag, l);                   // one read inside another may lack what went in circles
        }
        return l;
    }

    private static Label files(TagKey<?> tag) {
        List<TagEntry> in = new java.util.ArrayList<>();
        List<TagEntry> out = new java.util.ArrayList<>();
        String file = "data/" + tag.location().getNamespace() + "/" + Registries.tagsDirPath(tag.registry()) + "/"
                + tag.location().getPath() + ".json";
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            Path path = mod.findPath(file).orElse(null);
            if (path == null) {
                continue;
            }
            try (BufferedReader r = Files.newBufferedReader(path)) {
                JsonElement json = StrictJsonParser.parse(r);
                TagFile f = TagFile.CODEC.parse(JsonOps.INSTANCE, json).result().orElse(null);
                if (f == null) {
                    continue;
                }
                if (f.replace()) {
                    in.clear();
                    out.clear();
                }
                in.addAll(f.entries());
                if (json instanceof JsonObject o && o.has("fabric:remove")) {
                    TagEntry.CODEC.listOf().parse(JsonOps.INSTANCE, o.get("fabric:remove")).result().ifPresent(out::addAll);
                }
            } catch (IOException | JsonParseException e) {
                System.err.println("[Embroidery] Can't read the tag " + tag.location() + " of " + mod.getMetadata().getId() + ": " + e);
            }
        }
        Set<Identifier> all = new LinkedHashSet<>();
        Set<Identifier> gone = new LinkedHashSet<>();
        Set<Identifier> ids = new LinkedHashSet<>();
        Set<TagKey<?>> tags = new LinkedHashSet<>();
        build(in, id -> ids.add(id), id -> {
            TagKey<?> t = TagKey.create(tag.registry(), id);
            tags.add(t);
            return read(t).all();
        }, all::add);
        build(out, id -> { }, id -> read(TagKey.create(tag.registry(), id)).all(), id -> {
            all.remove(id);
            gone.add(id);
        });
        tags.remove(tag);
        return new Label(Collections.unmodifiableSet(all), Collections.unmodifiableSet(gone), Collections.unmodifiableSet(ids),
                Collections.unmodifiableSet(tags));
    }

    private static void build(List<TagEntry> entries, Consumer<Identifier> named,
                              java.util.function.Function<Identifier, Collection<Identifier>> within, Consumer<Identifier> each) {
        for (TagEntry e : entries) {
            e.build(new TagEntry.Lookup<Identifier>() {
                @Override
                public Identifier element(Identifier id, boolean required) {
                    named.accept(id);
                    return id;
                }

                @Override
                public Collection<Identifier> tag(Identifier id) {
                    return within.apply(id);
                }
            }, each);
        }
    }

    /** The registry a tag is of, the world's own first; empty when nothing here has it. */
    @SuppressWarnings("unchecked")
    private static <T> Optional<Registry<T>> registry(TagKey<T> tag) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null) {
            Optional<? extends Registry<T>> r = mc.level.registryAccess().lookup(tag.registry());
            if (r.isPresent()) {
                return Optional.of(r.get());
            }
        }
        return (Optional<Registry<T>>) (Optional<?>) BuiltInRegistries.REGISTRY.getOptional(tag.registry().identifier());
    }

    public static <T> Optional<Holder<T>> holder(TagKey<T> tag, T entry) {
        return registry(tag).flatMap(r -> r.getResourceKey(entry).map(k -> (Holder<T>) r.getOrThrow(k)));
    }

    /** Whether it's in the tag, or in one within it: each by the server's when it has it, else by the files. */
    @SuppressWarnings("unchecked")
    public static <T> boolean in(TagKey<T> tag, Holder<T> holder, Set<TagKey<?>> asked) {
        if (!asked.add(tag)) {
            return false;
        }
        if (registry(tag).flatMap(r -> r.get(tag)).isPresent()) {
            return holder.is(tag);
        }
        ResourceKey<T> key = holder.unwrapKey().orElse(null);
        if (key == null) {
            return false;
        }
        Label l = read(tag);
        if (l.out().contains(key.identifier())) {
            return false;
        }
        if (l.ids().contains(key.identifier())) {
            return true;
        }
        for (TagKey<?> t : l.tags()) {
            if (in((TagKey<T>) t, holder, asked)) {
                return true;
            }
        }
        return false;
    }
}
