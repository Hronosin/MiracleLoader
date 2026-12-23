package net.fabricmc.fabric.api.util;

import net.minecraft.world.level.block.Block;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a value per block. Blocks only: Fabric's tag
 * overloads aren't here yet, and OPWGB says so of a mod that calls them.
 */
public interface Block2ObjectMap<V> {

    /** What stands for {@code block}: a mod's word, or the game's own. */
    V get(Block block);

    /** The calling mod's word on {@code block}. */
    void add(Block block, V value);

    /** The calling mod's word that {@code block} has none of it (as overriding as any word). */
    void remove(Block block);

    /** Takes back the calling mod's word on {@code block}: the others', or the game's, stands again. */
    void clear(Block block);
}
