package io.github.hronosin.miracle;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

/**
 * Two mods with a class of the same full name (since 1.51). All mods share one class loader, so both
 * would get the first jar's, in silence. A mod may say where it belongs, as in C++, with any tags after:
 * {@code namespace = "hronosin::legacy::client#old#by_vasya"}; when its class meets a namesake, its own
 * package moves there ({@code client.LegacyClient} to {@code ns.hronosin.legacy.client.$old...client.LegacyClient}),
 * before anything is loaded, in its jar and in those of the mods that depend on it. Nothing moves where
 * nothing clashes. Mods without one keep their names, and a clash between them is said at the start.
 *
 * <p>Only the constant pool's texts are written anew: names, descriptors, signatures, and strings that are
 * exactly a moved class's name (for {@code Class.forName}). No bytecode changes.
 */
final class Namespaces {

    /** Part of the cache's key: up when what's written changes. */
    private static final String FORMAT = "1";
    private static final String VARIANTS = "META-INF/miracle/baked/";

    private Namespaces() {
    }

    /** The namespace as it's written, checked; said wrong, what's wrong with it. */
    static String check(String namespace) {
        String[] parts = namespace.split("#", -1);
        for (String part : parts[0].split("::", -1)) {
            if (!part.matches("[a-z][a-z0-9_]*")) {
                throw new IllegalArgumentException("namespace = \"" + namespace + "\": '" + part + "' must be a-z, 0-9 or '_', starting"
                        + " with a letter. Like C++, with any tags after: \"author::mod#old#fork_by_someone\"");
            }
        }
        for (int i = 1; i < parts.length; i++) {
            if (!parts[i].matches("[\\p{L}\\p{N}_-]+")) {
                throw new IllegalArgumentException("namespace = \"" + namespace + "\": the tag '" + parts[i]
                        + "' must be a word: letters of any language, digits, '_' or '-'");
            }
        }
        return namespace;
    }

    /** Where the namespace's classes go, as a path: under ns/, so none is java/ or the game's; tags marked with a $. */
    static String folder(String namespace) {
        String[] parts = namespace.split("#", -1);
        StringBuilder s = new StringBuilder("ns/").append(parts[0].replace("::", "/")).append('/');
        for (int i = 1; i < parts.length; i++) {
            s.append('$');
            parts[i].chars().forEach(c -> {
                if (c < 128 && c != '-') {
                    s.append((char) c);
                } else {
                    s.append('$').append(Integer.toHexString(c)).append('$');     // jars' names and URLs stay plain
                }
            });
            s.append('/');
        }
        return s.toString();
    }

