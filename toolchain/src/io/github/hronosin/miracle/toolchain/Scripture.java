package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.jar.JarFile;

/**
 * Scripture: the {@code data/} and {@code assets/} folders inside your mod's jar, revealed to the
 * game as if they were its own. Known as {@link Resources} to the secular.
 *
 * <pre>{@code
 * // resources/data/my_mod/recipe/dirt_to_diamond.json   -> a recipe
 * // resources/assets/my_mod/lang/en_us.json             -> translations
 * public void onLaunch() {
 *     Scripture.reveal();
 * }
 * }</pre>
 *
 * <p>Recipes, loot tables, tags, advancements, structures (data), and textures, models, sounds,
 * translations (assets): anything the game reads from a data pack or a resource pack. Your
 * files join the game's built-in packs, so they're always on and need no pack menu. Use your own
 * namespace (your mod id with {@code _} instead of {@code -}) for your own things.
 *
 * <p>Since 1.6 each mod's files are a pack of their own, right above vanilla's (and below every
 * pack a player adds), so they work the way a data pack's or a resource pack's do: what the game
 * merges across packs merges, with vanilla's and with other mods' (tags, unless
 * {@code "replace": true}, such as {@code data/minecraft/tags/block/mineable/pickaxe.json} or
 * {@code data/c/tags/item/ingots.json}; atlases; {@code sounds.json}; languages), and anything
 * else replaces the file below it (a vanilla recipe, model or texture).
 *
 * <p>Since 1.49 a {@code pack.mcmeta} in the jar may lay folders over them for some versions of the
 * game ({@code "overlays"}), as in any pack.
 */
public class Scripture {

    static final String KEY = "scripture";

    protected Scripture() {
    }

    /** Adds your jar's {@code data/} and {@code assets/} to the game's built-in data and resource packs. */
    public static void reveal() {
        Faithful.join("Scripture.reveal", KEY, Boolean.TRUE);
    }

    /** Startup: notes the mod's jar; one hook for every mod's pack is installed by {@link #installPsalter}. */
    static void install(Rgct rgct, boolean revealNow) {
        install(rgct.modId(), revealNow);
    }

    /** The same for a mod by id: a translated Fabric mod's pack, in the library's own name. */
    static void install(String modId, boolean revealNow) {
        Path jar = Mods.of(modId).jar();
        Set<String> namespaces = namespaces(jar);
        if (namespaces.isEmpty() && !revealNow) {
            io.github.hronosin.miracle.Log.warn("MiracleToolChain: " + modId + " reveals its scripture, but "
                    + jar.getFileName() + " has no data/<namespace>/ or assets/<namespace>/ folders. Nothing to reveal.");
        }
        Faithful.foresee(modId, KEY);
        List<Boolean> revealed = Faithful.list(modId, KEY);
        if (revealNow) {
            revealed.add(Boolean.TRUE);
        }
        if (!namespaces.isEmpty()) {
            PSALTER.add(new Psalm(modId, new Holy(jar), revealed));
        }
    }

    // --- each mod's files: a pack of its own, right above vanilla's ----------------------------------

    /** A mod with data/ or assets/ in its jar, and whether it has revealed them. */
    private record Psalm(String modId, Holy root, List<Boolean> revealed) {
    }

    private static final List<Psalm> PSALTER = new CopyOnWriteArrayList<>();

    /**
     * Startup, after every mod's install: one hook, in the library's name, that puts each mod's
     * pack (then the {@link Canon}'s) right above vanilla's in every resource manager the game makes (resource packs, data
     * packs, /reload, the client's known packs). One hook for all, so mods never compete for the
     * same argument.
     */
    static void installPsalter(Rgct rgct) {
        rgct.target("net.minecraft.server.packs.resources.MultiPackResourceManager")
                .method("<init>", "(Lnet/minecraft/server/packs/PackType;Ljava/util/List;)V")
                .interceptHead(ctx -> {
                    List<?> packs = (List<?>) ctx.arg(1);
                    List<?> with = withPsalms(packs, ctx.arg(0));
                    if (with != packs) {
                        ctx.setArg(1, with);
                    }
                });
    }

