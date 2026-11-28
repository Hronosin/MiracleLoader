package io.github.hronosin.miracle.temporis;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Machina Temporis' first anachronism: {@code sun.misc.Unsafe}'s memory access, written out with
 * {@code java.lang.foreign}. A new Java denies the old calls
 * ({@code --sun-misc-unsafe-memory-access=deny}, the default some day); old libraries (LWJGL's
 * {@code MemoryUtil}, in every Minecraft up to 26.2) still make them, and here each one becomes
 * the same access through the new API.
 *
 * <ul>
 *   <li>An address ({@code o == null}): one segment over all of memory, read and written
 *       unaligned in the platform's byte order, as {@code Unsafe} does.</li>
 *   <li>A primitive array: a segment over the array; offsets count from the array's base, as
 *       {@code Unsafe.ARRAY_*_BASE_OFFSET} says.</li>
 *   <li>Any other object: its fields, through {@link Heap}. The new API can't see an object's
 *       real layout, so each class gets a layout of its own making, and
 *       {@code objectFieldOffset} answers in it.</li>
 * </ul>
 *
 * <p>The methods take the {@code Unsafe} first, as the calls they replace pass it, and ignore it
 * (as an Object: nothing here names Unsafe, which is the point).
 */
public final class UnsafeMemory {

    static final ValueLayout.OfByte BYTE = ValueLayout.JAVA_BYTE;
    static final ValueLayout.OfShort SHORT = ValueLayout.JAVA_SHORT_UNALIGNED;
    static final ValueLayout.OfChar CHAR = ValueLayout.JAVA_CHAR_UNALIGNED;
    static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT_UNALIGNED;
    static final ValueLayout.OfLong LONG = ValueLayout.JAVA_LONG_UNALIGNED;
    static final ValueLayout.OfFloat FLOAT = ValueLayout.JAVA_FLOAT_UNALIGNED;
    static final ValueLayout.OfDouble DOUBLE = ValueLayout.JAVA_DOUBLE_UNALIGNED;

    /** All of memory, as Unsafe sees it: address = offset. Restricted, hence --enable-native-access. */
    @SuppressWarnings("restricted")
    static final MemorySegment ALL = MemorySegment.NULL.reinterpret(Long.MAX_VALUE);

    private UnsafeMemory() {
    }

    /** Unsafe's name and descriptor, and the method here that replaces it (types in {@link #TYPES}). */
    static final String[][] CALLS = {
            {"getByte", "(J)B", "peekByte"},
            {"putByte", "(JB)V", "pokeByte"},
            {"getByte", "(Ljava/lang/Object;J)B", "getByte"},
            {"putByte", "(Ljava/lang/Object;JB)V", "putByte"},
            {"getShort", "(J)S", "peekShort"},
            {"putShort", "(JS)V", "pokeShort"},
            {"getShort", "(Ljava/lang/Object;J)S", "getShort"},
            {"putShort", "(Ljava/lang/Object;JS)V", "putShort"},
            {"getChar", "(J)C", "peekChar"},
            {"putChar", "(JC)V", "pokeChar"},
            {"getChar", "(Ljava/lang/Object;J)C", "getChar"},
            {"putChar", "(Ljava/lang/Object;JC)V", "putChar"},
            {"getInt", "(J)I", "peekInt"},
            {"putInt", "(JI)V", "pokeInt"},
            {"getInt", "(Ljava/lang/Object;J)I", "getInt"},
            {"putInt", "(Ljava/lang/Object;JI)V", "putInt"},
            {"getLong", "(J)J", "peekLong"},
            {"putLong", "(JJ)V", "pokeLong"},
            {"getLong", "(Ljava/lang/Object;J)J", "getLong"},
            {"putLong", "(Ljava/lang/Object;JJ)V", "putLong"},
            {"getFloat", "(J)F", "peekFloat"},
            {"putFloat", "(JF)V", "pokeFloat"},
            {"getFloat", "(Ljava/lang/Object;J)F", "getFloat"},
            {"putFloat", "(Ljava/lang/Object;JF)V", "putFloat"},
            {"getDouble", "(J)D", "peekDouble"},
            {"putDouble", "(JD)V", "pokeDouble"},
            {"getDouble", "(Ljava/lang/Object;J)D", "getDouble"},
            {"putDouble", "(Ljava/lang/Object;JD)V", "putDouble"},
            {"getBoolean", "(Ljava/lang/Object;J)Z", "getBoolean"},
            {"putBoolean", "(Ljava/lang/Object;JZ)V", "putBoolean"},
            {"getObject", "(Ljava/lang/Object;J)Ljava/lang/Object;", "getObject"},
            {"putObject", "(Ljava/lang/Object;JLjava/lang/Object;)V", "putObject"},
            {"getAddress", "(J)J", "peekAddress"},
            {"putAddress", "(JJ)V", "pokeAddress"},
            {"copyMemory", "(JJJ)V", "copyMemory"},
            {"copyMemory", "(Ljava/lang/Object;JLjava/lang/Object;JJ)V", "copyMemoryAt"},
            {"setMemory", "(JJB)V", "setMemory"},
            {"setMemory", "(Ljava/lang/Object;JJB)V", "setMemoryAt"},
            {"objectFieldOffset", "(Ljava/lang/reflect/Field;)J", "objectFieldOffset"},
            {"arrayBaseOffset", "(Ljava/lang/Class;)I", "arrayBaseOffset"},
    };

