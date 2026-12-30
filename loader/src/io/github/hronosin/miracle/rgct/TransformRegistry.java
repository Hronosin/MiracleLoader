package io.github.hronosin.miracle.rgct;

import io.github.hronosin.miracle.Log;

import java.lang.classfile.AccessFlags;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.DynamicCallSiteDesc;
import java.lang.constant.MethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Collects every mod's patches, then applies them to classes as they load.
 *
 * <p>Two phases: open (mods register patches) and frozen (the game runs, classes get patched).
 * Registration after the freeze is an error, since the classes may already be loaded.
 *
 * <p>Internal to the loader. Mods talk to {@link Rgct}.
 */
@io.github.hronosin.miracle.api.Internal
public final class TransformRegistry {

    enum Where {
        HEAD("@HEAD"), RETURN("@RETURN"), INTERCEPT_HEAD("intercept@HEAD"), INTERCEPT_RETURN("intercept@RETURN"),
        CALL("@CALL"), AFTER_CALL("@AFTER_CALL"), INTERCEPT_CALL("intercept@CALL"),
        INTERCEPT_AFTER_CALL("intercept@AFTER_CALL");

        final String label;

        Where(String label) {
            this.label = label;
        }

        /** Looks only: no context, nothing to merge. */
        boolean observes() {
            return this == HEAD || this == RETURN || this == CALL || this == AFTER_CALL;
        }

        boolean atCall() {
            return this == CALL || this == AFTER_CALL || this == INTERCEPT_CALL || this == INTERCEPT_AFTER_CALL;
        }
    }

    /** {@code effects} is null for observe hooks and for intercept hooks RGCT couldn't read. */
    record HookPatch(String modId, String method, String descriptor, Where where, int hookId,
                     int priority, Set<EffectScan.Kind> effects, CallScan.Member call, int nth, boolean locals) {
        HookPatch(String modId, String method, String descriptor, Where where, int hookId,
                  int priority, Set<EffectScan.Kind> effects, boolean locals) {
            this(modId, method, descriptor, where, hookId, priority, effects, null, -1, locals);
        }

        /** Where in the method: {@code @HEAD}, or {@code @CALL Foo.bar()V #1} for a hook at a call. */
        String at() {
            return call == null ? where.label : where.label + " " + call.label() + (nth >= 0 ? " #" + nth : "");
        }

        boolean matches(MethodModel mm) {
            return mm.methodName().equalsString(method)
                    && (descriptor == null || mm.methodType().equalsString(descriptor));
        }

        String label() {
            return method + (descriptor == null ? "" : descriptor);
        }
    }

    /**
     * A call {@code call} inside {@code method} that {@code modId} replaces; {@code id} is its
     * HookDispatch slot. From a {@link MacroPatch}: any method, and only the call exactly as written.
     */
    record RedirectPatch(String modId, String method, String descriptor, CallScan.Member call, int id, MacroPatch macro) {
        RedirectPatch(String modId, String method, String descriptor, CallScan.Member call, int id) {
            this(modId, method, descriptor, call, id, null);
        }

        boolean matches(MethodModel mm) {
            return method == null || mm.methodName().equalsString(method)
                    && (descriptor == null || mm.methodType().equalsString(descriptor));
        }

        String label() {
            return method == null ? "<every method>" : method + (descriptor == null ? "" : descriptor);
        }

        /** The call site the replacement is bound to: the call's own type, receiver first if it has one; a new returns its object. */
        MethodTypeDesc siteType() {
            MethodTypeDesc t = MethodTypeDesc.ofDescriptor(call.desc());
            if (call.isNew()) {
                return t.changeReturnType(ClassDesc.ofInternalName(call.owner()));
            }
            return call.isStatic() ? t : t.insertParameterTypes(0, ClassDesc.ofInternalName(call.owner()));
        }

        /** {@link #siteType()} at one call: a call named by strings is static or not as the instruction is. */
        MethodTypeDesc siteType(InvokeInstruction ii) {
            if (!call.isNamed()) {
                return siteType();
            }
            MethodTypeDesc t = MethodTypeDesc.ofDescriptor(call.desc());
            return call.isStaticAt(ii) ? t : t.insertParameterTypes(0, ClassDesc.ofInternalName(call.owner()));
        }
    }

    /** A call {@code call} inside {@code method} that a mod wraps, or changes an argument or the result of (since 1.14). */
    record WrapPatch(String modId, String method, String descriptor, CallScan.Member call, Wraps.Layer layer) {
        boolean matches(MethodModel mm) {
            return mm.methodName().equalsString(method) && (descriptor == null || mm.methodType().equalsString(descriptor));
        }

        String label() {
            return method + (descriptor == null ? "" : descriptor);
        }

        /** {@code wrap}, {@code modifyArg 1}, {@code modifyResult}: what the report and the lock say it is. */
        String what() {
            return layer.kind().label + (layer.kind() == Wraps.Kind.MODIFY_ARG ? " " + layer.arg() : "");
        }
    }

    /**
     * Machina Temporis' macro: {@code call} replaced in every class whose name starts with one of
     * {@code packages}, except the nest of {@code home}, where the replacement is written.
     */
    record MacroPatch(String modId, List<String> packages, CallScan.Member call, int id, String home,
                      java.util.concurrent.atomic.AtomicInteger sites, Set<String> classes) {
        boolean covers(String className) {
            if (className.equals(home) || className.startsWith(home + "$")) {
                return false;
            }
            for (String p : packages) {
                if (className.startsWith(p)) {
                    return true;
                }
            }
            return false;
        }

        String label() {
            return "everywhere in " + String.join(", ", packages);
        }
    }

    /**
     * A whole method a mod wraps (since 1.24): the body moves into a private static method of its
     * own, the method calls it, and that call is wrapped as {@link WrapPatch}es are.
     */
    record MethodWrap(String modId, String method, String descriptor, Wraps.Layer layer) {
        String label() {
            return method + descriptor;
        }

        /** Where the body goes: a name no class has, one per method name (overloads differ by descriptor). */
        String body() {
            return BODY + method;
        }
    }

    /** The prefix of a wrapped method's body ({@link MethodWrap}). */
    static final String BODY = "rgct$wrapped$";

    /**
     * A method's body replaced by one call (since 1.41, {@link Rgct.MethodTarget#replaceBody}): of
     * {@code owner.name desc} on the object ({@code onSelf}) or a static one, with the method's
     * arguments, what it returns returned. Applied before the hooks, which go around it.
     */
    record BodyPatch(String modId, String method, String descriptor, String owner, String name, String desc,
                     boolean onSelf, int priority) {
        String label() {
            return method + descriptor;
        }
    }

    record RawPatch(String modId, ClassTransform transform) {
    }

    record RawBytesPatch(String modId, java.util.function.UnaryOperator<byte[]> transform) {
    }

    private static final class ClassPatches {
        final List<HookPatch> hooks = new ArrayList<>();
        final List<RedirectPatch> redirects = new ArrayList<>();
        final List<WrapPatch> wraps = new ArrayList<>();
        final List<MethodWrap> methodWraps = new ArrayList<>();
        final List<RawPatch> raws = new ArrayList<>();
        final List<BodyPatch> bodies = new ArrayList<>();
        final List<RawBytesPatch> rawBytes = new ArrayList<>();
        final List<Graft.Patch> grafts = new ArrayList<>();
        final List<Sesames.Patch> sesames = new ArrayList<>();
        final List<Sesames.Implement> implemented = new ArrayList<>();
        final List<Enums.Patch> enums = new ArrayList<>();
    }

    /**
     * Patched spots are invokedynamic sites bound to their hooks (see {@link HookDispatch}), unless
     * {@code -Dmiracle.directCalls=false}.
     */
    static final boolean DIRECT = !"false".equals(System.getProperty("miracle.directCalls"));

