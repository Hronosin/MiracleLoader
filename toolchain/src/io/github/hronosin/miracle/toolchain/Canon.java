package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Packs a mod brings besides its own files (folders of its jar): always on, right above the mods'
 * own packs ({@link #add}), or offered in the resource pack menu, on or off at first
 * ({@link #offer}). For Miracle Embroidery's built-in packs of Fabric mods. Not for mods: they
 * reveal their scripture ({@link Scripture}).
 */
public final class Canon {
    record Book(String packId, Component title, Path root) {
    }

    record Offer(String packId, Component title, Path root, boolean onAtFirst) {
    }

    static final List<Book> BOOKS = new CopyOnWriteArrayList<>();
    static final List<Offer> OFFERS = new CopyOnWriteArrayList<>();

    /** Where the packs once turned on at first are noted, so a player who turned one off finds it off. */
    private static final Path SEEN = Path.of(System.getProperty("miracle.configDir", "config")).resolve("miracle-canon-seen.txt");

    private Canon() {
    }

    /** {@code root} (a folder with {@code assets/} or {@code data/}) as the pack {@code packId}, from the next reload on. */
    public static void add(String packId, Component title, Path root) {
        if (BOOKS.stream().noneMatch(b -> b.packId().equals(packId))) {
            BOOKS.add(new Book(packId, title, root));
        }
    }

    /**
     * {@code root} (a resource pack: {@code pack.mcmeta} and {@code assets/}) in the client's
     * resource pack menu as {@code packId}; {@code onAtFirst}: turned on the first time it's seen.
     */
    public static void offer(String packId, Component title, Path root, boolean onAtFirst) {
        if (OFFERS.stream().noneMatch(o -> o.packId().equals(packId))) {
            OFFERS.add(new Offer(packId, title, root, onAtFirst));
        }
    }

    /** Startup, on a client: the offered packs join the resource pack menu, and the ones on at first are turned on once. */
    static void install(Rgct rgct) {
        rgct.target("net.minecraft.server.packs.repository.PackRepository")
                .method("<init>", "([Lnet/minecraft/server/packs/repository/RepositorySource;)V")
                .interceptHead(ctx -> {
                    RepositorySource[] sources = (RepositorySource[]) ctx.arg(0);
                    if (Arrays.stream(sources).anyMatch(s -> s.getClass().getSimpleName().equals("ClientPackSource"))) {
                        RepositorySource[] with = Arrays.copyOf(sources, sources.length + 1);
                        with[sources.length] = Canon::offered;
                        ctx.setArg(0, with);
                    }
                });
        rgct.target("net.minecraft.client.Options")
                .method("loadSelectedResourcePacks", "(Lnet/minecraft/server/packs/repository/PackRepository;)V")
                .interceptHead(ctx -> onAtFirst(((net.minecraft.client.Options) ctx.self()).resourcePacks));
    }

    private static void offered(java.util.function.Consumer<Pack> out) {
        Vestry.offered(out);
    }

    /** The packs made, apart: Java checking this would load the game's pack classes with Canon, inside transform(). */
    private static final class Vestry {
        static void offered(java.util.function.Consumer<Pack> out) {
            for (Offer o : OFFERS) {
                Pack pack = Pack.readMetaAndCreate(new PackLocationInfo(o.packId(), o.title(), PackSource.BUILT_IN, Optional.empty()),
                        new PathPackResources.PathResourcesSupplier(o.root()), PackType.CLIENT_RESOURCES,
                        new PackSelectionConfig(false, Pack.Position.TOP, false));
                if (pack != null) {
                    out.accept(pack);
                } else {
                    Log.warn("MiracleToolChain: the pack " + o.packId() + " can't be offered: no pack.mcmeta it can read in " + o.root());
                }
            }
        }
    }

    /** The packs on at first that were never seen: turned on, and noted. */
    private static void onAtFirst(List<String> selected) {
        Set<String> seen = new LinkedHashSet<>();
        try {
            if (Files.isRegularFile(SEEN)) {
                seen.addAll(Files.readAllLines(SEEN));
            }
        } catch (IOException e) {
            Log.warn("MiracleToolChain: can't read " + SEEN + ": " + e.getMessage());
        }
        List<String> fresh = new ArrayList<>();
        for (Offer o : OFFERS) {
            if (o.onAtFirst() && seen.add(o.packId())) {
                fresh.add(o.packId());
                if (!selected.contains(o.packId())) {
                    selected.add(o.packId());
                }
            }
        }
        if (!fresh.isEmpty()) {
            try {
                Files.createDirectories(SEEN.toAbsolutePath().getParent());
                Files.write(SEEN, seen);
            } catch (IOException e) {
                Log.warn("MiracleToolChain: can't note " + SEEN + ": " + e.getMessage());
            }
        }
    }
}
