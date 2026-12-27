package com.teammoeg.frostedheart.content.scenario.parser;

import com.teammoeg.chorda.kscript.ScriptProgram;
import com.teammoeg.chorda.kscript.ScriptValues;
import com.teammoeg.frostedheart.content.scenario.runner.ScenarioCommandContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Compile only the original parameter text. Returned strings are never parsed as more code. */
final class ScriptParameters {
    private record Part(String prefix, ScriptProgram program) {}
    private final Map<String, List<Part>> templates = new LinkedHashMap<>();

    ScriptParameters(Map<String, String> params) {
        params.forEach((name, value) -> templates.put(name, parse(value)));
    }


    private static List<Part> parse(String text) {
        List<Part> parts = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) != '$' && text.charAt(i) != '@') continue;
            int end = endOfScript(text, i + 1);
            if (end <= i + 1) continue;
            String code = text.substring(i + 1, end);
            if (code.startsWith("{") && code.endsWith("}")) code = code.substring(1, code.length() - 1);
            parts.add(new Part(text.substring(start, i), ScriptProgram.compileValue(code)));
            start = end + 1;
            i = end;
        }
        parts.add(new Part(text.substring(start), null));
        return parts;
    }

    private static int endOfScript(String text, int start) {
        int depth = 0;
        char quote = 0;
        for (int i = start; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quote != 0) {
                if (ch == '\\') i++;
                else if (ch == quote) quote = 0;
            } else if (ch == '"' || ch == '\'') quote = ch;
            else if (ch == '{') depth++;
            else if (ch == '}' && depth > 0) depth--;
            else if (depth == 0 && ch == ';') return i;
            else if (depth == 0 && (ch == '$' || ch == '@')) return -1;
        }
        return -1;
    }

    /** Null means the current interpolation is suspended. Never dispatch a partial command. */
    Map<String, String> resolve(ScenarioCommandContext ctx) {
        var result = new LinkedHashMap<String, String>();
        for (var entry : templates.entrySet()) {
            var text = new StringBuilder();
            for (var part : entry.getValue()) {
                text.append(part.prefix);
                if (part.program == null) continue;
                var value = ctx.thread().executeScript(ctx, part.program);
                if (value == null) return null;
                text.append(ScriptValues.text(value));
            }
            result.put(entry.getKey(), text.toString());
        }
        return result;
    }
}

