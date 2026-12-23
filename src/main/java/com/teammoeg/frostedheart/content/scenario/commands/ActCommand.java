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

package com.teammoeg.frostedheart.content.scenario.commands;

import com.teammoeg.frostedheart.content.scenario.Param;
import com.teammoeg.frostedheart.content.scenario.runner.ActScenarioContext;
import com.teammoeg.frostedheart.content.scenario.runner.ScenarioCommandContext;

public class ActCommand {
    /** Run a private script for this reader and return to the team at the next instruction. */
    public void personal(ScenarioCommandContext runner, @Param("s") String script, @Param("l") String label) {
        ((ActScenarioContext) runner.context()).conductor().objectives.personal(runner.thread(), script, label);
    }
	public void actTitle(ScenarioCommandContext vrunner,@Param("t")String t,@Param("st")String st) {
		if(vrunner.context() instanceof ActScenarioContext context) {
			context.conductor().getCurrentAct().setTitles(vrunner.context(),vrunner.thread(),t, st);
		}
	}
    public void objectiveHint(ScenarioCommandContext runner, @Param("text") String text) {
        ((ActScenarioContext) runner.context()).conductor().objectives.hint(runner.thread(), text);
    }

    /** Force a named objective to complete through the same fallback path as the administrator command. */
    public void forceObjective(ScenarioCommandContext runner, @Param("id") String id) {
        ((ActScenarioContext) runner.context()).conductor().objectives.forceComplete(id);
    }

    /**
     * End the current story. An objective normally follows its trigger's saved destination.
     * @param runner executing script
     * @param next optional destination for a choice made inside the script
     */
    public void end(ScenarioCommandContext runner, @Param("next") String next) {
        if (runner.context() instanceof ActScenarioContext context
                && context.conductor().objectives.finish(runner.thread(), next)) return;
        if (next != null) throw new IllegalStateException("end next requires an active objective");
        ControlCommands.s(runner);
    }

    // Compatibility for existing .ks files, including stories resumed from an older save.
    @Deprecated public void objectiveReturn(ScenarioCommandContext runner) { end(runner, null); }
    @Deprecated public void objectiveGoto(ScenarioCommandContext runner, @Param("stage") String stage) { end(runner, stage); }
    @Deprecated public void objectiveComplete(ScenarioCommandContext runner) { end(runner, "$complete"); }
    @Deprecated public void objectiveFail(ScenarioCommandContext runner) { end(runner, "$fail"); }
    @Deprecated public void objectiveResume(ScenarioCommandContext runner) { end(runner, "$resume"); }
    @Deprecated public void objectiveReset(ScenarioCommandContext runner) { end(runner, "$reset"); }
}
