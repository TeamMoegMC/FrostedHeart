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

package com.teammoeg.frostedheart.content.climate.render.fog;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Checks the weather law: unpinned it passes the client's weathers through to the sky and the fog unchanged, its pins
 * replace them, its temperature and wind level smooth and snap as documented, and its temperature maps.
 */
@GameTestHolder("frostedheart_weather")
@PrefixGameTestTemplate(false)
public final class WeatherLawGameTests {
    private static final double VALUE_TOLERANCE = 1.0e-12;
    private static final double FLOAT_TOLERANCE = 1.0e-6;
    private static final double SNOW_VISIBILITY = 60.0;
    private static final double BLIZZARD_VISIBILITY = 20.0;
    private static final double HEIGHT_SCALE = 128.0;
    private static final double SNOW_DECAY_LENGTH = 1.5;
    private static final double BLIZZARD_DECAY_LENGTH = 4.0;
    private static final double WIND_SCALE = 12.0;
    private static final double DAY_TICKS = 89000.0;
    private static final double SNOW_STRUCTURE_SHARE = 0.3;
    private static final double BLIZZARD_STRUCTURE_SHARE = 0.75;
    private static final float FULL = (float) ClientMockWeather.FULL_LEVEL;

    private WeatherLawGameTests() {
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void unpinnedLawPassesTheWeathersThrough(GameTestHelper helper) {
        String[] weatherNames = {"clear", "snowfall", "blizzard", "snow", "storm"};
        float[] rainLevels = {0.0F, FULL, FULL, 1.0F, 1.0F};
        float[] thunderLevels = {0.0F, 0.0F, FULL * FULL, 0.0F, 1.0F};
        WeatherLaw law = new WeatherLaw();
        ClientMockWeather expected = new ClientMockWeather();
        for (int weatherIndex = 0; weatherIndex < weatherNames.length; weatherIndex++) {
            float rainLevel = rainLevels[weatherIndex];
            float thunderLevel = thunderLevels[weatherIndex];
            update(law, 0.0, rainLevel, thunderLevel, -30.0, 50.0);
            expected.update(rainLevel, rainLevel > 0.0F ? thunderLevel / rainLevel : 0.0F, SNOW_VISIBILITY,
                    BLIZZARD_VISIBILITY, HEIGHT_SCALE, SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, 50.0, WIND_SCALE,
                    DAY_TICKS, SNOW_STRUCTURE_SHARE, BLIZZARD_STRUCTURE_SHARE);
            String weatherName = weatherNames[weatherIndex];
            helper.assertTrue(law.skyRainLevel() == rainLevel, "The sky rain level of " + weatherName + " is "
                    + law.skyRainLevel() + " instead of " + rainLevel);
            helper.assertTrue(law.skyThunderLevel() == thunderLevel, "The sky thunder level of " + weatherName
                    + " is " + law.skyThunderLevel() + " instead of " + thunderLevel);
            assertSameFog(helper, weatherName, law, expected);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void pinnedWeatherReplacesTheLevels(GameTestHelper helper) {
        WeatherLaw law = new WeatherLaw();
        law.pinWeather(WeatherLaw.PinnedWeather.SNOW);
        update(law, 0.0, 0.0F, 0.0F, -30.0, 50.0);
        helper.assertTrue(law.skyRainLevel() == FULL && law.skyThunderLevel() == 0.0F,
                "The sky levels of a pinned snow are " + law.skyRainLevel() + " and " + law.skyThunderLevel());
        assertClose(helper, "the snowfall of a pinned snow", law.snowfallIntensity(), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "the storm of a pinned snow", law.stormIntensity(), 0.0, VALUE_TOLERANCE);
        law.pinWeather(WeatherLaw.PinnedWeather.BLIZZARD);
        update(law, 0.0, 0.0F, 0.0F, -30.0, 50.0);
        helper.assertTrue(law.skyRainLevel() == FULL && law.skyThunderLevel() == FULL * FULL,
                "The sky levels of a pinned blizzard are " + law.skyRainLevel() + " and " + law.skyThunderLevel());
        assertClose(helper, "the snowfall of a pinned blizzard", law.snowfallIntensity(), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "the storm of a pinned blizzard", law.stormIntensity(), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "the extinction of a pinned blizzard", law.referenceExtinction(),
                HeightFog.extinctionFromVisibility(BLIZZARD_VISIBILITY), VALUE_TOLERANCE);
        law.pinWeather(WeatherLaw.PinnedWeather.CLEAR);
        update(law, 0.0, FULL, FULL * FULL, -30.0, 50.0);
        helper.assertTrue(law.skyRainLevel() == 0.0F && law.skyThunderLevel() == 0.0F,
                "The sky levels of a pinned clear sky are " + law.skyRainLevel() + " and " + law.skyThunderLevel());
        assertClose(helper, "the extinction of a pinned clear sky", law.referenceExtinction(), 0.0, VALUE_TOLERANCE);
        law.pinWeather(null);
        update(law, 0.0, FULL, FULL * FULL, -30.0, 50.0);
        helper.assertTrue(law.skyRainLevel() == FULL && law.skyThunderLevel() == FULL * FULL,
                "The sky levels after the pin was let go are " + law.skyRainLevel() + " and "
                        + law.skyThunderLevel());
        assertClose(helper, "the storm after the pin was let go", law.stormIntensity(), 1.0, VALUE_TOLERANCE);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void lawSmoothsAndSnapsItsInputs(GameTestHelper helper) {
        WeatherLaw law = new WeatherLaw();
        assertNaN(helper, "the temperature before the first update", law.temperature());
        update(law, 0.5, FULL, 0.0F, -20.0, 40.0);
        assertClose(helper, "the temperature of the first update", law.temperature(), -20.0, VALUE_TOLERANCE);
        assertClose(helper, "the wind level of the first update", law.windLevel(), 40.0, VALUE_TOLERANCE);
        update(law, 1.0, FULL, 0.0F, -30.0, 60.0);
        double expectedTemperature = -20.0
                - 10.0 * (1.0 - Math.exp(-1.0 / WeatherLaw.TEMPERATURE_TIME_CONSTANT_SECONDS));
        double expectedWind = 40.0 + 20.0 * (1.0 - Math.exp(-1.0 / WeatherLaw.WIND_TIME_CONSTANT_SECONDS));
        assertClose(helper, "the temperature after a second", law.temperature(), expectedTemperature,
                VALUE_TOLERANCE);
        assertClose(helper, "the wind level after a second", law.windLevel(), expectedWind, VALUE_TOLERANCE);
        assertClose(helper, "the fog's wind speed after a second", law.windSpeed(), 0.6 * WIND_SCALE,
                VALUE_TOLERANCE);
        update(law, 0.0, FULL, 0.0F, -50.0, 100.0);
        assertClose(helper, "the temperature after no time", law.temperature(), expectedTemperature, VALUE_TOLERANCE);
        assertClose(helper, "the wind level after no time", law.windLevel(), expectedWind, VALUE_TOLERANCE);
        update(law, 1.0, FULL, 0.0F, Double.NaN, expectedWind);
        assertClose(helper, "the temperature after a NaN surface", law.temperature(), expectedTemperature,
                VALUE_TOLERANCE);
        law.reset();
        update(law, 1.0, FULL, 0.0F, -40.0, 10.0);
        assertClose(helper, "the temperature after a reset", law.temperature(), -40.0, VALUE_TOLERANCE);
        assertClose(helper, "the wind level after a reset", law.windLevel(), 10.0, VALUE_TOLERANCE);
        law.pinTemperature(-70.0);
        law.pinWindLevel(90.0);
        update(law, 1.0, FULL, 0.0F, -40.0, 10.0);
        assertClose(helper, "the pinned temperature", law.temperature(), -70.0, VALUE_TOLERANCE);
        assertClose(helper, "the pinned wind level", law.windLevel(), 90.0, VALUE_TOLERANCE);
        assertClose(helper, "the fog's wind speed at the pinned wind", law.windSpeed(), 0.9 * WIND_SCALE,
                VALUE_TOLERANCE);
        law.pinTemperature(Double.NaN);
        law.pinWindLevel(Double.NaN);
        update(law, 1.0, FULL, 0.0F, -40.0, 10.0);
        assertClose(helper, "the temperature after the pin was let go", law.temperature(), -40.0, VALUE_TOLERANCE);
        assertClose(helper, "the wind level after the pin was let go", law.windLevel(), 10.0, VALUE_TOLERANCE);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void lawMapsItsTemperatures(GameTestHelper helper) {
        assertClose(helper, "the surface temperature at y 100", WeatherLaw.surfaceAirTemperature(-20.0, -10.0, 0.0,
                100), -30.216, FLOAT_TOLERANCE);
        assertClose(helper, "the surface temperature at y 54", WeatherLaw.surfaceAirTemperature(-20.0, -10.0, 5.0,
                54), -24.7, FLOAT_TOLERANCE);
        assertClose(helper, "the physical temperature at the warm end", WeatherLaw.physicalTemperature(-15.0), -3.0,
                VALUE_TOLERANCE);
        assertClose(helper, "the physical temperature at the cold end", WeatherLaw.physicalTemperature(-80.0), -45.0,
                VALUE_TOLERANCE);
        assertClose(helper, "the physical temperature halfway", WeatherLaw.physicalTemperature(-47.5), -24.0,
                VALUE_TOLERANCE);
        assertClose(helper, "the physical temperature above the warm end", WeatherLaw.physicalTemperature(0.0), -3.0,
                VALUE_TOLERANCE);
        assertClose(helper, "the physical temperature below the cold end", WeatherLaw.physicalTemperature(-100.0),
                -45.0, VALUE_TOLERANCE);
        assertNaN(helper, "the physical temperature of NaN", WeatherLaw.physicalTemperature(Double.NaN));
        helper.succeed();
    }

    private static void update(WeatherLaw law, double stepSeconds, float rainLevel, float thunderLevel,
            double surfaceTemperature, double windLevel) {
        law.update(stepSeconds, rainLevel, thunderLevel, surfaceTemperature, windLevel, SNOW_VISIBILITY,
                BLIZZARD_VISIBILITY, HEIGHT_SCALE, SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, DAY_TICKS,
                SNOW_STRUCTURE_SHARE, BLIZZARD_STRUCTURE_SHARE);
    }

    private static void assertSameFog(GameTestHelper helper, String weatherName, WeatherConditions actual,
            WeatherConditions expected) {
        assertSame(helper, "snowfall", weatherName, actual.snowfallIntensity(), expected.snowfallIntensity());
        assertSame(helper, "storm", weatherName, actual.stormIntensity(), expected.stormIntensity());
        assertSame(helper, "extinction", weatherName, actual.referenceExtinction(), expected.referenceExtinction());
        assertSame(helper, "height scale", weatherName, actual.heightScale(), expected.heightScale());
        assertSame(helper, "decay length", weatherName, actual.decayLength(), expected.decayLength());
        assertSame(helper, "wind speed", weatherName, actual.windSpeed(), expected.windSpeed());
        assertSame(helper, "wind direction", weatherName, actual.windDirection(), expected.windDirection());
        assertSame(helper, "structure share", weatherName, actual.structureShare(), expected.structureShare());
    }

    private static void assertSame(GameTestHelper helper, String valueName, String weatherName, double actual,
            double expected) {
        helper.assertTrue(Double.compare(actual, expected) == 0, "The " + valueName + " of " + weatherName + " is "
                + actual + " instead of " + expected);
    }

    private static void assertClose(GameTestHelper helper, String caseName, double actual, double expected,
            double tolerance) {
        double difference = Math.abs(actual - expected);
        helper.assertTrue(difference <= tolerance, "The value of " + caseName + " is " + actual + " instead of "
                + expected + ", a difference of " + difference + " above " + tolerance);
    }

    private static void assertNaN(GameTestHelper helper, String caseName, double actual) {
        helper.assertTrue(Double.isNaN(actual), "The value of " + caseName + " is " + actual + " instead of NaN");
    }
}
