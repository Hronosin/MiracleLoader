package net.fabricmc.fabric.api.client.renderer.v1.sprite;

import io.github.hronosin.miracle.embroidery.applique.Sprites;
import net.minecraft.client.renderer.texture.TextureAtlas;

/** Fabric API's face of a texture atlas ({@code TextureAtlas}, which Embroidery makes extend it). */
public interface FabricTextureAtlas {
    default SpriteFinder spriteFinder() {
        return Sprites.finder((TextureAtlas) this);
    }
}
