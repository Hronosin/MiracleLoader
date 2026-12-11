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
 */
final class Shares {

    private static final int CAP = 256;
    private static final ThreadLocal<Map<String, ArrayDeque<Map<String, Refs.Cell>>>> FRAMES = ThreadLocal.withInitial(HashMap::new);

    private Shares() {
    }

    static void enter(String method) {
        ArrayDeque<Map<String, Refs.Cell>> d = FRAMES.get().computeIfAbsent(method, k -> new ArrayDeque<>());
        if (d.size() >= CAP) {
            d.removeLast();
        }
        d.push(new HashMap<>());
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