    // ConstantDescs first: touching MethodTypeDesc before it can trip a class-initialization
    // cycle in the JDK's constant API.
    private static final ClassDesc DISPATCH = ClassDesc.of(HookDispatch.class.getName());
    private static final MethodTypeDesc FIRE = MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_int,
            ConstantDescs.CD_Object);
    private static final DirectMethodHandleDesc BOOTSTRAP = MethodHandleDesc.ofMethod(
            DirectMethodHandleDesc.Kind.STATIC, DISPATCH, "bootstrap", MethodTypeDesc.of(ConstantDescs.CD_CallSite,
                    ConstantDescs.CD_MethodHandles_Lookup, ConstantDescs.CD_String, ConstantDescs.CD_MethodType,
                    ConstantDescs.CD_int));
    private static final DirectMethodHandleDesc BOOTSTRAP_WRAP = MethodHandleDesc.ofMethod(
            DirectMethodHandleDesc.Kind.STATIC, DISPATCH, "bootstrapWrap", MethodTypeDesc.of(ConstantDescs.CD_CallSite,
                    ConstantDescs.CD_MethodHandles_Lookup, ConstantDescs.CD_String, ConstantDescs.CD_MethodType,
                    ConstantDescs.CD_int, ConstantDescs.CD_MethodHandle));
    private static final MethodTypeDesc FIRE_DIRECT = MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object);
    private static final MethodTypeDesc HEAD_DIRECT = MethodTypeDesc.of(ConstantDescs.CD_Object,
            ConstantDescs.CD_Object, ConstantDescs.CD_Object.arrayType());
    private static final MethodTypeDesc RETURN_DIRECT = MethodTypeDesc.of(ConstantDescs.CD_Object,
            ConstantDescs.CD_Object, ConstantDescs.CD_Object.arrayType(), ConstantDescs.CD_Object);
    private static final MethodTypeDesc INTERCEPT_HEAD = MethodTypeDesc.of(ConstantDescs.CD_Object,
            ConstantDescs.CD_int, ConstantDescs.CD_Object, ConstantDescs.CD_Object.arrayType());
    private static final MethodTypeDesc INTERCEPT_RETURN = MethodTypeDesc.of(ConstantDescs.CD_Object,
            ConstantDescs.CD_int, ConstantDescs.CD_Object, ConstantDescs.CD_Object.arrayType(), ConstantDescs.CD_Object);

    private final Map<String, ClassPatches> byClass = new LinkedHashMap<>();
    private final List<MacroPatch> macros = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Mods whose macros have rewritten something: said once per mod, not once per call. */
    private final Set<String> firstAtWork = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Never through RGCT (see MiracleClassLoader), so a macro can't cover them. */
    private static final List<String> NEVER = List.of("java.", "javax.", "jdk.", "sun.", "com.sun.",
            "io.github.hronosin.miracle.");
    /** Obfuscated jar name -> readable name, from baked variants; only used to make the report readable. */
    private final Map<String, String> readable = new java.util.concurrent.ConcurrentHashMap<>();

    /** {@code "chl" -> "net.minecraft.world.entity.LivingEntity"}, {@code "chl#fF()F" -> "getJumpPower()F"}. */
    public void addReadableName(String jarName, String readableName) {
        readable.put(jarName, readableName);
    }
    private volatile boolean frozen;

    /** A view of RGCT that stamps every patch with this mod's id. */
    public Rgct viewFor(String modId) {
        return new Rgct(modId, this);
    }

    void checkOpen() {
        if (frozen) {
            throw new IllegalStateException(
                    "RGCT is frozen: transforms can only be registered from MiracleMod.transform()");
        }
    }

    synchronized void addHook(String className, String modId, String method, String descriptor,
                              Where where, Object hook, int priority) {
        checkOpen();
        if (hook == null) {
            throw new IllegalArgumentException("hook is null");
        }
        if (method == null || method.isBlank()) {
            throw new IllegalArgumentException("method name is empty");
        }
        if (descriptor != null) {
            MethodTypeDesc.ofDescriptor(descriptor); // fail now on a typo, not at class load
        }
        String at = className + "#" + method + (descriptor == null ? "" : descriptor) + " " + where.label;
        int id = HookDispatch.register(modId, at, hook, priority);
        boolean intercept = where == Where.INTERCEPT_HEAD || where == Where.INTERCEPT_RETURN;
        Set<EffectScan.Kind> effects = intercept ? EffectScan.scan(hook) : null;
        patchesFor(className).hooks.add(new HookPatch(modId, method, descriptor, where, id, priority, effects,
                intercept && EffectScan.readsLocals(hook)));
    }

    synchronized void addCallHook(String className, String modId, String method, String descriptor,
                                  Where where, Object call, int nth, Object hook, int priority) {
        checkOpen();
        if (hook == null || call == null) {
            throw new IllegalArgumentException("a hook at a call needs both the call and the hook");
        }
        if (method == null || method.isBlank()) {
            throw new IllegalArgumentException("method name is empty");
        }
        if (descriptor != null) {
            MethodTypeDesc.ofDescriptor(descriptor);
        }
        if (nth < -1) {
            throw new IllegalArgumentException("mod '" + modId + "', " + className + "#" + method + ": the nth call counts from 0");
        }
        CallScan.Member member;
        try {
            member = CallScan.call(call);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("mod '" + modId + "', hook at a call in " + className + "#" + method + ": "
                    + e.getMessage().replace("the call to redirect", "the call"), e);
        }
        if (member.isLambda()) {
            throw new IllegalArgumentException("mod '" + modId + "', hook at a call in " + className + "#" + method + ": "
                    + member.label() + " is a lambda made: modifyResult takes it, the hooks at a call don't");
        }
        if (member.isCompare()) {
            throw new IllegalArgumentException("mod '" + modId + "', hook at a call in " + className + "#" + method + ": "
                    + member.label() + " is a comparison: modifyResult and wrap take it, the hooks at a call don't");
        }

        if (member.encore() >= 0) {         // call.encore(n): the same as the nth argument
            if (nth >= 0 && nth != member.encore()) {
                throw new IllegalArgumentException("mod '" + modId + "', hook at a call in " + className + "#" + method
                        + ": the call is encore(" + member.encore() + ") and the nth is " + nth + ": say it once");
            }
            nth = member.encore();
            member = member.withEncore(-1);
        }
        String at = className + "#" + method + (descriptor == null ? "" : descriptor) + " " + where.label + " " + member.label()
                + (nth >= 0 ? " #" + nth : "");
        int id = HookDispatch.register(modId, at, hook, priority);
        boolean intercept = where == Where.INTERCEPT_CALL || where == Where.INTERCEPT_AFTER_CALL;
        Set<EffectScan.Kind> effects = intercept ? EffectScan.scan(hook) : null;
        patchesFor(className).hooks.add(new HookPatch(modId, method, descriptor, where, id, priority, effects, member, nth,
                intercept && EffectScan.readsLocals(hook)));
    }

    synchronized void addRedirect(String className, String modId, String method, String descriptor,
                                  Object call, Object replacement) {
        checkOpen();
        if (call == null || replacement == null) {
            throw new IllegalArgumentException("redirect needs both the call and its replacement");
        }
        if (method == null || method.isBlank()) {
            throw new IllegalArgumentException("method name is empty");
        }
        if (descriptor != null) {
            MethodTypeDesc.ofDescriptor(descriptor);
        }
        CallScan.Member member;
        try {
            member = CallScan.call(call);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("mod '" + modId + "', redirect in " + className + "#" + method + ": "
                    + e.getMessage(), e);
        }
        if (member.isStore() || member.isLoad() || member.isLambda() || member.isCompare() || member.isAllocate() || member.isDelegate()) {
            throw new IllegalArgumentException("mod '" + modId + "', redirect in " + className + "#" + method + ": "
                    + member.label() + " can't be redirected" + (member.isAllocate() ? ": Rgct.construct names the new that can"
                    : member.isDelegate() ? ": it makes the object; modifyArg changes its arguments" : ""));
        }
        if (member.isNew() && member.encore() >= 0) {
            throw new IllegalArgumentException("mod '" + modId + "', redirect in " + className + "#" + method + ": "
                    + member.label() + " is a new: news are redirected every time, without an encore");
        }
        ClassPatches patches = patchesFor(className);
        for (RedirectPatch other : patches.redirects) {
            boolean sameMethod = other.method().equals(method)
                    && (other.descriptor() == null || descriptor == null || other.descriptor().equals(descriptor));
            if (sameMethod && other.call().sameCall(member)) {
                throw new RgctConflictException("RGCT conflict at " + className + "#" + method
                        + (descriptor == null ? "" : descriptor) + ": '" + other.modId() + "' and '" + modId
                        + "' both redirect the call to " + member.label() + ". Only one mod can replace a call.");
            }
        }
        String at = className + "#" + method + (descriptor == null ? "" : descriptor) + " redirect " + member.label();
        int id = HookDispatch.registerRedirect(new HookDispatch.Redirection(modId, at, replacement));
        patches.redirects.add(new RedirectPatch(modId, method, descriptor, member, id));
    }

    synchronized void addWrap(String className, String modId, String method, String descriptor,
                              Object call, Wraps.Kind kind, int arg, Object fn) {
        addWrap(className, modId, method, descriptor, call, kind, arg, fn, false);
    }

    /** {@code here}: {@code fn} takes the locals too, {@code (value, here)} (since 1.17). */
    synchronized void addWrap(String className, String modId, String method, String descriptor,
                              Object call, Wraps.Kind kind, int arg, Object fn, boolean here) {
        addWrap(className, modId, method, descriptor, call, kind, arg, fn, here, null);
    }

    /** {@code direct}: what the wrap is compiled as where it's its call's only layer (since 1.41), or null. */
    synchronized void addWrap(String className, String modId, String method, String descriptor,
                              Object call, Wraps.Kind kind, int arg, Object fn, boolean here, Wraps.Direct direct) {
        checkOpen();
        if (call == null || fn == null) {
            throw new IllegalArgumentException(kind.label + " needs both the call and what to do with it");
        }
        if (method == null || method.isBlank()) {
            throw new IllegalArgumentException("method name is empty");
        }
        if (descriptor != null) {
            MethodTypeDesc.ofDescriptor(descriptor);
        }
        String who = "mod '" + modId + "', " + kind.label + " in " + className + "#" + method + ": ";
        CallScan.Member member;
        try {
            member = CallScan.call(call);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(who + e.getMessage().replace("the call to redirect", "the call"), e);
        }
        if (member.isStore() || member.isLoad() && kind != Wraps.Kind.MODIFY_RESULT) {
            throw new IllegalArgumentException(who + member.label() + " is a " + (member.isStore() ? "store: atCall or afterCall it"
                    : "load: modifyResult changes what's loaded, atCall and afterCall go before and after it"));
        }
        if (member.isAllocate()) {
            throw new IllegalArgumentException(who + member.label() + " is a point for the hooks at a call:"
                    + " Rgct.construct names the new that's wrapped and changed");
        }
        if (member.isDelegate() && kind != Wraps.Kind.MODIFY_ARG) {
            throw new IllegalArgumentException(who + member.label() + " makes the object, which isn't there before it:"
                    + " modifyArg changes its arguments, the hooks at a call go before and after it; it isn't wrapped");
        }
        if (member.isCompare() && kind != Wraps.Kind.MODIFY_RESULT && kind != Wraps.Kind.WRAP) {
            throw new IllegalArgumentException(who + member.label() + " is a comparison: modifyResult and wrap take it");
        }
        if (member.isLambda() && kind != Wraps.Kind.MODIFY_RESULT) {
            throw new IllegalArgumentException(who + member.label() + " is a lambda made: only modifyResult takes it");
        }
        MethodTypeDesc type = MethodTypeDesc.ofDescriptor(member.desc());
        if (member.isNew()) {
            // a new (since 1.24) acts as a call that takes the constructor's arguments and returns the object
            type = type.changeReturnType(ClassDesc.ofInternalName(member.owner()));
        }
        boolean returnsVoid = type.returnType().equals(ConstantDescs.CD_void);
        if (returnsVoid && (kind == Wraps.Kind.WRAP || kind == Wraps.Kind.MODIFY_RESULT)) {
            throw new IllegalArgumentException(who + member.label() + " returns nothing"
                    + (kind == Wraps.Kind.WRAP ? ": wrap it with wrapVoid" : " to change"));
        }
        if (!returnsVoid && kind == Wraps.Kind.WRAP_VOID) {
            throw new IllegalArgumentException(who + member.label() + " returns a value: wrap it with wrap, not wrapVoid");
        }
        if (kind == Wraps.Kind.MODIFY_ARG && (arg < 0 || arg >= type.parameterCount())) {
            throw new IllegalArgumentException(who + member.label() + " takes " + type.parameterCount()
                    + " argument(s), counted from 0 without the receiver: there's no argument " + arg);
        }
        String at = className + "#" + method + (descriptor == null ? "" : descriptor) + " " + kind.label
                + (kind == Wraps.Kind.MODIFY_ARG ? " " + arg : "") + " " + member.label();
        boolean wrap = kind == Wraps.Kind.WRAP || kind == Wraps.Kind.WRAP_VOID;
        boolean reads = here || wrap && EffectScan.readsLocals(fn);
        boolean sets = (here || wrap) && reads && EffectScan.setsLocals(fn);
        patchesFor(className).wraps.add(new WrapPatch(modId, method, descriptor, member,
                new Wraps.Layer(modId, at, fn, kind, arg, here, reads, sets,
                        // only a method's call is put in another's place; a field, a new, a constant stay wrapped
                        member.isNew() || member.isField() || member.isElement() || member.isCompare() || member.isLambda()
                                || member.isLoad() || member.isOperation() || member.isConstant() || member.isInstanceOf() || member.isDelegate() ? null : direct)));
    }

    /**
     * A whole method wrapped (since 1.24): {@code fn} is a {@code Redirect.WrapCall<n>} (or
     * {@code WrapDo<n>} for a void method) over the method's values, its object first when it has one.
     */
    synchronized void addMethodWrap(String className, String modId, String method, String descriptor, Object fn) {
        checkOpen();
        String who = "mod '" + modId + "', wrapMethod of " + className + "#" + method + ": ";
        if (fn == null) {
            throw new IllegalArgumentException(who + "the wrapper is null");
        }
        if (method == null || method.isBlank()) {
            throw new IllegalArgumentException("method name is empty");
        }
        if (method.startsWith("<")) {
            throw new IllegalArgumentException(who + "a constructor or a static initializer can't be wrapped whole"
                    + " (its body can't move into another method): hook its head or its returns instead");
        }
        if (descriptor == null) {
            throw new IllegalArgumentException(who + "a whole method is one method: name its descriptor too");
        }
        MethodTypeDesc type = MethodTypeDesc.ofDescriptor(descriptor);
        Wraps.Kind kind = type.returnType().equals(ConstantDescs.CD_void) ? Wraps.Kind.WRAP_VOID : Wraps.Kind.WRAP;
        String at = className + "#" + method + descriptor + " wrapMethod";
        boolean reads = EffectScan.readsLocals(fn);
        patchesFor(className).methodWraps.add(new MethodWrap(modId, method, descriptor,
                new Wraps.Layer(modId, at, fn, kind, -1, false, reads, reads && EffectScan.setsLocals(fn))));
    }

    /** A macro's packages: named, and outside what never passes through RGCT. */
    static void checkMacroPackages(String modId, List<String> packages) {
        for (String p : packages) {
            for (String never : NEVER) {
                if (p.startsWith(never) || never.startsWith(p)) {
                    throw new IllegalArgumentException("mod '" + modId + "', everywhere(\"" + p + "\"): classes under "
                            + never + " never pass through RGCT, so a macro can't reach them. Name the packages"
                            + " that make the call instead.");
                }
            }
        }
    }

    synchronized void addMacro(String modId, List<String> packages, Object call, Object replacement) {
        checkOpen();
        if (call == null || replacement == null) {
            throw new IllegalArgumentException("a macro needs both the call and its replacement");
        }
        checkMacroPackages(modId, packages);
        CallScan.Member member;
        try {
            member = CallScan.call(call);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("mod '" + modId + "', macro " + String.join(", ", packages) + ": "
                    + e.getMessage(), e);
        }
        if (member.kind() == CallScan.Member.SUPER) {
            throw new IllegalArgumentException("mod '" + modId + "', macro " + String.join(", ", packages)
                    + ": a super call belongs to one class; redirect it there with target(...).method(...)");
        }
        for (MacroPatch other : macros) {
            if (!other.call().sameCall(member)) {
                continue;
            }
            for (String a : other.packages()) {
                for (String b : packages) {
                    if (a.startsWith(b) || b.startsWith(a)) {
                        throw new RgctConflictException("RGCT conflict: '" + other.modId() + "' and '" + modId
                                + "' both replace " + member.label() + " everywhere in " + (a.length() > b.length() ? a : b)
                                + ". Only one mod can replace a call.");
                    }
                }
            }
        }
        String at = "everywhere in " + String.join(", ", packages) + " redirect " + member.label();
        int id = HookDispatch.registerRedirect(new HookDispatch.Redirection(modId, at, replacement));
        macros.add(new MacroPatch(modId, List.copyOf(packages), member, id, home(replacement),
                new java.util.concurrent.atomic.AtomicInteger(), java.util.concurrent.ConcurrentHashMap.newKeySet()));
    }

    /** The top-level class a replacement is written in: a macro leaves its whole nest alone. */
    private static String home(Object replacement) {
        if (replacement instanceof java.lang.invoke.MethodHandle) {
            return "";    // code RGCT never loads (the loader's own): nothing to leave alone
        }
        String c = replacement instanceof Shapes.Named n ? n.owner.replace('/', '.') : replacement.getClass().getName();
        int lambda = c.indexOf("$$Lambda");
        if (lambda >= 0) {
            c = c.substring(0, lambda);
        }
        int nested = c.indexOf('$');
        return nested >= 0 ? c.substring(0, nested) : c;
    }

    /** Macros so far: what each one replaced, in how many places. For the report and tests. */
    public List<String> macroHits() {
        List<String> out = new ArrayList<>();
        for (MacroPatch m : macros) {
            out.add(m.modId() + " " + m.call().label() + " " + m.label() + ": " + m.sites().get() + " call(s) in "
                    + m.classes().size() + " class(es)");
        }
        return out;
    }

    synchronized void addGraft(String className, String modId, Class<?> iface) {
        addGraft(className, modId, iface, true);
    }

    /** Opens the class, or a member of it, when it loads ({@link Rgct.ClassTarget#sesame}). */
    synchronized void addSesame(String className, String modId, Rgct.Sesame how, String member, String desc) {
        checkOpen();
        if (how == Rgct.Sesame.MUTABLE && (member == null || desc != null)) {
            throw new IllegalArgumentException("mod '" + modId + "': MUTABLE is for a field (it drops final), not "
                    + (member == null ? "the class " : "the method ") + className + (member == null ? "" : "#" + member));
        }
        if (how == Rgct.Sesame.EXTENDABLE && member != null && desc == null) {
            throw new IllegalArgumentException("mod '" + modId + "': EXTENDABLE is for the class or a method, not the field "
                    + className + "#" + member + " (MUTABLE drops a field's final)");
        }
        if (desc != null && !desc.startsWith("(")) {
            throw new IllegalArgumentException("mod '" + modId + "': opening " + className + "#" + member
                    + " needs a method descriptor, like (I)V, not " + desc);
        }
        patchesFor(className).sesames.add(new Sesames.Patch(modId, how, member, desc));
    }

    /** An enum constant added as the class loads ({@link Rgct.ClassTarget#enumConstant}); {@code arguments} null: the field alone. */
    synchronized void addEnumConstant(String className, String modId, String name, String constructor,
                                      java.util.function.Supplier<Object[]> arguments) {
        checkOpen();
        Enums.check(modId, className, name, constructor);
        if ((constructor == null) != (arguments == null)) {
            throw new IllegalArgumentException("mod '" + modId + "': " + className + "." + name
                    + ": a constructor and its arguments, both or neither");
        }
        patchesFor(className).enums.add(new Enums.Patch(modId, name, constructor,
                arguments == null ? -1 : Enums.arguments(arguments)));
    }

    synchronized void addImplement(String className, String modId, String iface) {
        checkOpen();
        if (iface == null || iface.isBlank() || iface.contains("/")) {
            throw new IllegalArgumentException("mod '" + modId + "': " + className + " implements an interface named with dots, not '" + iface + "'");
        }
        patchesFor(className).implemented.add(new Sesames.Implement(modId, iface));
    }

    /** {@code strict}: the graft follows RGCT's naming rules; false only for translated mods (OPWGB). */
    synchronized void addGraft(String className, String modId, Class<?> iface, boolean strict) {
        checkOpen();
        if (iface == null) {
            throw new IllegalArgumentException("graft: the interface is null");
        }
        addGraft(className, modId, Graft.read(modId, iface, strict));
    }

    /** {@link #addGraft} by the interface's name, its class file read from {@code loader}, loading nothing (since 1.29.1). */
    synchronized void addGraft(String className, String modId, String iface, ClassLoader loader) {
        checkOpen();
        addGraft(className, modId, Graft.read(modId, iface, loader, false));
    }

    private void addGraft(String className, String modId, Graft.Patch g) {
        for (Graft.Slot s : g.slots()) {
            if (s.isLimb() && !s.owner().equals(className)) {
                throw new IllegalArgumentException("mod '" + modId + "', graft " + g.simpleName() + ": the limb " + s.name()
                        + " reaches into " + s.owner() + ", but the graft goes on " + className + ". A limb reaches into"
                        + " the class it's grafted on, which declares the member itself.");
            }
        }
        ClassPatches patches = patchesFor(className);
        for (Graft.Patch other : patches.grafts) {
            if (other.iface().equals(g.iface())) {
                throw new IllegalArgumentException("mod '" + modId + "' grafts " + g.simpleName() + " onto " + className
                        + ", and so does '" + other.modId() + "': once is enough");
            }
        }
        // a mod's accessor names are its own business, but one name twice would make two fields
        // fight over one method in a class that gets both (a subclass of two grafted classes);
        // limbs are the classes' own members reached, as Mixin's accessors are the classes' own methods (since
        // 1.40): one name on two classes is two methods, as under Mixin, and one limb twice on one class, the
        // same in all (two accessor mixins' one accessor), is one limb
        for (ClassPatches cp : byClass.values()) {
            for (Graft.Patch other : cp.grafts) {
                if (!other.modId().equals(modId)) {
                    continue;
                }
                for (Graft.Slot a : g.slots()) {
                    for (Graft.Slot b : other.slots()) {
                        if (a.name().equals(b.name()) && !(a.isLimb() && b.isLimb() && (cp != patches || a.equals(b)))) {
                            throw new IllegalArgumentException("mod '" + modId + "' names " + a.name() + " in two grafts ("
                                    + g.simpleName() + " and " + other.simpleName() + "): one name, one field");
                        }
                    }
                }
            }
        }
        patches.grafts.add(g);
    }

    synchronized void addBody(String className, String modId, String method, String descriptor, String owner,
                              String name, String desc, boolean onSelf, int priority) {
        checkOpen();
        String where = "mod '" + modId + "', the body of " + className + "#" + method + descriptor;
        if (method == null || descriptor == null || owner == null || name == null || desc == null) {
            throw new IllegalArgumentException(where + ": a replaced body names its method and the call, each with a descriptor");
        }
        if (method.equals("<init>") || method.equals("<clinit>")) {
            throw new IllegalArgumentException(where + ": a constructor's body isn't replaced (it makes the object)");
        }
        MethodTypeDesc mine = MethodTypeDesc.ofDescriptor(descriptor);
        MethodTypeDesc theirs = MethodTypeDesc.ofDescriptor(desc);
        boolean fits = mine.parameterCount() == theirs.parameterCount()
                && TypeKind.from(mine.returnType()) == TypeKind.from(theirs.returnType());
        for (int i = 0; fits && i < mine.parameterCount(); i++) {
            fits = TypeKind.from(mine.parameterType(i)) == TypeKind.from(theirs.parameterType(i));
        }
        if (!fits) {
            throw new IllegalArgumentException(where + ": " + owner + "." + name + desc
                    + " doesn't take the method's arguments and give what it returns");
        }
        ClassPatches patches = patchesFor(className);
        for (BodyPatch other : patches.bodies) {
            if (other.method().equals(method) && other.descriptor().equals(descriptor)) {
                if (other.priority() == priority) {
                    throw new RgctConflictException("RGCT conflict at " + className + "#" + method + descriptor + ": '"
                            + other.modId() + "' and '" + modId + "' both replace its body, at one priority (" + priority
                            + "). Only one body can be the method's.");
                }
                if (other.priority() > priority) {
                    Log.warn("RGCT: " + className + "#" + method + descriptor + ": '" + modId + "''s body loses to '"
                            + other.modId() + "''s, of a higher priority (" + other.priority() + ")");
                    return;
                }
                Log.warn("RGCT: " + className + "#" + method + descriptor + ": '" + other.modId() + "''s body loses to '"
                        + modId + "''s, of a higher priority (" + priority + ")");
                patches.bodies.remove(other);
                break;
            }
        }
        patches.bodies.add(new BodyPatch(modId, method, descriptor, owner.replace('.', '/'), name, desc, onSelf, priority));
    }

    /** Whether the class file of {@code owner} (internal name) is an interface's, read without loading it; {@code guess} if not found. */
    private static boolean isInterface(String owner, ClassLoader loader, boolean guess) {
        try (java.io.InputStream in = loader == null ? null : loader.getResourceAsStream(owner + ".class")) {
            if (in == null) {
                return guess;
            }
            return ClassFile.of().parse(in.readAllBytes()).flags().has(java.lang.reflect.AccessFlag.INTERFACE);
        } catch (java.io.IOException | IllegalArgumentException e) {
            return guess;
        }
    }

    /** The methods {@code bodies} name, each body one call; the others as they were. Those found are added to {@code found}. */
    private static ClassTransform bodies(List<BodyPatch> bodies, ClassLoader loader, Set<BodyPatch> found) {
        return (cb, ce) -> {
            if (ce instanceof MethodModel mm && mm.code().isPresent()) {
                BodyPatch p = bodies.stream().filter(x -> mm.methodName().equalsString(x.method())
                        && mm.methodType().equalsString(x.descriptor())).findFirst().orElse(null);
                if (p != null) {
                    found.add(p);
                    boolean isStatic = mm.flags().has(java.lang.reflect.AccessFlag.STATIC);
                    if (p.onSelf() && isStatic) {
                        throw new IllegalStateException("RGCT: mod '" + p.modId() + "' replaces the body of " + p.label()
                                + " with a call on the object, and the method is static");
                    }
                    boolean iface = isInterface(p.owner(), loader, p.onSelf());
                    MethodTypeDesc mine = mm.methodTypeSymbol();
                    MethodTypeDesc theirs = MethodTypeDesc.ofDescriptor(p.desc());
                    ClassDesc owner = ClassDesc.ofInternalName(p.owner());
                    cb.transformMethod(mm, (mb, me) -> {
                        if (me instanceof java.lang.classfile.CodeModel) {
                            mb.withCode(b -> {
                                int slot = isStatic ? 0 : 1;
                                if (p.onSelf()) {
                                    b.aload(0);
                                }
                                for (int i = 0; i < mine.parameterCount(); i++) {
                                    TypeKind k = TypeKind.from(mine.parameterType(i));
                                    b.loadLocal(k, slot);
                                    if (k == TypeKind.REFERENCE && !mine.parameterType(i).equals(theirs.parameterType(i))) {
                                        b.checkcast(theirs.parameterType(i));
                                    }
                                    slot += k.slotSize();
                                }
                                if (p.onSelf()) {
                                    if (iface) {
                                        b.invokeinterface(owner, p.name(), theirs);
                                    } else {
                                        b.invokevirtual(owner, p.name(), theirs);
                                    }
                                } else {
                                    b.invokestatic(owner, p.name(), theirs, iface);
                                }
                                TypeKind r = TypeKind.from(mine.returnType());
                                if (r == TypeKind.REFERENCE && !mine.returnType().equals(theirs.returnType())) {
                                    b.checkcast(mine.returnType());
                                }
                                b.return_(r);
                            });
                        } else {
                            mb.with(me);
                        }
                    });
                    return;
                }
            }
            cb.with(ce);
        };
    }

    synchronized void addRaw(String className, String modId, ClassTransform transform) {
        checkOpen();
        if (transform == null) {
            throw new IllegalArgumentException("transform is null");
        }
        patchesFor(className).raws.add(new RawPatch(modId, transform));
    }

    synchronized void addRawBytes(String className, String modId, java.util.function.UnaryOperator<byte[]> transform) {
        checkOpen();
        if (transform == null) {
            throw new IllegalArgumentException("transform is null");
        }
        patchesFor(className).rawBytes.add(new RawBytesPatch(modId, transform));
    }

    private ClassPatches patchesFor(String className) {
        return byClass.computeIfAbsent(className, k -> new ClassPatches());
    }

    public synchronized void freeze() {
        frozen = true;
    }

    public Set<String> targetedClasses() {
        return Collections.unmodifiableSet(byClass.keySet());
    }

    /** Mods that registered anything for this class, for error messages. */
    public List<String> modsTargeting(String className) {
        ClassPatches p = byClass.get(className);
        List<String> mods = new ArrayList<>();
        for (MacroPatch m : macros) {
            if (m.covers(className) && !mods.contains(m.modId())) {
                mods.add(m.modId());
            }
        }
        if (p == null) {
            return mods;
        }
        p.hooks.forEach(h -> { if (!mods.contains(h.modId())) mods.add(h.modId()); });
        p.redirects.forEach(r -> { if (!mods.contains(r.modId())) mods.add(r.modId()); });
        p.wraps.forEach(w -> { if (!mods.contains(w.modId())) mods.add(w.modId()); });
        p.methodWraps.forEach(w -> { if (!mods.contains(w.modId())) mods.add(w.modId()); });
        p.grafts.forEach(g -> { if (!mods.contains(g.modId())) mods.add(g.modId()); });
        p.sesames.forEach(o -> { if (!mods.contains(o.modId())) mods.add(o.modId()); });
        p.implemented.forEach(i -> { if (!mods.contains(i.modId())) mods.add(i.modId()); });
        p.enums.forEach(c -> { if (!mods.contains(c.modId())) mods.add(c.modId()); });
        p.raws.forEach(r -> { if (!mods.contains(r.modId())) mods.add(r.modId()); });
        p.rawBytes.forEach(r -> { if (!mods.contains(r.modId())) mods.add(r.modId()); });
        p.bodies.forEach(r -> { if (!mods.contains(r.modId())) mods.add(r.modId()); });
        return mods;
    }

    /** Who layered what onto which method. Printed once at startup. */
    public List<String> report() {
        List<String> lines = new ArrayList<>();
        if (byClass.isEmpty() && macros.isEmpty()) {
            lines.add("RGCT: no patches registered. Vanilla, but with extra steps.");
            return lines;
        }
        if (macros.isEmpty() && byClass.keySet().stream().allMatch(c -> modsTargeting(c).equals(List.of("miracle")))) {
            // only the loader's own (its brand, since 1.42): still no mod's
            lines.add("RGCT: no mod's patches, only MiracleLoader's brand. Vanilla, but with extra steps.");
            return lines;
        }
        if (!macros.isEmpty()) {
            lines.add("RGCT: " + macros.size() + " macro(s) (Machina Temporis):");
            // A backport is often dozens of calls on one class: one line for them, not dozens.
            Map<String, List<MacroPatch>> groups = new LinkedHashMap<>();
            for (MacroPatch m : macros) {
                groups.computeIfAbsent(m.modId() + "\0" + m.label(), k -> new ArrayList<>()).add(m);
            }
            for (List<MacroPatch> g : groups.values()) {
                MacroPatch m = g.get(0);
                String what = g.size() <= 3
                        ? String.join(", ", g.stream().map(x -> x.call().label()).toList())
                        : g.size() + " calls on " + String.join(", ", new java.util.TreeSet<>(
                                g.stream().map(x -> x.call().owner().replace('/', '.')).toList()));
                lines.add(String.format("    %-46s <- %s  [replaces %s]", m.label(), m.modId(), what));
            }
        }
        if (byClass.isEmpty()) {
            return lines;
        }
        lines.add("RGCT: patches on " + byClass.size() + " class(es):");
        for (var e : new TreeMap<>(byClass).entrySet()) {
            String cls = readable.containsKey(e.getKey()) ? e.getKey() + "  (" + readable.get(e.getKey()) + ")" : e.getKey();
            lines.add("  " + cls);
            // Grouped by method, so everything layered onto one method sits together.
            List<HookPatch> sorted = new ArrayList<>(e.getValue().hooks);
            sorted.sort(java.util.Comparator.comparing(HookPatch::method)
                    .thenComparing(h -> h.descriptor() == null ? "" : h.descriptor())
                    .thenComparing(HookPatch::where)
                    .thenComparing(HookPatch::modId));
            for (HookPatch h : sorted) {
                String nice = readable.get(e.getKey() + "#" + h.label());
                String label = nice == null ? h.label() : h.label() + " (" + nice + ")";
                lines.add(String.format("    %-28s %-17s <- %s%s", label, h.at(), h.modId(), details(h)));
            }
            for (RedirectPatch r : e.getValue().redirects) {
                String nice = readable.get(e.getKey() + "#" + r.label());
                String label = nice == null ? r.label() : r.label() + " (" + nice + ")";
                lines.add(String.format("    %-28s %-17s <- %s  [replaces %s]", label, "redirect", r.modId(), r.call().label()));
            }
            for (WrapPatch w : e.getValue().wraps) {
                String nice = readable.get(e.getKey() + "#" + w.label());
                String label = nice == null ? w.label() : w.label() + " (" + nice + ")";
                Wraps.Direct d = w.layer().direct();
                lines.add(String.format("    %-28s %-17s <- %s  [%s%s]", label, w.what(), w.modId(), w.call().label(),
                        d == null ? "" : ", compiled in as " + d.owner().replace('/', '.') + "." + d.name()));
            }
            for (MethodWrap w : e.getValue().methodWraps) {
                String nice = readable.get(e.getKey() + "#" + w.label());
                String label = nice == null ? w.label() : w.label() + " (" + nice + ")";
                lines.add(String.format("    %-28s %-17s <- %s  [the whole method]", label, "wrapMethod", w.modId()));
            }
            for (BodyPatch w : e.getValue().bodies) {
                String nice = readable.get(e.getKey() + "#" + w.label());
                String label = nice == null ? w.label() : w.label() + " (" + nice + ")";
                lines.add(String.format("    %-28s %-17s <- %s  [%s.%s]", label, "replaceBody", w.modId(), w.owner().replace('/', '.'), w.name()));
            }
            for (Graft.Patch g : e.getValue().grafts) {
                lines.add(String.format("    %-28s %-17s <- %s  [+ %s]", "<graft>", "graft", g.modId(), g.what()));
            }
            for (Sesames.Patch o : e.getValue().sesames) {
                lines.add(String.format("    %-28s %-17s <- %s  [%s]", "<sesame>", "opens", o.modId(), o.label()));
            }
            for (Sesames.Implement i : e.getValue().implemented) {
                lines.add(String.format("    %-28s %-17s <- %s  [%s]", "<implements>", "adds", i.modId(), i.label()));
            }
            for (Enums.Patch c : e.getValue().enums) {
                lines.add(String.format("    %-28s %-17s <- %s  [%s]", "<enum>", "adds", c.modId(), c.label()));
            }
            for (RawPatch r : e.getValue().raws) {
                lines.add(String.format("    %-28s %-17s <- %s (raw: you're on your own)", "<whole class>", "", r.modId()));
            }
            for (RawBytesPatch r : e.getValue().rawBytes) {
                lines.add(String.format("    %-28s %-17s <- %s (OSHI: brought its own tools)", "<whole class>", "rawBytes", r.modId()));
            }
        }
        return lines;
    }

    /**
     * What each mod patches, one sorted line per patch, in readable names where the baked
     * variants gave them: what {@code miracle.lock} pins. Two identical hooks of one mod on one
     * place read as one line with {@code x2}.
     */
    public synchronized Map<String, List<String>> pins() {
        Map<String, Map<String, Integer>> counted = new TreeMap<>();
        for (var e : byClass.entrySet()) {
            String cls = readable.getOrDefault(e.getKey(), e.getKey());
            for (HookPatch h : e.getValue().hooks) {
                String nice = readable.get(e.getKey() + "#" + h.label());
                String what = h.effects() == null
                        ? (h.where().observes() ? "observes" : "effects unknown")
                        : h.effects().isEmpty() ? "reads only"
                        : h.effects().stream().map(k -> k.label).collect(java.util.stream.Collectors.joining(", "));
                String line = cls + "#" + (nice != null ? nice : h.label()) + " " + h.at() + " [" + what
                        + (h.priority() != 0 ? ", priority " + h.priority() : "") + "]";
                counted.computeIfAbsent(h.modId(), k -> new TreeMap<>()).merge(line, 1, Integer::sum);
            }
            for (RedirectPatch r : e.getValue().redirects) {
                String nice = readable.get(e.getKey() + "#" + r.label());
                String line = cls + "#" + (nice != null ? nice : r.label()) + " redirect [" + r.call().label() + "]";
                counted.computeIfAbsent(r.modId(), k -> new TreeMap<>()).merge(line, 1, Integer::sum);
            }
            for (WrapPatch w : e.getValue().wraps) {
                String nice = readable.get(e.getKey() + "#" + w.label());
                String line = cls + "#" + (nice != null ? nice : w.label()) + " " + w.what() + " [" + w.call().label() + "]";
                counted.computeIfAbsent(w.modId(), k -> new TreeMap<>()).merge(line, 1, Integer::sum);
            }
            for (MethodWrap w : e.getValue().methodWraps) {
                String nice = readable.get(e.getKey() + "#" + w.label());
                String line = cls + "#" + (nice != null ? nice : w.label()) + " wrapMethod [the whole method]";
                counted.computeIfAbsent(w.modId(), k -> new TreeMap<>()).merge(line, 1, Integer::sum);
            }
            for (BodyPatch w : e.getValue().bodies) {
                String nice = readable.get(e.getKey() + "#" + w.label());
                String line = cls + "#" + (nice != null ? nice : w.label()) + " replaceBody [" + w.owner().replace('/', '.') + "." + w.name() + "]";
                counted.computeIfAbsent(w.modId(), k -> new TreeMap<>()).merge(line, 1, Integer::sum);
            }
            for (Graft.Patch g : e.getValue().grafts) {
                counted.computeIfAbsent(g.modId(), k -> new TreeMap<>())
                        .merge(cls + " graft [" + g.iface().replace('/', '.') + ": " + g.fields() + " field(s)"
                                + (g.limbs() > 0 ? ", " + g.limbs() + " limb(s)" : "")
                                + (g.slots().stream().anyMatch(Graft.Slot::henshin) ? ", henshin" : "") + "]", 1, Integer::sum);
            }
            for (Sesames.Patch o : e.getValue().sesames) {
                counted.computeIfAbsent(o.modId(), k -> new TreeMap<>()).merge(cls + " sesame [" + o.label() + "]", 1, Integer::sum);
            }
            for (Sesames.Implement i : e.getValue().implemented) {
                counted.computeIfAbsent(i.modId(), k -> new TreeMap<>()).merge(cls + " sesame [" + i.label() + "]", 1, Integer::sum);
            }
            for (Enums.Patch c : e.getValue().enums) {
                counted.computeIfAbsent(c.modId(), k -> new TreeMap<>()).merge(cls + " enum [" + c.label() + "]", 1, Integer::sum);
            }
            for (RawPatch r : e.getValue().raws) {
                counted.computeIfAbsent(r.modId(), k -> new TreeMap<>()).merge(cls + " raw [whole class]", 1, Integer::sum);
            }
            for (RawBytesPatch r : e.getValue().rawBytes) {
                counted.computeIfAbsent(r.modId(), k -> new TreeMap<>()).merge(cls + " rawBytes [whole class]", 1, Integer::sum);
            }
        }
        for (MacroPatch m : macros) {
            counted.computeIfAbsent(m.modId(), k -> new TreeMap<>())
                    .merge(m.label() + " redirect [" + m.call().label() + "]", 1, Integer::sum);
        }
        Map<String, List<String>> out = new TreeMap<>();
        counted.forEach((mod, lines) -> out.put(mod,
                lines.entrySet().stream().map(x -> x.getKey() + (x.getValue() > 1 ? " x" + x.getValue() : "")).toList()));
        return out;
    }

    private static String details(HookPatch h) {
        if (h.where().observes()) {
            return "";
        }
        String what;
        if (h.effects() == null) {
            what = "effects unknown (not a lambda)";
        } else if (h.effects().isEmpty()) {
            what = "reads only";
        } else {
            what = h.effects().stream().map(k -> k.label).collect(java.util.stream.Collectors.joining(", "));
        }
        return "  [" + what + (h.priority() != 0 ? ", priority " + h.priority() : "") + "]";
    }

    /**
     * Possible conflicts, found before the game starts: several mods that may {@code set} the same
     * value (or cancel with a value) at the same priority. Only a warning, because hooks usually
     * set things conditionally; if they ever actually disagree, the game stops with a conflict
     * error naming them.
     */
    public List<String> lint() {
        List<String> warnings = new ArrayList<>();
        clashes(warnings, new ArrayList<>());
        return warnings;
    }

    /**
     * The possible ties {@link #lint} would warn about that are settled before the game starts
     * (since 1.45): all but one of the mods yield (their {@code yieldTo}, or a dependency of another
     * there). For the startup report, so a mod that will lose knows why.
     */
    public List<String> settledTies() {
        List<String> settled = new ArrayList<>();
        clashes(new ArrayList<>(), settled);
        return settled;
    }

    private void clashes(List<String> warnings, List<String> settled) {
        for (var e : new TreeMap<>(byClass).entrySet()) {
            Map<String, List<HookPatch>> byMethod = new TreeMap<>();
            for (HookPatch h : e.getValue().hooks) {
                if (h.effects() != null) {
                    byMethod.computeIfAbsent(h.method(), k -> new ArrayList<>()).add(h);
                }
            }
            for (var m : byMethod.entrySet()) {
                String label = e.getKey() + "#" + m.getKey();
                clash(warnings, settled, m.getValue(), Where.INTERCEPT_RETURN, EffectScan.Kind.SETS_RETURN, label, "set its return value");
                clash(warnings, settled, m.getValue(), Where.INTERCEPT_HEAD, EffectScan.Kind.SETS_ARGS, label, "set its arguments");
                clash(warnings, settled, m.getValue(), Where.INTERCEPT_HEAD, EffectScan.Kind.CANCELS_WITH_VALUE, label, "cancel it with a value");
            }
        }
    }

    private static void clash(List<String> out, List<String> settled, List<HookPatch> hooks, Where where, EffectScan.Kind kind,
                              String label, String doing) {
        Map<Integer, java.util.Set<String>> modsByPriority = new TreeMap<>();
        for (HookPatch h : hooks) {
            if (h.where() == where && h.effects().contains(kind)) {
                modsByPriority.computeIfAbsent(h.priority(), p -> new java.util.TreeSet<>()).add(h.modId());
            }
        }
        modsByPriority.forEach((priority, mods) -> {
            if (mods.size() > 1) {
                String names = String.join(", ", mods.stream().map(x -> "'" + x + "'").toList());
                List<String> staying = new ArrayList<>();
                List<String> why = new ArrayList<>();
                for (String mod : mods) {
                    var me = new io.github.hronosin.miracle.api.Ties.Candidate(mod, null, priority);
                    String to = mods.stream().filter(o -> io.github.hronosin.miracle.api.Ties.stepsAside(me, o)).findFirst().orElse(null);
                    if (to == null) {
                        staying.add(mod);
                    } else {
                        why.add("'" + mod + "' " + (io.github.hronosin.miracle.api.Ties.yields(mod).contains(to)
                                ? "yields to" : "is a dependency of") + " '" + to + "'");
                    }
                }
                if (staying.size() == 1) {
                    settled.add("RGCT: mods " + names + " may all " + doing + " (" + label + ") at priority " + priority
                            + "; a tie between them is settled by yield: " + String.join(", ", why) + " (an insist would still come first).");
                    return;
                }
                if (mods.stream().allMatch(io.github.hronosin.miracle.api.Ties::rollsDice)) {
                    settled.add("RGCT: mods " + names + " may all " + doing + " (" + label + ") at priority " + priority
                            + "; each asked for dice, so a tie nothing else settles is rolled for (seed "
                            + io.github.hronosin.miracle.api.Ties.seed() + ").");
                    return;
                }
                out.add("RGCT: mods " + names
                        + " may all " + doing + " (" + label + ") at priority " + priority
                        + ". Fine while they agree; if they ever don't, the game stops with a conflict error."
                        + " Give one of them a higher priority to decide, or settle the tie another way"
                        + " (insist, yieldTo, a merge, dice, or the player's pick in config/miracle/ties.toml).");
            }
        });
    }

    /** A class with its {@link Redirect} lambdas relinked so they load nothing early; or {@code bytes} itself. */
    public static byte[] relink(byte[] bytes, ClassLoader resolverLoader) {
        return Shapes.unlink(bytes, resolverLoader);
    }

    /**
     * Applies every patch registered for {@code className} (and relinks Redirect lambdas). Returns
     * the input array unchanged when there was nothing to do.
     */
    public byte[] transform(String className, byte[] bytes, ClassLoader resolverLoader) {
        long start = System.nanoTime();
        byte[] out = null;
        try {
            out = transformClass(className, bytes, resolverLoader);
            return out;
        } finally {
            timingNanos.add(System.nanoTime() - start);
            timingClasses.increment();
            if (out != null && out != bytes) {
                timingPatched.increment();
            }
        }
    }

    private final java.util.concurrent.atomic.LongAdder timingNanos = new java.util.concurrent.atomic.LongAdder();
    private final java.util.concurrent.atomic.LongAdder timingClasses = new java.util.concurrent.atomic.LongAdder();
    private final java.util.concurrent.atomic.LongAdder timingPatched = new java.util.concurrent.atomic.LongAdder();

    /** For -Dmiracle.timing (since 1.50): the classes seen, those patched, and the time all of it took. */
    public String timing() {
        return "RGCT saw " + timingClasses.sum() + " classes, patched " + timingPatched.sum() + ", in "
                + timingNanos.sum() / 1_000_000 + " ms (all threads together)";
    }

    private byte[] transformClass(String className, byte[] bytes, ClassLoader resolverLoader) {
        bytes = Shapes.unlink(bytes, resolverLoader);
        ClassPatches patches = byClass.get(className);
        List<MacroPatch> covering = macrosCovering(className);
        if (patches == null && covering.isEmpty()) {
            return bytes;
        }

        // Stack maps get regenerated, which needs the class hierarchy. Resolve it through the
        // game loader first so game superclasses are found.
        ClassFile cf = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(
                ClassHierarchyResolver.ofResourceParsing(resolverLoader)
                        .orElse(ClassHierarchyResolver.defaultResolver())));
        Set<BodyPatch> bodiesFound = Collections.newSetFromMap(new IdentityHashMap<>());
        if (patches != null && !patches.bodies.isEmpty()) {
            // first: the hooks go around the new body, as Mixin injects into an overwritten method
            bytes = cf.transformClass(cf.parse(bytes), bodies(patches.bodies, resolverLoader, bodiesFound));
        }
        ClassModel model = cf.parse(bytes);
        List<RedirectPatch> fromMacros = macroRedirects(className, model, covering);
        if (patches == null && fromMacros.isEmpty()) {
            return bytes;
        }
        if (patches == null) {
            patches = new ClassPatches();
        }
        List<RedirectPatch> redirects = new ArrayList<>(patches.redirects);   // one method's redirect wins: it's first
        redirects.addAll(fromMacros);

        Set<HookPatch> matched = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<RedirectPatch, int[]> calls = new IdentityHashMap<>();
        redirects.forEach(r -> calls.put(r, new int[] {-1}));
        Map<HookPatch, int[]> callHits = new IdentityHashMap<>();
        patches.hooks.stream().filter(h -> h.call() != null).forEach(h -> callHits.put(h, new int[1]));
        Map<WrapPatch, int[]> wrapHits = new IdentityHashMap<>();
        patches.wraps.forEach(w -> wrapHits.put(w, new int[] {-1}));
        ClassTransform transform = hookTransform(className, patches.hooks, redirects, patches.wraps, matched, calls,
                callHits, wrapHits, new Supers(resolverLoader));
        if (!patches.sesames.isEmpty() || !patches.implemented.isEmpty()) {
            // before the grafts (since 1.43), as an access widener opens the class before Mixin: a limb's
            // setter of a field a sesame made mutable sets it
            transform = transform.andThen(Sesames.apply(className, patches.sesames, patches.implemented));
        }
        if (!patches.grafts.isEmpty()) {
            transform = transform.andThen(Graft.apply(className, inheriting(className, patches.grafts, resolverLoader)));
        }
        if (!patches.enums.isEmpty()) {
            transform = transform.andThen(Enums.apply(className, model, patches.enums));
        }
        for (RawPatch raw : patches.raws) {
            Log.warn("RGCT: mod '" + raw.modId() + "' raw-patches " + className
                    + ". If it breaks, that one is to blame.");
            transform = transform.andThen(raw.transform());
        }

        byte[] out = patches.hooks.isEmpty() && redirects.isEmpty() && patches.wraps.isEmpty() && patches.raws.isEmpty()
                && patches.grafts.isEmpty() && patches.sesames.isEmpty() && patches.implemented.isEmpty() && patches.enums.isEmpty() ? bytes : cf.transformClass(model, transform);
        if (!patches.methodWraps.isEmpty()) {
            // after everything else: what other mods did to the method is inside what's wrapped, as under Mixin
            out = wrapMethods(className, cf, out, patches.methodWraps, new Supers(resolverLoader));
        }
        if (patches.hooks.isEmpty() && patches.redirects.isEmpty() && patches.wraps.isEmpty() && patches.raws.isEmpty()
                && patches.grafts.isEmpty() && patches.sesames.isEmpty() && patches.implemented.isEmpty() && patches.enums.isEmpty()
                && patches.methodWraps.isEmpty() && patches.bodies.isEmpty()
                && patches.rawBytes.isEmpty() && fromMacros.stream().allMatch(r -> calls.get(r)[0] <= 0)) {
            return bytes;   // the pool named the call, but no code makes it (a method handle, say)
        }
        for (RedirectPatch r : fromMacros) {
            int n = calls.get(r)[0];
            if (n > 0) {
                MacroPatch m = r.macro();
                m.sites().addAndGet(n);
                if (m.classes().add(className) && firstAtWork.add(m.modId())) {
                    Log.info("RGCT: macros of '" + m.modId() + "' at work, first in " + className);
                }
            }
        }
        for (RawBytesPatch p : patches.rawBytes) {
            Log.warn("OSHI: mod '" + p.modId() + "' brings its own hooks for " + className
                    + ". Old school rules: you break it, you bought it.");
            byte[] next = p.transform().apply(out);
            if (next == null || next.length == 0) {
                throw new IllegalStateException("mod '" + p.modId() + "' returned no bytes for " + className);
            }
            out = next;
        }

        for (RedirectPatch r : patches.redirects) {
            int found = calls.get(r)[0];
            if (found < 0) {
                Log.warn("RGCT: mod '" + r.modId() + "' redirects a call in " + className + "#" + r.label()
                        + ", but no such method with a body exists. Wrong game version?");
            } else if (found == 0) {
                String hint = r.call().isNamed() && !new Supers(resolverLoader).has(r.call().owner(), r.call().name(), r.call().desc())
                        ? " " + r.call().owner().replace('/', '.') + " has no " + r.call().name() + r.call().desc()
                        + ", not even inherited: name the class that declares it (or a subclass of that one)."
                        : " Wrong game version?";
                Log.warn("RGCT: mod '" + r.modId() + "' redirects " + r.call().label() + " in " + className + "#"
                        + r.label() + ", but that method never makes that call" + (r.call().encore() > 0 ? " that many times" : "")
                        + "." + hint);
            }
        }
        for (WrapPatch w : patches.wraps) {
            int found = wrapHits.get(w)[0];
            if (found < 0) {
                Log.warn("RGCT: mod '" + w.modId() + "' has a " + w.what() + " in " + className + "#" + w.label()
                        + ", but no such method with a body exists. Wrong game version?");
            } else if (found == 0) {
                Log.warn("RGCT: mod '" + w.modId() + "' has a " + w.what() + " of " + w.call().label() + " in " + className
                        + "#" + w.label() + ", but that method never " + (w.call().isConstant() ? "loads that constant" : "makes that call")
                        + (w.call().encore() > 0 ? " that many times" : "") + ". Wrong game version?");
            }
        }
        for (BodyPatch b : patches.bodies) {
            if (!bodiesFound.contains(b)) {
                Log.warn("RGCT: mod '" + b.modId() + "' replaces the body of " + className + "#" + b.label()
                        + ", but no such method with a body exists. Wrong game version?");
            }
        }
        for (HookPatch h : patches.hooks) {
            if (!matched.contains(h)) {
                Log.warn("RGCT: mod '" + h.modId() + "' targets " + className + "#" + h.label()
                        + ", but no such method with a body exists. Wrong game version?");
            } else if (h.call() != null && callHits.get(h)[0] == 0) {
                Log.warn("RGCT: mod '" + h.modId() + "' hooks " + className + "#" + h.label() + " " + h.at()
                        + ", but that method never makes that call" + (h.nth() > 0 ? " that many times" : "")
                        + ". Wrong game version?");
            }
        }
        return out;
    }

    /**
     * Each wrapped method's body moved into {@code rgct$wrapped$<name>}, private, static and
     * synthetic (its object, if it has one, the first argument: the code reads it as {@code this}
     * from the same slot), the method left calling it; then that call wrapped by every mod's layer.
     */
    private static byte[] wrapMethods(String className, ClassFile cf, byte[] bytes, List<MethodWrap> wraps, Supers supers) {
        ClassModel model = cf.parse(bytes);
        ClassDesc self = model.thisClass().asSymbol();
        boolean isInterface = model.flags().has(java.lang.reflect.AccessFlag.INTERFACE);
        Map<String, MethodWrap> first = new LinkedHashMap<>();          // name + descriptor -> its first wrap
        wraps.forEach(w -> first.putIfAbsent(w.label(), w));
        Map<String, MethodTypeDesc> bodies = new LinkedHashMap<>();      // name + descriptor -> the body's descriptor
        for (MethodModel mm : model.methods()) {
            String key = mm.methodName().stringValue() + mm.methodType().stringValue();
            if (first.containsKey(key) && mm.code().isPresent()) {
                boolean isStatic = mm.flags().has(java.lang.reflect.AccessFlag.STATIC);
                MethodTypeDesc t = mm.methodTypeSymbol();
                bodies.put(key, isStatic ? t : t.insertParameterTypes(0, self));
            }
        }
        for (MethodWrap w : wraps) {
            if (!bodies.containsKey(w.label())) {
                Log.warn("RGCT: mod '" + w.modId() + "' wraps " + className + "#" + w.label()
                        + " whole, but no such method with a body exists. Wrong game version?");
            }
        }
        if (bodies.isEmpty()) {
            return bytes;
        }
        byte[] split = cf.transformClass(model, (clb, cle) -> {
            if (!(cle instanceof MethodModel mm) || !bodies.containsKey(mm.methodName().stringValue() + mm.methodType().stringValue())) {
                clb.with(cle);
                return;
            }
            String key = mm.methodName().stringValue() + mm.methodType().stringValue();
            MethodTypeDesc bodyType = bodies.get(key);
            String body = first.get(key).body();
            // the body: the code as it is, and what's about the code (exceptions); the rest stays with the method
            clb.withMethod(body, bodyType, ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | ClassFile.ACC_SYNTHETIC, mb -> {
                for (var me : mm) {
                    if (me instanceof java.lang.classfile.CodeModel || me instanceof java.lang.classfile.attribute.ExceptionsAttribute) {
                        mb.with(me);
                    }
                }
            });
            clb.withMethod(mm.methodName(), mm.methodType(), mm.flags().flagsMask(), mb -> {
                for (var me : mm) {
                    if (!(me instanceof java.lang.classfile.CodeModel) && !(me instanceof AccessFlags)) {
                        mb.with(me);
                    }
                }
                mb.withCode(cb -> {
                    int slot = 0;
                    for (ClassDesc p : bodyType.parameterList()) {
                        TypeKind k = TypeKind.from(p);
                        cb.loadLocal(k, slot);
                        slot += k.slotSize();
                    }
                    cb.invokestatic(self, body, bodyType, isInterface);
                    cb.return_(TypeKind.from(bodyType.returnType()));
                });
            });
        });
        List<WrapPatch> calls = new ArrayList<>();
        for (MethodWrap w : wraps) {
            MethodTypeDesc bodyType = bodies.get(w.label());
            if (bodyType != null) {
                calls.add(new WrapPatch(w.modId(), w.method(), w.descriptor(), new CallScan.Member(
                        java.lang.invoke.MethodHandleInfo.REF_invokeStatic, className.replace('.', '/'), w.body(),
                        bodyType.descriptorString()), w.layer()));
            }
        }
        Map<WrapPatch, int[]> hits = new IdentityHashMap<>();
        calls.forEach(c -> hits.put(c, new int[] {-1}));
        return cf.transformClass(cf.parse(split), hookTransform(className, List.of(), List.of(), calls,
                Collections.newSetFromMap(new IdentityHashMap<>()), new IdentityHashMap<>(), new IdentityHashMap<>(), hits, supers));
    }

    private List<MacroPatch> macrosCovering(String className) {
        if (macros.isEmpty()) {
            return List.of();
        }
        List<MacroPatch> out = new ArrayList<>();
        for (MacroPatch m : macros) {
            if (m.covers(className)) {
                out.add(m);
            }
        }
        return out;
    }

    /** The macros whose call this class's constant pool names: the rest can't apply, so the class stays as it is. */
    private static List<RedirectPatch> macroRedirects(String className, ClassModel model, List<MacroPatch> covering) {
        if (covering.isEmpty()) {
            return List.of();
        }
        Set<String> owners = new java.util.HashSet<>();
        covering.forEach(m -> owners.add(m.call().owner()));
        Set<String> refs = new java.util.HashSet<>();
        for (java.lang.classfile.constantpool.PoolEntry e : model.constantPool()) {
            if (e instanceof java.lang.classfile.constantpool.MemberRefEntry ref
                    && !(e instanceof java.lang.classfile.constantpool.FieldRefEntry)
                    && owners.contains(ref.owner().asInternalName())) {
                refs.add(ref.owner().asInternalName() + "." + ref.name().stringValue() + ref.type().stringValue());
            }
        }
        List<RedirectPatch> out = new ArrayList<>();
        for (MacroPatch m : covering) {
            CallScan.Member c = m.call();
            if (refs.contains(c.owner() + "." + c.name() + c.desc())) {
                out.add(new RedirectPatch(m.modId(), null, null, c, m.id(), m));
            }
        }
        if (!out.isEmpty() && model.majorVersion() < ClassFile.JAVA_7_VERSION) {
            Log.warn("RGCT: " + className + " is a Java " + (model.majorVersion() - 44) + " class, too old for a macro's"
                    + " rewritten call: left alone (" + out.get(0).call().label() + ")");
            return List.of();
        }
        return out;
    }

    /**
     * Grafts, minus what their interfaces' parents ask for that the class gets anyway: from its
     * superclasses, as they are or as grafts make them (an accessor interface extending another,
     * grafted onto the superclass). What's left, the class must have itself.
     */
    private List<Graft.Patch> inheriting(String className, List<Graft.Patch> grafts, ClassLoader resolverLoader) {
        if (grafts.stream().allMatch(g -> g.required().isEmpty())) {
            return grafts;
        }
        Supers supers = new Supers(resolverLoader);
        String self = className.replace('.', '/');
        java.util.Set<String> fromAbove = new java.util.HashSet<>();
        for (var e : byClass.entrySet()) {
            String other = e.getKey().replace('.', '/');
            if (!other.equals(self) && supers.isSubtype(self, other)) {
                for (Graft.Patch g : e.getValue().grafts) {
                    g.slots().forEach(sl -> {
                        if (sl.method()) {
                            fromAbove.add(sl.name() + sl.descriptor());
                        } else {
                            fromAbove.add(sl.name() + "()" + sl.descriptor());
                            fromAbove.add(sl.name() + "(" + sl.descriptor() + ")V");
                        }
                    });
                    fromAbove.addAll(g.defaults());
                }
            }
        }
        List<Graft.Patch> out = new ArrayList<>();
        for (Graft.Patch g : grafts) {
            java.util.Set<String> left = new java.util.LinkedHashSet<>();
            for (String r : g.required()) {
                String name = r.substring(0, r.indexOf('('));
                String desc = r.substring(r.indexOf('('));
                String sup = supers.superOf(self);
                if (!fromAbove.contains(r) && (sup == null || !supers.has(sup, name, desc))) {
                    left.add(r);
                }
            }
            out.add(new Graft.Patch(g.modId(), g.iface(), g.slots(), g.defaults(), left, g.owned()));
        }
        return out;
    }

    /** The hooks at one call (with one nth) in one method: observers before and after, and an intercept site. */
    record AtCall(CallScan.Member call, int nth, List<HookPatch> patches, int[] before, int[] after, int site, int afterSite) {
    }

    private static ClassTransform hookTransform(String className, List<HookPatch> hooks, List<RedirectPatch> redirects,
                                                List<WrapPatch> wraps, Set<HookPatch> matched,
                                                Map<RedirectPatch, int[]> calls, Map<HookPatch, int[]> callHits,
                                                Map<WrapPatch, int[]> wrapHits, Supers supers) {
        if (hooks.isEmpty() && redirects.isEmpty() && wraps.isEmpty()) {
            return ClassTransform.ACCEPT_ALL;
        }
        return (clb, cle) -> {
            if (cle instanceof MethodModel mm && mm.code().isPresent()) {
                Map<Where, List<HookPatch>> found = new LinkedHashMap<>();
                for (HookPatch h : hooks) {
                    if (h.matches(mm)) {
                        found.computeIfAbsent(h.where(), w -> new ArrayList<>()).add(h);
                    }
                }
                List<RedirectPatch> here = new ArrayList<>();
                for (RedirectPatch r : redirects) {
                    if (r.matches(mm)) {
                        here.add(r);
                        int[] n = calls.get(r);
                        if (n[0] < 0) {
                            n[0] = 0;
                        }
                    }
                }
                List<WrapPatch> wrapped = new ArrayList<>();
                for (WrapPatch w : wraps) {
                    if (w.matches(mm)) {
                        wrapped.add(w);
                        int[] n = wrapHits.get(w);
                        if (n[0] < 0) {
                            n[0] = 0;
                        }
                    }
                }
                if (!found.isEmpty() || !here.isEmpty() || !wrapped.isEmpty()) {
                    // On a constructor, interceptHead runs before super(): self is null, the
                    // arguments can change, cancel() throws (HookContext).
                    List<HookPatch> interceptHead = found.getOrDefault(Where.INTERCEPT_HEAD, List.of());
                    found.values().forEach(l -> l.forEach(matched::add));

                    MethodShape shape = MethodShape.of(className, mm);
                    int headSite = site(shape, interceptHead, true);
                    int returnSite = site(shape, found.getOrDefault(Where.INTERCEPT_RETURN, List.of()), false);
                    List<AtCall> atCalls = atCalls(shape, found);

                    Injector injector = new Injector(shape,
                            ids(found.get(Where.HEAD)), ids(found.get(Where.RETURN)), headSite, returnSite, here, calls,
                            NewPlan.of(className, mm, here, wrapped), supers, atCalls, callHits, wrapped, wrapHits, Lv.of(mm, shape),
                            atCalls.stream().anyMatch(a -> a.call().isAllocate()) ? NewPair.of(mm) : null);
                    if (injector.isEmpty()) {
                        clb.with(cle);
                    } else {
                        clb.transformMethod(mm, MethodTransform.transformingCode(injector));
                    }
                    return;
                }
            }
            clb.with(cle);
        };
    }

    /** This method's hooks at calls, grouped by call and nth; intercepts at one call share a site, as at the head. */
    private static List<AtCall> atCalls(MethodShape shape, Map<Where, List<HookPatch>> found) {
        Map<String, List<HookPatch>> groups = new LinkedHashMap<>();
        for (Where w : List.of(Where.CALL, Where.AFTER_CALL, Where.INTERCEPT_CALL, Where.INTERCEPT_AFTER_CALL)) {
            for (HookPatch h : found.getOrDefault(w, List.of())) {
                groups.computeIfAbsent(h.call().kind() + " " + h.call().label() + " #" + h.nth(), k -> new ArrayList<>()).add(h);
            }
        }
        List<AtCall> out = new ArrayList<>();
        for (List<HookPatch> g : groups.values()) {
            List<HookPatch> intercepts = g.stream().filter(h -> h.where() == Where.INTERCEPT_CALL).toList();
            out.add(new AtCall(g.get(0).call(), g.get(0).nth(), g,
                    ids(g.stream().filter(h -> h.where() == Where.CALL).toList()),
                    ids(g.stream().filter(h -> h.where() == Where.AFTER_CALL).toList()),
                    site(shape, intercepts, true),
                    site(shape, g.stream().filter(h -> h.where() == Where.INTERCEPT_AFTER_CALL).toList(), true)));
        }
        return out;
    }

    private static int site(MethodShape shape, List<HookPatch> hooks, boolean head) {
        if (hooks.isEmpty()) {
            return -1;
        }
        return HookDispatch.registerSite(new HookDispatch.Site(
                hooks.stream().mapToInt(HookPatch::hookId).toArray(),
                shape.argKinds(), shape.returnKind(), head, shape.label(), hooks.stream().anyMatch(HookPatch::locals),
                hooks.stream().anyMatch(h -> h.locals()
                        && (h.effects() == null || h.effects().contains(EffectScan.Kind.SETS_LOCALS)))));
    }

    private static int[] ids(List<HookPatch> hooks) {
        return hooks == null ? new int[0] : hooks.stream().mapToInt(HookPatch::hookId).toArray();
    }

    /** Everything about a method's signature the injector needs. */
    private record MethodShape(String label, boolean isStatic, boolean isCtor,
                               List<ClassDesc> params, int[] slots, ClassDesc returnType) {

        static MethodShape of(String className, MethodModel mm) {
            MethodTypeDesc type = mm.methodTypeSymbol();
            boolean isStatic = mm.flags().has(AccessFlag.STATIC);
            List<ClassDesc> params = type.parameterList();
            int[] slots = new int[params.size()];
            int slot = isStatic ? 0 : 1;
            for (int i = 0; i < params.size(); i++) {
                slots[i] = slot;
                slot += TypeKind.from(params.get(i)).slotSize();
            }
            String label = className + "#" + mm.methodName().stringValue() + mm.methodType().stringValue();
            return new MethodShape(label, isStatic, mm.methodName().equalsString("<init>"),
                    params, slots, type.returnType());
        }

        String argKinds() {
            StringBuilder sb = new StringBuilder();
            params.forEach(p -> sb.append(p.descriptorString().charAt(0)));
            return sb.toString();
        }

        char returnKind() {
            return returnType.descriptorString().charAt(0);
        }

        boolean returnsVoid() {
            return returnKind() == 'V';
        }

        /** The first slot after {@code this} and the parameters: where the method body's own locals start. */
        int firstLocalSlot() {
            int slot = isStatic ? 0 : 1;
            for (ClassDesc p : params) {
                slot += TypeKind.from(p).slotSize();
            }
            return slot;
        }
    }

    /**
     * One entry of a method's local variable table, its scope as indexes into the method's code
     * elements (the same counting as the injector's): in scope from {@code from} up to, not
     * including, {@code to}.
     */
    record Lv(int from, int to, int slot, String name, String desc) {
        static List<Lv> of(MethodModel mm, MethodShape shape) {
            List<CodeElement> code = mm.code().orElseThrow().elementList();
            Map<Label, Integer> where = new IdentityHashMap<>();
            List<java.lang.classfile.instruction.LocalVariable> vars = new ArrayList<>();
            for (int i = 0; i < code.size(); i++) {
                if (code.get(i) instanceof java.lang.classfile.instruction.LabelTarget t) {
                    where.putIfAbsent(t.label(), i);
                } else if (code.get(i) instanceof java.lang.classfile.instruction.LocalVariable v) {
                    vars.add(v);
                }
            }
            List<Lv> out = new ArrayList<>();
            for (var v : vars) {
                Integer from = where.get(v.startScope());
                Integer to = where.get(v.endScope());
                if (from != null) {
                    out.add(new Lv(from, to == null ? Integer.MAX_VALUE : to, v.slot(), v.name().stringValue(),
                            v.type().stringValue()));
                }
            }
            // and those it doesn't name, known from the frames: #slot (since 1.40)
            for (Unnamed.Local u : Unnamed.of(mm)) {
                out.add(new Lv(u.from(), u.to(), u.slot(), u.name(), u.desc()));
            }
            return out;
        }
    }

    /**
     * Which {@code new}s in a method are redirected: each {@code NEW X; DUP; ...arguments...;
     * INVOKESPECIAL X.<init>} whose constructor a redirect names loses its NEW and DUP, and the
     * constructor call becomes a call of the factory, which takes the same arguments and returns the
     * object. Found by walking the code once, pairing each constructor call with the latest NEW of
     * its class still open, as Java nests them. Indexes are the code's elements, in order.
     */
    static final class NewPlan {
        final java.util.BitSet dropped = new java.util.BitSet();
        final Map<Integer, RedirectPatch> replaced = new java.util.HashMap<>();
        final Map<Integer, List<WrapPatch>> wrapped = new java.util.HashMap<>();   // a new's layers, outermost first (since 1.24)

        static NewPlan of(String className, MethodModel mm, List<RedirectPatch> redirects, List<WrapPatch> wraps) {
            if (redirects.stream().noneMatch(r -> r.call().isNew()) && wraps.stream().noneMatch(w -> w.call().isNew())) {
                return null;
            }
            Map<WrapPatch, int[]> times = new IdentityHashMap<>();   // each wrap's news so far, for its encore
            List<CodeElement> code = mm.code().orElseThrow().elementList();
            NewPlan plan = new NewPlan();
            java.util.ArrayDeque<int[]> open = new java.util.ArrayDeque<>();      // {NEW index, DUP index or -1}
            java.util.ArrayDeque<String> owners = new java.util.ArrayDeque<>();
            for (int i = 0; i < code.size(); i++) {
                CodeElement e = code.get(i);
                if (e instanceof java.lang.classfile.instruction.NewObjectInstruction n) {
                    int dup = -1;
                    for (int j = i + 1; j < code.size(); j++) {
                        if (code.get(j) instanceof java.lang.classfile.Instruction next) {
                            dup = next.opcode() == java.lang.classfile.Opcode.DUP ? j : -1;
                            break;
                        }
                    }
                    open.push(new int[] {i, dup});
                    owners.push(n.className().asInternalName());
                } else if (e instanceof InvokeInstruction ii && ii.opcode() == java.lang.classfile.Opcode.INVOKESPECIAL
                        && ii.name().equalsString("<init>") && !open.isEmpty()
                        && owners.peek().equals(ii.owner().asInternalName())) {
                    int[] made = open.pop();
                    owners.pop();
                    for (RedirectPatch r : redirects) {
                        if (r.call().isNew() && r.call().matches(ii)) {
                            if (made[1] < 0) {
                                Log.warn("RGCT: mod '" + r.modId() + "' redirects " + r.call().label() + " in " + className
                                        + "#" + r.label() + ", but one of those isn't the usual NEW, DUP: left alone.");
                            } else {
                                plan.dropped.set(made[0]);
                                plan.dropped.set(made[1]);
                                plan.replaced.put(i, r);
                            }
                            break;
                        }
                    }
                    List<WrapPatch> layers = new ArrayList<>();
                    for (WrapPatch w : wraps) {
                        if (w.call().isNew() && w.call().matches(ii)) {
                            int k = times.computeIfAbsent(w, x -> new int[1])[0]++;
                            if (w.call().encore() < 0 || w.call().encore() == k) {
                                layers.add(w);
                            }
                        }
                    }
                    if (!layers.isEmpty()) {
                        if (made[1] < 0) {
                            Log.warn("RGCT: mod '" + layers.getFirst().modId() + "' wraps " + layers.getFirst().call().label() + " in "
                                    + className + "#" + layers.getFirst().label() + ", but one of those isn't the usual NEW, DUP: left alone.");
                        } else {
                            plan.dropped.set(made[0]);
                            plan.dropped.set(made[1]);
                            plan.wrapped.put(i, layers);
                        }
                    }
                }
            }
            return plan.replaced.isEmpty() && plan.wrapped.isEmpty() ? null : plan;
        }
    }

    /**
     * A new's {@code NEW} and the constructor call that makes its object ({@code init}, an index of
     * the code's elements), paired as Java nests them (since 1.40): for {@link Rgct#allocate}.
     */
    record NewPair(int init, String owner, String desc) {
        /** Every new of a method, by its {@code NEW}'s index. */
        static Map<Integer, NewPair> of(MethodModel mm) {
            List<CodeElement> code = mm.code().orElseThrow().elementList();
            Map<Integer, NewPair> out = new java.util.HashMap<>();
            java.util.ArrayDeque<Integer> open = new java.util.ArrayDeque<>();
            java.util.ArrayDeque<String> owners = new java.util.ArrayDeque<>();
            for (int i = 0; i < code.size(); i++) {
                if (code.get(i) instanceof java.lang.classfile.instruction.NewObjectInstruction n) {
                    open.push(i);
                    owners.push(n.className().asInternalName());
                } else if (code.get(i) instanceof InvokeInstruction ii && ii.opcode() == java.lang.classfile.Opcode.INVOKESPECIAL
                        && ii.name().equalsString("<init>") && !open.isEmpty() && owners.peek().equals(ii.owner().asInternalName())) {
                    owners.pop();
                    out.put(open.pop(), new NewPair(i, ii.owner().asInternalName(), ii.type().stringValue()));
                }
            }
            return out;
        }
    }

    /** Rewrites one method body: observe hooks, then intercept sites, at head and at each return. */
    private static final class Injector implements CodeTransform {
        private final MethodShape shape;
        private final int[] headIds;
        private final int[] returnIds;
        private final int headSite;
        private final int returnSite;
        private final List<RedirectPatch> redirects;
        private final Map<RedirectPatch, int[]> calls;
        private final NewPlan news;
        private final Supers supers;
        private final List<AtCall> atCalls;
        private final Map<HookPatch, int[]> callHits;
        private final List<WrapPatch> wraps;
        private final Map<WrapPatch, int[]> wrapHits;
        private final List<Lv> lvt;
        private final boolean fields;     // a patch here names a field: field instructions are looked at too
        private final boolean constants;  // a patch here names a constant: constant loads are looked at too
        private final boolean typeTests;  // a patch here names an instanceof: type tests are looked at too
        private final Map<Integer, NewPair> allocations;   // the NEWs a hook here is at (Rgct.allocate), by index; else null
        private final Map<Integer, List<AtCall>> afterAllocation = new java.util.HashMap<>();   // their constructors' calls, by index
        private final boolean stores;     // a hook here is at a store to a local: stores are looked at too
        private final boolean compares;   // a wrap here is of a comparison: conditional jumps are looked at too
        private final boolean operations; // a patch here names an operation on numbers: operators are looked at too
        private final boolean loads;      // a hook here is at a load of a local: loads are looked at too
        private final boolean lambdas;    // a patch here names a lambda made: invokedynamic is looked at too
        private final boolean delegations;   // a patch here names the constructor's this(...) or super(...) (since 1.40)
        private final Set<String> elementFields;   // array fields whose element reads a patch here names
        private FieldInstruction pendingElement;   // such a field, just read: the next array load is its element
        private final Map<AtCall, int[]> seen = new IdentityHashMap<>();   // how many of its call so far, in this method
        private final Map<Object, int[]> encores = new IdentityHashMap<>(); // the same, for redirects and wraps with an encore
        private int returnTemp = -1;
        private int at = -1;                    // which element of the original code is being looked at
        private boolean made;                   // in a constructor, past super(...) or this(...): this is an object (since 1.24)
        private int scopeAhead;                 // 1 after a store: the stored local's scope starts at the next element
        private boolean superJustCalled;
        private final java.util.ArrayDeque<String> newsOpen = new java.util.ArrayDeque<>();
        /** The classes of the {@code new}s whose constructors aren't called yet: a constructor call made of one is a new's. */
        private final java.util.ArrayDeque<String> newsMade = new java.util.ArrayDeque<>();

        Injector(MethodShape shape, int[] headIds, int[] returnIds, int headSite, int returnSite,
                 List<RedirectPatch> redirects, Map<RedirectPatch, int[]> calls, NewPlan news, Supers supers,
                 List<AtCall> atCalls, Map<HookPatch, int[]> callHits, List<WrapPatch> wraps, Map<WrapPatch, int[]> wrapHits,
                 List<Lv> lvt, Map<Integer, NewPair> allocations) {
            this.lvt = lvt;
            this.fields = redirects.stream().anyMatch(r -> r.call().isField()) || wraps.stream().anyMatch(w -> w.call().isField())
                    || atCalls.stream().anyMatch(a -> a.call().isField());
            this.constants = redirects.stream().anyMatch(r -> r.call().isConstant()) || wraps.stream().anyMatch(w -> w.call().isConstant())
                    || atCalls.stream().anyMatch(a -> a.call().isConstant());
            this.typeTests = redirects.stream().anyMatch(r -> r.call().isInstanceOf()) || wraps.stream().anyMatch(w -> w.call().isInstanceOf())
                    || atCalls.stream().anyMatch(a -> a.call().isInstanceOf());
            this.allocations = allocations;
            this.stores = atCalls.stream().anyMatch(a -> a.call().isStore());
            this.loads = atCalls.stream().anyMatch(a -> a.call().isLoad()) || wraps.stream().anyMatch(w -> w.call().isLoad());
            this.lambdas = wraps.stream().anyMatch(w -> w.call().isLambda());
            this.delegations = shape.isCtor() && (wraps.stream().anyMatch(w -> w.call().isDelegate())
                    || atCalls.stream().anyMatch(a -> a.call().isDelegate()));
            this.compares = wraps.stream().anyMatch(w -> w.call().isCompare());
            this.operations = redirects.stream().anyMatch(r -> r.call().isOperation()) || wraps.stream().anyMatch(w -> w.call().isOperation())
                    || atCalls.stream().anyMatch(a -> a.call().isOperation());
            Set<String> elements = new HashSet<>();
            java.util.stream.Stream.of(redirects.stream().map(RedirectPatch::call), wraps.stream().map(WrapPatch::call),
                            atCalls.stream().map(AtCall::call)).flatMap(x -> x)
                    .filter(CallScan.Member::isElement).forEach(c -> elements.add(c.name().substring(Rgct.ELEMENT.length())));
            this.elementFields = elements;
            this.news = news;
            this.wraps = wraps;
            this.wrapHits = wrapHits;
            this.supers = supers;
            this.atCalls = atCalls;
            this.callHits = callHits;
            atCalls.forEach(a -> seen.put(a, new int[1]));
            this.shape = shape;
            this.headIds = headIds;
            this.returnIds = returnIds;
            this.headSite = headSite;
            this.returnSite = returnSite;
            this.redirects = redirects;
            this.calls = calls;
        }

        boolean isEmpty() {
            return headIds.length == 0 && returnIds.length == 0 && headSite < 0 && returnSite < 0 && redirects.isEmpty()
                    && atCalls.isEmpty() && wraps.isEmpty();
        }

        private boolean selfAvailableAtHead() {
            return !shape.isStatic() && !shape.isCtor();
        }

        /** Whether {@code this} is there for a hook here: not static, and in a constructor past super(...) or this(...) (since 1.26). */
        private boolean selfNow() {
            return !shape.isStatic() && (!shape.isCtor() || made);
        }

        @Override
        public void atStart(CodeBuilder b) {
            for (int id : headIds) {
                emitFire(b, id, selfAvailableAtHead());
            }
            if (headSite >= 0) {
                emitInterceptHead(b);
            }
        }

        @Override
        public void accept(CodeBuilder b, CodeElement e) {
            at++;
            if (allocations != null && e instanceof java.lang.classfile.instruction.NewObjectInstruction) {
                allocation(b);
            }
            // a constructor call that makes a new's object (not super(...) or this(...)): hooks at the new go there
            boolean ofNew = false;
            if (e instanceof java.lang.classfile.instruction.NewObjectInstruction n) {
                newsMade.push(n.className().asInternalName());
            } else if (e instanceof InvokeInstruction init && init.opcode() == java.lang.classfile.Opcode.INVOKESPECIAL
                    && init.name().equalsString("<init>") && !newsMade.isEmpty() && newsMade.peek().equals(init.owner().asInternalName())) {
                newsMade.pop();
                ofNew = true;
            }
            if (shape.isCtor() && !made) {
                if (superJustCalled) {
                    made = true;
                } else if (e instanceof java.lang.classfile.instruction.NewObjectInstruction n) {
                    newsOpen.push(n.className().asInternalName());
                } else if (e instanceof InvokeInstruction init && init.opcode() == java.lang.classfile.Opcode.INVOKESPECIAL
                        && init.name().equalsString("<init>")) {
                    if (!newsOpen.isEmpty() && newsOpen.peek().equals(init.owner().asInternalName())) {
                        newsOpen.pop();
                    } else {
                        superJustCalled = true;         // super(...) or this(...): from the next instruction on
                    }
                }
            }
            List<WrapPatch> newLayers = null;   // a wrapped new: its layers, around the constructor (or its redirect)
            RedirectPatch newRedirect = null;
            if (news != null) {
                if (news.dropped.get(at)) {
                    return;                     // the NEW and DUP of a redirected new: the factory makes the object
                }
                RedirectPatch r = news.replaced.get(at);
                newLayers = news.wrapped.get(at);
                if (r != null) {
                    calls.get(r)[0]++;
                    if (newLayers == null) {
                        b.invokedynamic(DynamicCallSiteDesc.of(BOOTSTRAP, "redirect", r.siteType(), r.id()));
                        return;
                    }
                    newRedirect = r;
                }
                if (newLayers != null) {
                    newLayers.forEach(w -> wrapHits.get(w)[0]++);
                }
            }
            boolean delegation = delegations && !ofNew && e instanceof InvokeInstruction init
                    && init.opcode() == java.lang.classfile.Opcode.INVOKESPECIAL && init.name().equalsString("<init>");
            InvokeInstruction ii = newLayers != null ? asNew((InvokeInstruction) e)
                    : delegation ? asDelegate((InvokeInstruction) e)
                    : e instanceof InvokeInstruction call ? call
                    : e instanceof FieldInstruction f && fields ? asCall(f)
                    : e instanceof java.lang.classfile.instruction.ConstantInstruction c && constants ? asConstant(c)
                    : e instanceof java.lang.classfile.instruction.TypeCheckInstruction tc && typeTests
                            && tc.opcode() == java.lang.classfile.Opcode.INSTANCEOF ? asInstanceOf(tc)
                    : e instanceof java.lang.classfile.instruction.StoreInstruction st && stores ? asStore(st)
                    : e instanceof java.lang.classfile.instruction.LoadInstruction ld && loads ? asLoad(ld)
                    : e instanceof java.lang.classfile.instruction.InvokeDynamicInstruction indy && lambdas ? asLambda(indy)
                    : e instanceof java.lang.classfile.instruction.BranchInstruction br && compares ? asCompare(br)
                    : e instanceof java.lang.classfile.instruction.OperatorInstruction o && operations ? asOperation(o) : null;
            boolean lambdaMade = ii != null && ii.name().stringValue().startsWith(Rgct.LAMBDA);
            if (lambdaMade) {
                b.with(e);                      // a lambda made: made first, then what's made is changed
            }
            if (!elementFields.isEmpty()) {
                if (e instanceof FieldInstruction f && elementFields.contains(f.name().stringValue())
                        && (f.opcode() == java.lang.classfile.Opcode.GETFIELD || f.opcode() == java.lang.classfile.Opcode.GETSTATIC)
                        && f.typeSymbol().isArray()) {
                    pendingElement = f;
                } else if (e instanceof java.lang.classfile.instruction.ArrayLoadInstruction && pendingElement != null) {
                    ii = asElement(pendingElement);
                    pendingElement = null;
                }
            }
            if (ii != null && (!redirects.isEmpty() || !atCalls.isEmpty() || !wraps.isEmpty())) {
                List<AtCall> here = ofNew ? callsAtNew((InvokeInstruction) e) : newLayers != null ? List.of() : callsHere(ii);
                for (AtCall a : here) {
                    before(b, a);
                }
                RedirectPatch replaced = newRedirect;
                for (RedirectPatch r : newLayers != null ? List.<RedirectPatch>of() : redirects) {
                    if (!r.call().isNew() && r.call().matches(ii, r.macro() != null ? null : supers) && encore(r, r.call())) {
                        calls.get(r)[0]++;
                        replaced = r;
                        break;
                    }
                }
                List<WrapPatch> layers = newLayers != null ? newLayers : wrapsHere(ii);
                if (!layers.isEmpty() && ii.name().stringValue().startsWith(Rgct.LOAD)) {
                    b.with(e);                  // a local's value (since 1.48): loaded, then what's loaded is changed
                    ii = asLoaded(ii);
                }
                java.lang.classfile.instruction.BranchInstruction jump = null;
                boolean inverted = false;
                if (!layers.isEmpty() && ii.name().stringValue().startsWith(Rgct.COMPARE)) {
                    // a comparison: the value is the operator's as the first wrap names it, the jump by what it gave
                    jump = (java.lang.classfile.instruction.BranchInstruction) e;
                    String named = layers.getFirst().call().operator();
                    inverted = !ii.name().stringValue().startsWith(Rgct.COMPARE + named + ":");
                    String op = named;
                    List<WrapPatch> same = layers.stream().filter(w -> w.call().operator().equals(op)).toList();
                    if (same.size() < layers.size()) {
                        Log.warn("RGCT: " + shape.label() + ": wraps name one comparison as " + named
                                + " and as its inverse; the inverse's are left out");
                        layers = same;
                    }
                    if (inverted) {
                        ii = asCompare(jump, named);
                    }
                }
                // The arguments (and receiver) are already on the stack, exactly as the call wanted them.
                if (!layers.isEmpty() && delegation) {
                    delegate(b, e, ii, layers);
                } else if (layers.size() == 1 && replaced == null && jump == null && e == ii
                        && layers.getFirst().layer().direct() != null && fits(ii, layers.getFirst().layer().direct())) {
                    direct(b, ii, layers.getFirst().layer().direct());
                } else if (!layers.isEmpty()) {
                    boolean receiver = ii.opcode() != java.lang.classfile.Opcode.INVOKESTATIC;
                    boolean reads = layers.stream().anyMatch(w -> w.layer().reads());
                    boolean sets = layers.stream().anyMatch(w -> w.layer().sets());
                    List<Lv> locals = reads ? inScope() : List.of();
                    int site = HookDispatch.registerWrapSite(new Wraps.Site(
                            layers.stream().map(WrapPatch::layer).toArray(Wraps.Layer[]::new),
                            replaced == null ? -1 : replaced.id(), receiver ? 1 : 0,
                            reads ? locals(locals, sets ? null : "RGCT didn't see a wrapper here set locals: call"
                                    + " setLocal in the wrapper itself, or in a method of its own class") : null,
                            shape.label()));
                    MethodTypeDesc type = receiver ? ii.typeSymbol().insertParameterTypes(0, ii.owner().asSymbol())
                            : ii.typeSymbol();
                    int array = -1;
                    if (reads) {
                        // the locals ride after the call's own values, in one array the wrappers may write to
                        type = type.insertParameterTypes(type.parameterCount(), ConstantDescs.CD_Object.arrayType());
                        b.loadConstant(locals.size());
                        b.anewarray(ConstantDescs.CD_Object);
                        for (int i = 0; i < locals.size(); i++) {
                            TypeKind kind = TypeKind.from(ClassDesc.ofDescriptor(locals.get(i).desc()));
                            b.dup();
                            b.loadConstant(i);
                            b.loadLocal(kind, locals.get(i).slot());
                            box(b, kind);
                            b.aastore();
                        }
                        if (sets) {
                            array = b.allocateLocal(TypeKind.REFERENCE);
                            b.dup();
                            b.astore(array);
                        }
                    }
                    b.invokedynamic(DynamicCallSiteDesc.of(BOOTSTRAP_WRAP, "wrap", type, site, original(ii)));
                    if (array >= 0) {
                        writeBack(b, array, 0, locals);
                    }
                    if (jump != null) {
                        if (inverted) {
                            b.ifeq(jump.target());          // the code jumps when the comparison named is false
                        } else {
                            b.ifne(jump.target());
                        }
                    }
                } else if (replaced != null) {
                    b.invokedynamic(DynamicCallSiteDesc.of(BOOTSTRAP, "redirect", replaced.siteType(ii), replaced.id()));
                } else if (!lambdaMade) {
                    b.with(e);
                }
                scopeAhead = ii.name().stringValue().startsWith(Rgct.STORE) ? 1 : 0;
                List<AtCall> after = here;
                List<AtCall> allocated = afterAllocation.remove(at);
                if (allocated != null) {
                    after = new ArrayList<>(here);
                    after.addAll(allocated);
                }
                boolean self = selfNow() || delegation;     // right after this(...) or super(...): the object is made
                for (AtCall a : after) {
                    for (int id : a.after()) {
                        emitFire(b, id, self);
                    }
                    if (a.afterSite() >= 0) {
                        emitIntercept(b, a.afterSite(), self);    // what the call left stays below
                    }
                }
                scopeAhead = 0;
                return;
            }
            if (e instanceof ReturnInstruction) {
                if (returnSite >= 0) {
                    emitInterceptReturn(b);
                }
                for (int id : returnIds) {
                    emitFire(b, id, !shape.isStatic());
                }
            }
            b.with(e);
        }

        /**
         * The hooks at this {@code NEW}'s new ({@link Rgct#allocate}, since 1.40): those before it
         * right here, its arguments not made yet; those after it at its constructor's call.
         */
        private void allocation(CodeBuilder b) {
            NewPair pair = allocations.get(at);
            if (pair == null) {
                return;                         // a NEW whose constructor isn't called here: nothing names it
            }
            for (AtCall a : atCalls) {
                if (!a.call().isAllocate() || !a.call().owner().equals(pair.owner()) || !a.call().desc().equals(pair.desc())) {
                    continue;
                }
                int k = seen.get(a)[0];
                seen.get(a)[0]++;
                if (a.nth() < 0 || a.nth() == k) {
                    a.patches().forEach(h -> callHits.get(h)[0]++);
                    before(b, a);
                    afterAllocation.computeIfAbsent(pair.init(), x -> new ArrayList<>()).add(a);
                }
            }
        }

        /** A matching call is this patch's, if its encore is this time (counting it): every time without one. */
        private boolean encore(Object patch, CallScan.Member call) {
            if (call.encore() < 0) {
                return true;
            }
            return encores.computeIfAbsent(patch, k -> new int[1])[0]++ == call.encore();
        }

        /** The wraps of this call, in load order: the first is the outermost. */
        private List<WrapPatch> wrapsHere(InvokeInstruction ii) {
            if (wraps.isEmpty() || ii.name().equalsString("<init>")) {
                return List.of();
            }
            List<WrapPatch> out = new ArrayList<>();
            for (WrapPatch w : wraps) {
                if (w.call().matches(ii, supers) && encore(w, w.call())) {
                    out.add(w);
                    wrapHits.get(w)[0]++;
                }
            }
            return out;
        }

        /**
         * A field read or write as the call it acts as ({@link Rgct#harvest}, {@link Rgct#sow}): a
         * pseudo-method {@code <field>name}, {@code ()T} to read, {@code (T)V} to write, invokestatic
         * for a static field. Never emitted: only matched, typed and handed to {@link #original}.
         */
        private static InvokeInstruction asCall(FieldInstruction f) {
            String type = f.typeSymbol().descriptorString();
            boolean read = f.opcode() == java.lang.classfile.Opcode.GETFIELD || f.opcode() == java.lang.classfile.Opcode.GETSTATIC;
            boolean isStatic = f.opcode() == java.lang.classfile.Opcode.GETSTATIC || f.opcode() == java.lang.classfile.Opcode.PUTSTATIC;
            var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
            var ref = pool.methodRefEntry(pool.classEntry(f.owner().asSymbol()),
                    pool.nameAndTypeEntry(Rgct.FIELD + f.name().stringValue(),
                            MethodTypeDesc.ofDescriptor(read ? "()" + type : "(" + type + ")V")));
            return InvokeInstruction.of(isStatic ? java.lang.classfile.Opcode.INVOKESTATIC : java.lang.classfile.Opcode.INVOKEVIRTUAL, ref);
        }

        /**
         * A store to a local as the call it acts as: {@code static void <store>name(T)}, the local
         * named by the table of locals there (its scope starts at the store or right after); null for a
         * local the table doesn't name.
         */
        private InvokeInstruction asStore(java.lang.classfile.instruction.StoreInstruction st) {
            for (Lv v : lvt) {
                if (v.slot() == st.slot() && v.from() <= at + 1 && at + 1 < v.to()) {
                    var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
                    var ref = pool.methodRefEntry(pool.classEntry(ConstantDescs.CD_Object),
                            pool.nameAndTypeEntry(Rgct.STORE + v.name(), MethodTypeDesc.ofDescriptor("(" + v.desc() + ")V")));
                    return InvokeInstruction.of(java.lang.classfile.Opcode.INVOKESTATIC, ref);
                }
            }
            return null;
        }

        /**
         * A load of a local as the call it acts as: {@code static T <load>name()}, the local named by
         * the table of locals there; null for a local the table doesn't name.
         */
        private InvokeInstruction asLoad(java.lang.classfile.instruction.LoadInstruction ld) {
            for (Lv v : lvt) {
                if (v.slot() == ld.slot() && v.from() <= at && at < v.to()) {
                    var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
                    var ref = pool.methodRefEntry(pool.classEntry(ConstantDescs.CD_Object),
                            pool.nameAndTypeEntry(Rgct.LOAD + v.name(), MethodTypeDesc.ofDescriptor("()" + v.desc())));
                    return InvokeInstruction.of(java.lang.classfile.Opcode.INVOKESTATIC, ref);
                }
            }
            return null;
        }

        /** A load as a call that takes the value loaded and returns it: {@code static T <load>name(T)}, for its changes. */
        private static InvokeInstruction asLoaded(InvokeInstruction load) {
            ClassDesc type = load.typeSymbol().returnType();
            var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
            var ref = pool.methodRefEntry(pool.classEntry(ConstantDescs.CD_Object),
                    pool.nameAndTypeEntry(load.name().stringValue(), MethodTypeDesc.of(type, type)));
            return InvokeInstruction.of(java.lang.classfile.Opcode.INVOKESTATIC, ref);
        }

        /**
         * A lambda or method reference made ({@code invokedynamic} of {@code LambdaMetafactory}) as a
         * call that takes the object made and returns it: {@code static T <lambda>name desc(T)}, the
         * name its method's; null for any other {@code invokedynamic}.
         */
        private static InvokeInstruction asLambda(java.lang.classfile.instruction.InvokeDynamicInstruction indy) {
            if (!indy.bootstrapMethod().owner().descriptorString().equals("Ljava/lang/invoke/LambdaMetafactory;")
                    || indy.bootstrapArgs().size() < 2 || !(indy.bootstrapArgs().get(1) instanceof DirectMethodHandleDesc impl)) {
                return null;
            }
            ClassDesc made = indy.typeSymbol().returnType();
            var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
            var ref = pool.methodRefEntry(pool.classEntry(impl.owner()),
                    pool.nameAndTypeEntry(Rgct.LAMBDA + impl.methodName() + impl.lookupDescriptor(), MethodTypeDesc.of(made, made)));
            return InvokeInstruction.of(java.lang.classfile.Opcode.INVOKESTATIC, ref);
        }

        /**
         * A conditional jump as the comparison it makes, the call it acts as: {@code static boolean
         * <compare>op:form(T, T)}, {@code op} the one the code jumps on ({@code operator}: that one
         * instead), {@code form} {@code 2} for two ints, {@code 2a} two objects, {@code 0} an int
         * against zero, {@code null} an object against null. Null for a jump that compares nothing.
         */
        private static InvokeInstruction asCompare(java.lang.classfile.instruction.BranchInstruction br) {
            return asCompare(br, null);
        }

        private static InvokeInstruction asCompare(java.lang.classfile.instruction.BranchInstruction br, String operator) {
            String op;
            String form;
            switch (br.opcode()) {
                case IF_ICMPEQ -> { op = "=="; form = "2"; }
                case IF_ICMPNE -> { op = "!="; form = "2"; }
                case IF_ICMPLT -> { op = "<"; form = "2"; }
                case IF_ICMPGE -> { op = ">="; form = "2"; }
                case IF_ICMPGT -> { op = ">"; form = "2"; }
                case IF_ICMPLE -> { op = "<="; form = "2"; }
                case IF_ACMPEQ -> { op = "=="; form = "2a"; }
                case IF_ACMPNE -> { op = "!="; form = "2a"; }
                case IFEQ -> { op = "=="; form = "0"; }
                case IFNE -> { op = "!="; form = "0"; }
                case IFLT -> { op = "<"; form = "0"; }
                case IFGE -> { op = ">="; form = "0"; }
                case IFGT -> { op = ">"; form = "0"; }
                case IFLE -> { op = "<="; form = "0"; }
                case IFNULL -> { op = "=="; form = "null"; }
                case IFNONNULL -> { op = "!="; form = "null"; }
                default -> {
                    return null;
                }
            }
            String desc = switch (form) {
                case "2" -> "(II)Z";
                case "2a" -> "(Ljava/lang/Object;Ljava/lang/Object;)Z";
                case "0" -> "(I)Z";
                default -> "(Ljava/lang/Object;)Z";
            };
            var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
            var ref = pool.methodRefEntry(pool.classEntry(ConstantDescs.CD_Object),
                    pool.nameAndTypeEntry(Rgct.COMPARE + (operator != null ? operator : op) + ":" + form, MethodTypeDesc.ofDescriptor(desc)));
            return InvokeInstruction.of(java.lang.classfile.Opcode.INVOKESTATIC, ref);
        }

        /**
         * An {@code instanceof} as the call it acts as (since 1.40): {@code static boolean <instanceof>(Object)}
         * of its class, the object tested taken and the outcome given.
         */
        private static InvokeInstruction asInstanceOf(java.lang.classfile.instruction.TypeCheckInstruction tc) {
            var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
            var ref = pool.methodRefEntry(pool.classEntry(tc.type().asSymbol()),
                    pool.nameAndTypeEntry(Rgct.INSTANCEOF, MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_Object)));
            return InvokeInstruction.of(java.lang.classfile.Opcode.INVOKESTATIC, ref);
        }

        /** {@code MethodHandle.bindTo}: {@code Class.isInstance} bound to the class tested, the original of an instanceof. */
        private static final DirectMethodHandleDesc BIND_TO = MethodHandleDesc.ofMethod(
                DirectMethodHandleDesc.Kind.VIRTUAL, ConstantDescs.CD_MethodHandle, "bindTo",
                MethodTypeDesc.of(ConstantDescs.CD_MethodHandle, ConstantDescs.CD_Object));

        private static final DirectMethodHandleDesc IS_INSTANCE = MethodHandleDesc.ofMethod(
                DirectMethodHandleDesc.Kind.VIRTUAL, ConstantDescs.CD_Class, "isInstance",
                MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_Object));

        /** A constructor call ({@code new}) as the call it acts as: {@code static T <new>(args)}, the object made and returned. */
        private static InvokeInstruction asNew(InvokeInstruction init) {
            var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
            var ref = pool.methodRefEntry(pool.classEntry(init.owner().asSymbol()),
                    pool.nameAndTypeEntry(NEW, init.typeSymbol().changeReturnType(init.owner().asSymbol())));
            return InvokeInstruction.of(java.lang.classfile.Opcode.INVOKESTATIC, ref);
        }

        /**
         * The constructor's own {@code this(...)} or {@code super(...)} as the call it acts as (since
         * 1.40): {@code static void <delegate>(args)} of the class whose constructor it calls. Its
         * object isn't made, so it's never handed to anything: only its arguments are.
         */
        private static InvokeInstruction asDelegate(InvokeInstruction init) {
            var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
            var ref = pool.methodRefEntry(pool.classEntry(init.owner().asSymbol()),
                    pool.nameAndTypeEntry(Rgct.DELEGATE, init.typeSymbol()));
            return InvokeInstruction.of(java.lang.classfile.Opcode.INVOKESTATIC, ref);
        }

        /**
         * A {@code this(...)} or {@code super(...)} whose arguments mods change ({@code modifyArg},
         * since 1.40): the object below them on the stack isn't made yet, so it stays there; the
         * arguments (and the locals, for a change that takes them) go through the layers to
         * {@link HookDispatch#values}, which gives them back as an array; they go back on the stack
         * from it, and the constructor is called as the code had it.
         */
        private void delegate(CodeBuilder b, CodeElement call, InvokeInstruction ii, List<WrapPatch> layers) {
            boolean reads = layers.stream().anyMatch(w -> w.layer().reads());
            boolean sets = layers.stream().anyMatch(w -> w.layer().sets());
            List<Lv> locals = reads ? inScope() : List.of();
            int site = HookDispatch.registerWrapSite(new Wraps.Site(
                    layers.stream().map(WrapPatch::layer).toArray(Wraps.Layer[]::new), -1, 0,
                    reads ? locals(locals, sets ? null : "RGCT didn't see a change here set locals: call"
                            + " setLocal in the change itself, or in a method of its own class") : null,
                    shape.label()));
            MethodTypeDesc type = ii.typeSymbol().changeReturnType(ConstantDescs.CD_Object.arrayType());
            int array = -1;
            if (reads) {
                type = type.insertParameterTypes(type.parameterCount(), ConstantDescs.CD_Object.arrayType());
                b.loadConstant(locals.size());
                b.anewarray(ConstantDescs.CD_Object);
                for (int i = 0; i < locals.size(); i++) {
                    TypeKind kind = TypeKind.from(ClassDesc.ofDescriptor(locals.get(i).desc()));
                    b.dup();
                    b.loadConstant(i);
                    b.loadLocal(kind, locals.get(i).slot());
                    box(b, kind);
                    b.aastore();
                }
                if (sets) {
                    array = b.allocateLocal(TypeKind.REFERENCE);
                    b.dup();
                    b.astore(array);
                }
            }
            b.invokedynamic(DynamicCallSiteDesc.of(BOOTSTRAP_WRAP, "wrap", type, site, VALUES));
            if (array >= 0) {
                writeBack(b, array, 0, locals);
            }
            int values = b.allocateLocal(TypeKind.REFERENCE);
            b.astore(values);
            List<ClassDesc> params = ii.typeSymbol().parameterList();
            for (int i = 0; i < params.size(); i++) {
                b.aload(values);
                b.loadConstant(i);
                b.aaload();
                unboxOrCast(b, params.get(i));
            }
            b.with(call);
        }

        /**
         * An operation on numbers as the call it acts as: {@code static T <operation>op(T, T)}, a
         * negation {@code <operation>-(T)}; null for an array's length and a long's or a float's comparison.
         */
        private static InvokeInstruction asOperation(java.lang.classfile.instruction.OperatorInstruction o) {
            String op = Operations.operator(o.opcode());
            if (op == null) {
                return null;
            }
            String type = switch (o.typeKind()) {
                case LONG -> "J";
                case FLOAT -> "F";
                case DOUBLE -> "D";
                default -> "I";
            };
            String by = op.startsWith("<") || op.startsWith(">") ? "I" : type;
            boolean one = switch (o.opcode()) {
                case INEG, LNEG, FNEG, DNEG -> true;
                default -> false;
            };
            var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
            var ref = pool.methodRefEntry(pool.classEntry(ConstantDescs.CD_Object),
                    pool.nameAndTypeEntry(Rgct.OPERATION + op, MethodTypeDesc.ofDescriptor("(" + type + (one ? "" : by) + ")" + type)));
            return InvokeInstruction.of(java.lang.classfile.Opcode.INVOKESTATIC, ref);
        }

        /** {@link HookDispatch#values}: the bottom of a this(...)'s or super(...)'s layers, its arguments as they came. */
        private static final DirectMethodHandleDesc VALUES = MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC,
                DISPATCH, "values", MethodTypeDesc.of(ConstantDescs.CD_Object.arrayType(), ConstantDescs.CD_Object.arrayType()));

        /** {@link #asNew}'s pseudo-method name. */
        private static final String NEW = "<new>";

        /** A constant load as the call it acts as: {@code T <constant>T:value()}, static; null for one RGCT doesn't name (null, a class). */
        private static InvokeInstruction asConstant(java.lang.classfile.instruction.ConstantInstruction c) {
            java.lang.constant.ConstantDesc v = c.constantValue();
            String type;
            switch (v) {
                case Integer x -> type = "I";
                case Long x -> type = "J";
                case Float x -> type = "F";
                case Double x -> type = "D";
                case String x -> type = "Ljava/lang/String;";
                case ClassDesc x -> type = "Ljava/lang/Class;";        // a class literal (since 1.40)
                case null, default -> {
                    return null;
                }
            }
            String text = v instanceof ClassDesc cd ? (cd.isClassOrInterface() ? cd.descriptorString()
                    .substring(1, cd.descriptorString().length() - 1) : cd.descriptorString()) : String.valueOf(v);
            var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
            var ref = pool.methodRefEntry(pool.classEntry(ConstantDescs.CD_Object),
                    pool.nameAndTypeEntry(Rgct.CONSTANT + type + ":" + text, MethodTypeDesc.ofDescriptor("()" + type)));
            return InvokeInstruction.of(java.lang.classfile.Opcode.INVOKESTATIC, ref);
        }

        private static final DirectMethodHandleDesc IDENTITY_HANDLE = MethodHandleDesc.ofMethod(
                DirectMethodHandleDesc.Kind.STATIC, ClassDesc.of("java.lang.invoke.MethodHandles"), "identity",
                MethodTypeDesc.of(ConstantDescs.CD_MethodHandle, ConstantDescs.CD_Class));

        private static final DirectMethodHandleDesc CONSTANT_HANDLE = MethodHandleDesc.ofMethod(
                DirectMethodHandleDesc.Kind.STATIC, ClassDesc.of("java.lang.invoke.MethodHandles"), "constant",
                MethodTypeDesc.of(ConstantDescs.CD_MethodHandle, ConstantDescs.CD_Class, ConstantDescs.CD_Object));

        /** The element read after an array field's read, as the call it acts as: {@code T <element>name(T[], int)}, static. */
        private static InvokeInstruction asElement(FieldInstruction f) {
            ClassDesc array = f.typeSymbol();
            var pool = java.lang.classfile.constantpool.ConstantPoolBuilder.of();
            var ref = pool.methodRefEntry(pool.classEntry(f.owner().asSymbol()),
                    pool.nameAndTypeEntry(Rgct.ELEMENT + f.name().stringValue(),
                            MethodTypeDesc.of(array.componentType(), array, ConstantDescs.CD_int)));
            return InvokeInstruction.of(java.lang.classfile.Opcode.INVOKESTATIC, ref);
        }

        private static final DirectMethodHandleDesc ARRAY_ELEMENT_GETTER = MethodHandleDesc.ofMethod(
                DirectMethodHandleDesc.Kind.STATIC, ClassDesc.of("java.lang.invoke.MethodHandles"), "arrayElementGetter",
                MethodTypeDesc.of(ConstantDescs.CD_MethodHandle, ConstantDescs.CD_Class));

        /** The call itself, as a constant method handle: what the innermost layer calls. */
        private static java.lang.constant.ConstantDesc original(InvokeInstruction ii) {
            String name = ii.name().stringValue();
            if (name.startsWith(Rgct.LAMBDA) || name.startsWith(Rgct.LOAD)) {   // a lambda made, a local loaded: it's there already, it goes through
                ClassDesc type = ii.typeSymbol().returnType();
                return java.lang.constant.DynamicConstantDesc.ofNamed(ConstantDescs.BSM_INVOKE, "identity",
                        ConstantDescs.CD_MethodHandle, IDENTITY_HANDLE, type);
            }
            if (name.startsWith(Rgct.COMPARE)) {               // a comparison: Comparisons' method for it
                return MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC, ClassDesc.of(Comparisons.class.getName()),
                        Comparisons.method(name.substring(Rgct.COMPARE.length())), ii.typeSymbol());
            }
            if (name.startsWith(Rgct.OPERATION)) {             // an operation: Operations' method for it
                return MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC, ClassDesc.of(Operations.class.getName()),
                        Operations.method(name.substring(Rgct.OPERATION.length()), ii.typeSymbol().parameterCount()), ii.typeSymbol());
            }
            if (name.equals(Rgct.INSTANCEOF)) {                // an instanceof: Class.isInstance, bound to its class
                return java.lang.constant.DynamicConstantDesc.ofNamed(ConstantDescs.BSM_INVOKE, "instanceof",
                        ConstantDescs.CD_MethodHandle, BIND_TO, IS_INSTANCE, ii.owner().asSymbol());
            }
            if (name.equals(NEW)) {                            // a new: the constructor, making the object
                return MethodHandleDesc.ofConstructor(ii.owner().asSymbol(), ii.typeSymbol().parameterArray());
            }
            if (name.startsWith(Rgct.CONSTANT)) {              // a constant: MethodHandles.constant(T.class, value)
                ClassDesc type = ii.typeSymbol().returnType();
                String text = name.substring(name.indexOf(':') + 1);
                java.lang.constant.ConstantDesc value = switch (type.descriptorString()) {
                    case "I" -> Integer.valueOf(text);
                    case "J" -> Long.valueOf(text);
                    case "F" -> Float.valueOf(text);
                    case "D" -> Double.valueOf(text);
                    case "Ljava/lang/Class;" -> text.startsWith("[") ? ClassDesc.ofDescriptor(text) : ClassDesc.ofInternalName(text);
                    default -> text;
                };
                return java.lang.constant.DynamicConstantDesc.ofNamed(ConstantDescs.BSM_INVOKE, "constant",
                        ConstantDescs.CD_MethodHandle, CONSTANT_HANDLE, type, value);
            }
            if (name.startsWith(Rgct.ELEMENT)) {               // an array element: MethodHandles.arrayElementGetter(T[].class)
                return java.lang.constant.DynamicConstantDesc.ofNamed(ConstantDescs.BSM_INVOKE, "element",
                        ConstantDescs.CD_MethodHandle, ARRAY_ELEMENT_GETTER, ii.typeSymbol().parameterType(0));
            }
            if (name.startsWith(Rgct.FIELD)) {                 // a field, read or written: its getter or setter
                MethodTypeDesc t = ii.typeSymbol();
                boolean read = t.parameterCount() == 0;
                boolean isStatic = ii.opcode() == java.lang.classfile.Opcode.INVOKESTATIC;
                DirectMethodHandleDesc.Kind kind = read
                        ? isStatic ? DirectMethodHandleDesc.Kind.STATIC_GETTER : DirectMethodHandleDesc.Kind.GETTER
                        : isStatic ? DirectMethodHandleDesc.Kind.STATIC_SETTER : DirectMethodHandleDesc.Kind.SETTER;
                return MethodHandleDesc.ofField(kind, ii.owner().asSymbol(), name.substring(Rgct.FIELD.length()),
                        read ? t.returnType() : t.parameterType(0));
            }
            DirectMethodHandleDesc.Kind kind = switch (ii.opcode()) {
                case INVOKESTATIC -> ii.isInterface() ? DirectMethodHandleDesc.Kind.INTERFACE_STATIC : DirectMethodHandleDesc.Kind.STATIC;
                case INVOKEINTERFACE -> DirectMethodHandleDesc.Kind.INTERFACE_VIRTUAL;
                case INVOKESPECIAL -> ii.isInterface() ? DirectMethodHandleDesc.Kind.INTERFACE_SPECIAL : DirectMethodHandleDesc.Kind.SPECIAL;
                default -> DirectMethodHandleDesc.Kind.VIRTUAL;
            };
            return MethodHandleDesc.ofMethod(kind, ii.owner().asSymbol(), ii.name().stringValue(), ii.typeSymbol());
        }

        /** The hooks at calls that this call is for (counting it), in registration order. */
        private List<AtCall> callsHere(InvokeInstruction ii) {
            if (atCalls.isEmpty() || ii.name().equalsString("<init>")) {
                return List.of();
            }
            List<AtCall> out = new ArrayList<>();
            for (AtCall a : atCalls) {
                if (!a.call().matches(ii, supers)) {
                    continue;
                }
                // each group counts its call's sites in the method's order: k is this one's
                int k = seen.get(a)[0];
                seen.get(a)[0]++;
                if (a.nth() < 0 || a.nth() == k) {
                    out.add(a);
                    a.patches().forEach(h -> callHits.get(h)[0]++);
                }
            }
            return out;
        }

        /**
         * The hooks at a new (since 1.29) whose constructor call this is: right before it, its arguments
         * made (as Mixin's {@code @At("NEW")} comes before them, a caveat), and right after it, the object made.
         */
        private List<AtCall> callsAtNew(InvokeInstruction init) {
            if (atCalls.isEmpty()) {
                return List.of();
            }
            List<AtCall> out = new ArrayList<>();
            for (AtCall a : atCalls) {
                if (!a.call().isNew() || !a.call().matches(init)) {
                    continue;
                }
                int k = seen.get(a)[0];
                seen.get(a)[0]++;
                if (a.nth() < 0 || a.nth() == k) {
                    out.add(a);
                    a.patches().forEach(h -> callHits.get(h)[0]++);
                }
            }
            return out;
        }

        /** Observers, then the intercept site, right before the call: its arguments stay on the stack, untouched. */
        private void before(CodeBuilder b, AtCall a) {
            for (int id : a.before()) {
                emitFire(b, id, selfNow());
            }
            if (a.site() >= 0) {
                emitIntercept(b, a.site(), selfNow());
            }
        }

        private void emitFire(CodeBuilder b, int id, boolean passSelf) {
            if (DIRECT) {
                loadSelf(b, passSelf);
                b.invokedynamic(DynamicCallSiteDesc.of(BOOTSTRAP, "fire", FIRE_DIRECT, id));
                return;
            }
            b.loadConstant(id);
            loadSelf(b, passSelf);
            b.invokestatic(DISPATCH, "fire", FIRE);
        }

        /** Calls the dispatcher for an intercept site: the self, args (and return value) are on the stack. */
        private void callSite(CodeBuilder b, String name, int site) {
            if (DIRECT) {
                b.invokedynamic(DynamicCallSiteDesc.of(BOOTSTRAP, name,
                        name.equals("interceptHead") ? HEAD_DIRECT : RETURN_DIRECT, site));
            } else {
                b.invokestatic(DISPATCH, name, name.equals("interceptHead") ? INTERCEPT_HEAD : INTERCEPT_RETURN);
            }
        }

        /** The old calls take the site id first. */
        private void siteId(CodeBuilder b, int site) {
            if (!DIRECT) {
                b.loadConstant(site);
            }
        }

        private void loadSelf(CodeBuilder b, boolean passSelf) {
            if (passSelf) {
                b.aload(0);
            } else {
                b.aconst_null();
            }
        }

        /** Leaves a fresh Object[] holding the (boxed) current argument values on the stack. */
        private void packArgs(CodeBuilder b) {
            packArgs(b, List.of());
        }

        /** The arguments, then {@code locals}' values (read only: nothing writes them back). */
        private void packArgs(CodeBuilder b, List<Lv> locals) {
            List<ClassDesc> params = shape.params();
            if (params.isEmpty() && locals.isEmpty()) {
                b.getstatic(DISPATCH, "NO_ARGS", ConstantDescs.CD_Object.arrayType());
                return;
            }
            b.loadConstant(params.size() + locals.size());
            b.anewarray(ConstantDescs.CD_Object);
            for (int i = 0; i < locals.size(); i++) {
                TypeKind kind = TypeKind.from(ClassDesc.ofDescriptor(locals.get(i).desc()));
                b.dup();
                b.loadConstant(params.size() + i);
                b.loadLocal(kind, locals.get(i).slot());
                box(b, kind);
                b.aastore();
            }
            for (int i = 0; i < params.size(); i++) {
                TypeKind kind = TypeKind.from(params.get(i));
                b.dup();
                b.loadConstant(i);
                b.loadLocal(kind, shape.slots()[i]);
                box(b, kind);
                b.aastore();
            }
        }

        /** The locals in scope here, if {@code site}'s hooks read them: parameters first, then by slot. */
        private List<Lv> inScope(int site) {
            if (!HookDispatch.site(site).wantsLocals()) {
                return List.of();
            }
            return inScope();
        }

        /** The locals in scope here, parameters first, then by slot. */
        private List<Lv> inScope() {
            int here = Math.max(at, 0) + scopeAhead;
            List<Lv> out = new ArrayList<>();
            for (Lv v : lvt) {
                // this rides along too, for Here.self(): not in a constructor, where it may not be made yet
                if (v.from() <= here && here < v.to()
                        && !(v.slot() == 0 && !shape.isStatic() && (shape.isCtor() && !made || !v.name().equals("this")))) {
                    out.add(v);
                }
            }
            out.sort(java.util.Comparator.comparingInt(Lv::slot));
            return out;
        }

        /** {@code site} again, knowing which locals ride along here: each spot has its own. */
        private int siteHere(int site, List<Lv> locals, boolean atReturn) {
            if (locals.isEmpty() && !HookDispatch.site(site).wantsLocals()) {
                return site;
            }
            HookDispatch.Site s = HookDispatch.site(site);
            String noSet = atReturn ? "at a return, the locals are about to vanish"
                    : !s.setsLocals() ? "RGCT didn't see a hook here set locals: call setLocal in the hook itself, or in a method of its own class"
                    : null;
            return HookDispatch.registerSite(new HookDispatch.Site(s.hookIds(), s.argKinds(), s.returnKind(), s.head(),
                    s.methodLabel(), true, s.setsLocals(), locals(locals, noSet)));
        }

        private HookContext.Locals locals(List<Lv> locals, String noSet) {
            int params = (int) locals.stream().filter(v -> v.slot() < shape.firstLocalSlot()).count();
            return new HookContext.Locals(locals.stream().map(Lv::name).toArray(String[]::new),
                    locals.stream().map(Lv::desc).toArray(String[]::new), params, noSet);
        }

        /** Locals back from {@code array} (from {@code from} on) into their slots: the method body's own only. */
        private void writeBack(CodeBuilder b, int array, int from, List<Lv> locals) {
            for (int i = 0; i < locals.size(); i++) {
                Lv v = locals.get(i);
                if (v.slot() < shape.firstLocalSlot()) {
                    continue;
                }
                ClassDesc type = ClassDesc.ofDescriptor(v.desc());
                b.aload(array);
                b.loadConstant(from + i);
                b.aaload();
                unboxOrCast(b, type);
                b.storeLocal(TypeKind.from(type), v.slot());
            }
        }

        /** The call's values (its receiver first) and its result, as a {@link Wraps.Direct} sees them. */
        private static MethodTypeDesc valuesOf(InvokeInstruction ii) {
            return ii.opcode() == java.lang.classfile.Opcode.INVOKESTATIC ? ii.typeSymbol()
                    : ii.typeSymbol().insertParameterTypes(0, ii.owner().asSymbol());
        }

        /** Whether {@code d} takes this call's values, then some of the method's arguments, kind for kind, and gives its result. */
        private boolean fits(InvokeInstruction ii, Wraps.Direct d) {
            if (ii.name().stringValue().startsWith("<") || d.onSelf() && (shape.isStatic() || !selfNow())) {
                return false;
            }
            MethodTypeDesc call = valuesOf(ii);
            MethodTypeDesc h = MethodTypeDesc.ofDescriptor(d.desc());
            int extra = h.parameterCount() - call.parameterCount();
            if (extra < 0 || extra > shape.params().size()
                    || TypeKind.from(h.returnType()) != TypeKind.from(call.returnType())) {
                return false;
            }
            for (int i = 0; i < h.parameterCount(); i++) {
                ClassDesc want = i < call.parameterCount() ? call.parameterType(i) : shape.params().get(i - call.parameterCount());
                if (TypeKind.from(want) != TypeKind.from(h.parameterType(i))) {
                    return false;
                }
            }
            return true;
        }

        /**
         * The call replaced by {@code d}, compiled in (since 1.41): the values the call takes are on the
         * stack; with the object below them for a call on it (put there through locals), and the
         * method's arguments after them, as Mixin's {@code @Redirect} has them.
         */
        private void direct(CodeBuilder b, InvokeInstruction ii, Wraps.Direct d) {
            MethodTypeDesc call = valuesOf(ii);
            MethodTypeDesc h = MethodTypeDesc.ofDescriptor(d.desc());
            int n = call.parameterCount();
            boolean casts = false;
            for (int i = 0; i < n; i++) {
                casts |= TypeKind.from(call.parameterType(i)) == TypeKind.REFERENCE && !call.parameterType(i).equals(h.parameterType(i));
            }
            if (d.onSelf() || casts) {
                int[] slots = new int[n];
                for (int i = n - 1; i >= 0; i--) {
                    TypeKind k = TypeKind.from(call.parameterType(i));
                    slots[i] = b.allocateLocal(k);
                    b.storeLocal(k, slots[i]);
                }
                if (d.onSelf()) {
                    b.aload(0);
                }
                for (int i = 0; i < n; i++) {
                    TypeKind k = TypeKind.from(call.parameterType(i));
                    b.loadLocal(k, slots[i]);
                    if (k == TypeKind.REFERENCE && !call.parameterType(i).equals(h.parameterType(i))) {
                        b.checkcast(h.parameterType(i));
                    }
                }
            }
            for (int i = n; i < h.parameterCount(); i++) {
                ClassDesc p = shape.params().get(i - n);
                TypeKind k = TypeKind.from(p);
                b.loadLocal(k, shape.slots()[i - n]);
                if (k == TypeKind.REFERENCE && !p.equals(h.parameterType(i))) {
                    b.checkcast(h.parameterType(i));
                }
            }
            ClassDesc owner = ClassDesc.ofInternalName(d.owner());
            boolean iface = isInterface(d.owner(), supers.loader(), d.onSelf());
            if (d.onSelf()) {
                if (iface) {
                    b.invokeinterface(owner, d.name(), h);
                } else {
                    b.invokevirtual(owner, d.name(), h);
                }
            } else {
                b.invokestatic(owner, d.name(), h, iface);
            }
            if (TypeKind.from(call.returnType()) == TypeKind.REFERENCE && !call.returnType().equals(h.returnType())) {
                b.checkcast(call.returnType());
            }
        }

        private void emitInterceptHead(CodeBuilder b) {
            emitIntercept(b, headSite, selfAvailableAtHead());
        }

        /**
         * An intercept site with head rules (arguments, cancel): at the head, or right before a
         * call. A cancel returns from there; whatever is on the stack then stays behind, which the
         * JVM allows.
         */
        private void emitIntercept(CodeBuilder b, int site, boolean passSelf) {
            List<ClassDesc> params = shape.params();
            List<Lv> locals = inScope(site);
            boolean sets = HookDispatch.site(site).setsLocals() && !locals.isEmpty();
            site = siteHere(site, locals, false);
            int argsSlot = b.allocateLocal(TypeKind.REFERENCE);
            packArgs(b, locals);
            b.astore(argsSlot);

            siteId(b, site);
            loadSelf(b, passSelf);
            b.aload(argsSlot);
            callSite(b, "interceptHead", site);
            // stack: result (PROCEED, or the value to return because the method was cancelled)
            if (shape.isCtor()) {
                b.pop();                        // a constructor can't be cancelled: cancel() threw already
            } else {
                emitCancelled(b);
            }

            // Write the (possibly changed) arguments back into their locals.
            for (int i = 0; i < params.size(); i++) {
                b.aload(argsSlot);
                b.loadConstant(i);
                b.aaload();
                unboxOrCast(b, params.get(i));
                b.storeLocal(TypeKind.from(params.get(i)), shape.slots()[i]);
            }
            if (sets) {
                writeBack(b, argsSlot, params.size(), locals);
            }
        }

        /** With the head's result on the stack: return it now if the method was cancelled, else go on. */
        private void emitCancelled(CodeBuilder b) {
            b.dup();
            b.getstatic(DISPATCH, "PROCEED", ConstantDescs.CD_Object);
            Label proceed = b.newLabel();
            b.if_acmpeq(proceed);
            if (shape.returnsVoid()) {
                b.pop();
                b.return_();
            } else {
                unboxOrCast(b, shape.returnType());
                b.return_(TypeKind.from(shape.returnType()));
            }
            b.labelBinding(proceed);
            b.pop();
        }

        private void emitInterceptReturn(CodeBuilder b) {
            List<Lv> locals = inScope(returnSite);
            int returnSite = siteHere(this.returnSite, locals, true);
            if (shape.returnsVoid()) {
                siteId(b, returnSite);
                loadSelf(b, !shape.isStatic());
                packArgs(b, locals);
                b.aconst_null();
                callSite(b, "interceptReturn", returnSite);
                b.pop();
                return;
            }
            TypeKind kind = TypeKind.from(shape.returnType());
            if (returnTemp < 0) {
                returnTemp = b.allocateLocal(kind);
            }
            b.storeLocal(kind, returnTemp);
            siteId(b, returnSite);
            loadSelf(b, !shape.isStatic());
            packArgs(b, locals);
            b.loadLocal(kind, returnTemp);
            box(b, kind);
            callSite(b, "interceptReturn", returnSite);
            unboxOrCast(b, shape.returnType());
            // the original return instruction follows
        }
    }

    // --- boxing helpers --------------------------------------------------------------------------

    private static ClassDesc boxType(TypeKind kind) {
        return switch (kind) {
            case BOOLEAN -> ConstantDescs.CD_Boolean;
            case BYTE -> ConstantDescs.CD_Byte;
            case CHAR -> ConstantDescs.CD_Character;
            case SHORT -> ConstantDescs.CD_Short;
            case INT -> ConstantDescs.CD_Integer;
            case LONG -> ConstantDescs.CD_Long;
            case FLOAT -> ConstantDescs.CD_Float;
            case DOUBLE -> ConstantDescs.CD_Double;
            default -> null;
        };
    }

    private static ClassDesc primitiveType(TypeKind kind) {
        return switch (kind) {
            case BOOLEAN -> ConstantDescs.CD_boolean;
            case BYTE -> ConstantDescs.CD_byte;
            case CHAR -> ConstantDescs.CD_char;
            case SHORT -> ConstantDescs.CD_short;
            case INT -> ConstantDescs.CD_int;
            case LONG -> ConstantDescs.CD_long;
            case FLOAT -> ConstantDescs.CD_float;
            case DOUBLE -> ConstantDescs.CD_double;
            default -> throw new IllegalArgumentException(kind.toString());
        };
    }

    private static String unboxMethod(TypeKind kind) {
        return switch (kind) {
            case BOOLEAN -> "booleanValue";
            case BYTE -> "byteValue";
            case CHAR -> "charValue";
            case SHORT -> "shortValue";
            case INT -> "intValue";
            case LONG -> "longValue";
            case FLOAT -> "floatValue";
            case DOUBLE -> "doubleValue";
            default -> throw new IllegalArgumentException(kind.toString());
        };
    }

    /** Primitive on the stack -> its box. References are left alone. */
    private static void box(CodeBuilder b, TypeKind kind) {
        ClassDesc box = boxType(kind);
        if (box != null) {
            b.invokestatic(box, "valueOf", MethodTypeDesc.of(box, primitiveType(kind)));
        }
    }

    /** Object on the stack -> the given type (unboxing primitives, checkcasting references). */
    private static void unboxOrCast(CodeBuilder b, ClassDesc type) {
        TypeKind kind = TypeKind.from(type);
        ClassDesc box = boxType(kind);
        if (box != null) {
            b.checkcast(box);
            b.invokevirtual(box, unboxMethod(kind), MethodTypeDesc.of(primitiveType(kind)));
        } else if (!type.equals(ConstantDescs.CD_Object)) {
            b.checkcast(type);
        }
    }
}
