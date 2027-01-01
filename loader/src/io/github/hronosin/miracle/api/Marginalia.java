package io.github.hronosin.miracle.api;

import io.github.hronosin.miracle.Log;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Marginalia: the bottom right corner of the title screen, where Mojang's copyright was before
 * it moved up the left column (since 1.53.0). It holds a line or a few for whatever a mod wants
 * to say there. MiracleToolChain writes its jokes here unless something else takes the corner.
 * Known as {@link TitleCorner} to the laity.
 *
 * <p>One note at a time: the one written with the highest priority, and of equal priorities the
 * last written. It is asked for each time a title screen opens (not on a resize) and kept while
 * that screen shows; {@code null} or blank leaves the corner empty. A long note wraps upward,
 * no wider than about half the screen. Only where the loader places the title screen's lines:
 * 26.x, not an obfuscated game. {@code -Dmiracle.marginalia=off} (or
 * {@code -Dmiracle.titleCorner=off}) keeps the corner empty.
 *
 * <pre>{@code
 * Marginalia.write(() -> "Day " + days + " without a crash");
 * }</pre>
 */
public class Marginalia {

    /** The priority of a library's default, MiracleToolChain's jokes: any mod's note goes first. */
    public static final int LIBRARY = -100;

    private static int priority = Integer.MIN_VALUE;
    private static Supplier<String> writer;
    private static String writerMod;
    private static volatile String shown;
    private static final java.util.Set<String> FAILED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    protected Marginalia() {
    }

    /** Writes the note at priority 0. */
    public static void write(Supplier<String> note) {
        write(0, note);
    }

    /** Writes the note, if nothing is written at a higher priority. */
    public static synchronized void write(int priority, Supplier<String> note) {
        Objects.requireNonNull(note, "note");
        if (priority >= Marginalia.priority) {
            Marginalia.priority = priority;
            writer = note;
            writerMod = caller();
        }
    }

    /** The mod whose code called: the first frame outside this class that a mod owns, for the log. */
    private static String caller() {
        return StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk(frames -> frames
                .map(StackWalker.StackFrame::getDeclaringClass)
                .filter(c -> !Marginalia.class.isAssignableFrom(c))
                .map(c -> Mods.owner(c).map(Mods.Mod::id).orElse(null))
                .filter(Objects::nonNull)
                .findFirst().orElse(null));
    }

    /** Whether the corner is kept empty by {@code -Dmiracle.marginalia=off} or {@code -Dmiracle.titleCorner=off}. */
    public static boolean off() {
        return "off".equals(System.getProperty("miracle.marginalia")) || "off".equals(System.getProperty("miracle.titleCorner"));
    }

    /** Loader use only: a title screen opened, so the note is asked for again. */
    @Internal
    public static String refresh() {
        Supplier<String> w;
        String mod;
        synchronized (Marginalia.class) {
            w = writer;
            mod = writerMod;
        }
        String note = null;
        if (w != null && !off()) {
            try {
                note = w.get();
            } catch (RuntimeException | LinkageError e) {
                if (FAILED.add(String.valueOf(mod))) {
                    Log.warn("Marginalia: " + (mod == null ? "a mod" : mod) + "'s note for the title screen failed: " + e);
                }
            }
        }
        shown = note == null || note.isBlank() ? null : note.strip();
        return shown;
    }

    /** What the corner says now: the note asked for when this title screen opened, or null. */
    public static String shown() {
        return shown;
    }
}
