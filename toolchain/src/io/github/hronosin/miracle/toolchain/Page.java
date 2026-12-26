package io.github.hronosin.miracle.toolchain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Named values of a few types, and pages inside pages: what a {@link Sacristy} book keeps, and what
 * a {@link Phylactery} attachment of your own type turns into. Every value carries its type, so
 * reading the wrong one fails with a message that says what's there instead.
 *
 * <pre>{@code
 * Page p = Sacristy.world();                      // a book is a page too
 * p.putInt("bosses_slain", 3).putString("motto", "Ad maiorem");
 * int n = p.getInt("bosses_slain", 0);            // 0 if it isn't there
 * Page mine = p.of(player.getUUID());             // a page of its own per player
 * mine.putStrings("unlocked", List.of("altar", "reliquary"));
 * }</pre>
 *
 * <p>Types: int, long, double, boolean, string, bytes, strings (a list of strings) and page. Keys
 * are letters, digits and {@code _ . : / + -}, up to 128 of them. A string or bytes value holds up
 * to a million characters or bytes, a list up to 65536 strings, and pages nest 16 deep. Putting a
 * value equal to the one there changes nothing, so a book isn't written again for it.
 *
 * <p>Safe from any thread: a page and the pages inside it share one lock.
 */
public sealed class Page permits Sacristy.Book {

    /** Limits: big enough for anything sensible, small enough that a mistake can't fill the disk. */
    static final int MAX_KEY = 128;
    static final int MAX_CHARS = 1 << 20;
    static final int MAX_LIST = 65536;
    static final int MAX_DEPTH = 16;

    private final Root root;
    private final Page parent;
    private final String key;
    private final Map<String, Object> values = new LinkedHashMap<>();

    /** A new, empty page of its own (not in any book). */
    public Page() {
        this(new Root(null), null, null);
    }

    Page(Root root, Page parent, String key) {
        this.root = root;
        this.parent = parent;
        this.key = key;
    }

    /** What a page tree shares: its lock, its change count, and what it's called in messages. */
    static final class Root {
        final Object lock = new Object();
        /** Bumped by every change; a book is written when it differs from what was last saved. */
        long changes;
        final String name;

        Root(String name) {
            this.name = name;
        }
    }

    // --- writing ------------------------------------------------------------------------------

    public Page putInt(String key, int v) {
        return put(key, v);
    }

    public Page putLong(String key, long v) {
        return put(key, v);
    }

    public Page putDouble(String key, double v) {
        return put(key, v);
    }

    public Page putBoolean(String key, boolean v) {
        return put(key, v);
    }

    public Page putString(String key, String v) {
        return put(key, checkString(v, key));
    }

    public Page putBytes(String key, byte[] v) {
        if (v.length > MAX_CHARS) {
            throw new IllegalArgumentException("'" + key + "': " + v.length + " bytes, more than a page holds (" + MAX_CHARS + ")");
        }
        return put(key, v.clone());
    }

    public Page putStrings(String key, List<String> v) {
        if (v.size() > MAX_LIST) {
            throw new IllegalArgumentException("'" + key + "': " + v.size() + " strings, more than a page holds (" + MAX_LIST + ")");
        }
        for (String s : v) {
            checkString(s, key);
        }
        return put(key, List.copyOf(v));
    }

    /** Puts a copy of {@code v} under {@code key}, replacing what was there. */
    public Page putPage(String key, Page v) {
        Page copy = v.copy();   // outside our lock: never hold two pages' locks at once
        if (depth() + 1 + copy.height() >= MAX_DEPTH) {
            throw new IllegalArgumentException("'" + key + "': pages nest " + MAX_DEPTH + " deep at most");
        }
        checkKey(key);
        synchronized (root.lock) {
            Object old = values.get(key);
            if (old instanceof Page p && p.sameAs(copy)) {
                return this;
            }
            Page child = new Page(root, this, key);
            copy.forEachRaw((k, x) -> child.values.put(k, adopt(x, child, k)));
            values.put(key, child);
            changed();
        }
        return this;
    }

