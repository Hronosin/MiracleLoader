package net.fabricmc.loader.api;

/**
 * OPWGB's stand-in for Fabric's: what makes a mod's entrypoints from what its fabric.mod.json
 * names. A mod brings its own through {@code languageAdapters} (Fabric Language Kotlin's
 * {@code "kotlin"}), and an entrypoint names it by {@code "adapter"}; the rest are made by the
 * default one, {@link #getDefault()}: OPWGB's, as Fabric's {@code DefaultLanguageAdapter}
 * makes them (a class's instance, a static field's value, a method as the type asked for).
 */
public interface LanguageAdapter {

    /** The default adapter, as Fabric's: what an entrypoint without {@code "adapter"} goes through. */
    static LanguageAdapter getDefault() {
        return io.github.hronosin.miracle.opwgb.run.Adapters.DEFAULT;
    }

    /** The entrypoint {@code value} names, of {@code mod}, as {@code type}. */
    <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException;
}
