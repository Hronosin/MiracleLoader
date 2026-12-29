package io.github.hronosin.miracle.opwgb.read;


import io.github.hronosin.miracle.opwgb.translate.Frames;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.CodeElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.ArrayLoadInstruction;
import java.lang.classfile.instruction.ArrayStoreInstruction;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.ConvertInstruction;
import java.lang.classfile.instruction.ExceptionCatch;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.LocalVariable;
import java.lang.classfile.instruction.LookupSwitchInstruction;
import java.lang.classfile.instruction.MonitorInstruction;
import java.lang.classfile.instruction.NewMultiArrayInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.NewPrimitiveArrayInstruction;
import java.lang.classfile.instruction.NewReferenceArrayInstruction;
import java.lang.classfile.instruction.OperatorInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.classfile.instruction.StackInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.classfile.instruction.TableSwitchInstruction;
import java.lang.classfile.instruction.ThrowInstruction;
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
 * a lambda made, an operation, an {@code instanceof}. The language is MixinExtras' (since 1.48, by
 * its grammar), but for what makes arrays ({@code new int[3]}, {@code new int[]{1, 2}}) and strings
 * joined with {@code +}; what matches is what matches there: a cast is a value of its own, boxing isn't.
 *
 * <p>The method's code is read back into trees of values (a stack, instruction by instruction, as
 * a decompiler starts, a jump's stack joined to the straight line's); each tree, and each statement (a store, a put, a comparison, a return),
 * is matched against the expression. What matches gives its "last" instruction, as MixinExtras
 * has it, or the {@code @(...)} parts' instead.
 */
public final class Expressions {

    private Expressions() {
    }

    // --- the language: what's parsed -----------------------------------------------------------------

    sealed interface Ex permits Wild, Lit, This, Super, Id, Member, CallEx, MRef, Bin, Unary, Assign, NewEx, Index, Target,
            Cast, InstanceOf, ClassEx, Return, Throw {
    }

    record Wild() implements Ex {
    }

    record Lit(Object value) implements Ex {
    }

    record This() implements Ex {
    }

    /** What {@code super.name(...)} is called on. */
    record Super() implements Ex {
    }

    record Id(String name) implements Ex {
    }

    record Member(Ex target, String name) implements Ex {
    }

    record CallEx(Ex target, String name, List<Ex> args) implements Ex {
    }

    /** {@code target::name}; {@code ::name} with no target; {@code Type::new}, the type an {@link Id}. */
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

    /** A type as an expression names it: a definition's or a primitive's name, {@code ?} any; {@code dims} of {@code []}. */
    record TypeName(String name, int dims) {
    }

    record Cast(TypeName type, Ex x) implements Ex {
    }

    record InstanceOf(Ex x, TypeName type) implements Ex {
    }

    record ClassEx(TypeName type) implements Ex {
    }

    record Return(Ex x) implements Ex {
    }

    record Throw(Ex x) implements Ex {
    }

