package net.fabricmc.fabric.api.client.renderer.v1.sprite;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/** Miracle Embroidery's stand-in for Fabric API's: the sprite of an atlas at texture coordinates. */
public interface SpriteFinder {
    /** The sprite the quad's texture is in (by the middle of its coordinates); the missing one if none. */
    TextureAtlasSprite find(QuadView quad);

    TextureAtlasSprite find(float u, float v);
}
