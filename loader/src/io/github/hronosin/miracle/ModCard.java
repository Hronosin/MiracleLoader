package io.github.hronosin.miracle;

import io.github.hronosin.miracle.api.Mods;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What a mod says about itself in {@code miracle.mod.toml} for people (3.2): its name, version,
 * authors, description, contributors, license, links, icons, banner and colour, read and checked
 * one way for the loader, the toolchain's commands and the build. Also writes the launchers' mirror
 * of it, {@code mcmod.info} (8.47): Prism Launcher, MultiMC and friends don't read our file.
 *
 * <p>Not API: the loader's and the toolchain's own. Mods see the result in {@link Mods.Mod}.
 */
public record ModCard(String id, String name, String version, List<String> authors, String description,
                      List<Mods.Contributor> contributors, String license, Map<String, String> links,
                      Map<Integer, String> icons, String icon, String banner, String color) {

    /** Keys with two names, each boring name with its fun one: giving both is an error. */
    static final String[][] ALIASES = {{"description", "gospel"}, {"contributors", "apostles"}, {"links", "relics"}};

    /** The links launchers and mod lists know by name; any other name is allowed too. */
    public static final List<String> WELL_KNOWN_LINKS = List.of("homepage", "source", "issues", "discord", "wiki");

    /** The launchers' mirror, at the jar's root: what Prism Launcher's mod list reads for a Forge 1.12 mod. */
    public static final String MIRROR = "mcmod.info";

    /**
     * Reads the card from a parsed {@code miracle.mod.toml}. {@code jar} (its file name, or null)
     * starts every message ("hallelujah.jar: miracle.mod.toml, color = ..."); {@code inJar} says whether a path is in the jar (an
     * icon or banner that isn't is reported through {@code warn} and dropped, as is a link that
     * isn't an http(s) address). A key of the wrong type, both names of one key, an icon size
     * that isn't a number or a colour that isn't {@code #rrggbb} throw IllegalArgumentException.
     */
    public static ModCard read(Map<String, Object> toml, String jar, Predicate<String> inJar, Consumer<String> warn) {
        String where = (jar == null ? "" : jar + ": ") + ModDiscovery.METADATA_FILE;
        String whose = jar == null ? ModDiscovery.METADATA_FILE : jar;
        for (String[] a : ALIASES) {
            if (toml.containsKey(a[0]) && toml.containsKey(a[1])) {
                throw new IllegalArgumentException(where + " has both " + a[0] + " and " + a[1] + ": they are one key ("
                        + a[1] + " is " + a[0] + "'s other name). Keep one.");
            }
        }
        String id = toml.get("id") instanceof String s ? s : "";
        String name = toml.get("name") instanceof String s && !s.isBlank() ? s : id;
        String version = toml.get("version") instanceof String s && !s.isBlank() ? s : "0.0.0";
        List<String> authors = toml.get("authors") instanceof List<?> l ? strings(l) : List.of();

        String description = string(toml, where, "description", "gospel");
        description = description == null ? "" : description.strip();

        List<Mods.Contributor> contributors = new ArrayList<>();
        String cKey = toml.containsKey("apostles") ? "apostles" : "contributors";
        Object c = toml.get(cKey);
        if (c != null && !(c instanceof List<?>)) {
            throw new IllegalArgumentException(where + ", " + cKey + ": a list of names, [\"Name\", \"Name: what they did\"]");
        }
        for (String entry : c == null ? List.<String>of() : strings((List<?>) c)) {
            int colon = entry.indexOf(':');
            String who = (colon < 0 ? entry : entry.substring(0, colon)).strip();
            String role = colon < 0 ? null : entry.substring(colon + 1).strip();
            if (who.isEmpty()) {
                throw new IllegalArgumentException(where + ", " + cKey + " = [..., \"" + entry + "\"]: a contributor needs a name");
            }
            contributors.add(new Mods.Contributor(who, role == null || role.isEmpty() ? null : role));
        }

        String license = string(toml, where, "license", null);

        Map<String, String> links = new LinkedHashMap<>();
        String lKey = toml.containsKey("relics") ? "relics" : "links";
        Object l = toml.get(lKey);
        if (l != null && !(l instanceof Map<?, ?>)) {
            throw new IllegalArgumentException(where + ", " + lKey + ": an inline table, { homepage = \"https://...\" }");
        }
        if (l != null) {
            for (var e : ((Map<?, ?>) l).entrySet()) {
                String key = e.getKey().toString();
                String url = e.getValue().toString().strip();
                if (web(url)) {
                    links.put(key, url);
                } else {
                    warn.accept(where + ", " + lKey + "." + key + " = \"" + url + "\" isn't an http(s) address. Dropped.");
                }
            }
        }

        Map<Integer, String> icons = new TreeMap<>();
        String icon = null;
        Object i = toml.get("icon");
        if (i instanceof String s) {
            icon = path(s, whose + ": icon", inJar, warn);
        } else if (i instanceof Map<?, ?> m) {
            for (var e : m.entrySet()) {
                String size = e.getKey().toString();
                if (!size.matches("[1-9]\\d{0,4}")) {
                    throw new IllegalArgumentException(where + ", icon = { " + size + " = ... }: sizes are pixels,"
                            + " { 16 = \"icon16.png\", 128 = \"icon.png\" }");
                }
                String p = path(e.getValue().toString(), whose + ": icon." + size, inJar, warn);
                if (p != null) {
                    icons.put(Integer.parseInt(size), p);
                }
            }
            icon = icons.isEmpty() ? null : icons.get(((TreeMap<Integer, String>) icons).lastKey());
        } else if (i != null) {
            throw new IllegalArgumentException(where + ", icon: a path in the jar, or { 16 = \"...\", 128 = \"...\" }");
        }

        String banner = string(toml, where, "banner", null);
        banner = banner == null ? null : path(banner, whose + ": banner", inJar, warn);

        String color = string(toml, where, "color", null);
        if (color != null) {
            if (!color.matches("#[0-9A-Fa-f]{6}")) {
                throw new IllegalArgumentException(where + ", color = \"" + color + "\": a colour is \"#rrggbb\", like \"#d4af37\"");
            }
            color = color.toLowerCase(java.util.Locale.ROOT);
        }
        return new ModCard(id, name, version, List.copyOf(authors), description, List.copyOf(contributors), license,
                java.util.Collections.unmodifiableMap(links), java.util.Collections.unmodifiableMap(icons), icon, banner, color);
    }

    /** The card of the {@code miracle.mod.toml} in a folder (a jar's contents, unpacked); paths are checked there. */
    public static ModCard read(Path root, Consumer<String> warn) throws IOException {
        Map<String, Object> toml;
        try {
            toml = MiniToml.parse(Files.readString(root.resolve(ModDiscovery.METADATA_FILE), StandardCharsets.UTF_8));
        } catch (MiniToml.ParseException e) {
            throw new IllegalArgumentException(ModDiscovery.METADATA_FILE + ": " + e.getMessage());
        }
        return read(toml, null, p -> Files.isRegularFile(root.resolve(p)), warn);
    }

    /**
     * Writes {@code mcmod.info} next to the {@code miracle.mod.toml} in {@code root} (a jar's
     * contents, before packing), unless one is there already. {@code mcversion} may be null.
     * Returns what it wrote, or null. The toolchain's {@code bake} and the build both call this.
     */
    public static String mirror(Path root, String mcversion, Consumer<String> warn) throws IOException {
        if (Files.exists(root.resolve(MIRROR))) {
            return null;
        }
        String info = read(root, warn).mcmodInfo(mcversion);
        Files.writeString(root.resolve(MIRROR), info, StandardCharsets.UTF_8);
        return info;
    }

    /** The first link named homepage, else source: what {@code mcmod.info} calls its url. */
    public String homepage() {
        return links.getOrDefault("homepage", links.get("source"));
    }

    /**
     * The card as an {@code mcmod.info} (Forge's old format, the plain array form): what Prism
     * Launcher reads for name, version, description, authors, homepage and icon. Contributors go
     * into {@code credits}, as Forge had it, so the description stays the mod's own words.
     */
    public String mcmodInfo(String mcversion) {
        StringBuilder sb = new StringBuilder("[\n  {\n");
        List<String> fields = new ArrayList<>();
        fields.add(field("modid", id));
        fields.add(field("name", name));
        fields.add(field("description", description));
        fields.add(field("version", version));
        if (mcversion != null && !mcversion.isEmpty()) {
            fields.add(field("mcversion", mcversion));
        }
        if (homepage() != null) {
            fields.add(field("url", homepage()));
        }
        fields.add("    \"authorList\": [" + String.join(", ", authors.stream().map(ModCard::json).toList()) + "]");
        if (!contributors.isEmpty()) {
            fields.add(field("credits", String.join(", ", contributors.stream().map(Mods.Contributor::toString).toList())));
        }
        if (icon != null) {
            fields.add(field("logoFile", icon));
        }
        sb.append(String.join(",\n", fields)).append("\n  }\n]\n");
        return sb.toString();
    }

    /** One line, at most {@code width} characters, cut at a word: for logs and tables. */
    public static String shortly(String text, int width) {
        String line = text.strip();
        int nl = line.indexOf('\n');
        boolean cut = nl >= 0;
        if (cut) {
            line = line.substring(0, nl).strip();
        }
        if (line.length() > width) {
            int space = line.lastIndexOf(' ', width - 3);
            line = line.substring(0, space > width / 2 ? space : width - 3);
            cut = true;
        }
        return cut ? line.replaceAll("[\\s,;:.\\-]+$", "") + "..." : line;
    }

    private static String field(String key, String value) {
        return "    \"" + key + "\": " + json(value);
    }

    /** A JSON string. */
    public static String json(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        sb.append(String.format("\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }

    private static boolean web(String url) {
        try {
            URI u = new URI(url);
            return u.getScheme() != null && (u.getScheme().equalsIgnoreCase("https") || u.getScheme().equalsIgnoreCase("http"))
                    && u.getHost() != null && !u.getHost().isEmpty();
        } catch (java.net.URISyntaxException e) {
            return false;
        }
    }

    private static String path(String p, String what, Predicate<String> inJar, Consumer<String> warn) {
        String path = p.replaceFirst("^/+", "");
        if (!inJar.test(path)) {
            warn.accept(what + " = \"" + path + "\", but the jar has no such file. Faceless, then.");
            return null;
        }
        return path;
    }

    private static String string(Map<String, Object> toml, String where, String key, String alias) {
        String k = alias != null && toml.containsKey(alias) ? alias : key;
        Object v = toml.get(k);
        if (v != null && !(v instanceof String)) {
            throw new IllegalArgumentException(where + ", " + k + ": a string, " + k + " = \"...\"");
        }
        String s = (String) v;
        return s == null || s.isBlank() ? null : s;
    }

    private static List<String> strings(List<?> l) {
        return l.stream().map(Object::toString).toList();
    }
}
