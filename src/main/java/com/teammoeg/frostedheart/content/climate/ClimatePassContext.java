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

package com.teammoeg.frostedheart.content.climate;

import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import net.minecraft.server.level.ServerLevel;

/** Weather and configuration shared by all chunks of one level tick. Each level owns its own instance. */
public final class ClimatePassContext {
    private long refreshedAt = Long.MIN_VALUE;
    WorldClimate climate;
    int surfaceIntervalTicks;
    boolean accumulatesWeatherSnow;
    int weatherSnowDifficulty;

    /** Reads the level again only when its game time has moved since the last call. */
    public void refreshOncePerTick(ServerLevel level) {
        if (refreshedAt != level.getGameTime()) {
            refresh(level);
        }
    }

    void refresh(ServerLevel level) {
        refreshedAt = level.getGameTime();
        climate = WorldClimate.get(level);
        surfaceIntervalTicks = FHConfig.SERVER.CLIMATE.tempBlockstateUpdateIntervalTicks.get();
        accumulatesWeatherSnow = FHConfig.SERVER.WORLDGEN.enableSnowAccumulationDuringWeather.get() && level.isRaining();
        weatherSnowDifficulty = FHConfig.SERVER.WORLDGEN.snowAccumulationDifficulty.get();
    }
}
