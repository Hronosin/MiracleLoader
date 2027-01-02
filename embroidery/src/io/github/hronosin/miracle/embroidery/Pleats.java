package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.rgct.Rgct;

import java.util.List;

/**
 * Where Fabric API's biome, registry, object builder and (old) resource loader modules meet the
 * game: biome modifications as a server is made ({@link Quilts}), registries' entry-added events
 * ({@link Spools}), default attributes and entity data serializers ({@link Batting}), and the
 * shared state of a server reload for its listeners ({@link Reloads}). Each only when a mod names it.
 * No game type here: this runs while the game's classes are being transformed.
 */
final class Pleats {

    private static final String BIOME = "net.minecraft.world.level.biome.Biome";
    private static final String GENERATION = "net.minecraft.world.level.biome.BiomeGenerationSettings";

    private Pleats() {
    }

    static void install(Rgct rgct, Pattern p, boolean client, List<String> done) {
        if (p.namesUnder("biome/v1/")) {
            // Fabric's class tweaker, as Open Sesame: the biome's parts to be changed in place
            rgct.target(BIOME + "$ClimateSettings").sesame(Rgct.Sesame.ACCESSIBLE)
                    .sesame(Rgct.Sesame.ACCESSIBLE, "<init>", "(ZFLnet/minecraft/world/level/biome/Biome$TemperatureModifier;F)V");
            for (String field : new String[] {"climateSettings", "attributes", "specialEffects"}) {
                rgct.target(BIOME).sesame(Rgct.Sesame.ACCESSIBLE, field).sesame(Rgct.Sesame.MUTABLE, field);
            }
            for (String field : new String[] {"carvers", "features", "boneMealFeatures", "featureSet"}) {
                rgct.target(GENERATION).sesame(Rgct.Sesame.ACCESSIBLE, field).sesame(Rgct.Sesame.MUTABLE, field);
            }
            rgct.target("net.minecraft.world.level.chunk.ChunkGenerator")
                    .sesame(Rgct.Sesame.ACCESSIBLE, "featuresPerStep").sesame(Rgct.Sesame.MUTABLE, "featuresPerStep");
            rgct.target("net.minecraft.core.MappedRegistry").sesame(Rgct.Sesame.ACCESSIBLE, "registrationInfos");
            // Fabric's MinecraftServerMixin: at the return of the server's constructor
            rgct.target("net.minecraft.server.MinecraftServer").method("<init>")
                    .interceptReturn(ctx -> Quilts.serverMade(ctx.self()));
            done.add("biome modifications");
        }
        if (p.names("event/registry/RegistryEntryAddedCallback")) {
            // Fabric's MappedRegistryMixin: at the return of register
            rgct.target("net.minecraft.core.MappedRegistry").method("register",
                            "(Lnet/minecraft/resources/ResourceKey;Ljava/lang/Object;Lnet/minecraft/core/RegistrationInfo;)Lnet/minecraft/core/Holder$Reference;")
                    .interceptReturn(ctx -> Spools.added(ctx.self(), ctx.arg(0), ctx.arg(1)));
            done.add("registry entry events");
        }
        if (p.names("object/builder/v1/entity/FabricDefaultAttributeRegistry")
                || p.names("object/builder/v1/entity/FabricDefaultAttributeRegistry$ModifyDefaultAttribute")) {
            rgct.target("net.minecraft.world.entity.ai.attributes.DefaultAttributes")
                    .sesame(Rgct.Sesame.ACCESSIBLE, "SUPPLIERS").sesame(Rgct.Sesame.MUTABLE, "SUPPLIERS");
            rgct.target("net.minecraft.world.entity.ai.attributes.AttributeSupplier").sesame(Rgct.Sesame.ACCESSIBLE, "instances");
            rgct.target("net.minecraft.world.entity.ai.attributes.AttributeSupplier$Builder").sesame(Rgct.Sesame.ACCESSIBLE, "builder");
            registriesFrozen(rgct);
            done.add("default attributes");
        }
        if (p.names("object/builder/v1/entity/FabricEntityDataRegistry")) {
            rgct.target("net.minecraft.network.syncher.EntityDataSerializers").sesame(Rgct.Sesame.ACCESSIBLE, "SERIALIZERS");
            done.add("entity data serializers");
        }
    }

    /**
     * Fabric's BuiltInRegistriesMixin fires MODIFY at the end of bootStrap, whose freeze Fabric API
     * puts off until the mods have started; OPWGB puts it off too. So: at the return of the game's
     * registries' freeze (26.3: BuiltInRegistries' own; 26.4, its fallback: their builder's).
     */
    static void registriesFrozen(Rgct rgct) {
        rgct.target("net.minecraft.core.registries.BuiltInRegistries").method("freeze", "()V")
                .interceptReturn(ctx -> Batting.registriesMade(null));
    }

    /** Whether a mod names Fabric's resource loader, v1 or the old v0 (which stands on v1). */
    static boolean reloadListeners(Pattern p) {
        return p.names("resource/v1/ResourceLoader") || p.names("resource/ResourceManagerHelper");
    }

    /**
     * Fabric's ReloadableServerResourcesMixin: the reload's registries (with their tags) and
     * features, for the marker that puts them into its shared state.
     */
    static void serverReloadState(Rgct rgct) {
        rgct.target("net.minecraft.server.ReloadableServerResources").method("lambda$loadResources$2")
                .interceptHead(ctx -> Reloads.serverReloading(ctx.arg(0), ctx.arg(1)));
    }
}
