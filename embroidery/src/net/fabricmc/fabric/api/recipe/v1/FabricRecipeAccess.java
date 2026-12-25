package net.fabricmc.fabric.api.recipe.v1;

import io.github.hronosin.miracle.embroidery.Swatches;
import net.fabricmc.fabric.api.recipe.v1.sync.SynchronizedRecipes;

/**
 * Miracle Embroidery's stand-in for Fabric API's: added to the game's {@code RecipeAccess} (the
 * server's recipe manager, the client's recipe container).
 */
public interface FabricRecipeAccess {

    /** The server's recipes, all of them; on the client, those the server sent. */
    default SynchronizedRecipes getSynchronizedRecipes() {
        return Swatches.of(this);
    }
}
