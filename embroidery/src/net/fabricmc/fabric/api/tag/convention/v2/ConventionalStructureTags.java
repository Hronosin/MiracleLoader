package net.fabricmc.fabric.api.tag.convention.v2;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the {@code c} (common) tags mods share, as Fabric's
 * convention tags v2 have them; the tags' contents come with Embroidery ({@code data/c/tags/}).
 * Generated from Fabric API's class.
 */
public final class ConventionalStructureTags {
    private ConventionalStructureTags() {
    }

    public static final TagKey<Structure> HIDDEN_FROM_DISPLAYERS = register("hidden_from_displayers");
    public static final TagKey<Structure> HIDDEN_FROM_LOCATOR_SELECTION = register("hidden_from_locator_selection");

    private static TagKey<Structure> register(String tagId) {
        return TagKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath(TagUtil.C_TAG_NAMESPACE, tagId));
    }
}
