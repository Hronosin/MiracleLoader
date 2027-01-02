package net.fabricmc.fabric.api.biome.v1;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the phases biome modifications run in, in this
 * order (within one phase, by the modification's id).
 */
public enum ModificationPhase {
    ADDITIONS,
    REMOVALS,
    REPLACEMENTS,
    POST_PROCESSING
}
