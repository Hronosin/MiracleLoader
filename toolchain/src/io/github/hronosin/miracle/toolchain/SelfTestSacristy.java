package io.github.hronosin.miracle.toolchain;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * The self-test's checks of the Sacristy (books on the disk, pages, their format) and of
 * Phylactery's rules (what's saved, shown and copied). No game needed. Run from {@link SelfTest}.
 */
final class SelfTestSacristy {

    private SelfTestSacristy() {
    }

    static void run(BiConsumer<String, Boolean> check) throws IOException {
        section(check, "data: the pages' checks", () -> pages(check));
        Path dir = Files.createTempDirectory("miracle-sacristy-test");
        try {
            section(check, "data: the paths' checks", () -> paths(check, dir));
            section(check, "data: the books' checks", () -> books(check, dir));
            section(check, "data: the power cuts' checks", () -> crashes(check, dir));
        } finally {
            Sacristy.fault = null;
            delete(dir);
        }
        section(check, "attachments: the rules' checks", () -> attachments(check));
    }

    private interface Section {
        void run() throws IOException;
    }

    /** A section that throws where it should have failed a check is a failure too, named, and the others still run. */
    private static void section(BiConsumer<String, Boolean> check, String what, Section s) {
        try {
            s.run();
        } catch (IOException | RuntimeException e) {
            check.accept(what + " ran to the end (" + e + ")", false);
        }
    }

    // --- pages and their format ---------------------------------------------------------------------

