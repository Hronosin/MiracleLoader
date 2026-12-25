package io.github.hronosin.miracle.rgct;

import java.lang.constant.ClassDesc;
import java.util.ArrayList;
import java.util.List;

/**
 * A method's local variables at one spot, for a hook ({@link HookContext#local}) or a wrap
 * ({@code original.here()}, {@code modifyArg(call, n, (value, here) -> ...)}). Since 1.16 for
 * hooks, 1.17 for wraps and for setting.
 *
 * <p>Names come from the method's local variable table: real ones on 26.x, {@code $$0},
 * {@code $$1}... on obfuscated versions, where {@link #local(Class, int)} is the way.
 * Those the table doesn't name (a for-each loop's iterator) are {@code #slot}, {@code #5}, from
 * the method's frames (since 1.40): by name only, {@link #local(Class, int)} doesn't count them.
 */
public final class Here {

    private final Object[] values;      // the locals' values from offset on (before it: the arguments, for a hook)
    private final int offset;
    private final HookContext.Locals locals;
    private final String methodLabel;
    private final String noSet;          // why setting isn't possible here, or null

    Here(Object[] values, int offset, HookContext.Locals locals, String methodLabel, String noSet) {
        this.values = values;
        this.offset = offset;
        this.locals = locals;
        this.methodLabel = methodLabel;
        this.noSet = noSet;
    }

    /**
     * The local variable {@code name} (a parameter's name works too) as it is here, boxed. The
     * innermost, should a name repeat.
     */
    public Object local(String name) {
        return values[offset + byName(name)];
    }

    /**
     * The only local variable of {@code type} declared in the method body (parameters aside) that is
     * in scope here; {@code type} matches exactly, {@code float.class} for a {@code float}. More
     * than one: say which with {@link #local(Class, int)}.
     */
    public <T> T local(Class<T> type) {
        int count = count(type);
        if (count != 1) {
            throw new IllegalArgumentException(methodLabel + " has " + count + " local(s) of type " + type.getName()
                    + " here" + (count > 1 ? ": say which with local(type, n), n counted from 0 in the order they're declared" : "")
                    + ". In scope: " + String.join(", ", localNames()));
        }
        return local(type, 0);
    }

    /**
     * Local variable {@code n} (from 0, in the order the method declares them) of exactly
     * {@code type}, among those declared in the method body and in scope here. Mixin's
     * {@code @Local(ordinal = n)}.
     */
    @SuppressWarnings("unchecked")
    public <T> T local(Class<T> type, int n) {
        return (T) values[offset + byType(type, n)];
    }

    /**
     * The object whose method this is, where the call is made (since 1.21): for a wrapper or a
     * change, which otherwise sees only the call's values. Mixin's handlers have it as {@code this}.
     * Not in a static method, nor in a constructor before its {@code super(...)} (or {@code this(...)}),
     * where it isn't made yet (since 1.24 it is after).
     */
    public Object self() {
        int i = self(locals);
        if (i < 0) {
            throw new IllegalStateException(methodLabel + ": no self here: the method is static, or this is a constructor"
                    + " before its super(...)");
        }
        return values[offset + i];
    }

    /**
     * The method's own argument {@code n} (from 0, {@code this} not counted) as it is here, boxed
     * (since 1.21): for a wrapper, which otherwise sees only the call's values. Mixin's handlers
     * take them after the call's own.
     */
    public Object arg(int n) {
        int self = self(locals);
        int seen = 0;
        for (int i = 0; i < locals.params(); i++) {
            if (i != self && seen++ == n) {
                return values[offset + i];
            }
        }
        throw new IllegalArgumentException(methodLabel + " has no argument " + n + " here. In scope: "
                + String.join(", ", localNames()));
    }

    /** Where {@code this} rides among the locals, or -1. */
    private static int self(HookContext.Locals locals) {
        for (int i = 0; i < locals.params(); i++) {
            if (locals.names()[i].equals("this")) {
                return i;
            }
        }
        return -1;
    }

