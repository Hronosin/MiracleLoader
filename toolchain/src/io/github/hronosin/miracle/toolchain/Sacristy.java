package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;
import io.github.hronosin.miracle.rgct.Rgct;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * The Sacristy, where a church keeps what it owns between services: your mod's own data, in
 * files, typed and readable. Known as {@link ModData} to those who keep their valuables in a
 * cupboard.
 *
 * <pre>{@code
 * // this world's: saved with the world, back when it loads
 * Sacristy.world().putInt("bosses_slain", 3);
 * Sacristy.world().of(player.getUUID()).putString("title", "Pilgrim");
 *
 * // this game's, whatever the world: unlocks, collections, a player's own preferences
 * Sacristy.instance().putStrings("seen_endings", List.of("grace"));
 * boolean hints = Sacristy.instance("settings").getBoolean("hints", true);
 * }</pre>
 *
 * <p><b>Where.</b> {@code world(name)} is {@code <world>/miracle/<mod id>/<name>.txt}: saved
 * whenever the game saves the world (autosave, {@code /save-all}, leaving), read when it's first
 * asked for once the world is loading. It lives where the world does: on the server, or in the
 * integrated server of a single-player game. {@code instance(name)} is
 * {@code <game dir>/miracle-data/<mod id>/<name>.txt}, the same for every world of that game
 * folder (a dedicated server and a client each have their own): saved with every world save, when
 * the game closes, and when you call {@link Book#save()}. The name defaults to {@code data};
 * folders are fine ({@code "quests/main"}). {@code -Dmiracle.dataDir=...} moves the instance
 * folder.
 *
 * <p><b>Safe.</b> A book is written to a temporary file next to it, flushed to the disk, and only
 * then moved over the old one, which becomes {@code <name>.txt.bak}: a power cut leaves either
 * the old file or the new one, never half of one. A book that can't be read (cut short, edited
 * into nonsense) is set aside as {@code .broken-<time>}, and its backup is read instead, with a
 * line in the log saying so. A book is only written when something in it changed. A mod's books
 * stay in its own folder: names are letters, digits, {@code _ - .} and folders, no {@code ..},
 * no absolute paths, no links. A file is 16 MB at most.
 *
 * <p>Safe from any thread. A {@link Page} explains the values.
 */
public class Sacristy {

    static final String KEY = "sacristy";
    /** A book's file, at most. */
    static final int MAX_FILE = 16 << 20;
    static final String HEADER = "miracle-data 1";
    static final String FOOTER = "end";

    private static final Map<Path, Book> INSTANCE = new ConcurrentHashMap<>();
    private static volatile Shelf world;
    private static volatile boolean hooked;

    /** Testing: called with 1 halfway through writing a book's new file, 2 between the two moves. */
    static volatile IntConsumer fault;

    protected Sacristy() {
    }

    // --- the public face ----------------------------------------------------------------------

    /** This world's data for the calling mod: {@code <world>/miracle/<mod id>/data.txt}. */
    public static Book world() {
        return world(Faithful.check("Sacristy.world", KEY).id(), "data");
    }

    /** This world's book {@code name} for the calling mod: {@code <world>/miracle/<mod id>/<name>.txt}. */
    public static Book world(String name) {
        return world(Faithful.check("Sacristy.world", KEY).id(), name);
    }

    /** This game's data for the calling mod, whatever the world: {@code <game dir>/miracle-data/<mod id>/data.txt}. */
    public static Book instance() {
        return instance(Faithful.caller("Sacristy.instance").id(), "data");
    }

    /** This game's book {@code name} for the calling mod: {@code <game dir>/miracle-data/<mod id>/<name>.txt}. */
    public static Book instance(String name) {
        return instance(Faithful.caller("Sacristy.instance").id(), name);
    }

    /** True while a world is loaded here (on a server, or in a single-player game), so {@link #world()} has one. */
    public static boolean hasWorld() {
        return world != null;
    }

