package net.fabricmc.fabric.api.client.renderer.v1.render;

import io.github.hronosin.miracle.embroidery.applique.Applique;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.item.ItemStackRenderState;

/** Fabric API's face of an item's layer, as drawn ({@code LayerRenderState}, which Embroidery makes extend it). */
public interface FabricLayerRenderState {
    /** Quads emitted here are added to the layer's, as the game's own (Applique). */
    default QuadEmitter emitter() {
        return Applique.layerEmitter((ItemStackRenderState.LayerRenderState) this);
    }
}
