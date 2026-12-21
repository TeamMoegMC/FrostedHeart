package com.teammoeg.chorda.kscript;

import static com.teammoeg.chorda.kscript.ScriptValues.*;
import java.util.*;
import java.util.regex.Pattern;
import com.teammoeg.chorda.math.evaluator.Evaluator;
import net.minecraft.nbt.*;

/** Expression compiler. Compiled nodes carry no player state. */
public final class ScriptExpression {
    public interface Expr {
        Tag compute(ScriptEnvironment vars);
        default Tag eval(ScriptEnvironment vars) {
            return vars instanceof ScriptProgram.Frame frame ? frame.evaluate(this) : compute(vars);
        }
    }
    private static final Pattern TOKEN = Pattern.compile(
        "\\s*(?:([\\p{L}_$][\\p{L}\\p{N}_$]*)|(0[xX][0-9a-fA-F]+|(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?)|"
        + "('(?:\\\\.|[^'\\\\])*'|\"(?:\\\\.|[^\"\\\\])*\")|//[^\r\n]*|/\\*(?s:.*?)(?:\\*/|\\z)|"
        + ">>>=|>>>|<<=|>>=|\\*\\*=|&&=|\\|\\|=|\\?\\?=|===|!==|=>|==|!=|<=|>=|&&|\\|\\||"
        + "\\?\\?|\\?\\.(?!\\d)|\\+\\+|--|\\*\\*|<<|>>|[+*/%&|^-]=|.)");
    private static final List<List<String>> OPS = List.of(List.of("??","||"), List.of("&&"),
        List.of("|"), List.of("^"), List.of("&"), List.of("==","!=","===","!=="),
        List.of("<",">","<=",">=","in","instanceof"), List.of("<<",">>",">>>"),
        List.of("+","-"), List.of("*","/","%"), List.of("**"));
    private static final Set<String> ASSIGN = Set.of("=", "+=", "-=", "*=", "/=", "%=", "**=",
            "&=", "|=", "^=", "<<=", ">>=", ">>>=", "&&=", "||=", "??=");
    private final List<String> tokens = new ArrayList<>();
    private final List<Integer> lines = new ArrayList<>();
    final List<ScriptProgram> programs = new ArrayList<>();
    final List<Expr> expressions = new ArrayList<>();
    final IdentityHashMap<Expr, Integer> ids = new IdentityHashMap<>();

    Expr track(Expr expression) {
        ids.put(expression, expressions.size());
        expressions.add(expression);
        return expression;
    }

    boolean mentions(String name) { return tokens.contains(name); }

