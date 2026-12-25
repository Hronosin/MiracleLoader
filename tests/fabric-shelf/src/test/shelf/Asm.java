package test.shelf;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.lang.invoke.MethodHandles;

/** A class written with ASM and defined on the spot, as Sodium makes its own: Fabric's loader gives a mod ASM. */
final class Asm {

    private Asm() {
    }

    static String made() {
        try {
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
            cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, "test/shelf/Written", null, "java/lang/Object",
                    new String[]{"java/util/function/Supplier"});
            MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
            init.visitCode();
            init.visitVarInsn(Opcodes.ALOAD, 0);
            init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
            init.visitInsn(Opcodes.RETURN);
            init.visitMaxs(0, 0);
            init.visitEnd();
            MethodVisitor get = cw.visitMethod(Opcodes.ACC_PUBLIC, "get", "()Ljava/lang/Object;", null, null);
            get.visitCode();
            get.visitLdcInsn("written");
            get.visitInsn(Opcodes.ARETURN);
            get.visitMaxs(0, 0);
            get.visitEnd();
            cw.visitEnd();
            Class<?> c = MethodHandles.lookup().defineClass(cw.toByteArray());
            return ((java.util.function.Supplier<?>) c.getConstructor().newInstance()).get() + " by " + c.getSimpleName();
        } catch (ReflectiveOperationException e) {
            return "failed: " + e;
        }
    }
}
