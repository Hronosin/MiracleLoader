package io.github.hronosin.miracle.horizon;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Only in Event Horizon's experimental channel, and not frozen: it may change or go away in any
 * release, unlike the rest of its API. Once it settles it moves to the stable channel, and this
 * mark goes away. A mod that uses it needs {@code depends = ["event-horizon@experimental"]}: the
 * stable channel doesn't have it.
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.PACKAGE, ElementType.CONSTRUCTOR, ElementType.FIELD})
public @interface Experimental {
}
