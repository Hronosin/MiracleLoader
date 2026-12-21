package io.github.hronosin.miracle.embroidery.applique;

import com.mojang.blaze3d.vertex.QuadInstance;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.util.ARGB;

/** 26.4: a lit quad has one color, shaded per corner by a brightness, as the game's own vertex consumers take it. */
public abstract class Applique implements Renderer {

    private static void lit(QuadEmitter out, float x, float y, float z, BakedQuad quad, QuadInstance instance) {
        out.fromBakedQuad(quad);
        int emission = quad.materialInfo().lightEmission();
        int color = instance.getColor();
        for (int i = 0; i < 4; i++) {
            out.color(i, ARGB.scaleRGB(color, instance.getBrightness(i)));
            out.lightmap(i, instance.getLightCoordsWithEmission(i, emission));
        }
        out.translate(x, y, z);
        out.emit();
    }
}
