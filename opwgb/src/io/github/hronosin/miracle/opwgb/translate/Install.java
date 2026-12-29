package io.github.hronosin.miracle.opwgb.translate;

import io.github.hronosin.miracle.rgct.ContextHook;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import io.github.hronosin.miracle.rgct.TransformRegistry;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A plan's lines put to RGCT (since 1.40): what OPWGB's runtime ({@code Translated}) registers
 * for a translated mod, and what the translator registers on a scratch RGCT, with stand-in hooks,
 * for the plan it has just written. Both go through this one class, so a line RGCT refuses is
 * refused when translating (and by {@code miracle exhume}), never first in the game.
 *
 * <p>What isn't RGCT's (the handlers' hooks, the entrypoints, the mixin configs' plugins) is the
 * {@link Side}'s.
 */
public final class Install {

    private Install() {
    }

    /** What the lines need besides RGCT: the hooks that call the handlers, and what a running game decides. */
    public interface Side {
        /** Where the mod's classes are read from (a graft's interface), loading nothing. */
        ClassLoader loader();

        /** An {@code entry} line: an entrypoint. */
        default void entry(String[] f) {
        }

        /** A {@code config} line: a mixin config, its plugin's class or {@code -}. */
        default void config(String[] f) {
        }

        /** Whether a mixin of this side ({@code common}, {@code client}, {@code server}) applies here. */
        boolean onThisSide(String side);

        /** Whether the mixin's config's plugin lets it apply to {@code target}. */
        default boolean chosen(String target, String mixin) {
            return true;
        }

        /**
         * An {@code absent} line (since 1.44): a mixin whose target, another mod's class, isn't
         * there; {@code absent <mixin> <side> <target> <config> <strict 0|1>}. Said as Mixin says
         * it, when the mixin's side and its config's plugin would take it.
         */
        default void absent(String[] f) {
        }

        /** A {@code client-only} line: the mod is left out (a client mod on a dedicated server). */
        default void clientOnly() {
        }

        /** An {@code inject} line's hook: the handler, with {@code sugar} its locals. */
        ContextHook inject(String[] f, String mixin, Sugar[] sugar);

        /** A {@code variable} line's hook. */
        ContextHook variable(String[] f, String mixin, Sugar[] sugar);

        /** A {@code wrap returnvalue} line's hook, at the method's returns. */
        ContextHook returnValue(String[] f, String mixin, Sugar[] sugar);

        /** A {@code wrap modifyarg} or {@code wrap expression} line's change. */
        Redirect.ModifyHere<?> change(String[] f, String mixin, Sugar[] sugar);

        /**
         * Any other {@code wrap} line's wrapper, as a handle taking the call's {@code n} values and
         * its original, all {@code Object}, and giving an {@code Object}.
         */
        MethodHandle wrapper(String[] f, String mixin, Sugar[] sugar, int n, boolean isVoid);

        /**
         * A {@code wrap method} line's wrapper: the method's {@code n} values and its body, as
         * {@link #wrapper}; its {@code @Share}s (since 1.44) it makes for this call of the method,
         * for the handlers inside it too.
         */
        MethodHandle wholeMethod(String[] f, String mixin, int n, int receiver, boolean isVoid, Sugar[] sugar);

        /** The hook that makes a method's {@code @Share} frame, at its head. */
        ContextHook shareEnter(String frame);

        /** The hook that ends it, at its returns. */
        ContextHook shareExit(String frame);
    }

    /** What was registered: the mixins applied, those a plugin left out, the things of the game opened; or a client-only mod's left out. */
    public record Installed(int applied, List<String> skipped, int opened, boolean clientOnly) {
    }

    /**
     * One {@code @Local}: an argument ({@code arg} from 0) or a local by name; in a {@code LocalRef}
     * unless {@code kind} is {@code v}. Or a {@code @Share}: {@code name} is what it's shared as,
     * {@code frame} the method whose call it lasts for.
     */
    public record Sugar(String kind, int arg, String name, String frame) {
        public static Sugar one(String tok, String frame) {
            int colon = tok.indexOf(':');
            String kind = tok.substring(0, colon);
            String where = tok.substring(colon + 1);
            return switch (where.charAt(0)) {
                case 'a' -> new Sugar(kind, Integer.parseInt(where.substring(1)), null, null);
                case 's' -> new Sugar(kind, -1, where.substring(1), frame);
                default -> new Sugar(kind, -1, where.substring(1), null);
            };
        }

