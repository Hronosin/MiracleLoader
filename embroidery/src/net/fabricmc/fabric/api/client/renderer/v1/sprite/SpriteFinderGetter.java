package net.fabricmc.fabric.api.client.renderer.v1.sprite;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;

/** Miracle Embroidery's stand-in for Fabric API's: where sprite finders come from. */
public interface SpriteFinderGetter {
    SpriteFinder spriteFinder(QuadAtlas atlas);
}