    private static void pages(BiConsumer<String, Boolean> check) {
        Page p = new Page().putInt("bosses_slain", -3).putLong("first_seen", Long.MIN_VALUE).putDouble("faith", 0.1 + 0.2)
                .putDouble("nothing", Double.NaN).putDouble("negative_zero", -0.0).putDouble("far", 1e300)
                .putBoolean("blessed", true).putString("motto", "Ad \"maiorem\"\\ Dei\n\tgloriam \u0001 \u2028 ✝ 🕯")
                .putBytes("sigil", new byte[] {0, 1, (byte) 0xFF}).putStrings("unlocked", List.of("altar", "", "a, \"b\""));
        p.page("quest").putString("stage", "pilgrimage").page("inner").putInt("steps", 7);
        Page back = Page.parse(p.toString(), "test");
        check.accept("data: every type survives the text form", back.equals(p) && back.getInt("bosses_slain") == -3
                && back.getLong("first_seen") == Long.MIN_VALUE && back.getDouble("faith") == 0.1 + 0.2
                && Double.isNaN(back.getDouble("nothing")) && Double.doubleToLongBits(back.getDouble("negative_zero")) == Double.doubleToLongBits(-0.0)
                && back.getBoolean("blessed") && back.getString("motto").equals(p.getString("motto"))
                && Arrays.equals(back.getBytes("sigil"), new byte[] {0, 1, (byte) 0xFF})
                && back.getStrings("unlocked").equals(List.of("altar", "", "a, \"b\""))
                && back.page("quest").page("inner").getInt("steps") == 7);
        check.accept("data: the text form reads like a declaration", p.toString().contains("int bosses_slain = -3\n")
                && p.toString().contains("strings unlocked = [\"altar\", \"\", \"a, \\\"b\\\"\"]\n")
                && p.toString().contains("page quest = {\n  string stage = \"pilgrimage\"\n  page inner = {\n    int steps = 7\n  }\n}\n"));
        check.accept("data: reading the wrong type says what's there",
                SelfTest.throwsWith(() -> back.getInt("motto"), "'motto' in test is a string (\"Ad \\\"maiorem\\\"\\\\ Dei\\n\\tgloriam \\u0001")
                        && SelfTest.throwsWith(() -> back.getString("bosses_slain"), "'bosses_slain' in test is an int (-3), not a string")
                        && SelfTest.throwsWith(() -> back.page("motto"), "is a string")
                        && SelfTest.throwsWith(() -> back.page("quest").page("inner").getLong("steps"), "'steps' in test > quest > inner is an int (7), not a long"));
        check.accept("data: missing values: a fallback, or a clear refusal", back.getInt("nope", 5) == 5
                && SelfTest.throwsWith(() -> back.getInt("nope"), "Expected an int at 'nope' in test, but there's nothing there"));
        check.accept("data: bad keys are refused", SelfTest.throwsWith(() -> new Page().putInt("a b", 1), "won't do as a key")
                && SelfTest.throwsWith(() -> new Page().putInt("", 1), "1 to 128")
                && SelfTest.throwsWith(() -> new Page().putInt("x".repeat(129), 1), "1 to 128")
                && SelfTest.throwsWith(() -> new Page().putString("s", null), "null isn't a value"));
        check.accept("data: values have sane limits", SelfTest.throwsWith(() -> new Page().putString("s", "x".repeat((1 << 20) + 1)), "more than a page holds")
                && SelfTest.throwsWith(() -> new Page().putBytes("b", new byte[(1 << 20) + 1]), "more than a page holds")
                && SelfTest.throwsWith(() -> {
                    Page deep = new Page();
                    for (int i = 0; i < 20; i++) {
                        deep = deep.page("d");
                    }
                }, "16 deep")
                && SelfTest.throwsWith(() -> {
                    Page tall = new Page();
                    Page at = tall;
                    for (int i = 0; i < 10; i++) {
                        at = at.page("d");
                    }
                    at.putInt("x", 1);
                    Page deep = new Page();
                    for (int i = 0; i < 6; i++) {
                        deep = deep.page("e");
                    }
                    deep.putPage("tall", tall);   // 6 + 1 + 10: a file that could never be read back
                }, "16 deep"));
        check.accept("data: a broken file names its line", SelfTest.throwsWith(() -> Page.parse("int a = 1\nint b = x\n", "f"), "f, line 2: 'x' isn't an int")
                && SelfTest.throwsWith(() -> Page.parse("page a = {\nint b = 1\n", "f"), "never closed")
                && SelfTest.throwsWith(() -> Page.parse("string s = \"a\\qb\"", "f"), "line 1: '\\q' isn't an escape")
                && SelfTest.throwsWith(() -> Page.parse("int a = 1\nint a = 2", "f"), "line 2: 'a' twice")
                && SelfTest.throwsWith(() -> Page.parse("float f = 1", "f"), "'float' isn't a type")
                && SelfTest.throwsWith(() -> Page.parse("int a = 1 int b = 2", "f"), "something after 'a''s value")
                && SelfTest.throwsWith(() -> Page.parse("double d = 0x10", "f"), "isn't a double"));
        Page same = new Page().putInt("a", 1);
        long before = same.changes();
        same.putInt("a", 1).putStrings("l", List.of()).putStrings("l", List.of());
        long mid = same.changes();
        same.putInt("a", 2);
        check.accept("data: putting the same value changes nothing", mid == before + 1 && same.changes() == mid + 1);
    }

    // --- where a mod may write ------------------------------------------------------------------------

    private static void paths(BiConsumer<String, Boolean> check, Path dir) throws IOException {
        Path base = dir.resolve("miracle");
        check.accept("data: a book stays in its mod's folder", Sacristy.resolve(base, "pilgrim", "quests/main")
                .equals(base.resolve("pilgrim/quests/main.txt").normalize()));
        boolean all = true;
        for (String bad : List.of("..", "../x", "a/../../x", "/etc/passwd", "C:/x", "c:x", ".hidden", "a\\b", "a//b", "a/", "",
                "Upper", "a/./b", "x.")) {
            all &= SelfTest.throwsWith(() -> Sacristy.resolve(base, "pilgrim", bad), "");
        }
        check.accept("data: names that would leave the folder are refused", all);
        check.accept("data: mod ids are checked", SelfTest.throwsWith(() -> Sacristy.resolve(base, "../other", "x"), "isn't a mod id")
                && SelfTest.throwsWith(() -> Sacristy.resolve(base, "Other", "x"), "isn't a mod id")
                && SelfTest.throwsWith(() -> Sacristy.resolve(base, "", "x"), "isn't a mod id"));
        // links: the mod's folder, or a folder in it, pointing elsewhere
        Path outside = Files.createDirectories(dir.resolve("outside"));
        Files.createDirectories(base.resolve("linker"));
        boolean linked;
        try {
            Files.createSymbolicLink(base.resolve("linker/out"), outside);
            Files.createSymbolicLink(base.resolve("traitor"), outside);
            linked = true;
        } catch (UnsupportedOperationException | IOException e) {
            linked = false;   // a system without links: nothing to refuse
        }
        if (linked) {
            Path f1 = Sacristy.resolve(base, "linker", "out/x");
            Path f2 = Sacristy.resolve(base, "traitor", "x");
            check.accept("data: links out of the folder are refused", SelfTest.throwsWith(() -> Sacristy.Book.open(base, "linker", f1, "t"), "is a link")
                    && SelfTest.throwsWith(() -> Sacristy.Book.open(base, "traitor", f2, "t"), "is a link")
                    && isEmpty(outside));
        } else {
            check.accept("data: links out of the folder are refused", true);
        }
    }

