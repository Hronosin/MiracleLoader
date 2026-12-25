package io.github.hronosin.miracle.rgct;

/**
 * The shapes of a call RGCT can redirect, by arity: {@code CallN} for calls that return a value,
 * {@code DoN} for void ones. For an instance method the receiver is the first argument, so
 * {@code Foo::bar} with one parameter is a {@code Call2<Foo, A, R>}. Up to nine, receiver included;
 * a wrap of a call of more takes them all in one array ({@link WrapCallMany}, since 1.43).
 *
 * <p>Both sides of {@link Rgct.MethodTarget#redirect} have the same shape, so the compiler checks
 * that the replacement fits the call: it takes what the call passes, and its result goes where the
 * call's did. A replacement may take wider types or return a narrower one; one that returns
 * {@code Object} where the call returned something else is cast when it runs.
 *
 * <pre>{@code
 * rgct.target("net.minecraft.client.renderer.LevelRenderer")
 *     .method("extractSectionDrawGroups")
 *     .redirect(ChunkSectionLayer::values, MyMod::layers);   // MyMod.layers() returns ChunkSectionLayer[]
 * }</pre>
 *
 * <p>Write both sides as method references, or the call as a lambda making exactly that call. RGCT
 * reads them by name as the mod class loads (see {@link Rgct.MethodTarget#redirect}), so naming
 * game classes here loads none of them early.
 */
public final class Redirect {

    private Redirect() {
    }