        public boolean shared() {
            return frame != null;
        }
    }

    /** Thrown for a plan line RGCT (or this) refuses: the line and the mixin it's of. */
    public static final class Refused extends RuntimeException {
        public final String mixin;
        public final String[] line;

        Refused(String mixin, String[] line, RuntimeException cause) {
            super(cause.getMessage(), cause);
            this.mixin = mixin;
            this.line = line;
        }
    }

    /** Registers every line of {@code lines} with {@code rgct}; the first line refused throws what RGCT threw. */
    public static Installed run(Rgct rgct, List<String> lines, Side side) {
        return new Run(rgct, side).all(lines, null);
    }

    /** {@link #run}, every line tried: those refused go to {@code refused}, the rest are registered. */
    public static Installed run(Rgct rgct, List<String> lines, Side side, List<Refused> refused) {
        return new Run(rgct, side).all(lines, refused);
    }

    private static final class Run {
        private Rgct rgct;
        private final Side side;
        /** Each mixin on an RGCT of its own (the check: which mixins go together is the plugins' choice), or null. */
        private final java.util.function.Supplier<Rgct> fresh;
        private Rgct.ClassTarget target;
        private Rgct.ClassTarget own;                       // the mixin's own target, when it's elsewhere (onto)
        private String ownClass;
        private String targetClass;
        private String mixin;
        private final Map<String, Rgct.MethodTarget> shareFrames = new LinkedHashMap<>();
        /** The whole methods' wraps, registered last to first (since 1.44): {@link #wholes}. */
        private final List<Runnable> wholes = new ArrayList<>();
        private List<Refused> refusing;

        Run(Rgct rgct, Side side) {
            this(rgct, side, null);
        }

        Run(Rgct rgct, Side side, java.util.function.Supplier<Rgct> fresh) {
            this.rgct = rgct;
            this.side = side;
            this.fresh = fresh;
        }