    // --- books ------------------------------------------------------------------------------------------

    private static void books(BiConsumer<String, Boolean> check, Path dir) throws IOException {
        Path base = dir.resolve("books");
        Path file = Sacristy.resolve(base, "pilgrim", "data");
        Sacristy.Book b = Sacristy.Book.open(base, "pilgrim", file, "pilgrim's data");
        UUID who = UUID.fromString("0f8c3f6e-1111-2222-3333-444455556666");
        b.putInt("bosses_slain", 3).of(who).putString("title", "Pilgrim");
        boolean wrote = b.save();
        String text = Files.readString(file, StandardCharsets.UTF_8);
        check.accept("data: a book is a readable file", wrote && text.startsWith("miracle-data 1\n# pilgrim's data, kept by")
                && text.contains("\nint bosses_slain = 3\npage 0f8c3f6e-1111-2222-3333-444455556666 = {\n  string title = \"Pilgrim\"\n}\nend\n"));
        long modified = Files.getLastModifiedTime(file).toMillis();
        b.putInt("bosses_slain", 3).of(who).putString("title", "Pilgrim");
        check.accept("data: unchanged books aren't written again", !b.save() && Files.getLastModifiedTime(file).toMillis() == modified
                && !Files.exists(file.resolveSibling("data.txt.bak")));
        b.putInt("bosses_slain", 4);
        b.save();
        Sacristy.Book again = Sacristy.Book.open(base, "pilgrim", file, "pilgrim's data");
        check.accept("data: saved, read back; the old file is the backup", again.getInt("bosses_slain") == 4
                && again.of(who).getString("title").equals("Pilgrim") && again.notes.isEmpty()
                && Files.readString(file.resolveSibling("data.txt.bak")).contains("int bosses_slain = 3"));
        // a keeper: something of the mod's own, written into the book at each save
        int[] state = {0};
        again.keep("machine", page -> page.putString("state", state[0] == 0 ? "idle" : "running").putInt("ticks", state[0]),
                page -> state[0] = page.getInt("ticks", 0));
        boolean first = again.save();
        boolean second = again.save();
        state[0] = 9;
        boolean third = again.save();
        int[] loaded = {-1};
        Sacristy.Book third_ = Sacristy.Book.open(base, "pilgrim", file, "pilgrim's data");
        third_.keep("machine", page -> { }, page -> loaded[0] = page.getInt("ticks"));
        check.accept("data: kept state is written when it changes, and read back", first && !second && third && loaded[0] == 9);
    }

    // --- power cuts ---------------------------------------------------------------------------------------

