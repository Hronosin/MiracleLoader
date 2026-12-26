package net.fabricmc.loader.api.metadata.version;

import net.fabricmc.loader.api.Version;

import java.util.Collection;
import java.util.List;

/** OPWGB's stand-in for Fabric's: the versions a predicate lets in, from a minimum to a maximum (null: no bound). */
public interface VersionInterval {
    VersionInterval INFINITE = new Predicates.Interval(null, false, null, false);

    boolean isSemantic();

    Version getMin();

    boolean isMinInclusive();

    Version getMax();

    boolean isMaxInclusive();

    default VersionInterval and(VersionInterval o) {
        return and(this, o);
    }

    default List<VersionInterval> or(Collection<VersionInterval> o) {
        return or(o, this);
    }

    default List<VersionInterval> not() {
        return not(this);
    }

    static VersionInterval and(VersionInterval a, VersionInterval b) {
        return Predicates.and(a, b);
    }

    static List<VersionInterval> and(Collection<VersionInterval> a, Collection<VersionInterval> b) {
        List<VersionInterval> out = new java.util.ArrayList<>();
        for (VersionInterval x : a) {
            for (VersionInterval y : b) {
                VersionInterval z = and(x, y);
                if (z != null) {
                    out = or(out, z);
                }
            }
        }
        return out;
    }

    static List<VersionInterval> or(Collection<VersionInterval> a, VersionInterval b) {
        return Predicates.or(a, b);
    }

    static List<VersionInterval> not(VersionInterval i) {
        return Predicates.not(i);
    }

    static List<VersionInterval> not(Collection<VersionInterval> is) {
        List<VersionInterval> out = List.of(INFINITE);
        for (VersionInterval i : is) {
            out = and(out, not(i));
        }
        return out;
    }
}
