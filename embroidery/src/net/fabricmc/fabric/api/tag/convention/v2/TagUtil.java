package net.fabricmc.fabric.api.tag.convention.v2;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

import java.util.Objects;
import java.util.Optional;

/** Miracle Embroidery's stand-in for Fabric API's: the tag namespaces, and whether an entry is in a tag. */
public final class TagUtil {
    public static final String C_TAG_NAMESPACE = "c";
    public static final String FABRIC_TAG_NAMESPACE = "fabric";

    private TagUtil() {
    }

    /** Whether {@code entry} is in {@code tagKey}, by the game's built-in registries. */
    public static <T> boolean isIn(TagKey<T> tagKey, T entry) {
        return isIn(null, tagKey, entry);
    }

    /**
     * Whether {@code entry} is in {@code tagKey}, by {@code registryAccess}'s registries (the
     * built-in ones when it's null); false for an entry the registry doesn't have.
     */
    @SuppressWarnings("unchecked")
    public static <T> boolean isIn(RegistryAccess registryAccess, TagKey<T> tagKey, T entry) {
        Objects.requireNonNull(tagKey);
        Objects.requireNonNull(entry);
        Optional<? extends Registry<?>> maybe = registryAccess != null
                ? registryAccess.lookup(tagKey.registry())
                : BuiltInRegistries.REGISTRY.getOptional(tagKey.registry().identifier());
        if (maybe.isPresent() && tagKey.isFor(maybe.get().key())) {
            Registry<T> registry = (Registry<T>) maybe.get();
            Optional<ResourceKey<T>> key = registry.getResourceKey(entry);
            if (key.isPresent()) {
                return registry.getOrThrow(key.get()).is(tagKey);
            }
        }
        return false;
    }
}
