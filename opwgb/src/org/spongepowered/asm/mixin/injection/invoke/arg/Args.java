package org.spongepowered.asm.mixin.injection.invoke.arg;

/**
 * OPWGB's stand-in for Mixin's: a call's arguments, all at once, for an {@code @ModifyArgs}
 * handler to read and change before the call is made. Not Mixin's code.
 */
public abstract class Args {

    protected final Object[] values;

    protected Args(Object[] values) {
        this.values = values;
    }

    public int size() {
        return values.length;
    }

    @SuppressWarnings("unchecked")
    public <T> T get(int index) {
        return (T) values[index];
    }

    public abstract <T> void set(int index, T value);

    public abstract void setAll(Object... values);
}