    static final MethodType[] TYPES = {
            MethodType.methodType(byte.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, long.class, byte.class),
            MethodType.methodType(byte.class, Object.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, Object.class, long.class, byte.class),
            MethodType.methodType(short.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, long.class, short.class),
            MethodType.methodType(short.class, Object.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, Object.class, long.class, short.class),
            MethodType.methodType(char.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, long.class, char.class),
            MethodType.methodType(char.class, Object.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, Object.class, long.class, char.class),
            MethodType.methodType(int.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, long.class, int.class),
            MethodType.methodType(int.class, Object.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, Object.class, long.class, int.class),
            MethodType.methodType(long.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, long.class, long.class),
            MethodType.methodType(long.class, Object.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, Object.class, long.class, long.class),
            MethodType.methodType(float.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, long.class, float.class),
            MethodType.methodType(float.class, Object.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, Object.class, long.class, float.class),
            MethodType.methodType(double.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, long.class, double.class),
            MethodType.methodType(double.class, Object.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, Object.class, long.class, double.class),
            MethodType.methodType(boolean.class, Object.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, Object.class, long.class, boolean.class),
            MethodType.methodType(Object.class, Object.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, Object.class, long.class, Object.class),
            MethodType.methodType(long.class, Object.class, long.class),
            MethodType.methodType(void.class, Object.class, long.class, long.class),
            MethodType.methodType(void.class, Object.class, long.class, long.class, long.class),
            MethodType.methodType(void.class, Object.class, Object.class, long.class, Object.class, long.class, long.class),
            MethodType.methodType(void.class, Object.class, long.class, long.class, byte.class),
            MethodType.methodType(void.class, Object.class, Object.class, long.class, long.class, byte.class),
            MethodType.methodType(long.class, Object.class, java.lang.reflect.Field.class),
            MethodType.methodType(int.class, Object.class, Class.class),
    };

    static java.lang.invoke.MethodHandle handle(int i) throws ReflectiveOperationException {
        return MethodHandles.lookup().findStatic(UnsafeMemory.class, CALLS[i][2], TYPES[i]);
    }

    public static byte peekByte(Object u, long address) {
        return ALL.get(BYTE, address);
    }

    public static void pokeByte(Object u, long address, byte value) {
        ALL.set(BYTE, address, value);
    }

