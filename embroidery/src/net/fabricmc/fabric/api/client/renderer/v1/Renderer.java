package net.fabricmc.fabric.api.client.renderer.v1;

import io.github.hronosin.miracle.embroidery.applique.Applique;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.render.AltModelBlockRenderer;
import net.minecraft.client.color.block.BlockColors;

import java.util.function.Consumer;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the renderer quads are made with. Embroidery's
 * own (Applique) hands what's emitted to the game's own renderer, as its quads; a mod bringing its
 * own (Sodium) registers it, once, before anything asks.
 */
public interface Renderer {
    static Renderer get() {
        return Applique.renderer();
    }

    static void register(Renderer renderer) {
        Applique.register(renderer);
    }

    /** An emitter whose quads go to {@code output}, each as it's emitted. */
    QuadEmitter quadEmitter(Consumer<? super MutableQuadView> output);

    MutableMesh mutableMesh();

    AltModelBlockRenderer altModelBlockRenderer(boolean ambientOcclusion, boolean cutoutLeaves, BlockColors colors);
}