    /**
     * The page under {@code key}, live: what you put in it is in this page. Made, empty, if there's
     * none; an empty page isn't kept in a file.
     */
    public Page page(String key) {
        checkKey(key);
        synchronized (root.lock) {
            Object v = values.get(key);
            if (v == null) {
                if (depth() + 1 >= MAX_DEPTH) {
                    throw new IllegalArgumentException("'" + key + "': pages nest " + MAX_DEPTH + " deep at most");
                }
                Page child = new Page(root, this, key);
                values.put(key, child);
                return child;
            }
            if (v instanceof Page p) {
                return p;
            }
            throw wrong(key, v, "a page");
        }
    }

    /** {@link #page(String)} for a player, or anything else with a UUID. */
    public Page of(UUID id) {
        return page(id.toString());
    }

    /** Takes a value away. */
    public Page remove(String key) {
        synchronized (root.lock) {
            if (values.remove(key) != null) {
                changed();
            }
        }
        return this;
    }

    /** Takes every value away. */
    public Page clear() {
        synchronized (root.lock) {
            if (!values.isEmpty()) {
                values.clear();
                changed();
            }
        }
        return this;
    }

    // --- reading ------------------------------------------------------------------------------

    public int getInt(String key) {
        return (Integer) need(key, Integer.class, "an int");
    }

    public int getInt(String key, int fallback) {
        Object v = want(key, Integer.class, "an int");
        return v == null ? fallback : (Integer) v;
    }

    public long getLong(String key) {
        return (Long) need(key, Long.class, "a long");
    }

    public long getLong(String key, long fallback) {
        Object v = want(key, Long.class, "a long");
        return v == null ? fallback : (Long) v;
    }

    public double getDouble(String key) {
        return (Double) need(key, Double.class, "a double");
    }

    public double getDouble(String key, double fallback) {
        Object v = want(key, Double.class, "a double");
        return v == null ? fallback : (Double) v;
    }

    public boolean getBoolean(String key) {
        return (Boolean) need(key, Boolean.class, "a boolean");
    }

    public boolean getBoolean(String key, boolean fallback) {
        Object v = want(key, Boolean.class, "a boolean");
        return v == null ? fallback : (Boolean) v;
    }

    public String getString(String key) {
        return (String) need(key, String.class, "a string");
    }

    public String getString(String key, String fallback) {
        Object v = want(key, String.class, "a string");
        return v == null ? fallback : (String) v;
    }

    public byte[] getBytes(String key) {
        return ((byte[]) need(key, byte[].class, "bytes")).clone();
    }

    public byte[] getBytes(String key, byte[] fallback) {
        Object v = want(key, byte[].class, "bytes");
        return v == null ? fallback : ((byte[]) v).clone();
    }

    @SuppressWarnings("unchecked")
    public List<String> getStrings(String key) {
        return (List<String>) need(key, List.class, "strings");
    }

    @SuppressWarnings("unchecked")
    public List<String> getStrings(String key, List<String> fallback) {
        Object v = want(key, List.class, "strings");
        return v == null ? fallback : (List<String>) v;
    }

    /** True if there's a value under {@code key}, of any type. */
    public boolean has(String key) {
        synchronized (root.lock) {
            return values.containsKey(key);
        }
    }

    /** The type of the value under {@code key} ({@code "int"}, {@code "page"}...), or null if there's none. */
    public String typeOf(String key) {
        synchronized (root.lock) {
            Object v = values.get(key);
            return v == null ? null : type(v);
        }
    }

    /** The keys, in the order they were first put. A copy. */
    public Set<String> keys() {
        synchronized (root.lock) {
            return Collections.unmodifiableSet(new java.util.LinkedHashSet<>(values.keySet()));
        }
    }

    public boolean isEmpty() {
        synchronized (root.lock) {
            return values.isEmpty();
        }
    }

