package io.github.hronosin.miracle.rgct;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The class's own method (since 1.40), on a default method of a graft for a translated mod
 * ({@link Rgct.ClassTarget#graftAsIs(Class)}): the class gets a method of that name and
 * descriptor that calls the default ({@code Graft.super.name(...)}), as Mixin merges a mixin's
 * method into its target. So it overrides what a superclass declares, and no interface's default
 * of that name can meet it; a subclass that declares it still overrides it. A class that declares
 * the method itself keeps its own. Two grafts on one class with the same one: the later is the
 * class's, as the later mixin's is under Mixin, which the log says.
 *
 * <p>Not for a mod's own graft ({@link Rgct.ClassTarget#graft(Class)}), whose default methods are
 * the interface's, as Java has them: a graft with it is refused.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Own {
}
