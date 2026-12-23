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

package com.teammoeg.frostedheart.content.scenario.runner;
import com.teammoeg.chorda.kscript.ScriptValues;
import com.teammoeg.chorda.kscript.ScriptExpression;

import java.util.Map;

import com.teammoeg.frostedheart.content.scenario.runner.target.ScenarioTarget;

public record ScenarioCommandContext(ScenarioContext context,ScenarioThread thread) {
	
	public void callCommand(String command, Map<String, String> params) {
		thread.callCommand(this,command,params);
		
	}
    public IScenarioVaribles variables() { return thread.variables(context); }

    public void assign(String path, net.minecraft.nbt.Tag value) {
        var vars = variables();
        var keys = ScriptExpression.path(vars, path);
        var root = vars.getExecutionData();
        boolean personal = false;
        String first = keys.get(0);
        if (first.equals("global")) {
            root = vars.global().getExecutionData();
            keys.remove(0);
        } else if (vars instanceof ObjectiveVariables task) {
            if (first.equals("personal") || first.equals("personalTask")) {
                personal = first.equals("personal");
                root = personal ? task.personal() : task.personalTask();
                keys.remove(0);
            } else if (first.equals("flags") && task.isTeam()) root = vars.global().getExecutionData();
        }
        if (context instanceof ActScenarioContext player && (personal || root == vars.global().getExecutionData())
                && keys.size() > 1 && keys.get(0).equals("flags")) {
            if (keys.size() != 2) throw new IllegalArgumentException("Invalid flag path " + path);
            player.flags.set(keys.get(1), ScriptValues.truth(value), thread.getRunId(), personal);
        } else ScriptExpression.assign(root, keys, value);
    }

    public net.minecraft.nbt.Tag value(String exp) {
        return ScriptExpression.compile(exp).eval(variables());
    }

	public double eval(String exp) {
		return thread.eval(context, exp);
	}
	public void jump(ScenarioTarget target) {
		thread.jump(context, target);
	}
}
