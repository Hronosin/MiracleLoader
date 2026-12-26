package io.github.hronosin.miracle.rgct;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * On a graft for a translated mod ({@link Rgct.ClassTarget#graftAsIs(Class)}), since 1.44: methods
 * ({@code name + descriptor}) of the interfaces it extends that the mod's abstract mixin never
 * declared, so its target class implements those interfaces without them, as under Mixin, which
 * says nothing about it (Iris's {@code MixinBufferBuilder} leaves three of its
 * {@code BlockSensitiveBufferBuilder}'s to nobody). RGCT doesn't warn that the class lacks these;
 * it still does for any other method an interface asks for, which the mixin did declare.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface LeftAbstract {
    String[] value();
}
