package net.fabricmc.fabric.api.recipe.v1;

import io.github.hronosin.miracle.embroidery.Swatches;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import java.util.Collection;
import java.util.stream.Stream;

/**
 * Miracle Embroidery's stand-in for Fabric API's: added to the server's {@code RecipeManager}.
 */
public interface FabricRecipeManager extends FabricRecipeAccess {

    /** Every recipe of {@code type} that matches {@code input}, as the game's recipe map finds them. */
    default <I extends RecipeInput, T extends Recipe<I>> Stream<RecipeHolder<T>> getAllMatches(RecipeType<T> type, I input, Level level) {
        return Swatches.allMatches((RecipeManager) this, type, input, level);
    }

    /** Every recipe of {@code type}. */
    default <I extends RecipeInput, T extends Recipe<I>> Collection<RecipeHolder<T>> getAllOfType(RecipeType<T> type) {
        return Swatches.allOfType((RecipeManager) this, type);
    }
}
