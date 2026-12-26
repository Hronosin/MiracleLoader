package net.fabricmc.loader.language;

/**
 * OPWGB's stand-in for Fabric's language adapter of schema 0 (Fabric Loader 0.3), deprecated
 * there and kept: a library mod's old adapter class (Fabric Language Kotlin's
 * {@code KotlinLanguageAdapter}) names it. OPWGB runs no mods of schema 0, so nothing asks it;
 * it is here so that the class that names it loads, as under Fabric.
 */
@Deprecated
public interface LanguageAdapter {

    /** The class named, made: Fabric loads it from the game's class loader, as this does. */
    default Object createInstance(String classString, Options options) throws ClassNotFoundException, LanguageAdapterException {
        return createInstance(Class.forName(classString, true, LanguageAdapter.class.getClassLoader()), options);
    }

    Object createInstance(Class<?> baseClass, Options options) throws LanguageAdapterException;

    enum MissingSuperclassBehavior {
        RETURN_NULL,
        CRASH
    }

    class Options {
        private MissingSuperclassBehavior missingSuperclassBehavior;

        public MissingSuperclassBehavior getMissingSuperclassBehavior() {
            return missingSuperclassBehavior;
        }

        public static class Builder {
            private final Options options = new Options();

            private Builder() {
            }

            public static Builder create() {
                return new Builder();
            }

            public Builder missingSuperclassBehaviour(MissingSuperclassBehavior behavior) {
                options.missingSuperclassBehavior = behavior;
                return this;
            }

            public Options build() {
                return options;
            }
        }
    }
}
