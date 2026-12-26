package io.github.hronosin.miracle.opwgb.run;

import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fabric's versions: semantic ones ({@code 1.2.3-beta.1+build}) where they are, else as written. */
public final class Versions {

    private static final Pattern SEMVER = Pattern.compile("^(\\d+|[xX*])((?:\\.(?:\\d+|[xX*]))*)(?:-([0-9A-Za-z.-]+))?(?:\\+([0-9A-Za-z.-]+))?$");

    private Versions() {
    }

    /** {@code text} as a version; with {@code semantic}, a semantic one or an exception. */
    public static Version parse(String text, boolean semantic) throws VersionParsingException {
        if (text == null || text.isEmpty()) {
            throw new VersionParsingException("Version must be a non-empty string!");
        }
        Matcher m = SEMVER.matcher(text);
        if (!m.matches()) {
            if (semantic) {
                throw new VersionParsingException("Could not parse version number component '" + text + "'!");
            }
            return new Loader.Ver(text);
        }
        String[] parts = (m.group(1) + m.group(2)).split("\\.");
        int[] c = new int[parts.length];
        boolean wild = false;
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].matches("[xX*]")) {
                c[i] = SemanticVersion.COMPONENT_WILDCARD;
                wild = true;
            } else {
                try {
                    c[i] = Integer.parseInt(parts[i]);
                } catch (NumberFormatException e) {
                    throw new VersionParsingException("Could not parse version number component '" + parts[i] + "'!", e);
                }
            }
        }
        return new Sem(text, c, m.group(3), m.group(4), wild);
    }

    /**
     * The first version of these numbers, before any of their prereleases ({@code 1.3.0-}): where a
     * range ends ({@code ~1.2} is below 1.3's), as Fabric's predicates make it.
     */
    public static SemanticVersion lowest(int[] parts) {
        StringBuilder b = new StringBuilder();
        for (int p : parts) {
            b.append(b.isEmpty() ? "" : ".").append(p);
        }
        return new Sem(b + "-", parts.clone(), "", null, false);
    }

    /** {@code text} as a version, as written if it isn't one Fabric would read. */
    static Version of(String text) {
        try {
            return parse(text, false);
        } catch (VersionParsingException e) {
            return new Loader.Ver(text == null ? "" : text);
        }
    }

    record Sem(String text, int[] parts, String pre, String build, boolean wild) implements SemanticVersion {
        @Override
        public String getFriendlyString() {
            return text;
        }

        @Override
        public int getVersionComponentCount() {
            return parts.length;
        }

        @Override
        public int getVersionComponent(int pos) {
            return pos < parts.length ? parts[pos] : pos == parts.length && wild ? COMPONENT_WILDCARD : 0;
        }

        @Override
        public Optional<String> getPrereleaseKey() {
            return Optional.ofNullable(pre);
        }

        @Override
        public Optional<String> getBuildKey() {
            return Optional.ofNullable(build);
        }

        @Override
        public boolean hasWildcard() {
            return wild;
        }

        @Override
        public int compareTo(Version other) {
            if (!(other instanceof SemanticVersion o)) {
                return text.compareTo(other.getFriendlyString());
            }
            for (int i = 0; i < Math.max(getVersionComponentCount(), o.getVersionComponentCount()); i++) {
                int c = Integer.compare(getVersionComponent(i), o.getVersionComponent(i));
                if (c != 0) {
                    return c;
                }
            }
            Optional<String> a = getPrereleaseKey();
            Optional<String> b = o.getPrereleaseKey();
            if (a.isEmpty() || b.isEmpty()) {
                return a.isPresent() ? -1 : b.isPresent() ? 1 : 0;      // a prerelease comes before the release
            }
            String[] x = a.get().split("\\.");
            String[] y = b.get().split("\\.");
            for (int i = 0; i < Math.min(x.length, y.length); i++) {
                boolean nx = x[i].matches("\\d+");
                boolean ny = y[i].matches("\\d+");
                int c = nx && ny ? Long.compare(Long.parseLong(x[i]), Long.parseLong(y[i])) : nx ? -1 : ny ? 1 : x[i].compareTo(y[i]);
                if (c != 0) {
                    return c;
                }
            }
            return Integer.compare(x.length, y.length);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Sem s && text.equals(s.text);
        }

        @Override
        public int hashCode() {
            return text.hashCode();
        }

        @Override
        public String toString() {
            return text;
        }
    }
}
