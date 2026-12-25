package io.github.hronosin.miracle.embroidery.bobbin;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.fabricmc.fabric.api.lookup.v1.custom.ApiProviderMap;

import java.util.Map;
import java.util.Objects;

/** Fabric API's provider map: keys by identity, copied on each write so that reads need no lock. */
public final class ProviderMap<K, V> implements ApiProviderMap<K, V> {

    private volatile Map<K, V> providers = new Reference2ReferenceOpenHashMap<>();

    @Override
    public V get(K key) {
        Objects.requireNonNull(key, "Key may not be null.");
        return providers.get(key);
    }

    @Override
    public synchronized V putIfAbsent(K key, V provider) {
        Objects.requireNonNull(key, "Key may not be null.");
        Objects.requireNonNull(provider, "Provider may not be null.");
        Map<K, V> copy = new Reference2ReferenceOpenHashMap<>(providers);
        V had = copy.putIfAbsent(key, provider);
        providers = copy;
        return had;
    }
}