    private static void crashes(BiConsumer<String, Boolean> check, Path dir) throws IOException {
        Path base = dir.resolve("crash");
        Path file = Sacristy.resolve(base, "pilgrim", "data");
        Sacristy.Book b = Sacristy.Book.open(base, "pilgrim", file, "pilgrim's data");
        b.putString("vow", "old");
        b.save();

        // the power goes halfway through writing the new file
        b.putString("vow", "new");
        Sacristy.fault = stage -> {
            if (stage == 1) {
                throw new IllegalStateException("power cut");
            }
        };
        boolean cut = SelfTest.throwsWith(b::save, "power cut");
        Sacristy.fault = null;
        Sacristy.Book after = Sacristy.Book.open(base, "pilgrim", file, "pilgrim's data");
        check.accept("data: a power cut mid-write leaves the old file whole", cut && after.getString("vow", "<nothing>").equals("old")
                && after.notes.isEmpty() && Files.exists(file));

        // the power goes between the two moves: the old file is the backup, the new one whole in .tmp
        b.putString("vow", "newer");
        Sacristy.fault = stage -> {
            if (stage == 2) {
                throw new IllegalStateException("power cut");
            }
        };
        cut = SelfTest.throwsWith(b::save, "power cut");
        Sacristy.fault = null;
        boolean between = cut && !Files.exists(file) && Files.exists(file.resolveSibling("data.txt.bak"));
        Sacristy.Book moved = Sacristy.Book.open(base, "pilgrim", file, "pilgrim's data");
        check.accept("data: a power cut between the moves loses nothing", between && moved.getString("vow", "<nothing>").equals("newer")
                && moved.notes.getFirst().contains("was complete; using it"));
        moved.save();   // written again, whole

        // the file is cut short (a disk that lied about flushing, a hand edit gone wrong)
        moved.putString("vow", "newest");
        moved.save();
        String whole = Files.readString(file);
        Files.writeString(file, whole.substring(0, whole.indexOf("newest")));
        Sacristy.Book fell = Sacristy.Book.open(base, "pilgrim", file, "pilgrim's data");
        boolean aside;
        try (var s = Files.list(file.getParent())) {
            aside = s.anyMatch(p -> p.getFileName().toString().startsWith("data.txt.broken-"));
        }
        check.accept("data: an unreadable file is set aside, the backup read, and it says so", fell.getString("vow", "<nothing>").equals("newer")
                && aside && fell.notes.getFirst().contains("can't be read") && fell.notes.get(1).contains("using the backup"));
        fell.save();
        check.accept("data: after a fallback the file is whole again at the next save",
                Sacristy.Book.open(base, "pilgrim", file, "pilgrim's data").getString("vow", "<nothing>").equals("newer"));
        // a file without the end line is cut short, even if every line in it reads
        Files.writeString(file, "miracle-data 1\nstring vow = \"x\"\n");
        Sacristy.Book cutShort = Sacristy.Book.open(base, "pilgrim", file, "pilgrim's data");
        check.accept("data: no end line, no trust", cutShort.notes.getFirst().contains("cut short?")
                && cutShort.getString("vow", "<nothing>").equals("newer"));
        // a book too big to write leaves the file as it was
        Sacristy.Book big = Sacristy.Book.open(base, "pilgrim", Sacristy.resolve(base, "pilgrim", "big"), "big");
        for (int i = 0; i < 20; i++) {
            big.putString("s" + i, "x".repeat(1 << 20));
        }
        check.accept("data: a book has a size limit", SelfTest.throwsWith(big::save, "more than a book holds")
                && !Files.exists(big.file()));
    }

    // --- attachments' rules -------------------------------------------------------------------------------

