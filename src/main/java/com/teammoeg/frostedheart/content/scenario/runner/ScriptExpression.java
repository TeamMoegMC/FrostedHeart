package com.teammoeg.frostedheart.content.scenario.runner;

import static com.teammoeg.frostedheart.content.scenario.runner.ScriptValues.*;
import java.util.*;
import java.util.regex.Pattern;
import com.teammoeg.chorda.math.evaluator.Evaluator;
import net.minecraft.nbt.*;

/** Expression compiler. Compiled nodes carry no player state. */
public final class ScriptExpression {
    public interface Expr { Tag eval(IScenarioVaribles vars); }
    private static final Expr GLOBAL = vars -> vars.global().getExecutionData();
    private static final Pattern TOKEN = Pattern.compile(
        "\\s*(?:([\\p{L}_$][\\p{L}\\p{N}_$]*)|((?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?)|"
        + "('(?:\\\\.|[^'\\\\])*'|\"(?:\\\\.|[^\"\\\\])*\")|//[^\r\n]*|===|!==|==|!=|<=|>=|&&|\\|\\||.)");
    private static final List<List<String>> OPS = List.of(List.of("||"), List.of("&&"),
        List.of("==","!=","===","!=="), List.of("<",">","<=",">="), List.of("+","-"),
        List.of("*","/","%","\\"), List.of("^"));
    private final List<String> tokens = new ArrayList<>();
    private final List<Integer> lines = new ArrayList<>();
    int pos;

    ScriptExpression(String source) {
        var matcher = TOKEN.matcher(source.stripTrailing());
        int line = 0;
        while (matcher.find()) {
            String raw = matcher.group();
            line += (int) raw.chars().filter(c -> c == 10).count();
            String token = raw.stripLeading();
            if (token.startsWith("//")) continue;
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
        Expr result = parser.expr(0);
        parser.requireEnd();
        return result;
    }

    public static void assign(IScenarioVaribles vars, String path, Tag value) {
        assign(vars, path, value, null);
    }

    static void assign(IScenarioVaribles vars, String path, Tag value, java.util.function.BiConsumer<String, Boolean> flag) {
        var parser = new ScriptExpression(path);
        String key = parser.identifier();
        Tag parent = vars.getExecutionData();
        if (key.equals("flags") && vars instanceof ObjectiveVariables task && task.isTeam())
            parent = vars.global().getExecutionData();
        boolean personal = key.equals("personal") && vars instanceof ObjectiveVariables;
        if (key.equals("global") || personal || key.equals("personalTask") && vars instanceof ObjectiveVariables) {
            if (parser.peek().isEmpty()) throw new IllegalArgumentException("Cannot replace " + key + " scope");
            parent = switch (key) {
                case "personal" -> ((ObjectiveVariables) vars).personal();
                case "personalTask" -> ((ObjectiveVariables) vars).personalTask();
                default -> vars.global().getExecutionData();
            };
            key = text(parser.property().eval(vars));
        }
        if (flag != null && (personal || parent == vars.global().getExecutionData()) && key.equals("flags") && !parser.peek().isEmpty()) {
            String name = text(parser.property().eval(vars));
            parser.requireEnd();
            flag.accept(name, personal);
            return;
        }
        while (parser.pos < parser.tokens.size()) {
            Tag child = read(parent, key);
            if (empty(child)) {
                child = new CompoundTag();
                write(parent, key, child);
            }
            parent = child;
            key = parser.property().eval(vars).getAsString();
        }
        write(parent, key, value == null ? nil() : value.copy());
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

    Expr expr(int level) {
        if (level == OPS.size()) return atom();
        Expr left = expr(level + 1);
        while (OPS.get(level).contains(peek())) {
            String op = tokens.get(pos++);
            Expr a = left, b = expr(op.equals("^") ? level : level + 1);
            left = vars -> {
                Tag x = a.eval(vars);
                if (op.equals("&&")) return truth(x) ? b.eval(vars) : x;
                if (op.equals("||")) return truth(x) ? x : b.eval(vars);
                return binary(op, x, b.eval(vars));
            };
        }
        return left;
    }

    Expr property() {
        if (eat(".")) {
            String key = identifier();
            return vars -> StringTag.valueOf(key);
        }
        require("[");
        Expr index = expr(0);
        require("]");
        return vars -> StringTag.valueOf(text(index.eval(vars)));
    }

    private boolean quoted() { return peek().startsWith("'") || peek().startsWith("\""); }
    private String string() {
        String token = tokens.get(pos++);
        return token.substring(1, token.length() - 1).translateEscapes();
    }

    private Expr atom() {
        Expr value;
        if (eat("!")) {
            Expr operand = atom();
            return vars -> bool(!truth(operand.eval(vars)));
        }
        if (peek().equals("-") || peek().equals("+")) {
            int sign = tokens.get(pos++).equals("-") ? -1 : 1;
            Expr operand = expr(6);
            return vars -> num(sign * number(operand.eval(vars)));
        }
        if (eat("(")) {
            value = expr(0);
            require(")");
        } else if (eat("[")) {
            var elements = arguments("]");
            value = vars -> {
                var result = new ListTag();
                for (Expr element : elements) result.add(wrap(element.eval(vars)));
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
            double n = Double.parseDouble(tokens.get(pos++));
            value = vars -> num(n);
        } else {
            String name = identifier();
            if (eat("(")) value = builtin(name, arguments(")"));
            else value = switch (name) {
                case "global" -> GLOBAL;
                case "flags" -> vars -> vars instanceof ObjectiveVariables task && task.isTeam()
                        ? task.flags() : vars.evalPath(name);
                case "personal" -> vars -> vars instanceof ObjectiveVariables task ? task.personal() : vars.evalPath(name);
                case "personalTask" -> vars -> vars instanceof ObjectiveVariables task ? task.personalTask() : vars.evalPath(name);
                case "null" -> vars -> nil();
                case "true", "false" -> vars -> bool(name.equals("true"));
                default -> vars -> Evaluator.constants.containsKey(name)
                        ? num(Evaluator.constants.get(name)) : vars.evalPath(name);
            };
        }
        while (peek().equals(".") || peek().equals("[")) {
            Expr parent = value, key = property();
            value = vars -> {
                String property = text(key.eval(vars));
                if (parent == GLOBAL && property.equals("flags") && vars instanceof ObjectiveVariables task)
                    return task.flags();
                return read(parent.eval(vars), property);
            };
        }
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
                case "flagCount": return vars -> num(vars instanceof ObjectiveVariables task
                        ? task.flagCount(text(first.eval(vars))) : 0);
                case "Number", "number": return vars -> num(number(first.eval(vars)));
                case "String", "string": return vars -> StringTag.valueOf(text(first.eval(vars)));
                case "typeof": return vars -> StringTag.valueOf(type(first.eval(vars)));
            }
        }
        var function = Evaluator.functions.get(name);
        if (function == null) throw new IllegalArgumentException("Unknown builtin " + name);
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
            case "\\" -> num(number(b) == 0 ? 0 : number(a) / number(b));
            case "%" -> num(number(a) % number(b));
            case "^" -> num(Math.pow(number(a), number(b)));
            default -> throw new IllegalArgumentException(op);
        };
    }
}
