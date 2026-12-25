package test.shelf;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.minecraft.world.level.Pantry;
import net.minecraft.world.level.Shelf;
import test.shelf.mixin.PantryAccess;
import test.shelf.mixin.ShelfAccess;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** A Fabric mod's main entrypoint, as Fabric would run it. */
public final class ShelfMod implements ModInitializer {
    /** A preLaunch entrypoint that's a method. */
    static void early() {
        System.out.println("[shelfmod] preLaunch, before main");
    }

    /** An entrypoint of the mod's own key, a method too. */
    static void greet() {
        System.out.println("[shelfmod] greeted by its own entrypoint");
    }

    @Override
    public void onInitialize() {
        FabricLoader fabric = FabricLoader.getInstance();
        System.out.println("[shelfmod] initialized: config in " + fabric.getConfigDir().getFileName()
                + ", loaded: " + fabric.isModLoaded("shelfmod") + "/" + fabric.isModLoaded("sodium")
                + ", version " + fabric.getModContainer("shelfmod").orElseThrow().getMetadata().getVersion().getFriendlyString()
                + ", names: " + fabric.getMappingResolver().mapClassName("intermediary", "net.minecraft.world.level.Shelf"));
        var meta = fabric.getModContainer("shelfmod").orElseThrow().getMetadata();
        var colors = meta.getCustomValue("shelfmod:colors").getAsArray();
        System.out.println("[shelfmod] metadata: by " + meta.getAuthors().stream().map(p -> p.getName()).toList()
                + ", " + meta.getContact().get("homepage").orElse("?") + ", " + meta.getLicense() + ", colors " + colors.get(0).getAsString()
                + "/" + colors.get(1).getAsObject().get("shade").getAsString() + ", shelves " + meta.getCustomValue("shelfmod:shelves").getAsNumber());
        fabric.getEntrypoints("shelfmod:greet", Runnable.class).forEach(Runnable::run);
        for (var c : fabric.getEntrypointContainers("modmenu", Object.class)) {
            System.out.println("[shelfmod] modmenu entrypoint of " + c.getProvider().getMetadata().getId() + ": " + c.getEntrypoint());
        }
        try {
            boolean newer = SemanticVersion.parse("2.0.0-beta.2").compareTo(SemanticVersion.parse("2.0.0")) < 0
                    && meta.getVersion().compareTo(Version.parse("1.9.12")) > 0;
            System.out.println("[shelfmod] versions compare: " + newer);
        } catch (VersionParsingException e) {
            System.out.println("[shelfmod] versions: " + e);
        }
        Shelf s = new Shelf("bob");
        ShelfAccess access = (ShelfAccess) s;
        access.setOwner("rob");
        System.out.println("[shelfmod] accessor: weight " + access.getWeight() + ", owner " + access.callWhose()
                + ", duck " + ((ShelfDuck) s).shelfmod$reads());
        CrockDuck crock = (CrockDuck) new net.minecraft.world.level.Crock("fig");
        crock.shelfmod$setSeen("ducked");
        System.out.println("[shelfmod] crock duck: seen " + crock.shelfmod$seen() + ", copy " + crock.shelfmod$copy());
        System.out.println("[shelfmod] sizes: crock " + ((test.shelf.mixin.CrockAccess) crock).shelfmod$size() + "/"
                + ((test.shelf.mixin.CrockAccessToo) crock).shelfmod$size() + ", shelf " + ((test.shelf.mixin.ShelfSize) s).shelfmod$size());
        Pantry made = PantryAccess.pantry$create();
        PantryAccess.pantry$setMade(PantryAccess.pantry$made() + 40);
        System.out.println("[shelfmod] static accessors: made " + PantryAccess.pantry$made() + ", brand " + PantryAccess.pantry$brand()
                + ", a " + made.getClass().getSimpleName());
        System.out.println("[shelfmod] a pantry is kept: " + (((Object) made) instanceof test.shelf.Kept k ? k.shelfmod$kept() : "no"));
        System.out.println("[shelfmod] a pantry is bare: " + (((Object) made) instanceof test.shelf.mixin.BareMixin));
        System.out.println("[shelfmod] shelved: " + made.shelve(4));
        System.out.println("[shelfmod] ASM: " + Asm.made());
        System.out.println("[shelfmod] brand: " + net.minecraft.client.ClientBrandRetriever.getClientModName()
                + "/" + new net.minecraft.server.MinecraftServer().getServerModName());
        try {
            // what the access widener opened: public now, and the secret no longer final
            Object brand = MethodHandles.publicLookup().findStatic(Pantry.class, "brand", MethodType.methodType(String.class)).invoke();
            Field secret = Pantry.class.getField("secret");
            secret.set(made, "honey");
            System.out.println("[shelfmod] widened: brand " + brand + ", secret " + made.reveal()
                    + (Modifier.isFinal(secret.getModifiers()) ? " (final)" : " (mutable)"));
        } catch (Throwable t) {
            System.out.println("[shelfmod] widened: NOT " + t);
        }
    }
}
