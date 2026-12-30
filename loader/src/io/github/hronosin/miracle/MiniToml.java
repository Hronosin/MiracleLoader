package io.github.hronosin.miracle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parser for the subset of TOML that {@code miracle.mod.toml} and mod configs use:
 * {@code key = "string"}, {@code key = 'literal'}, {@code key = """multi-line"""},
 * {@code key = ["a", "b"]} (on as many lines as it likes, since 1.50), {@code key = true},
 * {@code key = 42}, {@code key = 1.5}, {@code key = { a = "x", 16 = "y" }} (an inline table of
 * strings, on one line, as TOML says, since 1.47.0), and {@code #} comments.
 *
 * <p>Since 1.50 also a table of strings written as a section, {@code [links]} and its
 * {@code homepage = "..."} lines, or as dotted keys, {@code links.homepage = "..."}: either is the
 * same value as the inline table. A byte order mark at the start is skipped.
 *
 * <p>Not here, on purpose (the loader has zero dependencies and intends to keep it that way):
 * arrays of anything but strings, nested tables, {@code [[arrays of tables]]}, dates.
 */
public final class MiniToml {

    private MiniToml() {
    }

    public static final class ParseException extends Exception {
        ParseException(int line, String msg) {
            super("line " + line + ": " + msg);
        }
    }

    /**
     * Values are {@code String}, {@code List<String>}, {@code Map<String, String>} (a table,
     * in its order), {@code Boolean}, {@code Long} or {@code Double}.
     */
    public static Map<String, Object> parse(String text) throws ParseException {
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);      // Notepad's byte order mark (1.50: it was "bad key")
        }
        Map<String, Object> out = new LinkedHashMap<>();
        Cursor c = new Cursor(text);
        Map<String, String> section = null;
        java.util.Set<String> dotted = new java.util.HashSet<>();   // tables made by dotted keys: they may grow
        while (true) {
            c.skipBlank();
            if (c.atEnd()) {
                return out;
            }
            int lineNo = c.line;
            if (c.peek() == '[') {
                c.pos++;
                if (c.peek() == '[') {
                    throw new ParseException(lineNo, "arrays of tables ([[...]]) are not supported, keep it simpler");
                }
                c.skipSpaces();
                String name = c.readKey();
                c.skipSpaces();
                if (c.peek() != ']') {
                    throw new ParseException(lineNo, name.isEmpty() ? "bad table name" : "a table is one [name], not nested");
                }
                c.pos++;
                c.endOfLine();
                if (out.containsKey(name)) {
                    throw new ParseException(lineNo, "duplicate key '" + name + "'");
                }
                section = new LinkedHashMap<>();
                out.put(name, section);
                continue;
            }
            int keyStart = c.pos;
            String key = c.readKey();
            c.skipSpaces();
            String sub = null;
            if (c.peek() == '.') {       // links.homepage = "...": a table of strings, a key at a time
                c.pos++;
                c.skipSpaces();
                sub = c.readKey();
                c.skipSpaces();
                if (sub.isEmpty() || c.peek() == '.') {
                    throw new ParseException(lineNo, "bad key '" + key + "." + "': one dot, table.key, and no deeper");
                }
            }
            if (c.peek() != '=' || key.isEmpty() && !c.s.startsWith("\"\"", keyStart) && !c.s.startsWith("''", keyStart)) {
                c.pos = keyStart;
                String rest = c.restOfLine();
                if (rest.indexOf('=') < 0) {
                    throw new ParseException(lineNo, "expected key = value");
                }
                throw new ParseException(lineNo, "bad key '" + rest.substring(0, rest.indexOf('=')).strip() + "'");
            }
            c.pos++;
            c.skipSpaces();
            if (section != null || sub != null) {
                Map<String, String> table;
                String k;
                if (section != null && sub == null) {
                    table = section;
                    k = key;
                } else {
                    if (section != null) {
                        throw new ParseException(lineNo, "a table is one level: '" + key + "." + sub + "' inside a [table]");
                    }
                    Object have = out.get(key);
                    if (have == null) {
                        table = new LinkedHashMap<>();
                        out.put(key, table);
                    } else if (have instanceof Map<?, ?> && dotted.contains(key)) {
                        @SuppressWarnings("unchecked") Map<String, String> m = (Map<String, String>) have;
                        table = m;
                    } else {
                        throw new ParseException(lineNo, "duplicate key '" + key + "'");
                    }
                    dotted.add(key);
                    k = sub;
                }
                if (!c.startsString()) {
                    throw new ParseException(lineNo, "tables may only contain strings ('" + k + "')");
                }
                if (table.put(k, c.readString()) != null) {
                    throw new ParseException(lineNo, "duplicate key '" + k + "'");
                }
            } else {
                if (out.containsKey(key)) {
                    throw new ParseException(lineNo, "duplicate key '" + key + "'");
                }
                Object value;
                if (c.startsString()) {
                    value = c.readString();
                } else if (c.peek() == '[') {
                    value = c.readArray();
                } else if (c.peek() == '{') {
                    value = c.readTable();
                } else {
                    value = c.readBare();
                }
                out.put(key, value);
            }
            c.endOfLine();
        }
    }

    private static final class Cursor {
        private final String s;
        private int pos;
        private int line = 1;

        Cursor(String s) {
            this.s = s;
        }

        boolean atEnd() {
            return pos >= s.length();
        }

        char peek() {
            return atEnd() ? '\0' : s.charAt(pos);
        }

        char peek(int ahead) {
            return pos + ahead >= s.length() ? '\0' : s.charAt(pos + ahead);
        }

        boolean atLineEnd() {
            return atEnd() || peek() == '\n' || peek() == '\r' || peek() == '#';
        }

        String restOfLine() {
            int end = pos;
            while (end < s.length() && s.charAt(end) != '\n') {
                end++;
            }
            return s.substring(pos, end);
        }

        void skipSpaces() {
            while (!atEnd() && (peek() == ' ' || peek() == '\t')) {
                pos++;
            }
        }

        /** Spaces, line ends and comments, between key = value lines and inside arrays. */
        void skipBlank() {
            while (!atEnd()) {
                char ch = peek();
                if (ch == ' ' || ch == '\t' || ch == '\r') {
                    pos++;
                } else if (ch == '\n') {
                    pos++;
                    line++;
                } else if (ch == '#') {
                    while (!atEnd() && peek() != '\n') {
                        pos++;
                    }
                } else {
                    return;
                }
            }
        }

        /** After a value: spaces, maybe a comment, then the line's end. */
        void endOfLine() throws ParseException {
            skipSpaces();
            if (peek() == '#') {
                while (!atEnd() && peek() != '\n') {
                    pos++;
                }
            }
            if (peek() == '\r') {
                pos++;
            }
            if (!atEnd() && peek() != '\n') {
                throw new ParseException(line, "unexpected text after value");
            }
        }

        /** A bare key (A-Za-z0-9_-) or a quoted one; empty when there's neither. */
        String readKey() throws ParseException {
            if (startsString()) {
                return readString();
            }
            int start = pos;
            while (!atEnd() && bare(peek())) {
                pos++;
            }
            return s.substring(start, pos);
        }

        private static boolean bare(char ch) {
            return ch >= 'A' && ch <= 'Z' || ch >= 'a' && ch <= 'z' || ch >= '0' && ch <= '9' || ch == '_' || ch == '-';
        }

        boolean startsString() {
            return peek() == '"' || peek() == '\'';
        }

        /** "basic", 'literal', """multi-line basic""" or '''multi-line literal'''. */
        String readString() throws ParseException {
            char q = peek();
            int startLine = line;
            boolean multi = peek(1) == q && peek(2) == q;
            pos += multi ? 3 : 1;
            if (multi) {                      // a newline right after the opening quotes isn't part of it
                if (peek() == '\r' && peek(1) == '\n') {
                    pos += 2;
                    line++;
                } else if (peek() == '\n') {
                    pos++;
                    line++;
                }
            }
            StringBuilder sb = new StringBuilder();
            while (!atEnd()) {
                char ch = s.charAt(pos);
                if (ch == q && (!multi || peek(1) == q && peek(2) == q)) {
                    if (multi) {
                        while (peek(3) == q) {   // """a"""": the quotes before the last three are the string's
                            sb.append(q);
                            pos++;
                        }
                        pos += 3;
                    } else {
                        pos++;
                    }
                    return sb.toString();
                }
                if (ch == '\n') {
                    if (!multi) {
                        break;
                    }
                    line++;
                }
                pos++;
                if (ch == '\\' && q == '"') {
                    if (atEnd()) {
                        break;
                    }
                    char esc = s.charAt(pos++);
                    switch (esc) {
                        case '"' -> sb.append('"');
                        case '\\' -> sb.append('\\');
                        case 'n' -> sb.append('\n');
                        case 't' -> sb.append('\t');
                        case 'r' -> sb.append('\r');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'e' -> sb.append('\u001B');
                        case 'u', 'U' -> {
                            int n = esc == 'u' ? 4 : 8;
                            String hex = pos + n <= s.length() ? s.substring(pos, pos + n) : "";
                            if (!hex.matches("[0-9A-Fa-f]{" + n + "}")) {
                                throw new ParseException(line, "\\" + esc + " needs " + n + " hex digits");
                            }
                            int cp = Integer.parseInt(hex, 16);
                            if (!Character.isValidCodePoint(cp) || cp >= 0xD800 && cp <= 0xDFFF) {
                                throw new ParseException(line, "\\" + esc + hex + " is not a Unicode character");
                            }
                            sb.appendCodePoint(cp);
                            pos += n;
                        }
                        case '\n', '\r', ' ', '\t' -> {
                            if (!multi) {
                                throw new ParseException(line, "unknown escape \\" + (esc == '\n' || esc == '\r' ? "(line end)" : esc));
                            }
                            // a line-ending backslash: the line end and the blanks after it go
                            pos--;
                            while (!atEnd() && " \t\r\n".indexOf(peek()) >= 0) {
                                if (peek() == '\n') {
                                    line++;
                                }
                                pos++;
                            }
                        }
                        default -> throw new ParseException(line, "unknown escape \\" + esc);
                    }
                } else if (ch == '\r' && multi && peek() == '\n') {
                    // \r\n inside: a line end, as \n
                } else {
                    sb.append(ch);
                }
            }
            throw new ParseException(startLine, "unterminated string");
        }

        /** true, false, or a number: 42, -7, 1_000, 1.5, 2e3, 0x1F, 0o17, 0b101. */
        Object readBare() throws ParseException {
            int start = pos;
            while (!atEnd() && peek() != ' ' && peek() != '\t' && peek() != '#' && peek() != '\n' && peek() != '\r') {
                pos++;
            }
            String word = s.substring(start, pos);
            switch (word) {
                case "true" -> {
                    return Boolean.TRUE;
                }
                case "false" -> {
                    return Boolean.FALSE;
                }
                case "inf", "+inf" -> {
                    return Double.POSITIVE_INFINITY;
                }
                case "-inf" -> {
                    return Double.NEGATIVE_INFINITY;
                }
                case "nan", "+nan", "-nan" -> {
                    return Double.NaN;
                }
                default -> {
                }
            }
            String n = word.replace("_", "");
            try {
                if (n.matches("[+-]?\\d+")) {
                    return Long.parseLong(n);
                }
                if (n.matches("0x[0-9A-Fa-f]+")) {
                    return Long.parseUnsignedLong(n.substring(2), 16);
                }
                if (n.matches("0o[0-7]+")) {
                    return Long.parseUnsignedLong(n.substring(2), 8);
                }
                if (n.matches("0b[01]+")) {
                    return Long.parseUnsignedLong(n.substring(2), 2);
                }
                if (n.matches("[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?")) {
                    return Double.parseDouble(n);
                }
            } catch (NumberFormatException e) {
                throw new ParseException(line, "number out of range: " + word);
            }
            throw new ParseException(line, word.isEmpty() ? "missing value"
                    : "expected \"string\", [array], true/false or a number, not " + word);
        }

        /** {@code { key = "value", "quoted key" = "value" }}: strings only, keys unique, no trailing comma (as TOML says). */
        Map<String, String> readTable() throws ParseException {
            pos++; // {
            Map<String, String> table = new LinkedHashMap<>();
            skipSpaces();
            if (peek() == '}') {
                pos++;
                return table;
            }
            while (true) {
                skipSpaces();
                String key = readKey();
                if (key.isEmpty() && !startsString()) {
                    throw new ParseException(line, atLineEnd() && peek() != '#' ? "unterminated inline table: tables stay on one line"
                            : "bad key in inline table at '" + restOfLine() + "'");
                }
                skipSpaces();
                if (peek() != '=') {
                    throw new ParseException(line, "expected = after '" + key + "' in inline table");
                }
                pos++;
                skipSpaces();
                if (!startsString()) {
                    throw new ParseException(line, "inline tables may only contain strings ('" + key + "')");
                }
                String value = readString();
                if (table.put(key, value) != null) {
                    throw new ParseException(line, "duplicate key '" + key + "' in inline table");
                }
                skipSpaces();
                char ch = peek();
                if (ch == '}') {
                    pos++;
                    return table;
                }
                if (ch != ',') {
                    throw new ParseException(line, atLineEnd() ? "unterminated inline table: tables stay on one line"
                            : "expected , or } in inline table");
                }
                pos++;
            }
        }

        /** Strings, on one line or many, with comments between them and a comma after the last if it likes. */
        List<String> readArray() throws ParseException {
            int startLine = line;
            pos++; // [
            List<String> items = new ArrayList<>();
            while (true) {
                skipBlank();
                if (atEnd()) {
                    throw new ParseException(startLine, "unterminated array");
                }
                if (peek() == ']') {
                    pos++;
                    return items;
                }
                if (!startsString()) {
                    throw new ParseException(line, "arrays may only contain strings");
                }
                items.add(readString());
                skipBlank();
                char ch = peek();
                if (ch == ']') {
                    pos++;
                    return items;
                }
                if (ch != ',') {
                    throw new ParseException(line, atEnd() ? "unterminated array" : "expected , or ] in array");
                }
                pos++;
            }
        }
    }
}
