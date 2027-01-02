package net.fabricmc.fabric.api.event.registry;

import io.github.hronosin.miracle.embroidery.Spools;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/** Miracle Embroidery's stand-in for Fabric API's: an entry was added to a registry (a {@code MappedRegistry}). */
@FunctionalInterface
public interface RegistryEntryAddedCallback<T> {
    void onEntryAdded(int rawId, Identifier id, T object);

    /** The event of {@code registry}; an {@link IllegalArgumentException} for a registry that isn't a {@code MappedRegistry}. */
    static <T> Event<RegistryEntryAddedCallback<T>> event(Registry<T> registry) {
        return Spools.entryAdded(registry);
    }

    /** {@code consumer} told of every entry of {@code registry}: those it has now, and those added later. */
    static <T> void allEntries(Registry<T> registry, Consumer<Holder.Reference<T>> consumer) {
        event(registry).register((rawId, id, object) -> consumer.accept(registry.get(id).orElseThrow()));
        registry.listElements().toList().forEach(consumer);
    }
}
