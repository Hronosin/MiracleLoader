import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * What Prism Launcher's mod list shows for a jar: a port of its LocalModParseTask (processZIP and
 * ReadMCModInfo, PrismLauncher develop, launcher/minecraft/mod/tasks/LocalModParseTask.cpp) and of
 * loadIconFile, for the files our jars carry. The jar's entries are read in their order, and the
 * first file Prism knows decides, as there; Qt's JSON is strict, so this parser is too.
 *
 * <pre>java test-fixtures/PrismModInfo.java some-mod.jar...</pre>
 *
 * One line per jar: {@code <jar>: file=mcmod.info loader=Forge valid=true id=... name=... version=...
 * homeurl=... authors=[...] icon=... icon-png=128x128 description=...}.
 */
public final class PrismModInfo {

    public static void main(String[] args) throws IOException {
        for (String a : args) {
            System.out.println(Path.of(a).getFileName() + ": " + parse(Path.of(a)));
        }
    }

    static String parse(Path jar) throws IOException {
        Map<String, Object> d = null;
        String file = null;
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(jar))) {
            for (ZipEntry e; (e = zin.getNextEntry()) != null; ) {
                String path = e.getName();
                if (path.equals("META-INF/mods.toml") || path.equals("META-INF/neoforge.mods.toml")
                        || path.equals("quilt.mod.json") || path.equals("fabric.mod.json")
                        || path.equals("forgeversion.properties")) {
                    return "file=" + path + " (another loader's: not ported, our jars don't carry it)";
                }
                if (path.equals("mcmod.info")) {
                    d = readMCModInfo(new String(zin.readAllBytes(), StandardCharsets.UTF_8));
                    file = path;
                    break;
                }
            }
        }
        if (d == null) {
            return "file=none valid=false (Prism shows the file name only)";
        }
        String id = (String) d.get("mod_id");
        StringBuilder sb = new StringBuilder("file=" + file + " loader=" + d.get("loader") + " valid=" + !id.isEmpty()
                + " id=" + id + " name=" + d.get("name") + " version=" + d.get("version") + " homeurl=" + d.get("homeurl")
                + " authors=" + d.get("authors") + " icon=" + d.get("icon_file"));
        String icon = (String) d.get("icon_file");
        if (icon != null && !icon.isEmpty()) {
            sb.append(" icon-png=").append(loadIconFile(jar, icon));
        }
        sb.append(" description=").append(d.get("description"));
        return sb.toString();
    }

    /** ReadMCModInfo: the plain array form, or {"modListVersion": 2, "modList": [...]}; the first entry. */
    static Map<String, Object> readMCModInfo(String contents) {
        Object doc;
        try {
            doc = new Json(contents).document();
        } catch (RuntimeException e) {
            doc = null;            // Json::requireDocument(...).value_or(QJsonDocument())
        }
        if (doc instanceof List<?> arr) {
            return getInfoFromArray(arr);
        }
        if (doc instanceof Map<?, ?> obj) {
            Object arrVal = obj.containsKey("modlist") ? obj.get("modlist") : obj.get("modList");
            if (arrVal instanceof List<?> arr) {
                return getInfoFromArray(arr);
            }
        }
        return empty();
    }

    static Map<String, Object> empty() {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("loader", "none");
        d.put("mod_id", "");
        return d;
    }

    static Map<String, Object> getInfoFromArray(List<?> arr) {
        if (arr.isEmpty() || !(arr.get(0) instanceof Map<?, ?> first)) {
            return empty();
        }
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("loader", "Forge");
        d.put("mod_id", str(first.get("modid")));
        String name = str(first.get("name"));
        d.put("name", name.equals("Example Mod") ? "" : name);
        d.put("version", str(first.get("version")));
        String homeurl = str(first.get("url")).strip();
        if (!homeurl.isEmpty() && !homeurl.startsWith("http://") && !homeurl.startsWith("https://") && !homeurl.startsWith("ftp://")) {
            homeurl = "http://" + homeurl;
        }
        d.put("homeurl", homeurl);
        d.put("description", str(first.get("description")));
        List<?> authors = first.get("authorList") instanceof List<?> l ? l : List.of();
        if (authors.isEmpty()) {
            authors = first.get("authors") instanceof List<?> l ? l : List.of();
        }
        d.put("icon_file", first.containsKey("logoFile") ? str(first.get("logoFile")) : null);
        List<String> names = new ArrayList<>();
        for (Object a : authors) {
            names.add(str(a));
        }
        d.put("authors", names);
        if (((String) d.get("mod_id")).startsWith("mod_")) {
            d.put("mod_id", ((String) d.get("mod_id")).substring(4));
        }
        return d;
    }

    /** QJsonValue::toString(): the string, or "" for anything else. */
    static String str(Object o) {
        return o instanceof String s ? s : "";
    }

    /** loadIconFile: the file from the jar, decoded as an image ("WxH"), or why not. */
    static String loadIconFile(Path jar, String iconPath) throws IOException {
        try (ZipFile z = new ZipFile(jar.toFile())) {
            ZipEntry e = z.getEntry(iconPath);
            if (e == null) {
                return "missing";
            }
            try (InputStream in = z.getInputStream(e)) {
                var img = javax.imageio.ImageIO.read(new ByteArrayInputStream(in.readAllBytes()));
                return img == null ? "invalid" : img.getWidth() + "x" + img.getHeight();
            }
        }
    }

    /** Strict JSON, as QJsonDocument::fromJson: objects, arrays, strings, numbers, true, false, null. */
    static final class Json {
        private final String s;
        private int i;

        Json(String s) {
            this.s = s;
        }

        Object document() {
            ws();
            Object v = value();
            ws();
            if (i != s.length()) {
                throw new IllegalArgumentException("garbage at the end");
            }
            return v;
        }

        void ws() {
            while (i < s.length() && " \t\r\n".indexOf(s.charAt(i)) >= 0) {
                i++;
            }
        }

        Object value() {
            ws();
            if (i >= s.length()) {
                throw new IllegalArgumentException("unexpected end");
            }
            char c = s.charAt(i);
            switch (c) {
                case '{' -> {
                    i++;
                    Map<String, Object> m = new LinkedHashMap<>();
                    ws();
                    if (peek('}')) {
                        return m;
                    }
                    do {
                        ws();
                        String k = string();
                        ws();
                        expect(':');
                        m.put(k, value());
                        ws();
                    } while (peek(','));
                    expect('}');
                    return m;
                }
                case '[' -> {
                    i++;
                    List<Object> l = new ArrayList<>();
                    ws();
                    if (peek(']')) {
                        return l;
                    }
                    do {
                        l.add(value());
                        ws();
                    } while (peek(','));
                    expect(']');
                    return l;
                }
                case '"' -> {
                    return string();
                }
                default -> {
                    for (String w : List.of("true", "false", "null")) {
                        if (s.startsWith(w, i)) {
                            i += w.length();
                            return w.equals("null") ? null : Boolean.valueOf(w);
                        }
                    }
                    int start = i;
                    while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
                        i++;
                    }
                    if (start == i) {
                        throw new IllegalArgumentException("unexpected " + c);
                    }
                    return Double.parseDouble(s.substring(start, i));
                }
            }
        }

        boolean peek(char c) {
            if (i < s.length() && s.charAt(i) == c) {
                i++;
                return true;
            }
            return false;
        }

        void expect(char c) {
            if (!peek(c)) {
                throw new IllegalArgumentException("expected " + c + " at " + i);
            }
        }

        String string() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (i >= s.length()) {
                    throw new IllegalArgumentException("unterminated string");
                }
                char c = s.charAt(i++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c < 0x20) {
                    throw new IllegalArgumentException("control character in a string");
                }
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case '"', '\\', '/' -> sb.append(e);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                        }
                        default -> throw new IllegalArgumentException("bad escape \\" + e);
                    }
                } else {
                    sb.append(c);
                }
            }
        }
    }
}