    String signature() {
        var out = new StringBuilder();
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            if (i > 0 && !lines.get(i).equals(lines.get(i - 1))) out.append('\n');
            out.append(token.length()).append(':').append(token);
        }
        return out.toString();
    }

    int pos;

    ScriptExpression(String source) {
        var matcher = TOKEN.matcher(source.stripTrailing());
        int line = 0;
        while (matcher.find()) {
            String raw = matcher.group();
            line += (int) raw.chars().filter(c -> c == 10).count();
            String token = raw.stripLeading();
            if (token.startsWith("//")) continue;
            if (token.startsWith("/*")) {
                if (token.length() < 4 || !token.endsWith("*/")) throw new IllegalArgumentException("Unclosed comment");
                continue;
            }
            tokens.add(token);
            lines.add(line);
        }
    }

    private static final Map<String, Expr> CACHE = new LinkedHashMap<>(128, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Expr> entry) { return size() > 512; }
    };

    public static synchronized Expr compile(String source) {
        return CACHE.computeIfAbsent(source, ScriptExpression::parse);
    }

    private static Expr parse(String source) {
        var parser = new ScriptExpression(source);
        Expr result = parser.sequence();
        parser.requireEnd();
        return result;
    }

    public static void assign(ScriptEnvironment vars, String path, Tag value) {
        assign(vars.getExecutionData(), path(vars, path), value, vars.variableMemoryLimit());
    }

    /** Resolve computed keys once before handing a write to the host. */
    public static List<String> path(ScriptEnvironment vars, String path) {
        var parser = new ScriptExpression(path);
        var keys = new ArrayList<String>();
        keys.add(parser.identifier());
        while (!parser.peek().isEmpty()) keys.add(text(parser.property().eval(vars)));
        return keys;
    }

    public static void assign(Tag parent, List<String> keys, Tag value) {
        assign(parent, keys, value, 0);
    }

    static void assign(Tag parent, List<String> keys, Tag value, int limit) {
        if (keys.isEmpty()) throw new IllegalArgumentException("Cannot replace a scope");
        for (int i = 0; i < keys.size() - 1; i++) {
            String key = keys.get(i);
            Tag child = read(parent, key);
            if (empty(child)) {
                child = new CompoundTag();
                write(parent, key, child, limit);
            }
            parent = child;
        }
        write(parent, keys.get(keys.size() - 1), value == null ? nil() : value.copy(), limit);
    }

    private void requireEnd() {
        if (pos != tokens.size()) throw new IllegalArgumentException("Unexpected " + peek());
    }
    int line() { return lines.isEmpty() ? 0 : lines.get(Math.min(pos, lines.size() - 1)); }
    boolean newLine() { return pos > 0 && line() > lines.get(pos - 1); }
    String slice(int start) { return String.join("", tokens.subList(start, pos)); }

    String peek() { return pos < tokens.size() ? tokens.get(pos) : ""; }
    boolean eat(String token) {
        if (!peek().equals(token)) return false;
        pos++;
        return true;
    }
    void require(String token) {
        if (!eat(token)) throw new IllegalArgumentException("Expected " + token + " near " + peek());
    }
    String identifier() {
        if (peek().isEmpty() || !Character.isJavaIdentifierStart(peek().charAt(0)))
            throw new IllegalArgumentException("Expected identifier near " + peek());
        return tokens.get(pos++);
    }

    Expr sequence() {
        Expr result = expr(0);
        while (eat(",")) {
            Expr previous = result, next = expr(0);
            result = track(vars -> { previous.eval(vars); return next.eval(vars); });
        }
        return result;
    }

    Expr expr(int level) {
        if (level == 0 && arrowAhead()) {
            var params = peek().equals("(") ? parameters() : List.of(identifier());
            require("=>");
            return track(ScriptProgram.function(this, params, !peek().equals("{")));
        }
        if (level == OPS.size()) return atom();
        int start = pos;
        Expr left = expr(level + 1);
        while (OPS.get(level).contains(peek())) {
            String op = tokens.get(pos++);
            Expr a = left, b = expr(op.equals("**") ? level : level + 1);
            if (op.equals("??") && containsTopLevel(start, "&&", "||"))
                throw new IllegalArgumentException("Parenthesize && or || when mixing with ??");
            if (op.equals("||") && containsTopLevel(start, "??", "??"))
                throw new IllegalArgumentException("Parenthesize ?? when mixing with ||");
            if (op.equals("instanceof") && b instanceof Variable v && Set.of("Array","Object","Function","String","Number").contains(v.name)) {
                left = track(vars -> bool(ScriptBuiltins.instanceOf(a.eval(vars), v.name)));
                continue;
            }
            left = track(vars -> {
                Tag x = a.eval(vars);
                if (shortCircuit(op, x)) return x;
                Tag y = b.eval(vars);
                return logical(op) ? y : binary(op, x, y);
            });
        }
        if (level == 0) {
            if (eat("?")) {
                Expr test = left, yes = expr(0);
                require(":");
                Expr no = expr(0);
                return track(vars -> truth(test.eval(vars)) ? yes.eval(vars) : no.eval(vars));
            }
            if (ASSIGN.contains(peek())) {
                String op = tokens.get(pos++);
                return update(left, op, expr(0), false);
            }
        }
        return left;
    }

    private boolean containsTopLevel(int start, String first, String second) {
        int depth = 0;
        for (int i = start; i < pos; i++) {
            String token = tokens.get(i);
            switch (token) {
                case "(", "[", "{" -> depth++;
                case ")", "]", "}" -> depth--;
                default -> {
                    if (depth == 0 && (token.equals(first) || token.equals(second))) return true;
                }
            }
        }
        return false;
    }

    private static boolean logical(String op) {
        return op.equals("&&") || op.equals("||") || op.equals("??");
    }

    private static boolean shortCircuit(String op, Tag x) {
        return switch (op) {
            case "&&" -> !truth(x);
            case "||" -> truth(x);
            case "??" -> !empty(x);
            default -> false;
        };
    }

    private record Variable(String name) implements Expr {
        public Tag compute(ScriptEnvironment vars) {
            return Evaluator.constants.containsKey(name) ? num(Evaluator.constants.get(name)) : vars.resolve(name);
        }
    }

    private record Member(Expr parent, Expr key, boolean optional) implements Expr {
        public Tag compute(ScriptEnvironment vars) {
            Tag object = parent.eval(vars);
            return optional && empty(object) ? nil() : vars.property(object, text(key.eval(vars)));
        }
    }

    // Freeze computed keys before the RHS, including across suspension in a function call.
    private Expr update(Expr target, String operator, Expr rhs, boolean postfix) {
        List<Expr> keys = new ArrayList<>();
        Expr root = target;
        while (root instanceof Member member && !member.optional) {
            keys.add(0, member.key);
            root = member.parent;
        }
        if (!(root instanceof Variable var)) throw new IllegalArgumentException("Invalid assignment target");
        Expr path = track(vars -> {
            var out = new StringBuilder(var.name);
            for (Expr key : keys)
                out.append("['").append(text(key.eval(vars)).replace("\\", "\\\\").replace("'", "\\'")).append("']");
            return StringTag.valueOf(out.toString());
        });
        String op = operator.substring(0, operator.length() - 1);
        return track(vars -> {
            String name = path.eval(vars).getAsString();
            Tag before = op.isEmpty() ? null : target.eval(vars);
            if (shortCircuit(op, before)) return before;
            Tag after;
            if (rhs == null) after = num(number(before) + (op.equals("+") ? 1 : -1));
            else if (op.isEmpty() || logical(op)) after = rhs.eval(vars);
            else after = binary(op, before, rhs.eval(vars));
            if (vars instanceof ScriptProgram.Frame frame) frame.assign(name, after);
            else assign(vars, name, after);
            return postfix ? num(number(before)) : after;
        });
    }

    Expr property() { return track(propertyKey()); }

    private record Field(String name) implements Expr {
        public Tag compute(ScriptEnvironment vars) { return StringTag.valueOf(name); }
    }

    private Expr propertyKey() {
        if (eat(".")) {
            String key = identifier();
            return new Field(key);
        }
        require("[");
        Expr index = sequence();
        require("]");
        return vars -> StringTag.valueOf(text(index.eval(vars)));
    }

    private boolean quoted() { return peek().startsWith("'") || peek().startsWith("\""); }
    private String string() {
        String token = tokens.get(pos++);
        int end = token.length() - 1;
        var result = new StringBuilder();
        for (int i = 1; i < end; i++) {
            char c = token.charAt(i);
            if (c != '\\') {
                result.append(c);
                continue;
            }
            char escape = token.charAt(++i);
            if (escape == 'x' || escape == 'u') {
                boolean braces = escape == 'u' && token.charAt(i + 1) == '{';
                int start = i + (braces ? 2 : 1);
                int stop = braces ? token.indexOf('}', start) : start + (escape == 'x' ? 2 : 4);
                if (stop <= start || stop > end) throw new IllegalArgumentException("Invalid character escape");
                result.appendCodePoint(Integer.parseInt(token, start, stop, 16));
                i = braces ? stop : stop - 1;
            } else result.append(switch (escape) {
                case 'n' -> '\n';
                case 'r' -> '\r';
                case 'b' -> '\b';
                case 'f' -> '\f';
                case 't' -> '\t';
                case 'v' -> (char) 11;
                case '0' -> (char) 0;
                default -> escape;
            });
        }
        return result.toString();
    }

    private boolean arrowAhead() {
        if (pos + 1 >= tokens.size()) return false;
        if (!peek().equals("(")) return tokens.get(pos + 1).equals("=>");
        int i = pos + 1;
        while (i < tokens.size() && !tokens.get(i).equals(")")) {
            if (!Character.isJavaIdentifierStart(tokens.get(i).charAt(0))) return false;
            i++;
            if (i < tokens.size() && tokens.get(i).equals(",")) i++;
        }
        return i + 1 < tokens.size() && tokens.get(i + 1).equals("=>");
    }

    List<String> parameters() {
        require("(");
        var names = new ArrayList<String>();
        if (!eat(")")) {
            do {
                String name = identifier();
                if (names.contains(name)) throw new IllegalArgumentException("Duplicate parameter " + name);
                names.add(name);
            } while (eat(","));
            require(")");
        }
        return List.copyOf(names);
    }

    record Call(Expr target, String name, List<Expr> arguments, boolean optional) implements Expr {
        @Override public Tag compute(ScriptEnvironment vars) {
            Tag value = target.eval(vars);
            if (optional && empty(value)) return nil();
            var args = arguments.stream().map(arg -> arg.eval(vars)).toList();
            if (value instanceof ScriptProgram.Function fn) return fn.invoke(this, args);
            if (name != null) return vars.call(name, args);
            throw new IllegalArgumentException("Value is not callable");
        }
    }

    record MethodCall(Expr receiver, Expr key, List<Expr> arguments, boolean optional) implements Expr {
        @Override public Tag compute(ScriptEnvironment vars) {
            Tag target = receiver.eval(vars);
            if (optional && empty(target)) return nil();
            if (empty(target)) throw new IllegalArgumentException("Cannot call a method on null");
            String name = text(key.eval(vars));
            var args = arguments.stream().map(arg -> arg.eval(vars)).toList();
            if (target instanceof ListTag list && !name.isEmpty() && Character.isDigit(name.charAt(0))
                    && read(list, name) instanceof ScriptProgram.Function element) return element.invoke(this, args);
            if (target instanceof ListTag list && (!name.equals("sort") || !args.isEmpty()) && ScriptArrays.callback(name) != null)
                return ScriptArrays.callback(name).invoke(this, ScriptArrays.callbackArgs(list, name, args));
            if (target instanceof CompoundTag obj && obj.get(name) instanceof ScriptProgram.Function fn)
                return fn.invoke(this, args);
            return vars.callMethod(target, name, args);
        }
    }

    Expr atom() { return track(parseAtom()); }

    private Expr parseAtom() {
        Expr value;
        if (eat("++")) return update(atom(), "++", null, false);
        if (eat("--")) return update(atom(), "--", null, false);
        if (eat("delete")) {
            Expr operand = atom();
            return vars -> {
                if (operand instanceof Member m) {
                    Tag parent = m.parent.eval(vars);
                    if (m.optional && empty(parent)) return bool(true);
                    return bool(ScriptValues.delete(parent, text(m.key.eval(vars))));
                }
                operand.eval(vars);
                return bool(!(operand instanceof Variable));
            };
        }
        if (Set.of("!", "~", "+", "-", "typeof", "void").contains(peek())) {
            String op = tokens.get(pos++);
            Expr operand = atom();
            if (peek().equals("**")) throw new IllegalArgumentException("Parenthesize unary operand of **");
            return vars -> {
                Tag x = operand.eval(vars);
                return switch (op) {
                    case "!" -> bool(!truth(x));
                    case "~" -> num(~int32(x));
                    case "+" -> num(number(x));
                    case "-" -> num(-number(x));
                    case "typeof" -> StringTag.valueOf(type(x));
                    default -> nil();
                };
            };
        }
        if (eat("function")) {
            value = ScriptProgram.function(this, parameters(), false);
        } else if (eat("(")) {
            value = sequence();
            require(")");
        } else if (eat("[")) {
            List<Expr> elements = new ArrayList<>();
            while (!eat("]")) {
                if (eat(",")) elements.add(null);
                else {
                    elements.add(expr(0));
                    if (!eat(",")) { require("]"); break; }
                }
            }
            value = vars -> {
                var result = new ListTag();
                for (Expr element : elements) result.add(element == null ? new CompoundTag() : wrap(element.eval(vars)));
                return result;
            };
        } else if (eat("{")) {
            Map<String, Expr> fields = new LinkedHashMap<>();
            if (!eat("}")) {
                do {
                    String key = quoted() ? string() : identifier();
                    require(":");
                    fields.put(key, expr(0));
                } while (eat(","));
                require("}");
            }
            value = vars -> {
                var result = new CompoundTag();
                fields.forEach((key, field) -> {
                    Tag v = field.eval(vars);
                    result.put(key, v == null ? nil() : v);
                });
                return result;
            };
        } else if (quoted()) {
            String literal = string();
            value = vars -> StringTag.valueOf(literal);
        } else if (!peek().isEmpty() && (Character.isDigit(peek().charAt(0)) || peek().startsWith("."))) {
            String token = tokens.get(pos++);
            double n = token.startsWith("0x") || token.startsWith("0X")
                    ? new java.math.BigInteger(token.substring(2), 16).doubleValue() : Double.parseDouble(token);
            value = vars -> num(n);
        } else {
            String name = identifier();
            if (eat("(")) value = builtin(name, arguments(")"));
            else value = switch (name) {
                case "null" -> vars -> nil();
                case "true", "false" -> vars -> bool(name.equals("true"));
                case "NaN" -> vars -> num(Double.NaN);
                case "Infinity" -> vars -> num(Double.POSITIVE_INFINITY);
                default -> new Variable(name);
            };
        }
        boolean optional = false;
        while (Set.of(".", "[", "(", "?.").contains(peek())) {
            boolean chain = eat("?.");
            optional |= chain;
            Expr parent = track(value);
            if (eat("(")) {
                value = new Call(parent, null, arguments(")"), optional);
                continue;
            }
            Expr key;
            if (chain && !peek().equals("[")) {
                String field = identifier();
                key = track(vars -> StringTag.valueOf(field));
            } else key = property();
            String builtin = parent instanceof Variable v ? v.name : "";
            if (peek().equals("?.") && pos + 1 < tokens.size() && tokens.get(pos + 1).equals("(")) {
                pos += 2;
                value = new Call(track(new Member(parent, key, optional)), null, arguments(")"), true);
                optional = true;
            } else if (eat("(")) {
                var args = arguments(")");
                if (builtin.equals("Array") && args.size() >= 2 && key instanceof Field field && field.name.equals("from")) {
                    Expr source = track(vars -> ScriptBuiltins.call("Array", "from",
                            Collections.singletonList(args.get(0).eval(vars))));
                    value = new MethodCall(source, vars -> StringTag.valueOf("map"), List.of(args.get(1)), false);
                } else if (Set.of("Math", "Array", "String").contains(builtin))
                    value = vars -> ScriptBuiltins.call(builtin, text(key.eval(vars)),
                            args.stream().map(a -> a.eval(vars)).toList());
                else value = new MethodCall(parent, key, args, optional);
            } else if (builtin.equals("Math")) value = vars -> ScriptBuiltins.constant(text(key.eval(vars)));
            else value = new Member(parent, key, optional);
        }
        if (!newLine() && (peek().equals("++") || peek().equals("--")))
            return update(track(value), tokens.get(pos++), null, true);
        return value;
    }

    private List<Expr> arguments(String end) {
        List<Expr> args = new ArrayList<>();
        if (!eat(end)) {
            do { args.add(expr(0)); } while (eat(","));
            require(end);
        }
        return args;
    }

    private static Expr builtin(String name, List<Expr> args) {
        if (args.size() == 1) {
            Expr first = args.get(0);
            switch (name) {
                case "Number", "number": return vars -> num(number(first.eval(vars)));
                case "String", "string": return vars -> StringTag.valueOf(text(first.eval(vars)));
            }
        }
        var function = Evaluator.functions.get(name);
        if (function == null) return new Call(vars -> vars.resolve(name), name, args, false);
        return vars -> {
            var nodes = new com.teammoeg.chorda.math.evaluator.Node[args.size()];
            for (int i = 0; i < nodes.length; i++)
                nodes[i] = new Constant(number(args.get(i).eval(vars)));
            return num(function.apply(nodes).eval(vars));
        };
    }

    private record Constant(double value) implements com.teammoeg.chorda.math.evaluator.Node {
        public double eval(com.teammoeg.chorda.math.evaluator.IEnvironment env) { return value; }
        public boolean isPrimary() { return true; }
        public Constant simplify() { return this; }
    }

    private static Tag bool(boolean b) { return IntTag.valueOf(b ? 1 : 0); }
    private static Tag num(double d) { return DoubleTag.valueOf(d); }

    static Tag binary(String op, Tag a, Tag b) {
        boolean strings = a instanceof StringTag && b instanceof StringTag;
        if (op.equals("+") && ((!empty(a) && !(a instanceof NumericTag)) || (!empty(b) && !(b instanceof NumericTag))))
            return StringTag.valueOf(text(a) + text(b));
        if (op.endsWith("==") || op.equals("!=") || op.equals("!==")) {
            boolean equal;
            if (empty(a) || empty(b)) equal = empty(a) && empty(b);
            else if (op.length() == 3 && !type(a).equals(type(b))) equal = false;
            else if (strings) equal = text(a).equals(text(b));
            else if (a instanceof NumericTag || b instanceof NumericTag) equal = number(a) == number(b);
            else equal = a == b;
            return bool(op.startsWith("!") != equal);
        }
        if (op.equals("in")) return bool(ScriptValues.has(b, text(a)));
        double x = strings ? text(a).compareTo(text(b)) : number(a);
        double y = strings ? 0 : number(b);
        return switch (op) {
            case "<" -> bool(x < y);
            case ">" -> bool(x > y);
            case "<=" -> bool(x <= y);
            case ">=" -> bool(x >= y);
            case "+" -> num(x + y);
            case "-" -> num(number(a) - number(b));
            case "*" -> num(number(a) * number(b));
            case "/" -> num(number(a) / number(b));
            case "%" -> num(number(a) % number(b));
            case "**" -> num(Math.pow(number(a), number(b)));
            case "^" -> num(int32(a) ^ int32(b));
            case "|" -> num(int32(a) | int32(b));
            case "&" -> num(int32(a) & int32(b));
            case "<<" -> num(int32(a) << int32(b));
            case ">>" -> num(int32(a) >> int32(b));
            case ">>>" -> num(Integer.toUnsignedLong(int32(a) >>> int32(b)));
            case "instanceof" -> throw new IllegalArgumentException("Expected a built-in constructor");
            default -> throw new IllegalArgumentException(op);
        };
    }
}