    public static byte getByte(Object u, Object o, long offset) {
        if (o == null) {
            return ALL.get(BYTE, offset);
        }
        MemorySegment array = Heap.array(o);
        return array != null ? array.get(BYTE, offset - Heap.base(o)) : Heap.getByte(o, offset);
    }

    public static void putByte(Object u, Object o, long offset, byte value) {
        if (o == null) {
            ALL.set(BYTE, offset, value);
            return;
        }
        MemorySegment array = Heap.array(o);
        if (array != null) {
            array.set(BYTE, offset - Heap.base(o), value);
        } else {
            Heap.put(o, offset, value);
        }
    }

    public static short peekShort(Object u, long address) {
        return ALL.get(SHORT, address);
    }

    public static void pokeShort(Object u, long address, short value) {
        ALL.set(SHORT, address, value);
    }

    public static short getShort(Object u, Object o, long offset) {
        if (o == null) {
            return ALL.get(SHORT, offset);
        }
        MemorySegment array = Heap.array(o);
        return array != null ? array.get(SHORT, offset - Heap.base(o)) : Heap.getShort(o, offset);
    }

    public static void putShort(Object u, Object o, long offset, short value) {
        if (o == null) {
            ALL.set(SHORT, offset, value);
            return;
        }
        MemorySegment array = Heap.array(o);
        if (array != null) {
            array.set(SHORT, offset - Heap.base(o), value);
        } else {
            Heap.put(o, offset, value);
        }
    }

    public static char peekChar(Object u, long address) {
        return ALL.get(CHAR, address);
    }

    public static void pokeChar(Object u, long address, char value) {
        ALL.set(CHAR, address, value);
    }

    public static char getChar(Object u, Object o, long offset) {
        if (o == null) {
            return ALL.get(CHAR, offset);
        }
        MemorySegment array = Heap.array(o);
        return array != null ? array.get(CHAR, offset - Heap.base(o)) : Heap.getChar(o, offset);
    }

    public static void putChar(Object u, Object o, long offset, char value) {
        if (o == null) {
            ALL.set(CHAR, offset, value);
            return;
        }
        MemorySegment array = Heap.array(o);
        if (array != null) {
            array.set(CHAR, offset - Heap.base(o), value);
        } else {
            Heap.put(o, offset, value);
        }
    }

    public static int peekInt(Object u, long address) {
        return ALL.get(INT, address);
    }

    public static void pokeInt(Object u, long address, int value) {
        ALL.set(INT, address, value);
    }

    public static int getInt(Object u, Object o, long offset) {
        if (o == null) {
            return ALL.get(INT, offset);
        }
        MemorySegment array = Heap.array(o);
        return array != null ? array.get(INT, offset - Heap.base(o)) : Heap.getInt(o, offset);
    }

    public static void putInt(Object u, Object o, long offset, int value) {
        if (o == null) {
            ALL.set(INT, offset, value);
            return;
        }
        MemorySegment array = Heap.array(o);
        if (array != null) {
            array.set(INT, offset - Heap.base(o), value);
        } else {
            Heap.put(o, offset, value);
        }
    }

    public static long peekLong(Object u, long address) {
        return ALL.get(LONG, address);
    }

    public static void pokeLong(Object u, long address, long value) {
        ALL.set(LONG, address, value);
    }

    public static long getLong(Object u, Object o, long offset) {
        if (o == null) {
            return ALL.get(LONG, offset);
        }
        MemorySegment array = Heap.array(o);
        return array != null ? array.get(LONG, offset - Heap.base(o)) : Heap.getLong(o, offset);
    }

    public static void putLong(Object u, Object o, long offset, long value) {
        if (o == null) {
            ALL.set(LONG, offset, value);
            return;
        }
        MemorySegment array = Heap.array(o);
        if (array != null) {
            array.set(LONG, offset - Heap.base(o), value);
        } else {
            Heap.put(o, offset, value);
        }
    }

    public static float peekFloat(Object u, long address) {
        return ALL.get(FLOAT, address);
    }