    /** A page of its own with the same values, pages inside copied too. */
    public Page copy() {
        Page out = new Page();
        synchronized (root.lock) {
            copyInto(out);
        }
        return out;
    }

    /** The page as text, the way a book's file has it. */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        synchronized (root.lock) {
            write(sb, 0);
        }
        return sb.toString();
    }

    /** Same values (pages compared inside), whatever the order. */
    @Override
    public boolean equals(Object o) {
        return o instanceof Page p && (p == this || sameAs(p.copy()));
    }

    @Override
    public int hashCode() {
        synchronized (root.lock) {
            return values.keySet().hashCode();
        }
    }

    // --- internals ----------------------------------------------------------------------------

    /** Puts a raw value of any page type (a page is copied in). */
    Page putAny(String key, Object v) {
        return switch (v) {
            case Page p -> putPage(key, p);
            case byte[] b -> putBytes(key, b);
            case List<?> l -> {
                List<String> strings = new ArrayList<>();
                l.forEach(x -> strings.add((String) x));
                yield putStrings(key, strings);
            }
            case String str -> putString(key, str);
            case Integer i -> put(key, i);
            case Long l -> put(key, l);
            case Double d -> put(key, d);
            case Boolean b -> put(key, b);
            default -> throw new IllegalArgumentException("'" + key + "': a " + v.getClass().getName() + " isn't a page value");
        };
    }

    /** The raw value under {@code key} (a page as a copy of its own), or null. */
    Object getAny(String key) {
        synchronized (root.lock) {
            Object v = values.get(key);
            return v instanceof Page p ? p.copy() : v;
        }
    }

    private Page put(String key, Object v) {
        checkKey(key);
        synchronized (root.lock) {
            Object old = values.get(key);
            if (old != null && same(old, v)) {
                return this;
            }
            values.put(key, v);
            changed();
        }
        return this;
    }

    private void changed() {
        root.changes++;
    }

    long changes() {
        synchronized (root.lock) {
            return root.changes;
        }
    }

    Object lock() {
        return root.lock;
    }

    /** Replaces everything with {@code other}'s values; a change only if they differ. */
    void replaceWith(Page other) {
        Page copy = other.copy();
        synchronized (root.lock) {
            if (sameAs(copy)) {
                return;
            }
            values.clear();
            copy.forEachRaw((k, x) -> values.put(k, adopt(x, this, k)));
            changed();
        }
    }

    private Object need(String key, Class<?> type, String what) {
        Object v = want(key, type, what);
        if (v == null) {
            throw new IllegalStateException("Expected " + what + " at '" + key + "' in " + where() + ", but there's nothing there");
        }
        return v;
    }

    private Object want(String key, Class<?> type, String what) {
        synchronized (root.lock) {
            Object v = values.get(key);
            if (v != null && !type.isInstance(v)) {
                throw wrong(key, v, what);
            }
            return v;
        }
    }

    private IllegalStateException wrong(String key, Object v, String what) {
        return new IllegalStateException("'" + key + "' in " + where() + " is " + describe(v) + ", not " + what);
    }

    /** Where this page is, for messages: the book, then the keys down to it. */
    String where() {
        List<String> path = new ArrayList<>();
        for (Page p = this; p.parent != null; p = p.parent) {
            path.addFirst(p.key);
        }
        String book = root.name == null ? "a page" : root.name;
        return path.isEmpty() ? book : book + " > " + String.join(" > ", path);
    }

    /** How many levels of pages are inside this one: 0 when none. */
    int height() {
        synchronized (root.lock) {
            int h = 0;
            for (Object v : values.values()) {
                if (v instanceof Page p) {
                    h = Math.max(h, 1 + p.height());
                }
            }
            return h;
        }
    }

    private int depth() {
        int d = 0;
        for (Page p = this; p.parent != null; p = p.parent) {
            d++;
        }
        return d;
    }

    /** Only from inside the lock (or on a page nobody else has). */
    void forEachRaw(java.util.function.BiConsumer<String, Object> f) {
        values.forEach(f);
    }

    private void copyInto(Page out) {
        values.forEach((k, v) -> {
            if (v instanceof Page p) {
                Page c = new Page(out.root, out, k);
                p.copyInto(c);
                out.values.put(k, c);
            } else {
                out.values.put(k, v);
            }
        });
    }

    /** A detached value (a page from a copy) made part of this tree. */
    private static Object adopt(Object v, Page parent, String key) {
        if (v instanceof Page p) {
            Page c = new Page(parent.root, parent, key);
            p.forEachRaw((k, x) -> c.values.put(k, adopt(x, c, k)));
            return c;
        }
        return v;
    }

    /** Compares with a page nobody else holds (a copy); call with our lock held or on our own copy. */
    boolean sameAs(Page other) {
        synchronized (root.lock) {
            return sameValues(other);
        }
    }

    private boolean sameValues(Page other) {
        if (values.size() != other.values.size()) {
            return false;
        }
        for (var e : values.entrySet()) {
            Object o = other.values.get(e.getKey());
            if (o == null || !same(e.getValue(), o)) {
                return false;
            }
        }
        return true;
    }

    private static boolean same(Object a, Object b) {
        if (a instanceof byte[] x && b instanceof byte[] y) {
            return Arrays.equals(x, y);
        }
        if (a instanceof Page x && b instanceof Page y) {
            return x.sameValues(y);
        }
        if (a instanceof Double x && b instanceof Double y) {
            return Double.doubleToLongBits(x) == Double.doubleToLongBits(y);
        }
        return a.getClass() == b.getClass() && a.equals(b);
    }

    static String type(Object v) {
        return switch (v) {
            case Integer i -> "int";
            case Long l -> "long";
            case Double d -> "double";
            case Boolean b -> "boolean";
            case String s -> "string";
            case byte[] b -> "bytes";
            case List<?> l -> "strings";
            case Page p -> "page";
            default -> throw new IllegalStateException("not a page value: " + v.getClass().getName());
        };
    }

    private static String describe(Object v) {
        String shown = switch (v) {
            case String s -> quote(s.length() > 40 ? s.substring(0, 40) + "..." : s);
            case byte[] b -> b.length + " bytes";
            case List<?> l -> l.size() + " strings";
            case Page p -> p.values.size() + " values";
            default -> valueText(v);
        };
        String t = type(v);
        String article = t.equals("bytes") || t.equals("strings") ? "" : (t.equals("int") ? "an " : "a ");
        return article + t + " (" + shown + ")";
    }

    static void checkKey(String key) {
        if (key == null || key.isEmpty() || key.length() > MAX_KEY) {
            throw new IllegalArgumentException("A key is 1 to " + MAX_KEY + " characters: " + (key == null ? "null" : "'" + key + "'"));
        }
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (!keyChar(c)) {
                throw new IllegalArgumentException("'" + key + "' won't do as a key: letters, digits and _ . : / + - only");
            }
        }
    }

    private static boolean keyChar(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9'
                || c == '_' || c == '.' || c == ':' || c == '/' || c == '+' || c == '-';
    }

    private static String checkString(String v, String key) {
        if (v == null) {
            throw new IllegalArgumentException("'" + key + "': null isn't a value; remove(key) takes it away");
        }
        if (v.length() > MAX_CHARS) {
            throw new IllegalArgumentException("'" + key + "': " + v.length() + " characters, more than a page holds (" + MAX_CHARS + ")");
        }
        return v;
    }

    // --- the text form ------------------------------------------------------------------------

    private void write(StringBuilder sb, int indent) {
        for (var e : values.entrySet()) {
            Object v = e.getValue();
            if (v instanceof Page p && p.values.isEmpty()) {
                continue;   // an empty page says nothing
            }
            sb.append("  ".repeat(indent)).append(type(v)).append(' ').append(e.getKey()).append(" = ");
            if (v instanceof Page p) {
                sb.append("{\n");
                p.write(sb, indent + 1);
                sb.append("  ".repeat(indent)).append("}\n");
            } else {
                sb.append(valueText(v)).append('\n');
            }
        }
    }

    private static String valueText(Object v) {
        return switch (v) {
            case String s -> quote(s);
            case byte[] b -> quote(Base64.getEncoder().encodeToString(b));
            case List<?> l -> {
                List<String> items = new ArrayList<>();
                l.forEach(x -> items.add(quote((String) x)));
                yield "[" + String.join(", ", items) + "]";
            }
            case Double d -> Double.toString(d);
            default -> String.valueOf(v);
        };
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                        sb.append(c).append(s.charAt(++i));   // a whole pair: written as it is
                    } else if (c < 0x20 || c == 0x7F || c == '\u2028' || c == '\u2029' || Character.isSurrogate(c)) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }

    /**
     * Reads the text form into a new page of its own. {@code source} names it in errors, which
     * also give the line.
     */
    static Page parse(String text, String source) {
        Page p = new Page(new Root(source), null, null);
        Reader r = new Reader(text, source);
        r.entries(p, 0, false);
        return p;
    }

    /** Reads entries into {@code into} (used by books, which add their own header and footer). */
    static void parseInto(Page into, String text, String source) {
        new Reader(text, source).entries(into, 0, false);
    }

    /** The format's reader: entries are {@code type key = value}, a page's in braces. */
    private static final class Reader {
        private final String s;
        private final String source;
        private int pos;
        private int line = 1;

        Reader(String s, String source) {
            this.s = s;
            this.source = source;
        }

        void entries(Page into, int depth, boolean braced) {
            while (true) {
                skip();
                if (pos >= s.length()) {
                    if (braced) {
                        throw fail("a page's '{' is never closed with '}'");
                    }
                    return;
                }
                if (s.charAt(pos) == '}') {
                    if (!braced) {
                        throw fail("a '}' with no page to close");
                    }
                    pos++;
                    return;
                }
                String type = word("a type (int, long, double, boolean, string, bytes, strings, page)");
                skip();
                String key = word("a key");
                try {
                    checkKey(key);
                } catch (IllegalArgumentException e) {
                    throw fail(e.getMessage());
                }
                if (into.values.containsKey(key)) {
                    throw fail("'" + key + "' twice");
                }
                skip();
                expect('=');
                skip();
                Object v = switch (type) {
                    case "int" -> {
                        String n = word("a number");
                        try {
                            yield Integer.parseInt(n);
                        } catch (NumberFormatException e) {
                            throw fail("'" + n + "' isn't an int");
                        }
                    }
                    case "long" -> {
                        String n = word("a number");
                        try {
                            yield Long.parseLong(n);
                        } catch (NumberFormatException e) {
                            throw fail("'" + n + "' isn't a long");
                        }
                    }
                    case "double" -> {
                        String n = word("a number");
                        try {
                            if (n.chars().anyMatch(ch -> ch == 'x' || ch == 'X' || ch == 'd' || ch == 'D' || ch == 'f' || ch == 'F')) {
                                throw new NumberFormatException();
                            }
                            yield Double.parseDouble(n);
                        } catch (NumberFormatException e) {
                            throw fail("'" + n + "' isn't a double");
                        }
                    }
                    case "boolean" -> {
                        String n = word("true or false");
                        if (!n.equals("true") && !n.equals("false")) {
                            throw fail("'" + n + "' isn't true or false");
                        }
                        yield Boolean.parseBoolean(n);
                    }
                    case "string" -> string();
                    case "bytes" -> {
                        try {
                            byte[] b = Base64.getDecoder().decode(string());
                            if (b.length > MAX_CHARS) {
                                throw fail("more bytes than a page holds");
                            }
                            yield b;
                        } catch (IllegalArgumentException e) {
                            throw fail("bytes are base64 in quotes");
                        }
                    }
                    case "strings" -> {
                        expect('[');
                        List<String> l = new ArrayList<>();
                        skip();
                        if (pos < s.length() && s.charAt(pos) == ']') {
                            pos++;
                        } else {
                            while (true) {
                                skip();
                                l.add(string());
                                if (l.size() > MAX_LIST) {
                                    throw fail("more strings than a page holds");
                                }
                                skip();
                                if (pos < s.length() && s.charAt(pos) == ',') {
                                    pos++;
                                    continue;
                                }
                                expect(']');
                                break;
                            }
                        }
                        yield List.copyOf(l);
                    }
                    case "page" -> {
                        if (depth + 1 >= MAX_DEPTH) {
                            throw fail("pages nest " + MAX_DEPTH + " deep at most");
                        }
                        expect('{');
                        Page child = new Page(into.root, into, key);
                        entries(child, depth + 1, true);
                        yield child;
                    }
                    default -> throw fail("'" + type + "' isn't a type: int, long, double, boolean, string, bytes, strings or page");
                };
                into.values.put(key, v);
                // the rest of the line is the entry's: nothing but a comment may follow
                while (pos < s.length() && (s.charAt(pos) == ' ' || s.charAt(pos) == '\t' || s.charAt(pos) == '\r')) {
                    pos++;
                }
                if (pos < s.length() && s.charAt(pos) != '\n' && s.charAt(pos) != '#' && s.charAt(pos) != '}' && s.charAt(pos) != ';') {
                    throw fail("something after '" + key + "''s value: " + near());
                }
                if (pos < s.length() && s.charAt(pos) == ';') {
                    pos++;
                }
            }
        }

        private void skip() {
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == '\n') {
                    line++;
                    pos++;
                } else if (c == ' ' || c == '\t' || c == '\r' || c == ';') {
                    pos++;
                } else if (c == '#') {
                    while (pos < s.length() && s.charAt(pos) != '\n') {
                        pos++;
                    }
                } else {
                    return;
                }
            }
        }

        private String word(String what) {
            int start = pos;
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (keyChar(c)) {
                    pos++;
                } else {
                    break;
                }
            }
            if (pos == start) {
                throw fail("expected " + what + ", found " + near());
            }
            return s.substring(start, pos);
        }

        private void expect(char c) {
            if (pos >= s.length() || s.charAt(pos) != c) {
                throw fail("expected '" + c + "', found " + near());
            }
            pos++;
        }

        private String string() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (pos >= s.length()) {
                    throw fail("a string that never ends");
                }
                char c = s.charAt(pos++);
                if (c == '"') {
                    break;
                }
                if (c == '\n') {
                    throw fail("a string that never ends (strings stay on one line; \\n for a line break)");
                }
                if (c == '\\') {
                    if (pos >= s.length()) {
                        throw fail("a string that never ends");
                    }
                    char e = s.charAt(pos++);
                    switch (e) {
                        case '"' -> sb.append('"');
                        case '\\' -> sb.append('\\');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 > s.length()) {
                                throw fail("\\u wants four hex digits");
                            }
                            try {
                                sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                            } catch (NumberFormatException ex) {
                                throw fail("\\u wants four hex digits");
                            }
                            pos += 4;
                        }
                        default -> throw fail("'\\" + e + "' isn't an escape this format knows (\\\" \\\\ \\n \\r \\t \\uXXXX)");
                    }
                } else {
                    sb.append(c);
                }
                if (sb.length() > MAX_CHARS) {
                    throw fail("a string longer than a page holds");
                }
            }
            return sb.toString();
        }

        private String near() {
            if (pos >= s.length()) {
                return "the end";
            }
            int end = Math.min(s.length(), pos + 20);
            int nl = s.indexOf('\n', pos);
            if (nl >= 0 && nl < end) {
                end = nl;
            }
            return end == pos ? "the end of the line" : "'" + s.substring(pos, end) + "'";
        }

        private IllegalArgumentException fail(String what) {
            return new IllegalArgumentException(source + ", line " + line + ": " + what);
        }
    }
}
