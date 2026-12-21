package org.spongepowered.asm.mixin.injection;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** A stand-in with the real one's name and shape, for compiling OPWGB's test mods; not Mixin's code. */
@Retention(RetentionPolicy.CLASS)
public @interface At {
    String value();

    String target() default "";

    int ordinal() default -1;

    int opcode() default -1;

    String[] args() default {};

    String slice() default "";

    Shift shift() default Shift.NONE;

    int by() default 0;

    enum Shift {
        NONE, BEFORE, AFTER, BY
    }
}