    public static void pokeFloat(Object u, long address, float value) {
        ALL.set(FLOAT, address, value);
    }

    public static float getFloat(Object u, Object o, long offset) {
        if (o == null) {
            return ALL.get(FLOAT, offset);
        }
        MemorySegment array = Heap.array(o);
        return array != null ? array.get(FLOAT, offset - Heap.base(o)) : Heap.getFloat(o, offset);
    }

    public static void putFloat(Object u, Object o, long offset, float value) {
        if (o == null) {
            ALL.set(FLOAT, offset, value);
            return;
        }
        MemorySegment array = Heap.array(o);
        if (array != null) {
            array.set(FLOAT, offset - Heap.base(o), value);
        } else {
            Heap.put(o, offset, value);
        }
    }

    public static double peekDouble(Object u, long address) {
        return ALL.get(DOUBLE, address);
    }

    public static void pokeDouble(Object u, long address, double value) {
        ALL.set(DOUBLE, address, value);
    }

    public static double getDouble(Object u, Object o, long offset) {
        if (o == null) {
            return ALL.get(DOUBLE, offset);
        }
        MemorySegment array = Heap.array(o);
        return array != null ? array.get(DOUBLE, offset - Heap.base(o)) : Heap.getDouble(o, offset);
    }

    public static void putDouble(Object u, Object o, long offset, double value) {
        if (o == null) {
            ALL.set(DOUBLE, offset, value);
            return;
        }
        MemorySegment array = Heap.array(o);
        if (array != null) {
            array.set(DOUBLE, offset - Heap.base(o), value);
        } else {
            Heap.put(o, offset, value);
        }
    }

    public static boolean getBoolean(Object u, Object o, long offset) {
        return getByte(u, o, offset) != 0;
    }

    public static void putBoolean(Object u, Object o, long offset, boolean value) {
        putByte(u, o, offset, value ? (byte) 1 : (byte) 0);
    }

    public static Object getObject(Object u, Object o, long offset) {
        return Heap.getObject(o, offset);
    }

    public static void putObject(Object u, Object o, long offset, Object value) {
        Heap.putObject(o, offset, value);
    }

    public static long peekAddress(Object u, long address) {
        return Heap.ADDRESS_SIZE == 8 ? ALL.get(LONG, address) : ALL.get(INT, address) & 0xFFFF_FFFFL;
    }

    public static void pokeAddress(Object u, long address, long value) {
        if (Heap.ADDRESS_SIZE == 8) {
            ALL.set(LONG, address, value);
        } else {
            ALL.set(INT, address, (int) value);
        }
    }

    public static void copyMemory(Object u, long from, long to, long bytes) {
        MemorySegment.copy(ALL, from, ALL, to, bytes);
    }

    public static void copyMemoryAt(Object u, Object src, long srcOffset, Object dst, long dstOffset, long bytes) {
        MemorySegment.copy(segment(src), srcOffset - base(src), segment(dst), dstOffset - base(dst), bytes);
    }

    public static void setMemory(Object u, long address, long bytes, byte value) {
        ALL.asSlice(address, bytes).fill(value);
    }

    public static void setMemoryAt(Object u, Object o, long offset, long bytes, byte value) {
        segment(o).asSlice(offset - base(o), bytes).fill(value);
    }

    public static long objectFieldOffset(Object u, java.lang.reflect.Field f) {
        return Heap.offset(f);
    }

    public static int arrayBaseOffset(Object u, Class<?> arrayClass) {
        return Heap.base(arrayClass);
    }

    private static MemorySegment segment(Object o) {
        if (o == null) {
            return ALL;
        }
        MemorySegment array = Heap.array(o);
        if (array == null) {
            throw new UnsupportedOperationException("Machina Temporis: Unsafe bulk memory on a " + o.getClass().getName()
                    + ", which is neither an address nor a primitive array");
        }
        return array;
    }

    private static long base(Object o) {
        return o == null ? 0 : Heap.base(o);
    }
}
