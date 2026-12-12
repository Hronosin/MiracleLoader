package org.spongepowered.asm.mixin.injection;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A stand-in with the real one's name and shape, for compiling OPWGB's test mods; not Mixin's code. */
@Retention(RetentionPolicy.RUNTIME)
@Target({})
public @interface Constant {
    boolean nullValue() default false;

    int intValue() default 0;

    float floatValue() default 0.0F;

    long longValue() default 0L;

    double doubleValue() default 0.0;

    String stringValue() default "";

    Class<?> classValue() default Object.class;

    int ordinal() default -1;
}
