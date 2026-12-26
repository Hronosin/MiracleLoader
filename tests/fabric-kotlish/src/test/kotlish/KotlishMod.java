package test.kotlish;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.Still;

/**
 * {@code class KotlishMod : ModInitializer { companion object { @JvmStatic fun proof(...) } }} as
 * kotlinc makes it (Veinminer's Veinminer, javap): a public constructor, the companion a nested
 * class in {@code public static final Companion}, a {@code @JvmStatic} function a static method
 * calling it.
 */
public final class KotlishMod implements ModInitializer {
    public static final Companion Companion = new Companion(null);

    @Override
    public void onInitialize() {
        Still still = new Still();
        System.out.println("[kotlish] main: " + KotlishKt.shout$default("ko", 0, 2, null) + " proof " + proof(still)
                + ", batch " + ((test.kotlish.mixin.StillDuck) still).kotlish$batch());
        FabricLoader.getInstance().getEntrypoints("kotlish:greet", Runnable.class).forEach(Runnable::run);
        FabricLoader.getInstance().getEntrypoints("kotlish:greeter", Runnable.class).forEach(Runnable::run);
        FabricLoader.getInstance().getEntrypoints("kotlish:plain", Runnable.class).forEach(Runnable::run);
        // asked as Object, as a mod listing every mod's entrypoints does (libIPN's client one is a function): the
        // containers come, each made only when taken, as under Fabric
        var plain = FabricLoader.getInstance().getEntrypointContainers("kotlish:plain", Object.class);
        String taken;
        try {
            taken = String.valueOf(plain.getFirst().getEntrypoint());
        } catch (net.fabricmc.loader.api.EntrypointException ex) {
            taken = ex.getCause().getMessage();
        }
        System.out.println("[kotlish] containers asked as Object: " + plain.size() + " (" + plain.getFirst().getDefinition()
                + "), taken: " + taken);
        var c = FabricLoader.getInstance().getEntrypointContainers("client", Object.class).stream()
                .filter(x -> x.getProvider().getMetadata().getId().equals("kotlish")).findFirst().orElseThrow();
        System.out.println("[kotlish] client entrypoint asked again: " + c.getDefinition() + " the object "
                + (c.getEntrypoint() == KotlishBoot.INSTANCE));
    }

    public static final int proof(Still still) {
        return Companion.proof(still);
    }

    public static final class Companion {
        private Companion() {
        }

        // what kotlinc writes for the companion's constructor (kotlin.jvm.internal.DefaultConstructorMarker)
        public /* synthetic */ Companion(Object marker) {
            this();
        }

        public final int proof(Still still) {
            return still.brew(true) * 1000 + still.brew(false);
        }
    }
}
