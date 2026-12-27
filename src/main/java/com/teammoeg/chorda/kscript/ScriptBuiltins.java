package com.teammoeg.chorda.kscript;

import java.util.List;
import net.minecraft.nbt.*;
import static com.teammoeg.chorda.kscript.ScriptValues.*;

/** Static operations available without exposing Java classes to scripts. */
final class ScriptBuiltins {
    private ScriptBuiltins() {}

    static boolean instanceOf(Tag value, String constructor) {
        return switch (constructor) {
            case "Array" -> value instanceof CollectionTag<?>;
            case "Object" -> !empty(value) && (value instanceof CompoundTag || value instanceof CollectionTag<?>);
            case "Function" -> value instanceof ScriptProgram.Function;
            default -> false;
        };
    }

    static Tag constant(String name) {
        return DoubleTag.valueOf(switch (name) {
            case "PI" -> Math.PI;
            case "E" -> Math.E;
            case "LN2" -> Math.log(2);
            case "LN10" -> Math.log(10);
            case "LOG2E" -> 1 / Math.log(2);
            case "LOG10E" -> Math.log10(Math.E);
            case "SQRT2" -> Math.sqrt(2);
            case "SQRT1_2" -> Math.sqrt(0.5);
            default -> throw new ScriptException("math_constant", name);
        });
    }

    static Tag call(String owner, String name, List<Tag> args) {
        if (owner.equals("Number")) return ScriptNumbers.call(name, args);
        if (owner.equals("String") && name.equals("format")) return ScriptNumbers.template(args);
        if (owner.equals("Math") && name.equals("isClose")) {
            double a = arg(args, 0), b = arg(args, 1);
            double epsilon = args.size() < 3 ? 1e-9 : arg(args, 2);
            return IntTag.valueOf(Math.abs(a - b) <= epsilon ? 1 : 0);
        }
        if (owner.equals("Array")) {
            if (name.equals("isArray")) return IntTag.valueOf(!args.isEmpty() && args.get(0) instanceof CollectionTag<?> ? 1 : 0);
            if (name.equals("of") || name.equals("from")) {
                var out = new ListTag();
                if (name.equals("of")) args.forEach(v -> out.add(wrap(v)));
                else if (!args.isEmpty() && args.get(0) instanceof StringTag str)
                    str.getAsString().codePoints().forEach(c -> out.add(wrap(StringTag.valueOf(Character.toString(c)))));
                else if (!args.isEmpty() && args.get(0) instanceof CollectionTag<?> list)
                    for (Tag item : list) out.add(wrap(unwrap(item)));
                else throw new ScriptException("array_from");
                return out;
            }
        } else if (owner.equals("String")) {
            var out = new StringBuilder();
            for (Tag value : args) {
                if (name.equals("fromCharCode")) out.append((char) int32(value));
                else if (name.equals("fromCodePoint")) {
                    double n = number(value);
                    if (n != (int) n) throw new ScriptException("code_point");
                    out.appendCodePoint((int) n);
                } else throw new ScriptException("string_static", name);
            }
            return StringTag.valueOf(out.toString());
        } else if (owner.equals("Math")) return DoubleTag.valueOf(math(name, args));
        throw new ScriptException("method", owner, name);
    }

    private static double arg(List<Tag> args, int index) {
        return index < args.size() ? number(args.get(index)) : Double.NaN;
    }

    /** Bound work and scratch space for a single synchronous filter operation. */
    private static double statistic(String name, List<Tag> args) {
        if (args.isEmpty() || !(args.get(0) instanceof CollectionTag<?> items))
            throw new ScriptException("filter_samples", name);
        if (items.size() > 4096) throw new ScriptException("filter_length", name);
        if (items.isEmpty()) return Double.NaN;
        double[] values = name.equals("median") ? new double[items.size()] : null;
        double sum = 0;
        int i = 0;
        for (Tag item : items) {
            if (!(unwrap(item) instanceof NumericTag n)) throw new ScriptException("filter_samples", name);
            double x = n.getAsDouble();
            if (Double.isNaN(x)) return Double.NaN;
            if (values == null) sum += x;
            else values[i++] = x;
        }
        if (values == null) return sum / items.size();
        java.util.Arrays.sort(values);
        int mid = values.length / 2;
        return values.length % 2 == 1 ? values[mid] : values[mid - 1] / 2 + values[mid] / 2;
    }

