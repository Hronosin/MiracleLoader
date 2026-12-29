package io.github.hronosin.miracle.rgct;

import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;

import java.lang.classfile.ClassTransform;

/**
 * RGCT — Runtime Game Class Transformer. Each mod gets its own view, so every patch knows
 * which mod it came from.
 *
 * <pre>{@code
 * rgct.target("net.minecraft.world.entity.player.Player")
 *     .method("jumpFromGround")
 *     .atHead(self -> System.out.println("jump!"));
 *
 * rgct.target("net.minecraft.world.entity.LivingEntity")
 *     .method("getJumpPower", "()F")
 *     .interceptReturn(ctx -> ctx.multiplyReturnValue(1.5f));
 * }</pre>
 */
public final class Rgct {

    private final String modId;
    private final TransformRegistry registry;

    Rgct(String modId, TransformRegistry registry) {
        this.modId = modId;
        this.registry = registry;
    }

    /** Id of the mod this view belongs to. */
    public String modId() {
        return modId;
    }

    /**
     * For libraries: patches registered through the returned view are in {@code dependent}'s
     * name, so the startup report, conflict checks and crash blame all name the mod that
     * actually asked for them. Only for a mod that lists this one in its {@code depends}.
     */
    public Rgct onBehalfOf(String dependent) {
        registry.checkOpen();
        var mod = io.github.hronosin.miracle.api.Mods.of(dependent);
        boolean depends = mod.depends().stream().anyMatch(modId::equals);
        if (!depends) {
            throw new IllegalArgumentException("'" + modId + "' may only patch on behalf of mods that depend on it, and '"
                    + dependent + "' doesn't (depends = " + mod.depends() + ")");
        }
        return registry.viewFor(dependent);
    }

    /**
     * This mod steps out of every tie with {@code other} (since 1.45): where both set one value
     * to different things at the same priority, {@code other}'s stands. Here, in Blessings and in
     * Penrose alike, said once in the log when it happens. Only while mods transform.
     *
     * <pre>{@code
     * rgct.yieldTo("better-motd");
     * }</pre>
     */
    public Rgct yieldTo(String other) {
        registry.checkOpen();
        if (other == null || other.isBlank()) {
            throw new IllegalArgumentException("yieldTo needs a mod id");
        }
        io.github.hronosin.miracle.api.Ties.yieldTo(modId, other.strip());
        return this;
    }

    /**
     * Dice for this mod's ties (since 1.45), as Mixin's order is for its mixins, but said out loud:
     * a tie that nothing else settles (no insist, yield, merge or player's pick) is rolled for
     * instead of stopping the game, when every mod in it asked for dice too. The roll is the
     * start's seed and the tie's own, never the load order, and it's said in the log. For a mod
     * that would rather not decide; the others still get the conflict until they ask too.
     *
     * <pre>{@code
     * rgct.diceOnTies();
     * }</pre>
     */
    public Rgct diceOnTies() {
        registry.checkOpen();
        io.github.hronosin.miracle.api.Ties.diceOnTies(modId);
        return this;
    }

    /**
     * Starts patching a class. Takes a binary name with dots, e.g.
     * {@code net.minecraft.world.entity.player.Player} or {@code a.b.Outer$Inner}.
     */
    public ClassTarget target(String className) {
        registry.checkOpen();
        if (className == null || className.isBlank()) {
            throw new IllegalArgumentException("class name is empty");
        }
        return new ClassTarget(className.replace('/', '.'));
    }

    /**
     * A call named by strings, for {@link MethodTarget#redirect(Call, Redirect.Call0)}: one Java
     * can't write as {@code Foo::bar} from a mod, because the method is private (or package-private,
     * or protected) in the game. Matches the call however it's spelled, on {@code owner} or a
     * subclass, static or not; never a {@code super} call (that's {@link #superCall}). Since 1.6.
     *
     * <pre>{@code
     * .method("tick")
     * .redirect(Rgct.call("net.minecraft.world.entity.LivingEntity", "updateFallFlying", "()V"), MyMod::glide)
     * }</pre>
     *
     * <p>Strings, like {@link #target}'s: a baked mod's are translated for obfuscated versions, so
     * write all three as constants, right in the call. The descriptor is required: it's how
     * overloads (and obfuscated names) are told apart.
     *
     * @param owner      the class that declares the method (binary name, with dots), or a subclass
     * @param name       the method's name
     * @param descriptor its descriptor, e.g. {@code (I)V}
     */
    public static Call call(String owner, String name, String descriptor) {
        return new Call(owner, name, descriptor, false);
    }

    /**
     * A {@code new} of a class, named by strings (since 1.24): its constructor's descriptor, ending
     * in {@code V}. What {@code Foo::new} names, for a class or a constructor a mod can't name in code.
     * It acts as a call taking the constructor's arguments and returning the object.
     *
     * <pre>{@code
     * .wrap(Rgct.construct("net.minecraft.world.entity.player.Player", "(Ljava/lang/String;)V"),
     *       (String name, Redirect.Call1<String, Object> original) -> original.call(name + "!"))
     * }</pre>
     */
    public static Call construct(String owner, String descriptor) {
        if (descriptor == null || !descriptor.startsWith("(") || !descriptor.endsWith(")V")) {
            throw new IllegalArgumentException("a constructor's descriptor takes its arguments and returns nothing,"
                    + " like \"(Ljava/lang/String;)V\", not " + descriptor);
        }
        return new Call(owner, "<new>", descriptor, false);
    }

    /** A new's own {@code NEW} instruction ({@link #allocate}): {@code <allocate>}, the constructor's descriptor. */
    static final String ALLOCATE = "<allocate>";

    /**
     * The same {@code new} as {@link #construct}, as a point for the hooks at a call (since 1.40):
     * {@code atCall} and {@code interceptCall} run before its {@code NEW} instruction, the
     * constructor's arguments not made yet, so a local set there is what they're made of;
     * {@code afterCall} and {@code interceptAfterCall} after the constructor's call, the object made.
     * Mixin's {@code @At("NEW")} is that point. Each new counts for {@code encore} in the code's
     * order of its {@code NEW}s. Not wrapped, redirected or changed: {@link #construct} is.
     *
     * <pre>{@code
     * .interceptCall(Rgct.allocate("net.minecraft.network.protocol.game.ClientboundExplodePacket",
     *         "(Lnet/minecraft/world/phys/Vec3;FILjava/util/Optional;Ljava/util/Optional;Lnet/minecraft/util/random/WeightedList;)V"),
     *     ctx -> ctx.setLocal("blockCount", 0))
     * }</pre>
     */
    public static Call allocate(String owner, String descriptor) {
        if (descriptor == null || !descriptor.startsWith("(") || !descriptor.endsWith(")V")) {
            throw new IllegalArgumentException("a constructor's descriptor takes its arguments and returns nothing,"
                    + " like \"(Ljava/lang/String;)V\", not " + descriptor);
        }
        return new Call(owner, ALLOCATE, descriptor, false);
    }

    /** A constructor's own {@code this(...)} or {@code super(...)} ({@link #constructorCall}): {@code <delegate>}, its descriptor. */
    static final String DELEGATE = "<delegate>";

    /**
     * The patched constructor's own call of {@code this(...)} or {@code super(...)}, as a call to
     * hook (since 1.40): {@code owner} is the class whose constructor it calls (the class itself or
     * its superclass), {@code descriptor} that constructor's, ending in {@code V}. Not a
     * {@code new}'s constructor call: that's {@link #construct}. Before it runs the object isn't
     * made yet, so it takes what can be done without it: {@code modifyArg} changes an argument on
     * its way in; {@code atCall} and {@code interceptCall} run right before it ({@code self} null),
     * {@code afterCall} and {@code interceptAfterCall} right after it, the object made
     * ({@code self} it). Not wrapped, redirected or replaced. Mixin's {@code @At("INVOKE")} at a
     * constructor's {@code <init>}, when it is this call.
     *
     * <pre>{@code
     * rgct.target("net.minecraft.nbt.CompoundTag").method("<init>", "()V")
     *     .modifyArg(Rgct.constructorCall("net.minecraft.nbt.CompoundTag", "(Ljava/util/Map;)V"), 0,
     *                (java.util.Map<String, Object> m) -> new it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap<>())
     * }</pre>
     */
    public static Call constructorCall(String owner, String descriptor) {
        if (descriptor == null || !descriptor.startsWith("(") || !descriptor.endsWith(")V")) {
            throw new IllegalArgumentException("a constructor's descriptor takes its arguments and returns nothing,"
                    + " like \"(Ljava/lang/String;)V\", not " + descriptor);
        }
        return new Call(owner, DELEGATE, descriptor, false);
    }

    /** A type test ({@link #instanceOf}): {@code <instanceof>}, the class its owner. */
    static final String INSTANCEOF = "<instanceof>";

    /**
     * An {@code instanceof} of a class in the patched method's code, as a call to hook (since
     * 1.40): it acts as a static call {@code boolean test(Object o)}, {@code o instanceof C}, so
     * {@code modifyResult} changes the outcome, {@code wrap} gets the object and the test as
     * {@code original}, {@code redirect} replaces it. Only a test of that very class counts (not
     * of a subclass), each for {@code encore}. Mixin's {@code @ModifyConstant} with
     * {@code @Constant(classValue = C.class)} at an {@code instanceof}.
     *
     * <pre>{@code
     * .wrap(Rgct.instanceOf("net.minecraft.world.entity.LivingEntity"),
     *       (Object o, Redirect.Call1<Object, Boolean> original) -> o != null && original.call(o))
     * }</pre>
     *
     * @param className the class tested for (binary name, with dots)
     */
    public static Call instanceOf(String className) {
        return new Call(className, INSTANCEOF, "(Ljava/lang/Object;)Z", false);
    }

