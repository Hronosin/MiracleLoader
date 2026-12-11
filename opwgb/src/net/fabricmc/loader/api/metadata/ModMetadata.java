package net.fabricmc.loader.api.metadata;

import net.fabricmc.loader.api.Version;

import java.util.Map;

/** OPWGB's stand-in for Fabric's: what a mod says about itself. */
public interface ModMetadata {
    String getType();

    String getId();

    Version getVersion();

    String getName();

    String getDescription();

    Map<String, CustomValue> getCustomValues();

    default boolean containsCustomValue(String key) {
        return getCustomValues().containsKey(key);
    }

    default CustomValue getCustomValue(String key) {
        return getCustomValues().get(key);
    }

    default java.util.Collection<String> getProvides() {
        return java.util.List.of();
    }

    default ModEnvironment getEnvironment() {
        return ModEnvironment.UNIVERSAL;
    }

    default java.util.Collection<Person> getAuthors() {
        return java.util.List.of();
    }

    default java.util.Collection<Person> getContributors() {
        return java.util.List.of();
    }

    default ContactInformation getContact() {
        return ContactInformation.EMPTY;
    }

    default java.util.Collection<String> getLicense() {
        return java.util.List.of();
    }

    default java.util.Optional<String> getIconPath(int size) {
        return java.util.Optional.empty();
    }
}
