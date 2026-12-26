package io.github.hronosin.miracle.opwgb.run;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * MixinExtras' {@code @Share}: values a mixin's handlers share for one call of a method. Mixin
 * makes them a new local of the method; here each call of the method gets a frame (at its head),
 * which its returns drop. A frame per method and thread, nested as the calls nest. A call that
 * ends in an exception leaves its frame behind; the next call of the method makes its own, and
 * a method's frames are capped, so none piles up.
 *
 * <p>A {@code @WrapMethod} with {@code @Share}s (since 1.44) makes a frame around its handler, as
 * MixinExtras' {@code WrapMethodStage.Wrapper} allocates them in the method that replaces the
 * original. What its {@code Operation} calls (a wrapper inside it, then the body) gets a frame of
 * its own that has the wrapper's values in it: MixinExtras passes them down as arguments, and
 * a share none of those made is new at each level (the body's, at each call of the original). A
 * call of the method itself, from inside, starts afresh. Passing down is said just before the
 * Operation calls in ({@link #pass}) and taken by the first frame made after it ({@link #enter}).
 */
final class Shares {

    private static final int CAP = 256;
    private static final ThreadLocal<Map<String, ArrayDeque<Map<String, Refs.Cell>>>> FRAMES = ThreadLocal.withInitial(HashMap::new);
    /** A method's frame being passed down by an Operation, waiting for the level it calls to take it. */
    private static final ThreadLocal<Map<String, Map<String, Refs.Cell>>> PASSED = ThreadLocal.withInitial(HashMap::new);

    private Shares() {
    }

    static void enter(String method) {
        ArrayDeque<Map<String, Refs.Cell>> d = FRAMES.get().computeIfAbsent(method, k -> new ArrayDeque<>());
        if (d.size() >= CAP) {
            d.removeLast();
        }
        Map<String, Refs.Cell> from = PASSED.get().remove(method);
        d.push(from == null ? new HashMap<>() : new HashMap<>(from));
    }

    /** The values of this call's frame passed down to the level an Operation is about to call (a wrapper's, or the body's). */
    static void pass(String method) {
        ArrayDeque<Map<String, Refs.Cell>> d = FRAMES.get().get(method);
        if (d != null && !d.isEmpty()) {
            PASSED.get().put(method, d.peek());
        }
    }

    /** What the Operation passed down and nothing took (a level with no frame): gone once the call is back. */
    static void passed(String method) {
        PASSED.get().remove(method);
    }

    static void exit(String method) {
        ArrayDeque<Map<String, Refs.Cell>> d = FRAMES.get().get(method);
        if (d != null) {
            d.poll();
        }
    }

    /** The shared value {@code name} of this call of {@code method}, in a {@code kind}: its type's zero at first. */
    static Refs.Cell cell(String method, String name, String kind) {
        ArrayDeque<Map<String, Refs.Cell>> d = FRAMES.get().get(method);
        Map<String, Refs.Cell> frame = d == null || d.isEmpty() ? new HashMap<>() : d.peek();
        return frame.computeIfAbsent(name, k -> Refs.of(kind, zero(kind)));
    }

    private static Object zero(String kind) {
        return switch (kind) {
            case "LocalBooleanRef" -> false;
            case "LocalByteRef" -> (byte) 0;
            case "LocalCharRef" -> '\0';
            case "LocalShortRef" -> (short) 0;
            case "LocalIntRef" -> 0;
            case "LocalLongRef" -> 0L;
            case "LocalFloatRef" -> 0f;
            case "LocalDoubleRef" -> 0d;
            default -> null;
        };
    }
}