    /** The mods, those with a namesake moved read from jars made for it (kept in {@code .miracle/namespaces}). */
    static List<ModDiscovery.ModInfo> settle(List<ModDiscovery.ModInfo> mods, Set<Path> translated, Path cache) throws IOException {
        List<Map<String, Long>> classes = new ArrayList<>();
        Map<String, Integer> first = new LinkedHashMap<>();
        Map<String, List<Integer>> clashes = new TreeMap<>();
        for (int i = 0; i < mods.size(); i++) {
            Map<String, Long> own = classesOf(mods.get(i).jar());
            classes.add(own);
            for (var e : own.entrySet()) {
                Integer one = first.putIfAbsent(e.getKey(), i);
                if (one != null) {
                    clashes.computeIfAbsent(e.getKey(), k -> new ArrayList<>(List.of(one))).add(i);
                }
            }
        }
        // the very same class in both (a small library both carry) is no clash
        clashes.entrySet().removeIf(e -> e.getValue().stream().map(i -> classes.get(i).get(e.getKey())).distinct().count() == 1);
        if (clashes.isEmpty()) {
            return mods;
        }

        List<Set<String>> packages = new ArrayList<>();
        mods.forEach(m -> packages.add(new TreeSet<>()));
        Map<String, Integer> stays = new LinkedHashMap<>();
        Map<List<Integer>, List<String>> unsettled = new LinkedHashMap<>();
        clashes.forEach((name, who) -> {
            int keeper = who.stream().filter(i -> mods.get(i).namespace() == null).findFirst().orElse(who.getFirst());
            stays.put(name, keeper);
            for (int i : who) {
                if (i == keeper) {
                    continue;
                }
                if (mods.get(i).namespace() != null && name.indexOf('/') > 0) {
                    packages.get(i).add(name.substring(0, name.lastIndexOf('/') + 1));      // whole: its classes see each other's package-private
                } else {
                    unsettled.computeIfAbsent(List.of(keeper, i), k -> new ArrayList<>()).add(name.replace('/', '.'));
                }
            }
        });

        // where each mod's classes go
        List<Map<String, String>> moved = new ArrayList<>();
        Map<String, Integer> taken = new LinkedHashMap<>();
        for (int i = 0; i < mods.size(); i++) {
            Map<String, String> to = new TreeMap<>();
            for (String name : classes.get(i).keySet()) {
                if (name.indexOf('/') > 0 && packages.get(i).contains(name.substring(0, name.lastIndexOf('/') + 1))) {
                    String there = folder(mods.get(i).namespace()) + name;
                    to.put(name, there);
                    Integer other = taken.putIfAbsent(there, i);
                    if (other != null && !classes.get(other).get(name).equals(classes.get(i).get(name))) {
                        throw new MiracleFailure(file(mods.get(other)) + " and " + file(mods.get(i)) + " both live in the namespace "
                                + mods.get(i).namespace() + ", each with its own " + name.replace('/', '.')
                                + ". One of them needs a tag of its own: namespace = \"" + mods.get(i).namespace() + "#something\".");
                    }
                }
            }
            moved.add(to);
        }

        // and the mods built on a moved one find its classes where they went
        Map<String, Integer> byId = new LinkedHashMap<>();
        for (int i = 0; i < mods.size(); i++) {
            byId.put(mods.get(i).id(), i);
        }
        List<ModDiscovery.ModInfo> out = new ArrayList<>();
        for (int i = 0; i < mods.size(); i++) {
            ModDiscovery.ModInfo m = mods.get(i);
            Map<String, String> names = new TreeMap<>(moved.get(i));
            Set<Integer> needs = new TreeSet<>();
            needs(m, mods, byId, needs);
            for (int d : needs) {
                for (var e : moved.get(d).entrySet()) {
                    String name = e.getKey();
                    if (d == i || classes.get(i).containsKey(name)) {
                        continue;
                    }
                    Integer keeper = stays.get(name);
                    if (keeper != null && needs.contains(keeper)) {
                        Log.warn(m.id() + " depends on both " + mods.get(keeper).id() + " and " + mods.get(d).id()
                                + ", and each has its own " + name.replace('/', '.') + ": it gets " + mods.get(keeper).id() + "'s.");
                    } else {
                        names.putIfAbsent(name, e.getValue());
                    }
                }
            }
            if (names.isEmpty()) {
                out.add(m);
                continue;
            }
            Path jar = write(m.jar(), names, packages.get(i), m.namespace() == null ? "" : folder(m.namespace()), cache);
            String entry = m.entrypoint() == null ? null : dotted(names, m.entrypoint());
            out.add(m.in(jar, entry));
            if (!moved.get(i).isEmpty()) {
                Map<String, String> gone = moved.get(i);
                List<String> met = clashes.keySet().stream().filter(gone::containsKey).toList();
                int with = stays.get(met.getFirst());
                Log.info("Namespaces: " + m.id() + " and " + mods.get(with).id() + " each have their own " + some(met.stream().map(n -> n.replace('/', '.')).toList())
                        + ". " + m.id() + "'s live in " + m.namespace() + ", so both work.");
            }
        }

        List<String> foreign = new ArrayList<>();
        unsettled.forEach((pair, names) -> {
            ModDiscovery.ModInfo a = mods.get(pair.get(0));
            ModDiscovery.ModInfo b = mods.get(pair.get(1));
            if (translated.contains(a.jar()) && translated.contains(b.jar())) {
                foreign.add(a.id() + " and " + b.id() + " (" + some(names) + ")");
                return;
            }
            Log.warn("Two mods have a class of the same name: " + file(a) + " and " + file(b) + " each bring their own " + some(names)
                    + ". Both get " + a.id() + "'s, so " + b.id() + " may break. Its author can settle it with a line in miracle.mod.toml:"
                    + " namespace = \"author::" + b.id().replace('-', '_') + "\".");
        });
        if (!foreign.isEmpty()) {      // Fabric's loader does the same, and says nothing
            Log.info("Fabric mods with classes of the same name, the first one's used by both, as under Fabric: " + String.join("; ", foreign));
        }
        return out;
    }

