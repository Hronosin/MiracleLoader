package net.fabricmc.fabric.impl.resource.pack;

import io.github.hronosin.miracle.toolchain.Scripture;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.world.flag.FeatureFlagSet;

import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Miracle Embroidery's stand-in for Fabric API's (an inside class, which some mods reach for
 * anyway: REI gathers the mods' data packs with it for its local recipes): the mods' packs, each a
 * {@link Pack}, as MiracleToolChain's Scripture makes them for the game (SPEC 9.8), always on.
 */
public class ModResourcePackCreator implements RepositorySource {

    private final PackType type;

    public ModResourcePackCreator(PackType type) {
        this.type = type;
    }

    protected ModResourcePackCreator(PackType type, boolean programmerArt) {
        this(type);
    }

    @Override
    public void loadPacks(Consumer<Pack> consumer) {
        // one pack per mod: its files, then the overlays its pack.mcmeta lays over them for this game (the same id)
        java.util.Map<String, List<PackResources>> byId = new java.util.LinkedHashMap<>();
        for (Object o : Scripture.modPacks(type)) {
            PackResources r = (PackResources) o;
            byId.computeIfAbsent(r.packId(), k -> new java.util.ArrayList<>()).add(r);
        }
        for (List<PackResources> layers : byId.values()) {
            PackResources base = layers.getFirst();
            PackLocationInfo info = base.location();
            Pack.Metadata metadata = new Pack.Metadata(info.title(), PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), List.of());
            consumer.accept(new Pack(info, new Pack.ResourcesSupplier() {
                @Override
                public net.minecraft.server.packs.PackMetadataResources openMetadata(PackLocationInfo location) {
                    return base;
                }

                @Override
                public Stream<PackResources> openResources(PackLocationInfo location, Pack.Metadata m) {
                    return layers.stream();
                }
            }, metadata, new PackSelectionConfig(true, Pack.Position.TOP, true)));
        }
    }
}
