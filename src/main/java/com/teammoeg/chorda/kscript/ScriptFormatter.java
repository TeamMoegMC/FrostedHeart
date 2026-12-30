package com.teammoeg.chorda.kscript;

import java.util.Set;
import java.util.regex.Pattern;

/** Whitespace-only KScript formatting using the compiler's token boundaries. */
public final class ScriptFormatter {
    private ScriptFormatter() {}

    static final Pattern TOKEN = Pattern.compile(
        "\\s*(?:([\\p{L}_$][\\p{L}\\p{N}_$]*)|(0[xX][0-9a-fA-F]+|(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?)|"
        + "('(?:\\\\.|[^'\\\\])*'|\"(?:\\\\.|[^\"\\\\])*\")|//[^\r\n]*|/\\*(?s:.*?)(?:\\*/|\\z)|"
        + ">>>=|>>>|<<=|>>=|\\*\\*=|&&=|\\|\\|=|\\?\\?=|===|!==|=>|==|!=|<=|>=|&&|\\|\\||"
        + "\\?\\?|\\?\\.(?!\\d)|\\+\\+|--|\\*\\*|<<|>>|[+*/%&|^-]=|.)");
    private static final Set<String> CONTROL = Set.of("if", "for", "while", "switch", "catch", "return", "throw", "typeof", "new");
    private static final Set<String> TIGHT = Set.of(".", "?.");
    private static final Set<String> PREFIX = Set.of("!", "~", "+", "-", "++", "--");

    private static boolean value(String token) {
        if (token.isEmpty() || CONTROL.contains(token) || token.equals("yield")) return false;
        char c = token.charAt(0);
        return Character.isJavaIdentifierStart(c) || Character.isDigit(c) || c == '"' || c == '\''
                || token.equals(")") || token.equals("]") || token.equals("}") || token.startsWith(".") && token.length() > 1;
    }

    private static boolean space(String prev, String next, boolean unary) {
        if (prev.startsWith("/*") || next.startsWith("/")) return true;
        if (TIGHT.contains(prev) || TIGHT.contains(next)) return false;
        if (prev.equals("(") || prev.equals("[") || next.equals(")") || next.equals("]")
                || next.equals(",") || next.equals(";")) return false;
        if (prev.equals("{") && next.equals("}")) return false;
        if (unary) return PREFIX.contains(next);
        if (next.equals("(") || next.equals("[") || next.equals("++") || next.equals("--")) return !value(prev);
        return true;
    }

    /** Keep comments and literals intact. Return the original on incomplete input or overflow. */
    public static String format(String source, int limit) {
        var matcher = TOKEN.matcher(source.stripTrailing());
        var out = new StringBuilder();
        int depth = 0, end = 0;
        String prev = "";
        boolean unary = false;
        while (matcher.find()) {
            String token = matcher.group().stripLeading();
            if (token.isEmpty() || token.equals("'") || token.equals("\"")
                    || token.startsWith("/*") && (token.length() < 4 || !token.endsWith("*/"))) return source;
            int start = matcher.end() - token.length();
            String gap = source.substring(end, start);
            if (!gap.isBlank()) return source;
            int lines = (int) gap.chars().filter(c -> c == '\n').count();
            if (token.equals("}")) depth = Math.max(0, depth - 1);
            if (lines > 0 || prev.isEmpty()) {
                if (!prev.isEmpty()) out.append("\n".repeat(Math.min(2, lines)));
                if (depth > (limit - out.length()) / 2) return source;
                out.append("  ".repeat(depth));
            } else if (space(prev, token, unary)) out.append(' ');
            out.append(token);
            if (out.length() > limit) return source;
            if (token.equals("{")) depth++;
            unary = PREFIX.contains(token) && !value(prev) && !prev.equals("++") && !prev.equals("--");
            prev = token;
            end = matcher.end();
        }
        if (source.endsWith("\n") && !out.isEmpty()) out.append('\n');
        String result = out.toString();
        if (result.length() > limit || !source.substring(end).isBlank()) return source;
        // A space removal can otherwise turn two operators into a single token.
        var before = matcher.reset();
        var after = TOKEN.matcher(result.stripTrailing());
        while (before.find()) {
            if (!after.find() || !before.group().stripLeading().equals(after.group().stripLeading())) return source;
        }
        return after.find() ? source : result;
    }

    /** Map a caret by counting unchanged non-whitespace characters. */
    public static int position(String source, String result, int offset) {
        if (offset == source.length()) return result.length();
        int pos = 0;
        for (int i = 0; i < offset; i++) {
            if (Character.isWhitespace(source.charAt(i))) continue;
            while (pos < result.length() && Character.isWhitespace(result.charAt(pos))) pos++;
            pos++;
        }
        if (offset > 0 && Character.isWhitespace(source.charAt(offset - 1)))
            while (pos < result.length() && Character.isWhitespace(result.charAt(pos))) pos++;
        return Math.min(pos, result.length());
    }
}
