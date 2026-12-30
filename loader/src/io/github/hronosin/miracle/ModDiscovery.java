package io.github.hronosin.miracle;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/** Finds mod jars in the mods folder and reads their {@code miracle.mod.toml}. */
final class ModDiscovery {

    static final String METADATA_FILE = "miracle.mod.toml";

    static final String BAKE_INFO = "META-INF/miracle/bake.toml";

    /**
     * {@code entrypoint} is null for a library mod: it only brings classes for other mods.
     * {@code bake} is null for a mod that never went through miracle-bake.
     * {@code provides}: other ids it answers to. {@code namespace}: where its classes go when another mod has
     * namesakes ({@link Namespaces}), or null.
     */
    record ModInfo(String id, String name, String version, String entrypoint, List<String> authors, Path jar,
                   BakeInfo bake, List<Dependencies.Requirement> depends, String icon,
                   List<Dependencies.Requirement> entangles, boolean experimental, ModCard card, List<String> provides,
                   String namespace) {
        String display() {
            return name + " (" + id + " " + version + (experimental ? ", experimental" : "") + ")";
        }

        /** The same mod, read from another jar, its entrypoint by the name it has there. */
        ModInfo in(Path jar, String entrypoint) {
            return new ModInfo(id, name, version, entrypoint, authors, jar, bake, depends, icon, entangles, experimental, card, provides, namespace);
        }

        boolean library() {
            return entrypoint == null;
        }
    }

    /** Written by miracle-bake: versions with a ready-made variant, and unobfuscated versions it was checked on. */
    record BakeInfo(List<String> baked, List<String> checked) {
    }

    static final class DiscoveryException extends Exception {
        DiscoveryException(String msg) {
            super(msg);
        }
    }

    private ModDiscovery() {
    }

    /** Mods sorted by id, so load order never depends on the file system's mood. */
    static List<ModInfo> discover(Path modsDir) throws IOException, DiscoveryException {
        return discover(modsDir, List.of());
    }

    /** {@link #discover(Path)}, with more jars than the folder's: other loaders' mods, translated ({@link Foreign}). */
    static List<ModInfo> discover(Path modsDir, List<Path> more) throws IOException, DiscoveryException {
        if (!Files.isDirectory(modsDir)) {
            Log.info("No mods folder at " + modsDir.toAbsolutePath() + ", creating an empty one.");
            Files.createDirectories(modsDir);
            return List.of();
        }

        List<Path> jars = jarsIn(modsDir, true);
        if (!more.isEmpty()) {
            List<Path> all = new ArrayList<>(jars);
            all.addAll(more);
            jars = all;
        }

        List<ModInfo> mods = new ArrayList<>();
        Map<String, Path> seen = new HashMap<>();
        for (Path jar : jars) {
            ModInfo info = read(jar);
            if (info == null) {
                continue;
            }
            Path clash = seen.putIfAbsent(info.id(), jar);
            if (clash != null) {
                ModInfo other = mods.stream().filter(m -> m.id().equals(info.id())).findFirst().orElseThrow();
                if (other.experimental() != info.experimental()) {
                    throw new DiscoveryException("Both channels of '" + info.id() + "' are here: " + clash.getFileName()
                            + " and " + jar.getFileName() + ". Keep one: the experimental one has everything the stable one has.");
                }
                throw new DiscoveryException("Two mods claim the id '" + info.id() + "': "
                        + clash.getFileName() + " and " + jar.getFileName() + ". Delete one of them.");
            }
            mods.add(info);
        }
        mods.sort(Comparator.comparing(ModInfo::id));
        return mods;
    }

