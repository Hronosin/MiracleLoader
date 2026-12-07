package io.github.hronosin.miracle.rgct;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Ab ovo, "from the egg": where a graft's field starts (since 1.19). A default method of the graft,
 * taking nothing and returning the field's type, named in {@code value} by its accessors' name;
 * without one, a field starts at 0, false or null, as Java's do.
 *
 * <pre>{@code
 * public interface Counted {
 *     int jump_counter$jumps();
 *     void jump_counter$jumps(int jumps);
 *
 *     @AbOvo("jump_counter$jumps")
 *     default int jump_counter$firstJumps() {
 *         return 3;
 *     }
 * }
 * }</pre>
 *
 * <p>The egg hatches the first time the field is read, unless something sowed the field before
 * that: no constructor of the game's is touched, and objects made before the graft (none, mostly)
 * get it too. Mixin copies a field's initializer into every constructor instead.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface AbOvo {

    /** The field's accessors' name, the mod's prefix and all: {@code "jump_counter$jumps"}. */
    String value();
}
