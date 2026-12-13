package net.fabricmc.fabric.api.client.renderer.v1.sprite;

import io.github.hronosin.miracle.embroidery.applique.Sprites;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.resources.model.sprite.MaterialBaker;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Field;

/**
 * Fabric API's face of what bakes models' materials ({@code MaterialBaker}, which Embroidery makes
 * extend it): sprite finders of the atlases being made, while models bake.
 */
public interface FabricMaterialBaker extends SpriteFinderGetter {
    /** By the atlas's texture or id: the blocks' or the items'; null for another. */
    default SpriteFinder spriteFinder(Identifier atlas) {
        QuadAtlas a = QuadAtlas.ofLocation(atlas);
        if (a == null) {
            a = QuadAtlas.ofId(atlas);
        }
        return a == null ? null : spriteFinder(a);
    }

    @Override
    default SpriteFinder spriteFinder(QuadAtlas atlas) {
        try {
            Field f = MaterialBaker.class.getDeclaredField(atlas == QuadAtlas.ITEM ? "itemAtlas" : "blockAtlas");
            f.setAccessible(true);
            return Sprites.finder((SpriteLoader.Preparations) f.get(this));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Miracle Embroidery: the game's MaterialBaker has no atlases as it had", e);
        }
    }
}
