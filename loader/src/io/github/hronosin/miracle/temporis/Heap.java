package io.github.hronosin.miracle.temporis;

import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Unsafe on the heap, without Unsafe: arrays through segments, objects through their fields.
 *
 * <p>An object's real layout is the JVM's secret now. So each class gets a layout made here: its
 * superclass's first, then its own instance fields, each aligned to its size, from offset 16. Old
 * code learns offsets from {@code objectFieldOffset} (answered in this layout) or by probing,
 * reading offsets one after another until a known value turns up (LWJGL finds a buffer's address
 * that way): a read where no field is reads 0, so probes walk on until they hit the field. A
 * reference read as a number reads its identity hash, so two buffers with different parents
 * differ there, as they would in memory.
 *
 * <p>Past the last field, real memory is the next object, and old probes do walk out there (LWJGL
 * 3.2 looks for a view buffer's parent until two buffers differ, and on a new JDK they only differ
 * past their end). So a read past the end reads something that differs from object to object, and
 * a write there (or into padding) writes nothing, where the real thing would have written over a
 * neighbour.
 *
 * <p>Fields of JDK classes ({@code java.nio}'s buffers) are only reachable with
 * {@code --add-opens=java.base/java.nio=ALL-UNNAMED}.
 */
final class Heap {

    static final int ADDRESS_SIZE = (int) java.lang.foreign.ValueLayout.ADDRESS.byteSize();
    /** What a reference takes in an array, so in a layout too: 4 with compressed pointers. */
    static final int REF_SIZE = constant("ARRAY_OBJECT_INDEX_SCALE");
    private static final int BYTE_BASE = constant("ARRAY_BYTE_BASE_OFFSET");
    private static final int INT_BASE = constant("ARRAY_INT_BASE_OFFSET");
    private static final int LONG_BASE = constant("ARRAY_LONG_BASE_OFFSET");
    private static final int CHAR_BASE = constant("ARRAY_CHAR_BASE_OFFSET");
    private static final int SHORT_BASE = constant("ARRAY_SHORT_BASE_OFFSET");
    private static final int FLOAT_BASE = constant("ARRAY_FLOAT_BASE_OFFSET");
    private static final int DOUBLE_BASE = constant("ARRAY_DOUBLE_BASE_OFFSET");
    private static final int BOOLEAN_BASE = constant("ARRAY_BOOLEAN_BASE_OFFSET");
    private static final int OBJECT_BASE = constant("ARRAY_OBJECT_BASE_OFFSET");

    private Heap() {
    }

    /** One of Unsafe's constants, which old code was told and still reads: reading them is no memory access. */
    private static int constant(String name) {
        try {
            return Class.forName("sun.misc.Unsafe").getField(name).getInt(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Machina Temporis: sun.misc.Unsafe has no " + name, e);
        }
    }

    // --- arrays ------------------------------------------------------------------------------

    /** A segment over a primitive array, or null for anything else. */
    static MemorySegment array(Object o) {
        return switch (o) {
            case byte[] a -> MemorySegment.ofArray(a);
            case int[] a -> MemorySegment.ofArray(a);
            case long[] a -> MemorySegment.ofArray(a);
            case char[] a -> MemorySegment.ofArray(a);
            case short[] a -> MemorySegment.ofArray(a);
            case float[] a -> MemorySegment.ofArray(a);
            case double[] a -> MemorySegment.ofArray(a);
            default -> null;
        };
    }

    static long base(Object array) {
        return base(array.getClass());
    }

    /** Where an array's elements start, as the old code was told. */
    static int base(Class<?> c) {
        if (c == byte[].class) return BYTE_BASE;
        if (c == int[].class) return INT_BASE;
        if (c == long[].class) return LONG_BASE;
        if (c == char[].class) return CHAR_BASE;
        if (c == short[].class) return SHORT_BASE;
        if (c == float[].class) return FLOAT_BASE;
        if (c == double[].class) return DOUBLE_BASE;
        if (c == boolean[].class) return BOOLEAN_BASE;
        if (c.isArray()) return OBJECT_BASE;
        throw new IllegalArgumentException("not an array class: " + c.getName());
    }

    // --- objects -----------------------------------------------------------------------------

    /** One field in a made-up layout; {@code problem} says why it can't be reached, if it can't. */
    record Slot(Field field, char kind, MethodHandle getter, MethodHandle setter, String problem) {
        Object read(Object o) {
            check();
            try {
                return getter.invoke(o);
            } catch (Throwable t) {
                throw new IllegalStateException("Machina Temporis: reading " + field, t);
            }
        }

        void write(Object o, Object value) {
            check();
            try {
                setter.invoke(o, value);
            } catch (Throwable t) {
                throw new IllegalStateException("Machina Temporis: writing " + field, t);
            }
        }

        private void check() {
            if (problem != null) {
                throw new UnsupportedOperationException("Machina Temporis can't reach " + field + ": " + problem);
            }
        }
    }

    record Layout(Slot[] byOffset, Map<Field, Long> offsets, int end) {
        Slot at(long offset) {
            return offset >= 0 && offset < byOffset.length ? byOffset[(int) offset] : null;
        }
    }

    private static final Layout EMPTY = new Layout(new Slot[0], Map.of(), 16);

    private static final ClassValue<Layout> LAYOUTS = new ClassValue<>() {
        @Override
        protected Layout computeValue(Class<?> c) {
            Layout sup = c.getSuperclass() == null ? EMPTY : get(c.getSuperclass());
            List<Field> own = new ArrayList<>();
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) {
                    own.add(f);
                }
            }
            if (own.isEmpty()) {
                return sup;
            }
            Map<Field, Long> offsets = new HashMap<>(sup.offsets());
            List<Slot> slots = new ArrayList<>(java.util.Arrays.asList(sup.byOffset()));
            int at = sup.end();
            for (Field f : own) {
                int size = size(f.getType());
                at = (at + size - 1) / size * size;
                while (slots.size() < at + size) {
                    slots.add(null);
                }
                slots.set(at, slot(f));
                offsets.put(f, (long) at);
                at += size;
            }
            return new Layout(slots.toArray(new Slot[0]), Map.copyOf(offsets), at);
        }
    };

    private static int size(Class<?> t) {
        if (t == long.class || t == double.class) return 8;
        if (t == int.class || t == float.class) return 4;
        if (t == short.class || t == char.class) return 2;
        if (t == byte.class || t == boolean.class) return 1;
        return REF_SIZE;
    }

    private static char kind(Class<?> t) {
        return t.isPrimitive() ? t.descriptorString().charAt(0) : 'L';
    }

    private static Slot slot(Field f) {
        try {
            f.setAccessible(true);
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            MethodHandle get = lookup.unreflectGetter(f).asType(java.lang.invoke.MethodType.methodType(Object.class, Object.class));
            MethodHandle set = lookup.unreflectSetter(f)
                    .asType(java.lang.invoke.MethodType.methodType(void.class, Object.class, Object.class));
            return new Slot(f, kind(f.getType()), get, set, null);
        } catch (RuntimeException | IllegalAccessException e) {
            String pkg = f.getDeclaringClass().getPackageName();
            String module = f.getDeclaringClass().getModule().getName();
            return new Slot(f, kind(f.getType()), null, null, module == null ? e.toString()
                    : "start the game with --add-opens=" + module + "/" + pkg + "=ALL-UNNAMED (" + e.getMessage() + ")");
        }
    }

    static long offset(Field f) {
        if (Modifier.isStatic(f.getModifiers())) {
            throw new UnsupportedOperationException("Machina Temporis: objectFieldOffset of a static field, " + f);
        }
        return LAYOUTS.get(f.getDeclaringClass()).offsets().get(f);
    }

    private static Slot slotAt(Object o, long offset) {
        return LAYOUTS.get(o.getClass()).at(offset);
    }

    /** A field's value as raw bits; 0 where no field is, and past the end something of this object's own. */
    private static long bits(Object o, long offset) {
        Layout layout = LAYOUTS.get(o.getClass());
        Slot s = layout.at(offset);
        if (s == null) {
            return offset >= layout.end() ? System.identityHashCode(o) * 31L + offset : 0;
        }
        Object v = s.read(o);
        return switch (s.kind()) {
            case 'J', 'I', 'S', 'B' -> ((Number) v).longValue();
            case 'D' -> Double.doubleToRawLongBits((Double) v);
            case 'F' -> Float.floatToRawIntBits((Float) v);
            case 'C' -> (Character) v;
            case 'Z' -> (Boolean) v ? 1 : 0;
            default -> v == null ? 0 : System.identityHashCode(v);
        };
    }

    static byte getByte(Object o, long offset) {
        return (byte) bits(o, offset);
    }

    static short getShort(Object o, long offset) {
        return (short) bits(o, offset);
    }

    static char getChar(Object o, long offset) {
        return (char) bits(o, offset);
    }

    static int getInt(Object o, long offset) {
        return (int) bits(o, offset);
    }

    static long getLong(Object o, long offset) {
        return bits(o, offset);
    }

    static float getFloat(Object o, long offset) {
        Slot s = slotAt(o, offset);
        return s != null && s.kind() == 'F' ? (Float) s.read(o) : Float.intBitsToFloat((int) bits(o, offset));
    }

    static double getDouble(Object o, long offset) {
        Slot s = slotAt(o, offset);
        return s != null && s.kind() == 'D' ? (Double) s.read(o) : Double.longBitsToDouble(bits(o, offset));
    }

    static Object getObject(Object o, long offset) {
        if (o == null) {
            throw new UnsupportedOperationException("Machina Temporis: Unsafe.getObject from an address");
        }
        if (o instanceof Object[] array) {
            return array[index(array, offset)];
        }
        Slot s = slotAt(o, offset);
        if (s == null) {
            return null;
        }
        if (s.kind() != 'L') {
            throw new UnsupportedOperationException("Machina Temporis: a reference read from " + s.field());
        }
        return s.read(o);
    }

    static void putObject(Object o, long offset, Object value) {
        if (o == null) {
            throw new UnsupportedOperationException("Machina Temporis: Unsafe.putObject to an address");
        }
        if (o instanceof Object[] array) {
            array[index(array, offset)] = value;
            return;
        }
        Slot s = slotAt(o, offset);
        if (s == null) {
            return;
        }
        if (s.kind() != 'L') {
            throw new UnsupportedOperationException("Machina Temporis: a reference written over " + s.field());
        }
        s.write(o, value);
    }

    private static int index(Object[] array, long offset) {
        return (int) ((offset - OBJECT_BASE) / REF_SIZE);
    }

    /** A primitive written to a field, converted to the field's own type. */
    private static void write(Object o, long offset, long bits, double real, boolean isReal) {
        Slot s = slotAt(o, offset);
        if (s == null) {
            return;
        }
        Object v = switch (s.kind()) {
            case 'J' -> bits;
            case 'I' -> (int) bits;
            case 'S' -> (short) bits;
            case 'B' -> (byte) bits;
            case 'C' -> (char) bits;
            case 'Z' -> bits != 0;
            case 'F' -> isReal ? (float) real : Float.intBitsToFloat((int) bits);
            case 'D' -> isReal ? real : Double.longBitsToDouble(bits);
            default -> throw new UnsupportedOperationException("Machina Temporis: a number written over the reference "
                    + s.field());
        };
        s.write(o, v);
    }

    static void put(Object o, long offset, byte v) {
        write(o, offset, v, 0, false);
    }

    static void put(Object o, long offset, short v) {
        write(o, offset, v, 0, false);
    }

    static void put(Object o, long offset, char v) {
        write(o, offset, v, 0, false);
    }

    static void put(Object o, long offset, int v) {
        write(o, offset, v, 0, false);
    }

    static void put(Object o, long offset, long v) {
        write(o, offset, v, 0, false);
    }

    static void put(Object o, long offset, float v) {
        write(o, offset, Float.floatToRawIntBits(v), v, true);
    }

    static void put(Object o, long offset, double v) {
        write(o, offset, Double.doubleToRawLongBits(v), v, true);
    }
}
