package com.llamalad7.mixinextras.expression;

import com.llamalad7.mixinextras.sugar.Local;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A stand-in for MixinExtras' {@code @Definition}: what a name in an {@link Expression} is. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
@Repeatable(Definitions.class)
public @interface Definition {
    String id();

    String[] method() default {};

    String[] field() default {};

    Class<?>[] type() default {};

    Local[] local() default {};
}
