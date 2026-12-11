package org.spongepowered.asm.mixin.injection;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A stand-in with the real one's name and shape, for compiling OPWGB's test mods; not Mixin's code. */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.METHOD})
public @interface Inject {
    String[] method() default {};

    At[] at();

    boolean cancellable() default false;

    int require() default -1;

    org.spongepowered.asm.mixin.injection.callback.LocalCapture locals() default org.spongepowered.asm.mixin.injection.callback.LocalCapture.NO_CAPTURE;
}
