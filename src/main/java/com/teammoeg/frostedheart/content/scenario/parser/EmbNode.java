/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.scenario.parser;

import java.util.Map;

import com.teammoeg.frostedheart.content.scenario.runner.*;

public class EmbNode implements Node {
    String exp;
    String pat;
    String format;

    public EmbNode(String command, Map<String, String> params) {
        super();
        exp = params.get("exp");
        pat = params.getOrDefault("var", params.get("v"));
        format = params.getOrDefault("format", "%s");
    }

    @Override
    public String getLiteral(ScenarioCommandContext runner) {
        String source = exp != null ? exp : pat;
        if (source == null) return "";
        var value = runner.value(source);
        if (format.equals("%s")) return ScriptValues.text(value);
        var conversion = java.util.regex.Pattern.compile("%[-#+ 0,(<0-9$.]*([a-zA-Z])").matcher(format);
        Object arg = ScriptValues.text(value);
        if (conversion.find()) {
            switch (Character.toLowerCase(conversion.group(1).charAt(0))) {
                case 'd', 'o', 'x' -> arg = (long) ScriptValues.number(value);
                case 'e', 'f', 'g', 'a' -> arg = ScriptValues.number(value);
                case 'b' -> arg = ScriptValues.truth(value);
            }
        }
        return String.format(java.util.Locale.ROOT, format, arg);
    }

    @Override
    public String getText() {
        return "@emb exp=\"" + (exp == null ? pat : exp) + "\"";
    }

    @Override
    public boolean isLiteral() {
        return true;
    }

    @Override
    public void run(ScenarioCommandContext runner) {

    }

}