        /** Each line; {@code refused} collects those refused (and the rest go on), or null: the first throws. */
        Installed all(List<String> lines, List<Refused> refused) {
            int applied = 0;
            int opened = 0;
            List<String> skipped = new ArrayList<>();
            refusing = refused;
            for (String line : lines) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] f = line.split("\t", -1);
                try {
                    switch (f[0]) {
                        case "entry" -> side.entry(f);
                        case "sesame" -> {
                            Rgct.Sesame how = Rgct.Sesame.valueOf(f[1].toUpperCase(java.util.Locale.ROOT));
                            Rgct.ClassTarget t = rgct.target(f[2]);
                            if (f[3].equals("-")) {
                                t.sesame(how);
                            } else if (f[4].equals("-")) {
                                t.sesame(how, f[3]);
                            } else {
                                t.sesame(how, f[3], f[4]);
                            }
                            opened++;
                        }
                        case "inject-interface" -> rgct.target(f[1]).graftAsIs(f[2], side.loader());
                        case "enum" -> {
                            // enum <enum> <constant> <constructor|-> <holder|-> <method|->: the class tweaker's
                            // field alone, or a constant an enum mixin makes (when that mixin applies)
                            if (f[3].equals("-")) {
                                rgct.target(f[1]).enumConstant(f[2]);
                            } else if (target != null) {
                                rgct.target(f[1]).enumConstant(f[2], f[3], enumArguments(f[4], f[5], side.loader()));
                            }
                        }
                        case "implement" -> {
                            if (mixin == null || target != null) {            // a mixin's: only when it applies
                                rgct.target(f[1]).implement(f[2]);
                            }
                        }
                        case "config" -> side.config(f);
                        case "absent" -> side.absent(f);
                        case "mixin" -> {
                            if (fresh != null) {
                                shares();
                                wholes();
                                rgct = fresh.get();
                            }
                            mixin = f[1];
                            String cls = f[3];
                            targetClass = cls;
                            ownClass = cls;
                            boolean sideOk = side.onThisSide(f[2]);
                            boolean apply = sideOk && side.chosen(cls, mixin);
                            target = apply ? rgct.target(cls) : null;
                            own = target;
                            if (apply) {
                                applied++;
                                if (!f[4].equals("-")) {
                                    target.graftAsIs(f[4], side.loader());
                                }
                            } else if (sideOk) {
                                skipped.add(mixin.substring(mixin.lastIndexOf('.') + 1));
                            }
                        }
                        case "onto" -> {
                            // what follows goes on a graft, where a method a mixin adds is ("-": back to the mixin's target)
                            if (own != null) {
                                target = f[1].equals("-") ? own : rgct.target(f[1]);
                                targetClass = f[1].equals("-") ? ownClass : f[1];
                            }
                        }
                        case "inject" -> {
                            if (target != null) {
                                inject(f);
                            }
                        }
                        case "variable" -> {
                            if (target != null) {
                                variable(f);
                            }
                        }
                        case "overwrite" -> {
                            if (target != null) {
                                // compiled in, as Mixin does (since OPWGB 1.9): no hook between the game and the handler
                                target.method(f[1], f[2]).replaceBody(f[3], f[4], f[5], f[6].equals("1"));
                            }
                        }
                        case "wrap" -> {
                            if (target != null) {
                                wrap(f);
                            }
                        }
                        case "client-only" -> {
                            side.clientOnly();
                            return new Installed(applied, skipped, opened, true);
                        }
                        default -> throw new IllegalStateException("OPWGB: the plan says '" + f[0]
                                + "', which this OPWGB doesn't know: translated by a newer one? Delete .miracle/translated to translate again.");
                    }
                } catch (RuntimeException e) {
                    if (refused == null) {
                        throw e;                    // in the game: as RGCT says it
                    }
                    refused.add(new Refused(mixin, f, e));
                }
            }
            shares();
            wholes();
            return new Installed(applied, skipped, opened, false);
        }

        /**
         * The {@code @WrapMethod}s, the last one first: MixinExtras wraps each one it's offered around
         * what's there ({@code WrapMethodApplicatorExtension.offerWrapper}), so the last applied is
         * outermost; RGCT's first registered is.
         */
        private void wholes() {
            for (Runnable w : wholes.reversed()) {
                w.run();
            }
            wholes.clear();
        }

        /** The {@code @Share} frames' ends, after the handlers. */
        private void shares() {
            for (var e : shareFrames.entrySet()) {
                e.getValue().interceptReturn(side.shareExit(e.getKey()));
            }
            shareFrames.clear();
        }

        // --- inject  method desc where  owner name desc self  cancellable require  callKind owner name desc nth  locals
        //     where: head, return, call (right before it), aftercall (right after it)

        private void inject(String[] f) {
            Sugar[] sugar = sugar(f.length > 15 ? f[15] : "-", f[1], f[2]);
            at(method(target, f[1], f[2]), f[3], f, side.inject(f, mixin, sugar));
        }

        // --- variable  method desc where  owner name desc self  var require  callKind owner name desc nth  locals

        private void variable(String[] f) {
            Sugar[] sugar = sugar(f[15], f[1], f[2]);
            at(method(target, f[1], f[2]), f[3], f, side.variable(f, mixin, sugar));
        }

        // --- wrap  method desc  kind  callKind owner name desc encore values void arg  owner name desc self  locals

        private void wrap(String[] f) {
            String kind = f[3];
            // a @WrapMethod's @Shares (since 1.44): the wrapper makes its frame; the body's, at its head, takes those in it
            Sugar[] sugar = sugar(f.length > 16 ? f[16] : "-", f[1], f[2]);
            Rgct.MethodTarget m = method(target, f[1], f[2]);
            if (kind.equals("returnvalue")) {
                m.interceptReturn(side.returnValue(f, mixin, sugar));
                return;
            }
            int n = Integer.parseInt(f[9]);
            boolean isVoid = f[10].equals("1");
            if (kind.equals("method")) {
                MethodHandle body = side.wholeMethod(f, mixin, n, Integer.parseInt(f[11]), isVoid, sugar);
                String of = mixin;
                wholes.add(() -> {
                    try {
                        register(m, isVoid ? "wrapMethodVoid" : "wrapMethod", null, n, isVoid, body, "a method");
                    } catch (RuntimeException e) {
                        if (refusing == null) {
                            throw e;
                        }
                        refusing.add(new Refused(of, f, e));
                    }
                });
                return;
            }
            Rgct.Call call = call(f[4], f[5], f[6], f[7]);
            int encore = Integer.parseInt(f[8]);
            if (encore >= 0) {
                call = call.encore(encore);
            }
            int arg = Integer.parseInt(f[11]);
            switch (kind) {
                case "modifyarg" -> m.modifyArg(call, arg, side.change(f, mixin, sugar));
                case "expression" -> m.modifyResult(call, side.change(f, mixin, sugar));
                case "redirect" -> {
                    MethodHandle body = side.wrapper(f, mixin, sugar, n, isVoid);
                    if (sugar.length == 0) {
                        // compiled in where it's the call's only layer, as Mixin puts a @Redirect's handler in the call's place
                        m.wrapCompiled(call, wrapper(n, isVoid, body, "a call"), f[12], f[13], f[14], f[15].equals("1"));
                    } else {
                        register(m, isVoid ? "wrapVoid" : "wrap", call, n, isVoid, body, "a call");
                    }
                }
                default -> register(m, isVoid ? "wrapVoid" : "wrap", call, n, isVoid, side.wrapper(f, mixin, sugar, n, isVoid), "a call");
            }
        }

        /**
         * The wrapper's shape: {@code Redirect.WrapCall<n>} (or {@code WrapDo<n>}), or past nine values
         * {@code WrapCallMany} ({@code WrapDoMany}), which takes them in one array.
         */
        private static Class<?> shape(int n, boolean isVoid) throws ClassNotFoundException {
            return Class.forName(Redirect.class.getName() + "$" + (isVoid ? "WrapDo" : "WrapCall") + (n > 9 ? "Many" : n));
        }

        /** {@code body}, taking the values and the original, as its shape takes them: in one array past nine. */
        private static MethodHandle shaped(int n, MethodHandle body) {
            return n > 9 ? body.asSpreader(0, Object[].class, n) : body;
        }

        /** An enum constant's arguments: the holder's static method, called when the enum is made. */
        private static java.util.function.Supplier<Object[]> enumArguments(String holder, String method, ClassLoader loader) {
            return () -> {
                try {
                    return (Object[]) Class.forName(holder, true, loader).getMethod(method).invoke(null);
                } catch (java.lang.reflect.InvocationTargetException e) {
                    throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("OPWGB: " + holder + "." + method + ": an enum constant's arguments", e);
                }
            };
        }

        /** A {@code Redirect.WrapCall<n>} (or {@code WrapDo<n>}, or one of many) of {@code body}. */
        private static Object wrapper(int n, boolean isVoid, MethodHandle body, String what) {
            try {
                return MethodHandleProxies.asInterfaceInstance(shape(n, isVoid), shaped(n, body));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("OPWGB: " + what + " of " + n + " values can't be wrapped", e);
            }
        }

        /** A wrap of {@code n} values, its wrapper's shape {@code Redirect.WrapCall<n>} or {@code WrapDo<n>}. */
        private static void register(Rgct.MethodTarget m, String how, Rgct.Call call, int n, boolean isVoid, MethodHandle body,
                                     String what) {
            try {
                Class<?> shape = shape(n, isVoid);
                Object wrapper = MethodHandleProxies.asInterfaceInstance(shape, shaped(n, body));
                if (n > 9) {
                    how = how.replaceFirst("^(wrap|wrapMethod)(Void)?$", "$1Many$2");   // wrapMany, wrapMethodManyVoid...
                }
                if (call == null) {
                    Rgct.MethodTarget.class.getMethod(how, shape).invoke(m, wrapper);
                } else {
                    Rgct.MethodTarget.class.getMethod(how, Rgct.Call.class, shape).invoke(m, call, wrapper);
                }
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("OPWGB: " + what + " of " + n + " values can't be wrapped", e);
            }
        }

        /** A handler's locals, from the plan; a method with {@code @Share}s gets its frame: made at its head, gone at its returns. */
        private Sugar[] sugar(String spec, String name, String desc) {
            if (spec.equals("-")) {
                return new Sugar[0];
            }
            String where = targetClass + "#" + name + desc;
            String[] toks = spec.split(",");
            Sugar[] out = new Sugar[toks.length];
            for (int i = 0; i < toks.length; i++) {
                out[i] = Sugar.one(toks[i], where);
                if (out[i].shared() && !shareFrames.containsKey(where)) {
                    Rgct.MethodTarget m = method(target, name, desc);
                    m.interceptHead(side.shareEnter(where));    // before the handlers that share: registered first
                    shareFrames.put(where, m);
                }
            }
            return out;
        }
    }

    /** The method a line names: {@code *} for every overload. */
    public static Rgct.MethodTarget method(Rgct.ClassTarget target, String name, String desc) {
        return desc.equals("*") ? target.method(name) : target.method(name, desc);
    }

    /** Where the hook goes: {@code f}'s where, and its call (fields 10 to 14). */
    static void at(Rgct.MethodTarget m, String where, String[] f, ContextHook hook) {
        switch (where) {
            case "head" -> m.interceptHead(hook);
            case "return" -> m.interceptReturn(hook);
            case "call" -> m.interceptCall(call(f[10], f[11], f[12], f[13]), Integer.parseInt(f[14]), hook);
            case "aftercall" -> m.interceptAfterCall(call(f[10], f[11], f[12], f[13]), Integer.parseInt(f[14]), hook);
            default -> throw new IllegalStateException("OPWGB: an injection at '" + where + "', which this OPWGB doesn't know");
        }
    }

    /** The call a line names, by its kind. */
    public static Rgct.Call call(String kind, String owner, String name, String desc) {
        return switch (kind) {
            case "call" -> Rgct.call(owner, name, desc);
            case "super" -> Rgct.superCall(owner, name, desc);
            case "harvest" -> Rgct.harvest(owner, name, desc);
            case "sow" -> Rgct.sow(owner, name, desc);
            case "element" -> Rgct.harvest(owner, name, desc).element();
            case "new" -> Rgct.construct(owner, desc);
            case "allocate" -> Rgct.allocate(owner, desc);
            case "delegate" -> Rgct.constructorCall(owner, desc);
            case "instanceof" -> Rgct.instanceOf(owner);
            case "store" -> Rgct.store(name, desc);
            case "load" -> Rgct.load(name, desc);
            case "operation" -> desc.indexOf(')') == 2 ? Rgct.negation(desc.substring(1, 2)) : Rgct.operation(name, desc.substring(1, 2));
            case "compare" -> switch (desc) {
                case "(II)Z" -> Rgct.compare(name, "I");
                case "(I)Z" -> Rgct.compareToZero(name);
                case "(Ljava/lang/Object;)Z" -> Rgct.compareToNull(name);
                default -> Rgct.compare(name, "Ljava/lang/Object;");
            };
            case "lambda" -> Rgct.lambda(owner, name, desc);
            case "constant" -> switch (desc) {
                case "I" -> Rgct.constant(Integer.parseInt(name));
                case "J" -> Rgct.constant(Long.parseLong(name));
                case "F" -> Rgct.constant(Float.parseFloat(name));
                case "D" -> Rgct.constant(Double.parseDouble(name));
                case "Ljava/lang/Class;" -> Rgct.classLiteral(name);
                default -> Rgct.constant(name);
            };
            default -> throw new IllegalStateException("OPWGB: unknown call kind " + kind);
        };
    }

    // --- the translator's check ---------------------------------------------------------------------

    /**
     * Every line of a plan registered on a scratch RGCT, as the game would register it, with
     * stand-in hooks and every mixin applied (both sides, whatever a plugin would say), each mixin
     * on an RGCT of its own (which of them go together is the plugins' to say, in the game): each
     * line RGCT refuses, with why. {@code classes}: the translated jar's entries (a graft's interface is
     * read from there).
     */
    public static List<Refused> check(String modId, List<String> lines, Map<String, byte[]> classes) {
        ClassLoader loader = new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                byte[] b = classes.get(name);
                return b == null ? null : new ByteArrayInputStream(b);
            }
        };
        List<Refused> refused = new ArrayList<>();
        new Run(new TransformRegistry().viewFor(modId), new CheckSide(loader), () -> new TransformRegistry().viewFor(modId))
                .all(lines, refused);
        return refused;
    }

    /** Stand-ins for the handlers: hooks of the right shapes that do nothing. */
    private record CheckSide(ClassLoader loader) implements Side {
        @Override
        public boolean onThisSide(String side) {
            return true;
        }

        @Override
        public ContextHook inject(String[] f, String mixin, Sugar[] sugar) {
            return ctx -> {
            };
        }

        @Override
        public ContextHook variable(String[] f, String mixin, Sugar[] sugar) {
            return ctx -> {
            };
        }

        @Override
        public ContextHook returnValue(String[] f, String mixin, Sugar[] sugar) {
            return ctx -> {
            };
        }

        @Override
        public Redirect.ModifyHere<?> change(String[] f, String mixin, Sugar[] sugar) {
            return (Object v, io.github.hronosin.miracle.rgct.Here here) -> v;
        }

        @Override
        public MethodHandle wrapper(String[] f, String mixin, Sugar[] sugar, int n, boolean isVoid) {
            return nothing(n + 1);
        }

        @Override
        public MethodHandle wholeMethod(String[] f, String mixin, int n, int receiver, boolean isVoid, Sugar[] sugar) {
            return nothing(n + 1);
        }

        @Override
        public ContextHook shareEnter(String frame) {
            return ctx -> {
            };
        }

        @Override
        public ContextHook shareExit(String frame) {
            return ctx -> {
            };
        }

        private static MethodHandle nothing(int values) {
            return MethodHandles.dropArguments(MethodHandles.constant(Object.class, null), 0,
                    Collections.nCopies(values, Object.class));
        }
    }

    /** A handler's own name, as the mixin has it: the graft's is the mod's prefix and the mixin's name before it. */
    private static String handler(String name, String mixin) {
        if (mixin == null) {
            return name;
        }
        String simple = mixin.substring(mixin.lastIndexOf('.') + 1);
        simple = simple.substring(simple.lastIndexOf('$') + 1);
        int at = name.indexOf(simple + "$");
        return at < 0 ? name : name.substring(at + simple.length() + 1);
    }

    /** {@link #check}'s refusals as the translator's problems, each put on its mixin (a line's handler named). */
    static List<Mixins.Problem> problems(List<Refused> refused) {
        List<Mixins.Problem> out = new ArrayList<>();
        for (Refused r : refused) {
            String[] f = r.line;
            String head = switch (f[0]) {
                case "inject" -> "@Inject " + handler(f[5], r.mixin);
                case "variable" -> "@ModifyVariable " + handler(f[5], r.mixin);
                case "overwrite" -> "@Overwrite " + f[4];
                case "wrap" -> "@" + switch (f[3]) {
                    case "returnvalue" -> "ModifyReturnValue";
                    case "method" -> "WrapMethod";
                    case "modifyarg" -> "ModifyArg";
                    case "args" -> "ModifyArgs";
                    case "redirect" -> "Redirect";
                    case "operation" -> "WrapOperation";
                    case "condition" -> "WrapWithCondition";
                    case "receiver" -> "ModifyReceiver";
                    case "instanceof" -> "ModifyConstant";
                    default -> f[4].equals("constant") ? "ModifyConstant" : "ModifyExpressionValue";
                } + " " + handler(f[13], r.mixin);
                default -> f[0] + " " + (f.length > 1 ? f[1] : "");
            };
            out.add(new Mixins.Problem(r.mixin == null ? null : r.mixin.replace('.', '/'),
                    head + ": RGCT refuses what it became: " + r.getMessage()));
        }
        return out;
    }
}