    /**
     * Saves every book that changed, now: this world's and this game's. The game does it by itself
     * when it saves; this is for something too important to wait for that.
     */
    public static void saveAll() {
        Shelf w = world;
        if (w != null) {
            w.books.values().forEach(Book::trySave);
        }
        INSTANCE.values().forEach(Book::trySave);
    }

    // --- for the library's own parts (no foresight needed: the library asks in a mod's name) -----

    /** A world book of {@code modId}'s. Throws when there's no world here. */
    static Book world(String modId, String name) {
        Shelf w = world;
        if (w == null) {
            throw new IllegalStateException(modId + " asks for this world's data, but there's no world here"
                    + (hooked ? ": none is loaded (the title screen?), or this is a client on someone else's server,"
                            + " and a world's data lives where the world is. Sacristy.hasWorld() says when there's one."
                            : ". MiracleToolChain didn't prepare world data at startup (no mod's classes call Sacristy.world)."));
        }
        Path file = resolve(w.base, modId, name);
        return w.books.computeIfAbsent(file, f -> Book.open(w.base, modId, file, modId + "'s world data '" + name + "'"));
    }

    /** An instance book of {@code modId}'s. */
    static Book instance(String modId, String name) {
        Path base = Path.of(System.getProperty("miracle.dataDir", "miracle-data")).toAbsolutePath().normalize();
        Path file = resolve(base, modId, name);
        return INSTANCE.computeIfAbsent(file, f -> {
            Book b = Book.open(base, modId, file, modId + "'s data '" + name + "'");
            Closing.register();
            return b;
        });
    }

    // --- one book ------------------------------------------------------------------------------

    /**
     * One file of values: a {@link Page}, with the file behind it. Changes are in memory at once and
     * on the disk at the next save.
     */
    public static final class Book extends Page {
        private final Path base;
        private final Path file;
        private final Object io = new Object();
        private volatile long saved;
        private final List<Keeper> keepers = new CopyOnWriteArrayList<>();
        /** What happened when it was read: backups used, files set aside. For logs and the self-test. */
        final List<String> notes = new CopyOnWriteArrayList<>();
        private volatile String failedAt;

        private Book(Path base, Path file, String name) {
            super(new Page.Root(name), null, null);
            this.base = base;
            this.file = file;
        }

        /** Opens a book: reads its file (or its backup) if there is one. */
        static Book open(Path base, String modId, Path file, String name) {
            Book b = new Book(base, file, name);
            b.read();
            // read from a backup: written again at the next save, so the file is whole again
            b.saved = b.notes.isEmpty() ? b.changes() : -1;
            return b;
        }

        /** The file it's kept in. */
        public Path file() {
            return file;
        }

        /** Writes it now if anything changed since it was last written. True if it wrote. */
        public boolean save() {
            for (Keeper k : keepers) {
                k.collect();
            }
            synchronized (io) {
                String text;
                long changes;
                synchronized (lock()) {
                    changes = changes();
                    if (changes == saved) {
                        return false;
                    }
                    text = HEADER + "\n# " + where() + ", kept by MiracleToolChain (Sacristy, or ModData)."
                            + "\n# Edit it only while the game is closed. \"" + FOOTER + "\" marks a whole file: keep it last.\n"
                            + toString() + FOOTER + "\n";
                }
                byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
                if (bytes.length > MAX_FILE) {
                    throw new IllegalStateException(where() + " would be " + bytes.length + " bytes, more than a book holds ("
                            + MAX_FILE + "). Not written; the file keeps what it had.");
                }
                write(bytes);
                saved = changes;
                failedAt = null;
                return true;
            }
        }

        /** {@link #save()}, a failure logged (once per change) instead of thrown: for the game's saves. */
        void trySave() {
            try {
                save();
            } catch (RuntimeException e) {
                String at = changes() + "";
                if (!at.equals(failedAt)) {
                    failedAt = at;
                    Log.error("MiracleToolChain: couldn't save " + where() + " (" + file + "): " + e.getMessage());
                }
            }
        }

