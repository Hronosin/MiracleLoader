package net.fabricmc.fabric.api.item.v1;

/**
 * Miracle Embroidery's stand-in for Fabric API's: where an item is asked whether it takes an
 * enchantment. {@code PRIMARY}: the enchanting table (the enchantment's primary items);
 * {@code ACCEPTABLE}: the anvil, {@code /enchant}, loot (any item it can go on).
 */
public enum EnchantingContext {
    ACCEPTABLE,
    PRIMARY
}
