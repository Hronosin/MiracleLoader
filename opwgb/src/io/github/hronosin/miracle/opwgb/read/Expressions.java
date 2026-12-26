package io.github.hronosin.miracle.opwgb.read;


import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.CodeElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.ArrayLoadInstruction;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.LocalVariable;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.OperatorInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.classfile.instruction.StackInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.classfile.Label;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * MixinExtras' expressions ({@code @Expression("this.width / 2 - 100")} with its
 * {@code @Definition}s), matched against the target method's code once, when translating, so
 * what's left is a point RGCT names: a call, a field, a constant, a {@code new}, a store to a local,
 * a lambda made. A subset of the language: what mods are seen to write.
 *
 * <p>The method's code is read back into trees of values (a stack, instruction by instruction, as
 * a decompiler starts); each tree, and each statement (a store, a put, a comparison, a return),
 * is matched against the expression. What matches gives its "last" instruction, as MixinExtras
 * has it, or the {@code @(...)} parts' instead.
 */
public final class Expressions {

    private Expressions() {
    }

    // --- the language: what's parsed -----------------------------------------------------------------

    sealed interface Ex permits Wild, Lit, This, Id, Member, CallEx, MRef, Bin, Unary, Assign, NewEx, Index, Target {
    }

    record Wild() implements Ex {
    }

    record Lit(Object value) implements Ex {
    }

    record This() implements Ex {
    }

    record Id(String name) implements Ex {
    }

    record Member(Ex target, String name) implements Ex {
    }

    record CallEx(Ex target, String name, List<Ex> args) implements Ex {
    }

    record MRef(Ex target, String name) implements Ex {
    }

    record Bin(String op, Ex left, Ex right) implements Ex {
    }

    record Unary(String op, Ex x) implements Ex {
    }

    record Assign(Ex to, Ex value) implements Ex {
    }

    record NewEx(String type, List<Ex> args) implements Ex {
    }

    record Index(Ex array, Ex index) implements Ex {
    }

    record Target(Ex inner) implements Ex {
    }

    /** Parses an expression; throws {@link IllegalArgumentException} saying where it's not understood. */
    static Ex parse(String text) {
        Parser p = new Parser(text);
        Ex e = p.expr();
        p.skip();
        if (p.i < text.length()) {
            throw new IllegalArgumentException("not understood from '" + text.substring(p.i) + "'");
        }
        return e;
    }

    private static final class Parser {
        final String s;
        int i;

        Parser(String s) {
            this.s = s;
        }

        void skip() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
        }

        boolean eat(String t) {
            skip();
            if (s.startsWith(t, i)) {
                // an operator isn't the start of a longer one ("<" of "<<", "=" of "==")
                int end = i + t.length();
                if (end < s.length() && "=<>&|".indexOf(t.charAt(t.length() - 1)) >= 0 && t.length() == 1
                        && "=<>".indexOf(s.charAt(end)) >= 0 && !(t.equals("=") && s.charAt(end) != '=')) {
                    return false;
                }
                i = end;
                return true;
            }
            return false;
        }

        Ex expr() {
            Ex left = comparison();
            skip();
            if (i < s.length() && s.charAt(i) == '=' && (i + 1 >= s.length() || s.charAt(i + 1) != '=')) {
                i++;
                return new Assign(left, expr());
            }
            return left;
        }

        Ex comparison() {
            Ex left = bitOr();
            for (String op : List.of("==", "!=", "<=", ">=", "<", ">")) {
                skip();
                if (s.startsWith(op, i) && !(op.length() == 1 && i + 1 < s.length() && "<>=".indexOf(s.charAt(i + 1)) >= 0)) {
                    i += op.length();
                    return new Bin(op, left, bitOr());
                }
            }
            return left;
        }

        Ex bitOr() {
            Ex e = bitXor();
            while (peekOp("|")) {
                i++;
                e = new Bin("|", e, bitXor());
            }
            return e;
        }

        Ex bitXor() {
            Ex e = bitAnd();
            while (peekOp("^")) {
                i++;
                e = new Bin("^", e, bitAnd());
            }
            return e;
        }

        Ex bitAnd() {
            Ex e = shift();
            while (peekOp("&")) {
                i++;
                e = new Bin("&", e, shift());
            }
            return e;
        }

        boolean peekOp(String op) {
            skip();
            return s.startsWith(op, i) && (i + 1 >= s.length() || s.charAt(i + 1) != op.charAt(0) && s.charAt(i + 1) != '=');
        }

        Ex shift() {
            Ex e = additive();
            while (true) {
                skip();
                String op = s.startsWith(">>>", i) ? ">>>" : s.startsWith("<<", i) ? "<<" : s.startsWith(">>", i) ? ">>" : null;
                if (op == null) {
                    return e;
                }
                i += op.length();
                e = new Bin(op, e, additive());
            }
        }

