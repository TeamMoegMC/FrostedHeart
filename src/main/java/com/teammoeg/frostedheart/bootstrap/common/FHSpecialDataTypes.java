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

package com.teammoeg.frostedheart.bootstrap.common;

import com.teammoeg.chorda.dataholders.SpecialDataType;
import com.teammoeg.frostedheart.content.climate.block.generator.GeneratorData;
import com.teammoeg.frostedheart.content.robotics.labor.MachineLevelManager;
import com.teammoeg.frostedheart.content.scenario.client.ClientStoredFlags;
import com.teammoeg.frostedheart.content.scenario.objectives.TeamObjectives;
import com.teammoeg.frostedheart.content.town.TeamTownData;
import com.teammoeg.frostedheart.content.world.dimensionalseed.DimensionalSeed;

public class FHSpecialDataTypes {
    public static final SpecialDataType<com.teammoeg.frostedheart.content.space.station.TeamStations> STATIONS =
        new SpecialDataType<>("space_stations",holder->new com.teammoeg.frostedheart.content.space.station.TeamStations(),
            com.teammoeg.frostedheart.content.space.station.TeamStations.CODEC);
    public static final SpecialDataType<com.teammoeg.frostedheart.content.space.airdrop.StationAirdropQueue> AIRDROP_QUEUE =
        new SpecialDataType<>("station_airdrops",holder->new com.teammoeg.frostedheart.content.space.airdrop.StationAirdropQueue(),
            com.teammoeg.frostedheart.content.space.airdrop.StationAirdropQueue.CODEC);
    public static final SpecialDataType<com.teammoeg.frostedheart.content.space.communications.StationCredits> STATION_CREDITS =
        new SpecialDataType<>("station_credits", holder -> new com.teammoeg.frostedheart.content.space.communications.StationCredits(),
            com.teammoeg.frostedheart.content.space.communications.StationCredits.CODEC);


	public static final SpecialDataType<GeneratorData> GENERATOR_DATA=new SpecialDataType<>("generator",GeneratorData::new,GeneratorData.CODEC);
	public static final SpecialDataType<TeamTownData> TOWN_DATA=new SpecialDataType<>("town",TeamTownData::new,TeamTownData.CODEC);
	public static final SpecialDataType<MachineLevelManager> LABOUR_DATA=new SpecialDataType<>("labour",MachineLevelManager::new,MachineLevelManager.CODEC);
	public static final SpecialDataType<ClientStoredFlags> SCENARIO_COOKIES=new SpecialDataType<>("scenario",ClientStoredFlags::new,ClientStoredFlags.CODEC);
	/** Legacy API name for the same component; holders key components by identity. */
	public static final SpecialDataType<ClientStoredFlags> COOKIES=SCENARIO_COOKIES;
	public static final SpecialDataType<DimensionalSeed> SEED=new SpecialDataType<>("seed",DimensionalSeed::new,DimensionalSeed.CODEC);
    public static final SpecialDataType<TeamObjectives> TEAM_OBJECTIVES =
        new SpecialDataType<>("team_objectives", holder -> new TeamObjectives(), TeamObjectives.CODEC);
	
	public static void init() {}
}
