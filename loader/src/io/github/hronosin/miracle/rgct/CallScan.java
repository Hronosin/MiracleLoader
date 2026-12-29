package io.github.hronosin.miracle.rgct;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.invoke.MethodHandleInfo;
import java.lang.invoke.SerializedLambda;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Works out which call a {@link Redirect} shape names: a method reference ({@code Foo::bar}, or
 * {@code Foo::new} for a {@code new}) says it directly; a lambda ({@code f -> f.bar()}) is read, and
 * must make exactly one call. Done once, at
 * registration. A baked mod's method references already carry the version's own names, so this
 * finds the call as the game's bytecode spells it.
 */
final class CallScan {

    /** A method call as the bytecode names it. {@code kind} is a {@link MethodHandleInfo} REF_ kind. */
    record Member(int kind, String owner, String name, String desc, int encore) {

        Member(int kind, String owner, String name, String desc) {
            this(kind, owner, name, desc, -1);
        }

        /** The same call, only its {@code n}th time in the method ({@link Rgct.Call#encore}); -1: every time. */
        Member withEncore(int n) {
            return new Member(kind, owner, name, desc, n);
        }

        /** Named by strings ({@link Rgct#call}): any call but a super one, static or not as the site says. */
        static final int NAMED = 100;
        /** Named by strings ({@link Rgct#superCall}): an invokespecial that isn't a constructor. */
        static final int SUPER = 101;

        boolean isStatic() {
            return kind == MethodHandleInfo.REF_invokeStatic;
        }

        boolean isNamed() {
            return kind == NAMED || kind == SUPER;
        }

        /** Static at this site: a named call can only tell from the instruction. */
        boolean isStaticAt(InvokeInstruction ii) {
            return isNamed() ? ii.opcode() == Opcode.INVOKESTATIC : isStatic();
        }

        /**
         * The same call, however it was named (a method reference, a lambda, strings), at a time
         * both include: every time, or the same encore.
         */
        boolean sameCall(Member o) {
            return owner.equals(o.owner) && name.equals(o.name) && desc.equals(o.desc)
                    && isNew() == o.isNew() && (kind == SUPER) == (o.kind == SUPER)
                    && (encore < 0 || o.encore < 0 || encore == o.encore);
        }

        /** A {@code new}: the constructor of {@code owner}. */
        boolean isNew() {
            return kind == MethodHandleInfo.REF_newInvokeSpecial;
        }

        boolean matches(InvokeInstruction ii) {
            return matches(ii, null);
        }

        /**
         * The call, as the bytecode spells it. javac spells a method reference with the class that
         * declares the method ({@code ServerLevel::getBlockRandomPos} is {@code Level.getBlockRandomPos}),
         * while a call site spells it with the type it's called on: with {@code supers}, a site
         * naming a subclass, a subinterface or an implementing class matches too. It calls the same method.
         */
        boolean matches(InvokeInstruction ii, Supers supers) {
            if (isLambda()) {               // the pseudo-call's type is the object made's, which strings don't say
                return ii.name().equalsString(name) && ii.owner().asInternalName().equals(owner);
            }
            if (isInstanceOf() || isAllocate() || isDelegate()) {    // a test of that very class, as Mixin's class constant; a new's NEW; this(...)
                return ii.name().equalsString(name) && ii.type().equalsString(desc) && ii.owner().asInternalName().equals(owner);
            }
            if (isCompare()) {              // the operator as named, or the one the code jumps on: its inverse
                String site = ii.name().stringValue();
                if (!site.startsWith(Rgct.COMPARE) || !ii.type().equalsString(desc)) {
                    return false;
                }
                String op = site.substring(Rgct.COMPARE.length(), site.indexOf(':'));
                String form = site.substring(site.indexOf(':'));
                return name.equals(Rgct.COMPARE + op + form) || name.equals(Rgct.COMPARE + Rgct.inverse(op) + form);
            }
            if (!ii.name().equalsString(name) || !ii.type().equalsString(desc)) {
                return false;
            }
            if (isNamed()) {
                // javac spells private calls (since Java 11, nestmates) invokevirtual/invokeinterface,
                // and only super calls invokespecial: the opcode tells them apart.
                boolean special = ii.opcode() == Opcode.INVOKESPECIAL;
                if (special != (kind == SUPER)) {
                    return false;
                }
                String site = ii.owner().asInternalName();
                return (site.equals(owner) || supers != null && supers.isSubtype(site, owner))
                        && (supers == null || isField() || isElement() || isConstant() || isStore() || isLoad() || isCompare() || isOperation() || supers.has(owner, name, desc));   // strings name a real method, or nothing
            }
            Opcode want = switch (kind) {
                case MethodHandleInfo.REF_invokeStatic -> Opcode.INVOKESTATIC;
                case MethodHandleInfo.REF_invokeInterface -> Opcode.INVOKEINTERFACE;
                case MethodHandleInfo.REF_newInvokeSpecial -> Opcode.INVOKESPECIAL;
                default -> Opcode.INVOKEVIRTUAL;
            };
            String site = ii.owner().asInternalName();
            if (site.equals(owner)) {
                return ii.opcode() == want;
            }
            if (supers == null || isNew()) {
                return false;
            }
            boolean opcode = ii.opcode() == want
                    || want == Opcode.INVOKEINTERFACE && ii.opcode() == Opcode.INVOKEVIRTUAL;   // a default method, called on a class
            return opcode && supers.isSubtype(site, owner);
        }

