package net.fabricmc.loader.api.metadata.version;

import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

/**
 * OPWGB's stand-in for Fabric's: a version predicate as {@code fabric.mod.json} writes one,
 * {@code ">=1.2 <2"}, {@code "1.20.x"}, {@code "*"}: its terms all hold. Libraries ask it whether
 * a mod's version fits (conditional-mixin's {@code @Condition(versionPredicates = ...)}).
 */
public interface VersionPredicate extends Predicate<Version> {
    Collection<? extends PredicateTerm> getTerms();

    VersionInterval getInterval();

    static VersionPredicate parse(String predicate) throws VersionParsingException {
        return Predicates.parse(predicate);
    }

    static Collection<VersionPredicate> parse(Collection<String> predicates) throws VersionParsingException {
        List<VersionPredicate> out = new ArrayList<>();
        for (String p : predicates) {
            out.add(parse(p));
        }
        return out;
    }

    interface PredicateTerm {
        VersionComparisonOperator getOperator();

        Version getReferenceVersion();
    }
}
