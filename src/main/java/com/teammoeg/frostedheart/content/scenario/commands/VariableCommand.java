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
import com.teammoeg.frostedheart.content.scenario.runner.*;

public class VariableCommand {

	public static void eval(ScenarioCommandContext runner,@Param("v")String v,@Param("exp")String exp) {
		runner.assign(v, runner.value(exp));
	}
	public static void set(ScenarioCommandContext runner,@Param("v")String v,@Param("val")String exp) {
		runner.assign(v, net.minecraft.nbt.StringTag.valueOf(exp));
	}
}