    /**
     * A class literal the patched method's code loads ({@code Foo.class}, an {@code ldc}), as a
     * call to hook (since 1.40), as {@link #constant(int)} is for numbers: a static call
     * {@code Class<?> get()}, for {@code modifyResult}, {@code wrap} and {@code encore}. Named by
     * strings, so naming it loads nothing. Mixin's {@code @ModifyConstant} with
     * {@code @Constant(classValue = C.class)} at a class literal.
     *
     * @param className the class (binary name, with dots)
     */
    public static Call classLiteral(String className) {
        if (className == null || className.isBlank()) {
            throw new IllegalArgumentException("a class literal names its class");
        }
        return constantCall("Ljava/lang/Class;", className.replace('.', '/'));
    }

    /**
     * A read of a field inside the patched method, as a call to hook (since 1.18): Mixin's
     * {@code @At(value = "FIELD", target = "Lnet/minecraft/world/entity/LivingEntity;noJumpDelay:I",
     * opcode = Opcodes.GETFIELD)}. Here we're farmers: you harvest a field.
     *
     * <p>It acts as a call {@code T get(owner)} ({@code T get()} for a static field), so everything
     * that takes a call takes it: {@code modifyResult} changes what is read, {@code wrap} gets the
     * read as {@code original}, {@code redirect} replaces it, {@code atCall}/{@code interceptCall}
     * hook right before it.
     *
     * <pre>{@code
     * .modifyResult(Rgct.harvest("net.minecraft.world.entity.LivingEntity", "noJumpDelay", "I"), (Integer d) -> 0)
     * }</pre>
     *
     * @param owner      the class the field is read through (a subclass's reads match too)
     * @param name       the field's name
     * @param descriptor the field's type: {@code "I"}, {@code "Lnet/minecraft/world/phys/Vec3;"}
     */
    public static Call harvest(String owner, String name, String descriptor) {
        return new Call(owner, FIELD + field(owner, name, descriptor), "()" + descriptor, false);
    }

    /**
     * A write to a field inside the patched method, as a call to hook (since 1.18): you sow a field.
     * It acts as a call {@code void put(owner, T)} ({@code void put(T)} for a static field):
     * {@code modifyArg(sow, 0, ...)} changes what is written, {@code wrapVoid} gets the write as
     * {@code original}, and a wrapper that doesn't call it leaves the field as it was: a scarecrow.
     *
     * <pre>{@code
     * .wrapVoid(Rgct.sow("net.minecraft.world.entity.LivingEntity", "noJumpDelay", "I"),
     *           (LivingEntity e, Integer d, Redirect.Do2<LivingEntity, Integer> original) -> {})   // nothing grows
     * }</pre>
     */
    public static Call sow(String owner, String name, String descriptor) {
        return new Call(owner, FIELD + field(owner, name, descriptor), "(" + descriptor + ")V", false);
    }

    /**
     * Fields go through the call machinery as pseudo-methods named {@code <field>name}: the JVM
     * allows no {@code <} in a method's name (but {@code <init>} and {@code <clinit>}), so none can
     * be mistaken for a real one.
     */
    static final String FIELD = "<field>";

    /** A constant the method's code loads ({@link #constant}): {@code <constant>} and the value as text. */
    static final String CONSTANT = "<constant>";

    /**
     * A constant in the patched method's code, as a call to hook (since 1.24): it acts as a static
     * call {@code T get()} that returns it, so {@code modifyResult} changes it where it's used,
     * {@code wrap} gets it as {@code original}, and {@code encore} picks one of several. Every load
     * of that value counts, however javac wrote it ({@code iconst_1}, {@code bipush}, {@code ldc}).
     * Mixin's {@code @ModifyConstant}, and {@code @At("CONSTANT")}.
     *
     * <pre>{@code
     * rgct.target("net.minecraft.world.entity.LivingEntity").method("getJumpPower", "()F")
     *     .modifyResult(Rgct.constant(0.42f), (Float f) -> f * 2);
     * }</pre>
     *
     * A boolean, a char, a byte or a short is an {@code int} constant in the code: name it as one.
     */
    public static Call constant(int value) {
        return constantCall("I", String.valueOf(value));
    }

    public static Call constant(long value) {
        return constantCall("J", String.valueOf(value));
    }

    public static Call constant(float value) {
        return constantCall("F", String.valueOf(value));
    }

    public static Call constant(double value) {
        return constantCall("D", String.valueOf(value));
    }

    public static Call constant(String value) {
        if (value == null) {
            throw new IllegalArgumentException("a constant string, not null");
        }
        return constantCall("Ljava/lang/String;", value);
    }

    /** A store to a local ({@link #store}): {@code <store>} and the local's name. */
    static final String STORE = "<store>";

    /** A load of a local ({@link #load}): {@code <load>} and the local's name. */
    static final String LOAD = "<load>";

    /** A lambda or method reference made ({@link #lambda}): {@code <lambda>}, the method's name and descriptor. */
    static final String LAMBDA = "<lambda>";

    /**
     * The code storing a value into a local, named as the class file's table of locals names it
     * (since 1.24): a point for the hooks at a call, as at a static call {@code void store(T value)}:
     * {@code atCall} and {@code interceptCall} before the store, {@code afterCall} and
     * {@code interceptAfterCall} after it, the local holding the value ({@code Here.local} reads it
     * there and {@code setLocal} changes it). A store isn't wrapped or redirected. {@code descriptor} is the
     * local's type ({@code "I"}, {@code "Lnet/minecraft/world/entity/Entity;"}). Each store counts
     * for {@code encore}. A class built without its table of locals has no named locals to store to.
     */
    public static Call store(String local, String descriptor) {
        if (local == null || local.isBlank()) {
            throw new IllegalArgumentException("a store names its local");
        }
        ClassDesc.ofDescriptor(descriptor);
        return new Call("java.lang.Object", STORE + local, "(" + descriptor + ")V", false);
    }

    /**
     * The code loading a local's value, named as the class file's table of locals names it (since
     * 1.26): a point for the hooks at a call, as at a static call {@code T load()}: {@code atCall}
     * and {@code interceptCall} before the load ({@code setLocal} there changes what's loaded),
     * {@code afterCall} and {@code interceptAfterCall} after it, and {@code modifyResult} (since 1.48)
     * changes the value loaded, this once, the local staying as it was. A load isn't wrapped or redirected.
     * {@code descriptor} is the local's type. Each load counts for {@code encore}. A class built
     * without its table of locals has no named locals to load.
     */
    public static Call load(String local, String descriptor) {
        if (local == null || local.isBlank()) {
            throw new IllegalArgumentException("a load names its local");
        }
        ClassDesc.ofDescriptor(descriptor);
        return new Call("java.lang.Object", LOAD + local, "()" + descriptor, false);
    }

    /** A comparison the code jumps on ({@link #compare}): {@code <compare>}, the operator, {@code :} and its form. */
    static final String COMPARE = "<compare>";

    /**
     * A comparison of two values the patched method's code jumps on ({@code if (a != b)},
     * {@code while (i < n)}), as a call to hook (since 1.29): it acts as a static call
     * {@code boolean compare(T a, T b)} giving {@code a operator b}, the code then going on by what
     * it gave. {@code modifyResult} changes the outcome, {@code wrap} gets the values and the
     * comparison as {@code original}; the hooks at a call and {@code redirect} don't take it.
     * {@code operator} is one of {@code == != < >= > <=}, as the source writes it: javac jumps on
     * the opposite ({@code if (a != b) {...}} is {@code if_acmpeq} past the block), and either
     * matches, the value always the operator's as named. {@code descriptor}: {@code "I"} for ints
     * (booleans, chars, bytes and shorts are ints in the code), any reference type for two objects
     * ({@code ==} and {@code !=} only, by identity). Every match counts for {@code encore}. A
     * comparison of longs, floats or doubles (two instructions in the code) isn't named yet.
     *
     * <pre>{@code
     * .modifyResult(Rgct.compare("!=", "Ljava/lang/Object;"), (Boolean differ) -> differ || force)
     * }</pre>
     */
    public static Call compare(String operator, String descriptor) {
        ClassDesc type = ClassDesc.ofDescriptor(descriptor);
        boolean ints = descriptor.equals("I") || descriptor.equals("Z") || descriptor.equals("C") || descriptor.equals("B")
                || descriptor.equals("S");
        if (!ints && type.isPrimitive()) {
            throw new IllegalArgumentException("a comparison of " + descriptor + ": RGCT names ints and objects only");
        }
        return compareCall(operator, ints ? "2" : "2a", ints ? "(II)Z" : "(Ljava/lang/Object;Ljava/lang/Object;)Z", !ints);
    }

    /** An int compared to zero, as javac writes {@code if (x > 0)} and a boolean tested: see {@link #compare}. */
    public static Call compareToZero(String operator) {
        return compareCall(operator, "0", "(I)Z", false);
    }

    /** An object compared to null ({@code ==} or {@code !=}): see {@link #compare}. */
    public static Call compareToNull(String operator) {
        return compareCall(operator, "null", "(Ljava/lang/Object;)Z", true);
    }

    private static Call compareCall(String operator, String form, String descriptor, boolean identity) {
        if (!java.util.List.of("==", "!=", "<", ">=", ">", "<=").contains(operator)
                || identity && !operator.equals("==") && !operator.equals("!=")) {
            throw new IllegalArgumentException("the operator " + operator + ": " + (identity ? "== or !=" : "== != < >= > <="));
        }
        return new Call("java.lang.Object", COMPARE + operator + ":" + form, descriptor, false);
    }

