package io.github.hronosin.miracle.cli;

import io.github.hronosin.miracle.MiniToml;
import io.github.hronosin.miracle.ModCard;
import io.github.hronosin.miracle.api.Mods;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * {@code miracle litany} (alias {@code mods}): the mods in a mods folder, ours and other loaders',
 * as a table. {@code miracle hagiography} (alias {@code mod}): one mod's whole card. What each jar
 * says about itself, from whichever file its loader reads: {@code miracle.mod.toml}, Fabric's
 * {@code fabric.mod.json}, Quilt's {@code quilt.mod.json}, (Neo)Forge's {@code mods.toml}, or an
 * old {@code mcmod.info}.
 */
final class Litany {

    /**
     * What a jar says about itself, whoever's it is. {@code file} is the file it was read from;
     * {@code problem} why it couldn't be read (or was refused), {@code warnings} what was dropped.
     */
    record Card(String loader, String file, String id, String name, String version, String description,
                List<String> authors, List<String> contributors, String license, Map<String, String> links,
                String icon, String banner, String color, Path jar, String problem, List<String> warnings) {
    }

    private Litany() {
    }

    // --- commands -----------------------------------------------------------------------------

    static int list(List<String> args, String prismOption) throws IOException {
        Path folder = folder(args, prismOption);
        List<Card> cards = new ArrayList<>();
        for (Path jar : jars(folder)) {
            cards.add(read(jar));
        }
        Paint p = Paint.forStdout();
        System.out.println(p.bold("Mods in " + folder) + " (" + cards.size() + ")");
        if (cards.isEmpty()) {
            System.out.println("  none: an empty folder, and a quiet one");
            return 0;
        }
        int wName = 4, wVersion = 7, wId = 2, wLoader = 6;
        for (Card c : cards) {
            wName = Math.max(wName, Math.min(32, c.name().length()));
            wVersion = Math.max(wVersion, Math.min(16, c.version().length()));
            wId = Math.max(wId, Math.min(28, c.id().length()));
            wLoader = Math.max(wLoader, c.loader().length());
        }
        System.out.println(p.dim(("  " + pad("NAME", wName) + "  " + pad("VERSION", wVersion) + "  " + pad("ID", wId) + "  "
                + pad("LOADER", wLoader) + "  BY").stripTrailing()));
        int width = width();
        for (Card c : cards) {
            String by = String.join(", ", c.authors());
            // colour around the padding, so the columns stay put
            System.out.println("  " + p.bold(pad(cut(c.name(), wName), wName)) + "  " + pad(cut(c.version(), wVersion), wVersion)
                    + "  " + pad(cut(c.id(), wId), wId) + "  " + p.cyan(by.isEmpty() ? c.loader() : pad(c.loader(), wLoader))
                    + (by.isEmpty() ? "" : "  " + by));
            if (c.problem() != null) {
                System.out.println("      " + p.red(c.problem()));
            } else if (!c.description().isEmpty()) {
                System.out.println("      " + p.dim(ModCard.shortly(c.description(), Math.max(40, width - 8))));
            }
            c.warnings().forEach(w -> System.out.println("      " + p.red("! " + w)));
        }
        return 0;
    }

    static int card(List<String> args, String in, String prismOption) throws IOException {
        if (args.isEmpty()) {
            throw new Miracle.Heresy("which mod? miracle hagiography <id or jar>  (alias: miracle mod)");
        }
        String what = args.getFirst();
        Card c;
        Path given = Path.of(what);
        if (what.endsWith(".jar") || Files.isRegularFile(given)) {
            if (!Files.isRegularFile(given)) {
                throw new Miracle.Heresy("no such jar: " + given);
            }
            c = read(given);
        } else {
            Path folder = folder(in == null ? List.of() : List.of(in), prismOption);
            c = null;
            for (Path jar : jars(folder)) {
                Card k = read(jar);
                if (k.id().equals(what)) {
                    c = k;
                    break;
                }
            }
            if (c == null) {
                throw new Miracle.Heresy("no mod with the id '" + what + "' in " + folder + " (miracle litany lists them;"
                        + " --in <folder|instance> looks elsewhere)");
            }
        }
        print(c, Paint.forStdout());
        return c.problem() == null ? 0 : 1;
    }

