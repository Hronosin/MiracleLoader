package net.fabricmc.fabric.api.util;

import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a value per block, or per tag of blocks (each
 * block in it, as the data says at the time). A mod's word on a block beats its word on a tag.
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

    /** The calling mod's word on every block of {@code tag}. */
    void add(TagKey<Block> tag, V value);

    /** The calling mod's word that the blocks of {@code tag} have none of it. */
    void remove(TagKey<Block> tag);

    /** Takes back the calling mod's word on {@code tag}. */
    void clear(TagKey<Block> tag);
}