    @FunctionalInterface
    public interface Call0<R> {
        R call();

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Call1<A, R> {
        R call(A a);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Call2<A, B, R> {
        R call(A a, B b);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Call3<A, B, C, R> {
        R call(A a, B b, C c);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Call4<A, B, C, D, R> {
        R call(A a, B b, C c, D d);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Call5<A, B, C, D, E, R> {
        R call(A a, B b, C c, D d, E e);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Call6<A, B, C, D, E, F, R> {
        R call(A a, B b, C c, D d, E e, F f);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Call7<A, B, C, D, E, F, G, R> {
        R call(A a, B b, C c, D d, E e, F f, G g);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Call8<A, B, C, D, E, F, G, H, R> {
        R call(A a, B b, C c, D d, E e, F f, G g, H h);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Call9<A, B, C, D, E, F, G, H, I, R> {
        R call(A a, B b, C c, D d, E e, F f, G g, H h, I i);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Do0 {
        void call();

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Do1<A> {
        void call(A a);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Do2<A, B> {
        void call(A a, B b);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Do3<A, B, C> {
        void call(A a, B b, C c);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Do4<A, B, C, D> {
        void call(A a, B b, C c, D d);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Do5<A, B, C, D, E> {
        void call(A a, B b, C c, D d, E e);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Do6<A, B, C, D, E, F> {
        void call(A a, B b, C c, D d, E e, F f);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Do7<A, B, C, D, E, F, G> {
        void call(A a, B b, C c, D d, E e, F f, G g);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Do8<A, B, C, D, E, F, G, H> {
        void call(A a, B b, C c, D d, E e, F f, G g, H h);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    @FunctionalInterface
    public interface Do9<A, B, C, D, E, F, G, H, I> {
        void call(A a, B b, C c, D d, E e, F f, G g, H h, I i);

        /**
         * Where a wrapper's {@code original} is called from (since 1.17): the method's local variables
         * there, to read and set. Only a wrapper's original knows; anything else throws.
         */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    // --- wrappers (since 1.14): the call's values, then the call itself as "original" -------------

    /**
     * Wraps a call that returns a value ({@link Rgct.MethodTarget#wrap}): gets what the call gets
     * and the call itself, {@code original}, to make once, never, or with other values. The number
     * is the call's: a {@code WrapCall1} wraps a {@code Call1}.
     */
    @FunctionalInterface
    public interface WrapCall0<R> {
        R call(Call0<R> original);
    }

    @FunctionalInterface
    public interface WrapCall1<A, R> {
        R call(A a, Call1<A, R> original);
    }

    @FunctionalInterface
    public interface WrapCall2<A, B, R> {
        R call(A a, B b, Call2<A, B, R> original);
    }

    @FunctionalInterface
    public interface WrapCall3<A, B, C, R> {
        R call(A a, B b, C c, Call3<A, B, C, R> original);
    }

    @FunctionalInterface
    public interface WrapCall4<A, B, C, D, R> {
        R call(A a, B b, C c, D d, Call4<A, B, C, D, R> original);
    }

    @FunctionalInterface
    public interface WrapCall5<A, B, C, D, E, R> {
        R call(A a, B b, C c, D d, E e, Call5<A, B, C, D, E, R> original);
    }

    @FunctionalInterface
    public interface WrapCall6<A, B, C, D, E, F, R> {
        R call(A a, B b, C c, D d, E e, F f, Call6<A, B, C, D, E, F, R> original);
    }

    @FunctionalInterface
    public interface WrapCall7<A, B, C, D, E, F, G, R> {
        R call(A a, B b, C c, D d, E e, F f, G g, Call7<A, B, C, D, E, F, G, R> original);
    }

    @FunctionalInterface
    public interface WrapCall8<A, B, C, D, E, F, G, H, R> {
        R call(A a, B b, C c, D d, E e, F f, G g, H h, Call8<A, B, C, D, E, F, G, H, R> original);
    }

    @FunctionalInterface
    public interface WrapCall9<A, B, C, D, E, F, G, H, I, R> {
        R call(A a, B b, C c, D d, E e, F f, G g, H h, I i, Call9<A, B, C, D, E, F, G, H, I, R> original);
    }

    /** {@link WrapCall0}'s kind for a call that returns nothing ({@link Rgct.MethodTarget#wrapVoid}). */
    @FunctionalInterface
    public interface WrapDo0 {
        void call(Do0 original);
    }

    @FunctionalInterface
    public interface WrapDo1<A> {
        void call(A a, Do1<A> original);
    }

    @FunctionalInterface
    public interface WrapDo2<A, B> {
        void call(A a, B b, Do2<A, B> original);
    }

    @FunctionalInterface
    public interface WrapDo3<A, B, C> {
        void call(A a, B b, C c, Do3<A, B, C> original);
    }

    @FunctionalInterface
    public interface WrapDo4<A, B, C, D> {
        void call(A a, B b, C c, D d, Do4<A, B, C, D> original);
    }

    @FunctionalInterface
    public interface WrapDo5<A, B, C, D, E> {
        void call(A a, B b, C c, D d, E e, Do5<A, B, C, D, E> original);
    }

    @FunctionalInterface
    public interface WrapDo6<A, B, C, D, E, F> {
        void call(A a, B b, C c, D d, E e, F f, Do6<A, B, C, D, E, F> original);
    }

    @FunctionalInterface
    public interface WrapDo7<A, B, C, D, E, F, G> {
        void call(A a, B b, C c, D d, E e, F f, G g, Do7<A, B, C, D, E, F, G> original);
    }

    @FunctionalInterface
    public interface WrapDo8<A, B, C, D, E, F, G, H> {
        void call(A a, B b, C c, D d, E e, F f, G g, H h, Do8<A, B, C, D, E, F, G, H> original);
    }

    @FunctionalInterface
    public interface WrapDo9<A, B, C, D, E, F, G, H, I> {
        void call(A a, B b, C c, D d, E e, F f, G g, H h, I i, Do9<A, B, C, D, E, F, G, H, I> original);
    }

    /**
     * A call of any number of values, all in one array (since 1.43): a wrapper's original where the
     * call takes more than nine ({@link Rgct.MethodTarget#wrapMany}). The receiver, if any, first.
     */
    @FunctionalInterface
    public interface CallMany<R> {
        R call(Object... values);

        /** {@link Call0#here()}: where a wrapper's original is called from. */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    /** {@link CallMany} for a call that returns nothing. */
    @FunctionalInterface
    public interface DoMany {
        void call(Object... values);

        /** {@link Call0#here()}: where a wrapper's original is called from. */
        default Here here() {
            throw new IllegalStateException("only a wrapper's original knows where it's called from");
        }
    }

    /**
     * A wrapper of a call of any number of values (since 1.43, {@link Rgct.MethodTarget#wrapMany}):
     * the call's values in one array, its receiver first, and the original to make the call with.
     */
    @FunctionalInterface
    public interface WrapCallMany<R> {
        R call(Object[] values, CallMany<R> original);
    }

    /** {@link WrapCallMany} for a call that returns nothing ({@link Rgct.MethodTarget#wrapManyVoid}). */
    @FunctionalInterface
    public interface WrapDoMany {
        void call(Object[] values, DoMany original);
    }

    /**
     * Changes one value on its way: an argument of a call ({@link Rgct.MethodTarget#modifyArg}) or
     * what it returned ({@link Rgct.MethodTarget#modifyResult}).
     */
    @FunctionalInterface
    public interface Modify<T> {
        T modify(T value);
    }

    /**
     * {@link Modify} that also sees the method's local variables where the call is made (since
     * 1.17): {@code modifyArg(call, n, (value, here) -> ...)}. Mixin's {@code @ModifyArg} with
     * {@code @Local}.
     */
    @FunctionalInterface
    public interface ModifyHere<T> {
        T modify(T value, Here here);
    }
}