    static void print(Card c, Paint p) throws IOException {
        System.out.println(p.bold(c.name()) + "  " + c.version());
        System.out.println("  " + c.id() + "  " + p.cyan(c.loader()) + p.dim(" (" + c.file() + ", " + c.jar().getFileName() + ")"));
        if (c.problem() != null) {
            System.out.println("  " + p.red(c.problem()));
        }
        c.warnings().forEach(w -> System.out.println("  " + p.red("! " + w)));
        if (!c.description().isEmpty()) {
            for (String line : wrap(c.description(), Math.max(40, width() - 4))) {
                System.out.println("  " + line);
            }
        }
        List<String[]> rows = new ArrayList<>();
        if (!c.authors().isEmpty()) {
            rows.add(new String[] {"Authors", String.join(", ", c.authors())});
        }
        if (!c.contributors().isEmpty()) {
            rows.add(new String[] {"Contributors", String.join(", ", c.contributors())});
        }
        if (c.license() != null) {
            rows.add(new String[] {"License", c.license()});
        }
        int keyWidth = c.links().keySet().stream().mapToInt(String::length).max().orElse(0);
        boolean first = true;
        for (var e : c.links().entrySet()) {
            rows.add(new String[] {first ? "Links" : "", String.format(Locale.ROOT, "%-" + keyWidth + "s  %s", e.getKey(), e.getValue())});
            first = false;
        }
        if (c.icon() != null) {
            rows.add(new String[] {"Icon", c.icon() + size(c.jar(), c.icon())});
        }
        if (c.banner() != null) {
            rows.add(new String[] {"Banner", c.banner() + size(c.jar(), c.banner())});
        }
        if (c.color() != null) {
            rows.add(new String[] {"Colour", c.color()});
        }
        if (c.loader().equals("MiracleLoader")) {
            boolean mirror = has(c.jar(), ModCard.MIRROR);
            rows.add(new String[] {"Launchers", mirror ? "read its mcmod.info (Prism, MultiMC, ATLauncher)"
                    : "see only the file name: no mcmod.info (miracle bake makes one)"});
        }
        if (!rows.isEmpty()) {
            System.out.println();
        }
        for (String[] r : rows) {
            System.out.println("  " + p.dim(String.format(Locale.ROOT, "%-13s", r[0])) + r[1]);
        }
    }

    // --- where the mods are -------------------------------------------------------------------

    /**
     * A folder of jars; a game folder (its mods/); a Prism instance, by folder or shown name; or,
     * with nothing given, ./mods, or the project's newest run/ folder's mods.
     */
    static Path folder(List<String> args, String prismOption) throws IOException {
        if (args.isEmpty()) {
            Path here = Path.of("").toAbsolutePath();
            if (Files.isDirectory(here.resolve("mods"))) {
                return here.resolve("mods");
            }
            try {
                Project p = Project.find(here);
                Path run = p.dir().resolve("run");
                if (Files.isDirectory(run)) {
                    try (Stream<Path> s = Files.list(run)) {
                        var newest = s.filter(d -> Files.isDirectory(d.resolve("mods")))
                                .max(java.util.Comparator.comparing(d -> d.resolve("mods").toFile().lastModified()));
                        if (newest.isPresent()) {
                            return newest.get().resolve("mods");
                        }
                    }
                }
            } catch (Miracle.Heresy notAProject) {
                // then there's nowhere to guess
            }
            throw new Miracle.Heresy("which mods? miracle litany <mods folder | game folder | Prism instance>");
        }
        String what = String.join(" ", args);
        Path p = Path.of(what);
        if (Files.isDirectory(p)) {
            if (Files.isDirectory(p.resolve("mods"))) {
                return p.resolve("mods").toAbsolutePath();
            }
            for (String game : List.of(".minecraft", "minecraft")) {
                if (Files.isDirectory(p.resolve(game).resolve("mods"))) {
                    return p.resolve(game).resolve("mods").toAbsolutePath();
                }
            }
            return p.toAbsolutePath();
        }
        Path prism;
        try {
            prism = Consecrate.prismData(prismOption);
        } catch (Miracle.Heresy noPrism) {
            throw new Miracle.Heresy("no folder " + p.toAbsolutePath() + ", and no Prism Launcher to look for an instance"
                    + " called \"" + what + "\" in");
        }
        Path instance = Consecrate.findInstance(prism, what);
        Path game = Files.isDirectory(instance.resolve(".minecraft")) ? instance.resolve(".minecraft") : instance.resolve("minecraft");
        return game.resolve("mods");
    }

