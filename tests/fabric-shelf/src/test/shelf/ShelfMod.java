package test.shelf;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.Shelf;
import test.shelf.mixin.ShelfAccess;

/** A Fabric mod's main entrypoint, as Fabric would run it. */
public final class ShelfMod implements ModInitializer {
    @Override
    public void onInitialize() {
        FabricLoader fabric = FabricLoader.getInstance();
        System.out.println("[shelfmod] initialized: config in " + fabric.getConfigDir().getFileName()
                + ", loaded: " + fabric.isModLoaded("shelfmod") + "/" + fabric.isModLoaded("sodium")
                + ", version " + fabric.getModContainer("shelfmod").orElseThrow().getMetadata().getVersion().getFriendlyString()
                + ", names: " + fabric.getMappingResolver().mapClassName("intermediary", "net.minecraft.world.level.Shelf"));
        Shelf s = new Shelf("bob");
        ShelfAccess access = (ShelfAccess) s;
        access.setOwner("rob");
        System.out.println("[shelfmod] accessor: weight " + access.getWeight() + ", owner " + access.callWhose()
                + ", duck " + ((ShelfDuck) s).shelfmod$reads());
    }
}
