package net.fabricmc.fabric.api.tag.convention.v2;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the {@code c} (common) tags mods share, as Fabric's
 * convention tags v2 have them; the tags' contents come with Embroidery ({@code data/c/tags/}).
 * Generated from Fabric API's class.
 */
public final class ConventionalEntityTypeTags {
    private ConventionalEntityTypeTags() {
    }

    public static final TagKey<EntityType<?>> BOSSES = register("bosses");
    public static final TagKey<EntityType<?>> MINECARTS = register("minecarts");
    public static final TagKey<EntityType<?>> BOATS = register("boats");
    public static final TagKey<EntityType<?>> ITEM_FRAMES = register("item_frames");
    public static final TagKey<EntityType<?>> CAPTURING_NOT_SUPPORTED = register("capturing_not_supported");
    public static final TagKey<EntityType<?>> TELEPORTING_NOT_SUPPORTED = register("teleporting_not_supported");

    private static TagKey<EntityType<?>> register(String tagId) {
        return TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(TagUtil.C_TAG_NAMESPACE, tagId));
    }
}
