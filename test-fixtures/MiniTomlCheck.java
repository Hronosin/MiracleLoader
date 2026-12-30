import io.github.hronosin.miracle.MiniToml;

import java.util.Map;

/**
 * MiniToml's subset, value by value (1.50): what parses to what, and what's refused with which words.
 * {@code java -cp build/miracle-loader.jar test-fixtures/MiniTomlCheck.java}: one line per case,
 * "ok <case>" or "BAD <case>: ...".
 */
public class MiniTomlCheck {

    static int bad;

    static void is(String name, String toml, String want) {
        String got;
        try {
            got = String.valueOf(MiniToml.parse(toml));
        } catch (MiniToml.ParseException e) {
            got = "refused: " + e.getMessage();
        }
        if (got.equals(want)) {
            System.out.println("ok " + name);
        } else {
            bad++;
            System.out.println("BAD " + name + ": got " + got + ", wanted " + want);
        }
    }

    public static void main(String[] args) {
        is("flat", "id = \"a\"\nn = 42\nf = 1.5\nb = true # yes\n", "{id=a, n=42, f=1.5, b=true}");
        is("bom", "\uFEFFid = \"a\"\n", "{id=a}");
        is("crlf", "id = \"a\"\r\nauthors = [\"x\"]\r\n", "{id=a, authors=[x]}");
        is("array-lines", "authors = [\n  \"Ann\",  # the first\n  \"Bo\",\n]\nid = \"x\"\n", "{authors=[Ann, Bo], id=x}");
        is("array-open", "authors = [\n  \"Ann\",\n", "refused: line 1: unterminated array");
        is("array-number", "a = [1, 2]", "refused: line 1: arrays may only contain strings");
        is("literal", "path = 'C:\\mods\\x'\n", "{path=C:\\mods\\x}");
        is("multi", "d = \"\"\"\nOne\nTwo \\\n   three\"\"\"\n", "{d=One\nTwo three}");
        is("multi-literal", "d = '''\nraw \\n here'''\n", "{d=raw \\n here}");
        is("multi-open", "d = \"\"\"\nnever closed\n", "refused: line 1: unterminated string");
        is("unicode", "s = \"\\u00e9\\U0001F409\"\n", "{s=é🐉}");
        is("unicode-bad", "s = \"\\uD800\"\n", "refused: line 1: \\uD800 is not a Unicode character");
        is("escape-bad", "s = \"\\q\"\n", "refused: line 1: unknown escape \\q");
        is("section", "id = \"a\"\n[links]\nhomepage = \"https://h\"\n\"issue tracker\" = \"https://i\"\n",
                "{id=a, links={homepage=https://h, issue tracker=https://i}}");
        is("section-number", "[links]\nx = 1\n", "refused: line 2: tables may only contain strings ('x')");
        is("section-twice", "links = { a = \"b\" }\n[links]\n", "refused: line 2: duplicate key 'links'");
        is("section-nested", "[a.b]\n", "refused: line 1: a table is one [name], not nested");
        is("array-of-tables", "[[a]]\n", "refused: line 1: arrays of tables ([[...]]) are not supported, keep it simpler");
        is("dotted", "links.homepage = \"h\"\nlinks.wiki = \"w\"\n", "{links={homepage=h, wiki=w}}");
        is("dotted-onto-inline", "links = { a = \"b\" }\nlinks.c = \"d\"\n", "refused: line 2: duplicate key 'links'");
        is("dotted-deep", "a.b.c = \"d\"\n", "refused: line 1: bad key 'a.': one dot, table.key, and no deeper");
        is("bad-key", "my key = 1\n", "refused: line 1: bad key 'my key'");
        is("no-eq", "just words\n", "refused: line 1: expected key = value");
        is("dup", "a = 1\na = 2\n", "refused: line 2: duplicate key 'a'");
        is("after", "a = 1 2\n", "refused: line 1: unexpected text after value");
        is("inline-open", "links = { homepage = \"x\"\n", "refused: line 1: unterminated inline table: tables stay on one line");
        is("inline", "icon = { 16 = \"a.png\", \"odd key\" = 'b' }\n", "{icon={16=a.png, odd key=b}}");
        is("numbers", "h = 0xFF\no = 0o17\nb = 0b101\nu = 1_000\ne = 2e3\n", "{h=255, o=15, b=5, u=1000, e=2000.0}");
        is("missing", "a =\n", "refused: line 1: missing value");
        is("line-numbers", "a = [\n\"x\",\n\"y\"\n]\nb = nope\n",
                "refused: line 5: expected \"string\", [array], true/false or a number, not nope");
        System.out.println(bad == 0 ? "MiniToml: all fine" : "MiniToml: " + bad + " bad");
        System.exit(bad == 0 ? 0 : 1);
    }
}