        Ex additive() {
            Ex e = multiplicative();
            while (true) {
                skip();
                if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
                    String op = String.valueOf(s.charAt(i++));
                    e = new Bin(op, e, multiplicative());
                } else {
                    return e;
                }
            }
        }

        Ex multiplicative() {
            Ex e = unary();
            while (true) {
                skip();
                if (i < s.length() && "*/%".indexOf(s.charAt(i)) >= 0) {
                    String op = String.valueOf(s.charAt(i++));
                    e = new Bin(op, e, unary());
                } else {
                    return e;
                }
            }
        }

        Ex unary() {
            skip();
            if (i < s.length() && s.charAt(i) == '-' && !(i + 1 < s.length() && Character.isDigit(s.charAt(i + 1)))) {
                i++;
                return new Unary("-", unary());
            }
            if (i < s.length() && s.charAt(i) == '~') {
                i++;
                return new Unary("~", unary());
            }
            return postfix(primary());
        }

        Ex postfix(Ex e) {
            while (true) {
                skip();
                if (s.startsWith("::", i)) {
                    i += 2;
                    e = new MRef(e, ident());
                } else if (i < s.length() && s.charAt(i) == '.') {
                    i++;
                    String name = ident();
                    skip();
                    if (i < s.length() && s.charAt(i) == '(') {
                        e = new CallEx(e, name, args());
                    } else {
                        e = new Member(e, name);
                    }
                } else if (i < s.length() && s.charAt(i) == '[') {
                    i++;
                    Ex index = expr();
                    expect("]");
                    e = new Index(e, index);
                } else {
                    return e;
                }
            }
        }

        List<Ex> args() {
            expect("(");
            List<Ex> out = new ArrayList<>();
            skip();
            if (i < s.length() && s.charAt(i) == ')') {
                i++;
                return out;
            }
            while (true) {
                out.add(expr());
                skip();
                if (i < s.length() && s.charAt(i) == ',') {
                    i++;
                } else {
                    expect(")");
                    return out;
                }
            }
        }

        void expect(String t) {
            skip();
            if (!s.startsWith(t, i)) {
                throw new IllegalArgumentException("'" + t + "' expected at '" + s.substring(i) + "'");
            }
            i += t.length();
        }

        String ident() {
            skip();
            int start = i;
            while (i < s.length() && (Character.isJavaIdentifierPart(s.charAt(i)))) {
                i++;
            }
            if (start == i) {
                throw new IllegalArgumentException("a name expected at '" + s.substring(i) + "'");
            }
            return s.substring(start, i);
        }

        Ex primary() {
            skip();
            if (i >= s.length()) {
                throw new IllegalArgumentException("the expression ends too soon");
            }
            char c = s.charAt(i);
            if (c == '?') {
                i++;
                return new Wild();
            }
            if (c == '@') {
                i++;
                expect("(");
                Ex inner = expr();
                expect(")");
                return new Target(inner);
            }
            if (c == '(') {
                i++;
                Ex inner = expr();
                expect(")");
                return inner;
            }
            if (c == '\'') {
                int end = s.indexOf('\'', i + 1);
                String body = s.substring(i + 1, end);
                i = end + 1;
                return new Lit(body.length() == 1 ? (Object) (int) body.charAt(0) : body);   // a char is an int in the code
            }
            if (c == '"') {
                int end = s.indexOf('"', i + 1);
                String body = s.substring(i + 1, end);
                i = end + 1;
                return new Lit(body);
            }
            if (Character.isDigit(c) || c == '-') {
                int start = i++;
                while (i < s.length() && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '.' || s.charAt(i) == '_')) {
                    i++;
                }
                String num = s.substring(start, i).replace("_", "");
                char last = Character.toLowerCase(num.charAt(num.length() - 1));
                if (last == 'l') {
                    return new Lit(Long.parseLong(num.substring(0, num.length() - 1)));
                }
                if (last == 'f') {
                    return new Lit(Float.parseFloat(num));
                }
                if (last == 'd' || num.contains(".") || num.contains("e")) {
                    return new Lit(Double.parseDouble(num));
                }
                return new Lit(Integer.decode(num));
            }
            String name = ident();
            switch (name) {
                case "this" -> {
                    return new This();
                }
                case "null" -> {
                    return new Lit(null);
                }
                case "true" -> {
                    return new Lit(1);
                }
                case "false" -> {
                    return new Lit(0);
                }
                case "new" -> {
                    String type = ident();
                    return new NewEx(type, args());
                }
                default -> {
                }
            }
            skip();
            if (i < s.length() && s.charAt(i) == '(') {
                return new CallEx(null, name, args());
            }
            return new Id(name);
        }
    }

    // --- the definitions: what an expression's names are --------------------------------------------

    /** What an {@code @Definition} gives a name: methods, fields, types, or a local. */
    record Def(List<String> methods, List<String> fields, List<String> types, Annotation local) {
    }

    /** The handler's definitions, by id; its expressions; empty when it has none. */
    static Map<String, Def> definitions(MethodModel handler) {
        Map<String, Def> out = new HashMap<>();
        for (Annotation a : annotations(handler)) {
            String c = a.className().stringValue();
            if (c.endsWith("/expression/Definition;")) {
                definition(a, out);
            } else if (c.endsWith("/expression/Definitions;")) {
                for (AnnotationValue v : Dig.values(Dig.element(a, "value"))) {
                    if (v instanceof AnnotationValue.OfAnnotation an) {
                        definition(an.annotation(), out);
                    }
                }
            }
        }
        return out;
    }

    private static void definition(Annotation a, Map<String, Def> out) {
        String id = Dig.strings(Dig.element(a, "id")).stream().findFirst().orElse("");
        List<String> types = new ArrayList<>();
        for (AnnotationValue v : Dig.values(Dig.element(a, "type"))) {
            if (v instanceof AnnotationValue.OfClass k) {
                types.add(k.classSymbol().descriptorString());
            }
        }
        Annotation local = null;
        for (AnnotationValue v : Dig.values(Dig.element(a, "local"))) {
            if (v instanceof AnnotationValue.OfAnnotation an) {
                local = an.annotation();
            }
        }
        out.put(id, new Def(Dig.strings(Dig.element(a, "method")).stream().map(Dig::target).toList(),
                Dig.strings(Dig.element(a, "field")).stream().map(Dig::target).toList(), types, local));
    }

    /** The handler's expressions ({@code @Expression}, one or more). */
    static List<String> expressions(MethodModel handler) {
        List<String> out = new ArrayList<>();
        for (Annotation a : annotations(handler)) {
            if (a.className().stringValue().endsWith("/expression/Expression;")) {
                out.addAll(Dig.strings(Dig.element(a, "value")));
            }
        }
        return out;
    }

    private static List<Annotation> annotations(MethodModel mm) {
        return Dig.annotations(mm.findAttribute(java.lang.classfile.Attributes.runtimeInvisibleAnnotations()),
                mm.findAttribute(java.lang.classfile.Attributes.runtimeVisibleAnnotations()));
    }

    // --- the code: read back into trees ---------------------------------------------------------------

    /** A value or a statement of the code: {@code at} its "last" instruction, {@code from} its first. */
    record Node(String kind, int at, int from, List<Node> kids, String owner, String name, String desc, Object value, int slot) {
        static Node of(String kind, int at, List<Node> kids, String owner, String name, String desc, Object value, int slot) {
            int from = at;
            for (Node k : kids) {
                from = Math.min(from, k.from);
            }
            return new Node(kind, at, from, kids, owner, name, desc, value, slot);
        }
    }

    /** Every value and statement of the method's code, in the order their last instructions come. */
    static List<Node> read(MethodModel mm) {
        List<CodeElement> code = mm.code().orElseThrow().elementList();
        boolean isStatic = mm.flags().has(AccessFlag.STATIC);
        Deque<Node> stack = new ArrayDeque<>();
        List<Node> all = new ArrayList<>();
        Map<Integer, Node> pendingNew = new HashMap<>();
        for (int i = 0; i < code.size(); i++) {
            CodeElement e = code.get(i);
            Node made = null;
            try {
                switch (e) {
                    case LoadInstruction l -> made = l.slot() == 0 && !isStatic
                            ? Node.of("this", i, List.of(), null, null, null, null, 0)
                            : Node.of("local", i, List.of(), null, null, l.typeKind().upperBound().descriptorString(), null, l.slot());
                    case StoreInstruction st -> {
                        Node v = stack.pop();
                        all.add(Node.of("store", i, List.of(v), null, null, null, null, st.slot()));
                    }
                    case ConstantInstruction c -> made = Node.of("lit", i, List.of(), null, null, null, c.constantValue(), -1);
                    case FieldInstruction f -> {
                        switch (f.opcode()) {
                            case GETFIELD -> made = Node.of("field", i, List.of(stack.pop()), f.owner().asInternalName(),
                                    f.name().stringValue(), f.type().stringValue(), null, -1);
                            case GETSTATIC -> made = Node.of("field", i, List.of(), f.owner().asInternalName(),
                                    f.name().stringValue(), f.type().stringValue(), null, -1);
                            case PUTFIELD -> {
                                Node v = stack.pop();
                                Node o = stack.pop();
                                all.add(Node.of("put", i, List.of(o, v), f.owner().asInternalName(), f.name().stringValue(),
                                        f.type().stringValue(), null, -1));
                            }
                            default -> all.add(Node.of("put", i, List.of(stack.pop()), f.owner().asInternalName(),
                                    f.name().stringValue(), f.type().stringValue(), null, -1));
                        }
                    }
                    case NewObjectInstruction n -> {
                        Node p = Node.of("pending", i, List.of(), n.className().asInternalName(), null, null, null, -1);
                        pendingNew.put(i, p);
                        made = p;
                    }
                    case InvokeInstruction ii -> {
                        MethodTypeDesc t = ii.typeSymbol();
                        List<Node> args = new ArrayList<>();
                        for (int k = 0; k < t.parameterCount(); k++) {
                            args.addFirst(stack.pop());
                        }
                        String owner = ii.owner().asInternalName();
                        if (ii.name().equalsString("<init>")) {
                            Node receiver = stack.pop();
                            if (receiver.kind().equals("pending")) {
                                Node made2 = Node.of("new", i, args, owner, "<init>", ii.type().stringValue(), null, receiver.at());
                                // the DUP's copy is what's left: the object made
                                if (!stack.isEmpty() && stack.peek() == receiver) {
                                    stack.pop();
                                    stack.push(made2);
                                }
                                all.add(made2);
                            }
                            break;
                        }
                        List<Node> kids = new ArrayList<>();
                        if (ii.opcode() != Opcode.INVOKESTATIC) {
                            kids.add(stack.pop());
                        }
                        kids.addAll(args);
                        Node call = Node.of(ii.opcode() == Opcode.INVOKESPECIAL ? "super" : "call", i, kids, owner,
                                ii.name().stringValue(), ii.type().stringValue(), ii.opcode() == Opcode.INVOKESTATIC, -1);
                        if (t.returnType().descriptorString().equals("V")) {
                            all.add(call);
                        } else {
                            made = call;
                        }
                    }
                    case InvokeDynamicInstruction indy -> {
                        MethodTypeDesc t = indy.typeSymbol();
                        List<Node> args = new ArrayList<>();
                        for (int k = 0; k < t.parameterCount(); k++) {
                            args.addFirst(stack.pop());
                        }
                        if (indy.bootstrapMethod().owner().descriptorString().equals("Ljava/lang/invoke/LambdaMetafactory;")
                                && indy.bootstrapArgs().size() >= 2 && indy.bootstrapArgs().get(1) instanceof DirectMethodHandleDesc impl) {
                            made = Node.of("lambda", i, args, impl.owner().descriptorString().substring(1).replace(";", ""),
                                    impl.methodName(), impl.lookupDescriptor(), null, -1);
                        } else {
                            made = Node.of("unknown", i, args, null, null, null, null, -1);
                        }
                    }
                    case OperatorInstruction op -> {
                        String o = operator(op.opcode());
                        if (o == null) {
                            stack.clear();
                        } else if (o.startsWith("u")) {
                            made = Node.of("unary", i, List.of(stack.pop()), null, o.substring(1), null, null, -1);
                        } else if (o.equals("len")) {
                            made = Node.of("length", i, List.of(stack.pop()), null, null, null, null, -1);
                        } else if (o.equals("cmp")) {
                            Node r = stack.pop();
                            Node l = stack.pop();
                            made = Node.of("cmp", i, List.of(l, r), null, null, null, null, -1);
                        } else {
                            Node r = stack.pop();
                            Node l = stack.pop();
                            made = Node.of("bin", i, List.of(l, r), null, o, null, null, -1);
                        }
                    }
                    case ArrayLoadInstruction al -> {
                        Node idx = stack.pop();
                        Node arr = stack.pop();
                        made = Node.of("index", i, List.of(arr, idx), null, null, null, null, -1);
                    }
                    case TypeCheckInstruction tc -> {
                        Node x = stack.pop();
                        made = tc.opcode() == Opcode.CHECKCAST ? x : Node.of("unknown", i, List.of(x), null, null, null, null, -1);
                    }
                    case StackInstruction si -> {
                        switch (si.opcode()) {
                            case DUP -> stack.push(stack.element());     // none: a jump's stack (since 1.46)
                            case POP -> {
                                Node x = stack.pop();
                                if (x.kind().equals("call")) {
                                    all.add(x);     // a call whose value is dropped is a statement too
                                }
                            }
                            default -> stack.clear();
                        }
                    }
                    case BranchInstruction br -> {
                        String cmp = comparison(br.opcode());
                        if (cmp != null && cmp.startsWith("2")) {
                            Node r = stack.pop();
                            Node l = stack.pop();
                            all.add(Node.of("compare", i, List.of(l, r), null, cmp.substring(1), null, null, -1));
                        } else if (cmp != null) {
                            Node x = stack.pop();
                            // against zero, or the result of a long/float/double comparison
                            if (x.kind().equals("cmp")) {
                                all.add(Node.of("compare", i, x.kids(), null, cmp.substring(1), null, null, -1));
                            } else {
                                Node zero = Node.of(cmp.startsWith("1n") ? "lit" : "lit", i, List.of(), null, null, null,
                                        cmp.contains("null") ? null : (Object) 0, -1);
                                all.add(Node.of("compare", i, List.of(x, zero), null, cmp.substring(cmp.indexOf(':') + 1), null, null, -1));
                            }
                        } else {
                            stack.clear();
                        }
                    }
                    case ReturnInstruction r -> {
                        if (r.typeKind() != TypeKind.VOID) {
                            all.add(Node.of("return", i, List.of(stack.pop()), null, null, null, null, -1));
                        }
                        stack.clear();
                    }
                    case LabelTarget lt -> {
                        // a jump may land here with another stack: what's on it is still the straight line's
                    }
                    case LocalVariable lv -> {
                    }
                    default -> {
                        if (e instanceof java.lang.classfile.Instruction) {
                            stack.clear();
                        }
                    }
                }
            } catch (java.util.NoSuchElementException empty) {
                stack.clear();                  // a stack the straight reading can't follow (a jump's)
                made = null;
            }
            if (made != null) {
                stack.push(made);
                if (!made.kind().equals("pending")) {
                    all.add(made);
                }
            }
        }
        all.sort(java.util.Comparator.comparingInt(Node::at));
        return all;
    }

    private static String operator(Opcode op) {
        return switch (op) {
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
            case INEG, LNEG, FNEG, DNEG -> "u-";
            case ARRAYLENGTH -> "len";
            case LCMP, FCMPL, FCMPG, DCMPL, DCMPG -> "cmp";
            default -> null;
        };
    }

    /**
     * A conditional jump as the comparison it makes, by the operator the code jumps on: {@code 2op}
     * for two values, {@code 1op} against zero or a {@code cmp}, {@code 1null:op} against null.
     */
    private static String comparison(Opcode op) {
        return switch (op) {
            case IF_ICMPEQ, IF_ACMPEQ -> "2==";
            case IF_ICMPNE, IF_ACMPNE -> "2!=";
            case IF_ICMPLT -> "2<";
            case IF_ICMPGE -> "2>=";
            case IF_ICMPGT -> "2>";
            case IF_ICMPLE -> "2<=";
            case IFEQ -> "1:==";
            case IFNE -> "1:!=";
            case IFLT -> "1:<";
            case IFGE -> "1:>=";
            case IFGT -> "1:>";
            case IFLE -> "1:<=";
            case IFNULL -> "1null:==";
            case IFNONNULL -> "1null:!=";
            default -> null;
        };
    }

    // --- matching ------------------------------------------------------------------------------------

    /** What matched: the instructions targeted ({@code @(...)}'s, or the whole's last one). */
    record Match(List<Node> targets, String compared) {
        Match(List<Node> targets) {
            this(targets, null);
        }
    }

    /** The comparison operator {@code ex} targets as written (its {@code @(...)}'s, or the whole), or null. */
    private static String compared(Ex ex, boolean whole) {
        if (ex instanceof Target t) {
            return t.inner() instanceof Bin b && COMPARISONS.contains(b.op()) ? b.op() : null;
        }
        if (whole) {
            return ex instanceof Bin b && COMPARISONS.contains(b.op()) ? b.op() : null;
        }
        return switch (ex) {
            case Bin b -> {
                String l = compared(b.left(), false);
                yield l != null ? l : compared(b.right(), false);
            }
            case Unary u -> compared(u.x(), false);
            default -> null;
        };
    }

    private static final List<String> COMPARISONS = List.of("==", "!=", "<", ">", "<=", ">=");

    /** Every match of {@code ex} in the code, in order. */
    static List<Match> find(Ex ex, List<Node> code, Map<String, Def> defs, MethodModel mm) {
        Locals locals = new Locals(mm);
        List<Match> out = new ArrayList<>();
        for (Node n : code) {
            List<Node> targets = new ArrayList<>();
            if (matches(ex, n, defs, locals, targets)) {
                out.add(new Match(targets.isEmpty() ? List.of(n) : targets, compared(ex, targets.isEmpty())));
            }
        }
        return out;
    }

    private static boolean matches(Ex ex, Node n, Map<String, Def> defs, Locals locals, List<Node> targets) {
        switch (ex) {
            case Target t -> {
                if (!matches(t.inner(), n, defs, locals, targets)) {
                    return false;
                }
                targets.add(n);
                return true;
            }
            case Wild w -> {
                return !n.kind().equals("store") && !n.kind().equals("put") && !n.kind().equals("compare")
                        && !n.kind().equals("return");
            }
            case Lit l -> {
                if (!n.kind().equals("lit")) {
                    return false;
                }
                Object v = n.value();
                Object want = l.value();
                if (want == null || v == null) {
                    return want == null && (v == null || v == java.lang.constant.ConstantDescs.NULL);
                }
                if (want instanceof Number a && v instanceof Number b) {
                    return a.doubleValue() == b.doubleValue();
                }
                return want.equals(v);
            }
            case This t -> {
                return n.kind().equals("this");
            }
            case Id id -> {
                Def d = defs.get(id.name());
                if (d == null) {
                    return false;
                }
                if (d.local() != null) {
                    return n.kind().equals("local") && locals.named(d.local(), n.slot(), n.at());
                }
                // a static field (or one of this, read without "this.")
                return n.kind().equals("field") && fieldIs(d, n) && (n.kids().isEmpty() || n.kids().getFirst().kind().equals("this"));
            }
            case Member mb -> {
                if (mb.name().equals("length") && n.kind().equals("length")) {
                    return matches(mb.target(), n.kids().getFirst(), defs, locals, targets);
                }
                Def d = defs.get(mb.name());
                return d != null && n.kind().equals("field") && fieldIs(d, n) && n.kids().size() == 1
                        && matches(mb.target(), n.kids().getFirst(), defs, locals, targets);
            }
            case CallEx c -> {
                Def d = defs.get(c.name());
                if (d == null || !(n.kind().equals("call") || n.kind().equals("super")) || !methodIs(d, n)) {
                    return false;
                }
                boolean isStatic = Boolean.TRUE.equals(n.value());
                int k = 0;
                if (!isStatic) {
                    Node receiver = n.kids().getFirst();
                    if (c.target() == null ? !receiver.kind().equals("this") : !matches(c.target(), receiver, defs, locals, targets)) {
                        return false;
                    }
                    k = 1;
                } else if (c.target() != null && !(c.target() instanceof Id)) {
                    return false;
                }
                if (n.kids().size() - k != c.args().size()) {
                    return false;
                }
                for (int a = 0; a < c.args().size(); a++) {
                    if (!matches(c.args().get(a), n.kids().get(k + a), defs, locals, targets)) {
                        return false;
                    }
                }
                return true;
            }
            case MRef r -> {
                Def d = defs.get(r.name());
                if (d == null || !n.kind().equals("lambda")) {
                    return false;
                }
                boolean method = methodIs(d, n);
                if (!method) {
                    return false;
                }
                if (r.target() instanceof This) {
                    return n.kids().size() == 1 && n.kids().getFirst().kind().equals("this");
                }
                return r.target() instanceof Wild || r.target() instanceof Id && n.kids().isEmpty()
                        || n.kids().size() == 1 && matches(r.target(), n.kids().getFirst(), defs, locals, targets);
            }
            case Bin b -> {
                if (List.of("==", "!=", "<", ">", "<=", ">=").contains(b.op())) {
                    // a comparison: the code may test its inverse (javac jumps on the opposite)
                    if (!n.kind().equals("compare") || !(n.name().equals(b.op()) || n.name().equals(inverse(b.op())))) {
                        return false;
                    }
                } else if (!n.kind().equals("bin") || !n.name().equals(b.op())) {
                    return false;
                }
                return matches(b.left(), n.kids().get(0), defs, locals, targets)
                        && matches(b.right(), n.kids().get(1), defs, locals, targets);
            }
            case Unary u -> {
                return n.kind().equals("unary") && n.name().equals(u.op()) && matches(u.x(), n.kids().getFirst(), defs, locals, targets);
            }
            case Assign as -> {
                if (as.to() instanceof Id id && defs.get(id.name()) != null && defs.get(id.name()).local() != null) {
                    return n.kind().equals("store") && locals.named(defs.get(id.name()).local(), n.slot(), n.at() + 1)
                            && matches(as.value(), n.kids().getFirst(), defs, locals, targets);
                }
                if (as.to() instanceof Member mb) {
                    Def d = defs.get(mb.name());
                    return d != null && n.kind().equals("put") && fieldIs(d, n) && n.kids().size() == 2
                            && matches(mb.target(), n.kids().get(0), defs, locals, targets)
                            && matches(as.value(), n.kids().get(1), defs, locals, targets);
                }
                if (as.to() instanceof Id id && defs.get(id.name()) != null) {
                    Def d = defs.get(id.name());
                    return n.kind().equals("put") && fieldIs(d, n) && n.kids().size() == 1
                            && matches(as.value(), n.kids().getFirst(), defs, locals, targets);
                }
                return false;
            }
            case NewEx ne -> {
                Def d = defs.get(ne.type());
                if (d == null || !n.kind().equals("new") || d.types().stream().noneMatch(t -> t.equals("L" + n.owner() + ";"))
                        || n.kids().size() != ne.args().size()) {
                    return false;
                }
                for (int a = 0; a < ne.args().size(); a++) {
                    if (!matches(ne.args().get(a), n.kids().get(a), defs, locals, targets)) {
                        return false;
                    }
                }
                return true;
            }
            case Index ix -> {
                return n.kind().equals("index") && matches(ix.array(), n.kids().get(0), defs, locals, targets)
                        && matches(ix.index(), n.kids().get(1), defs, locals, targets);
            }
        }
    }

    private static String inverse(String op) {
        return switch (op) {
            case "==" -> "!=";
            case "!=" -> "==";
            case "<" -> ">=";
            case ">=" -> "<";
            case ">" -> "<=";
            default -> ">";
        };
    }

    private static boolean fieldIs(Def d, Node n) {
        String plain = "L" + n.owner() + ";" + n.name();
        return d.fields().stream().anyMatch(f -> f.equals(plain + ":" + n.desc()) || f.equals(plain));
    }

    private static boolean methodIs(Def d, Node n) {
        String plain = "L" + n.owner() + ";" + n.name();
        return d.methods().stream().anyMatch(m -> m.equals(plain + n.desc()) || m.equals(plain));
    }

    /** The method's table of locals, for a {@code @Definition}'s {@code local}. */
    private static final class Locals {
        private final List<int[]> ranges = new ArrayList<>();      // from, to, slot
        private final List<String[]> names = new ArrayList<>();    // name, descriptor

        Locals(MethodModel mm) {
            List<CodeElement> code = mm.code().orElseThrow().elementList();
            Map<Label, Integer> where = new IdentityHashMap<>();
            for (int i = 0; i < code.size(); i++) {
                if (code.get(i) instanceof LabelTarget t) {
                    where.putIfAbsent(t.label(), i);
                }
            }
            for (CodeElement e : code) {
                if (e instanceof LocalVariable v) {
                    ranges.add(new int[] {where.getOrDefault(v.startScope(), 0), where.getOrDefault(v.endScope(), code.size()), v.slot()});
                    names.add(new String[] {v.name().stringValue(), v.type().stringValue()});
                }
            }
        }

        /** Whether the local in {@code slot} at {@code at} is the one the {@code @Local} names (by name, else by type). */
        boolean named(Annotation local, int slot, int at) {
            List<String> wanted = Dig.strings(Dig.element(local, "name"));
            String type = null;
            if (Dig.element(local, "type") instanceof AnnotationValue.OfClass k) {
                type = k.classSymbol().descriptorString();
            }
            for (int i = 0; i < ranges.size(); i++) {
                int[] r = ranges.get(i);
                if (r[2] == slot && r[0] <= at && at < r[1]) {
                    if (!wanted.isEmpty()) {
                        return wanted.contains(names.get(i)[0]);
                    }
                    return type != null && type.equals(names.get(i)[1]);
                }
            }
            return false;
        }

        /** The name the table gives the local in {@code slot} at {@code at}, with its type; null if none. */
        String[] at(int slot, int at) {
            for (int i = 0; i < ranges.size(); i++) {
                int[] r = ranges.get(i);
                if (r[2] == slot && r[0] <= at && at < r[1]) {
                    return names.get(i);
                }
            }
            return null;
        }
    }

    // --- what RGCT names: the point a match comes to -------------------------------------------------

    /**
     * A point RGCT names: {@code kind} as the plan's calls ({@code call}, {@code harvest},
     * {@code sow}, {@code constant}, {@code new}, {@code store}, {@code lambda}), which time of it in
     * the method ({@code nth}), and whether a hook goes after it ({@code after}). {@code index} is
     * its element in the method's code; {@code values} what the call takes, the receiver counted.
     */
    public record Point(String kind, String owner, String name, String desc, int values, boolean isVoid, int nth, boolean after, int index) {
        Point later() {
            return new Point(kind, owner, name, desc, values, isVoid, nth, true, index);
        }
    }

    /** What an expression {@code @At} comes to: its points, in the code's order, or why there are none. */
    public record Found(List<Point> points, String why) {
        static Found not(String why) {
            return new Found(List.of(), why);
        }
    }

    /** Whether the handler's expressions are ones this reads, or why not (null: they are). */
    public static String readable(MethodModel handler) {
        List<String> texts = expressions(handler);
        if (texts.isEmpty()) {
            return "no @Expression";
        }
        for (String t : texts) {
            try {
                parse(t);
            } catch (RuntimeException e) {
                return "the expression \"" + t + "\": " + e.getMessage();
            }
        }
        return null;
    }

    /**
     * What the handler's {@code @Expression}s come to in the target method {@code tm}, as
     * {@code at} (its {@code id}, {@code ordinal}, {@code shift}) narrows it. {@code inject}: a hook
     * before or after, which may land right after what's before a pure operation.
     */
    public static Found find(MethodModel handler, Annotation at, MethodModel tm, boolean inject) {
        if (tm.code().isEmpty()) {
            return Found.not("the game's method has no code");
        }
        String id = Dig.strings(Dig.element(at, "id")).stream().findFirst().orElse("");
        int ordinal = Dig.intValue(Dig.element(at, "ordinal"), -1);
        String shift = Dig.enumValue(Dig.element(at, "shift"));
        boolean after = shift.equals("AFTER");
        if (!shift.isEmpty() && !after && !shift.equals("BEFORE") && !shift.equals("NONE")) {
            return Found.not("shift " + shift + " off an expression");
        }
        Map<String, Def> defs = definitions(handler);
        List<Node> code = read(tm);
        List<Point> points = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        for (Annotation a : annotations(handler)) {
            if (a.className().stringValue().endsWith("/expression/Expression;")
                    && Dig.strings(Dig.element(a, "id")).stream().findFirst().orElse("").equals(id)) {
                texts.addAll(Dig.strings(Dig.element(a, "value")));
            }
        }
        if (texts.isEmpty()) {
            return Found.not("no @Expression" + (id.isEmpty() ? "" : " with id \"" + id + "\""));
        }
        String why = null;
        int matched = 0;
        List<Node> targets = new ArrayList<>();
        Map<Node, String> compared = new java.util.IdentityHashMap<>();     // a comparison's operator, as written
        for (String t : texts) {
            Ex ex;
            try {
                ex = parse(t);
            } catch (RuntimeException e) {
                return Found.not("the expression \"" + t + "\": " + e.getMessage());
            }
            for (Match m : find(ex, code, defs, tm)) {
                targets.addAll(m.targets());
                if (m.compared() != null) {
                    m.targets().forEach(n -> compared.put(n, m.compared()));
                }
            }
        }
        targets.sort(java.util.Comparator.comparingInt(Node::at));
        for (int k = 0; k < targets.size(); k++) {
            if (ordinal >= 0 && k != ordinal) {
                continue;
            }
            matched++;
            String[] reason = new String[1];
            Point p = !inject && targets.get(k).kind().equals("compare")
                    ? comparison(targets.get(k), tm, compared.get(targets.get(k)), reason)
                    : point(targets.get(k), tm, inject, reason);
            if (p == null) {
                why = reason[0];
                continue;
            }
            if (inject && p.kind().equals("lambda")) {
                why = "a hook at a lambda made: not yet";
                continue;
            }
            if (after) {
                if (p.after()) {
                    why = "shift AFTER an expression that comes to a pure operation";
                    continue;
                }
                p = p.later();
            }
            points.add(p);
        }
        if (matched == 0) {
            return Found.not("the expression " + texts + " matches nothing in the game's method"
                    + (ordinal >= 0 && !targets.isEmpty() ? " at ordinal " + ordinal + " (" + targets.size() + " found)" : ""));
        }
        if (why != null) {
            return Found.not(why);          // all of it or none: Mixin would inject at every match
        }
        return new Found(points, null);
    }

    /**
     * Mixin's {@code INVOKE_ASSIGN} at the call that's element {@code call} of {@code tm}: after the
     * store of its result to a local (a cast between allowed), else after the call itself; null for
     * a call that returns nothing, as Mixin skips those.
     */
    public static Point afterAssign(MethodModel tm, int call) {
        List<CodeElement> code = tm.code().orElseThrow().elementList();
        if (!(code.get(call) instanceof InvokeInstruction ii) || ii.typeSymbol().returnType().descriptorString().equals("V")) {
            return null;
        }
        for (int i = call + 1; i < code.size(); i++) {
            CodeElement e = code.get(i);
            if (e instanceof LabelTarget || e instanceof LocalVariable || e instanceof java.lang.classfile.instruction.LineNumber
                    || e instanceof TypeCheckInstruction t && t.opcode() == Opcode.CHECKCAST) {
                continue;
            }
            Point store = e instanceof StoreInstruction ? direct(i, tm) : null;
            if (store != null) {
                return store.later();
            }
            break;
        }
        Point p = direct(call, tm);
        return p == null ? null : p.later();
    }

    /** The store that's element {@code i} of {@code tm}, as the point after it; null if RGCT doesn't name it (no local's name). */
    public static Point afterStore(MethodModel tm, int i) {
        Point p = tm.code().orElseThrow().elementList().get(i) instanceof StoreInstruction ? direct(i, tm) : null;
        return p == null ? null : p.later();
    }

    /** The load that's element {@code i} of {@code tm}, as the point before it; null if RGCT doesn't name it (no local's name). */
    public static Point beforeLoad(MethodModel tm, int i) {
        List<CodeElement> code = tm.code().orElseThrow().elementList();
        if (!(code.get(i) instanceof LoadInstruction)) {
            return null;
        }
        Locals locals = new Locals(tm);
        String[] local = locals.at(((LoadInstruction) code.get(i)).slot(), i);
        if (local == null) {
            return null;
        }
        return new Point("load", "-", local[0], local[1], 0, false,
                nth(code, i, x -> code.get(x) instanceof LoadInstruction y && Arrays.equals(local, locals.at(y.slot(), x))), false, i);
    }

    /**
     * Mixin's {@code shift = BY}: the point right before the instruction {@code by} instructions off
     * element {@code i} of {@code tm} (negative: before it), as RGCT names it: before a call, a field,
     * a constant or a load there, or right after the store (or call) just before it. Null if none.
     */
    public static Point shifted(MethodModel tm, int i, int by) {
        List<CodeElement> code = tm.code().orElseThrow().elementList();
        int j = i;
        for (int left = Math.abs(by); left > 0; ) {
            j += by > 0 ? 1 : -1;
            if (j < 0 || j >= code.size()) {
                return null;
            }
            if (code.get(j) instanceof java.lang.classfile.Instruction) {
                left--;
            }
        }
        while (j < code.size() && !(code.get(j) instanceof java.lang.classfile.Instruction)) {
            j++;                                        // labels and line numbers: the instruction they come before
        }
        if (j >= code.size()) {
            return null;
        }
        Point here = code.get(j) instanceof LoadInstruction ? beforeLoad(tm, j)
                : code.get(j) instanceof StoreInstruction ? null : direct(j, tm);
        if (here != null) {
            return here;
        }
        int p = j - 1;
        while (p >= 0 && !(code.get(p) instanceof java.lang.classfile.Instruction)) {
            p--;
        }
        if (p < 0) {
            return null;
        }
        Point before = direct(p, tm);
        return before == null || before.kind().equals("lambda") ? null : before.later();
    }

    /** The point as {@code Rgct} names it, for a report: {@code Rgct.store("total", "I").encore(0)}. */
    public static String describe(Point p) {
        String o = p.owner().replace('/', '.');
        String call = switch (p.kind()) {
            case "call" -> "Rgct.call(\"" + o + "\", \"" + p.name() + "\", \"" + p.desc() + "\")";
            case "harvest", "sow" -> "Rgct." + p.kind() + "(\"" + o + "\", \"" + p.name() + "\", \"" + p.desc() + "\")";
            case "constant" -> "Rgct.constant(" + p.name() + ":" + p.desc() + ")";
            case "new" -> "Rgct.construct(\"" + o + "\", \"" + p.desc() + "\")";
            case "store" -> "Rgct.store(\"" + p.name() + "\", \"" + p.desc() + "\")";
            case "load" -> "Rgct.load(\"" + p.name() + "\", \"" + p.desc() + "\")";
            case "compare" -> switch (p.desc()) {
                case "(II)Z" -> "Rgct.compare(\"" + p.name() + "\", \"I\")";
                case "(I)Z" -> "Rgct.compareToZero(\"" + p.name() + "\")";
                case "(Ljava/lang/Object;)Z" -> "Rgct.compareToNull(\"" + p.name() + "\")";
                default -> "Rgct.compare(\"" + p.name() + "\", \"Ljava/lang/Object;\")";
            };
            default -> "Rgct.lambda(\"" + o + "\", \"" + p.name() + "\", \"" + p.desc() + "\")";
        };
        return call + ".encore(" + p.nth() + ")";
    }

    /**
     * A comparison the code jumps on, as RGCT names it ({@code Rgct.compare}): the operator as
     * written ({@code op}), its form in the descriptor: {@code (II)Z}, two objects, {@code (I)Z}
     * against zero, {@code (Ljava/lang/Object;)Z} against null. Null for one of longs, floats or doubles.
     */
    static Point comparison(Node target, MethodModel mm, String op, String[] why) {
        List<CodeElement> code = mm.code().orElseThrow().elementList();
        if (!(code.get(target.at()) instanceof BranchInstruction br)) {
            why[0] = "the expression comes to a comparison RGCT can't find the jump of";
            return null;
        }
        String desc = form(br.opcode());
        if (desc == null) {
            why[0] = "the expression comes to a comparison of longs, floats or doubles, which RGCT doesn't hook yet";
            return null;
        }
        if (op == null) {
            op = target.name();
        }
        String jump = target.name();
        String o = op;
        boolean objects = desc.contains("Object");
        if (objects && !o.equals("==") && !o.equals("!=")) {
            why[0] = "the expression compares objects with " + o;
            return null;
        }
        int nth = nth(code, target.at(), i -> code.get(i) instanceof BranchInstruction b && desc.equals(form(b.opcode()))
                && (jump.equals(jumpOp(b.opcode())) || inverse(jump).equals(jumpOp(b.opcode()))));
        return new Point("compare", "-", o, desc, MethodTypeDesc.ofDescriptor(desc).parameterCount(), false, nth, false, target.at());
    }

    /** A jump's comparison as RGCT's descriptor for it; null for none it names. */
    private static String form(Opcode op) {
        return switch (op) {
            case IF_ICMPEQ, IF_ICMPNE, IF_ICMPLT, IF_ICMPGE, IF_ICMPGT, IF_ICMPLE -> "(II)Z";
            case IF_ACMPEQ, IF_ACMPNE -> "(Ljava/lang/Object;Ljava/lang/Object;)Z";
            case IFEQ, IFNE, IFLT, IFGE, IFGT, IFLE -> "(I)Z";
            case IFNULL, IFNONNULL -> "(Ljava/lang/Object;)Z";
            default -> null;
        };
    }

    /** The operator a jump jumps on. */
    private static String jumpOp(Opcode op) {
        String c = comparison(op);
        return c == null ? "" : c.substring(c.indexOf(':') + 1).replaceFirst("^2", "");
    }

    /** The point for {@code target}, or null when RGCT names nothing there (the reason in {@code why[0]}). */
    static Point point(Node target, MethodModel mm, boolean inject, String[] why) {
        List<CodeElement> code = mm.code().orElseThrow().elementList();
        if (target.kind().equals("new")) {
            if (inject) {
                why[0] = "an @Inject at a new (by an expression): not yet";
                return null;
            }
            String desc = target.desc();
            return new Point("new", target.owner(), "<init>", desc, MethodTypeDesc.ofDescriptor(desc).parameterCount(), false,
                    nth(code, target.at(), i -> code.get(i) instanceof InvokeInstruction ii && ii.opcode() == Opcode.INVOKESPECIAL
                            && ii.name().equalsString("<init>") && ii.owner().asInternalName().equals(target.owner())
                            && ii.type().equalsString(desc)), false, target.at());
        }
        Point p = direct(target.at(), mm);
        if (p != null) {
            return p;
        }
        if (!inject) {
            why[0] = "the expression comes to " + describe(target) + ", which RGCT doesn't hook yet";
            return null;
        }
        // an @Inject before a pure operation: as well right after what's before it, nothing else running between
        java.util.Set<Label> jumpedTo = jumpTargets(mm);
        for (int i = target.at() - 1; i >= 0; i--) {
            CodeElement e = code.get(i);
            if (e instanceof LabelTarget lt) {
                if (jumpedTo.contains(lt.label())) {
                    break;                      // another way in: after what's before isn't before this
                }
                continue;
            }
            if (e instanceof LocalVariable || e instanceof java.lang.classfile.instruction.LineNumber
                    || e instanceof OperatorInstruction || e instanceof java.lang.classfile.instruction.ConvertInstruction
                    || e instanceof LoadInstruction || e instanceof StackInstruction && ((StackInstruction) e).opcode() != Opcode.POP
                    && ((StackInstruction) e).opcode() != Opcode.POP2) {
                continue;
            }
            Point q = direct(i, mm);
            if (q != null && !q.kind().equals("store") && !q.kind().equals("lambda")) {
                return q.later();
            }
            break;
        }
        why[0] = "the expression comes to " + describe(target) + ", and nothing RGCT hooks is right before it";
        return null;
    }

    private static java.util.Set<Label> jumpTargets(MethodModel mm) {
        java.util.Set<Label> out = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (CodeElement e : mm.code().orElseThrow().elementList()) {
            switch (e) {
                case BranchInstruction b -> out.add(b.target());
                case java.lang.classfile.instruction.TableSwitchInstruction t -> {
                    out.add(t.defaultTarget());
                    t.cases().forEach(c -> out.add(c.target()));
                }
                case java.lang.classfile.instruction.LookupSwitchInstruction t -> {
                    out.add(t.defaultTarget());
                    t.cases().forEach(c -> out.add(c.target()));
                }
                case java.lang.classfile.instruction.ExceptionCatch c -> out.add(c.handler());
                default -> {
                }
            }
        }
        return out;
    }

    private static String describe(Node n) {
        return switch (n.kind()) {
            case "bin", "unary" -> "an operation (" + n.name() + ")";
            case "compare" -> "a comparison (" + n.name() + ")";
            case "this" -> "this";
            case "index" -> "an array's element";
            case "put" -> "a field set";
            default -> "a " + n.kind();
        };
    }

    /** The point the instruction at {@code i} is, when RGCT names it: a call, a field, a constant, a store, a lambda. */
    private static Point direct(int i, MethodModel mm) {
        List<CodeElement> code = mm.code().orElseThrow().elementList();
        return switch (code.get(i)) {
            case InvokeInstruction ii when !ii.name().equalsString("<init>") && ii.opcode() != Opcode.INVOKESPECIAL -> {
                String owner = ii.owner().asInternalName();
                String desc = ii.type().stringValue();
                boolean isStatic = ii.opcode() == Opcode.INVOKESTATIC;
                yield new Point("call", owner, ii.name().stringValue(), desc,
                        ii.typeSymbol().parameterCount() + (isStatic ? 0 : 1), desc.endsWith(")V"),
                        nth(code, i, k -> code.get(k) instanceof InvokeInstruction x && x.owner().asInternalName().equals(owner)
                                && x.name().equals(ii.name()) && x.type().equalsString(desc)), false, i);
            }
            case FieldInstruction f -> {
                boolean get = f.opcode() == Opcode.GETFIELD || f.opcode() == Opcode.GETSTATIC;
                boolean isStatic = f.opcode() == Opcode.GETSTATIC || f.opcode() == Opcode.PUTSTATIC;
                String owner = f.owner().asInternalName();
                yield new Point(get ? "harvest" : "sow", owner, f.name().stringValue(), f.type().stringValue(),
                        (isStatic ? 0 : 1) + (get ? 0 : 1), !get,
                        nth(code, i, k -> code.get(k) instanceof FieldInstruction x && x.owner().asInternalName().equals(owner)
                                && x.name().equals(f.name())
                                && get == (x.opcode() == Opcode.GETFIELD || x.opcode() == Opcode.GETSTATIC)), false, i);
            }
            case ConstantInstruction c -> {
                String[] k = constant(c.constantValue());
                yield k == null ? null : new Point("constant", "-", k[1], k[0], 0, false,
                        nth(code, i, x -> code.get(x) instanceof ConstantInstruction y && same(constant(y.constantValue()), k)), false, i);
            }
            case StoreInstruction st -> {
                Locals locals = new Locals(mm);
                String[] local = locals.at(st.slot(), i + 1);
                yield local == null ? null : new Point("store", "-", local[0], local[1], 1, true,
                        nth(code, i, x -> code.get(x) instanceof StoreInstruction y
                                && Arrays.equals(local, locals.at(y.slot(), x + 1))), false, i);
            }
            case InvokeDynamicInstruction d when d.bootstrapArgs().size() >= 2
                    && d.bootstrapMethod().owner().descriptorString().equals("Ljava/lang/invoke/LambdaMetafactory;")
                    && d.bootstrapArgs().get(1) instanceof DirectMethodHandleDesc h -> {
                String owner = h.owner().descriptorString();
                owner = owner.substring(1, owner.length() - 1);
                String o = owner;
                yield new Point("lambda", owner, h.methodName(), h.lookupDescriptor(), 1, false,
                        nth(code, i, x -> code.get(x) instanceof InvokeDynamicInstruction y && y.bootstrapArgs().size() >= 2
                                && y.bootstrapArgs().get(1) instanceof DirectMethodHandleDesc g && g.methodName().equals(h.methodName())
                                && g.owner().descriptorString().equals("L" + o + ";")
                                && g.lookupDescriptor().equals(h.lookupDescriptor())), false, i);
            }
            default -> null;
        };
    }

    private static boolean same(String[] a, String[] b) {
        return a != null && b != null && a[0].equals(b[0]) && a[1].equals(b[1]);
    }

    /** A constant as RGCT names it: type descriptor and text, as {@code Dig.constant} writes them; null for what it doesn't. */
    private static String[] constant(java.lang.constant.ConstantDesc v) {
        return switch (v) {
            case Integer x -> new String[] {"I", String.valueOf(x)};
            case Long x -> new String[] {"J", String.valueOf(x)};
            case Float x -> new String[] {"F", String.valueOf(x)};
            case Double x -> new String[] {"D", String.valueOf(x)};
            case String x -> x.contains("\t") || x.contains("\n") ? null : new String[] {"Ljava/lang/String;", x};
            case null, default -> null;
        };
    }

    /** How many elements before {@code at} {@code is} says are the same as it. */
    private static int nth(List<CodeElement> code, int at, java.util.function.IntPredicate is) {
        int n = 0;
        for (int i = 0; i < at; i++) {
            if (is.test(i)) {
                n++;
            }
        }
        return n;
    }
}
