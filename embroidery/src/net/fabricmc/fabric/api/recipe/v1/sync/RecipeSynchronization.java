package net.fabricmc.fabric.api.recipe.v1.sync;

import io.github.hronosin.miracle.embroidery.Swatches;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeSerializer;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: which serializers' recipes the server sends to the
 * client (the game itself sends almost none since 1.21.2). A client that reads them says so while
 * configuring; it gets them as the server syncs its datapacks' contents, in {@link #RECIPE_SYNC_EVENT_PHASE}.
 */
public final class RecipeSynchronization {

    /** The phase of {@code ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS} the recipes are sent in, after the default one. */
    public static final Identifier RECIPE_SYNC_EVENT_PHASE = Swatches.PHASE;

    private RecipeSynchronization() {
    }

    /** Sends {@code serializer}'s recipes to clients that read them; its stream codec writes them. */
    @SuppressWarnings("deprecation")                    // Fabric's check, on the game's stream codec
    public static void synchronizeRecipeSerializer(RecipeSerializer<?> serializer) {
        Objects.requireNonNull(serializer, "serializer can't be null!");
        Objects.requireNonNull(serializer.streamCodec(), "StreamCodec can't be null!");
        Swatches.synchronize(serializer);
    }
}
