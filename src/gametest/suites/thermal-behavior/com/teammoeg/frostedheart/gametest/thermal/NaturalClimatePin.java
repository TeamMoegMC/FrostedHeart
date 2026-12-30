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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 */

package com.teammoeg.frostedheart.gametest.thermal;

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.ClimateType;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.DayClimateData;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;

/**
 * Holds the natural temperature of a test level still.
 *
 * <p>The climate depends on the world seed and moves with the time of day, so a test that compares against natural air
 * can otherwise see it change by several degrees while it runs. Release the pin in an
 * {@link net.minecraft.gametest.framework.AfterBatch} method, which also runs after a failed test.
 */
public final class NaturalClimatePin {
    private static final Map<ServerLevel, NaturalClimatePin> PINS = new WeakHashMap<>();

    private final float dimensionC;
    private final boolean daylightCycle;
    private final DayClimateData.HourData hour;
    private final int packedHour;

    private NaturalClimatePin(ServerLevel level) {
        this.dimensionC = WorldTemperature.dimension(level);
        this.daylightCycle = level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
        WorldClimate climate = WorldClimate.get(level);
        this.hour = climate == null ? null : climate.getHourData();
        this.packedHour = hour == null ? 0 : hour.pack();
    }

    /** Stops the climate in calm weather and shifts the level so that natural air at the position has the temperature. */
    public static void pin(ServerLevel level, BlockPos position, float naturalC) {
        NaturalClimatePin original = PINS.computeIfAbsent(level, NaturalClimatePin::new);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        if (original.hour != null) {
            original.hour.unpack(new DayClimateData.HourData(0.0F, ClimateType.NONE, original.hour.getWindSpeed()).pack());
        }
        WorldTemperature.worldCache.put(level,
                WorldTemperature.dimension(level) + naturalC - WorldTemperature.naturalAir(level, position));
    }

    public static void release(ServerLevel level) {
        NaturalClimatePin original = PINS.remove(level);
        if (original == null) {
            return;
        }
        WorldTemperature.worldCache.put(level, original.dimensionC);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(original.daylightCycle, level.getServer());
        if (original.hour != null) {
            original.hour.unpack(original.packedHour);
        }
    }
}
