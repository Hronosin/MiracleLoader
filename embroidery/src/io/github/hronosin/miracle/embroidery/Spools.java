package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.event.registry.RegistryAttributeHolder;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;

import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fabric API's registry attributes and entry-added events (fabric-registry-sync-v0's
 * RegistryAttributeHolder and ListenableRegistry), without its id remapping: a registry's
 * attributes are kept by its key and answered, and a {@code MappedRegistry}'s entry-added event
 * is fired at the return of its {@code register}, where Fabric's MappedRegistryMixin fires it.
 */
public final class Spools {

    private static final Map<ResourceKey<?>, Holder> ATTRIBUTES = new ConcurrentHashMap<>();
    private static final Map<Registry<?>, Event<?>> ADDED = Collections.synchronizedMap(new IdentityHashMap<>());

    private Spools() {
    }

    /** The attributes of the registry {@code key}, made empty the first time. */
    public static RegistryAttributeHolder attributes(ResourceKey<?> key) {
        return ATTRIBUTES.computeIfAbsent(key, k -> new Holder());
    }

    /** The entry-added event of {@code registry} (a {@code MappedRegistry}'s; none other has one). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static <T> Event<RegistryEntryAddedCallback<T>> entryAdded(Registry<T> registry) {
        if (!(registry instanceof MappedRegistry)) {
            throw new IllegalArgumentException("Unsupported registry: " + registry.key().identifier());
        }
        return (Event<RegistryEntryAddedCallback<T>>) ADDED.computeIfAbsent(registry, r -> EventFactory.createArrayBacked(
                RegistryEntryAddedCallback.class, callbacks -> (rawId, id, object) -> {
                    for (RegistryEntryAddedCallback callback : callbacks) {
                        callback.onEntryAdded(rawId, id, object);
                    }
                }));
    }

    /** An entry went into {@code registry} (the return of {@code MappedRegistry.register}): its event fired, if it has one. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void added(Object registry, Object key, Object value) {
        if (ADDED.isEmpty()) {
            return;
        }
        Event event = ADDED.get(registry);
        if (event != null) {
            Registry r = (Registry) registry;
            ((RegistryEntryAddedCallback) event.invoker()).onEntryAdded(r.getId(value), ((ResourceKey<?>) key).identifier(), value);
        }
    }

    /** Fabric's RegistryAttributeHolderImpl: a set of attributes. */
    private static final class Holder implements RegistryAttributeHolder {
        private final Set<RegistryAttribute> attributes = Collections.synchronizedSet(EnumSet.noneOf(RegistryAttribute.class));

        @Override
        public RegistryAttributeHolder addAttribute(RegistryAttribute attribute) {
            attributes.add(attribute);
            return this;
        }

        @Override
        public boolean hasAttribute(RegistryAttribute attribute) {
            return attributes.contains(attribute);
        }
    }
}
