package test.shelf.off;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** What a mixin needs to apply, read off its class by the plugin, as conditional-mixin's @Restriction is. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Needs {
    /** A mod's id. */
    String value();

    /** Its versions, as fabric.mod.json writes them. */
    String versions() default "*";
}