    private static String file(ModDiscovery.ModInfo m) {
        return m.jar().getFileName().toString();
    }

    private static String some(List<String> names) {
        return names.getFirst() + (names.size() == 1 ? "" : " (and " + (names.size() - 1) + " more)");
    }

    /** What the mod is built on, and what that is. */
    private static void needs(ModDiscovery.ModInfo m, List<ModDiscovery.ModInfo> mods, Map<String, Integer> byId, Set<Integer> into) {
        Set<String> ids = new HashSet<>(Dependencies.ENTANGLED.getOrDefault(m.id(), List.of()));
        m.depends().forEach(r -> ids.add(Dependencies.ALSO.getOrDefault(r.id(), r.id())));
        for (String id : ids) {
            Integer i = byId.get(id);
            if (i != null && into.add(i)) {
                needs(mods.get(i), mods, byId, into);
            }
        }
    }

    /** The jar's own classes, by internal name, and a sum of each: all from its table of contents, no class is read. */
    private static Map<String, Long> classesOf(Path jar) throws IOException {
        Map<String, Long> out = new LinkedHashMap<>();
        try (JarFile jf = new JarFile(jar.toFile(), false)) {
            for (JarEntry e : Collections.list(jf.entries())) {
                String n = e.getName();
                if (n.endsWith(".class") && !n.startsWith("META-INF/") && !n.startsWith("io/github/hronosin/miracle/")
                        && !n.endsWith("module-info.class") && !n.endsWith("package-info.class")) {
                    out.put(n.substring(0, n.length() - 6), e.getCrc() << 24 ^ e.getSize());
                }
            }
        }
        return out;
    }

    // --- writing -------------------------------------------------------------------------------------

