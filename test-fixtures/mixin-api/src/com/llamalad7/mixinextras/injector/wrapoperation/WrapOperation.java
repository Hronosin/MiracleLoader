package com.llamalad7.mixinextras.injector.wrapoperation;

import java.lang.annotation.ElementType;
import org.spongepowered.asm.mixin.injection.At;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A stand-in with the real one's name and shape, for compiling OPWGB's test mods; not Mixin's code. */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.METHOD})
public @interface WrapOperation {
    String[] method() default {};

    At[] at();
}