        /**
         * Something of yours that keeps its own state, written into this book under {@code key} at
         * every save, and read back from it now: {@code load} gets what's there (an empty page the
         * first time), {@code save} fills a fresh page with how things are. Only a different page
         * makes the book change.
         *
         * <pre>{@code
         * Sacristy.world().keep("door_machine", machine::writeTo, machine::readFrom);
         * }</pre>
         */
        public void keep(String key, Consumer<Page> save, Consumer<Page> load) {
            Page.checkKey(key);
            Page now = has(key) ? page(key).copy() : new Page();
            load.accept(now);
            keepers.add(new Keeper(key, save));
        }

        private final class Keeper {
            final String key;
            final Consumer<Page> save;

            Keeper(String key, Consumer<Page> save) {
                this.key = key;
                this.save = save;
            }

            void collect() {
                Page fresh = new Page();
                try {
                    save.accept(fresh);
                } catch (RuntimeException e) {
                    Log.error("MiracleToolChain: " + where() + ": what keeps '" + key + "' failed to write itself: " + e);
                    return;
                }
                if (fresh.isEmpty()) {
                    remove(key);
                } else {
                    page(key).replaceWith(fresh);
                }
            }
        }

        // --- the disk ---------------------------------------------------------------------------

        private Path sibling(String suffix) {
            return file.resolveSibling(file.getFileName() + suffix);
        }

        private void read() {
            checkLinks(base, file);
            Path bak = sibling(".bak");
            Path tmp = sibling(".tmp");
            if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                String why = tryRead(file);
                if (why == null) {
                    discard(tmp);
                    return;
                }
                Path aside = sibling(".broken-" + System.currentTimeMillis());
                try {
                    Files.move(file, aside);
                } catch (IOException e) {
                    throw new IllegalStateException(where() + ": " + file + " can't be read (" + why
                            + ") and can't be set aside (" + e.getMessage() + "); not touching it.");
                }
                say(file.getFileName() + " can't be read (" + why + "); set aside as " + aside.getFileName());
                if (Files.exists(bak, LinkOption.NOFOLLOW_LINKS)) {
                    String whyBak = tryRead(bak);
                    if (whyBak == null) {
                        say("using the backup, " + bak.getFileName() + ", from before the last save");
                        return;
                    }
                    say("the backup can't be read either (" + whyBak + "); starting empty, both files kept");
                    clearQuietly();
                    return;
                }
                say("there's no backup; starting empty");
                return;
            }
            // No file: a first start, or a power cut between the two moves of a save. Then the new
            // file is whole in .tmp (it was flushed before the moves began) and the old one in .bak.
            if (Files.exists(tmp, LinkOption.NOFOLLOW_LINKS) && tryRead(tmp) == null) {
                say(file.getFileName() + " is missing, but the save that was replacing it was complete; using it");
                return;
            }
            clearQuietly();
            if (Files.exists(bak, LinkOption.NOFOLLOW_LINKS)) {
                String whyBak = tryRead(bak);
                if (whyBak == null) {
                    say(file.getFileName() + " is missing; using the backup, " + bak.getFileName());
                } else {
                    say(file.getFileName() + " is missing and its backup can't be read (" + whyBak + "); starting empty");
                    clearQuietly();
                }
            }
        }

        private void say(String what) {
            notes.add(what);
            Log.warn("MiracleToolChain: " + where() + ": " + what + ".");
        }

        private void clearQuietly() {
            synchronized (lock()) {
                for (String k : keys()) {
                    remove(k);
                }
            }
        }

        private static void discard(Path p) {
            try {
                Files.deleteIfExists(p);
            } catch (IOException e) {
                // a stale temporary file is harmless; the next save overwrites it
            }
        }

