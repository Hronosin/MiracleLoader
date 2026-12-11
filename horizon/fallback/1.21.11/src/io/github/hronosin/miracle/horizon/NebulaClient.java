package io.github.hronosin.miracle.horizon;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;

/** 1.21.11: no atlas manager; the particle atlas is a texture of the texture manager. */
final class NebulaClient {

    static TextureAtlas atlas() {
        AbstractTexture t = Minecraft.getInstance().getTextureManager().getTexture(SingleQuadParticle.Layer.TRANSLUCENT.textureAtlasLocation());
        if (!(t instanceof TextureAtlas atlas)) {
            throw new IllegalStateException("the particle atlas isn't an atlas here");
        }
        return atlas;
    }
}
