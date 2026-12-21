package org.spongepowered.asm.mixin.injection;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** A stand-in with the real one's name and shape, for compiling OPWGB's test mods; not Mixin's code. */
@Retention(RetentionPolicy.CLASS)
public @interface Slice {
    String id() default "";

    At from() default @At("HEAD");

    At to() default @At("TAIL");
}
