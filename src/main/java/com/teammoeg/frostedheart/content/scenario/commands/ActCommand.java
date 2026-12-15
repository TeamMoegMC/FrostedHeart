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
	public void actTitle(ScenarioCommandContext vrunner,@Param("t")String t,@Param("st")String st) {
		if(vrunner.context() instanceof ActScenarioContext context) {
			context.conductor().getCurrentAct().setTitles(vrunner.context(),vrunner.thread(),t, st);
		}
	}
    public void objectiveHint(ScenarioCommandContext runner, @Param("text") String text) {
        ((ActScenarioContext) runner.context()).conductor().objectives.hint(runner.thread(), text);
    }

    private void finish(ScenarioCommandContext runner, String destination) {
        ((ActScenarioContext) runner.context()).conductor().objectives.finish(runner.thread(), destination);
    }

    public void objectiveReturn(ScenarioCommandContext runner) { finish(runner, null); }
    public void objectiveGoto(ScenarioCommandContext runner, @Param("stage") String stage) { finish(runner, stage); }
    public void objectiveComplete(ScenarioCommandContext runner) { finish(runner, "$complete"); }
    public void objectiveFail(ScenarioCommandContext runner) { finish(runner, "$fail"); }
    public void objectiveResume(ScenarioCommandContext runner) { finish(runner, "$resume"); }
    public void objectiveReset(ScenarioCommandContext runner) { finish(runner, "$reset"); }
}
