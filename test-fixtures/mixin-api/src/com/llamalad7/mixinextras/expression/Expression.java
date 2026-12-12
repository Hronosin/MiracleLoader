package com.llamalad7.mixinextras.expression;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A stand-in for MixinExtras' {@code @Expression}: Java-like code an injection's {@code @At("MIXINEXTRAS:EXPRESSION")} finds. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
@Repeatable(Expressions.class)
public @interface Expression {
    String[] value();

    String id() default "";
}
