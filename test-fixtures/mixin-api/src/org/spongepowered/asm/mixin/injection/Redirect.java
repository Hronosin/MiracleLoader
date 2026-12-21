package org.spongepowered.asm.mixin.injection;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A stand-in with the real one's name and shape, for compiling OPWGB's test mods; not Mixin's code. */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.METHOD})
public @interface Redirect {
    String[] method() default {};

    Slice slice() default @Slice;

    At at();
}