    private static double math(String name, List<Tag> args) {
        if (name.equals("mean") || name.equals("median")) return statistic(name, args);
        double x = args.isEmpty() ? Double.NaN : number(args.get(0));
        double y = args.size() < 2 ? Double.NaN : number(args.get(1));
        return switch (name) {
            case "clamp" -> Math.max(y, Math.min(x, arg(args, 2)));
            case "lerp" -> x + (y - x) * arg(args, 2);
            case "inverseLerp", "smoothstep" -> {
                double t = x == y ? Double.NaN : (arg(args, 2) - x) / (y - x);
                if (name.equals("inverseLerp")) yield t;
                t = Math.max(0, Math.min(1, t));
                yield t * t * (3 - 2 * t);
            }
            case "map" -> {
                double end = arg(args, 2), low = arg(args, 3);
                yield end == y ? Double.NaN : low + (x - y) / (end - y) * (arg(args, 4) - low);
            }
            case "mod" -> {
                double r = x % y;
                yield !(y > 0) ? Double.NaN : r < 0 ? r + y : r;
            }
            case "abs" -> Math.abs(x);
            case "acos" -> Math.acos(x);
            case "acosh" -> x > 1e150 ? Math.log(x) + Math.log(2) : Math.log(x + Math.sqrt(x - 1) * Math.sqrt(x + 1));
            case "asin" -> Math.asin(x);
            case "asinh" -> Math.copySign(Math.abs(x) > 1e150 ? Math.log(Math.abs(x)) + Math.log(2)
                    : Math.log1p(Math.abs(x) + x * x / (1 + Math.hypot(x, 1))), x);
            case "atan" -> Math.atan(x);
            case "atanh" -> (Math.log1p(x) - Math.log1p(-x)) / 2;
            case "atan2" -> Math.atan2(x, y);
            case "cbrt" -> Math.cbrt(x);
            case "ceil" -> Math.ceil(x);
            case "clz32" -> Integer.numberOfLeadingZeros(args.isEmpty() ? 0 : int32(args.get(0)));
            case "cos" -> Math.cos(x);
            case "cosh" -> Math.cosh(x);
            case "exp" -> Math.exp(x);
            case "expm1" -> Math.expm1(x);
            case "floor" -> Math.floor(x);
            case "f16round" -> {
                double magnitude = Math.abs(x);
                if (magnitude >= 65520) yield Math.copySign(Double.POSITIVE_INFINITY, x);
                double step = Math.scalb(1.0, Math.max(-24, Math.getExponent(magnitude) - 10));
                yield Math.rint(x / step) * step;
            }
            case "sumPrecise" -> {
                if (args.isEmpty() || !(args.get(0) instanceof CollectionTag<?> items))
                    throw new ScriptException("sum_array");
                var sum = java.math.BigDecimal.ZERO;
                double special = 0;
                for (Tag item : items) {
                    if (!(unwrap(item) instanceof NumericTag numeric))
                        throw new ScriptException("sum_numbers");
                    double term = numeric.getAsDouble();
                    if (Double.isFinite(term)) sum = sum.add(new java.math.BigDecimal(term));
                    else special += term;
                }
                yield special == 0 ? sum.doubleValue() : special;
            }
            case "fround" -> (float) x;
            case "hypot" -> args.stream().mapToDouble(ScriptValues::number).reduce(0, Math::hypot);
            case "imul" -> args.size() < 2 ? 0 : int32(args.get(0)) * int32(args.get(1));
            case "log" -> Math.log(x);
            case "log10" -> Math.log10(x);
            case "log1p" -> Math.log1p(x);
            case "log2" -> Math.log(x) / Math.log(2);
            case "max" -> args.stream().mapToDouble(ScriptValues::number).max().orElse(Double.NEGATIVE_INFINITY);
            case "min" -> args.stream().mapToDouble(ScriptValues::number).min().orElse(Double.POSITIVE_INFINITY);
            case "pow" -> Math.pow(x, y);
            case "random" -> Math.random();
            case "round" -> x - Math.floor(x) < 0.5 ? Math.floor(x) : Math.ceil(x);
            case "sign" -> Math.signum(x);
            case "sin" -> Math.sin(x);
            case "sinh" -> Math.sinh(x);
            case "sqrt" -> Math.sqrt(x);
            case "tan" -> Math.tan(x);
            case "tanh" -> Math.tanh(x);
            case "trunc" -> x < 0 ? Math.ceil(x) : Math.floor(x);
            default -> throw new ScriptException("math_method", name);
        };
    }
}
