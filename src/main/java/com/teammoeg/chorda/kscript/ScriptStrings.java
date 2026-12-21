package com.teammoeg.chorda.kscript;

import java.util.List;
import java.util.Locale;
import net.minecraft.nbt.*;
import static com.teammoeg.chorda.kscript.ScriptValues.*;

/** Literal string operations. Indices use the same UTF-16 units as length and s[i]. */
final class ScriptStrings {
    private ScriptStrings() {}

    static Tag call(String s, String method, List<Tag> args, int budget) {
        int n = s.length();
        return switch (method) {
            case "at" -> {
                int i = integer(args, 0, 0);
                if (i < 0) i += n;
                yield i < 0 || i >= n ? nil() : StringTag.valueOf(s.substring(i, i + 1));
            }
            case "charAt", "charCodeAt", "codePointAt" -> {
                int i = integer(args, 0, 0);
                boolean valid = i >= 0 && i < n;
                yield switch (method) {
                    case "charAt" -> StringTag.valueOf(valid ? s.substring(i, i + 1) : "");
                    case "charCodeAt" -> valid ? IntTag.valueOf(s.charAt(i)) : DoubleTag.valueOf(Double.NaN);
                    default -> valid ? IntTag.valueOf(s.codePointAt(i)) : nil();
                };
            }
            case "slice", "substring", "substr" -> {
                int a = integer(args, 0, 0), b = integer(args, 1, n);
                if (method.equals("substring")) {
                    a = clamp(a, n);
                    b = clamp(b, n);
                    yield StringTag.valueOf(s.substring(Math.min(a, b), Math.max(a, b)));
                }
                a = relative(a, n);
                b = method.equals("substr") ? a + clamp(b, n - a) : relative(b, n);
                yield StringTag.valueOf(s.substring(a, Math.max(a, b)));
            }
            case "indexOf", "lastIndexOf", "includes", "startsWith", "endsWith" -> {
                String search = required(args, 0, method);
                boolean fromEnd = method.equals("endsWith") || method.equals("lastIndexOf");
                int pos = clamp(integer(args, 1, fromEnd ? n : 0), n);
                yield switch (method) {
                    case "indexOf" -> IntTag.valueOf(s.indexOf(search, pos));
                    case "lastIndexOf" -> IntTag.valueOf(s.lastIndexOf(search, pos));
                    case "includes" -> bool(s.indexOf(search, pos) >= 0);
                    case "startsWith" -> bool(s.startsWith(search, pos));
                    default -> bool(s.startsWith(search, pos - search.length()));
                };
            }
            case "trim", "trimStart", "trimEnd" -> {
                int a = 0, b = n;
                if (!method.equals("trimEnd")) while (a < b && space(s.charAt(a))) a++;
                if (!method.equals("trimStart")) while (b > a && space(s.charAt(b - 1))) b--;
                yield StringTag.valueOf(s.substring(a, b));
            }
            case "toLowerCase" -> StringTag.valueOf(s.toLowerCase(Locale.ROOT));
            case "toUpperCase" -> StringTag.valueOf(s.toUpperCase(Locale.ROOT));
            case "normalize" -> {
                var form = java.text.Normalizer.Form.valueOf(args.isEmpty() ? "NFC" : text(args.get(0)));
                String normalized = java.text.Normalizer.normalize(s, form);
                checkSize(normalized.length());
                yield StringTag.valueOf(normalized);
            }
            case "localeCompare" -> {
                Locale locale = args.size() > 1 ? Locale.forLanguageTag(text(args.get(1))) : Locale.ROOT;
                yield IntTag.valueOf(java.text.Collator.getInstance(locale).compare(s, required(args, 0, method)));
            }
            case "match", "matchAll", "search" -> {
                var matcher = java.util.regex.Pattern.compile(args.isEmpty() ? "" : text(args.get(0))).matcher(s);
                if (method.equals("search")) yield IntTag.valueOf(matcher.find() ? matcher.start() : -1);
                var matches = new ListTag();
                var memory = budget > 0 ? new ScriptMemory(budget) : null;
                while (matcher.find()) {
                    if (memory != null) memory.charge(224);
                    var groups = new ListTag();
                    for (int i = 0; i <= matcher.groupCount(); i++) {
                        if (memory != null) memory.charge(224L + 2L * (matcher.end(i) - matcher.start(i)));
                        String group = matcher.group(i);
                        groups.add(wrap(group == null ? nil() : StringTag.valueOf(group)));
                    }
                    if (method.equals("match")) yield groups;
                    matches.add(wrap(groups));
                }
                yield method.equals("match") ? nil() : matches;
            }
            case "split" -> split(s, args, budget);
            case "replace", "replaceAll" -> {
                String find = required(args, 0, method), replacement = required(args, 1, method);
                int first = s.indexOf(find);
                if (first < 0) yield StringTag.valueOf(s);
                if (method.equals("replace")) {
                    checkSize((long) n - find.length() + replacement.length());
                    yield StringTag.valueOf(s.substring(0, first) + replacement + s.substring(first + find.length()));
                }
                int growth = replacement.length() - find.length();
                if (growth > 0) {
                    long size = n;
                    if (find.isEmpty()) checkSize(size + (size + 1) * growth);
                    else for (int i = first; i >= 0; i = s.indexOf(find, i + find.length())) checkSize(size += growth);
                }
                yield StringTag.valueOf(s.replace(find, replacement));
            }
            case "concat" -> {
                var out = new StringBuilder(s);
                for (Tag arg : args) {
                    var part = text(arg);
                    checkSize((long) out.length() + part.length());
                    out.append(part);
                }
                yield StringTag.valueOf(out.toString());
            }
            case "repeat" -> {
                int count = integer(args, 0, 0);
                if (count < 0) throw new IllegalArgumentException("Negative repeat count");
                checkSize((long) count * n);
                yield StringTag.valueOf(s.repeat(count));
            }
            case "padStart", "padEnd" -> {
                int target = integer(args, 0, 0);
                String pad = args.size() > 1 ? text(args.get(1)) : " ";
                if (target <= n || pad.isEmpty()) yield StringTag.valueOf(s);
                checkSize(target);
                int count = target - n;
                String fill = pad.repeat(count / pad.length()) + pad.substring(0, count % pad.length());
                yield StringTag.valueOf(method.equals("padStart") ? fill + s : s + fill);
            }
            default -> throw new IllegalArgumentException("Unknown string method " + method);
        };
    }

