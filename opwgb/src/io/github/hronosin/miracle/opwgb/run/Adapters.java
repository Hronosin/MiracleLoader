package io.github.hronosin.miracle.opwgb.run;

import io.github.hronosin.miracle.api.Mods;
import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.LanguageAdapterException;
import net.fabricmc.loader.api.ModContainer;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Language adapters (since 1.46), as Fabric Loader 0.20.1 has them ({@code FabricLoaderImpl.setupLanguageAdapters},
 * {@code EntrypointStorage.add}): {@code "default"}, Fabric's own, and every mod's
 * {@code languageAdapters} (key to class), each class made once with its no-argument
 * constructor, a key twice an error. An entrypoint of fabric.mod.json naming an {@code "adapter"}
 * is made by that one ({@code create(mod, value, type)}): Fabric Language Kotlin's {@code "kotlin"}
 * makes a Kotlin {@code object} its {@code INSTANCE}, and so on. Nothing here is Kotlin's: any
 * mod's adapter is one.
 */
public final class Adapters {

    private Adapters() {
    }

    /** Fabric's default adapter, as {@link LanguageAdapter#getDefault()} gives it: OPWGB's way of making an entrypoint. */
    public static final LanguageAdapter DEFAULT = new LanguageAdapter() {
        @Override
        public <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException {
            try {
                return Loader.INSTANCE.make(new Loader.Entry(mod.getMetadata().getId(), "?", value, "default",
                        Adapters.class.getClassLoader()), type);
            } catch (RuntimeException | LinkageError e) {
                throw new LanguageAdapterException(e.getCause() != null ? e.getCause() : e);
            }
        }

        @Override
        public String toString() {
            return "OPWGB's default language adapter";
        }
    };

    private static volatile Map<String, LanguageAdapter> all;

    /** Every adapter by its key: made the first time one is asked for, all of them, as Fabric makes them before any entrypoint. */
    static Map<String, LanguageAdapter> all() {
        Map<String, LanguageAdapter> a = all;
        if (a == null) {
            synchronized (Adapters.class) {
                a = all;
                if (a == null) {
                    a = new LinkedHashMap<>();
                    a.put("default", DEFAULT);
                    ClassLoader loader = Adapters.class.getClassLoader();
                    for (Mods.Mod m : Mods.all()) {
                        if (!(Loader.INSTANCE.fabricJson(m.id(), "languageAdapters") instanceof Map<?, ?> defs)) {
                            continue;
                        }
                        for (var d : defs.entrySet()) {
                            String key = String.valueOf(d.getKey());
                            String cls = String.valueOf(d.getValue());
                            if (a.containsKey(key)) {
                                throw new IllegalStateException("Duplicate language adapter key: " + key + "! (" + cls + ", "
                                        + a.get(key).getClass().getName() + ")");
                            }
                            try {
                                a.put(key, (LanguageAdapter) Class.forName(cls, true, loader).getDeclaredConstructor().newInstance());
                            } catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
                                throw new IllegalStateException("Failed to instantiate language adapter: " + key, e);
                            }
                        }
                    }
                    all = a;
                }
            }
        }
        return a;
    }

    /** The adapter {@code key} of an entrypoint of {@code modId}: Fabric's error when no mod brings it. */
    static LanguageAdapter of(String key, String modId) {
        LanguageAdapter a = all().get(key);
        if (a == null) {
            throw new IllegalStateException("Could not find adapter '" + key + "' (mod " + modId + "!): no mod here brings it"
                    + " (its fabric.mod.json's \"languageAdapters\"" + (key.equals("kotlin") ? ": put Fabric Language Kotlin into mods/" : "")
                    + "), and the game stops, as under Fabric");
        }
        return a;
    }
}