    static List<Path> jars(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(folder)) {
            return s.filter(f -> f.getFileName().toString().endsWith(".jar") && Files.isRegularFile(f)).sorted().toList();
        }
    }

    // --- reading ------------------------------------------------------------------------------

    static final String FABRIC = "fabric.mod.json";
    static final String QUILT = "quilt.mod.json";
    static final String NEOFORGE = "META-INF/neoforge.mods.toml";
    static final String FORGE = "META-INF/mods.toml";

    /** What the jar says, from the first of the loaders' files it has; a card with a problem if none. */
    static Card read(Path jar) {
        String file = jar.getFileName().toString();
        String bare = file.replaceFirst("\\.jar$", "");
        try (JarFile jf = new JarFile(jar.toFile())) {
            if (jf.getJarEntry(ModCard.MIRROR) != null && jf.getJarEntry("miracle.mod.toml") == null
                    && jf.getJarEntry(FABRIC) == null && jf.getJarEntry(QUILT) == null
                    && jf.getJarEntry(FORGE) == null && jf.getJarEntry(NEOFORGE) == null) {
                return mcmodInfo(jar, text(jf, ModCard.MIRROR));
            }
            if (jf.getJarEntry("miracle.mod.toml") != null) {
                return miracle(jar, jf);
            }
            if (jf.getJarEntry(FABRIC) != null) {
                return fabric(jar, text(jf, FABRIC));
            }
            if (jf.getJarEntry(QUILT) != null) {
                return quilt(jar, text(jf, QUILT));
            }
            if (jf.getJarEntry(NEOFORGE) != null) {
                return forge(jar, "NeoForge", NEOFORGE, text(jf, NEOFORGE), jf);
            }
            if (jf.getJarEntry(FORGE) != null) {
                return forge(jar, "Forge", FORGE, text(jf, FORGE), jf);
            }
        } catch (IOException | RuntimeException e) {
            return unknown(jar, "?", "-", "can't read it: " + e.getMessage());
        }
        return unknown(jar, "?", "-", "says nothing about itself: no file any loader reads (" + bare + ")");
    }

    private static Card unknown(Path jar, String loader, String file, String problem) {
        String bare = jar.getFileName().toString().replaceFirst("\\.jar$", "");
        return new Card(loader, file, bare, bare, "?", "", List.of(), List.of(), null, Map.of(), null, null, null, jar, problem, List.of());
    }

    private static Card miracle(Path jar, JarFile jf) throws IOException {
        String file = "miracle.mod.toml";
        Map<String, Object> toml;
        try {
            toml = MiniToml.parse(text(jf, file));
        } catch (MiniToml.ParseException e) {
            return unknown(jar, "MiracleLoader", file, "broken " + file + ": " + e.getMessage());
        }
        List<String> warnings = new ArrayList<>();
        ModCard c;
        try {
            c = ModCard.read(toml, jar.getFileName().toString(), p -> jf.getJarEntry(p) != null, warnings::add);
        } catch (IllegalArgumentException e) {
            return unknown(jar, "MiracleLoader", file, e.getMessage());
        }
        return new Card("MiracleLoader", file, c.id(), c.name(), c.version(), c.description(), c.authors(),
                c.contributors().stream().map(Mods.Contributor::toString).toList(), c.license(), c.links(), c.icon(),
                c.banner(), c.color(), jar, null, List.copyOf(warnings));
    }

    private static Card fabric(Path jar, String text) {
        Object j;
        try {
            j = Json.parse(text);
        } catch (RuntimeException e) {
            return unknown(jar, "Fabric", FABRIC, "broken " + FABRIC + ": " + e.getMessage());
        }
        Map<String, String> links = new LinkedHashMap<>();
        if (Json.get(j, "contact") instanceof Map<?, ?> contact) {
            contact.forEach((k, v) -> links.put(k.toString().equals("sources") ? "source" : k.toString(), String.valueOf(v)));
        }
        String id = orElse(Json.str(j, "id"), "?");
        return new Card("Fabric", FABRIC, id, orElse(Json.str(j, "name"), id), orElse(Json.str(j, "version"), "?"),
                orElse(Json.str(j, "description"), ""), people(Json.get(j, "authors")), people(Json.get(j, "contributors")),
                license(Json.get(j, "license")), links, icon(Json.get(j, "icon")), null, null, jar, null, List.of());
    }

    private static Card quilt(Path jar, String text) {
        Object j;
        try {
            j = Json.parse(text);
        } catch (RuntimeException e) {
            return unknown(jar, "Quilt", QUILT, "broken " + QUILT + ": " + e.getMessage());
        }
        Object meta = Json.get(j, "quilt_loader", "metadata");
        List<String> authors = new ArrayList<>();
        List<String> contributors = new ArrayList<>();
        if (Json.get(meta, "contributors") instanceof Map<?, ?> people) {
            // Quilt names everyone with a role; the owners are the authors
            people.forEach((who, role) -> {
                if (String.valueOf(role).toLowerCase(Locale.ROOT).contains("owner")
                        || String.valueOf(role).toLowerCase(Locale.ROOT).contains("author")) {
                    authors.add(who.toString());
                } else {
                    contributors.add(who + " (" + role + ")");
                }
            });
        }
        Map<String, String> links = new LinkedHashMap<>();
        if (Json.get(meta, "contact") instanceof Map<?, ?> contact) {
            contact.forEach((k, v) -> links.put(k.toString().equals("sources") ? "source" : k.toString(), String.valueOf(v)));
        }
        String id = orElse(Json.str(j, "quilt_loader", "id"), "?");
        return new Card("Quilt", QUILT, id, orElse(Json.str(meta, "name"), id), orElse(Json.str(j, "quilt_loader", "version"), "?"),
                orElse(Json.str(meta, "description"), ""), authors, contributors, license(Json.get(meta, "license")), links,
                icon(Json.get(meta, "icon")), null, null, jar, null, List.of());
    }

    /** (Neo)Forge's mods.toml: the first [[mods]] entry, and the file's own license and logo; read leniently. */
    private static Card forge(Path jar, String loader, String file, String text, JarFile jf) throws IOException {
        Map<String, String> top = new LinkedHashMap<>();
        Map<String, String> mod = new LinkedHashMap<>();
        Map<String, String> into = top;
        int mods = 0;
        String[] lines = text.split("\r?\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.startsWith("[[mods]]")) {
                mods++;
                into = mods == 1 ? mod : null;
                continue;
            }
            if (line.startsWith("[")) {
                into = null;
                continue;
            }
            int eq = line.indexOf('=');
            if (into == null || line.startsWith("#") || eq < 0) {
                continue;
            }
            String key = line.substring(0, eq).strip().replace("\"", "");
            String value = line.substring(eq + 1).strip();
            for (String q : List.of("'''", "\"\"\"")) {
                if (value.startsWith(q)) {
                    StringBuilder sb = new StringBuilder(value.substring(3));
                    while (sb.indexOf(q) < 0 && i + 1 < lines.length) {
                        sb.append('\n').append(lines[++i]);
                    }
                    int end = sb.indexOf(q);
                    value = q + (end < 0 ? sb : sb.substring(0, end)) + q;
                    break;
                }
            }
            into.put(key, unquote(value));
        }
        String version = orElse(mod.get("version"), "?");
        if (version.contains("${")) {
            var mf = jf.getManifest();
            String impl = mf == null ? null : mf.getMainAttributes().getValue("Implementation-Version");
            version = impl != null ? impl : version;
        }
        String id = orElse(mod.get("modId"), "?");
        Map<String, String> links = new LinkedHashMap<>();
        if (mod.get("displayURL") != null) {
            links.put("homepage", mod.get("displayURL"));
        }
        if (top.get("issueTrackerURL") != null) {
            links.put("issues", top.get("issueTrackerURL"));
        }
        List<String> authors = mod.get("authors") == null ? List.of() : List.of(mod.get("authors").split("\\s*,\\s*"));
        List<String> credits = mod.get("credits") == null ? List.of() : List.of(mod.get("credits"));
        String logo = orElse(mod.get("logoFile"), top.get("logoFile"));
        return new Card(loader, file, id, orElse(mod.get("displayName"), id), version, orElse(mod.get("description"), "").strip(),
                authors, credits, top.get("license"), links, logo, null, null, jar, null, List.of());
    }

    /** An old Forge mod's mcmod.info (either form), as Prism Launcher reads it: the first entry. */
    private static Card mcmodInfo(Path jar, String text) {
        Object j;
        try {
            j = Json.parse(text);
        } catch (RuntimeException e) {
            return unknown(jar, "Forge (old)", ModCard.MIRROR, "broken " + ModCard.MIRROR + ": " + e.getMessage());
        }
        Object list = j instanceof List<?> ? j : Json.get(j, "modList") != null ? Json.get(j, "modList") : Json.get(j, "modlist");
        Object first = list instanceof List<?> l && !l.isEmpty() ? l.getFirst() : null;
        String id = orElse(Json.str(first, "modid"), "?").replaceFirst("^mod_", "");
        Map<String, String> links = new LinkedHashMap<>();
        if (Json.str(first, "url") != null && !Json.str(first, "url").isBlank()) {
            links.put("homepage", Json.str(first, "url"));
        }
        List<String> authors = people(Json.get(first, "authorList"));
        if (authors.isEmpty()) {
            authors = people(Json.get(first, "authors"));
        }
        String credits = Json.str(first, "credits");
        return new Card("Forge (old)", ModCard.MIRROR, id, orElse(Json.str(first, "name"), id), orElse(Json.str(first, "version"), "?"),
                orElse(Json.str(first, "description"), ""), authors, credits == null || credits.isBlank() ? List.of() : List.of(credits),
                null, links, Json.str(first, "logoFile"), null, null, jar, null, List.of());
    }

    private static String unquote(String v) {
        if (v.startsWith("'''") || v.startsWith("\"\"\"")) {
            return v.substring(3, v.length() - 3);
        }
        if (v.startsWith("\"")) {
            int end = v.indexOf('"', 1);
            while (end > 0 && v.charAt(end - 1) == '\\') {
                end = v.indexOf('"', end + 1);
            }
            return (end < 0 ? v.substring(1) : v.substring(1, end)).replace("\\\"", "\"").replace("\\n", "\n");
        }
        if (v.startsWith("'")) {
            int end = v.indexOf('\'', 1);
            return end < 0 ? v.substring(1) : v.substring(1, end);
        }
        int hash = v.indexOf('#');
        return (hash < 0 ? v : v.substring(0, hash)).strip();
    }

    /** Fabric's people: names, or objects with a name. */
    private static List<String> people(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            for (Object x : l) {
                String n = x instanceof Map<?, ?> m ? String.valueOf(m.get("name")) : String.valueOf(x);
                if (!n.isBlank() && !n.equals("null")) {
                    out.add(n);
                }
            }
        } else if (o instanceof String s && !s.isBlank()) {
            out.add(s);
        }
        return out;
    }

    private static String license(Object o) {
        if (o instanceof List<?> l) {
            return l.isEmpty() ? null : String.join(", ", l.stream().map(String::valueOf).toList());
        }
        return o == null ? null : o.toString();
    }

    /** One icon path, or the largest of a size table. */
    private static String icon(Object o) {
        if (o instanceof Map<?, ?> m) {
            String best = null;
            int bestSize = -1;
            for (var e : m.entrySet()) {
                try {
                    int s = Integer.parseInt(e.getKey().toString());
                    if (s > bestSize) {
                        bestSize = s;
                        best = String.valueOf(e.getValue());
                    }
                } catch (NumberFormatException ignored) {
                    // not a size
                }
            }
            return best;
        }
        return o == null ? null : o.toString().replaceFirst("^/+", "");
    }

    private static String text(JarFile jf, String name) throws IOException {
        try (InputStream in = jf.getInputStream(jf.getJarEntry(name))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static boolean has(Path jar, String name) throws IOException {
        try (JarFile jf = new JarFile(jar.toFile())) {
            return jf.getJarEntry(name) != null;
        }
    }

    /** "  (128x128)" from a PNG's header, "  (missing!)", or nothing for what isn't a PNG. */
    static String size(Path jar, String path) {
        try (JarFile jf = new JarFile(jar.toFile())) {
            var e = jf.getJarEntry(path);
            if (e == null) {
                return "  (missing from the jar!)";
            }
            try (InputStream in = jf.getInputStream(e)) {
                byte[] h = in.readNBytes(24);
                if (h.length == 24 && (h[0] & 0xff) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') {
                    int w = ((h[16] & 0xff) << 24) | ((h[17] & 0xff) << 16) | ((h[18] & 0xff) << 8) | (h[19] & 0xff);
                    int hh = ((h[20] & 0xff) << 24) | ((h[21] & 0xff) << 16) | ((h[22] & 0xff) << 8) | (h[23] & 0xff);
                    return "  (" + w + "x" + hh + ")";
                }
                return "  (not a PNG)";
            }
        } catch (IOException e) {
            return "";
        }
    }

    // --- output -------------------------------------------------------------------------------

    private static String orElse(String a, String b) {
        return a == null || a.isBlank() ? b : a;
    }

    private static String pad(String s, int w) {
        return s.length() >= w ? s : s + " ".repeat(w - s.length());
    }

    private static String cut(String s, int w) {
        return s.length() <= w ? s : s.substring(0, w - 3) + "...";
    }

    static int width() {
        try {
            int c = Integer.parseInt(System.getenv().getOrDefault("COLUMNS", "100"));
            return Math.max(60, Math.min(c, 160));
        } catch (NumberFormatException e) {
            return 100;
        }
    }

    static List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        for (String para : text.strip().split("\n")) {
            StringBuilder line = new StringBuilder();
            for (String word : para.strip().split("\\s+")) {
                if (line.length() > 0 && line.length() + 1 + word.length() > width) {
                    out.add(line.toString());
                    line.setLength(0);
                }
                line.append(line.length() > 0 ? " " : "").append(word);
            }
            out.add(line.toString());
        }
        return out;
    }

    /** ANSI colour, only for a terminal and only without NO_COLOR (no-color.org). */
    record Paint(boolean on) {
        static Paint forStdout() {
            String no = System.getenv("NO_COLOR");
            var console = System.console();
            return new Paint((no == null || no.isEmpty()) && console != null && console.isTerminal());
        }

        String bold(String s) {
            return on ? "\u001b[1m" + s + "\u001b[0m" : s;
        }

        String dim(String s) {
            return on ? "\u001b[2m" + s + "\u001b[0m" : s;
        }

        String cyan(String s) {
            return on ? "\u001b[36m" + s + "\u001b[0m" : s;
        }

        String red(String s) {
            return on ? "\u001b[31m" + s + "\u001b[0m" : s;
        }
    }
}