    private static void attachments(BiConsumer<String, Boolean> check) {
        Phylactery.Attachment<Integer> faith = Phylactery.made("selftest", "faith", 0, Phylactery.Kind.plain(Integer.class))
                .saved().synced();
        Phylactery.Attachment<Integer> vigil = Phylactery.made("selftest", "vigil", 0, Phylactery.Kind.plain(Integer.class))
                .saved().keptOnDeath();
        Phylactery.Attachment<String> secret = Phylactery.made("selftest", "secret", "", Phylactery.Kind.plain(String.class))
                .syncedToOwner();
        Phylactery.Attachment<String> fleeting = Phylactery.made("selftest", "fleeting", "", Phylactery.Kind.plain(String.class))
                .copied(Phylactery.Copy.NEVER);
        record Vow(String saint, int days) {
        }
        Phylactery.Attachment<Vow> vow = Phylactery.made("selftest", "vow", new Vow("none", 0), Phylactery.Kind.custom(
                v -> new Page().putString("saint", v.saint()).putInt("days", v.days()),
                p -> new Vow(p.getString("saint"), p.getInt("days")))).saved();
        try {
            Map<String, Object> worn = Phylactery.newValues();
            worn.put(faith.id, 3);
            worn.put(vigil.id, 7);
            worn.put(secret.id, "hidden");
            worn.put(fleeting.id, "now");
            worn.put(vow.id, new Vow("Jerome", 40));
            worn.put("gone:mana", new Phylactery.Raw(12));   // a mod no longer here
            Page kept = Phylactery.keep(worn, null);
            check.accept("attachments: saved ones are kept, unsaved ones aren't, a missing mod's stay",
                    kept.keys().equals(java.util.Set.of(faith.id, vigil.id, vow.id, "gone:mana"))
                            && kept.page(vow.id).getString("saint").equals("Jerome") && kept.getInt("gone:mana") == 12
                            && Phylactery.keep(worn, "gone").keys().equals(java.util.Set.of("gone:mana")));
            Map<String, Object> loaded = Phylactery.newValues();
            Phylactery.restore(loaded, Page.parse(kept.toString(), "saved"));
            check.accept("attachments: read back typed, a missing mod's raw", loaded.get(vow.id).equals(new Vow("Jerome", 40))
                    && loaded.get(faith.id).equals(3) && loaded.get("gone:mana") instanceof Phylactery.Raw r && r.value().equals(12));
            Map<String, Object> mistyped = Phylactery.newValues();
            Phylactery.restore(mistyped, Page.parse("string selftest:faith = \"three\"", "saved"));
            check.accept("attachments: a saved value of the wrong type is kept as it was, not lost",
                    mistyped.get(faith.id) instanceof Phylactery.Raw r2 && r2.value().equals("three")
                            && Phylactery.keep(mistyped, null).getString(faith.id).equals("three"));

            check.accept("attachments: others see synced values only, the owner their own too",
                    Phylactery.shown(worn, null, null, false).keys().equals(java.util.Set.of(faith.id))
                            && Phylactery.shown(worn, null, null, true).keys().equals(java.util.Set.of(faith.id, secret.id)));

            Map<String, Object> portal = Phylactery.newValues();
            portal.put(fleeting.id, "brought by the saved data");
            Phylactery.copy(worn, portal, false, new java.util.ArrayList<>());
            Map<String, Object> reborn = Phylactery.newValues();
            Phylactery.copy(worn, reborn, true, new java.util.ArrayList<>());
            check.accept("attachments: through a portal, all but NEVER", portal.containsKey(faith.id) && portal.containsKey(vigil.id)
                    && portal.containsKey(secret.id) && !portal.containsKey(fleeting.id) && portal.containsKey("gone:mana"));
            check.accept("attachments: through death, only what's kept on death", reborn.keySet()
                    .equals(java.util.Set.of(vigil.id, "gone:mana")));

            Map<String, Object> client = Phylactery.newValues();
            client.put(faith.id, 1);
            client.put(fleeting.id, "the client's own");
            Phylactery.received(client, Page.parse("int selftest:faith = 5\nint other:unknown = 1", "server"), new java.util.ArrayList<>());
            Map<String, Object> cleared = Phylactery.newValues();
            cleared.put(faith.id, 5);
            Phylactery.received(cleared, new Page(), new java.util.ArrayList<>());
            check.accept("attachments: a client takes what's shown, keeps its own, ignores the unknown",
                    client.get(faith.id).equals(5) && client.get(fleeting.id).equals("the client's own")
                            && !client.containsKey("other:unknown") && cleared.isEmpty());
            check.accept("attachments: made twice is refused", SelfTest.throwsWith(
                    () -> Phylactery.made("selftest", "faith", 0, Phylactery.Kind.plain(Integer.class)), "made twice"));
        } finally {
            List.of(faith, vigil, secret, fleeting, vow).forEach(a -> Phylactery.forget(a.id));
        }
    }

    // --- housekeeping ------------------------------------------------------------------------------------

    private static boolean isEmpty(Path dir) throws IOException {
        try (var s = Files.list(dir)) {
            return s.findAny().isEmpty();
        }
    }

    private static void delete(Path p) throws IOException {
        if (Files.isDirectory(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            try (var s = Files.list(p)) {
                for (Path c : s.toList()) {
                    delete(c);
                }
            }
        }
        Files.deleteIfExists(p);
    }
}
