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
import java.util.ArrayList;
import java.util.Map;


import com.teammoeg.frostedheart.content.scenario.runner.*;

public class IfNode implements Node {
    String cmd;
    String exp;
    private final ScriptProgram condition;
    record Branch(ScriptProgram test, int target) {}
    final ArrayList<Branch> elsifs = new ArrayList<>();
    int elseBlock = -1;

    public IfNode(String exp, int elseBlock) {
        super();
        this.exp = exp;
        condition = ScriptProgram.compileValue(exp);
        this.elseBlock = elseBlock;
    }

    public IfNode(String cmd, Map<String, String> params) {
        this(params.getOrDefault("exp", "1"), -1);
        this.cmd = cmd;
    }

    @Override
    public String getLiteral(ScenarioCommandContext runner) {
        return "";
    }

    @Override
    public String getText() {
        return "@" + cmd + " exp=\"" + exp.replaceAll("\"", "\"") + "\"";
    }

    @Override
    public boolean isLiteral() {
        return false;
    }

    @Override
    public void run(ScenarioCommandContext runner) {
        var value = runner.thread().executeScript(runner, condition);
        if (value == null || ScriptValues.truth(value)) return;
        for (var branch : elsifs) {
            value = runner.thread().executeScript(runner, branch.test());
            if (value == null) return;
            if (ScriptValues.truth(value)) {
                runner.thread().setExecutePos(branch.target());
                return;
            }
        }
        runner.thread().setExecutePos(elseBlock);
    }
}
