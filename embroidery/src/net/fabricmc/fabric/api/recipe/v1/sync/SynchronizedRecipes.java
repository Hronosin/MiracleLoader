package net.fabricmc.fabric.api.recipe.v1.sync;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import java.util.Collection;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Miracle Embroidery's stand-in for Fabric API's: recipes the server sent (on the client) or all the
 * server's (on the server), by type and by key, as {@code FabricRecipeAccess.getSynchronizedRecipes()} gives them.
 */
public interface SynchronizedRecipes {

    <I extends RecipeInput, T extends Recipe<I>> Stream<RecipeHolder<T>> getAllMatches(RecipeType<T> type, I input, Level level);

    <I extends RecipeInput, T extends Recipe<I>> Collection<RecipeHolder<T>> getAllOfType(RecipeType<T> type);

    <I extends RecipeInput, T extends Recipe<I>> Optional<RecipeHolder<T>> getFirstMatch(RecipeType<T> type, I input, Level level);

    default <I extends RecipeInput, T extends Recipe<I>> Optional<RecipeHolder<T>> getFirstMatch(RecipeType<T> type, I input, Level level,
                                                                                                 ResourceKey<Recipe<?>> recipe) {
        RecipeHolder<T> holder = get(type, recipe);
        return getFirstMatch(type, input, level, holder);
    }

    default <I extends RecipeInput, T extends Recipe<I>> Optional<RecipeHolder<T>> getFirstMatch(RecipeType<T> type, I input, Level level,
                                                                                                 RecipeHolder<T> recipe) {
        if (recipe != null && recipe.value().matches(input, level)) {
            return Optional.of(recipe);
        }
        return getFirstMatch(type, input, level);
    }

    RecipeHolder<?> get(ResourceKey<Recipe<?>> key);

    @SuppressWarnings("unchecked")
    default <T extends Recipe<?>> RecipeHolder<T> get(RecipeType<T> type, ResourceKey<Recipe<?>> key) {
        RecipeHolder<?> holder = get(key);
        if (holder != null && holder.value().getType().equals(type)) {
            return (RecipeHolder<T>) holder;
        }
        return null;
    }

    Collection<RecipeHolder<?>> recipes();
}
