package test.indigo;

import net.fabricmc.fabric.impl.client.indigo.renderer.mesh.MutableQuadViewImpl;

/** Indigo's emitter, made the mod's own (More Culling's MorecullingFabricBlockModelFeatureRenderer$1). */
final class Emitter extends MutableQuadViewImpl {
    @Override
    public void emitDirectly() {
        System.out.println("[indigomod] emitted through Indigo");
    }
}
