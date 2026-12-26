package net.fabricmc.loader.api.metadata.version;

import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.Version;

/** OPWGB's stand-in for Fabric's: how a predicate's term compares a version with its own. */
public enum VersionComparisonOperator {
    GREATER_EQUAL(">=", true, false),
    LESS_EQUAL("<=", false, true),
    GREATER(">", false, false),
    LESS("<", false, false),
    EQUAL("=", true, true),
    SAME_TO_NEXT_MINOR("~", true, false),
    SAME_TO_NEXT_MAJOR("^", true, false);

    private final String serialized;
    private final boolean minInclusive;
    private final boolean maxInclusive;

    VersionComparisonOperator(String serialized, boolean minInclusive, boolean maxInclusive) {
        this.serialized = serialized;
        this.minInclusive = minInclusive;
        this.maxInclusive = maxInclusive;
    }

    public final String getSerialized() {
        return serialized;
    }

    public final boolean isMinInclusive() {
        return minInclusive;
    }

    public final boolean isMaxInclusive() {
        return maxInclusive;
    }

    /** As Fabric's: semantic versions by their order; others only by being the same, for an inclusive operator. */
    public final boolean test(Version a, Version b) {
        if (a instanceof SemanticVersion x && b instanceof SemanticVersion y) {
            return test(x, y);
        }
        return (minInclusive || maxInclusive) && a.getFriendlyString().equals(b.getFriendlyString());
    }

    public boolean test(SemanticVersion a, SemanticVersion b) {
        int c = a.compareTo((Version) b);
        return switch (this) {
            case GREATER_EQUAL -> c >= 0;
            case LESS_EQUAL -> c <= 0;
            case GREATER -> c > 0;
            case LESS -> c < 0;
            case EQUAL -> c == 0;
            case SAME_TO_NEXT_MINOR -> c >= 0 && a.getVersionComponent(0) == b.getVersionComponent(0)
                    && a.getVersionComponent(1) == b.getVersionComponent(1);
            case SAME_TO_NEXT_MAJOR -> c >= 0 && a.getVersionComponent(0) == b.getVersionComponent(0);
        };
    }

    public SemanticVersion minVersion(SemanticVersion v) {
        return this == LESS || this == LESS_EQUAL ? null : v;
    }

    public SemanticVersion maxVersion(SemanticVersion v) {
        return switch (this) {
            case LESS, LESS_EQUAL, EQUAL -> v;
            case SAME_TO_NEXT_MINOR -> Predicates.next(v, 1);
            case SAME_TO_NEXT_MAJOR -> Predicates.next(v, 0);
            default -> null;
        };
    }
}
