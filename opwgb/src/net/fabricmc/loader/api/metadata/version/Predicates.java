package net.fabricmc.loader.api.metadata.version;

import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** The workings of OPWGB's {@link VersionPredicate}, as Fabric's {@code VersionPredicateParser} reads one. */
final class Predicates {
    private Predicates() {
    }

    private static final VersionComparisonOperator[] OPERATORS = {
        VersionComparisonOperator.GREATER_EQUAL, VersionComparisonOperator.LESS_EQUAL, VersionComparisonOperator.GREATER,
        VersionComparisonOperator.LESS, VersionComparisonOperator.EQUAL, VersionComparisonOperator.SAME_TO_NEXT_MINOR,
        VersionComparisonOperator.SAME_TO_NEXT_MAJOR};

    record Term(VersionComparisonOperator operator, Version version) implements VersionPredicate.PredicateTerm {
        @Override
        public VersionComparisonOperator getOperator() {
            return operator;
        }

        @Override
        public Version getReferenceVersion() {
            return version;
        }

        @Override
        public String toString() {
            return operator.getSerialized() + version.getFriendlyString();
        }
    }

    record All(List<Term> terms, String text) implements VersionPredicate {
        @Override
        public boolean test(Version v) {
            for (Term t : terms) {
                if (!t.operator().test(v, t.version())) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public Collection<? extends PredicateTerm> getTerms() {
            return terms;
        }

        @Override
        public VersionInterval getInterval() {
            VersionInterval out = VersionInterval.INFINITE;
            for (Term t : terms) {
                VersionInterval i = t.version() instanceof SemanticVersion s
                        ? new Interval(t.operator().minVersion(s), t.operator().isMinInclusive(), t.operator().maxVersion(s), t.operator().isMaxInclusive())
                        : new Interval(t.version(), true, t.version(), true);
                out = out == null ? null : Predicates.and(out, i);
            }
            return out;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    static VersionPredicate parse(String predicate) throws VersionParsingException {
        String s = predicate.trim();
        List<Term> terms = new ArrayList<>();
        if (!s.isEmpty() && !s.equals("*")) {
            for (String raw : s.split(" ")) {
                String t = raw.trim();
                if (t.isEmpty() || t.equals("*")) {
                    continue;
                }
                VersionComparisonOperator op = VersionComparisonOperator.EQUAL;
                for (VersionComparisonOperator o : OPERATORS) {
                    if (t.startsWith(o.getSerialized())) {
                        op = o;
                        t = t.substring(o.getSerialized().length());
                        break;
                    }
                }
                Version v = io.github.hronosin.miracle.opwgb.run.Versions.parse(t, false);
                if (v instanceof SemanticVersion sv && sv.hasWildcard()) {
                    // as Fabric's: 1.x is ^1-, 1.2.x is ~1.2-, longer ones a range to the next of the last number
                    if (op != VersionComparisonOperator.EQUAL) {
                        throw new VersionParsingException("Invalid predicate: " + predicate
                                + ", version ranges with wildcards (.X) require using the equality operator or no operator at all!");
                    }
                    int count = sv.getVersionComponentCount();
                    if (count <= 1) {
                        throw new IllegalStateException("invalid component count " + count + " for version " + sv);
                    }
                    int[] c = new int[count - 1];
                    for (int i = 0; i < c.length; i++) {
                        c[i] = sv.getVersionComponent(i);
                    }
                    v = io.github.hronosin.miracle.opwgb.run.Versions.lowest(c);
                    if (count <= 3) {
                        op = count == 2 ? VersionComparisonOperator.SAME_TO_NEXT_MAJOR : VersionComparisonOperator.SAME_TO_NEXT_MINOR;
                    } else {
                        terms.add(new Term(VersionComparisonOperator.GREATER_EQUAL, v));
                        c = c.clone();
                        c[c.length - 1]++;
                        v = io.github.hronosin.miracle.opwgb.run.Versions.lowest(c);
                        op = VersionComparisonOperator.LESS;
                    }
                } else if (!(v instanceof SemanticVersion)) {
                    if (!op.isMinInclusive() && !op.isMaxInclusive()) {
                        throw new VersionParsingException("Invalid predicate: " + predicate
                                + ", version ranges need to be semantic version compatible to use operators that exclude the bound!");
                    }
                    op = VersionComparisonOperator.EQUAL;
                }
                terms.add(new Term(op, v));
            }
        }
        return new All(terms, predicate);
    }

    /** The version after {@code v} at {@code component} (^1.2.3: 2.0.0-, ~1.2.3: 1.3.0-). */
    static SemanticVersion next(SemanticVersion v, int component) {
        int[] c = new int[component + 1];
        for (int i = 0; i <= component; i++) {
            c[i] = i < component ? v.getVersionComponent(i) : v.getVersionComponent(i) + 1;
        }
        return io.github.hronosin.miracle.opwgb.run.Versions.lowest(c);
    }

    record Interval(Version min, boolean minInclusive, Version max, boolean maxInclusive) implements VersionInterval {
        @Override
        public boolean isSemantic() {
            return (min == null || min instanceof SemanticVersion) && (max == null || max instanceof SemanticVersion);
        }

        @Override
        public Version getMin() {
            return min;
        }

        @Override
        public boolean isMinInclusive() {
            return minInclusive;
        }

        @Override
        public Version getMax() {
            return max;
        }

        @Override
        public boolean isMaxInclusive() {
            return maxInclusive;
        }
    }

    private static int cmp(Version a, Version b) {
        return a instanceof SemanticVersion x && b instanceof SemanticVersion ? x.compareTo(b)
                : a.getFriendlyString().compareTo(b.getFriendlyString());
    }

    /** The versions both let in; null if none. */
    static VersionInterval and(VersionInterval a, VersionInterval b) {
        if (a == null || b == null) {
            return null;
        }
        Version min;
        boolean minIn;
        if (a.getMin() == null || b.getMin() != null && cmp(b.getMin(), a.getMin()) > 0) {
            min = b.getMin();
            minIn = b.isMinInclusive();
        } else if (b.getMin() != null && cmp(b.getMin(), a.getMin()) == 0) {
            min = a.getMin();
            minIn = a.isMinInclusive() && b.isMinInclusive();
        } else {
            min = a.getMin();
            minIn = a.isMinInclusive();
        }
        Version max;
        boolean maxIn;
        if (a.getMax() == null || b.getMax() != null && cmp(b.getMax(), a.getMax()) < 0) {
            max = b.getMax();
            maxIn = b.isMaxInclusive();
        } else if (b.getMax() != null && cmp(b.getMax(), a.getMax()) == 0) {
            max = a.getMax();
            maxIn = a.isMaxInclusive() && b.isMaxInclusive();
        } else {
            max = a.getMax();
            maxIn = a.isMaxInclusive();
        }
        if (min != null && max != null) {
            int c = cmp(min, max);
            if (c > 0 || c == 0 && !(minIn && maxIn)) {
                return null;
            }
        }
        return new Interval(min, minIn, max, maxIn);
    }

    /** {@code a} with {@code b} added, overlapping ones merged, in order of their minimums. */
    static List<VersionInterval> or(Collection<VersionInterval> a, VersionInterval b) {
        List<VersionInterval> all = new ArrayList<>(a);
        if (b != null) {
            all.add(b);
        }
        all.sort((x, y) -> x.getMin() == null ? (y.getMin() == null ? 0 : -1) : y.getMin() == null ? 1 : cmp(x.getMin(), y.getMin()));
        List<VersionInterval> out = new ArrayList<>();
        for (VersionInterval i : all) {
            if (!out.isEmpty()) {
                VersionInterval last = out.getLast();
                boolean touches = last.getMax() == null || i.getMin() == null || cmp(i.getMin(), last.getMax()) < 0
                        || cmp(i.getMin(), last.getMax()) == 0 && (last.isMaxInclusive() || i.isMinInclusive());
                if (touches) {
                    boolean keepLast = last.getMax() == null || i.getMax() != null && (cmp(i.getMax(), last.getMax()) < 0
                            || cmp(i.getMax(), last.getMax()) == 0 && last.isMaxInclusive());
                    out.set(out.size() - 1, new Interval(last.getMin(), last.isMinInclusive(),
                            keepLast ? last.getMax() : i.getMax(), keepLast ? last.isMaxInclusive() : i.isMaxInclusive()));
                    continue;
                }
            }
            out.add(i);
        }
        return out;
    }

    /** What {@code i} leaves out. */
    static List<VersionInterval> not(VersionInterval i) {
        if (i == null) {
            return List.of(VersionInterval.INFINITE);
        }
        List<VersionInterval> out = new ArrayList<>();
        if (i.getMin() != null) {
            out.add(new Interval(null, false, i.getMin(), !i.isMinInclusive()));
        }
        if (i.getMax() != null) {
            out.add(new Interval(i.getMax(), !i.isMaxInclusive(), null, false));
        }
        return out;
    }
}
