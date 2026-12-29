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

package com.teammoeg.frostedheart.content.climate.gamedata.climate;

import com.teammoeg.frostedheart.FHMain;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Iterator;

/**
 * Checks the hourly wind that WorldClimate generates through the scripted opening blizzard of a new world, and that a
 * reloaded world goes on with the same weather.
 */
@GameTestHolder("frostedheart_climate_wind")
@PrefixGameTestTemplate(false)
public final class ClimateWindGameTests {
    /**
     * Blizzard hours in a row after which the carried wind must have built up to the core's level.
     */
    private static final int CORE_BUILD_HOURS = 4;
    private static final int LEAST_BUILT_CORE_WIND = 75;
    private static final int LEAST_CORE_LEAD_OVER_SHOULDERS = 10;
    /** The scripted opening is coldest this many hours after the world began. */
    private static final int COLD_PEAK_HOUR = 92;
    /** A saved day keeps two decimals of its temperatures. */
    private static final float SAVED_TEMPERATURE_STEP = .01F;

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void openingBlizzardCoreIsTheWindiest(GameTestHelper helper) {
        WorldClimate climate = openingClimate(helper);
        for (DayClimateData day : climate.dailyTempData) {
            for (int hour = 0; hour < 24; hour++) {
                FHMain.LOGGER.info("CLIMATE_WIND day={} hour={} type={} temp={} wind={}", day.day, hour,
                        day.getType(hour), day.getTemp(hour), day.getWind(hour));
            }
        }
        int coreHours = 0;
        long coreWindSum = 0;
        int shoulderHours = 0;
        long shoulderWindSum = 0;
        int coreHoursInARow = 0;
        for (DayClimateData day : climate.dailyTempData) {
            for (int hour = 0; hour < 24; hour++) {
                ClimateType type = day.getType(hour);
                int wind = day.getWind(hour);
                if (type == ClimateType.BLIZZARD) {
                    coreHours++;
                    coreWindSum += wind;
                    coreHoursInARow++;
                    if (coreHoursInARow > CORE_BUILD_HOURS && wind < LEAST_BUILT_CORE_WIND) {
                        helper.fail("The wind at hour " + hour + " of day " + day.day + ", blizzard hour "
                                + coreHoursInARow + " in a row, is " + wind + " instead of at least "
                                + LEAST_BUILT_CORE_WIND);
                    }
                } else {
                    coreHoursInARow = 0;
                    if (type == ClimateType.SNOW_BLIZZARD) {
                        shoulderHours++;
                        shoulderWindSum += wind;
                    }
                }
            }
        }
        helper.assertTrue(coreHours > CORE_BUILD_HOURS && shoulderHours > 0,
                "The opening has " + coreHours + " blizzard hours and " + shoulderHours + " snowy shoulder hours");
        double coreMean = (double) coreWindSum / coreHours;
        double shoulderMean = (double) shoulderWindSum / shoulderHours;
        FHMain.LOGGER.info("CLIMATE_WIND core mean={} over {} hours, shoulder mean={} over {} hours", coreMean,
                coreHours, shoulderMean, shoulderHours);
        helper.assertTrue(coreMean >= shoulderMean + LEAST_CORE_LEAD_OVER_SHOULDERS,
                "The blizzard core's mean wind " + coreMean + " is not at least " + LEAST_CORE_LEAD_OVER_SHOULDERS
                        + " above the snowy shoulders' " + shoulderMean);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void windRepeatsForTheSameClock(GameTestHelper helper) {
        WorldClimate first = openingClimate(helper);
        WorldClimate second = openingClimate(helper);
        assertSameDays(helper, first, second);
        helper.succeed();
    }

    /**
     * The climate is saved while the opening cold wave blows. The reloaded one still takes it for the same cold wave,
     * and after three more days both have drawn the same weather, far past the days that were cached when it was saved.
     */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void aReloadedWorldGoesOnWithTheSameWeather(GameTestHelper helper) {
        WorldClimate played = openingClimate(helper);
        ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        int warmBands = 0, coldBands = 0, lastSign = 0;
        long lastStart = -1;
        for (int hour = 0; hour <= COLD_PEAK_HOUR; hour++) {
            advance(helper, played, hour);
            int sign = Integer.signum(played.forecastBandNow(chunk));
            long start = played.forecastBandStart(chunk);
            if (sign == lastSign) {
                helper.assertTrue(start == lastStart, "Hour " + hour + " is in the band since " + lastStart + " but reads " + start);
            } else {
                helper.assertTrue(sign == 0 ? start == -1 : start == hour * WorldClockSource.secondsPerHour,
                        "Hour " + hour + " turns to " + sign + " but the band reads " + start);
                if (sign > 0) warmBands++;
                if (sign < 0) coldBands++;
            }
            lastSign = sign;
            lastStart = start;
        }
        helper.assertTrue(warmBands == 1 && coldBands == 1,
                "The opening is one warm current and one cold wave, not " + warmBands + " and " + coldBands);

        CompoundTag saved = new CompoundTag();
        played.save(saved, false);
        WorldClimate reloaded = new WorldClimate();
        reloaded.load(saved, false);
        helper.assertTrue(reloaded.forecastBandStart(chunk) == lastStart,
                "The cold wave began at " + lastStart + " and after the reload at " + reloaded.forecastBandStart(chunk));
        for (WorldClimate climate : new WorldClimate[]{played, reloaded}) {
            advance(helper, climate, COLD_PEAK_HOUR + 72);
        }
        assertSameDays(helper, played, reloaded);
        helper.succeed();
    }

    private static void advance(GameTestHelper helper, WorldClimate climate, long hour) {
        climate.clockSource.secs = hour * WorldClockSource.secondsPerHour;
        climate.updateCache(helper.getLevel());
    }

    private static void assertSameDays(GameTestHelper helper, WorldClimate first, WorldClimate second) {
        helper.assertTrue(first.dailyTempData.size() == second.dailyTempData.size(),
                "The two climates hold " + first.dailyTempData.size() + " and " + second.dailyTempData.size()
                        + " days");
        Iterator<DayClimateData> secondDays = second.dailyTempData.iterator();
        for (DayClimateData day : first.dailyTempData) {
            DayClimateData other = secondDays.next();
            for (int hour = 0; hour < 24; hour++) {
                helper.assertTrue(day.getType(hour) == other.getType(hour)
                                && Math.abs(day.getTemp(hour) - other.getTemp(hour)) <= SAVED_TEMPERATURE_STEP
                                && day.getWind(hour) == other.getWind(hour),
                        "Hour " + hour + " of day " + day.day + " is " + day.getType(hour) + " at "
                                + day.getTemp(hour) + " with wind " + day.getWind(hour) + " in one climate and "
                                + other.getType(hour) + " at " + other.getTemp(hour) + " with wind "
                                + other.getWind(hour) + " in the other");
            }
        }
    }

    /**
     * A climate of a new world, with the clock at its start and the scripted opening blizzard added.
     */
    private static WorldClimate openingClimate(GameTestHelper helper) {
        WorldClimate climate = new WorldClimate();
        climate.clockSource.secs = 0;
        climate.addInitTempEvent(helper.getLevel());
        return climate;
    }
}
