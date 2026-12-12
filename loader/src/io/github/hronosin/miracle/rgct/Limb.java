package io.github.hronosin.miracle.rgct;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A limb: a graft's method that reaches into the game class it's grafted on, for one of its own
 * fields or methods, private ones included (since 1.15). The game sees it, and so does everyone
 * else: limbs are in the startup report and in {@code miracle.lock}.
 *
 * <pre>{@code
 * public interface Jumpy {
 *     @Limb(field = "net.minecraft.world.entity.LivingEntity#noJumpDelay")
 *     int my_mod$jumpDelay();
 *     @Limb(field = "net.minecraft.world.entity.LivingEntity#noJumpDelay")
 *     void my_mod$jumpDelay(int ticks);
 *
 *     @Limb(method = "net.minecraft.world.entity.LivingEntity#jumpOutOfFluid")
 *     void my_mod$swimUp(double speed);
 * }
 *
 * rgct.target("net.minecraft.world.entity.LivingEntity").graft(Jumpy.class);
 * // anywhere after: ((Jumpy) entity).my_mod$jumpDelay(0);
 * }</pre>
 *
 * <ul>
 *   <li>{@code field}: a getter ({@code T name()}) reads it, a setter ({@code void name(T)}) sets it;
 *       {@code T} is the field's type exactly. A final field can be read, not set.</li>
 *   <li>{@code method}: the method of that name with this method's parameters and return type,
 *       exactly; called as the class itself would call it (an override wins, as in Java).</li>
 *   <li>The class is the one the graft goes on, which must declare the member itself. Static ones
 *       are reached through any object of the class.</li>
 *   <li>{@code superMethod}: like {@code method}, but the superclasses' method, as {@code super.name(...)}
 *       calls it in the class: what a mixin's {@code super} calls become (since 1.24).</li>
 *   <li>Named after the mod, like every method of a graft ({@code my_mod$...}).</li>
 * </ul>
 *
 * <p>Not Mixin's {@code @Shadow}: that one finds out whether its member exists when the game is
 * already running, a game of Russian roulette. A limb is checked when its class loads, and one that
 * reaches for something the game doesn't have (another version, a typo) is reported then, by name:
 * a dead limb, which throws {@link NoSuchFieldError} or {@link NoSuchMethodError} if anyone pulls it.
 * No limbo.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Limb {

    /** {@code "net.minecraft.world.entity.LivingEntity#noJumpDelay"}: the class, {@code #}, the field. */
    String field() default "";

    /** {@code "net.minecraft.world.entity.LivingEntity#jumpOutOfFluid"}: the class, {@code #}, the method. */
    String method() default "";

    /**
     * {@code "net.minecraft.world.entity.player.Player#getName"}: the class, {@code #}, a method of
     * its superclasses, called as {@code super.getName()} in the class calls it, past the class's own
     * override (since 1.24). Checked when it's called, not when the class loads.
     */
    String superMethod() default "";
}
