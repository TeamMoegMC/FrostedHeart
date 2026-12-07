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

package com.teammoeg.frostedresearch;

import com.teammoeg.chorda.dataholders.SpecialDataType;
import com.teammoeg.frostedresearch.data.TeamKnowledgeData;
import com.teammoeg.frostedresearch.data.TeamResearchData;

public class FRSpecialDataTypes {

	private FRSpecialDataTypes() {
	}
	public static final SpecialDataType<TeamResearchData> RESEARCH_DATA=new SpecialDataType<>("research",TeamResearchData::new,TeamResearchData.CODEC);
	public static final SpecialDataType<TeamKnowledgeData> KNOWLEDGE_DATA = new SpecialDataType<>(
		"frostedresearch:knowledge", holder -> new TeamKnowledgeData(), TeamKnowledgeData.CODEC);
	/** Started experiment runs, which keep time while their tables are unloaded. */
	public static final SpecialDataType<com.teammoeg.frostedresearch.knowledge.experiment.TeamExperimentData> EXPERIMENTS = new SpecialDataType<>(
		"frostedresearch:experiments", holder -> new com.teammoeg.frostedresearch.knowledge.experiment.TeamExperimentData(),
		com.teammoeg.frostedresearch.knowledge.experiment.TeamExperimentData.CODEC);
	public static void init() {}

}
