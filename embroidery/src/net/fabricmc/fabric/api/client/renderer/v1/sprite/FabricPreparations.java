package net.fabricmc.fabric.api.client.renderer.v1.sprite;

import io.github.hronosin.miracle.embroidery.applique.Sprites;
import net.minecraft.client.renderer.texture.SpriteLoader;

/** Fabric API's face of an atlas being made ({@code SpriteLoader.Preparations}, which Embroidery makes extend it). */
public interface FabricPreparations {
    default SpriteFinder spriteFinder() {
        return Sprites.finder((SpriteLoader.Preparations) (Object) this);
    }
}