    /** Whether {@code packId} is one of the packs this library adds for mods (a mod's revealed scripture, or a library's book). */
    public static boolean isMods(String packId) {
        return packId.startsWith("miracle/") || Canon.BOOKS.stream().anyMatch(b -> b.packId().equals(packId));
    }

    /**
     * Each revealed mod's pack (and the {@link Canon}'s books) for {@code type} (a {@code PackType}), alone, in mod
     * order: for Miracle Embroidery's stand-in of Fabric's {@code ModResourcePackCreator} (since 1.55.1).
     */
    @io.github.hronosin.miracle.api.Internal
    public static List<?> modPacks(Object type) {
        return withPsalms(List.of(), type);
    }

    /** The packs, with each revealed mod's pack right after vanilla's (or first), in mod order. */
    static List<?> withPsalms(List<?> packs, Object type) {
        return Choirloft.withPsalms(packs, (PackType) type);
    }

    /** The packs made, apart: Java checking this would load the game's chat and pack classes with Scripture, inside transform(). */
    private static final class Choirloft {
        @SuppressWarnings("unchecked")
        static List<?> withPsalms(List<?> packs, PackType type) {
            List<PackResources> mine = new ArrayList<>();
            for (Psalm p : PSALTER) {
                if (!p.revealed().isEmpty()) {
                    PackLocationInfo info = new PackLocationInfo("miracle/" + p.modId(), Component.literal(p.modId()),
                            PackSource.BUILT_IN, Optional.empty());
                    Path root = p.root().get();
                    mine.add(new PathPackResources(info, root));
                    for (String overlay : overlays(info, root, type)) {
                        mine.add(new PathPackResources(info, root.resolve(overlay)));
                    }
                }
            }
            for (Canon.Book b : Canon.BOOKS) {
                mine.add(new PathPackResources(new PackLocationInfo(b.packId(), b.title(), PackSource.BUILT_IN, Optional.empty()), b.root()));
            }
            if (mine.isEmpty()) {
                return packs;
            }
            List<PackResources> out = new ArrayList<>((List<PackResources>) packs);
            int at = 0;
            for (int i = 0; i < out.size(); i++) {
                if ("vanilla".equals(out.get(i).packId())) {
                    at = i + 1;
                    break;
                }
            }
            out.addAll(at, mine);
            return out;
        }

        /** The folders the mod's {@code pack.mcmeta} lays over its files for this version of the game, as any pack's; most say none. */
        private static List<String> overlays(PackLocationInfo info, Path root, PackType type) {
            Path mcmeta = root.resolve("pack.mcmeta");
            try {
                if (!Files.isRegularFile(mcmeta) || !Files.readString(mcmeta).contains("overlays\"")) {
                    return List.of();
                }
            } catch (IOException e) {
                io.github.hronosin.miracle.Log.warn("MiracleToolChain: can't read " + info.id() + "'s pack.mcmeta: " + e);
                return List.of();
            }
            Pack.Metadata read = Pack.readPackMetadata(info, new PathPackResources.PathResourcesSupplier(root),
                    SharedConstants.getCurrentVersion().packVersion(type), type);
            return read == null ? List.of() : read.overlays();      // null: the game says why in its log
        }
    }

    /** Namespaces under data/ and assets/. */
    static Set<String> namespaces(Path jar) {
        Set<String> out = new TreeSet<>();
        try (JarFile jf = new JarFile(jar.toFile())) {
            jf.stream().forEach(e -> {
                String[] parts = e.getName().split("/");
                if (parts.length >= 3 && (parts[0].equals("data") || parts[0].equals("assets")) && !parts[1].isEmpty()) {
                    out.add(parts[1]);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    /** The jar, opened as a file system the first time the game asks, and kept open. */
    private static final class Holy {
        private final Path jar;
        private Path root;

        Holy(Path jar) {
            this.jar = jar;
        }

        synchronized Path get() {
            if (root == null) {
                try {
                    FileSystem fs = FileSystems.newFileSystem(jar);
                    root = fs.getPath("/");
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            return root;
        }
    }
}
