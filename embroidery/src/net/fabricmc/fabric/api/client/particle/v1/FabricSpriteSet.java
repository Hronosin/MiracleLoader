package net.fabricmc.fabric.api.client.particle.v1;

import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import java.util.List;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the sprites of a mod's particle, as its
 * {@code particles/<id>.json} names them, given to a {@link ParticleProviderRegistry.PendingParticleProvider}.
 */
public interface FabricSpriteSet extends SpriteSet {

    TextureAtlas getAtlas();

    List<TextureAtlasSprite> getSprites();
}
