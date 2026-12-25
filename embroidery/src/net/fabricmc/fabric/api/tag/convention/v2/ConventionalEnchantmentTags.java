package net.fabricmc.fabric.api.tag.convention.v2;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the {@code c} (common) tags mods share, as Fabric's
 * convention tags v2 have them; the tags' contents come with Embroidery ({@code data/c/tags/}).
 * Generated from Fabric API's class.
 */
public final class ConventionalEnchantmentTags {
    private ConventionalEnchantmentTags() {
    }

    public static final TagKey<Enchantment> INCREASE_BLOCK_DROPS = register("increase_block_drops");
    public static final TagKey<Enchantment> INCREASE_ENTITY_DROPS = register("increase_entity_drops");
    public static final TagKey<Enchantment> WEAPON_DAMAGE_ENHANCEMENTS = register("weapon_damage_enhancements");
    public static final TagKey<Enchantment> ENTITY_SPEED_ENHANCEMENTS = register("entity_speed_enhancements");
    public static final TagKey<Enchantment> ENTITY_AUXILIARY_MOVEMENT_ENHANCEMENTS = register("entity_auxiliary_movement_enhancements");
    public static final TagKey<Enchantment> ENTITY_DEFENSE_ENHANCEMENTS = register("entity_defense_enhancements");
    public static final TagKey<Enchantment> HIDDEN_FROM_RECIPE_VIEWERS = register("hidden_from_recipe_viewers");

    private static TagKey<Enchantment> register(String tagId) {
        return TagKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(TagUtil.C_TAG_NAMESPACE, tagId));
    }
}
