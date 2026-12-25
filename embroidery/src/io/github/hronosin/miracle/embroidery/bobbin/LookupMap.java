package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.lookup.v1.custom.ApiLookupMap;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Fabric API's map of lookups: one per identifier, kept with the classes it was first asked with. */
public final class LookupMap<L> implements ApiLookupMap<L> {

    private record Kept<L>(L lookup, Class<?> apiClass, Class<?> contextClass) {
    }

    private final Map<Identifier, Kept<L>> lookups = new HashMap<>();
    private final LookupConstructor<L> constructor;

    public LookupMap(LookupConstructor<L> constructor) {
        this.constructor = constructor;
    }

    @Override
    public synchronized L getLookup(Identifier lookupId, Class<?> apiClass, Class<?> contextClass) {
        Objects.requireNonNull(lookupId, "Lookup Identifier may not be null.");
        Objects.requireNonNull(apiClass, "API class may not be null.");
        Objects.requireNonNull(contextClass, "Context class may not be null.");
        Kept<L> kept = lookups.computeIfAbsent(lookupId,
                id -> new Kept<>(constructor.get(id, apiClass, contextClass), apiClass, contextClass));
        if (kept.apiClass() == apiClass && kept.contextClass() == contextClass) {
            return kept.lookup();
        }
        throw new IllegalArgumentException(String.format("Lookup with id %s is already registered with api class %s and context class %s."
                        + " It can't be registered with api class %s and context class %s.", lookupId,
                kept.apiClass().getCanonicalName(), kept.contextClass().getCanonicalName(),
                apiClass.getCanonicalName(), contextClass.getCanonicalName()));
    }

    @Override
    public synchronized Iterator<L> iterator() {
        List<L> all = new ArrayList<>(lookups.size());
        for (Kept<L> k : lookups.values()) {
            all.add(k.lookup());
        }
        return all.iterator();
    }
}
