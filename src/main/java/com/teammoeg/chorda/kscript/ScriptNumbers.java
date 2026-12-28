package com.teammoeg.chorda.kscript;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.nbt.*;
import static com.teammoeg.chorda.kscript.ScriptValues.*;

/** Prefix parsing and locale-independent formats for numeric displays. */
final class ScriptNumbers {
    private ScriptNumbers() {}
    private static final Pattern DECIMAL = Pattern.compile(
            "[+-]?(?:Infinity|(?:[0-9]++(?:[.][0-9]*+)?|[.][0-9]++)(?:[eE][+-]?[0-9]++)?)");
    private static final Pattern FIELD = Pattern.compile("%(?:%|s|d|x|X|(?:[.]([0-9]{1,2}))?[feg])");

    static Tag call(String name, List<Tag> args) {
        Tag value = args.isEmpty() ? null : args.get(0);
        double x = value instanceof NumericTag n ? n.getAsDouble() : Double.NaN;
        return switch (name) {
            case "isNaN" -> IntTag.valueOf(value instanceof NumericTag && Double.isNaN(x) ? 1 : 0);
            case "isFinite" -> IntTag.valueOf(Double.isFinite(x) ? 1 : 0);
            case "isInteger" -> IntTag.valueOf(Double.isFinite(x) && x == Math.rint(x) ? 1 : 0);
            case "parseInt" -> DoubleTag.valueOf(parseInt(text(value).stripLeading(),
                    args.size() > 1 ? int32(args.get(1)) : 0));
            case "parseFloat" -> {
                var m = DECIMAL.matcher(text(value).stripLeading());
                yield DoubleTag.valueOf(m.lookingAt() ? Double.parseDouble(m.group()) : Double.NaN);
            }
            default -> throw new ScriptException("method", "Number", name);
        };
    }

    private static double parseInt(String s, int radix) {
        boolean negative = s.startsWith("-");
        int i = negative || s.startsWith("+") ? 1 : 0;
        if ((radix == 0 || radix == 16) && s.regionMatches(true, i, "0x", 0, 2)) {
            radix = 16;
            i += 2;
        }
        if (radix == 0) radix = 10;
        if (radix < 2 || radix > 36) return Double.NaN;
        int start = i;
        double result = 0;
        for (; i < s.length(); i++) {
            int digit = Character.digit(s.charAt(i), radix);
            if (digit < 0) break;
            result = result * radix + digit;
        }
        return i == start ? Double.NaN : negative ? -result : result;
    }

    static Tag format(double x, String name, List<Tag> args) {
        int digits = args.isEmpty() ? switch (name) {
            case "toString" -> 10;
            case "toFixed" -> 0;
            default -> 6;
        } : int32(args.get(0));
        if (name.equals("toString")) {
            if (digits < 2 || digits > 36) throw new ScriptException("number_radix");
            if (digits == 10 || !Double.isFinite(x)) return StringTag.valueOf(text(DoubleTag.valueOf(x)));
            return StringTag.valueOf(java.math.BigDecimal.valueOf(x).toBigInteger().toString(digits));
        }
        String type = switch (name) {
            case "toFixed" -> "f";
            case "toExponential" -> "e";
            case "toPrecision" -> "g";
            default -> throw new ScriptException("receiver_method", name, "number");
        };
        checkPrecision(digits, type.equals("g"));
        return StringTag.valueOf(String.format(Locale.ROOT, "%." + digits + type, x));
    }

    private static void checkPrecision(int digits, boolean significant) {
        if (digits < (significant ? 1 : 0) || digits > 20)
            throw new ScriptException("number_precision", significant ? 1 : 0);
    }

    /** Sequential fields only, with no width, indexing or locale-dependent conversions. */
    static Tag template(List<Tag> args) {
        if (args.isEmpty()) throw new ScriptException("argument", "format", 1);
        String pattern = text(args.get(0));
        var matcher = FIELD.matcher(pattern);
        var out = new StringBuilder();
        int arg = 1;
        for (int i = 0; i < pattern.length();) {
            if (pattern.charAt(i) != '%') out.append(pattern.charAt(i++));
            else {
                if (!matcher.region(i, pattern.length()).lookingAt())
                    throw new ScriptException("format_field", i);
                String field = matcher.group();
                i = matcher.end();
                if (field.equals("%%")) out.append('%');
                else {
                    if (arg >= args.size()) throw new ScriptException("argument", "format", arg + 1);
                    Tag v = args.get(arg++);
                    char type = field.charAt(field.length() - 1);
                    if (matcher.group(1) != null) checkPrecision(Integer.parseInt(matcher.group(1)), type == 'g');
                    if (type == 's') out.append(text(v));
                    else if ("dxX".indexOf(type) >= 0) out.append(String.format(Locale.ROOT, field, (long) number(v)));
                    else out.append(String.format(Locale.ROOT, field, number(v)));
                }
            }
            if (out.length() > 4096) throw new ScriptException("format_length");
        }
        return StringTag.valueOf(out.toString());
    }
}
