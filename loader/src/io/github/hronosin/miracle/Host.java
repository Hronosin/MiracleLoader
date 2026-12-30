package io.github.hronosin.miracle;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;

/**
 * Where the game and the mods live: MiracleLoader's own class loader (when it's the main class)
 * or the JVM's class path (when it's a Java agent). Everything between finding the mods and
 * handing over to the game is the same for both.
 */
interface Host {

    /** The loader the game's and the mods' classes come from. */
    ClassLoader loader();

    /** A resource of the game or a mod (version.json, a class file), or null. */
    URL findResource(String name);

    /** A resource's bytes ({@link #findResource}'s URL), read as cheaply as the host can (since 1.50). */
    default byte[] read(URL url) throws IOException {
        try (java.io.InputStream in = url.openStream()) {
            return in.readAllBytes();
        }
    }

    /** Puts a mod jar where its classes can be loaded. */
    void addMod(Path jar) throws IOException;

    /** Puts a baked variant (a folder inside the mod's jar) in front of the mod's own classes. */
    void addVariant(Path jar, String dir) throws IOException;

    /** True if the class was already loaded, so patches for it can no longer apply. */
    boolean isAlreadyLoaded(String className);

    /**
     * Who is at work right now, before the patches are in (a mod's entrypoint class being made, its
     * {@code transform()}), so a class loaded too early can be blamed on someone; null once they're in.
     */
    default void atWork(String who) {
    }

    /** Who was at work when the class was loaded, or null when nobody was said to be (since 1.24). */
    default String loadedDuring(String className) {
        return null;
    }

    /** Every class loaded while someone was at work, with who it was (since 1.40). */
    default java.util.Map<String, String> loadedEarly() {
        return java.util.Map.of();
    }
}
