package net.fabricmc.fabric.api.tag.client.v1;

import io.github.hronosin.miracle.embroidery.Labels;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

import java.util.Objects;
import java.util.Set;

/**
 * Miracle Embroidery's stand-in for Fabric API's: tags a client reads itself, from the game's and
 * the mods' files, for a server that has none of that name.
 */
public final class ClientTags {

    private ClientTags() {
    }

    /** Everything in the tag as the files here have it, tags within it opened up; empty when none has it. */
    public static Set<Identifier> getOrCreateLocalTag(TagKey<?> tagKey) {
        return Labels.read(tagKey).all();
    }

    /** Whether {@code entry} is in the tag: the server's when it has the tag, else the files' here. */
    public static <T> boolean isInWithLocalFallback(TagKey<T> tagKey, T entry) {
        Objects.requireNonNull(tagKey);
        Objects.requireNonNull(entry);
        return Labels.holder(tagKey, entry).map(h -> isInWithLocalFallback(tagKey, h)).orElse(false);
    }

    public static <T> boolean isInWithLocalFallback(TagKey<T> tagKey, Holder<T> holder) {
        return Labels.in(Objects.requireNonNull(tagKey), Objects.requireNonNull(holder), new java.util.HashSet<>());
    }

    /** Whether it's in the tag by the files here alone. */
    public static <T> boolean isInLocal(TagKey<T> tagKey, ResourceKey<T> resourceKey) {
        Objects.requireNonNull(tagKey);
        Objects.requireNonNull(resourceKey);
        return tagKey.registry().identifier().equals(resourceKey.registry())
                && getOrCreateLocalTag(tagKey).contains(resourceKey.identifier());
    }
}
