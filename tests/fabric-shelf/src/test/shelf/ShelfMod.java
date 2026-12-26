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
import java.util.List;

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
        // Fabric Loader's own mods (since 1.43): the game, Java and the loader, named as Fabric names them
        var game = fabric.getModContainer("minecraft").orElseThrow().getMetadata();
        var java = fabric.getModContainer("java").orElseThrow().getMetadata();
        var loader = fabric.getModContainer("fabricloader").orElseThrow().getMetadata();
        System.out.println("[shelfmod] built in: " + game.getName() + " " + game.getVersion().getFriendlyString() + " (" + game.getType()
                + ", '" + game.getDescription() + "'), java " + java.getVersion().getFriendlyString().equals(String.valueOf(Runtime.version().feature()))
                + "/" + java.getName().equals(System.getProperty("java.vm.name")) + ", " + loader.getName() + " "
                + loader.getVersion().getFriendlyString() + " (" + loader.getType() + ", '" + loader.getDescription() + "', by "
                + loader.getAuthors().stream().map(p -> p.getName()).toList() + ", " + loader.getLicense() + "), listed "
                + fabric.getAllMods().stream().filter(c -> List.of("minecraft", "java", "fabricloader").contains(c.getMetadata().getId())).count()
                + ", game rooted " + fabric.getModContainer("minecraft").orElseThrow().findPath("net/minecraft/server/MinecraftServer.class").isPresent());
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
        Heads.SEEN.clear();
        CrockDuck crock = (CrockDuck) new net.minecraft.world.level.Crock("fig");
        crock.shelfmod$setSeen("ducked");
        System.out.println("[shelfmod] crock duck: seen " + crock.shelfmod$seen() + ", copy " + crock.shelfmod$copy());
        System.out.println("[shelfmod] constructor heads: " + Heads.SEEN);
        net.minecraft.world.level.Kiln kiln = new net.minecraft.world.level.Kiln();
        System.out.println("[shelfmod] kiln: size " + kiln.size() + ", limit " + kiln.limit()
                + ", standard " + net.minecraft.world.level.Kiln.standard());
        System.out.println("[shelfmod] wrapped of thirteen: " + new net.minecraft.world.level.Crock("fig").drawn());
        System.out.println("[shelfmod] sizes: crock " + ((test.shelf.mixin.CrockAccess) crock).shelfmod$size() + "/"
                + ((test.shelf.mixin.CrockAccessToo) crock).shelfmod$size() + ", shelf " + ((test.shelf.mixin.ShelfSize) s).shelfmod$size());
        net.minecraft.world.level.Pot.SEEN.clear();
        new net.minecraft.world.level.Pot("s");
        System.out.println("[shelfmod] pot(String): " + net.minecraft.world.level.Pot.SEEN);
        net.minecraft.world.level.Pot.SEEN.clear();
        new net.minecraft.world.level.Pot();
        System.out.println("[shelfmod] pot(): " + net.minecraft.world.level.Pot.SEEN);
        net.minecraft.world.level.Pot.SEEN.clear();
        new net.minecraft.world.level.Pot(3);
        System.out.println("[shelfmod] pot(int): " + net.minecraft.world.level.Pot.SEEN);
        net.minecraft.world.level.Jug.LOG.clear();
        String filled = new net.minecraft.world.level.Jug().fill("x");
        System.out.println("[shelfmod] fill: " + filled + " " + net.minecraft.world.level.Jug.LOG);
        net.minecraft.world.level.Jug.LOG.clear();
        int deep = new net.minecraft.world.level.Jug().depth(2);
        System.out.println("[shelfmod] depth: " + deep + " " + net.minecraft.world.level.Jug.LOG);
        net.minecraft.world.level.Safe safe = new net.minecraft.world.level.Safe();
        try {
            System.out.println("[shelfmod] invoker: " + ((test.shelf.mixin.SafeAccess) (Object) safe).secret());
        } catch (StackOverflowError e) {
            System.out.println("[shelfmod] invoker: StackOverflowError");
        }
        try {
            System.out.println("[shelfmod] safe opened: " + safe.open());
        } catch (StackOverflowError e) {
            System.out.println("[shelfmod] safe opened: StackOverflowError");
        }
        net.minecraft.world.level.Till till = new net.minecraft.world.level.Till();
        try {
            System.out.println("[shelfmod] public invoker: " + ((test.shelf.mixin.TillAccess) (Object) till).count());
        } catch (StackOverflowError e) {
            System.out.println("[shelfmod] public invoker: StackOverflowError");
        }
        try {
            System.out.println("[shelfmod] till: " + till.tally());
        } catch (StackOverflowError e) {
            System.out.println("[shelfmod] till: StackOverflowError");
        }
        System.out.println("[shelfmod] till: " + till.stash("coin"));
        Pantry made = PantryAccess.pantry$create();
        PantryAccess.pantry$setMade(PantryAccess.pantry$made() + 40);
        System.out.println("[shelfmod] static accessors: made " + PantryAccess.pantry$made() + ", brand " + PantryAccess.pantry$brand()
                + ", a " + made.getClass().getSimpleName());
        System.out.println("[shelfmod] a pantry is kept: " + (((Object) made) instanceof test.shelf.Kept k ? k.shelfmod$kept() : "no"));
        System.out.println("[shelfmod] a pantry is bare: " + (((Object) made) instanceof test.shelf.mixin.BareMixin));
        System.out.println("[shelfmod] shelved: " + made.shelve(4));
        System.out.println("[shelfmod] ASM: " + Asm.made());
        net.minecraft.world.level.Churn churn = new net.minecraft.world.level.Churn();
        System.out.println("[shelfmod] churn: " + ((ChurnSensitive) (Object) churn).shelfmod$turn() + ", " + churn.pour(2)
                + ", " + churn.pour("a jug"));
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
