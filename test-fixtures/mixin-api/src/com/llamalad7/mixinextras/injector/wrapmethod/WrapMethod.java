package com.llamalad7.mixinextras.injector.wrapmethod;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A stand-in with the real one's name and shape, for compiling OPWGB's test mods; not Mixin's code. */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.METHOD})
public @interface WrapMethod {
    String[] method() default {};

    int require() default -1;
}
