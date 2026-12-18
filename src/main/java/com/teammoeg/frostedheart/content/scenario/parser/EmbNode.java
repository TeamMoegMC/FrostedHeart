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
import com.teammoeg.chorda.kscript.ScriptValues;
import com.teammoeg.chorda.kscript.ScriptProgram;

import java.util.Map;

import com.teammoeg.frostedheart.content.scenario.runner.*;

public class EmbNode implements Node {
    private final String exp;
    private final ScriptProgram program;

    public EmbNode(String command, Map<String, String> params) {
        exp = params.get("exp");
        program = ScriptProgram.compileValue(exp);
    }

    @Override
    public String getLiteral(ScenarioCommandContext runner) {
        var value = runner.thread().executeScript(runner, program);
        return value == null ? "" : ScriptValues.text(value);
    }

    @Override
    public String getText() {
        return "@emb exp=\"" + exp + "\"";
    }

    @Override
    public boolean isLiteral() {
        return true;
    }

    @Override
    public void run(ScenarioCommandContext runner) {

    }

}
