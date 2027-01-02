package net.fabricmc.fabric.api.event.registry;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what a mod says of a registry it made. Kept and
 * answered; Embroidery does not remap ids, so {@code SYNCED} changes nothing (both sides number a
 * registry's entries in the order they were added, which agrees when they run the same mods).
 */
public enum RegistryAttribute {
    SYNCED,
    MODDED,
    OPTIONAL,
    SAVE_DATA_VALIDATED
}