    /**
     * The jars of the mods folder, by name: {@code .jar} in any case ({@code Mod.JAR} from Windows too, since 1.50);
     * not a hidden file (macOS leaves {@code ._mod.jar} beside each jar copied to a USB stick: no jar at all, which
     * stopped the start), nor a link to nothing, each with a word when {@code say}.
     */
    static List<Path> jarsIn(Path modsDir, boolean say) throws IOException {
        List<Path> jars = new ArrayList<>();
        try (Stream<Path> s = Files.list(modsDir)) {
            for (Path p : s.sorted().toList()) {
                String name = p.getFileName().toString();
                if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(".jar")) {
                    continue;
                }
                if (name.startsWith(".")) {
                    if (say) {
                        Log.info(name + " is a hidden file (macOS leaves ._ ones beside copied jars): skipping it.");
                    }
                } else if (Files.isRegularFile(p)) {
                    jars.add(p);
                } else if (say && Files.isSymbolicLink(p)) {
                    Log.warn(name + " is a link to nothing (" + Files.readSymbolicLink(p) + "): skipping it.");
                }
            }
        }
        return jars;
    }

    private static ModInfo read(Path jar) throws IOException, DiscoveryException {
        try {
            return readJar(jar);
        } catch (java.nio.file.NoSuchFileException | java.nio.file.InvalidPathException e) {
            // listed, yet not there by its name: bytes this system's encoding can't make a name of (an archive's
            // cp1251 names on Linux), which Java can list but not open
            throw new DiscoveryException("Can't open " + jar.getFileName() + ": its name doesn't fit this system's"
                    + " character encoding (" + System.getProperty("sun.jnu.encoding") + "). Rename it with plain letters.");
        } catch (java.util.zip.ZipException | java.io.EOFException e) {
            throw new DiscoveryException(jar.getFileName() + " isn't a readable jar (" + e.getMessage() + "): a broken"
                    + " or unfinished download? Download it again, or take it out of mods/.");
        }
    }

    /** One opening of the jar for all of it (1.50: it was opened again for the card). */
    private static ModInfo readJar(Path jar) throws IOException, DiscoveryException {
        try (JarFile jf = new JarFile(jar.toFile())) {
            return readJar(jar, jf);
        }
    }

    private static ModInfo readJar(Path jar, JarFile jf) throws IOException, DiscoveryException {
        String text;
        String bakeText = null;
        {
            var entry = jf.getJarEntry(METADATA_FILE);
            if (entry == null) {
                if (jf.getJarEntry(Foreign.FABRIC) == null) {      // a Fabric mod: Foreign has had its say
                    Log.warn(jar.getFileName() + " has no " + METADATA_FILE + ": not a Miracle mod, skipping.");
                }
                return null;
            }
            try (InputStream in = jf.getInputStream(entry)) {
                text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            var bakeEntry = jf.getJarEntry(BAKE_INFO);
            if (bakeEntry != null) {
                try (InputStream in = jf.getInputStream(bakeEntry)) {
                    bakeText = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }

        BakeInfo bake = null;
        if (bakeText != null) {
            try {
                Map<String, Object> b = MiniToml.parse(bakeText);
                bake = new BakeInfo(optionalList(b, "baked"), optionalList(b, "checked"));
            } catch (MiniToml.ParseException e) {
                throw new DiscoveryException(jar.getFileName() + ": broken " + BAKE_INFO + ", " + e.getMessage());
            }
        }

        Map<String, Object> toml;
        try {
            toml = MiniToml.parse(text);
        } catch (MiniToml.ParseException e) {
            throw new DiscoveryException(jar.getFileName() + ": broken " + METADATA_FILE + ", " + e.getMessage());
        }

        String id = requireString(toml, "id", jar);
        if (!id.matches("[a-z][a-z0-9_-]{1,63}")) {
            throw new DiscoveryException(jar.getFileName() + ": mod id '" + id
                    + "' must be 2-64 chars of a-z, 0-9, '-' or '_', starting with a letter");
        }
        if (id.equals("miracle")) {
            throw new DiscoveryException(jar.getFileName() + ": the id 'miracle' belongs to the loader itself."
                    + " Pick another; humility is a virtue.");
        }
        // No entrypoint: a library, which only brings classes for other mods. Say so explicitly
        // (library = true), so a forgotten entrypoint doesn't silently turn a mod into a library.
        boolean library = Boolean.TRUE.equals(toml.get("library"));
        String entrypoint = library ? null : requireString(toml, "entrypoint", jar);
        String channel = optionalString(toml, "channel", "stable");
        if (!channel.equals("stable") && !channel.equals("experimental")) {
            throw new DiscoveryException(jar.getFileName() + ": " + METADATA_FILE + ", channel = \"" + channel
                    + "\": a library comes as \"stable\" (the default) or \"experimental\"");
        }
        String name = optionalString(toml, "name", id);
        String version = optionalString(toml, "version", "0.0.0");
        List<String> authors = optionalList(toml, "authors");
        List<Dependencies.Requirement> depends = new ArrayList<>();
        for (String d : optionalList(toml, "depends")) {
            try {
                depends.add(Dependencies.Requirement.parse(d));
            } catch (IllegalArgumentException e) {
                throw new DiscoveryException(jar.getFileName() + ": " + METADATA_FILE + ", depends: " + e.getMessage());
            }
        }
        List<Dependencies.Requirement> entangles = new ArrayList<>();
        for (String d : optionalList(toml, "entangles")) {
            try {
                entangles.add(Dependencies.Requirement.parse(d));
            } catch (IllegalArgumentException e) {
                throw new DiscoveryException(jar.getFileName() + ": " + METADATA_FILE + ", entangles: " + e.getMessage());
            }
        }
        List<String> provides = optionalList(toml, "provides");
        for (String other : provides) {
            if (!other.matches("[a-z][a-z0-9_-]{1,63}") || other.equals("miracle")) {
                throw new DiscoveryException(jar.getFileName() + ": " + METADATA_FILE + ", provides: '" + other + "' is not a mod's id");
            }
        }
        String namespace = optionalString(toml, "namespace", null);
        if (namespace != null) {
            try {
                namespace = Namespaces.check(namespace);
            } catch (IllegalArgumentException e) {
                throw new DiscoveryException(jar.getFileName() + ": " + METADATA_FILE + ", " + e.getMessage());
            }
        }
        ModCard card;
        try {
            card = ModCard.read(toml, jar.getFileName().toString(), p -> jf.getJarEntry(p) != null, Log::warn);
        } catch (IllegalArgumentException e) {
            throw new DiscoveryException(e.getMessage());
        }
        return new ModInfo(id, name, version, entrypoint, authors, jar, bake, List.copyOf(depends), card.icon(),
                List.copyOf(entangles), channel.equals("experimental"), card, List.copyOf(provides), namespace);
    }

    private static String requireString(Map<String, Object> toml, String key, Path jar) throws DiscoveryException {
        Object v = toml.get(key);
        if (!(v instanceof String s) || s.isBlank()) {
            throw new DiscoveryException(jar.getFileName() + ": " + METADATA_FILE + " needs " + key + " = \"...\"");
        }
        return s;
    }

    private static String optionalString(Map<String, Object> toml, String key, String fallback) {
        return toml.get(key) instanceof String s && !s.isBlank() ? s : fallback;
    }

    @SuppressWarnings("unchecked")
    private static List<String> optionalList(Map<String, Object> toml, String key) {
        return toml.get(key) instanceof List<?> l ? (List<String>) l : List.of();
    }
}
