package io.github.hronosin.miracle.rgct;

import java.util.ArrayList;
import java.util.List;

/**
 * What an intercepting hook sees, and the effects it asks for.
 *
 * <h2>Layers</h2>
 * Hooks don't change the game directly. Every hook on a method sees the same snapshot (the
 * arguments and return value as vanilla produced them) and declares <em>effects</em>. Once all
 * hooks have run, RGCT merges the effects by fixed rules and applies the result once:
 *
 * <ol>
 *   <li><b>set</b> replaces the base value. Several mods may set it only if they agree, or if one
 *       has a higher {@code priority}. Otherwise: a conflict error naming both mods.</li>
 *   <li><b>addTo</b> amounts are summed onto the base.</li>
 *   <li><b>multiply</b> factors are all multiplied in.</li>
 *   <li><b>clamp</b> ranges are intersected and applied last.</li>
 *   <li><b>cancel</b> (at the head) wins if any mod asks for it.</li>
 * </ol>
 *
 * So the result never depends on which mod happens to load first: two mods that multiply jump
 * power by 1.5 and 2 give 3x, whatever their order.
 *
 * <p>Primitive values travel boxed: an {@code int} argument is an {@link Integer}, a
 * {@code float} return value is a {@link Float}. Java's casts unbox them:
 * {@code (float) ctx.returnValue()}. {@code set} needs exactly the right box type;
 * {@code addTo}/{@code multiply}/{@code clamp} take any {@link Number}. Integral results are
 * rounded to the nearest value.
 */
public final class HookContext {

    enum Op { SET, ADD, MULTIPLY, CLAMP, CANCEL }

    /** One requested change. {@code slot} is an argument index or {@link #RETURN}. */
    record Effect(Op op, int slot, Object a, Object b, int hookId, String modId, int priority) {
    }

    static final int RETURN = -1;

    /**
     * The method's local variables at one spot (since 1.16), from its local variable table: names,
     * descriptors, and how many of them come first as the method's parameters. Their values ride
     * in the arguments array, after the arguments.
     */
    record Locals(String[] names, String[] descriptors, int params) {
    }

    private final Object self;
    private final Object[] args;
    private final String argKinds;
    private final char returnKind;
    private final boolean atHead;
    private final Object returnValue;
    private final String methodLabel;
    private final Locals locals;

    /** Null until a hook asks for something the lane below can't hold: most hooks only look. */
    private List<Effect> effects;

    /**
     * The lane: additions and factors for one slot (the first one a hook adds to or multiplies),
     * kept as two numbers instead of a list. Sums and products don't care about order and never
     * conflict, so nothing about who asked is needed; they are summed and multiplied in the order
     * they were asked for, exactly as from the list. With nothing else asked for, merging needs
     * no allocation at all, and the JIT can drop the context entirely.
     */
    static final int NO_SLOT = Integer.MIN_VALUE;
    private int laneSlot = NO_SLOT;
    private double laneAdd;
    private double laneMul = 1;

    /**
     * The decision: the first set or cancel, while it's the only one and nothing else went to the
     * list. Priorities and agreement only matter between two of them; the moment there's a
     * second (or the list starts for any reason) it goes to the list first, where it would have
     * been, and everything is merged the full way.
     */
    private Op decision;
    private int decisionSlot;
    private Object decisionValue;
    private int decisionHook;
    private String decisionMod;
    private int decisionPriority;

    private int hookId = -1;
    private String modId = "?";
    private int priority;

    HookContext(Object self, Object[] args, String argKinds, char returnKind, boolean atHead,
                Object returnValue, String methodLabel) {
        this(self, args, argKinds, returnKind, atHead, returnValue, methodLabel, null);
    }

    HookContext(Object self, Object[] args, String argKinds, char returnKind, boolean atHead,
                Object returnValue, String methodLabel, Locals locals) {
        this.locals = locals;
        this.self = self;
        this.args = args;
        this.argKinds = argKinds;
        this.returnKind = returnKind;
        this.atHead = atHead;
        this.returnValue = returnValue;
        this.methodLabel = methodLabel;
    }

    /** Every effect asked for so far; empty when no hook asked for anything. */
    List<Effect> effects() {
        return effects == null ? List.of() : effects;
    }

    boolean hasEffects() {
        return effects != null || laneSlot != NO_SLOT || decision != null;
    }

