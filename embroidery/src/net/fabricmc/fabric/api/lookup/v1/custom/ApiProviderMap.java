package net.fabricmc.fabric.api.lookup.v1.custom;

import io.github.hronosin.miracle.embroidery.bobbin.ProviderMap;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a map from keys (blocks, items...) to their
 * providers, read without a lock, each key given at most once.
 */
public interface ApiProviderMap<K, V> {

    static <K, V> ApiProviderMap<K, V> create() {
        return new ProviderMap<>();
    }

    /** The provider of {@code key}, or null. */
    V get(K key);

    /** Gives {@code key} its provider unless it has one: then that one is returned, and nothing changes. */
    V putIfAbsent(K key, V provider);
}