    /** The local variables in scope here, {@code name: type}, parameters first: for finding the one you want. */
    public List<String> localNames() {
        List<String> out = new ArrayList<>();
        int self = self(locals);
        for (int i = 0; i < locals.names().length; i++) {
            if (i == self) {
                continue;
            }
            out.add(locals.names()[i] + ": " + ClassDesc.ofDescriptor(locals.descriptors()[i]).displayName());
        }
        return out;
    }

    /**
     * Sets the local variable {@code name}: the method goes on with {@code value} in it, once the
     * hooks (or the wrapped call) are done. Only the method body's own locals: arguments are set
     * with {@link HookContext#setArg}. Not at a return, where the locals are about to vanish.
     * Mixin's {@code LocalRef.set}.
     */
    public void setLocal(String name, Object value) {
        set(byName(name), value);
    }

    /** {@link #setLocal(String, Object)}, for the local {@link #local(Class, int)} would read. */
    public <T> void setLocal(Class<T> type, int n, T value) {
        set(byType(type, n), value);
    }

    private void set(int i, Object value) {
        if (noSet != null) {
            throw new IllegalStateException(methodLabel + ": can't set a local here: " + noSet);
        }
        String name = locals.names()[i];
        if (i < locals.params()) {
            throw new IllegalArgumentException(methodLabel + ": '" + name + "' is a parameter: set it with setArg");
        }
        String desc = locals.descriptors()[i];
        if (!fits(desc, value)) {
            throw new IllegalArgumentException(methodLabel + ": local '" + name + "' is "
                    + ClassDesc.ofDescriptor(desc).displayName() + ", can't hold "
                    + (value == null ? "null" : value.getClass().getName()));
        }
        values[offset + i] = value;
    }

    /** Whether {@code value} can go into a local of {@code desc}: a primitive's box exactly, a reference's subtype (checked on the way back). */
    private static boolean fits(String desc, Object value) {
        return switch (desc) {
            case "Z" -> value instanceof Boolean;
            case "B" -> value instanceof Byte;
            case "C" -> value instanceof Character;
            case "S" -> value instanceof Short;
            case "I" -> value instanceof Integer;
            case "J" -> value instanceof Long;
            case "F" -> value instanceof Float;
            case "D" -> value instanceof Double;
            default -> true;
        };
    }

    private int byName(String name) {
        for (int i = locals.names().length - 1; i >= 0; i--) {
            if (locals.names()[i].equals(name)) {
                return i;
            }
        }
        throw new IllegalArgumentException(methodLabel + " has no local '" + name + "' here. In scope: "
                + String.join(", ", localNames()));
    }

    private int byType(Class<?> type, int n) {
        String desc = type.descriptorString();
        int seen = 0;
        for (int i = locals.params(); i < locals.names().length; i++) {
            if (locals.descriptors()[i].equals(desc) && !unnamed(i) && seen++ == n) {
                return i;
            }
        }
        throw new IllegalArgumentException(methodLabel + " has " + count(type) + " local(s) of type " + type.getName()
                + " here, asked for number " + n + ". In scope: " + String.join(", ", localNames()));
    }

    /** A local the table doesn't name ({@code #5}, since 1.40): by its name only, not counted by type. */
    private boolean unnamed(int i) {
        return locals.names()[i].startsWith("#");
    }

    private int count(Class<?> type) {
        int c = 0;
        for (int i = locals.params(); i < locals.names().length; i++) {
            if (locals.descriptors()[i].equals(type.descriptorString()) && !unnamed(i)) {
                c++;
            }
        }
        return c;
    }

    /** No locals: a spot without a local variable table, or one RGCT didn't see a hook read. */
    static IllegalStateException none(String methodLabel, String what) {
        return new IllegalStateException(methodLabel + ": no locals here" + (what == null ? "" : " (asked for " + what + ")")
                + ". Either the method has no local variable table, or RGCT didn't see this hook read locals: call"
                + " ctx.local(...) in the hook itself, or in a method of its own class.");
    }
}