    /** True when every effect asked for is in the lane and the decision. */
    boolean onlyLanes() {
        return effects == null;
    }

    /** SET, CANCEL, or null; only while {@link #onlyLanes()}. */
    Op decision() {
        return decision;
    }

    int decisionSlot() {
        return decisionSlot;
    }

    Object decisionValue() {
        return decisionValue;
    }

    int laneSlot() {
        return laneSlot;
    }

    double laneAdd() {
        return laneAdd;
    }

    double laneMul() {
        return laneMul;
    }

    /** Called by the dispatcher before each hook, so effects know whose they are. */
    void enter(int hookId, String modId, int priority) {
        this.hookId = hookId;
        this.modId = modId;
        this.priority = priority;
    }

    // --- the snapshot ---------------------------------------------------------------------------

    /**
     * The object the method was called on; {@code null} for static methods, and at the head of a
     * constructor (it isn't made yet).
     */
    public Object self() {
        return self;
    }

    public int argCount() {
        return argKinds.length();
    }

    /** Argument {@code i} (0-based, {@code this} not counted), as the method received it. */
    public Object arg(int i) {
        checkIndex(i);
        return args[i];
    }

    // --- locals (since 1.16) -----------------------------------------------------------------------

    /**
     * The local variable {@code name} (a parameter's name works too) as it is at this spot, boxed
     * like an argument. Names come from the method's local variable table: real ones on 26.x,
     * {@code $$0}, {@code $$1}... on obfuscated versions, where {@link #local(Class, int)} is the way.
     * Read only: a hook can't change a local.
     *
     * <pre>{@code
     * .interceptCall(Rgct.call(...), ctx -> log((float) ctx.local("absorbedDamage")))
     * }</pre>
     */
    public Object local(String name) {
        Locals l = requireLocals(name);
        for (int i = l.names().length - 1; i >= 0; i--) {     // the innermost first, should a name repeat
            if (l.names()[i].equals(name)) {
                return args[argKinds.length() + i];
            }
        }
        throw new IllegalArgumentException(methodLabel + " has no local '" + name + "' here. In scope: "
                + String.join(", ", localNames()));
    }

    /**
     * The only local variable of {@code type} declared in the method body (parameters aside) that is
     * in scope here; {@code type} matches exactly, {@code float.class} for a {@code float}. More
     * than one: say which with {@link #local(Class, int)}.
     */
    public <T> T local(Class<T> type) {
        Locals l = requireLocals(type.getName());
        int count = count(l, type);
        if (count != 1) {
            throw new IllegalArgumentException(methodLabel + " has " + count + " local(s) of type " + type.getName()
                    + " here" + (count > 1 ? ": say which with local(type, n), n counted from 0 in the order they're declared" : "")
                    + ". In scope: " + String.join(", ", localNames()));
        }
        return local(type, 0);
    }

    /**
     * Local variable {@code n} (from 0, in the order the method declares them) of exactly
     * {@code type}, among those declared in the method body and in scope here. Works with
     * obfuscated names, since types are translated when the mod is baked. Mixin's
     * {@code @Local(ordinal = n)}.
     */
    @SuppressWarnings("unchecked")
    public <T> T local(Class<T> type, int n) {
        Locals l = requireLocals(type.getName());
        String desc = type.descriptorString();
        int seen = 0;
        for (int i = l.params(); i < l.names().length; i++) {
            if (l.descriptors()[i].equals(desc) && seen++ == n) {
                return (T) args[argKinds.length() + i];
            }
        }
        throw new IllegalArgumentException(methodLabel + " has " + count(l, type) + " local(s) of type " + type.getName()
                + " here, asked for number " + n + ". In scope: " + String.join(", ", localNames()));
    }

