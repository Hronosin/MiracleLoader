package io.github.hronosin.miracle.rgct;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Nomen est omen: a graft's field's own name in the class (since 1.23), on its getter or setter.
 * Without it the field is named as its accessors; with it, code that finds the field by reflection
 * ({@code getDeclaredField}) finds it by this name, as it finds a Mixin field by the mixin's, and
 * the field is public, so that code can reach it without {@code setAccessible}.
 *
 * <pre>{@code
 * @Nomen("jump_counter$jumps")
 * int jump_counter$jumpsSoFar();
 * void jump_counter$jumpsSoFar(int jumps);
 * }</pre>
 *
 * <p>A mod's own graft names it with the mod's prefix too. If the class already has a field of
 * that name (its own, or another graft's), the field keeps its accessors' name, which the log says.
 * Reflection reads the field as it is: an {@link AbOvo} egg hatches only through the getter.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Nomen {

    /** The field's name in the class. */
    String value();
}