    private static Path write(Path jar, Map<String, String> names, Set<String> packages, String folder, Path cache) throws IOException {
        String key;
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update((FORMAT + names + packages + folder).getBytes(StandardCharsets.UTF_8));
            sha.update(Files.readAllBytes(jar));
            key = HexFormat.of().formatHex(sha.digest(), 0, 8);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        String file = jar.getFileName().toString();
        Path out = cache.resolve(file.substring(0, file.length() - 4) + "-" + key + ".jar");
        if (Files.isRegularFile(out)) {
            return out;
        }
        Files.createDirectories(cache);
        Path tmp = Files.createTempFile(cache, "writing", ".tmp");
        Set<String> written = new HashSet<>();
        try (JarFile in = new JarFile(jar.toFile(), false);
             JarOutputStream to = new JarOutputStream(Files.newOutputStream(tmp))) {
            for (JarEntry e : Collections.list(in.entries())) {
                String n = e.getName();
                if (e.isDirectory() || n.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)")) {     // a signature wouldn't hold
                    continue;
                }
                byte[] bytes;
                try (InputStream s = in.getInputStream(e)) {
                    bytes = s.readAllBytes();
                }
                if (n.endsWith(".class")) {
                    put(to, written, place(n, names), renamed(bytes, names));
                } else if (n.startsWith("META-INF/services/")) {
                    String service = n.substring(18);
                    String text = String.join("\n", new String(bytes, StandardCharsets.UTF_8).lines()
                            .map(l -> dotted(names, l.strip())).toList()) + "\n";
                    put(to, written, "META-INF/services/" + dotted(names, service), text.getBytes(StandardCharsets.UTF_8));
                } else {
                    put(to, written, n, bytes);
                    for (String p : packages) {        // a file beside its class, asked for by a name relative to it
                        if (n.startsWith(p)) {
                            put(to, written, folder + n, bytes);
                        }
                    }
                }
            }
        }
        Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return out;
    }

    private static void put(JarOutputStream to, Set<String> written, String name, byte[] bytes) throws IOException {
        if (written.add(name)) {
            to.putNextEntry(new JarEntry(name));
            to.write(bytes);
            to.closeEntry();
        }
    }

    /** A class's new place, its variants' for other versions of the game too. */
    private static String place(String entry, Map<String, String> names) {
        int from = 0;
        for (String under : List.of(VARIANTS, "META-INF/versions/")) {
            if (entry.startsWith(under)) {
                from = entry.indexOf('/', under.length()) + 1;
            }
        }
        String to = names.get(entry.substring(from, entry.length() - 6));
        return to == null ? entry : entry.substring(0, from) + to + ".class";
    }

    private static String dotted(Map<String, String> names, String name) {
        String to = names.get(name.replace('.', '/'));
        return to == null ? name : to.replace('/', '.');
    }

    /** The class with its constant pool's texts renamed; everything else is byte for byte. */
    static byte[] renamed(byte[] cls, Map<String, String> names) throws IOException {
        ByteArrayInputStream bytes = new ByteArrayInputStream(cls);
        DataInputStream in = new DataInputStream(bytes);
        ByteArrayOutputStream result = new ByteArrayOutputStream(cls.length + 256);
        DataOutputStream out = new DataOutputStream(result);
        out.writeLong(in.readLong());                      // magic, version
        int count = in.readUnsignedShort();
        out.writeShort(count);
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            out.writeByte(tag);
            switch (tag) {
                case 1 -> out.writeUTF(text(in.readUTF(), names));
                case 7, 8, 16, 19, 20 -> out.write(in.readNBytes(2));
                case 15 -> out.write(in.readNBytes(3));
                case 3, 4, 9, 10, 11, 12, 17, 18 -> out.write(in.readNBytes(4));
                case 5, 6 -> {
                    out.write(in.readNBytes(8));
                    i++;
                }
                default -> throw new IOException("a class file with a constant of kind " + tag);
            }
        }
        in.transferTo(out);
        return result.toByteArray();
    }

    /** A class's name ({@code a/B} or {@code a.B}), or a descriptor or signature with some in it ({@code La/B;}, {@code La/B<TT;>;}). */
    static String text(String s, Map<String, String> names) {
        String whole = names.get(s);
        if (whole != null) {
            return whole;
        }
        if (s.indexOf('.') > 0 && s.indexOf('/') < 0) {
            return dotted(names, s);
        }
        StringBuilder out = null;
        int kept = 0;
        for (int i = s.indexOf('L'); i >= 0; i = s.indexOf('L', i + 1)) {
            int end = i + 1;
            while (end < s.length() && ";<:>()[.".indexOf(s.charAt(end)) < 0) {
                end++;
            }
            if (end == s.length() || s.charAt(end) != ';' && s.charAt(end) != '<') {
                continue;
            }
            String to = names.get(s.substring(i + 1, end));
            if (to != null) {
                out = out == null ? new StringBuilder() : out;
                out.append(s, kept, i + 1).append(to);
                kept = end;
            }
            i = end;
        }
        return out == null ? s : out.append(s, kept, s.length()).toString();
    }
}
