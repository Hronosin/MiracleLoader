package io.github.hronosin.miracle.opwgb.run;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A MiracleLoader mod's {@code miracle.mod.toml}, read for what Fabric's metadata shows of it
 * (since 1.47): {@code key = value} lines, the value a string (basic or literal), an array of
 * strings, an inline table of strings, or a bare word (true, false, a number: kept as text).
 * Comments and blank lines are skipped, and so is what this doesn't read (a {@code [table]} and
 * what follows it, a line it can't make out): the loader has read the file already and said what's
 * wrong with it; here only what it shows matters.
 */
final class ModToml {

    private ModToml() {
    }

    static Map<String, Object> parse(String text) {
        // the loader's own reader first (since 1.50): sections, dotted keys, multi-line strings, as the loader read it;
        // bare words as text, as below
        try {
            Map<String, Object> whole = new LinkedHashMap<>();
            io.github.hronosin.miracle.MiniToml.parse(text).forEach((k, v) ->
                    whole.put(k, v instanceof String || v instanceof List || v instanceof Map ? v : String.valueOf(v)));
            return whole;
        } catch (io.github.hronosin.miracle.MiniToml.ParseException | LinkageError e) {
            // what it refuses (or a loader without it): line by line, what can be read
        }
        Map<String, Object> out = new LinkedHashMap<>();
        String[] lines = text.split("\r?\n", -1);
        boolean inTable = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("[")) {
                inTable = true;
                continue;
            }
            if (inTable) {
                continue;
            }
            // an array or table may go on over lines: up to where its brackets close
            StringBuilder whole = new StringBuilder(line);
            while (open(whole) && i + 1 < lines.length) {
                whole.append('\n').append(lines[++i]);
            }
            try {
                Cursor c = new Cursor(whole.toString());
                String key = c.key();
                c.spaces();
                if (c.peek() != '=') {
                    continue;
                }
                c.pos++;
                c.spaces();
                Object v = c.value();
                out.putIfAbsent(key, v);
            } catch (RuntimeException e) {
                // a line this doesn't read: the loader's word on it stands
            }
        }
        return out;
    }

    /** Whether an array or inline table is still open at the end of {@code s} (strings and comments aside). */
    private static boolean open(CharSequence s) {
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (quote != 0) {
                if (ch == '\\' && quote == '"') {
                    i++;
                } else if (ch == quote) {
                    quote = 0;
                }
            } else if (ch == '"' || ch == '\'') {
                quote = ch;
            } else if (ch == '#') {
                while (i < s.length() && s.charAt(i) != '\n') {
                    i++;
                }
            } else if (ch == '[' || ch == '{') {
                depth++;
            } else if (ch == ']' || ch == '}') {
                depth--;
            }
        }
        return depth > 0;
    }

    private static final class Cursor {
        final String s;
        int pos;

        Cursor(String s) {
            this.s = s;
        }

        char peek() {
            return pos < s.length() ? s.charAt(pos) : '\0';
        }

        /** Spaces, newlines and comments. */
        void spaces() {
            while (pos < s.length()) {
                char ch = s.charAt(pos);
                if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r') {
                    pos++;
                } else if (ch == '#') {
                    while (pos < s.length() && s.charAt(pos) != '\n') {
                        pos++;
                    }
                } else {
                    return;
                }
            }
        }

        String key() {
            spaces();
            if (peek() == '"' || peek() == '\'') {
                return string();
            }
            int start = pos;
            while (pos < s.length() && (Character.isLetterOrDigit(peek()) || peek() == '_' || peek() == '-')) {
                pos++;
            }
            if (pos == start) {
                throw new IllegalArgumentException("no key");
            }
            return s.substring(start, pos);
        }

        Object value() {
            char ch = peek();
            if (ch == '"' || ch == '\'') {
                return string();
            }
            if (ch == '[') {
                pos++;
                List<String> items = new ArrayList<>();
                while (true) {
                    spaces();
                    if (peek() == ']') {
                        pos++;
                        return items;
                    }
                    Object v = value();
                    items.add(String.valueOf(v));
                    spaces();
                    if (peek() == ',') {
                        pos++;
                    } else if (peek() != ']') {
                        throw new IllegalArgumentException("array");
                    }
                }
            }
            if (ch == '{') {
                pos++;
                Map<String, String> table = new LinkedHashMap<>();
                while (true) {
                    spaces();
                    if (peek() == '}') {
                        pos++;
                        return table;
                    }
                    String k = key();
                    spaces();
                    if (peek() != '=') {
                        throw new IllegalArgumentException("table");
                    }
                    pos++;
                    spaces();
                    table.put(k, String.valueOf(value()));
                    spaces();
                    if (peek() == ',') {
                        pos++;
                    } else if (peek() != '}') {
                        throw new IllegalArgumentException("table");
                    }
                }
            }
            int start = pos;
            while (pos < s.length() && " \t\n,]}#".indexOf(peek()) < 0) {
                pos++;
            }
            if (pos == start) {
                throw new IllegalArgumentException("no value");
            }
            return s.substring(start, pos);
        }

        String string() {
            char quote = s.charAt(pos++);
            StringBuilder b = new StringBuilder();
            while (pos < s.length()) {
                char ch = s.charAt(pos++);
                if (ch == quote) {
                    return b.toString();
                }
                if (ch == '\\' && quote == '"' && pos < s.length()) {
                    char e = s.charAt(pos++);
                    switch (e) {
                        case 'n' -> b.append('\n');
                        case 't' -> b.append('\t');
                        case 'r' -> b.append('\r');
                        case 'b' -> b.append('\b');
                        case 'f' -> b.append('\f');
                        case 'u', 'U' -> {
                            int n = e == 'u' ? 4 : 8;
                            b.appendCodePoint(Integer.parseInt(s.substring(pos, pos + n), 16));
                            pos += n;
                        }
                        default -> b.append(e);
                    }
                } else {
                    b.append(ch);
                }
            }
            throw new IllegalArgumentException("unterminated string");
        }
    }
}
