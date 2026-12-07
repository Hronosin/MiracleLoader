package io.github.hronosin.miracle.rgct;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Henshin! (変身, "transform"): on a {@link Limb}'s setter of a {@code final} field, the field
 * transforms, stops being final, and the limb can set it (since 1.19). Mixin's {@code @Mutable}.
 *
 * <pre>{@code
 * @Limb(field = "net.minecraft.world.entity.player.Player#inventory")
 * @Henshin
 * void my_mod$inventory(Inventory inventory);
 * }</pre>
 *
 * <p>The class loads without {@code final} on that field, which the report says. A
 * {@code static final} constant that the game's code was compiled with (a number, a string) is
 * already copied into that code: setting it changes what's read through the field, not those copies.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Henshin {
}