    /** An operation on two numbers ({@link #operation}): {@code <operation>} and the operator. */
    static final String OPERATION = "<operation>";

    /**
     * An operation on two numbers in the patched method's code ({@code height - 12}, {@code a * b}),
     * as a call to hook (since 1.48): it acts as a static call {@code T operation(T a, T b)} giving
     * {@code a operator b}. {@code modifyResult} changes what it gave, {@code modifyArg} one of the two
     * numbers, {@code wrap} gets both and the operation as {@code original}, {@code redirect} replaces
     * it, and the hooks at a call run right before and after it. {@code operator} is one of
     * {@code + - * / %}, and for ints and longs {@code << >> >>> & | ^}; {@code descriptor} is the
     * type it's done in: {@code "I"} (bytes, shorts, chars and booleans are ints in the code),
     * {@code "J"}, {@code "F"} or {@code "D"}. A long is shifted by an int. Every match counts for
     * {@code encore}. javac works out what's constant itself ({@code 2 * 9} is 18 in the code), writes
     * {@code i++} and {@code i += 3} of an int local as one instruction, and joins strings another
     * way: none of those is an operation here.
     *
     * <pre>{@code
     * .modifyResult(Rgct.operation("-", "I").encore(0), (Integer y) -> y - 20)
     * }</pre>
     */
    public static Call operation(String operator, String descriptor) {
        boolean bits = java.util.List.of("<<", ">>", ">>>", "&", "|", "^").contains(operator);
        if (!bits && !java.util.List.of("+", "-", "*", "/", "%").contains(operator)) {
            throw new IllegalArgumentException("the operator " + operator + ": + - * / % << >> >>> & | ^");
        }
        if (!java.util.List.of("I", "J", "F", "D").contains(descriptor)) {
            throw new IllegalArgumentException("an operation in " + descriptor + ": it's done in I, J, F or D");
        }
        if (bits && (descriptor.equals("F") || descriptor.equals("D"))) {
            throw new IllegalArgumentException("the operator " + operator + " is for ints and longs, not " + descriptor);
        }
        String by = operator.startsWith("<") || operator.startsWith(">") ? "I" : descriptor;
        return new Call("java.lang.Object", OPERATION + operator, "(" + descriptor + by + ")" + descriptor, false);
    }

    /** A number negated ({@code -x}), as a static call {@code T negation(T x)}: see {@link #operation}. {@code I}, {@code J}, {@code F} or {@code D}. */
    public static Call negation(String descriptor) {
        if (!java.util.List.of("I", "J", "F", "D").contains(descriptor)) {
            throw new IllegalArgumentException("a negation in " + descriptor + ": it's done in I, J, F or D");
        }
        return new Call("java.lang.Object", OPERATION + "-", "(" + descriptor + ")" + descriptor, false);
    }

    /** The operator a comparison is false for: {@code ==} and {@code !=}, {@code <} and {@code >=}, {@code >} and {@code <=}. */
    static String inverse(String operator) {
        return switch (operator) {
            case "==" -> "!=";
            case "!=" -> "==";
            case "<" -> ">=";
            case ">=" -> "<";
            case ">" -> "<=";
            default -> ">";
        };
    }

    /**
     * A lambda or a method reference the patched method makes ({@code this::canHit},
     * {@code x -> x.isAlive()}), named by the method it runs: its class, name and descriptor (a
     * lambda's is the synthetic {@code lambda$...} javac writes). Since 1.24, for {@code modifyResult}
     * only: the object made, changed or replaced before the code gets it.
     */
    public static Call lambda(String owner, String method, String descriptor) {
        MethodTypeDesc.ofDescriptor(descriptor);
        return new Call(owner, LAMBDA + method + descriptor, "(Ljava/lang/Object;)Ljava/lang/Object;", false);
    }

    private static Call constantCall(String type, String text) {
        return new Call("java.lang.Object", CONSTANT + type + ":" + text, "()" + type, false);
    }

    /** An element read from an array field right after the field is read ({@link Call#element}): {@code <element>name}. */
    static final String ELEMENT = "<element>";

    private static String field(String owner, String name, String descriptor) {
        if (name == null || name.isBlank() || name.contains("<")) {
            throw new IllegalArgumentException("a field of " + owner + " needs its name");
        }
        if (descriptor == null || descriptor.isEmpty() || descriptor.startsWith("(") || descriptor.equals("V")) {
            throw new IllegalArgumentException("the field " + owner + "." + name + " needs its type, e.g. \"I\" or"
                    + " \"Lnet/minecraft/world/phys/Vec3;\"");
        }
        java.lang.constant.ClassDesc.ofDescriptor(descriptor);
        return name;
    }

    /**
     * {@code super.name(...)} inside the patched method, as a call to replace (since 1.6). The
     * replacement gets {@code this} as its first argument, typed as {@code owner}; it can't make
     * the super call itself (Java can't, from outside the class), so redirecting one replaces it.
     *
     * @param owner      the superclass that declares the method, or one in between
     */
    public static Call superCall(String owner, String name, String descriptor) {
        return new Call(owner, name, descriptor, true);
    }

    /**
     * A call named by a method reference ({@code Rgct.call(Player::jumpFromGround)}), for the
     * hooks that run at a call ({@link MethodTarget#atCall}, {@link MethodTarget#afterCall},
     * {@link MethodTarget#interceptCall}). Like a redirect's, it loads nothing in
     * {@code transform()}. An overloaded method needs its shape said:
     * {@code Rgct.call((Redirect.Do2<PrintStream, String>) PrintStream::println)}, or name it by
     * strings ({@link #call(String, String, String)}). A method reference, not a lambda:
     * {@code p -> p.getName()} could be either shape here, and the compiler can't choose. Since 1.13.
     */
    public static <R> Call call(Redirect.Call0<R> call) {
        return new Call(call);
    }

    public static <A, R> Call call(Redirect.Call1<A, R> call) {
        return new Call(call);
    }

    public static <A, B, R> Call call(Redirect.Call2<A, B, R> call) {
        return new Call(call);
    }

    public static <A, B, C, R> Call call(Redirect.Call3<A, B, C, R> call) {
        return new Call(call);
    }

    public static <A, B, C, D, R> Call call(Redirect.Call4<A, B, C, D, R> call) {
        return new Call(call);
    }

    public static <A, B, C, D, E, R> Call call(Redirect.Call5<A, B, C, D, E, R> call) {
        return new Call(call);
    }

    public static <A, B, C, D, E, F, R> Call call(Redirect.Call6<A, B, C, D, E, F, R> call) {
        return new Call(call);
    }

    public static <A, B, C, D, E, F, G, R> Call call(Redirect.Call7<A, B, C, D, E, F, G, R> call) {
        return new Call(call);
    }

    public static <A, B, C, D, E, F, G, H, R> Call call(Redirect.Call8<A, B, C, D, E, F, G, H, R> call) {
        return new Call(call);
    }

    public static <A, B, C, D, E, F, G, H, I, R> Call call(Redirect.Call9<A, B, C, D, E, F, G, H, I, R> call) {
        return new Call(call);
    }

    @SuppressWarnings("overloads")   // a method reference picks one; see call(Redirect.Call1)
    public static Call call(Redirect.Do0 call) {
        return new Call(call);
    }

    @SuppressWarnings("overloads")   // a method reference picks one; see call(Redirect.Call1)
    public static <A> Call call(Redirect.Do1<A> call) {
        return new Call(call);
    }

    @SuppressWarnings("overloads")   // a method reference picks one; see call(Redirect.Call1)
    public static <A, B> Call call(Redirect.Do2<A, B> call) {
        return new Call(call);
    }

    @SuppressWarnings("overloads")   // a method reference picks one; see call(Redirect.Call1)
    public static <A, B, C> Call call(Redirect.Do3<A, B, C> call) {
        return new Call(call);
    }

    @SuppressWarnings("overloads")   // a method reference picks one; see call(Redirect.Call1)
    public static <A, B, C, D> Call call(Redirect.Do4<A, B, C, D> call) {
        return new Call(call);
    }

    @SuppressWarnings("overloads")   // a method reference picks one; see call(Redirect.Call1)
    public static <A, B, C, D, E> Call call(Redirect.Do5<A, B, C, D, E> call) {
        return new Call(call);
    }

    @SuppressWarnings("overloads")   // a method reference picks one; see call(Redirect.Call1)
    public static <A, B, C, D, E, F> Call call(Redirect.Do6<A, B, C, D, E, F> call) {
        return new Call(call);
    }

    @SuppressWarnings("overloads")   // a method reference picks one; see call(Redirect.Call1)
    public static <A, B, C, D, E, F, G> Call call(Redirect.Do7<A, B, C, D, E, F, G> call) {
        return new Call(call);
    }

    @SuppressWarnings("overloads")   // a method reference picks one; see call(Redirect.Call1)
    public static <A, B, C, D, E, F, G, H> Call call(Redirect.Do8<A, B, C, D, E, F, G, H> call) {
        return new Call(call);
    }

    @SuppressWarnings("overloads")   // a method reference picks one; see call(Redirect.Call1)
    public static <A, B, C, D, E, F, G, H, I> Call call(Redirect.Do9<A, B, C, D, E, F, G, H, I> call) {
        return new Call(call);
    }

