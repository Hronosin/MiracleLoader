package net.fabricmc.fabric.api.tag;

import net.minecraft.network.chat.Component;
import io.github.hronosin.miracle.embroidery.Trims;
import net.minecraft.tags.TagKey;

/**
 * Miracle Embroidery's stand-in for Fabric API's face of {@code TagKey} (which Embroidery makes
 * implement it): a tag's name for people, by the convention {@code tag.<registry>.<namespace>.<path>}.
 */
public interface FabricTagKey {

    /**
     * The tag's translation key: {@code tag.}, the registry's namespace and a dot unless it's the
     * game's, the registry's path, then the tag's namespace and path, slashes (and colons) as dots.
     */
    default String getTranslationKey() {
        return Trims.Faces.translationKey((TagKey<?>) (Object) this);
    }

    /** The tag's name: its translation, or {@code #namespace:path} without one. */
    default Component getName() {
        return Component.translatableWithFallback(getTranslationKey(), "#" + ((TagKey<?>) (Object) this).location().toString());
    }
}
