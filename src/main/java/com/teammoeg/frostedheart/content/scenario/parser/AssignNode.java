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

import com.teammoeg.frostedheart.content.scenario.ScenarioUtils;
import com.teammoeg.frostedheart.content.scenario.runner.*;

public class AssignNode implements Node {
    String exp;
    String str;
    String pat;
    String pat2;

    public AssignNode(String command, Map<String, String> params) {
        super();
        exp = params.getOrDefault("script", params.getOrDefault("code", params.getOrDefault("exp", "0")));
        pat = ScenarioUtils.getOfAlias(params, "v","var");
        str = ScenarioUtils.getOfAlias(params,"s","str");
        pat2 = ScenarioUtils.getOfAlias(params,"v2","var2");
    }

    @Override
    public String getLiteral(ScenarioCommandContext runner) {
        return "";
    }

    @Override
    public String getText() {
        return "@eval exp=\""+exp+"\" str=\""+str + "\", pat=\"" + pat + "\", pat2=\"" + pat2 + "\"";
    }

    @Override
    public boolean isLiteral() {
        return false;
    }

    @Override
    public void run(ScenarioCommandContext runner) {
        if (pat2 != null) {
            runner.assign(pat, runner.value(pat2));
        } else if (str != null) {
            runner.assign(pat, net.minecraft.nbt.StringTag.valueOf(str));
        } else {
            runner.assign(pat, runner.value(exp));
        }
    }

}
