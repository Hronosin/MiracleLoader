package net.fabricmc.fabric.api.client.rendering.v1;

import io.github.hronosin.miracle.embroidery.Linings;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.ArmorModelSet;

/**
 * Miracle Embroidery's stand-in for Fabric API's: models' layers of mods, put among the game's
 * when it makes its layer definitions ({@code LayerDefinitions.createRoots}), and known to the
 * game's list of model layers from the moment they're registered.
 */
public final class ModelLayerRegistry {

    private ModelLayerRegistry() {
    }

    /** {@code location}'s definition, made by {@code provider} each time the game makes its layers. Once per location. */
    public static void registerModelLayer(ModelLayerLocation location, TexturedLayerDefinitionProvider provider) {
        Linings.layer(location, provider);
    }

    /** An armor's four layers, made by {@code provider} each time the game makes its layers. Once per set. */
    public static void registerArmorModelLayers(ArmorModelSet<ModelLayerLocation> modelSet, TexturedArmorModelSetProvider provider) {
        Linings.armor(modelSet, provider);
    }

    @FunctionalInterface
    public interface TexturedLayerDefinitionProvider {

        LayerDefinition createLayerDefinition();
    }

    @FunctionalInterface
    public interface TexturedArmorModelSetProvider {

        ArmorModelSet<LayerDefinition> createArmorModelSet();
    }
}
