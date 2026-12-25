package net.fabricmc.fabric.api.lookup.v1.custom;

import io.github.hronosin.miracle.embroidery.bobbin.LookupMap;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the lookups of one kind, one per identifier,
 * made the first time they're asked for and the same one after, if asked with the same classes.
 */
public interface ApiLookupMap<L> extends Iterable<L> {

    static <L> ApiLookupMap<L> create(LookupConstructor<L> lookupConstructor) {
        Objects.requireNonNull(lookupConstructor, "Lookup factory may not be null.");
        return new LookupMap<>(lookupConstructor);
    }

    static <L> ApiLookupMap<L> create(LookupFactory<L> lookupFactory) {
        return create((id, apiClass, contextClass) -> lookupFactory.get(apiClass, contextClass));
    }

    /** The lookup of {@code lookupId}, made now if it's the first time; asked with other classes than it was made with, refused. */
    L getLookup(Identifier lookupId, Class<?> apiClass, Class<?> contextClass);

    interface LookupConstructor<L> {
        L get(Identifier identifier, Class<?> apiClass, Class<?> contextClass);
    }

    interface LookupFactory<L> {
        L get(Class<?> apiClass, Class<?> contextClass);
    }
}
