package test.indigo;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/** A mod reaching into Indigo's insides only where Indigo is there, as More Culling does (since 1.46). */
public final class IndigoMod implements ModInitializer {
    @Override
    public void onInitialize() {
        if (FabricLoader.getInstance().isModLoaded("fabric-renderer-indigo")) {
            new Emitter().emitDirectly();
        } else {
            System.out.println("[indigomod] no Indigo: the game's own way");
        }
    }
}
