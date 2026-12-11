package net.fabricmc.loader.api;

import java.util.Collection;
import java.util.List;

/**
 * OPWGB's stand-in for Fabric's. On 26.x the game has its own names, which Fabric calls
 * "official" and its mods use as they are: every name maps to itself.
 */
public interface MappingResolver {
    default Collection<String> getNamespaces() {
        return List.of("official", "named", "intermediary");
    }

    default String getCurrentRuntimeNamespace() {
        return "official";
    }

    default String mapClassName(String namespace, String className) {
        return className;
    }

    default String unmapClassName(String targetNamespace, String className) {
        return className;
    }

    default String mapFieldName(String namespace, String owner, String name, String descriptor) {
        return name;
    }

    default String mapMethodName(String namespace, String owner, String name, String descriptor) {
        return name;
    }
}
