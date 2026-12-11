package io.github.hronosin.miracle.opwgb.run;

import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.llamalad7.mixinextras.sugar.ref.LocalByteRef;
import com.llamalad7.mixinextras.sugar.ref.LocalCharRef;
import com.llamalad7.mixinextras.sugar.ref.LocalDoubleRef;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.llamalad7.mixinextras.sugar.ref.LocalLongRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.llamalad7.mixinextras.sugar.ref.LocalShortRef;

/**
 * The {@code LocalRef}s a handler gets for its {@code @Local}s: a local's value (boxed, as RGCT
 * hands it over) that the handler may set; once it's done, what it set goes back into the method.
 */
final class Refs {

    private Refs() {
    }

    /** One local's value, and whether the handler set it. */
    abstract static class Cell {
        Object value;
        boolean set;

        Cell(Object value) {
            this.value = value;
        }

        final void put(Object v) {
            value = v;
            set = true;
        }
    }

    /** A {@code kind} ({@code LocalRef}, {@code LocalIntRef}...) holding {@code value}. */
    static Cell of(String kind, Object value) {
        return switch (kind) {
            case "LocalRef" -> new Ref(value);
            case "LocalBooleanRef" -> new BooleanRef(value);
            case "LocalByteRef" -> new ByteRef(value);
            case "LocalCharRef" -> new CharRef(value);
            case "LocalShortRef" -> new ShortRef(value);
            case "LocalIntRef" -> new IntRef(value);
            case "LocalLongRef" -> new LongRef(value);
            case "LocalFloatRef" -> new FloatRef(value);
            case "LocalDoubleRef" -> new DoubleRef(value);
            default -> throw new IllegalStateException("OPWGB: no " + kind);
        };
    }

    static final class Ref extends Cell implements LocalRef<Object> {
        Ref(Object v) {
            super(v);
        }

        @Override
        public Object get() {
            return value;
        }

        @Override
        public void set(Object v) {
            put(v);
        }
    }

    static final class BooleanRef extends Cell implements LocalBooleanRef {
        BooleanRef(Object v) {
            super(v);
        }

        @Override
        public boolean get() {
            return (Boolean) value;
        }

        @Override
        public void set(boolean v) {
            put(v);
        }
    }

    static final class ByteRef extends Cell implements LocalByteRef {
        ByteRef(Object v) {
            super(v);
        }

        @Override
        public byte get() {
            return ((Number) value).byteValue();
        }

        @Override
        public void set(byte v) {
            put(v);
        }
    }

    static final class CharRef extends Cell implements LocalCharRef {
        CharRef(Object v) {
            super(v);
        }

        @Override
        public char get() {
            return (Character) value;
        }

        @Override
        public void set(char v) {
            put(v);
        }
    }

    static final class ShortRef extends Cell implements LocalShortRef {
        ShortRef(Object v) {
            super(v);
        }

        @Override
        public short get() {
            return ((Number) value).shortValue();
        }

        @Override
        public void set(short v) {
            put(v);
        }
    }

    static final class IntRef extends Cell implements LocalIntRef {
        IntRef(Object v) {
            super(v);
        }

        @Override
        public int get() {
            return ((Number) value).intValue();
        }

        @Override
        public void set(int v) {
            put(v);
        }
    }

    static final class LongRef extends Cell implements LocalLongRef {
        LongRef(Object v) {
            super(v);
        }

        @Override
        public long get() {
            return ((Number) value).longValue();
        }

        @Override
        public void set(long v) {
            put(v);
        }
    }

    static final class FloatRef extends Cell implements LocalFloatRef {
        FloatRef(Object v) {
            super(v);
        }

        @Override
        public float get() {
            return ((Number) value).floatValue();
        }

        @Override
        public void set(float v) {
            put(v);
        }
    }

    static final class DoubleRef extends Cell implements LocalDoubleRef {
        DoubleRef(Object v) {
            super(v);
        }

        @Override
        public double get() {
            return ((Number) value).doubleValue();
        }

        @Override
        public void set(double v) {
            put(v);
        }
    }
}