        /** A field read or write ({@link Rgct#harvest}, {@link Rgct#sow}): a pseudo-method {@code <field>name}. */
        boolean isField() {
            return name.startsWith(Rgct.FIELD);
        }

        /** An element read from an array field ({@link Rgct.Call#element}): a pseudo-method {@code <element>name}. */
        boolean isElement() {
            return name.startsWith(Rgct.ELEMENT);
        }

        /** An operation on two numbers ({@link Rgct#operation}): a pseudo-method {@code <operation>op (TT)T}. */
        boolean isOperation() {
            return name.startsWith(Rgct.OPERATION);
        }

        /** A comparison the code jumps on ({@link Rgct#compare}): a pseudo-method {@code <compare>op:form (TT)Z}. */
        boolean isCompare() {
            return name.startsWith(Rgct.COMPARE);
        }

        /** A comparison's operator, as named. */
        String operator() {
            return name.substring(Rgct.COMPARE.length(), name.indexOf(':'));
        }

        /** A store to a local ({@link Rgct#store}): a pseudo-method {@code <store>name (T)V}. */
        boolean isStore() {
            return name.startsWith(Rgct.STORE);
        }

        /** A load of a local ({@link Rgct#load}): a pseudo-method {@code <load>name ()T}. */
        boolean isLoad() {
            return name.startsWith(Rgct.LOAD);
        }

        /** A lambda made ({@link Rgct#lambda}): a pseudo-method {@code <lambda>name desc}, the object made through it. */
        boolean isLambda() {
            return name.startsWith(Rgct.LAMBDA);
        }

        /** A constant the code loads ({@link Rgct#constant}): a pseudo-method {@code <constant>T:value}. */
        boolean isConstant() {
            return name.startsWith(Rgct.CONSTANT);
        }

        /** An {@code instanceof} of {@code owner} ({@link Rgct#instanceOf}): a pseudo-method {@code <instanceof> (Object)Z}. */
        boolean isInstanceOf() {
            return name.equals(Rgct.INSTANCEOF);
        }

        /** A new's {@code NEW} instruction ({@link Rgct#allocate}): a pseudo-method {@code <allocate>}, the constructor's descriptor. */
        boolean isAllocate() {
            return name.equals(Rgct.ALLOCATE);
        }

        /** A constructor's own this(...) or super(...) ({@link Rgct#constructorCall}): a pseudo-method {@code <delegate>}, the constructor's descriptor. */
        boolean isDelegate() {
            return name.equals(Rgct.DELEGATE);
        }

        /** What the report and the lock call it; {@code #n} for one encore. */
        String label() {
            return what() + (encore >= 0 ? " #" + encore : "");
        }

        private String what() {
            if (isCompare()) {
                String form = name.substring(name.indexOf(':') + 1);
                return "comparison " + operator() + (form.equals("0") ? " 0" : form.equals("null") ? " null" : form.equals("2a") ? " of objects" : " of ints");
            }
            if (isOperation()) {
                return (desc.indexOf(')') == 2 ? "negation " : "operation ") + name.substring(Rgct.OPERATION.length()) + switch (desc.charAt(1)) {
                    case 'J' -> " of longs";
                    case 'F' -> " of floats";
                    case 'D' -> " of doubles";
                    default -> " of ints";
                };
            }
            if (isStore()) {
                return "store to " + name.substring(Rgct.STORE.length());
            }
            if (isLoad()) {
                return "load of " + name.substring(Rgct.LOAD.length());
            }
            if (isLambda()) {
                String rest = name.substring(Rgct.LAMBDA.length());
                return "lambda " + owner.replace('/', '.') + "::" + rest.substring(0, rest.indexOf('('));
            }
            if (isInstanceOf()) {
                return "instanceof " + owner.replace('/', '.');
            }
            if (isDelegate()) {
                return "this(...) or super(...) of " + owner.replace('/', '.') + desc.substring(0, desc.indexOf(')') + 1);
            }
            if (isAllocate()) {
                return "allocate " + owner.replace('/', '.') + desc.substring(0, desc.indexOf(')') + 1);
            }
            if (isConstant()) {
                String rest = name.substring(Rgct.CONSTANT.length());
                return "constant " + rest.substring(rest.indexOf(':') + 1) + ":" + rest.substring(0, rest.indexOf(':'));
            }
            if (isField()) {
                boolean write = desc.endsWith(")V");
                String type = write ? desc.substring(1, desc.length() - 2) : desc.substring(2);
                return (write ? "sow " : "harvest ") + owner.replace('/', '.') + "." + name.substring(Rgct.FIELD.length())
                        + ":" + type;
            }
            if (isElement()) {
                return "harvest " + owner.replace('/', '.') + "." + name.substring(Rgct.ELEMENT.length()) + "[]:"
                        + desc.substring(desc.indexOf(')') + 1);
            }
            if (kind == SUPER) {
                return "super " + owner.replace('/', '.') + "." + name + desc;
            }
            return isNew() ? "new " + owner.replace('/', '.') + desc.substring(0, desc.indexOf(')') + 1)
                    : owner.replace('/', '.') + "." + name + desc;
        }
    }

