package net.fabricmc.fabric.api.tag.convention.v2;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the {@code c} (common) tags mods share, as Fabric's
 * convention tags v2 have them; the tags' contents come with Embroidery ({@code data/c/tags/}).
 * Generated from Fabric API's class.
 */
public final class ConventionalFluidTags {
    private ConventionalFluidTags() {
    }

    public static final TagKey<Fluid> LAVA = register("lava");
    public static final TagKey<Fluid> WATER = register("water");
    public static final TagKey<Fluid> MILK = register("milk");
    public static final TagKey<Fluid> HONEY = register("honey");
    public static final TagKey<Fluid> GASEOUS = register("gaseous");
    public static final TagKey<Fluid> EXPERIENCE = register("experience");
    public static final TagKey<Fluid> POTION = register("potion");
    public static final TagKey<Fluid> SUSPICIOUS_STEW = register("suspicious_stew");
    public static final TagKey<Fluid> MUSHROOM_STEW = register("mushroom_stew");
    public static final TagKey<Fluid> RABBIT_STEW = register("rabbit_stew");
    public static final TagKey<Fluid> BEETROOT_SOUP = register("beetroot_soup");
    public static final TagKey<Fluid> HIDDEN_FROM_RECIPE_VIEWERS = register("hidden_from_recipe_viewers");

    private static TagKey<Fluid> register(String tagId) {
        return TagKey.create(Registries.FLUID, Identifier.fromNamespaceAndPath(TagUtil.C_TAG_NAMESPACE, tagId));
    }
}