    private static ListTag split(String s, List<Tag> args, int budget) {
        var memory = budget > 0 ? new ScriptMemory(budget) : null;
        var parts = new ListTag();
        int limit = integer(args, 1, Integer.MAX_VALUE);
        if (limit == 0) return parts;
        if (limit < 0) limit = Integer.MAX_VALUE;
        if (args.isEmpty()) {
            parts.add(wrap(StringTag.valueOf(s)));
            return parts;
        }
        String sep = text(args.get(0));
        if (sep.isEmpty()) {
            for (int i = 0; i < s.length() && i < limit; i++) {
                if (memory != null) memory.charge(226);
                parts.add(wrap(StringTag.valueOf(s.substring(i, i + 1))));
            }
        } else {
            int from = 0;
            while (parts.size() < limit) {
                int end = s.indexOf(sep, from);
                if (memory != null) memory.charge(224L + 2L * ((end < 0 ? s.length() : end) - from));
                parts.add(wrap(StringTag.valueOf(end < 0 ? s.substring(from) : s.substring(from, end))));
                if (end < 0) break;
                from = end + sep.length();
            }
        }
        return parts;
    }

    private static IntTag bool(boolean value) { return IntTag.valueOf(value ? 1 : 0); }
    private static int clamp(int i, int length) { return Math.min(length, Math.max(0, i)); }
    private static int relative(int i, int n) { return clamp(i < 0 ? n + i : i, n); }
    private static boolean space(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\ufeff';
    }

    private static int integer(List<Tag> args, int i, int fallback) {
        return i < args.size() ? (int) number(args.get(i)) : fallback;
    }

    private static String required(List<Tag> args, int i, String method) {
        if (args.size() <= i) throw new IllegalArgumentException(method + " requires argument " + (i + 1));
        return text(args.get(i));
    }

    // Bound expansion before allocating: a single method call costs only one script instruction.
    private static void checkSize(long size) {
        if (size > 65535) throw new IllegalArgumentException("String expansion exceeds 65535 UTF-16 units");
    }
}

