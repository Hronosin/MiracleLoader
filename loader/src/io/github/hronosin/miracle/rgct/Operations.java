package io.github.hronosin.miracle.rgct;

import java.lang.classfile.Opcode;

/**
 * The operations RGCT names ({@link Rgct#operation}) as methods: what a wrapped operation's
 * {@code original} runs. Public for the patched classes' sake; not an API.
 */
public final class Operations {
    private Operations() {
    }

    /** The operator of an instruction on numbers, as {@link Rgct#operation} names it; null for any other. */
    static String operator(Opcode opcode) {
        return switch (opcode) {
            case IADD, LADD, FADD, DADD -> "+";
            case ISUB, LSUB, FSUB, DSUB -> "-";
            case IMUL, LMUL, FMUL, DMUL -> "*";
            case IDIV, LDIV, FDIV, DDIV -> "/";
            case IREM, LREM, FREM, DREM -> "%";
            case ISHL, LSHL -> "<<";
            case ISHR, LSHR -> ">>";
            case IUSHR, LUSHR -> ">>>";
            case IAND, LAND -> "&";
            case IOR, LOR -> "|";
            case IXOR, LXOR -> "^";
            case INEG, LNEG, FNEG, DNEG -> "-";
            default -> null;
        };
    }

    /** The method for an operator on that many numbers: the ones below, by their types. */
    static String method(String operator, int numbers) {
        if (numbers == 1) {
            return "negate";
        }
        return switch (operator) {
            case "+" -> "add";
            case "-" -> "subtract";
            case "*" -> "multiply";
            case "/" -> "divide";
            case "%" -> "remainder";
            case "<<" -> "shiftLeft";
            case ">>" -> "shiftRight";
            case ">>>" -> "shiftRightUnsigned";
            case "&" -> "and";
            case "|" -> "or";
            default -> "xor";
        };
    }

    public static int add(int a, int b) {
        return a + b;
    }

    public static long add(long a, long b) {
        return a + b;
    }

    public static float add(float a, float b) {
        return a + b;
    }

    public static double add(double a, double b) {
        return a + b;
    }

    public static int subtract(int a, int b) {
        return a - b;
    }

    public static long subtract(long a, long b) {
        return a - b;
    }

    public static float subtract(float a, float b) {
        return a - b;
    }

    public static double subtract(double a, double b) {
        return a - b;
    }

    public static int multiply(int a, int b) {
        return a * b;
    }

    public static long multiply(long a, long b) {
        return a * b;
    }

    public static float multiply(float a, float b) {
        return a * b;
    }

    public static double multiply(double a, double b) {
        return a * b;
    }

    public static int divide(int a, int b) {
        return a / b;
    }

    public static long divide(long a, long b) {
        return a / b;
    }

    public static float divide(float a, float b) {
        return a / b;
    }

    public static double divide(double a, double b) {
        return a / b;
    }

    public static int remainder(int a, int b) {
        return a % b;
    }

    public static long remainder(long a, long b) {
        return a % b;
    }

    public static float remainder(float a, float b) {
        return a % b;
    }

    public static double remainder(double a, double b) {
        return a % b;
    }

    public static int shiftLeft(int a, int b) {
        return a << b;
    }

    public static long shiftLeft(long a, int b) {
        return a << b;
    }

    public static int shiftRight(int a, int b) {
        return a >> b;
    }

    public static long shiftRight(long a, int b) {
        return a >> b;
    }

    public static int shiftRightUnsigned(int a, int b) {
        return a >>> b;
    }

    public static long shiftRightUnsigned(long a, int b) {
        return a >>> b;
    }

    public static int and(int a, int b) {
        return a & b;
    }

    public static long and(long a, long b) {
        return a & b;
    }

    public static int or(int a, int b) {
        return a | b;
    }

    public static long or(long a, long b) {
        return a | b;
    }

    public static int xor(int a, int b) {
        return a ^ b;
    }

    public static long xor(long a, long b) {
        return a ^ b;
    }

    public static int negate(int a) {
        return -a;
    }

    public static long negate(long a) {
        return -a;
    }

    public static float negate(float a) {
        return -a;
    }

    public static double negate(double a) {
        return -a;
    }
}
