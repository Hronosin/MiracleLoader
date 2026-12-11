package net.fabricmc.loader.api.metadata;

import java.util.Map;
import java.util.Optional;

/** OPWGB's stand-in for Fabric's: a mod's or a person's homepage, sources, issues, email... */
public interface ContactInformation {
    ContactInformation EMPTY = new ContactInformation() {
        @Override
        public Optional<String> get(String key) {
            return Optional.empty();
        }

        @Override
        public Map<String, String> asMap() {
            return Map.of();
        }
    };

    Optional<String> get(String key);

    Map<String, String> asMap();
}