    private CallScan() {
    }

    /** The lambda behind a serializable shape, or null: the way back for one that wasn't relinked. */
    static SerializedLambda lambda(Object fn) {
        try {
            Method writeReplace = fn.getClass().getDeclaredMethod("writeReplace");
            writeReplace.setAccessible(true);
            return writeReplace.invoke(fn) instanceof SerializedLambda l ? l : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** The call {@code fn} names. Throws, with a message for the mod author, if it can't tell. */
    static Member call(Object fn) {
        if (fn instanceof Rgct.Call c && c.shape != null) {
            return call(c.shape).withEncore(c.encore);
        }
        if (fn instanceof Rgct.Call c && c.name != null && c.name.equals("<new>")) {      // Rgct.construct
            return new Member(MethodHandleInfo.REF_newInvokeSpecial, c.owner.replace('.', '/'), "<init>", c.descriptor, c.encore);
        }
        if (fn instanceof Rgct.Call c) {
            return new Member(c.isSuper ? Member.SUPER : Member.NAMED, c.owner.replace('.', '/'), c.name, c.descriptor, c.encore);
        }
        if (fn instanceof Shapes.Named n) {
            if (n.captured.length != 0) {
                throw new IllegalArgumentException("the call to redirect can't capture anything: write it as Foo::bar");
            }
            Member m = n.member();
            if (m.name().startsWith("lambda$")) {
                m = onlyCallIn(n.loader, m);
            }
            return checked(m);
        }
        SerializedLambda l = lambda(fn);
        if (l == null) {
            throw new IllegalArgumentException("the call to redirect must be written as a method reference "
                    + "(Foo::bar) or a lambda making that one call");
        }
        if (l.getCapturedArgCount() != 0) {
            throw new IllegalArgumentException("the call to redirect can't capture anything: write it as Foo::bar");
        }
        Member m = new Member(l.getImplMethodKind(), l.getImplClass(), l.getImplMethodName(), l.getImplMethodSignature());
        if (m.owner().equals(l.getCapturingClass()) && m.name().startsWith("lambda$")) {
            m = onlyCallIn(fn.getClass().getClassLoader(), m);
        }
        return checked(m);
    }

    private static Member checked(Member m) {
        switch (m.kind()) {
            case MethodHandleInfo.REF_invokeStatic, MethodHandleInfo.REF_invokeVirtual,
                 MethodHandleInfo.REF_invokeInterface -> {
            }
            case MethodHandleInfo.REF_newInvokeSpecial -> {
            }
            default -> throw new IllegalArgumentException(m.label() + " is a private or super call, which a method"
                    + " reference can't name: name it with Rgct.call(...) or Rgct.superCall(...)");
        }
        return m;
    }

    /** {@code f -> f.bar()}: the one call inside the lambda's body. */
    private static Member onlyCallIn(ClassLoader loader, Member lambdaBody) {
        byte[] bytes;
        try (InputStream in = loader == null ? null : loader.getResourceAsStream(lambdaBody.owner() + ".class")) {
            if (in == null) {
                throw new IllegalArgumentException("can't read " + lambdaBody.owner() + " to find the call to redirect");
            }
            bytes = in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("can't read " + lambdaBody.owner() + ": " + e.getMessage());
        }
        ClassModel cm = ClassFile.of().parse(bytes);
        for (MethodModel mm : cm.methods()) {
            if (!mm.methodName().equalsString(lambdaBody.name()) || !mm.methodType().equalsString(lambdaBody.desc())) {
                continue;
            }
            List<InvokeInstruction> calls = new ArrayList<>();
            for (CodeElement e : mm.code().orElseThrow()) {
                if (e instanceof InvokeInstruction ii) {
                    calls.add(ii);
                }
            }
            if (calls.size() != 1) {
                throw new IllegalArgumentException("the lambda naming the call to redirect makes " + calls.size()
                        + " calls; it must make exactly one (or write it as Foo::bar)");
            }
            InvokeInstruction ii = calls.getFirst();
            int kind = switch (ii.opcode()) {
                case INVOKESTATIC -> MethodHandleInfo.REF_invokeStatic;
                case INVOKEINTERFACE -> MethodHandleInfo.REF_invokeInterface;
                case INVOKEVIRTUAL -> MethodHandleInfo.REF_invokeVirtual;
                default -> ii.name().equalsString("<init>") ? MethodHandleInfo.REF_newInvokeSpecial
                        : MethodHandleInfo.REF_invokeSpecial;
            };
            return new Member(kind, ii.owner().asInternalName(), ii.name().stringValue(), ii.type().stringValue());
        }
        throw new IllegalArgumentException("can't find " + lambdaBody.name() + " in " + lambdaBody.owner());
    }
}