    /** The local variables in scope here, {@code name: type}, parameters first: for finding the one you want. */
    public List<String> localNames() {
        Locals l = requireLocals(null);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.names().length; i++) {
            out.add(l.names()[i] + ": " + java.lang.constant.ClassDesc.ofDescriptor(l.descriptors()[i]).displayName());
        }
        return out;
    }

    private static int count(Locals l, Class<?> type) {
        int c = 0;
        for (int i = l.params(); i < l.names().length; i++) {
            if (l.descriptors()[i].equals(type.descriptorString())) {
                c++;
            }
        }
        return c;
    }

    private Locals requireLocals(String what) {
        if (locals == null) {
            throw new IllegalStateException(methodLabel + ": no locals here" + (what == null ? "" : " (asked for " + what + ")")
                    + ". Either the method has no local variable table, or RGCT didn't see this hook read locals: call"
                    + " ctx.local(...) in the hook itself, or in a method of its own class.");
        }
        return locals;
    }

    /** True at the method head, false at a return. */
    public boolean isHead() {
        return atHead;
    }

    /** The value vanilla is about to return, before any mod's effects. Only at a return. */
    public Object returnValue() {
        if (atHead) {
            throw new IllegalStateException(methodLabel + ": there is no return value at the head yet. "
                    + "Use interceptReturn, or cancel(value) to return early.");
        }
        return returnValue;
    }

    // --- effects on arguments (head only) --------------------------------------------------------

    /** Replaces argument {@code i}. */
    public void setArg(int i, Object value) {
        requireHead("setArg");
        checkIndex(i);
        checkType(argKinds.charAt(i), value, "argument " + i);
        decide(Op.SET, i, value);
    }

    /** Adds {@code amount} to numeric argument {@code i}. Stacks with other mods. */
    public void addToArg(int i, Number amount) {
        requireHead("addToArg");
        checkIndex(i);
        requireNumeric(argKinds.charAt(i), "argument " + i, amount);
        lane(Op.ADD, i, amount);
    }

    /** Multiplies numeric argument {@code i} by {@code factor}. Stacks with other mods. */
    public void multiplyArg(int i, Number factor) {
        requireHead("multiplyArg");
        checkIndex(i);
        requireNumeric(argKinds.charAt(i), "argument " + i, factor);
        lane(Op.MULTIPLY, i, factor);
    }

    /** Keeps numeric argument {@code i} within [min, max]; either bound may be null. */
    public void clampArg(int i, Number min, Number max) {
        requireHead("clampArg");
        checkIndex(i);
        checkClamp(argKinds.charAt(i), "argument " + i, min, max);
        add(Op.CLAMP, i, min, max);
    }

    // --- effects on the return value (return only) ------------------------------------------------

    /** Replaces the return value. */
    public void setReturnValue(Object value) {
        requireReturn("setReturnValue");
        checkType(returnKind, value, "return value");
        decide(Op.SET, RETURN, value);
    }

    /** Adds {@code amount} to a numeric return value. Stacks with other mods. */
    public void addToReturnValue(Number amount) {
        requireReturn("addToReturnValue");
        requireNumeric(returnKind, "return value", amount);
        lane(Op.ADD, RETURN, amount);
    }

    /** Multiplies a numeric return value by {@code factor}. Stacks with other mods. */
    public void multiplyReturnValue(Number factor) {
        requireReturn("multiplyReturnValue");
        requireNumeric(returnKind, "return value", factor);
        lane(Op.MULTIPLY, RETURN, factor);
    }

    /** Keeps a numeric return value within [min, max]; either bound may be null. */
    public void clampReturnValue(Number min, Number max) {
        requireReturn("clampReturnValue");
        checkClamp(returnKind, "return value", min, max);
        add(Op.CLAMP, RETURN, min, max);
    }

    // --- cancelling (head only) -----------------------------------------------------------------

    /**
     * Skips a void method. If any mod cancels, the method doesn't run. A constructor can't be
     * skipped (the object would be left half made): there it throws.
     */
    public void cancel() {
        requireHead("cancel");
        refuseConstructor();
        if (returnKind != 'V') {
            throw new IllegalStateException(methodLabel + " returns a value: use cancel(value)");
        }
        decide(Op.CANCEL, RETURN, null);
    }

    /**
     * Skips the method and returns {@code value} instead. If several mods cancel with different
     * values, priority decides, and a tie is a conflict.
     */
    public void cancel(Object value) {
        requireHead("cancel");
        refuseConstructor();
        if (returnKind == 'V') {
            throw new IllegalStateException(methodLabel + " returns void: use cancel()");
        }
        checkType(returnKind, value, "return value");
        decide(Op.CANCEL, RETURN, value);
    }

    // --- internals --------------------------------------------------------------------------------

    private void refuseConstructor() {
        if (methodLabel.contains("#<init>(")) {
            throw new IllegalStateException(methodLabel + " is a constructor, which can't be cancelled (the object"
                    + " would be left half made). Change its arguments, or cancel the method that makes it.");
        }
    }

    String methodLabel() {
        return methodLabel;
    }

    char returnKind() {
        return returnKind;
    }

    String argKinds() {
        return argKinds;
    }

    /** An addition or a factor: into the lane if it's free or for the same slot, else into the list. */
    private void lane(Op op, int slot, Number n) {
        if (laneSlot == NO_SLOT) {
            laneSlot = slot;
        }
        if (laneSlot != slot) {
            add(op, slot, n, null);
        } else if (op == Op.ADD) {
            laneAdd += n.doubleValue();
        } else {
            laneMul *= n.doubleValue();
        }
    }

    /** A set or a cancel: the decision if it's the first thing that needs one, else the list. */
    private void decide(Op op, int slot, Object value) {
        if (effects == null && decision == null) {
            decision = op;
            decisionSlot = slot;
            decisionValue = value;
            decisionHook = hookId;
            decisionMod = modId;
            decisionPriority = priority;
            return;
        }
        add(op, slot, value, null);
    }

    private void add(Op op, int slot, Object a, Object b) {
        if (effects == null) {
            effects = new ArrayList<>(4);
            if (decision != null) {
                effects.add(new Effect(decision, decisionSlot, decisionValue, null, decisionHook, decisionMod,
                        decisionPriority));
                decision = null;
            }
        }
        effects.add(new Effect(op, slot, a, b, hookId, modId, priority));
    }

    private void requireHead(String what) {
        if (!atHead) {
            throw new IllegalStateException(methodLabel + ": " + what + "() only works in interceptHead, "
                    + "the method has already run by the time it returns");
        }
    }

    private void requireReturn(String what) {
        if (atHead) {
            throw new IllegalStateException(methodLabel + ": " + what + "() only works in interceptReturn. "
                    + "To skip the method from its head, use cancel(value).");
        }
        if (returnKind == 'V') {
            throw new IllegalStateException(methodLabel + " returns void, there is no return value to change");
        }
    }

    private void checkIndex(int i) {
        if (i < 0 || i >= argKinds.length()) {
            throw new IndexOutOfBoundsException(methodLabel + " has " + argKinds.length() + " argument(s), asked for " + i);
        }
    }

    static boolean isNumeric(char kind) {
        return kind == 'I' || kind == 'J' || kind == 'F' || kind == 'D' || kind == 'S' || kind == 'B';
    }

    private void requireNumeric(char kind, String what, Number n) {
        if (!isNumeric(kind)) {
            throw new IllegalStateException(methodLabel + ": " + what + " is a " + typeName(kind)
                    + ", not a number. Only set can change it.");
        }
        if (n == null) {
            throw new IllegalArgumentException(methodLabel + ": null amount for " + what);
        }
    }

    private void checkClamp(char kind, String what, Number min, Number max) {
        if (min == null && max == null) {
            throw new IllegalArgumentException(methodLabel + ": clamp on " + what + " needs at least one bound");
        }
        requireNumeric(kind, what, min != null ? min : max);
        if (min != null && max != null && min.doubleValue() > max.doubleValue()) {
            throw new IllegalArgumentException(methodLabel + ": clamp on " + what + " has min " + min + " > max " + max);
        }
    }

    private void checkType(char kind, Object value, String what) {
        Class<?> box = switch (kind) {
            case 'Z' -> Boolean.class;
            case 'B' -> Byte.class;
            case 'C' -> Character.class;
            case 'S' -> Short.class;
            case 'I' -> Integer.class;
            case 'J' -> Long.class;
            case 'F' -> Float.class;
            case 'D' -> Double.class;
            default -> null; // reference: checked by a checkcast when it goes back into the method
        };
        if (box == null) {
            return;
        }
        if (value == null || value.getClass() != box) {
            throw new IllegalArgumentException(methodLabel + ": " + what + " must be a " + box.getSimpleName()
                    + " (primitive " + typeName(kind) + "), got "
                    + (value == null ? "null" : value.getClass().getName() + " " + value)
                    + ". Hint: 2 is an Integer, 2f a Float, 2.0 a Double, 2L a Long.");
        }
    }

    static String typeName(char kind) {
        return switch (kind) {
            case 'Z' -> "boolean";
            case 'B' -> "byte";
            case 'C' -> "char";
            case 'S' -> "short";
            case 'I' -> "int";
            case 'J' -> "long";
            case 'F' -> "float";
            case 'D' -> "double";
            case 'V' -> "void";
            default -> "reference";
        };
    }
}