    /** Parses an expression; throws {@link IllegalArgumentException} saying where it's not understood. */
    static Ex parse(String text) {
        Parser p = new Parser(text);
        Ex e = p.statement();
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

        /** The whole: a value, or a statement ({@code return x}, {@code throw x}, {@code a = b}). */
        Ex statement() {
            if (word("return")) {
                return new Return(expr());
            }
            if (word("throw")) {
                return new Throw(expr());
            }
            Ex left = expr();
            skip();
            if (i < s.length() && s.charAt(i) == '=' && (i + 1 >= s.length() || s.charAt(i + 1) != '=')) {
                i++;
                return new Assign(left, expr());
            }
            return left;
        }

        /** Eats {@code w} if it's the next name, whole. */
        boolean word(String w) {
            skip();
            int end = i + w.length();
            if (!s.startsWith(w, i) || end < s.length() && Character.isJavaIdentifierPart(s.charAt(end))) {
                return false;
            }
            i = end;
            return true;
        }

        // the operators as MixinExtras' grammar binds them, which is as Java does: | ^ &, == !=, instanceof,
        // < > <= >=, shifts, + -, * / %, casts and unary ones (since 1.48; bits bound tighter than comparisons before)
        Ex expr() {
            return bitOr();
        }

        Ex equality() {
            Ex left = typeTest();
            while (true) {
                skip();
                if (!s.startsWith("==", i) && !s.startsWith("!=", i)) {
                    return left;
                }
                String op = s.substring(i, i + 2);
                i += 2;
                left = new Bin(op, left, typeTest());
            }
        }

        Ex typeTest() {
            Ex left = relation();
            while (word("instanceof")) {
                left = new InstanceOf(left, type());
            }
            return left;
        }

        Ex relation() {
            Ex left = shift();
            while (true) {
                skip();
                if (i >= s.length() || "<>".indexOf(s.charAt(i)) < 0) {
                    return left;
                }
                String op = s.startsWith("=", i + 1) ? s.substring(i, i + 2) : s.substring(i, i + 1);
                i += op.length();
                left = new Bin(op, left, shift());
            }
        }

        /** A type's name, {@code ?} too, with its {@code []}s. */
        TypeName type() {
            String name = name();
            int dims = 0;
            while (true) {
                skip();
                int from = i;
                if (i < s.length() && s.charAt(i) == '[') {
                    i++;
                    skip();
                    if (i < s.length() && s.charAt(i) == ']') {
                        i++;
                        dims++;
                        continue;
                    }
                }
                i = from;
                return new TypeName(name, dims);
            }
        }

        /** A name, or {@code ?}: any. */
        String name() {
            skip();
            if (i < s.length() && s.charAt(i) == '?') {
                i++;
                return "?";
            }
            return ident();
        }

        /** Whether a value starts here: what tells a cast, {@code (T) x}, from parentheses. */
        boolean valueAhead() {
            skip();
            if (i >= s.length()) {
                return false;
            }
            char c = s.charAt(i);
            return Character.isJavaIdentifierStart(c) && !(s.startsWith("instanceof", i)
                    && (i + 10 >= s.length() || !Character.isJavaIdentifierPart(s.charAt(i + 10))))
                    || Character.isDigit(c) || "(@?'\"~-".indexOf(c) >= 0 || s.startsWith("::", i);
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
            Ex e = equality();
            while (peekOp("&")) {
                i++;
                e = new Bin("&", e, equality());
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
                return new Bin("^", unary(), new Lit(-1));       // as javac writes it
            }
            if (i < s.length() && s.charAt(i) == '(') {
                int from = i++;
                try {
                    TypeName type = type();
                    skip();
                    if (i < s.length() && s.charAt(i) == ')') {
                        i++;
                        if (valueAhead()) {
                            return new Cast(type, unary());
                        }
                    }
                } catch (IllegalArgumentException notAType) {
                    // parentheses, then
                }
                i = from;
            }
            return postfix(primary());
        }

        Ex postfix(Ex e) {
            while (true) {
                skip();
                if (s.startsWith("::", i)) {
                    i += 2;
                    e = new MRef(e, name());
                } else if (i < s.length() && s.charAt(i) == '.') {
                    i++;
                    String name = name();
                    if (name.equals("class") && e instanceof Id id) {
                        return new ClassEx(new TypeName(id.name(), 0));
                    }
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
                skip();
                if (i < s.length() && s.charAt(i) == '(') {
                    return new CallEx(null, "?", args());
                }
                return new Wild();
            }
            if (s.startsWith("::", i)) {
                i += 2;
                return new MRef(null, name());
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
            if (c == '\'' || c == '"') {
                StringBuilder text = new StringBuilder();
                for (i++; i < s.length() && s.charAt(i) != c; i++) {
                    if (s.charAt(i) == '\\' && i + 1 < s.length() && (s.charAt(i + 1) == c || s.charAt(i + 1) == '\\')) {
                        i++;
                    }
                    text.append(s.charAt(i));
                }
                if (i >= s.length()) {
                    throw new IllegalArgumentException("a string without its end");
                }
                i++;
                String body = text.toString();
                // a char is an int in the code; one letter may be either, as in MixinExtras
                return new Lit(c == '\'' && body.length() == 1 ? (Object) body.charAt(0) : body);
            }
            if (Character.isDigit(c) || c == '-' || c == '.') {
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
                    return new Lit(Double.parseDouble(num.substring(0, num.length() - 1)));
                }
                if (last == 'd' || num.contains(".") || num.contains("e")) {
                    return new Lit(Double.parseDouble(num.replaceFirst("[dD]$", "")));
                }
                return new Lit(Integer.decode(num));
            }
            String name = ident();
            switch (name) {
                case "this" -> {
                    return new This();
                }
                case "super" -> {
                    return new Super();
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
                    String type = name();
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
    record Def(List<String> methods, List<String> fields, List<String> types, List<Annotation> locals) {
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
        List<Annotation> locals = new ArrayList<>();
        for (AnnotationValue v : Dig.values(Dig.element(a, "local"))) {
            if (v instanceof AnnotationValue.OfAnnotation an) {
                locals.add(an.annotation());
            }
        }
        Def d = new Def(Dig.strings(Dig.element(a, "method")).stream().map(Dig::target).toList(),
                Dig.strings(Dig.element(a, "field")).stream().map(Dig::target).toList(), types, locals);
        out.merge(id, d, (x, y) -> new Def(both(x.methods(), y.methods()), both(x.fields(), y.fields()), both(x.types(), y.types()),
                both(x.locals(), y.locals())));         // one name defined twice is either
    }

    private static <T> List<T> both(List<T> a, List<T> b) {
        List<T> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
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

    /**
     * Every value and statement of the method's code, in the order their last instructions come.
     * The stack is followed through jumps forward (since 1.48): where two ways meet, a value both
     * brought is itself, and two different ones are a {@code merge}, which only {@code ?} matches.
     */
    static List<Node> read(MethodModel mm) {
        List<CodeElement> code = mm.code().orElseThrow().elementList();
        boolean isStatic = mm.flags().has(AccessFlag.STATIC);
        String self = mm.parent().map(c -> c.thisClass().asInternalName()).orElse("");
        ArrayDeque<Node> stack = new ArrayDeque<>();
        List<Node> all = new ArrayList<>();
        Map<Label, List<Node>> ahead = new IdentityHashMap<>();         // the stack a jump lands with, top first
        for (CodeElement e : code) {
            if (e instanceof ExceptionCatch c) {
                ahead.put(c.handler(), List.of(Node.of("caught", -1, List.of(), null, null, null, null, -1)));
            }
        }
        boolean alive = true;                                           // the straight line gets here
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
                    case ConstantInstruction c -> made = Node.of("lit", i, List.of(), null, null, letter(c.typeKind()), c.constantValue(), -1);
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
                    case NewObjectInstruction n -> made = Node.of("pending", i, List.of(), n.className().asInternalName(), null, null, null, -1);
                    case InvokeInstruction ii -> {
                        MethodTypeDesc t = ii.typeSymbol();
                        List<Node> args = popped(stack, t.parameterCount());
                        String owner = ii.owner().asInternalName();
                        if (ii.name().equalsString("<init>")) {
                            Node receiver = stack.pop();
                            if (receiver.kind().equals("pending")) {
                                Node object = Node.of("new", i, args, owner, "<init>", ii.type().stringValue(), null, receiver.at());
                                // the DUP's copy is what's left: the object made
                                if (!stack.isEmpty() && stack.peek() == receiver) {
                                    stack.pop();
                                    stack.push(object);
                                }
                                all.add(object);
                            }
                            break;
                        }
                        List<Node> kids = new ArrayList<>();
                        if (ii.opcode() != Opcode.INVOKESTATIC) {
                            kids.add(stack.pop());
                        }
                        kids.addAll(args);
                        if (boxes(owner, ii.name().stringValue(), ii.type().stringValue())) {
                            stack.push(kids.getFirst());        // boxed or unboxed, the same value, as in MixinExtras
                            break;
                        }
                        Node call = Node.of(ii.opcode() == Opcode.INVOKESPECIAL && !owner.equals(self) ? "super" : "call", i, kids, owner,
                                ii.name().stringValue(), ii.type().stringValue(), ii.opcode() == Opcode.INVOKESTATIC, -1);
                        if (t.returnType().descriptorString().equals("V")) {
                            all.add(call);
                        } else {
                            made = call;
                        }
                    }
                    case InvokeDynamicInstruction indy -> {
                        List<Node> args = popped(stack, indy.typeSymbol().parameterCount());
                        if (indy.bootstrapMethod().owner().descriptorString().equals("Ljava/lang/invoke/LambdaMetafactory;")
                                && indy.bootstrapArgs().size() >= 2 && indy.bootstrapArgs().get(1) instanceof DirectMethodHandleDesc impl) {
                            made = Node.of("lambda", i, args, impl.owner().descriptorString().substring(1).replace(";", ""),
                                    impl.methodName(), impl.lookupDescriptor(), impl.kind(), -1);
                        } else {
                            made = Node.of("unknown", i, args, null, null, null, null, -1);
                        }
                    }
                    case OperatorInstruction op -> {
                        String o = operator(op.opcode());
                        String type = letter(op.typeKind());
                        if (o == null) {
                            stack.clear();
                        } else if (o.startsWith("u")) {
                            made = Node.of("unary", i, List.of(stack.pop()), null, o.substring(1), type, null, -1);
                        } else if (o.equals("len")) {
                            made = Node.of("length", i, List.of(stack.pop()), null, null, "I", null, -1);
                        } else {
                            Node r = stack.pop();
                            Node l = stack.pop();
                            made = o.equals("cmp") ? Node.of("cmp", i, List.of(l, r), null, null, "I", null, -1)
                                    : Node.of("bin", i, List.of(l, r), null, o, type, null, -1);
                        }
                    }
                    case ConvertInstruction c -> made = Node.of("cast", i, List.of(stack.pop()), null, null,
                            c.toType().upperBound().descriptorString(), null, -1);
                    case ArrayLoadInstruction al -> {
                        Node idx = stack.pop();
                        Node arr = stack.pop();
                        made = Node.of("index", i, List.of(arr, idx), null, null, letter(al.typeKind()), null, -1);
                    }
                    case ArrayStoreInstruction as -> {
                        Node v = stack.pop();
                        Node idx = stack.pop();
                        Node arr = stack.pop();
                        all.add(Node.of("elementput", i, List.of(arr, idx, v), null, null, null, null, -1));
                    }
                    case NewPrimitiveArrayInstruction a -> made = Node.of("unknown", i, List.of(stack.pop()), null, null, null, null, -1);
                    case NewReferenceArrayInstruction a -> made = Node.of("unknown", i, List.of(stack.pop()), null, null, null, null, -1);
                    case NewMultiArrayInstruction a -> made = Node.of("unknown", i, popped(stack, a.dimensions()), null, null, null, null, -1);
                    case MonitorInstruction m -> stack.pop();
                    case TypeCheckInstruction tc -> made = Node.of(tc.opcode() == Opcode.CHECKCAST ? "cast" : "instanceof", i,
                            List.of(stack.pop()), null, null, tc.type().asSymbol().descriptorString(), null, -1);
                    case StackInstruction si -> shuffle(si.opcode(), stack, all);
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
                                all.add(Node.of("compare", i, x.kids(), null, cmp.substring(cmp.indexOf(':') + 1), null, null, -1));
                            } else {
                                Node zero = Node.of("lit", i, List.of(), null, null, null, cmp.contains("null") ? null : (Object) 0, -1);
                                all.add(Node.of("compare", i, List.of(x, zero), null, cmp.substring(cmp.indexOf(':') + 1), null, null, -1));
                            }
                        }
                        ahead.merge(br.target(), List.copyOf(stack), Expressions::merge);
                        if (cmp == null) {
                            stack.clear();
                            alive = false;
                        }
                    }
                    case TableSwitchInstruction sw -> {
                        stack.pop();
                        ahead.merge(sw.defaultTarget(), List.copyOf(stack), Expressions::merge);
                        sw.cases().forEach(c -> ahead.merge(c.target(), List.copyOf(stack), Expressions::merge));
                        stack.clear();
                        alive = false;
                    }
                    case LookupSwitchInstruction sw -> {
                        stack.pop();
                        ahead.merge(sw.defaultTarget(), List.copyOf(stack), Expressions::merge);
                        sw.cases().forEach(c -> ahead.merge(c.target(), List.copyOf(stack), Expressions::merge));
                        stack.clear();
                        alive = false;
                    }
                    case ReturnInstruction r -> {
                        if (r.typeKind() != TypeKind.VOID) {
                            all.add(Node.of("return", i, List.of(stack.pop()), null, null, null, null, -1));
                        }
                        stack.clear();
                        alive = false;
                    }
                    case ThrowInstruction t -> {
                        all.add(Node.of("throw", i, List.of(stack.pop()), null, null, null, null, -1));
                        stack.clear();
                        alive = false;
                    }
                    case LabelTarget lt -> {
                        List<Node> landed = ahead.get(lt.label());
                        if (landed != null) {
                            List<Node> now = alive ? merge(landed, List.copyOf(stack)) : landed;
                            stack.clear();
                            stack.addAll(now);
                            alive = true;
                        }
                    }
                    default -> {
                    }
                }
            } catch (java.util.NoSuchElementException empty) {
                stack.clear();                  // a stack this reading can't follow (a jump back's)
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

    /** The {@code n} values on top, in the order they were pushed. */
    private static List<Node> popped(Deque<Node> stack, int n) {
        List<Node> out = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            out.addFirst(stack.pop());
        }
        return out;
    }

    /** Two ways' stacks where they meet: the same value where both brought it, else a {@code merge}. */
    private static List<Node> merge(List<Node> a, List<Node> b) {
        if (a.size() != b.size()) {
            return List.of();                   // not a stack this reading follows
        }
        List<Node> out = new ArrayList<>();
        for (int k = 0; k < a.size(); k++) {
            Node x = a.get(k);
            Node y = b.get(k);
            // as early as the earliest of them; no instruction of its own, so nothing is hooked there
            out.add(x == y ? x : new Node("merge", -1, Math.min(x.from(), y.from()), List.of(), null, null,
                    wide(x) || wide(y) ? "J" : x.desc(), null, -1));
        }
        return out;
    }

    /** A long or a double: two places on the JVM's stack, one here. */
    private static boolean wide(Node n) {
        String d = n.desc();
        if (d == null) {
            return false;
        }
        d = d.substring(d.indexOf(')') + 1);
        return d.equals("J") || d.equals("D");
    }

    /** The instructions that copy, drop and swap what's on the stack, values as they are. */
    private static void shuffle(Opcode op, Deque<Node> stack, List<Node> all) {
        switch (op) {
            case DUP -> stack.push(stack.element());
            case POP, POP2 -> {
                Node x = stack.pop();
                if (op == Opcode.POP2 && !wide(x)) {
                    stack.pop();
                }
            }
            case SWAP -> {
                Node top = stack.pop();
                Node under = stack.pop();
                stack.push(top);
                stack.push(under);
            }
            default -> {
                // DUP_X1, DUP_X2, DUP2, DUP2_X1, DUP2_X2: copy the top one or two, under what's below them
                boolean two = op == Opcode.DUP2 || op == Opcode.DUP2_X1 || op == Opcode.DUP2_X2;
                int under = op == Opcode.DUP2 ? 0 : op == Opcode.DUP_X1 || op == Opcode.DUP2_X1 ? 1 : 2;
                List<Node> top = popped(stack, two && !wide(stack.element()) ? 2 : 1);
                List<Node> below = under == 0 ? List.of() : popped(stack, under == 2 && !wide(stack.element()) ? 2 : 1);
                top.forEach(stack::push);
                below.forEach(stack::push);
                top.forEach(stack::push);
            }
        }
    }

    /** A primitive boxed by its class's {@code valueOf}, or unboxed. */
    private static boolean boxes(String owner, String name, String desc) {
        String[] box = switch (owner) {
            case "java/lang/Boolean" -> new String[] {"booleanValue", "Z"};
            case "java/lang/Character" -> new String[] {"charValue", "C"};
            case "java/lang/Byte" -> new String[] {"byteValue", "B"};
            case "java/lang/Short" -> new String[] {"shortValue", "S"};
            case "java/lang/Integer" -> new String[] {"intValue", "I"};
            case "java/lang/Float" -> new String[] {"floatValue", "F"};
            case "java/lang/Long" -> new String[] {"longValue", "J"};
            case "java/lang/Double" -> new String[] {"doubleValue", "D"};
            default -> null;
        };
        return box != null && (name.equals(box[0]) || name.equals("valueOf") && desc.startsWith("(" + box[1] + ")"));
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
            case Return x -> compared(x.x(), false);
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

    /** What a value isn't: a statement, or a comparison (which only its own expression is). */
    private static final List<String> STATEMENTS = List.of("store", "put", "elementput", "compare", "return", "throw");

    private static boolean all(List<Ex> want, List<Node> have, Map<String, Def> defs, Locals locals, List<Node> targets) {
        if (want.size() != have.size()) {
            return false;
        }
        for (int a = 0; a < want.size(); a++) {
            if (!matches(want.get(a), have.get(a), defs, locals, targets)) {
                return false;
            }
        }
        return true;
    }

    /** Whether a type, by its descriptor, is the one named. */
    private static boolean typeIs(TypeName want, String desc, Map<String, Def> defs) {
        for (int k = 0; k < want.dims(); k++) {
            if (!desc.startsWith("[")) {
                return false;
            }
            desc = desc.substring(1);
        }
        String primitive = switch (want.name()) {
            case "byte" -> "B";
            case "char" -> "C";
            case "double" -> "D";
            case "float" -> "F";
            case "int" -> "I";
            case "long" -> "J";
            case "short" -> "S";
            default -> null;
        };
        Def d = defs.get(want.name());
        return want.name().equals("?") || desc.equals(primitive) || d != null && d.types().contains(desc);
    }

    private static boolean matches(Ex ex, Node n, Map<String, Def> defs, Locals locals, List<Node> targets) {
        int before = targets.size();
        boolean yes = matching(ex, n, defs, locals, targets);
        while (!yes && targets.size() > before) {
            targets.removeLast();               // what a part that didn't match after all had targeted
        }
        return yes;
    }

    private static boolean matching(Ex ex, Node n, Map<String, Def> defs, Locals locals, List<Node> targets) {
        switch (ex) {
            case Target t -> {
                if (!matches(t.inner(), n, defs, locals, targets)) {
                    return false;
                }
                targets.add(n);
                return n.at() >= 0;             // a merge has no instruction to be at
            }
            case Wild w -> {
                return !STATEMENTS.contains(n.kind());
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
                if (want instanceof Character c) {
                    return v.equals((int) c) || v.equals(String.valueOf(c));
                }
                if (want instanceof Number a && v instanceof Number b) {
                    // as MixinExtras has it: 2 is an int or a long, 0.2 a float or a double written so
                    boolean whole = a instanceof Integer || a instanceof Long;
                    return whole ? (b instanceof Integer || b instanceof Long) && a.longValue() == b.longValue()
                            : (b instanceof Float || b instanceof Double) && String.valueOf(a.doubleValue()).equals(b.toString());
                }
                return want.equals(v);
            }
            case This t -> {
                return n.kind().equals("this");
            }
            case Super t -> {
                return false;                   // only what super.name(...) is called on
            }
            case Id id -> {
                Def d = defs.get(id.name());
                if (d == null) {
                    return false;
                }
                if (n.kind().equals("local")) {
                    return d.locals().stream().anyMatch(l -> locals.named(l, n.slot(), n.at()));
                }
                return n.kind().equals("field") && n.kids().isEmpty() && fieldIs(d, n);     // a static one
            }
            case Member mb -> {
                if ((mb.name().equals("length") || mb.name().equals("?")) && n.kind().equals("length")) {
                    return matches(mb.target(), n.kids().getFirst(), defs, locals, targets);
                }
                return n.kind().equals("field") && n.kids().size() == 1 && fieldNamed(mb.name(), n, defs)
                        && matches(mb.target(), n.kids().getFirst(), defs, locals, targets);
            }
            case CallEx c -> {
                boolean isStatic = Boolean.TRUE.equals(n.value());
                boolean ofSuper = c.target() instanceof Super;
                if (!n.kind().equals(ofSuper ? "super" : "call") || isStatic != (c.target() == null) || !methodNamed(c.name(), n, defs)) {
                    return false;               // name(...) is a static one, x.name(...) never is, as in MixinExtras
                }
                return (isStatic || ofSuper || matches(c.target(), n.kids().getFirst(), defs, locals, targets))
                        && all(c.args(), n.kids().subList(isStatic ? 0 : 1, n.kids().size()), defs, locals, targets);
            }
            case MRef r -> {
                if (!n.kind().equals("lambda")) {
                    return false;
                }
                boolean made = n.name().equals("<init>");
                if (r.name().equals("new")) {
                    return made && n.kids().isEmpty() && r.target() instanceof Id id && typeIs(new TypeName(id.name(), 0), "L" + n.owner() + ";", defs);
                }
                if (made || !methodNamed(r.name(), n, defs)) {
                    return false;
                }
                boolean isStatic = n.value() == DirectMethodHandleDesc.Kind.STATIC || n.value() == DirectMethodHandleDesc.Kind.INTERFACE_STATIC;
                boolean bound = !isStatic && !n.kids().isEmpty();
                return r.target() == null ? !bound : bound && matches(r.target(), n.kids().getFirst(), defs, locals, targets);
            }
            case Bin b -> {
                if (COMPARISONS.contains(b.op())) {
                    // a comparison: the code may test its inverse (javac jumps on the opposite)
                    if (!n.kind().equals("compare") || !(n.name().equals(b.op()) || n.name().equals(inverse(b.op())))) {
                        return false;
                    }
                } else if (!n.kind().equals("bin") || !n.name().equals(b.op())) {
                    return false;
                }
                return all(List.of(b.left(), b.right()), n.kids(), defs, locals, targets);
            }
            case Unary u -> {
                return n.kind().equals("unary") && n.name().equals(u.op()) && matches(u.x(), n.kids().getFirst(), defs, locals, targets);
            }
            case Cast c -> {
                return n.kind().equals("cast") && typeIs(c.type(), n.desc(), defs) && matches(c.x(), n.kids().getFirst(), defs, locals, targets);
            }
            case InstanceOf t -> {
                return n.kind().equals("instanceof") && typeIs(t.type(), n.desc(), defs)
                        && matches(t.x(), n.kids().getFirst(), defs, locals, targets);
            }
            case ClassEx c -> {
                return n.kind().equals("lit") && n.value() instanceof java.lang.constant.ClassDesc d && typeIs(c.type(), d.descriptorString(), defs);
            }
            case Return r -> {
                return n.kind().equals("return") && matches(r.x(), n.kids().getFirst(), defs, locals, targets);
            }
            case Throw t -> {
                return n.kind().equals("throw") && matches(t.x(), n.kids().getFirst(), defs, locals, targets);
            }
            case Assign as -> {
                return switch (as.to()) {
                    case Id id -> {
                        Def d = defs.get(id.name());
                        yield d != null && (n.kind().equals("store") && d.locals().stream().anyMatch(l -> locals.named(l, n.slot(), n.at() + 1))
                                || n.kind().equals("put") && n.kids().size() == 1 && fieldIs(d, n))
                                && matches(as.value(), n.kids().getFirst(), defs, locals, targets);
                    }
                    case Wild w -> (n.kind().equals("store") || n.kind().equals("put") && n.kids().size() == 1)
                            && matches(as.value(), n.kids().getFirst(), defs, locals, targets);
                    case Member mb -> n.kind().equals("put") && n.kids().size() == 2 && fieldNamed(mb.name(), n, defs)
                            && all(List.of(mb.target(), as.value()), n.kids(), defs, locals, targets);
                    case Index ix -> n.kind().equals("elementput")
                            && all(List.of(ix.array(), ix.index(), as.value()), n.kids(), defs, locals, targets);
                    default -> false;
                };
            }
            case NewEx ne -> {
                return n.kind().equals("new") && typeIs(new TypeName(ne.type(), 0), "L" + n.owner() + ";", defs)
                        && all(ne.args(), n.kids(), defs, locals, targets);
            }
            case Index ix -> {
                return n.kind().equals("index") && all(List.of(ix.array(), ix.index()), n.kids(), defs, locals, targets);
            }
        }
    }

    private static boolean fieldNamed(String name, Node n, Map<String, Def> defs) {
        return name.equals("?") || defs.get(name) != null && fieldIs(defs.get(name), n);
    }

    private static boolean methodNamed(String name, Node n, Map<String, Def> defs) {
        return name.equals("?") || defs.get(name) != null && methodIs(defs.get(name), n);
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
        return d.fields().stream().anyMatch(f -> f.equals(plain + ":" + n.desc()) || f.equals(plain)
                || f.equals(n.name()) || f.equals(n.name() + ":" + n.desc()));
    }

    private static boolean methodIs(Def d, Node n) {
        String plain = "L" + n.owner() + ";" + n.name();
        return d.methods().stream().anyMatch(m -> m.equals(plain + n.desc()) || m.equals(plain)
                || m.equals(n.name()) || m.equals(n.name() + n.desc()));
    }

    /** The method's table of locals, for a {@code @Definition}'s {@code local}. */
    private static final class Locals {
        private final List<int[]> ranges = new ArrayList<>();      // from, to, slot
        private final List<String[]> names = new ArrayList<>();    // name, descriptor
        private final MethodModel method;
        private final Map<Integer, List<Frames.Var>> frames = new HashMap<>();

        Locals(MethodModel mm) {
            method = mm;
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

        /**
         * Whether the local in {@code slot} at {@code at} is the one the {@code @Local} means: by its
         * type and name, index or ordinal, else the only one of its type there, as Mixin finds it
         * (since 1.48; before, any of its type).
         */
        boolean named(Annotation local, int slot, int at) {
            List<String> wanted = Dig.strings(Dig.element(local, "name"));
            String type = null;
            if (Dig.element(local, "type") instanceof AnnotationValue.OfClass k) {
                type = k.classSymbol().descriptorString();
            }
            if (type == null) {
                String[] it = at(slot, at);
                return it != null && wanted.contains(it[0]);
            }
            List<Frames.Var> frame = frames.computeIfAbsent(at, k -> {
                List<Frames.Var> f = Frames.at(method, k);
                return f == null ? List.of() : f;
            });
            Frames.Var v = Frames.pick(frame, new Frames.Ask(type, Dig.intValue(Dig.element(local, "ordinal"), -1),
                    Dig.intValue(Dig.element(local, "index"), -1), wanted, Dig.boolValue(Dig.element(local, "argsOnly"))));
            return v != null && v.slot() == slot;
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
        for (int k = targets.size() - 1; k > 0; k--) {
            if (targets.get(k).at() == targets.get(k - 1).at()) {
                targets.remove(k);              // matched twice over, still one place
            }
        }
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

    /** The instruction that's element {@code i} of {@code tm}, as RGCT names it; null when it doesn't. */
    public static Point at(MethodModel tm, int i) {
        return direct(i, tm);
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
            case "operation" -> p.values() == 1 ? "Rgct.negation(\"" + p.desc().charAt(1) + "\")" : "Rgct.operation(\"" + p.name() + "\", \"" + p.desc().charAt(1) + "\")";
            case "instanceof" -> "Rgct.instanceOf(\"" + o + "\")";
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
            case "elementput" -> "an array's element set";
            case "cast" -> "a cast (" + n.desc() + ")";
            case "merge" -> "a value the code makes in one of several ways";
            default -> "a " + n.kind();
        };
    }

    private static final List<String> BINARY = List.of("+", "-", "*", "/", "%", "<<", ">>", ">>>", "&", "|", "^");

    private static String letter(TypeKind k) {
        return switch (k) {
            case LONG -> "J";
            case FLOAT -> "F";
            case DOUBLE -> "D";
            case REFERENCE -> "Ljava/lang/Object;";
            default -> "I";
        };
    }

    /** The point the instruction at {@code i} is, when RGCT names it: a call, a field, a constant, a store, a lambda, an operation. */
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
            case OperatorInstruction o when BINARY.contains(String.valueOf(operator(o.opcode()))) -> {
                String op = operator(o.opcode());
                String type = letter(o.typeKind());
                yield new Point("operation", "-", op, "(" + type + (op.startsWith("<") || op.startsWith(">") ? "I" : type) + ")" + type, 2, false,
                        nth(code, i, x -> code.get(x) instanceof OperatorInstruction y && y.opcode() == o.opcode()), false, i);
            }
            case LoadInstruction l -> beforeLoad(mm, i);
            case OperatorInstruction o when "u-".equals(operator(o.opcode())) -> new Point("operation", "-", "-",
                    "(" + letter(o.typeKind()) + ")" + letter(o.typeKind()), 1, false,
                    nth(code, i, x -> code.get(x) instanceof OperatorInstruction y && y.opcode() == o.opcode()), false, i);
            case TypeCheckInstruction tc when tc.opcode() == Opcode.INSTANCEOF -> {
                String type = tc.type().asInternalName();
                yield new Point("instanceof", type, "instanceof", "(Ljava/lang/Object;)Z", 1, false,
                        nth(code, i, x -> code.get(x) instanceof TypeCheckInstruction y && y.opcode() == Opcode.INSTANCEOF
                                && y.type().asInternalName().equals(type)), false, i);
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