    /** A call named by strings ({@link #call}, {@link #superCall}) or by a method reference ({@link #call(Redirect.Call1)}). */
    public static final class Call {
        final String owner;
        final String name;
        final String descriptor;
        final boolean isSuper;
        /** The method reference it was named by, or null when named by strings. */
        final Object shape;
        /** Which time in the method: -1 every time, else from 0 ({@link #encore}). */
        final int encore;

        private Call(Call c, int encore) {
            this.owner = c.owner;
            this.name = c.name;
            this.descriptor = c.descriptor;
            this.isSuper = c.isSuper;
            this.shape = c.shape;
            this.encore = encore;
        }

        /**
         * Only the {@code n}th time the method makes this call, in its own order (since 1.19). French,
         * and counted the way a concert is: {@code encore(0)} is the performance itself, {@code encore(1)}
         * the first encore, the call's second time. Mixin's {@code ordinal}, which counts the same way
         * and just doesn't say so. Taken by every hook and change that takes a call: {@code redirect},
         * {@code wrap}, {@code modifyArg}, {@code modifyResult}, {@code atCall}...; a method that
         * makes the call fewer times is warned about.
         *
         * <pre>{@code
         * .redirect(Rgct.call(Player::getName).encore(1), (Player p) -> "Alex")   // the second getName() only
         * }</pre>
         */
        public Call encore(int n) {
            if (n < 0) {
                throw new IllegalArgumentException("encore(" + n + "): the performance itself is encore(0)");
            }
            if (encore >= 0) {
                throw new IllegalArgumentException("this call already is encore(" + encore + ")");
            }
            return new Call(this, n);
        }

        /**
         * The element read from this harvested array field, right after the field itself (since
         * 1.21): in {@code this.values[i]}, the {@code [i]}. It acts as a call
         * {@code T get(T[] array, int index)}, with no receiver, so {@code wrap} gets the array and
         * the index and the read as {@code original}; {@code original.here().self()} is the instance.
         * The element read is the first one after the field's, which is the field's own unless the
         * index is itself read from an array. Mixin's {@code @At(value = "FIELD", args = "array=get")}.
         *
         * <pre>{@code
         * .wrap(Rgct.harvest("net.minecraft.world.level.block.state.StateHolder", "propertyValues",
         *         "[Ljava/lang/Comparable;").element(),
         *       (Comparable<?>[] values, Integer i, Redirect.Call2<Comparable<?>[], Integer, Comparable<?>> original) -> ...)
         * }</pre>
         */
        public Call element() {
            if (shape != null || !name.startsWith(FIELD) || !descriptor.startsWith("()[")) {
                throw new IllegalArgumentException("element() is for a harvested array field:"
                        + " Rgct.harvest(owner, name, \"[I\").element(), not " + this);
            }
            String array = descriptor.substring(2);
            Call c = new Call(owner, ELEMENT + name.substring(FIELD.length()), "(" + array + "I)" + array.substring(1), false);
            return encore < 0 ? c : new Call(c, encore);
        }

        private Call(Object shape) {
            this.encore = -1;
            if (shape == null) {
                throw new IllegalArgumentException("the call is null");
            }
            this.owner = null;
            this.name = null;
            this.descriptor = null;
            this.isSuper = false;
            this.shape = shape;
        }

        private Call(String owner, String name, String descriptor, boolean isSuper) {
            this.shape = null;
            this.encore = -1;
            if (owner == null || owner.isBlank() || name == null || name.isBlank()) {
                throw new IllegalArgumentException("a call needs its class and its name");
            }
            if (name.equals("<init>") || name.equals("<clinit>")) {
                throw new IllegalArgumentException(name + " isn't a call to redirect: for a new, use Foo::new"
                        + " (or Rgct.construct); for a constructor's this(...) or super(...), Rgct.constructorCall");
            }
            if (descriptor == null || !descriptor.startsWith("(")) {
                throw new IllegalArgumentException("the call " + owner + "." + name + " needs its descriptor, e.g. \"(I)V\"");
            }
            java.lang.constant.MethodTypeDesc.ofDescriptor(descriptor);
            this.owner = owner.replace('/', '.');
            this.name = name;
            this.descriptor = descriptor;
            this.isSuper = isSuper;
        }

        @Override
        public String toString() {
            if (shape != null) {
                return "call " + shape;
            }
            return (isSuper ? "super call " : "call ") + owner + "." + name + descriptor;
        }
    }

    /**
     * Machina Temporis' macros (alias TimeMachine, since 1.8): replaces a call in <em>every</em>
     * method of every class in some packages, libraries included, the way
     * {@link MethodTarget#redirect} replaces it in one method. Made for backports: an old library
     * calls a JDK method a new Java took away, and the macro writes it out with what Java has now.
     *
     * <pre>{@code
     * rgct.everywhere("org.lwjgl.system.")
     *     .redirect(Unsafe::getLong, Anachronisms::getLong);
     * }</pre>
     *
     * <p>Plain and predictable, so it stays cheap on thousands of classes:
     * <ul>
     *   <li>only the call exactly as written: a call spelled on {@code Unsafe} itself, not on a
     *       subclass;</li>
     *   <li>the packages are prefixes of binary names and must be named: there's no "everything".
     *       {@code java.}, {@code jdk.}, {@code sun.} and the loader itself never pass through RGCT,
     *       so they can't be named;</li>
     *   <li>the class the replacement is written in (with its nested classes) is left alone, so the
     *       replacement can still make the original call;</li>
     *   <li>a redirect for one method wins over a macro there; two macros for the same call in
     *       overlapping packages are a conflict, stopped before the game starts;</li>
     *   <li>classes older than Java 7 are left alone with a warning (they can't hold the rewritten
     *       call).</li>
     * </ul>
     *
     * @param packages package prefixes with dots, e.g. {@code "org.lwjgl."}; a full class name works too
     */
    public Everywhere everywhere(String... packages) {
        registry.checkOpen();
        if (packages == null || packages.length == 0) {
            throw new IllegalArgumentException("everywhere() needs the packages it covers, e.g. \"org.lwjgl.\"");
        }
        java.util.List<String> list = new java.util.ArrayList<>();
        for (String p : packages) {
            if (p == null || p.isBlank()) {
                throw new IllegalArgumentException("everywhere(): a package is empty; name each one, there's no \"everything\"");
            }
            list.add(p.replace('/', '.'));
        }
        TransformRegistry.checkMacroPackages(modId, list);
        return new Everywhere(java.util.List.copyOf(list));
    }

    /** Calls to replace in every class of some packages: see {@link #everywhere}. Same shapes as {@link MethodTarget#redirect}. */
    public final class Everywhere {
        private final java.util.List<String> packages;

        private Everywhere(java.util.List<String> packages) {
            this.packages = packages;
        }

