package net.fabricmc.loader.api;

import java.util.Optional;

/** OPWGB's stand-in for Fabric's: a version of numbers, maybe a prerelease and a build. */
public interface SemanticVersion extends Version {
    int COMPONENT_WILDCARD = Integer.MIN_VALUE;

    int getVersionComponentCount();

    int getVersionComponent(int pos);

    Optional<String> getPrereleaseKey();

    Optional<String> getBuildKey();

    boolean hasWildcard();

    @Override
    int compareTo(Version other);

    /** Fabric's older shape of {@link #compareTo(Version)}. */
    default int compareTo(SemanticVersion other) {
        return compareTo((Version) other);
    }

    static SemanticVersion parse(String s) throws VersionParsingException {
        return (SemanticVersion) io.github.hronosin.miracle.opwgb.run.Versions.parse(s, true);
    }
}
