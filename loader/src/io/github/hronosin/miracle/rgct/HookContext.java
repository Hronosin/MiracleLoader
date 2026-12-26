package io.github.hronosin.miracle.rgct;

import io.github.hronosin.miracle.api.Ties;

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
 *       has a higher {@code priority}. A tie between different values at the top priority is settled
 *       by {@link Ties}' rules (a suggestion, an insist, a yield, a merge the sets give, the player's
 *       pick) where something declares one; otherwise: a conflict error naming both mods.</li>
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

    /**
     * One requested change. {@code slot} is an argument index or {@link #RETURN}. For a set:
     * {@code strength} (suggest, set, insist) and the {@code merge} it gives, or null (since 1.45).
     */
    record Effect(Op op, int slot, Object a, Object b, int hookId, String modId, int priority,
                  Ties.Strength strength, Ties.Merge merge) {

        Effect(Op op, int slot, Object a, Object b, int hookId, String modId, int priority) {
            this(op, slot, a, b, hookId, modId, priority, Ties.Strength.SET, null);
        }
    }

    static final int RETURN = -1;

    /**
     * The method's local variables at one spot (since 1.16), from its local variable table: names,
     * descriptors, and how many of them come first as the method's parameters. Their values ride
     * in the arguments array, after the arguments.
     */
    record Locals(String[] names, String[] descriptors, int params, String noSet) {
    }

    private final Object self;
    private final Object[] args;
    private final String argKinds;
    private final char returnKind;
    private final boolean atHead;
    private final Object returnValue;
    private final String methodLabel;
    private final Locals locals;
    private Here here;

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
    private Ties.Merge decisionMerge;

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

    // --- locals (since 1.16; setting since 1.17) ------------------------------------------------------

    /**
     * The local variable {@code name} (a parameter's name works too) as it is at this spot, boxed
     * like an argument. Names come from the method's local variable table: real ones on 26.x,
     * {@code $$0}, {@code $$1}... on obfuscated versions, where {@link #local(Class, int)} is the way.
     *
     * <pre>{@code
     * .interceptCall(Rgct.call(...), ctx -> log((float) ctx.local("absorbedDamage")))
     * }</pre>
     */
    public Object local(String name) {
        return here(name).local(name);
    }

    /** See {@link Here#local(Class)}: the only local of {@code type} declared in the body and in scope. */
    public <T> T local(Class<T> type) {
        return here(type.getName()).local(type);
    }

    /** See {@link Here#local(Class, int)}: Mixin's {@code @Local(ordinal = n)}. */
    public <T> T local(Class<T> type, int n) {
        return here(type.getName()).local(type, n);
    }

    /** The local variables in scope here, {@code name: type}, parameters first: for finding the one you want. */
    public List<String> localNames() {
        return here(null).localNames();
    }

    /**
     * Sets a local variable of the method body (since 1.17): the method goes on with it once the
     * hooks here are done. At the head or a call; at a return the locals are about to vanish.
     * Arguments are set with {@link #setArg}. Mixin's {@code LocalRef.set}.
     */
    public void setLocal(String name, Object value) {
        here(name).setLocal(name, value);
    }

    /** {@link #setLocal(String, Object)} for the local {@link #local(Class, int)} would read. */
    public <T> void setLocal(Class<T> type, int n, T value) {
        here(type.getName()).setLocal(type, n, value);
    }

    private Here here(String what) {
        if (locals == null) {
            throw Here.none(methodLabel, what);
        }
        if (here == null) {
            here = new Here(args, argKinds.length(), locals, methodLabel, locals.noSet());
        }
        return here;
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

    /**
     * Replaces argument {@code i}, and says how a tie with another mod's different set folds
     * (since 1.45): {@code Ties.Merge.MAX}, say. The merge counts when every set in the tie gives
     * the same one.
     */
    public void setArg(int i, Object value, Ties.Merge merge) {
        requireHead("setArg");
        checkIndex(i);
        checkType(argKinds.charAt(i), value, "argument " + i);
        decide(Op.SET, i, value, java.util.Objects.requireNonNull(merge, "merge"));
    }

    /** Argument {@code i}, only if no mod sets it (since 1.45): a weaker word than {@link #setArg}. */
    public void suggestArg(int i, Object value) {
        requireHead("suggestArg");
        checkIndex(i);
        checkType(argKinds.charAt(i), value, "argument " + i);
        add(Op.SET, i, value, null, Ties.Strength.SUGGEST, null);
    }

    /** {@link #suggestArg(int, Object)}, with the merge a tie between suggestions folds by (since 1.45). */
    public void suggestArg(int i, Object value, Ties.Merge merge) {
        requireHead("suggestArg");
        checkIndex(i);
        checkType(argKinds.charAt(i), value, "argument " + i);
        add(Op.SET, i, value, null, Ties.Strength.SUGGEST, java.util.Objects.requireNonNull(merge, "merge"));
    }

    /** Sets argument {@code i}, asking to win a tie at this priority (since 1.45); two insists still tie. */
    public void insistArg(int i, Object value) {
        requireHead("insistArg");
        checkIndex(i);
        checkType(argKinds.charAt(i), value, "argument " + i);
        add(Op.SET, i, value, null, Ties.Strength.INSIST, null);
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

    /**
     * Replaces the return value, and says how a tie with another mod's different set folds (since
     * 1.45): {@code ctx.setReturnValue(4f, Ties.Merge.MAX)}. The merge counts when every set in the
     * tie gives the same one.
     */
    public void setReturnValue(Object value, Ties.Merge merge) {
        requireReturn("setReturnValue");
        checkType(returnKind, value, "return value");
        decide(Op.SET, RETURN, value, java.util.Objects.requireNonNull(merge, "merge"));
    }

    /** The return value, only if no mod sets it (since 1.45): a weaker word than {@link #setReturnValue}. */
    public void suggestReturnValue(Object value) {
        requireReturn("suggestReturnValue");
        checkType(returnKind, value, "return value");
        add(Op.SET, RETURN, value, null, Ties.Strength.SUGGEST, null);
    }

    /** {@link #suggestReturnValue(Object)}, with the merge a tie between suggestions folds by (since 1.45). */
    public void suggestReturnValue(Object value, Ties.Merge merge) {
        requireReturn("suggestReturnValue");
        checkType(returnKind, value, "return value");
        add(Op.SET, RETURN, value, null, Ties.Strength.SUGGEST, java.util.Objects.requireNonNull(merge, "merge"));
    }

    /** Replaces the return value, asking to win a tie at this priority (since 1.45); two insists still tie. */
    public void insistReturnValue(Object value) {
        requireReturn("insistReturnValue");
        checkType(returnKind, value, "return value");
        add(Op.SET, RETURN, value, null, Ties.Strength.INSIST, null);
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
        decide(op, slot, value, null);
    }

    private void decide(Op op, int slot, Object value, Ties.Merge merge) {
        if (effects == null && decision == null) {
            decisionMerge = merge;
            decision = op;
            decisionSlot = slot;
            decisionValue = value;
            decisionHook = hookId;
            decisionMod = modId;
            decisionPriority = priority;
            return;
        }
        add(op, slot, value, null, Ties.Strength.SET, merge);
    }

    private void add(Op op, int slot, Object a, Object b) {
        add(op, slot, a, b, Ties.Strength.SET, null);
    }

    private void add(Op op, int slot, Object a, Object b, Ties.Strength strength, Ties.Merge merge) {
        if (effects == null) {
            effects = new ArrayList<>(4);
            if (decision != null) {
                effects.add(new Effect(decision, decisionSlot, decisionValue, null, decisionHook, decisionMod,
                        decisionPriority, Ties.Strength.SET, decisionMerge));
                decision = null;
            }
        }
        effects.add(new Effect(op, slot, a, b, hookId, modId, priority, strength, merge));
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
