package com.llamalad7.mixinextras.expression;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** {@link Definition}s, repeated. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Definitions {
    Definition[] value();
}
