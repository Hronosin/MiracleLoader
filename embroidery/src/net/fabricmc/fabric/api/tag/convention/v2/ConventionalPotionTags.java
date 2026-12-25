package net.fabricmc.fabric.api.tag.convention.v2;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.alchemy.Potion;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the {@code c} (common) tags mods share, as Fabric's
 * convention tags v2 have them; the tags' contents come with Embroidery ({@code data/c/tags/}).
 * Generated from Fabric API's class.
 */
public final class ConventionalPotionTags {
    private ConventionalPotionTags() {
    }

    public static final TagKey<Potion> HIDDEN_FROM_RECIPE_VIEWERS = register("hidden_from_recipe_viewers");

    private static TagKey<Potion> register(String tagId) {
        return TagKey.create(Registries.POTION, Identifier.fromNamespaceAndPath(TagUtil.C_TAG_NAMESPACE, tagId));
    }
}
