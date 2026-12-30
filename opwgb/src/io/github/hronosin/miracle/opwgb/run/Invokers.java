package io.github.hronosin.miracle.opwgb.run;

import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.TypeKind;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.invoke.MethodType;

/**
 * Writes a {@link Handler.Invoker} for one handler (since 1.50): {@code invoke(Object[] v)} casts or unboxes each
 * value to the handler's parameter, calls it ({@code invokestatic}, {@code invokevirtual}, or {@code invokeinterface}
 * for a graft's default method), and boxes what it returns ({@code null} for {@code void}). Unboxing widens as a
 * method handle's {@code asType} does: a {@code Short} is an {@code int} too ({@link #asInt} and the rest).
 */
final class Invokers {

    private static final ClassDesc OBJECT = ConstantDescs.CD_Object;
    private static final ClassDesc INVOKERS = ClassDesc.of(Invokers.class.getName());
    private static final ClassDesc INVOKER = ClassDesc.of(Handler.Invoker.class.getName());

    private Invokers() {
    }

    static byte[] make(Class<?> owner, String name, MethodType type, boolean self) {
        ClassDesc ownerDesc = owner.describeConstable().orElseThrow();
        ClassDesc me = ClassDesc.of(Invokers.class.getPackageName() + ".HandlerInvoker");
        return ClassFile.of().build(me, cb -> {
            cb.withFlags(ClassFile.ACC_FINAL | ClassFile.ACC_SUPER);
            cb.withInterfaceSymbols(INVOKER);
            cb.withMethodBody(ConstantDescs.INIT_NAME, ConstantDescs.MTD_void, ClassFile.ACC_PUBLIC, b -> b
                    .aload(0).invokespecial(OBJECT, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void).return_());
            cb.withMethodBody("invoke", MethodTypeDesc.of(OBJECT, OBJECT.arrayType()), ClassFile.ACC_PUBLIC, b -> {
                int i = 0;
                if (self) {
                    b.aload(1).loadConstant(i++).aaload().checkcast(ownerDesc);
                }
                for (Class<?> p : type.parameterArray()) {
                    b.aload(1).loadConstant(i++).aaload();
                    value(b, p);
                }
                MethodTypeDesc desc = type.describeConstable().orElseThrow();
                if (!self) {
                    b.invokestatic(ownerDesc, name, desc, owner.isInterface());
                } else if (owner.isInterface()) {
                    b.invokeinterface(ownerDesc, name, desc);
                } else {
                    b.invokevirtual(ownerDesc, name, desc);
                }
                Class<?> r = type.returnType();
                if (r == void.class) {
                    b.aconst_null();
                } else if (r.isPrimitive()) {
                    ClassDesc box = box(r);
                    b.invokestatic(box, "valueOf", MethodTypeDesc.of(box, r.describeConstable().orElseThrow()));
                }
                b.areturn();
            });
        });
    }

    /** The Object on the stack, made the parameter's type. */
    private static void value(CodeBuilder b, Class<?> p) {
        if (!p.isPrimitive()) {
            if (p != Object.class) {
                b.checkcast(p.describeConstable().orElseThrow());
            }
            return;
        }
        String as = "as" + Character.toUpperCase(p.getName().charAt(0)) + p.getName().substring(1);
        b.invokestatic(INVOKERS, as, MethodTypeDesc.of(TypeKind.from(p).upperBound(), OBJECT));
    }

    private static ClassDesc box(Class<?> r) {
        return MethodType.methodType(r).wrap().returnType().describeConstable().orElseThrow();
    }

    // unboxing as MethodHandle.asType does it: the box's own type, or one that widens to it

    public static boolean asBoolean(Object o) {
        return (Boolean) o;
    }

    public static char asChar(Object o) {
        return (Character) o;
    }

    public static byte asByte(Object o) {
        return (Byte) o;
    }

    public static short asShort(Object o) {
        return o instanceof Byte b ? b : (Short) o;
    }

    public static int asInt(Object o) {
        return o instanceof Integer i ? i : o instanceof Character c ? c : o instanceof Byte b ? b : (Short) o;
    }

    public static long asLong(Object o) {
        return o instanceof Long l ? l : asInt(o);
    }

    public static float asFloat(Object o) {
        return o instanceof Float f ? f : o instanceof Long l ? l : asInt(o);
    }

    public static double asDouble(Object o) {
        return o instanceof Double d ? d : o instanceof Float f ? f : o instanceof Long l ? l : asInt(o);
    }
}