        public <R> Everywhere redirect(Redirect.Call0<R> call, Redirect.Call0<R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, R> Everywhere redirect(Redirect.Call1<A, R> call, Redirect.Call1<A, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, R> Everywhere redirect(Redirect.Call2<A, B, R> call, Redirect.Call2<A, B, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, R> Everywhere redirect(Redirect.Call3<A, B, C, R> call, Redirect.Call3<A, B, C, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, R> Everywhere redirect(Redirect.Call4<A, B, C, D, R> call, Redirect.Call4<A, B, C, D, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, R> Everywhere redirect(Redirect.Call5<A, B, C, D, E, R> call, Redirect.Call5<A, B, C, D, E, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, R> Everywhere redirect(Redirect.Call6<A, B, C, D, E, F, R> call, Redirect.Call6<A, B, C, D, E, F, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, R> Everywhere redirect(Redirect.Call7<A, B, C, D, E, F, G, R> call, Redirect.Call7<A, B, C, D, E, F, G, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H, R> Everywhere redirect(Redirect.Call8<A, B, C, D, E, F, G, H, R> call, Redirect.Call8<A, B, C, D, E, F, G, H, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H, I, R> Everywhere redirect(Redirect.Call9<A, B, C, D, E, F, G, H, I, R> call, Redirect.Call9<A, B, C, D, E, F, G, H, I, R> replacement) {
            return redirectAny(call, replacement);
        }
        public Everywhere redirectVoid(Redirect.Do0 call, Redirect.Do0 replacement) {
            return redirectAny(call, replacement);
        }

        public <A> Everywhere redirectVoid(Redirect.Do1<A> call, Redirect.Do1<A> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B> Everywhere redirectVoid(Redirect.Do2<A, B> call, Redirect.Do2<A, B> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C> Everywhere redirectVoid(Redirect.Do3<A, B, C> call, Redirect.Do3<A, B, C> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D> Everywhere redirectVoid(Redirect.Do4<A, B, C, D> call, Redirect.Do4<A, B, C, D> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E> Everywhere redirectVoid(Redirect.Do5<A, B, C, D, E> call, Redirect.Do5<A, B, C, D, E> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F> Everywhere redirectVoid(Redirect.Do6<A, B, C, D, E, F> call, Redirect.Do6<A, B, C, D, E, F> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G> Everywhere redirectVoid(Redirect.Do7<A, B, C, D, E, F, G> call, Redirect.Do7<A, B, C, D, E, F, G> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H> Everywhere redirectVoid(Redirect.Do8<A, B, C, D, E, F, G, H> call, Redirect.Do8<A, B, C, D, E, F, G, H> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H, I> Everywhere redirectVoid(Redirect.Do9<A, B, C, D, E, F, G, H, I> call, Redirect.Do9<A, B, C, D, E, F, G, H, I> replacement) {
            return redirectAny(call, replacement);
        }
        public <R> Everywhere redirect(Call call, Redirect.Call0<R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, R> Everywhere redirect(Call call, Redirect.Call1<A, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B, R> Everywhere redirect(Call call, Redirect.Call2<A, B, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C, R> Everywhere redirect(Call call, Redirect.Call3<A, B, C, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D, R> Everywhere redirect(Call call, Redirect.Call4<A, B, C, D, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D,E, R> Everywhere redirect(Call call, Redirect.Call5<A, B, C, D, E, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D,E,F, R> Everywhere redirect(Call call, Redirect.Call6<A, B, C, D, E, F, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D,E,F,G, R> Everywhere redirect(Call call, Redirect.Call7<A, B, C, D, E, F, G, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D,E,F,G,H, R> Everywhere redirect(Call call, Redirect.Call8<A, B, C, D, E, F, G, H, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D,E,F,G,H,I, R> Everywhere redirect(Call call, Redirect.Call9<A, B, C, D, E, F, G, H, I, R> replacement) {
            return redirectAny(call, replacement);
        }
        public Everywhere redirectVoid(Call call, Redirect.Do0 replacement) {
            return redirectAny(call, replacement);
        }

        public <A> Everywhere redirectVoid(Call call, Redirect.Do1<A> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B> Everywhere redirectVoid(Call call, Redirect.Do2<A, B> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C> Everywhere redirectVoid(Call call, Redirect.Do3<A, B, C> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D> Everywhere redirectVoid(Call call, Redirect.Do4<A, B, C, D> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E> Everywhere redirectVoid(Call call, Redirect.Do5<A, B, C, D, E> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F> Everywhere redirectVoid(Call call, Redirect.Do6<A, B, C, D, E, F> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G> Everywhere redirectVoid(Call call, Redirect.Do7<A, B, C, D, E, F, G> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H> Everywhere redirectVoid(Call call, Redirect.Do8<A, B, C, D, E, F, G, H> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H, I> Everywhere redirectVoid(Call call, Redirect.Do9<A, B, C, D, E, F, G, H, I> replacement) {
            return redirectAny(call, replacement);
        }

        /**
         * {@link #redirect(Call, Redirect.Call0)} with a method handle of the call's own type
         * (receiver first). For code RGCT never loads, such as the loader's own anachronisms: a
         * mod's method reference is bound just as directly.
         */
        public Everywhere redirect(Call call, java.lang.invoke.MethodHandle replacement) {
            return redirectAny(call, replacement);
        }

        private Everywhere redirectAny(Object call, Object replacement) {
            registry.addMacro(modId, packages, call, replacement);
            return this;
        }
    }

    /**
     * How {@link ClassTarget#sesame} opens: what Fabric's access wideners say as
     * {@code accessible}, {@code extendable} and {@code mutable} (since 1.21).
     */
    public enum Sesame {
        /** Public: anyone may name it. */
        ACCESSIBLE,
        /** A class: public and not final, to subclass. A method: protected at least and not final, to override. */
        EXTENDABLE,
        /** A field: not final, to set. */
        MUTABLE
    }

    /** Patches for one class. */
    public final class ClassTarget {
        private final String className;

        private ClassTarget(String className) {
            this.className = className;
        }

        /** Every method with this name, whatever its descriptor. */
        public MethodTarget method(String name) {
            return new MethodTarget(this, name, null);
        }

        /** One exact method, e.g. {@code method("hurt", "(F)Z")}. */
        public MethodTarget method(String name, String descriptor) {
            return new MethodTarget(this, name, descriptor);
        }

        /**
         * Grafts {@code iface} onto this class: the class comes to implement it, and its subclasses
         * with it. The interface's abstract methods are getters ({@code T name()}) and setters
         * ({@code void name(T)}): each name becomes a private field of the class, which the pair
         * reads and writes. Its default methods come along as they are. Every abstract method is
         * named after the mod, {@code <mod id>$...} with dashes as underscores, so no two mods (nor
         * a mod and the game) can meet; anything else abstract is refused. Fields start at 0 or null.
         *
         * <pre>{@code
         * public interface Haloed {
         *     int halo_mod$halo();
         *     void halo_mod$halo(int value);
         *     default boolean halo_mod$glowing() { return halo_mod$halo() > 0; }
         * }
         * rgct.target("net.minecraft.world.entity.LivingEntity").graft(Haloed.class);
         * ... .atReturn(self -> ((Haloed) self).halo_mod$halo(10));
         * }</pre>
         *
         * <p>Read from the interface's class file, so naming game types in it loads none of them.
         * In the report and {@code miracle.lock} like every patch.
         *
         * @since 1.12.0
         */
        public ClassTarget graft(Class<?> iface) {
            registry.addGraft(className, modId, iface);
            return this;
        }

        /**
         * {@link #graft} for a mod translated from another loader (OPWGB): the interface's names are
         * the mod's own and its code calls them by those, so they aren't held to {@code <mod id>$};
         * and it may extend interfaces (a mixin's "duck" interfaces) whose abstract methods its
         * defaults, or the class itself, implement. Everything else as {@link #graft}. Not for mods
         * written for MiracleLoader: their names keep to the rule.
         *
         * @since 1.21.0
         */
        public ClassTarget graftAsIs(Class<?> iface) {
            registry.addGraft(className, modId, iface, false);
            return this;
        }

        /**
         * {@link #graftAsIs(Class)} by the interface's binary name, its class file read from
         * {@code loader} (since 1.29.1): nothing is loaded, so an interface extending the game's
         * interfaces doesn't load them while mods transform (their patches would miss them).
         */
        public ClassTarget graftAsIs(String iface, ClassLoader loader) {
            registry.addGraft(className, modId, iface, loader);
            return this;
        }

        /**
         * Open Sesame (since 1.21): the class, as it loads, opened as {@code how} says: made
         * public ({@link Sesame#ACCESSIBLE}), or public and not final ({@link Sesame#EXTENDABLE}).
         * What Fabric's access wideners do to the game before a mod compiles against it; here, when
         * the class loads, so code calling into the opened class links. Changes no rule of the game.
         */
        public ClassTarget sesame(Sesame how) {
            registry.addSesame(className, modId, how, null, null);
            return this;
        }

        /**
         * Open Sesame for a field: made public ({@link Sesame#ACCESSIBLE}), or not final
         * ({@link Sesame#MUTABLE}, as {@code @Henshin} does for a limb's).
         */
        public ClassTarget sesame(Sesame how, String field) {
            registry.addSesame(className, modId, how, field, null);
            return this;
        }

        /**
         * Open Sesame for a method, by name and descriptor: made public ({@link Sesame#ACCESSIBLE};
         * a private one is made final too, so nothing that overrode nothing starts overriding), or
         * overridable ({@link Sesame#EXTENDABLE}: protected at least, and not final).
         */
        public ClassTarget sesame(Sesame how, String method, String descriptor) {
            registry.addSesame(className, modId, how, method, descriptor);
            return this;
        }

        /**
         * Adds the enum constant {@code name} to this enum as it loads (since 1.43), made with the
         * enum's constructor {@code constructor} (its descriptor, the name and ordinal first:
         * {@code (Ljava/lang/String;I...)V}) and the rest of its arguments from {@code arguments},
         * asked once, in the enum's static initializer. Its ordinal comes after the enum's own
         * constants (and those added before it), and {@code values()}, {@code valueOf} and
         * {@code EnumSet} see it. What Fabric's {@code extend-enum} and Mixin's enum mixins do.
         * A name the enum has already is warned about and left out.
         */
        public ClassTarget enumConstant(String name, String constructor, java.util.function.Supplier<Object[]> arguments) {
            if (arguments == null) {
                throw new IllegalArgumentException("mod '" + modId + "': " + className + "." + name + ": no arguments (a supplier of them)");
            }
            registry.addEnumConstant(className, modId, name, constructor, arguments);
            return this;
        }

        /**
         * Adds the field of the enum constant {@code name} alone (since 1.43): public, static, final,
         * marked as a constant, and null, as Fabric's class tweaker leaves an {@code extend-enum}
         * that no mixin makes. {@link #enumConstant(String, String, java.util.function.Supplier)}
         * by any mod makes it.
         */
        public ClassTarget enumConstant(String name) {
            registry.addEnumConstant(className, modId, name, null, null);
            return this;
        }

        /**
         * Puts the interface named {@code iface} (with dots) on the class as it loads (since 1.23),
         * by name, so naming it here loads nothing. Its methods are the class's own, or default
         * methods of a graft on it (a default wins over an abstract method of an unrelated
         * interface). What a Mixin {@code implements} of the game's, and an access widener's
         * {@code inject-interface} of it, become.
         */
        public ClassTarget implement(String iface) {
            registry.addImplement(className, modId, iface);
            return this;
        }

        /**
         * Escape hatch: a raw ClassFile API transform over the whole class. You are on your own
         * here — RGCT cannot merge or check it, and it says so in the log.
         */
        public ClassTarget raw(ClassTransform transform) {
            registry.addRaw(className, modId, transform);
            return this;
        }

        /**
         * OSHI, Old School Hook Integration: the class as plain bytes in, bytes out. Bring your
         * own tools (ASM, a Mixin bridge...), shaded into your mod; the loader itself stays
         * dependency-free. Runs after every other patch on the class. Like {@link #raw}, it's
         * outside the layer system: RGCT can't merge it with other mods, and says so in the log.
         *
         * <p>Your tool must understand Java 25 class files (ASM 9.8 or newer).
         */
        public ClassTarget rawBytes(java.util.function.UnaryOperator<byte[]> transform) {
            registry.addRawBytes(className, modId, transform);
            return this;
        }
    }

    /** Patches for one method (or every overload of a name). */
    public final class MethodTarget {
        private final ClassTarget owner;
        private final String name;
        private final String descriptor;
        private int priority;

        private MethodTarget(ClassTarget owner, String name, String descriptor) {
            this.owner = owner;
            this.name = name;
            this.descriptor = descriptor;
        }

        /**
         * Priority for the intercept hooks registered after this call (default 0). Only matters
         * when mods {@code set} the same value or cancel with different values: the highest
         * priority wins. Stacking effects (addTo, multiply, clamp) always all apply.
         */
        public MethodTarget priority(int priority) {
            this.priority = priority;
            return this;
        }

        /**
         * The method's body replaced by one call (since 1.41): {@code owner.name descriptor}, a method
         * of an interface the class gets by a graft called on the object ({@code onSelf}), or a static
         * method, with the method's arguments; what it returns, the method returns. The call is
         * compiled in, no hook between: the JIT inlines it as the game's own code. What other mods
         * hook in this method goes around the new body, as Mixin injects into an overwritten method.
         * The call's types match the method's, kind for kind (a reference may be another class: it's
         * cast). Two mods replacing one body is a conflict, unless one's {@link #priority} is higher,
         * whose body it is then. Needs a descriptor; not for constructors. OPWGB's {@code @Overwrite}.
         */
        public MethodTarget replaceBody(String owner, String name, String descriptor, boolean onSelf) {
            if (this.descriptor == null) {
                throw new IllegalArgumentException("mod '" + modId + "': replaceBody of " + this.owner.className + "#" + this.name
                        + " needs the method's descriptor: one body for one method");
            }
            registry.addBody(this.owner.className, modId, this.name, this.descriptor, owner, name, descriptor, onSelf, priority);
            return this;
        }

        /** Runs the hook before the first instruction of the method. Observes only. */
        public MethodTarget atHead(Hook hook) {
            registry.addHook(owner.className, modId, name, descriptor, TransformRegistry.Where.HEAD, hook, 0);
            return this;
        }

        /** Runs the hook before every normal return (not on exceptions). Observes only. */
        public MethodTarget atReturn(Hook hook) {
            registry.addHook(owner.className, modId, name, descriptor, TransformRegistry.Where.RETURN, hook, 0);
            return this;
        }

        /**
         * Runs the hook before the first instruction. It sees the original arguments and can ask
         * to change them or to skip the method; see {@link HookContext} for how requests from
         * several mods are merged. Not supported on constructors.
         */
        public MethodTarget interceptHead(ContextHook hook) {
            registry.addHook(owner.className, modId, name, descriptor, TransformRegistry.Where.INTERCEPT_HEAD, hook, priority);
            return this;
        }

        /**
         * Runs the hook before every normal return. It sees the arguments and the value vanilla
         * returns, and can ask to change that value; see {@link HookContext}.
         */
        public MethodTarget interceptReturn(ContextHook hook) {
            registry.addHook(owner.className, modId, name, descriptor, TransformRegistry.Where.INTERCEPT_RETURN, hook, priority);
            return this;
        }

        /**
         * Runs the hook right before every {@code call} this method makes (since 1.13). Observes
         * only. The call is named like {@link Rgct#call(Redirect.Call1)}: {@code Rgct.call(Foo::bar)},
         * or by strings for one Java won't let a mod write. In a constructor, {@code self} is null.
         *
         * <pre>{@code
         * .method("tick")
         * .atCall(Rgct.call(Player::jumpFromGround), self -> ...)
         * }</pre>
         */
        public MethodTarget atCall(Call call, Hook hook) {
            return atCall(call, -1, hook);
        }

        /** {@link #atCall(Call, Hook)} at the {@code nth} such call only, counting from 0 in the method's order. */
        public MethodTarget atCall(Call call, int nth, Hook hook) {
            registry.addCallHook(owner.className, modId, name, descriptor, TransformRegistry.Where.CALL, call, nth, hook, 0);
            return this;
        }

        /** Runs the hook right after every {@code call} this method makes, once it has returned (since 1.13). Observes only. */
        public MethodTarget afterCall(Call call, Hook hook) {
            return afterCall(call, -1, hook);
        }

        /** {@link #afterCall(Call, Hook)} at the {@code nth} such call only, counting from 0. */
        public MethodTarget afterCall(Call call, int nth, Hook hook) {
            registry.addCallHook(owner.className, modId, name, descriptor, TransformRegistry.Where.AFTER_CALL, call, nth, hook, 0);
            return this;
        }

        /**
         * {@link #interceptHead}, right before every {@code call} this method makes (since 1.13):
         * the hook sees the method's arguments as they are by then, may ask to change them (from
         * there on: the call's own arguments are already made), and may cancel the method there,
         * with a value for a method that returns one. Merged with other mods' as at the head.
         */
        public MethodTarget interceptCall(Call call, ContextHook hook) {
            return interceptCall(call, -1, hook);
        }

        /** {@link #interceptCall(Call, ContextHook)} at the {@code nth} such call only, counting from 0. */
        public MethodTarget interceptCall(Call call, int nth, ContextHook hook) {
            registry.addCallHook(owner.className, modId, name, descriptor, TransformRegistry.Where.INTERCEPT_CALL, call, nth, hook, priority);
            return this;
        }

        /**
         * {@link #interceptCall}, right after every {@code call} this method makes, once it has
         * returned (since 1.22): the hook sees the method's arguments and locals as they are by
         * then, may change them, and may cancel the method there. What the call returned isn't the
         * hook's: change it with {@link #modifyResult}. Mixin's {@code @Inject} with
         * {@code shift = AFTER}.
         */
        public MethodTarget interceptAfterCall(Call call, ContextHook hook) {
            return interceptAfterCall(call, -1, hook);
        }

        /** {@link #interceptAfterCall(Call, ContextHook)} at the {@code nth} such call only, counting from 0. */
        public MethodTarget interceptAfterCall(Call call, int nth, ContextHook hook) {
            registry.addCallHook(owner.className, modId, name, descriptor, TransformRegistry.Where.INTERCEPT_AFTER_CALL, call, nth, hook, priority);
            return this;
        }

        /**
         * Replaces a call this method makes: every {@code call} inside it calls {@code replacement}
         * instead, with the same arguments (the receiver first, for an instance method), and the
         * method goes on with what the replacement returned. One mod per call: two mods
         * redirecting the same call in the same method is a conflict, reported at startup.
         *
         * <pre>{@code
         * .method("extractSectionDrawGroups")
         * .redirect(ChunkSectionLayer::values, MyMod::layers)
         * }</pre>
         *
         * <p>Costs nothing at run time: the call site is bound once to the replacement, which the
         * JIT inlines like the original. Unlike intercept hooks, nothing is boxed or wrapped. For
         * calls that return nothing, use {@link #redirectVoid}. A {@code new} is redirected too:
         * name it {@code Foo::new}, and the replacement, a factory taking the constructor's
         * arguments, makes the object instead (since 1.5.0). A call Java won't let a mod write (a
         * private method, a {@code super} call) is named by strings: {@link Rgct#call},
         * {@link Rgct#superCall} (since 1.6).
         *
         * <p>Safe inside {@code transform()}: as a mod class loads, RGCT rewrites its redirect
         * lambdas so they're written down by name, and looked up only when the game first makes
         * the call. {@code Player::getName} here loads no {@code Player}. (Anything the lambda
         * captures is still evaluated, so capture nothing from the game.)
         *
         * @param call        the call to replace, as a method reference ({@code Foo::bar}) or a
         *                    lambda making exactly that one call
         * @param replacement what to call instead: a method reference or a lambda of the same shape
         */
        public <R> MethodTarget redirect(Redirect.Call0<R> call, Redirect.Call0<R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, R> MethodTarget redirect(Redirect.Call1<A, R> call, Redirect.Call1<A, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, R> MethodTarget redirect(Redirect.Call2<A, B, R> call, Redirect.Call2<A, B, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, R> MethodTarget redirect(Redirect.Call3<A, B, C, R> call, Redirect.Call3<A, B, C, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, R> MethodTarget redirect(Redirect.Call4<A, B, C, D, R> call, Redirect.Call4<A, B, C, D, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, R> MethodTarget redirect(Redirect.Call5<A, B, C, D, E, R> call, Redirect.Call5<A, B, C, D, E, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, R> MethodTarget redirect(Redirect.Call6<A, B, C, D, E, F, R> call, Redirect.Call6<A, B, C, D, E, F, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, R> MethodTarget redirect(Redirect.Call7<A, B, C, D, E, F, G, R> call, Redirect.Call7<A, B, C, D, E, F, G, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H, R> MethodTarget redirect(Redirect.Call8<A, B, C, D, E, F, G, H, R> call, Redirect.Call8<A, B, C, D, E, F, G, H, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H, I, R> MethodTarget redirect(Redirect.Call9<A, B, C, D, E, F, G, H, I, R> call, Redirect.Call9<A, B, C, D, E, F, G, H, I, R> replacement) {
            return redirectAny(call, replacement);
        }

        /** {@link #redirect} for a call that returns nothing. */
        public MethodTarget redirectVoid(Redirect.Do0 call, Redirect.Do0 replacement) {
            return redirectAny(call, replacement);
        }

        public <A> MethodTarget redirectVoid(Redirect.Do1<A> call, Redirect.Do1<A> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B> MethodTarget redirectVoid(Redirect.Do2<A, B> call, Redirect.Do2<A, B> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C> MethodTarget redirectVoid(Redirect.Do3<A, B, C> call, Redirect.Do3<A, B, C> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D> MethodTarget redirectVoid(Redirect.Do4<A, B, C, D> call, Redirect.Do4<A, B, C, D> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E> MethodTarget redirectVoid(Redirect.Do5<A, B, C, D, E> call, Redirect.Do5<A, B, C, D, E> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F> MethodTarget redirectVoid(Redirect.Do6<A, B, C, D, E, F> call, Redirect.Do6<A, B, C, D, E, F> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G> MethodTarget redirectVoid(Redirect.Do7<A, B, C, D, E, F, G> call, Redirect.Do7<A, B, C, D, E, F, G> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H> MethodTarget redirectVoid(Redirect.Do8<A, B, C, D, E, F, G, H> call, Redirect.Do8<A, B, C, D, E, F, G, H> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H, I> MethodTarget redirectVoid(Redirect.Do9<A, B, C, D, E, F, G, H, I> call, Redirect.Do9<A, B, C, D, E, F, G, H, I> replacement) {
            return redirectAny(call, replacement);
        }

        /**
         * {@link #redirect} for a call named by strings ({@link Rgct#call}, {@link Rgct#superCall}):
         * a private, package-private or protected method, or a {@code super} call (since 1.6). The
         * compiler can't check the replacement against strings: it must take the receiver (for an
         * instance method) and then the call's arguments, and return what it returns. A replacement
         * that doesn't fit stops the game, naming both, the first time the call is made.
         */
        public <R> MethodTarget redirect(Call call, Redirect.Call0<R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, R> MethodTarget redirect(Call call, Redirect.Call1<A, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B, R> MethodTarget redirect(Call call, Redirect.Call2<A, B, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C, R> MethodTarget redirect(Call call, Redirect.Call3<A, B, C, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D, R> MethodTarget redirect(Call call, Redirect.Call4<A, B, C, D, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D,E, R> MethodTarget redirect(Call call, Redirect.Call5<A, B, C, D, E, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D,E,F, R> MethodTarget redirect(Call call, Redirect.Call6<A, B, C, D, E, F, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D,E,F,G, R> MethodTarget redirect(Call call, Redirect.Call7<A, B, C, D, E, F, G, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D,E,F,G,H, R> MethodTarget redirect(Call call, Redirect.Call8<A, B, C, D, E, F, G, H, R> replacement) {
            return redirectAny(call, replacement);
        }

        public <A,B,C,D,E,F,G,H,I, R> MethodTarget redirect(Call call, Redirect.Call9<A, B, C, D, E, F, G, H, I, R> replacement) {
            return redirectAny(call, replacement);
        }

        /** {@link #redirect(Call, Redirect.Call0)} for a call that returns nothing. */
        public MethodTarget redirectVoid(Call call, Redirect.Do0 replacement) {
            return redirectAny(call, replacement);
        }

        public <A> MethodTarget redirectVoid(Call call, Redirect.Do1<A> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B> MethodTarget redirectVoid(Call call, Redirect.Do2<A, B> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C> MethodTarget redirectVoid(Call call, Redirect.Do3<A, B, C> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D> MethodTarget redirectVoid(Call call, Redirect.Do4<A, B, C, D> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E> MethodTarget redirectVoid(Call call, Redirect.Do5<A, B, C, D, E> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F> MethodTarget redirectVoid(Call call, Redirect.Do6<A, B, C, D, E, F> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G> MethodTarget redirectVoid(Call call, Redirect.Do7<A, B, C, D, E, F, G> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H> MethodTarget redirectVoid(Call call, Redirect.Do8<A, B, C, D, E, F, G, H> replacement) {
            return redirectAny(call, replacement);
        }

        public <A, B, C, D, E, F, G, H, I> MethodTarget redirectVoid(Call call, Redirect.Do9<A, B, C, D, E, F, G, H, I> replacement) {
            return redirectAny(call, replacement);
        }

        /**
         * Wraps a call this method makes (since 1.14): every {@code call} inside it goes through
         * {@code wrapper}, which gets the call's values (the receiver first, for an instance method)
         * and the call itself as {@code original}, to make once, never, or with other values.
         * Unlike {@link #redirect}, wraps stack: every mod's wrapper of one call runs, each around
         * the next, the first in load order outermost. Around a redirect, if a mod has one there.
         *
         * <pre>{@code
         * .method("travel")
         * .wrap(Entity::isSprinting, (self, original) -> original.call(self) && !tired(self))
         * }</pre>
         *
         * <p>The shapes match the call's, so the compiler checks the wrapper, and an implicit lambda
         * gets its types from the call. The values reach {@code original} boxed, which escape
         * analysis usually takes back out; for no cost at all, a single mod can {@link #redirect}.
         * A {@code new} can't be wrapped (redirect it). For calls that return nothing, use
         * {@link #wrapVoid}; for a call named by strings, the {@code wrap(Call, ...)} forms.
         */
        public <R> MethodTarget wrap(Redirect.Call0<R> call, Redirect.WrapCall0<R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, R> MethodTarget wrap(Redirect.Call1<A, R> call, Redirect.WrapCall1<A, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, R> MethodTarget wrap(Redirect.Call2<A, B, R> call, Redirect.WrapCall2<A, B, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, R> MethodTarget wrap(Redirect.Call3<A, B, C, R> call, Redirect.WrapCall3<A, B, C, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, R> MethodTarget wrap(Redirect.Call4<A, B, C, D, R> call, Redirect.WrapCall4<A, B, C, D, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, E, R> MethodTarget wrap(Redirect.Call5<A, B, C, D, E, R> call, Redirect.WrapCall5<A, B, C, D, E, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, E, F, R> MethodTarget wrap(Redirect.Call6<A, B, C, D, E, F, R> call, Redirect.WrapCall6<A, B, C, D, E, F, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, E, F, G, R> MethodTarget wrap(Redirect.Call7<A, B, C, D, E, F, G, R> call, Redirect.WrapCall7<A, B, C, D, E, F, G, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, E, F, G, H, R> MethodTarget wrap(Redirect.Call8<A, B, C, D, E, F, G, H, R> call, Redirect.WrapCall8<A, B, C, D, E, F, G, H, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, E, F, G, H, I, R> MethodTarget wrap(Redirect.Call9<A, B, C, D, E, F, G, H, I, R> call, Redirect.WrapCall9<A, B, C, D, E, F, G, H, I, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        /** {@link #wrap} for a call that returns nothing: the wrapper may skip it, which Mixin calls a condition. */
        public MethodTarget wrapVoid(Redirect.Do0 call, Redirect.WrapDo0 wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A> MethodTarget wrapVoid(Redirect.Do1<A> call, Redirect.WrapDo1<A> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B> MethodTarget wrapVoid(Redirect.Do2<A, B> call, Redirect.WrapDo2<A, B> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C> MethodTarget wrapVoid(Redirect.Do3<A, B, C> call, Redirect.WrapDo3<A, B, C> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D> MethodTarget wrapVoid(Redirect.Do4<A, B, C, D> call, Redirect.WrapDo4<A, B, C, D> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D, E> MethodTarget wrapVoid(Redirect.Do5<A, B, C, D, E> call, Redirect.WrapDo5<A, B, C, D, E> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D, E, F> MethodTarget wrapVoid(Redirect.Do6<A, B, C, D, E, F> call, Redirect.WrapDo6<A, B, C, D, E, F> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D, E, F, G> MethodTarget wrapVoid(Redirect.Do7<A, B, C, D, E, F, G> call, Redirect.WrapDo7<A, B, C, D, E, F, G> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D, E, F, G, H> MethodTarget wrapVoid(Redirect.Do8<A, B, C, D, E, F, G, H> call, Redirect.WrapDo8<A, B, C, D, E, F, G, H> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D, E, F, G, H, I> MethodTarget wrapVoid(Redirect.Do9<A, B, C, D, E, F, G, H, I> call, Redirect.WrapDo9<A, B, C, D, E, F, G, H, I> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        /**
         * {@link #wrap} for a call named by strings or by {@link Rgct#call(Redirect.Call1)}. The
         * compiler can't check the wrapper against the call: give the lambda's types. One that
         * doesn't fit stops the game, naming both, the first time the call is made.
         */
        public <R> MethodTarget wrap(Call call, Redirect.WrapCall0<R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, R> MethodTarget wrap(Call call, Redirect.WrapCall1<A, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, R> MethodTarget wrap(Call call, Redirect.WrapCall2<A, B, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, R> MethodTarget wrap(Call call, Redirect.WrapCall3<A, B, C, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, R> MethodTarget wrap(Call call, Redirect.WrapCall4<A, B, C, D, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, E, R> MethodTarget wrap(Call call, Redirect.WrapCall5<A, B, C, D, E, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, E, F, R> MethodTarget wrap(Call call, Redirect.WrapCall6<A, B, C, D, E, F, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, E, F, G, R> MethodTarget wrap(Call call, Redirect.WrapCall7<A, B, C, D, E, F, G, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, E, F, G, H, R> MethodTarget wrap(Call call, Redirect.WrapCall8<A, B, C, D, E, F, G, H, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        public <A, B, C, D, E, F, G, H, I, R> MethodTarget wrap(Call call, Redirect.WrapCall9<A, B, C, D, E, F, G, H, I, R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        /**
         * {@link #wrap} of a call of any number of values (since 1.43), for one of more than nine,
         * receiver included, which no {@code WrapCall<n>} has room for: the wrapper gets them in one
         * array, its receiver first, and an original taking them the same way. Mixin's
         * {@code @ModifyArgs} and {@code @WrapOperation} have no such limit, and OPWGB's wraps use it.
         */
        public <R> MethodTarget wrapMany(Call call, Redirect.WrapCallMany<R> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP, wrapper);
        }

        /** {@link #wrapMany} for a call that returns nothing. */
        public MethodTarget wrapManyVoid(Call call, Redirect.WrapDoMany wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        /** {@link #wrapVoid} for a call named by strings or by {@link Rgct#call(Redirect.Call1)}. */
        public MethodTarget wrapVoid(Call call, Redirect.WrapDo0 wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A> MethodTarget wrapVoid(Call call, Redirect.WrapDo1<A> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B> MethodTarget wrapVoid(Call call, Redirect.WrapDo2<A, B> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C> MethodTarget wrapVoid(Call call, Redirect.WrapDo3<A, B, C> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D> MethodTarget wrapVoid(Call call, Redirect.WrapDo4<A, B, C, D> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D, E> MethodTarget wrapVoid(Call call, Redirect.WrapDo5<A, B, C, D, E> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D, E, F> MethodTarget wrapVoid(Call call, Redirect.WrapDo6<A, B, C, D, E, F> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D, E, F, G> MethodTarget wrapVoid(Call call, Redirect.WrapDo7<A, B, C, D, E, F, G> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D, E, F, G, H> MethodTarget wrapVoid(Call call, Redirect.WrapDo8<A, B, C, D, E, F, G, H> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        public <A, B, C, D, E, F, G, H, I> MethodTarget wrapVoid(Call call, Redirect.WrapDo9<A, B, C, D, E, F, G, H, I> wrapper) {
            return wrapAny(call, Wraps.Kind.WRAP_VOID, wrapper);
        }

        /**
         * Changes argument {@code n} of every {@code call} this method makes, counted from 0 without
         * the receiver, on its way into the call (since 1.14). Layers like {@link #wrap}, the first in
         * load order outermost: it changes an argument first, and a result last. A plain filter:
         * nothing is made for it but the boxing of a primitive.
         *
         * <pre>{@code
         * .method("travel")
         * .modifyArg(Rgct.call(Entity::setDeltaMovement), 0, (Vec3 v) -> v.scale(1.1))
         * }</pre>
         */
        public <T> MethodTarget modifyArg(Call call, int n, Redirect.Modify<T> change) {
            registry.addWrap(owner.className, modId, name, descriptor, call, Wraps.Kind.MODIFY_ARG, n, change);
            return this;
        }

        /** Changes what every {@code call} this method makes returns, before the method sees it (since 1.14). Stacks like {@link #modifyArg}. */
        public <T> MethodTarget modifyResult(Call call, Redirect.Modify<T> change) {
            registry.addWrap(owner.className, modId, name, descriptor, call, Wraps.Kind.MODIFY_RESULT, -1, change);
            return this;
        }

        /**
         * {@link #modifyArg(Call, int, Redirect.Modify)} that also sees the method's local variables
         * where the call is made, and may set them (since 1.17). Mixin's {@code @ModifyArg} with
         * {@code @Local}.
         *
         * <pre>{@code
         * .modifyArg(Rgct.call(Player::damage), 0, (Float f, Here here) -> f * (int) here.local("combo"))
         * }</pre>
         */
        public <T> MethodTarget modifyArg(Call call, int n, Redirect.ModifyHere<T> change) {
            registry.addWrap(owner.className, modId, name, descriptor, call, Wraps.Kind.MODIFY_ARG, n, change, true);
            return this;
        }

        /** {@link #modifyResult(Call, Redirect.Modify)} that also sees, and may set, the locals where the call is made (since 1.17). */
        public <T> MethodTarget modifyResult(Call call, Redirect.ModifyHere<T> change) {
            registry.addWrap(owner.className, modId, name, descriptor, call, Wraps.Kind.MODIFY_RESULT, -1, change, true);
            return this;
        }

        /**
         * {@link #wrapMethod} of a method of more than nine values, its object counted (since 1.43):
         * the wrapper gets them in one array, its object first, and an original taking them the same
         * way ({@link #wrapMany}'s shapes).
         */
        public <R> MethodTarget wrapMethodMany(Redirect.WrapCallMany<R> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        /** {@link #wrapMethodMany} for a method that returns nothing. */
        public MethodTarget wrapMethodManyVoid(Redirect.WrapDoMany wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        /**
         * Wraps the whole method (since 1.24): the wrapper gets the method's values (its object
         * first, unless it's static) and {@code original}, the method's body (with whatever other
         * mods did inside it), to call or not, any number of times. Mixin's {@code @WrapMethod}.
         * Name the method with its descriptor ({@code method(name, descriptor)}); constructors
         * can't be wrapped whole. Several mods' wrappers nest, the first in load order outermost.
         *
         * <pre>{@code
         * rgct.target("net.minecraft.world.entity.LivingEntity")
         *     .method("getJumpPower", "()F")
         *     .wrapMethod((Object self, Redirect.Call1<Object, Float> original) -> original.call(self) * 2);
         * }</pre>
         */
        public <R> MethodTarget wrapMethod(Redirect.WrapCall0<R> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, R> MethodTarget wrapMethod(Redirect.WrapCall1<A, R> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, R> MethodTarget wrapMethod(Redirect.WrapCall2<A, B, R> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, R> MethodTarget wrapMethod(Redirect.WrapCall3<A, B, C, R> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D, R> MethodTarget wrapMethod(Redirect.WrapCall4<A, B, C, D, R> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D, E, R> MethodTarget wrapMethod(Redirect.WrapCall5<A, B, C, D, E, R> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D, E, F, R> MethodTarget wrapMethod(Redirect.WrapCall6<A, B, C, D, E, F, R> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D, E, F, G, R> MethodTarget wrapMethod(Redirect.WrapCall7<A, B, C, D, E, F, G, R> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D, E, F, G, H, R> MethodTarget wrapMethod(Redirect.WrapCall8<A, B, C, D, E, F, G, H, R> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D, E, F, G, H, I, R> MethodTarget wrapMethod(Redirect.WrapCall9<A, B, C, D, E, F, G, H, I, R> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        /** {@link #wrapMethod} for a method that returns nothing: the wrapper may skip it. */
        public MethodTarget wrapMethodVoid(Redirect.WrapDo0 wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A> MethodTarget wrapMethodVoid(Redirect.WrapDo1<A> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B> MethodTarget wrapMethodVoid(Redirect.WrapDo2<A, B> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C> MethodTarget wrapMethodVoid(Redirect.WrapDo3<A, B, C> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D> MethodTarget wrapMethodVoid(Redirect.WrapDo4<A, B, C, D> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D, E> MethodTarget wrapMethodVoid(Redirect.WrapDo5<A, B, C, D, E> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D, E, F> MethodTarget wrapMethodVoid(Redirect.WrapDo6<A, B, C, D, E, F> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D, E, F, G> MethodTarget wrapMethodVoid(Redirect.WrapDo7<A, B, C, D, E, F, G> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D, E, F, G, H> MethodTarget wrapMethodVoid(Redirect.WrapDo8<A, B, C, D, E, F, G, H> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        public <A, B, C, D, E, F, G, H, I> MethodTarget wrapMethodVoid(Redirect.WrapDo9<A, B, C, D, E, F, G, H, I> wrapper) {
            registry.addMethodWrap(owner.className, modId, name, descriptor, wrapper);
            return this;
        }

        /**
         * A wrap of {@code call} (since 1.41) that is, where it's the call's only layer, compiled in: a
         * call of {@code owner.name descriptor} in the call's place, no hook between, the JIT inlining
         * it as the game's own code. It takes the call's values (its receiver first) and, after them,
         * the first of the method's arguments it has room for, and returns what the call does; on the
         * object ({@code onSelf}: a method of an interface the class gets by a graft) or static. Where
         * other layers wrap the same call too, {@code wrapper} (a {@code Redirect.WrapCall<n>} or
         * {@code WrapDo<n>}, as for {@link #wrap}) is this one's layer, and the original goes to the
         * next. OPWGB's {@code @Redirect}.
         */
        public MethodTarget wrapCompiled(Call call, Object wrapper, String owner, String name, String descriptor, boolean onSelf) {
            if (owner == null || name == null || descriptor == null) {
                throw new IllegalArgumentException("mod '" + modId + "': wrapCompiled in " + this.owner.className + "#" + this.name
                        + " names the method it's compiled as: its owner, name and descriptor");
            }
            MethodTypeDesc.ofDescriptor(descriptor);
            String shape = wrapper == null ? "" : java.util.Arrays.stream(wrapper.getClass().getInterfaces())
                    .map(Class::getSimpleName).filter(s -> s.startsWith("WrapCall") || s.startsWith("WrapDo")).findFirst().orElse("");
            Wraps.Kind kind = shape.startsWith("WrapDo") ? Wraps.Kind.WRAP_VOID : Wraps.Kind.WRAP;
            registry.addWrap(this.owner.className, modId, this.name, this.descriptor, call, kind, -1, wrapper, false,
                    new Wraps.Direct(owner.replace('.', '/'), name, descriptor, onSelf));
            return this;
        }

        private MethodTarget wrapAny(Object call, Wraps.Kind kind, Object wrapper) {
            registry.addWrap(owner.className, modId, name, descriptor, call, kind, -1, wrapper);
            return this;
        }

        private MethodTarget redirectAny(Object call, Object replacement) {
            registry.addRedirect(owner.className, modId, name, descriptor, call, replacement);
            return this;
        }

        /** Back to the class, to patch another method. */
        public ClassTarget and() {
            return owner;
        }
    }
}