        /** Reads {@code p} into this book; null if that worked, else why not (and the book is left empty). */
        private String tryRead(Path p) {
            try {
                if (Files.isSymbolicLink(p) || !Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) {
                    return "not a plain file";
                }
                long size = Files.size(p);
                if (size > MAX_FILE) {
                    return size + " bytes, more than a book holds";
                }
                String text;
                try {
                    text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(Files.readAllBytes(p))).toString();
                } catch (CharacterCodingException e) {
                    return "not UTF-8 text";
                }
                String body = body(text);
                Page parsed = Page.parse(body, p.getFileName().toString());
                clearQuietly();
                parsed.forEachRaw((k, v) -> {
                    putAny(k, v);
                });
                return null;
            } catch (IOException e) {
                clearQuietly();
                return e.getMessage();
            } catch (IllegalArgumentException e) {
                clearQuietly();
                return e.getMessage();
            }
        }

        /** The entries between the header and the footer, line numbers kept. */
        static String body(String text) {
            if (!text.startsWith(HEADER + "\n") && !text.startsWith(HEADER + "\r\n")) {
                throw new IllegalArgumentException("it doesn't start with \"" + HEADER + "\"");
            }
            String t = text.stripTrailing();
            int last = t.lastIndexOf('\n');
            if (!t.substring(last + 1).strip().equals(FOOTER)) {
                throw new IllegalArgumentException("it doesn't end with \"" + FOOTER + "\": cut short?");
            }
            return "#" + t.substring(1, last + 1);
        }

        private void write(byte[] bytes) {
            Path tmp = sibling(".tmp");
            Path bak = sibling(".bak");
            try {
                checkLinks(base, file);
                Files.createDirectories(file.getParent());
                checkLinks(base, file);
                for (Path p : List.of(tmp, bak, file)) {
                    if (Files.isSymbolicLink(p)) {
                        throw new IOException(p.getFileName() + " is a link; a mod's data may not be");
                    }
                }
                try (FileChannel ch = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                        StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS)) {
                    int half = bytes.length / 2;
                    writeFully(ch, ByteBuffer.wrap(bytes, 0, half));
                    IntConsumer f = fault;
                    if (f != null) {
                        f.accept(1);
                    }
                    writeFully(ch, ByteBuffer.wrap(bytes, half, bytes.length - half));
                    ch.force(true);
                }
                if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                    move(file, bak);
                }
                IntConsumer f = fault;
                if (f != null) {
                    f.accept(2);
                }
                move(tmp, file);
                syncFolder(file.getParent());
            } catch (IOException e) {
                throw new IllegalStateException(e.getMessage(), e);
            }
        }

        private static void writeFully(FileChannel ch, ByteBuffer b) throws IOException {
            while (b.hasRemaining()) {
                ch.write(b);
            }
        }

        private static void move(Path from, Path to) throws IOException {
            try {
                Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
            }
        }

        /** So the moves themselves survive a power cut. Not every system lets a folder be flushed; that's fine. */
        private static void syncFolder(Path dir) {
            try (FileChannel ch = FileChannel.open(dir, StandardOpenOption.READ)) {
                ch.force(true);
            } catch (IOException | RuntimeException e) {
                // Windows, mostly: its moves are already durable enough
            }
        }
    }

    // --- where a mod may write -----------------------------------------------------------------

    /**
     * {@code <base>/<mod id>/<name>.txt}, after checking that it stays there: mod ids as the loader
     * has them, names of plain segments (no {@code ..}, no absolute paths, no drive letters).
     */
    static Path resolve(Path base, String modId, String name) {
        if (modId == null || !modId.matches("[a-z][a-z0-9_-]{1,63}")) {
            throw new IllegalArgumentException("'" + modId + "' isn't a mod id");
        }
        if (name == null || name.isEmpty() || name.length() > 200) {
            throw new IllegalArgumentException("A book's name is 1 to 200 characters: '" + name + "'");
        }
        String[] parts = name.split("/", -1);
        if (parts.length > 8) {
            throw new IllegalArgumentException("'" + name + "': folders go 8 deep at most");
        }
        for (String part : parts) {
            if (!part.matches("[a-z0-9_-][a-z0-9_.-]{0,63}") || part.endsWith(".")) {
                throw new IllegalArgumentException("'" + name + "' won't do as a book's name: lowercase letters, digits,"
                        + " _ - . and / between folders; no part may start with a dot (so no '..')");
            }
        }
        Path mine = base.resolve(modId).normalize();
        Path file = mine.resolve(name + ".txt").normalize();
        if (!file.startsWith(mine) || file.equals(mine)) {
            throw new IllegalArgumentException("'" + name + "' would leave " + modId + "'s folder");
        }
        return file;
    }

    /**
     * Refuses links on the way from {@code base} to {@code file} (its folder included), and a folder
     * whose real place isn't under the base's: a mod's data stays in its folder.
     */
    static void checkLinks(Path base, Path file) {
        Path rel = base.relativize(file);
        Path at = base;
        for (int i = 0; i < rel.getNameCount(); i++) {
            at = at.resolve(rel.getName(i));
            if (Files.isSymbolicLink(at)) {
                throw new IllegalStateException(at + " is a link; a mod's data stays in its own folder, links aren't followed");
            }
        }
        try {
            Path dir = file.getParent();
            if (Files.exists(dir) && Files.exists(base)
                    && !dir.toRealPath().startsWith(base.toRealPath())) {
                throw new IllegalStateException(dir + " isn't really under " + base + " (a junction?); not used");
            }
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    // --- the world's shelf ---------------------------------------------------------------------

    /** The books of the world that's loaded, and where they go. */
    static final class Shelf {
        final Path base;
        final Map<Path, Book> books = new ConcurrentHashMap<>();
        final Object server;

        Shelf(Path base, Object server) {
            this.base = base;
            this.server = server;
        }
    }

    /** The server whose world is loaded, or null. For the library's parts. */
    static Object server() {
        Shelf w = world;
        return w == null ? null : w.server;
    }

    /** A world is loading: its books go in {@code <world>/miracle/}. */
    static void opened(Path worldDir, Object server) {
        world = new Shelf(worldDir.toAbsolutePath().normalize().resolve("miracle"), server);
    }

    /** The world is gone: what changed is saved, and its books put away. */
    static void closed(Object server) {
        Shelf w = world;
        if (w != null && w.server == server) {
            saveAll();
            world = null;
        }
    }

    /** Startup, in the library's name: the world's books follow the server. */
    static void install(Rgct rgct) {
        hooked = true;
        rgct.target("net.minecraft.server.MinecraftServer")
                .method("loadLevel", "()V")
                .atHead(self -> Hooks.opened(self));
        rgct.target("net.minecraft.server.MinecraftServer")
                .method("saveAllChunks", "(ZZZ)Z")
                .atReturn(self -> saveAll());
        rgct.target("net.minecraft.server.MinecraftServer")
                .method("stopServer", "()V")
                .atReturn(Sacristy::closed);
    }

    /** What touches game classes, apart, so loading Sacristy loads none of them. */
    private static final class Hooks {
        static void opened(Object self) {
            net.minecraft.server.MinecraftServer server = (net.minecraft.server.MinecraftServer) self;
            Sacristy.opened(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT), server);
        }
    }

    /** This game's books are saved when it closes too. */
    private static final class Closing {
        private static volatile boolean registered;

        static synchronized void register() {
            if (!registered) {
                registered = true;
                Runtime.getRuntime().addShutdownHook(new Thread(() -> INSTANCE.values().forEach(Book::trySave),
                        "MiracleToolChain Sacristy"));
            }
        }
    }
}
