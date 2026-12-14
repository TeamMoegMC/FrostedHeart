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

import com.teammoeg.frostedheart.content.climate.render.fog.FlakeShapeSet.ShapeCategory;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Locale;

/**
 * Checks the weather law: unpinned it passes the client's weathers through to the sky and the fog unchanged, its pins
 * replace them, its temperature and wind level smooth and snap as documented, and its temperature maps. Its crystal
 * mix follows the table of SnowCrystalMix, the reference snow gives today's flakes exactly, and the cold gate follows
 * the temperature and the pins.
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
        assertNaN(helper, "the temperature immediately after a reset", law.temperature());
        assertNaN(helper, "the wind level immediately after a reset", law.windLevel());
        helper.assertTrue(law.flakeSizeShare() == 1.0 && law.flakeFallShare() == 1.0 && law.isColdEnoughToSnow(),
                "Reset did not restore default flake shares and cold gate");
        update(law, 1.0, FULL, 0.0F, Double.NaN, Double.NaN);
        assertNaN(helper, "the temperature after reset and NaN update", law.temperature());
        assertNaN(helper, "the wind level after reset and NaN update", law.windLevel());
        helper.assertTrue(law.flakeSizeShare() == 1.0 && law.flakeFallShare() == 1.0 && law.isColdEnoughToSnow(),
                "A NaN update after reset leaked stale shares or closed the cold gate");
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

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void crystalMixFollowsTheTable(GameTestHelper helper) {
        double[] weights = new double[SnowCrystalMix.TYPE_COUNT];
        double[] previous = new double[SnowCrystalMix.TYPE_COUNT];
        double[] reference = new double[SnowCrystalMix.TYPE_COUNT];
        int boundaryCount = SnowCrystalMix.boundaryCount();
        double halfWidth = SnowCrystalMix.BLEND_HALF_WIDTH_CELSIUS;
        for (int row = 0; row <= boundaryCount; row++) {
            double middle;
            if (row == 0) {
                middle = SnowCrystalMix.boundaryGameCelsius(0) + 10.0;
            } else if (row == boundaryCount) {
                middle = SnowCrystalMix.boundaryGameCelsius(boundaryCount - 1) - 10.0;
            } else {
                middle = 0.5 * (SnowCrystalMix.boundaryGameCelsius(row - 1) + SnowCrystalMix.boundaryGameCelsius(row));
            }
            SnowCrystalMix.weigh(middle, 0.0, weights);
            assertRow(helper, "inside row " + row, weights, row);
        }
        for (int boundary = 0; boundary < boundaryCount; boundary++) {
            double at = SnowCrystalMix.boundaryGameCelsius(boundary);
            SnowCrystalMix.weigh(at + halfWidth, 0.0, weights);
            assertRow(helper, "a half width above boundary " + boundary, weights, boundary);
            SnowCrystalMix.weigh(at - halfWidth, 0.0, weights);
            assertRow(helper, "a half width below boundary " + boundary, weights, boundary + 1);
            SnowCrystalMix.weigh(at, 0.0, weights);
            for (ShapeCategory type : ShapeCategory.values()) {
                double halfway = 0.5 * (SnowCrystalMix.rowWeight(boundary, type)
                        + SnowCrystalMix.rowWeight(boundary + 1, type));
                assertClose(helper, "the " + typeName(type) + " share at boundary " + boundary,
                        weights[type.ordinal()], halfway, VALUE_TOLERANCE);
            }
        }
        assertClose(helper, "the physical temperature of the first boundary",
                WeatherLaw.physicalTemperature(SnowCrystalMix.boundaryGameCelsius(0)), -4.0, VALUE_TOLERANCE);
        // A step of 0.1 degrees moves a share by at most 0.1 over the blend's full width:
        double largestStep = 0.1 / (2.0 * halfWidth) + VALUE_TOLERANCE;
        for (double windLevel : new double[] {0.0, 60.0, 100.0}) {
            SnowCrystalMix.weigh(10.0, windLevel, previous);
            for (int step = 1; step <= 1100; step++) {
                double temperature = 10.0 - 0.1 * step;
                SnowCrystalMix.weigh(temperature, windLevel, weights);
                String caseName = "at " + temperature + " C and wind " + windLevel;
                assertClose(helper, "the sum of the shares " + caseName, sum(weights), 1.0, VALUE_TOLERANCE);
                for (ShapeCategory type : ShapeCategory.values()) {
                    double weight = weights[type.ordinal()];
                    double change = Math.abs(weight - previous[type.ordinal()]);
                    helper.assertTrue(weight >= 0.0 && change <= largestStep, "The " + typeName(type) + " share "
                            + caseName + " is " + weight + " after a change of " + change);
                }
                System.arraycopy(weights, 0, previous, 0, weights.length);
            }
        }
        assertClose(helper, "the fragments at wind 50", SnowCrystalMix.fragmentShare(50.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "the fragments at wind 60", SnowCrystalMix.fragmentShare(60.0), 0.1, VALUE_TOLERANCE);
        assertClose(helper, "the fragments at wind 70", SnowCrystalMix.fragmentShare(70.0), 0.2, VALUE_TOLERANCE);
        assertClose(helper, "the fragments at wind 80", SnowCrystalMix.fragmentShare(80.0), 0.3, VALUE_TOLERANCE);
        assertClose(helper, "the fragments at wind 90", SnowCrystalMix.fragmentShare(90.0), 0.4, VALUE_TOLERANCE);
        assertClose(helper, "the fragments at wind 100", SnowCrystalMix.fragmentShare(100.0), 0.4, VALUE_TOLERANCE);
        assertClose(helper, "the fragments in calm air", SnowCrystalMix.fragmentShare(0.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "the fragments of a NaN wind", SnowCrystalMix.fragmentShare(Double.NaN), 0.0,
                VALUE_TOLERANCE);
        SnowCrystalMix.weigh(-30.0, 0.0, reference);
        SnowCrystalMix.weigh(-30.0, 60.0, weights);
        for (ShapeCategory type : ShapeCategory.values()) {
            double expected = 0.9 * reference[type.ordinal()] + (type == ShapeCategory.FRAGMENT ? 0.1 : 0.0);
            assertClose(helper, "the " + typeName(type) + " share at wind 60", weights[type.ordinal()], expected,
                    VALUE_TOLERANCE);
        }
        SnowCrystalMix.weigh(Double.NaN, Double.NaN, weights);
        for (ShapeCategory type : ShapeCategory.values()) {
            assertSame(helper, typeName(type) + " share", "a NaN temperature and wind", weights[type.ordinal()],
                    reference[type.ordinal()]);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void flakeSharesFollowTheMix(GameTestHelper helper) {
        double[] weights = new double[SnowCrystalMix.TYPE_COUNT];
        SnowCrystalMix.weigh(SnowCrystalMix.REFERENCE_GAME_CELSIUS, 50.0, weights);
        helper.assertTrue(SnowCrystalMix.sizeShare(weights) == 1.0 && SnowCrystalMix.fallShare(weights) == 1.0,
                "The reference snow gives a size share of " + SnowCrystalMix.sizeShare(weights) + " and a fall share "
                        + "of " + SnowCrystalMix.fallShare(weights) + " instead of exactly 1");
        assertClose(helper, "the reference size", SnowCrystalMix.meanSizeMillimeters(weights), 3.0, VALUE_TOLERANCE);
        assertClose(helper, "the reference fall speed", SnowCrystalMix.meanFallMetersPerSecond(weights), 0.54,
                VALUE_TOLERANCE);
        assertShares(helper, "warm clumps", -5.0, 0.0, Math.sqrt(4.0 / 3.0), 1.09 / 0.54);
        assertShares(helper, "the coldest columns", -90.0, 0.0, Math.sqrt(0.66 / 3.0), 0.38 / 0.54);
        assertShares(helper, "a blizzard at -40", -40.0, 90.0, Math.sqrt(2.0 / 3.0), 0.444 / 0.54);
        assertShares(helper, "a blizzard at -50", -50.0, 90.0, Math.sqrt(0.95 / 3.0), 0.378 / 0.54);

        WeatherLaw law = new WeatherLaw();
        helper.assertTrue(law.flakeSizeShare() == 1.0 && law.flakeFallShare() == 1.0,
                "A new law gives a size share of " + law.flakeSizeShare() + " and a fall share of "
                        + law.flakeFallShare() + " instead of 1");
        update(law, 0.0, FULL, 0.0F, -30.0, 50.0);
        helper.assertTrue(law.flakeSizeShare() == 1.0 && law.flakeFallShare() == 1.0,
                "The law in the reference snow gives a size share of " + law.flakeSizeShare() + " and a fall share "
                        + "of " + law.flakeFallShare() + " instead of exactly 1");
        update(law, 1.0, FULL, 0.0F, -50.0, 90.0);
        SnowCrystalMix.weigh(law.temperature(), law.windLevel(), weights);
        helper.assertTrue(law.temperature() > -50.0, "The law's temperature " + law.temperature()
                + " did not smooth toward -50");
        assertClose(helper, "the law's size share while smoothing", law.flakeSizeShare(),
                SnowCrystalMix.sizeShare(weights), VALUE_TOLERANCE);
        assertClose(helper, "the law's fall share while smoothing", law.flakeFallShare(),
                SnowCrystalMix.fallShare(weights), VALUE_TOLERANCE);
        for (ShapeCategory type : ShapeCategory.values()) {
            assertClose(helper, "the law's " + typeName(type) + " share", law.crystalWeight(type),
                    weights[type.ordinal()], VALUE_TOLERANCE);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void coldGateFollowsTheTemperatureAndThePins(GameTestHelper helper) {
        WeatherLaw law = new WeatherLaw();
        helper.assertTrue(law.isColdEnoughToSnow(), "A new law is not cold enough to snow");
        update(law, 0.0, FULL, 0.0F, Double.NaN, 50.0);
        helper.assertTrue(law.isColdEnoughToSnow(), "A law without a temperature is not cold enough to snow");
        update(law, 0.0, FULL, 0.0F, -20.0, 50.0);
        helper.assertTrue(law.isColdEnoughToSnow(), "-20 C is not cold enough to snow");
        law.reset();
        update(law, 0.0, FULL, 0.0F, WeatherLaw.MELTING_CELSIUS, 50.0);
        helper.assertTrue(law.isColdEnoughToSnow(), "The melting point is not cold enough to snow");
        law.reset();
        update(law, 0.0, FULL, 0.0F, 5.0, 50.0);
        helper.assertFalse(law.isColdEnoughToSnow(), "5 C is cold enough to snow");
        update(law, 0.0, FULL, 0.0F, true, 5.0, 50.0);
        helper.assertTrue(law.isColdEnoughToSnow(), "A held weather at 5 C does not snow");
        law.pinWeather(WeatherLaw.PinnedWeather.SNOW);
        update(law, 0.0, FULL, 0.0F, 5.0, 50.0);
        helper.assertTrue(law.isColdEnoughToSnow(), "A pinned weather at 5 C does not snow");
        law.pinTemperature(5.0);
        update(law, 0.0, FULL, 0.0F, 5.0, 50.0);
        helper.assertFalse(law.isColdEnoughToSnow(), "A pinned weather at a pinned 5 C snows");
        update(law, 0.0, FULL, 0.0F, true, 5.0, 50.0);
        helper.assertFalse(law.isColdEnoughToSnow(), "A held weather at a pinned 5 C snows");
        law.pinWeather(null);
        law.pinTemperature(-5.0);
        update(law, 0.0, FULL, 0.0F, 5.0, 50.0);
        helper.assertTrue(law.isColdEnoughToSnow(), "A pinned -5 C over a surface at 5 C does not snow");
        law.pinTemperature(Double.NaN);
        update(law, 1.0, FULL, 0.0F, 5.0, 50.0);
        helper.assertFalse(law.isColdEnoughToSnow(), "The surface at 5 C snows after the pin was let go");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void blowingSnowLawFollowsWindAndFreshness(GameTestHelper helper) {
        assertClose(helper, "wind factor at 40", BlowingSnowLaw.windFactor(40.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "wind factor at 45", BlowingSnowLaw.windFactor(45.0), 0.0, VALUE_TOLERANCE);
        double t65 = (65.0 - 45.0) / (80.0 - 45.0);
        assertClose(helper, "wind factor at 65", BlowingSnowLaw.windFactor(65.0), t65 * t65 * (3.0 - 2.0 * t65),
                VALUE_TOLERANCE);
        assertClose(helper, "wind factor at 80", BlowingSnowLaw.windFactor(80.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "wind factor at 100", BlowingSnowLaw.windFactor(100.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "wind factor of NaN", BlowingSnowLaw.windFactor(Double.NaN), 0.0, VALUE_TOLERANCE);

        assertClose(helper, "freshness while snowing", BlowingSnowLaw.freshness(100.0, true), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "freshness at hour 0", BlowingSnowLaw.freshness(0.0, false), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "freshness at hour 24", BlowingSnowLaw.freshness(24.0, false), Math.exp(-1.0),
                VALUE_TOLERANCE);
        assertClose(helper, "freshness at hour 48", BlowingSnowLaw.freshness(48.0, false),
                BlowingSnowLaw.FRESHNESS_FLOOR, VALUE_TOLERANCE);
        assertClose(helper, "freshness with no recent snow", BlowingSnowLaw.freshness(Double.POSITIVE_INFINITY, false),
                BlowingSnowLaw.FRESHNESS_FLOOR, VALUE_TOLERANCE);
        assertClose(helper, "freshness of NaN", BlowingSnowLaw.freshness(Double.NaN, false),
                BlowingSnowLaw.FRESHNESS_FLOOR, VALUE_TOLERANCE);

        assertClose(helper, "amount at wind 90 fresh", BlowingSnowLaw.amount(90.0, 0.0, false), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "amount at wind 90 old", BlowingSnowLaw.amount(90.0, 48.0, false),
                BlowingSnowLaw.FRESHNESS_FLOOR, VALUE_TOLERANCE);
        assertClose(helper, "amount at wind 90 snowing old history", BlowingSnowLaw.amount(90.0, 48.0, true), 1.0,
                VALUE_TOLERANCE);
        assertClose(helper, "scale height at amount 0", BlowingSnowLaw.heightScale(0.0),
                BlowingSnowLaw.MINIMUM_HEIGHT_SCALE, VALUE_TOLERANCE);
        assertClose(helper, "scale height at amount 1", BlowingSnowLaw.heightScale(1.0),
                BlowingSnowLaw.MAXIMUM_HEIGHT_SCALE, VALUE_TOLERANCE);

        double groundExtinction = BlowingSnowLaw.groundExtinction(32.0, 1.0);
        assertClose(helper, "ground extinction at visibility 32", groundExtinction,
                HeightFog.extinctionFromVisibility(32.0), VALUE_TOLERANCE);
        assertClose(helper, "extinction below ground", BlowingSnowLaw.extinctionAt(groundExtinction, 3.0, 62.5, 63.0),
                0.0, VALUE_TOLERANCE);
        assertClose(helper, "extinction at ground", BlowingSnowLaw.extinctionAt(groundExtinction, 3.0, 63.0, 63.0),
                groundExtinction, VALUE_TOLERANCE);
        assertClose(helper, "extinction one scale height up",
                BlowingSnowLaw.extinctionAt(groundExtinction, 3.0, 66.0, 63.0), groundExtinction * Math.exp(-1.0),
                VALUE_TOLERANCE);

        // Compare closed-form segment integral against numerical midpoint integration across level, rising, and
        // ground-crossing segments:
        double[][] cases = {
                {63.0, 0.0, 0.0, 10.0},
                {64.6, 0.0, 2.0, 12.0},
                {61.0, 0.0, 0.0, 10.0},
                {64.0, 0.3, 0.0, 15.0},
                {62.0, 0.5, 0.0, 10.0},
                {65.0, -0.5, 0.0, 10.0}
        };
        for (int index = 0; index < cases.length; index++) {
            double eyeY = cases[index][0];
            double unitY = cases[index][1];
            double enter = cases[index][2];
            double exit = cases[index][3];
            double actual = BlowingSnowLaw.segmentOpticalDepth(groundExtinction, 2.5, 63.0, eyeY, unitY, enter, exit);
            double numeric = integrateBlowingNumerically(groundExtinction, 2.5, 63.0, eyeY, unitY, enter, exit, 4096);
            assertClose(helper, "blowing segment integral case " + index, actual, numeric, 1.0e-5);
        }
        assertClose(helper, "structure share off", BlowingSnowLaw.structureShare(0.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "structure share raised to minimum", BlowingSnowLaw.structureShare(0.2),
                BlowingSnowLaw.STRUCTURE_MINIMUM_SHARE, VALUE_TOLERANCE);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void weatherLawSplitsBlowingSnowAndPinsHours(GameTestHelper helper) {
        WeatherLaw law = new WeatherLaw();
        // Clear windy day on fresh snow: falling snow extinction stays 0 while blowing snow is active.
        law.update(0.0, 0.0F, 0.0F, false, -30.0, 90.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, DAY_TICKS, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 0.0, true, 32.0);
        assertClose(helper, "falling snow extinction on clear windy day", law.referenceExtinction(), 0.0,
                VALUE_TOLERANCE);
        assertClose(helper, "blowing amount on clear windy fresh snow", law.blowingAmount(), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "blowing ground extinction on clear windy fresh snow", law.blowingExtinction(),
                HeightFog.extinctionFromVisibility(32.0), VALUE_TOLERANCE);
        assertClose(helper, "blowing scale height at full amount", law.blowingHeightScale(),
                BlowingSnowLaw.MAXIMUM_HEIGHT_SCALE, VALUE_TOLERANCE);

        // Off switch disables blowing snow cleanly.
        law.update(0.0, 0.0F, 0.0F, false, -30.0, 90.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, DAY_TICKS, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 0.0, false, 32.0);
        assertClose(helper, "blowing extinction when disabled", law.blowingExtinction(), 0.0, VALUE_TOLERANCE);

        // Pinning hoursSinceSnow overrides climate history.
        law.pinHoursSinceSnow(48.0);
        law.update(0.0, 0.0F, 0.0F, false, -30.0, 90.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, DAY_TICKS, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 0.0, true, 32.0);
        assertClose(helper, "pinned hours since snow", law.hoursSinceSnow(), 48.0, VALUE_TOLERANCE);
        assertClose(helper, "blowing amount with pinned old snow", law.blowingAmount(), BlowingSnowLaw.FRESHNESS_FLOOR,
                VALUE_TOLERANCE);

        // Warm biome closes the cold gate and stops blowing snow too.
        law.reset();
        law.update(0.0, 0.0F, 0.0F, false, 5.0, 90.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, DAY_TICKS, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 0.0, true, 32.0);
        assertClose(helper, "blowing extinction above melting point", law.blowingExtinction(), 0.0, VALUE_TOLERANCE);

        law.pinHoursSinceSnow(Double.NaN);
        law.reset();
        assertClose(helper, "blowing extinction immediately after reset", law.blowingExtinction(), 0.0, VALUE_TOLERANCE);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void fogDayLawFollowsTimeWindHumidityAndProfile(GameTestHelper helper) {
        assertClose(helper, "day hour at sunrise", FogDayLaw.dayHour(0.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "day hour at hour 1", FogDayLaw.dayHour(1000.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "day hour at sunset", FogDayLaw.dayHour(12000.0), 12.0, VALUE_TOLERANCE);
        assertClose(helper, "day hour wraps at 24000", FogDayLaw.dayHour(24000.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "negative day hour wraps", FogDayLaw.dayHour(-1000.0), 23.0, VALUE_TOLERANCE);
        assertNaN(helper, "day hour of NaN", FogDayLaw.dayHour(Double.NaN));

        assertClose(helper, "time factor at sunset", FogDayLaw.timeFactor(12000.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "time factor halfway through evening ramp", FogDayLaw.timeFactor(12500.0), 0.5,
                VALUE_TOLERANCE);
        assertClose(helper, "time factor one hour after sunset", FogDayLaw.timeFactor(13000.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "time factor at midnight", FogDayLaw.timeFactor(18000.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "time factor at sunrise", FogDayLaw.timeFactor(0.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "time factor at wrapped sunrise", FogDayLaw.timeFactor(24000.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "time factor three hours after sunrise", FogDayLaw.timeFactor(3000.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "time factor halfway through morning burn-off", FogDayLaw.timeFactor(3500.0), 0.5,
                VALUE_TOLERANCE);
        assertClose(helper, "time factor four hours after sunrise", FogDayLaw.timeFactor(4000.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "time factor at noon", FogDayLaw.timeFactor(6000.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "time factor of NaN", FogDayLaw.timeFactor(Double.NaN), 0.0, VALUE_TOLERANCE);

        assertClose(helper, "wind factor at calm 0", FogDayLaw.windFactor(0.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "wind factor at calm 15", FogDayLaw.windFactor(15.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "wind factor halfway at 18.5", FogDayLaw.windFactor(18.5), 0.5, VALUE_TOLERANCE);
        assertClose(helper, "wind factor at 22", FogDayLaw.windFactor(22.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "wind factor of NaN", FogDayLaw.windFactor(Double.NaN), 0.0, VALUE_TOLERANCE);

        assertClose(helper, "humidity factor at 0", FogDayLaw.humidityFactor(0.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "humidity factor at 26", FogDayLaw.humidityFactor(26.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "humidity factor at 28", FogDayLaw.humidityFactor(28.0), 0.5, VALUE_TOLERANCE);
        assertClose(helper, "humidity factor at 30", FogDayLaw.humidityFactor(30.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "humidity factor at 50", FogDayLaw.humidityFactor(50.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "humidity factor of NaN", FogDayLaw.humidityFactor(Double.NaN), 0.0, VALUE_TOLERANCE);

        assertClose(helper, "target intensity on calm humid clear sunrise",
                FogDayLaw.targetIntensity(5.0, 40.0, 0.0, 1000.0), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "target intensity while snowing",
                FogDayLaw.targetIntensity(5.0, 40.0, 1.0, 1000.0), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "target intensity at half snowfall",
                FogDayLaw.targetIntensity(5.0, 40.0, 0.5, 1000.0), 0.5, VALUE_TOLERANCE);
        assertClose(helper, "target intensity at noon",
                FogDayLaw.targetIntensity(5.0, 40.0, 0.0, 6000.0), 0.0, VALUE_TOLERANCE);

        double topY = 79.0;
        assertClose(helper, "height factor inside valley", FogDayLaw.heightFactor(63.0, topY), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "height factor at fade bottom", FogDayLaw.heightFactor(71.0, topY), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "height factor halfway in fade band", FogDayLaw.heightFactor(75.0, topY), 0.5,
                VALUE_TOLERANCE);
        assertClose(helper, "height factor at top", FogDayLaw.heightFactor(79.0, topY), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "height factor above top", FogDayLaw.heightFactor(85.0, topY), 0.0, VALUE_TOLERANCE);

        double layerExtinction = FogDayLaw.extinction(48.0, 1.0);
        assertClose(helper, "fog day extinction at visibility 48", layerExtinction,
                HeightFog.extinctionFromVisibility(48.0), VALUE_TOLERANCE);
        double[][] cases = {
                {64.5, 0.0, 0.0, 20.0},
                {75.0, 0.0, 0.0, 20.0},
                {85.0, 0.0, 0.0, 20.0},
                {64.0, 0.5, 0.0, 50.0},
                {85.0, -0.5, 0.0, 50.0},
                {72.0, 0.25, 0.0, 20.0}
        };
        for (int index = 0; index < cases.length; index++) {
            double eyeY = cases[index][0];
            double unitY = cases[index][1];
            double enter = cases[index][2];
            double exit = cases[index][3];
            double actual = FogDayLaw.segmentOpticalDepth(layerExtinction, topY, eyeY, unitY, enter, exit);
            double numeric = integrateFogDayNumerically(layerExtinction, topY, eyeY, unitY, enter, exit, 4096);
            assertClose(helper, "fog day segment integral case " + index, actual, numeric, 1.0e-5);
        }
        assertClose(helper, "fog day segment strictly zero above top",
                FogDayLaw.segmentOpticalDepth(layerExtinction, topY, 85.0, 0.0, 0.0, 20.0), 0.0, VALUE_TOLERANCE);

        assertClose(helper, "coverage factor at midpoint", FogDayLaw.coverageFactor(0.5, 0.3), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "coverage factor at 0", FogDayLaw.coverageFactor(0.0, 0.3), 0.7, VALUE_TOLERANCE);
        assertClose(helper, "coverage factor at 1", FogDayLaw.coverageFactor(1.0, 0.3), 1.3, VALUE_TOLERANCE);
        assertClose(helper, "coverage factor with modulation off", FogDayLaw.coverageFactor(0.0, 0.0), 1.0,
                VALUE_TOLERANCE);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void weatherLawComputesFogDaysAndPinsHumidity(GameTestHelper helper) {
        WeatherLaw law = new WeatherLaw();
        double topY = 79.0;
        // Calm humid sunrise clear: fog day active, falling and blowing extinctions 0, decay length = FogDayLaw.DECAY_LENGTH.
        law.update(0.0, 0.0F, 0.0F, false, -30.0, 5.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, 1000.0, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 48.0, true, 32.0, 40.0, true, 48.0, topY);
        assertClose(helper, "falling snow extinction on fog day", law.referenceExtinction(), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "blowing extinction on calm fog day", law.blowingExtinction(), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "fog day intensity on calm humid sunrise", law.fogDayIntensity(), 1.0, VALUE_TOLERANCE);
        assertClose(helper, "fog day extinction on calm humid sunrise", law.fogDayExtinction(),
                HeightFog.extinctionFromVisibility(48.0), VALUE_TOLERANCE);
        assertClose(helper, "fog day topY", law.fogDayTopY(), topY, VALUE_TOLERANCE);
        assertClose(helper, "fog day decay length", law.decayLength(), FogDayLaw.DECAY_LENGTH, VALUE_TOLERANCE);

        // Warm air (+5 C) closes the cold gate for snow, while valley fog days still form.
        law.reset();
        law.update(0.0, 0.0F, 0.0F, false, 5.0, 5.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, 1000.0, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 48.0, true, 32.0, 40.0, true, 48.0, topY);
        helper.assertFalse(law.isColdEnoughToSnow(), "Warm air at 5 C did not close the snow cold gate");
        assertClose(helper, "fog day intensity in warm valley", law.fogDayIntensity(), 1.0, VALUE_TOLERANCE);

        // Off switch disables fog days immediately, and re-enabling snaps straight back on.
        law.update(0.0, 0.0F, 0.0F, false, -30.0, 5.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, 1000.0, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 48.0, true, 32.0, 40.0, false, 48.0, topY);
        assertClose(helper, "fog day intensity when disabled", law.fogDayIntensity(), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "fog day extinction when disabled", law.fogDayExtinction(), 0.0, VALUE_TOLERANCE);
        law.update(0.0, 0.0F, 0.0F, false, -30.0, 5.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, 1000.0, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 48.0, true, 32.0, 40.0, true, 48.0, topY);
        assertClose(helper, "fog day intensity snapped back when re-enabled", law.fogDayIntensity(), 1.0,
                VALUE_TOLERANCE);

        // In normal play, a drop in climate humidity glides smoothly over 10 s instead of popping.
        law.update(1.0, 0.0F, 0.0F, false, -30.0, 5.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, 1020.0, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 48.0, true, 32.0, 0.0, true, 48.0, topY);
        double expectedGlide = Math.exp(-1.0 / FogDayLaw.INTENSITY_TIME_CONSTANT_SECONDS);
        assertClose(helper, "fog day intensity gliding down after humidity drop", law.fogDayIntensity(), expectedGlide,
                VALUE_TOLERANCE);

        // Jumping day time to noon snaps fog day off immediately.
        law.update(0.05, 0.0F, 0.0F, false, -30.0, 5.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, 6000.0, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 48.0, true, 32.0, 40.0, true, 48.0, topY);
        assertClose(helper, "fog day intensity snapped off at noon", law.fogDayIntensity(), 0.0, VALUE_TOLERANCE);

        // Pinning humidity overrides climate humidity and snaps immediately.
        law.pinHumidity(40.0);
        law.update(0.0, 0.0F, 0.0F, false, -30.0, 5.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, 1000.0, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 48.0, true, 32.0, 0.0, true, 48.0, topY);
        assertClose(helper, "pinned humidity value", law.humidity(), 40.0, VALUE_TOLERANCE);
        assertClose(helper, "fog day intensity with pinned humidity", law.fogDayIntensity(), 1.0, VALUE_TOLERANCE);

        // Snowing shuts down fog days.
        law.pinWeather(WeatherLaw.PinnedWeather.SNOW);
        law.update(0.0, 0.0F, 0.0F, false, -30.0, 5.0, SNOW_VISIBILITY, BLIZZARD_VISIBILITY, HEIGHT_SCALE,
                SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, 1000.0, SNOW_STRUCTURE_SHARE,
                BLIZZARD_STRUCTURE_SHARE, 48.0, true, 32.0, 40.0, true, 48.0, topY);
        assertClose(helper, "fog day intensity while snowing", law.fogDayIntensity(), 0.0, VALUE_TOLERANCE);

        law.pinWeather(null);
        law.pinHumidity(Double.NaN);
        law.reset();
        assertNaN(helper, "humidity immediately after reset", law.humidity());
        assertClose(helper, "fog day intensity immediately after reset", law.fogDayIntensity(), 0.0, VALUE_TOLERANCE);
        assertClose(helper, "fog day extinction immediately after reset", law.fogDayExtinction(), 0.0, VALUE_TOLERANCE);
        helper.succeed();
    }

    private static double integrateFogDayNumerically(double layerExtinction, double topY, double eyeY, double unitY,
            double enter, double exit, int steps) {
        double bottomY = topY - FogDayLaw.TOP_FADE_HEIGHT;
        double[] cuts = new double[4];
        int count = 0;
        cuts[count++] = enter;
        if (unitY != 0.0) {
            double cBottom = (bottomY - eyeY) / unitY;
            if (cBottom > enter && cBottom < exit) {
                cuts[count++] = cBottom;
            }
            double cTop = (topY - eyeY) / unitY;
            if (cTop > enter && cTop < exit) {
                cuts[count++] = cTop;
            }
        }
        cuts[count++] = exit;
        java.util.Arrays.sort(cuts, 0, count);
        double total = 0.0;
        for (int segment = 0; segment < count - 1; segment++) {
            double start = cuts[segment];
            double end = cuts[segment + 1];
            if (!(end > start)) {
                continue;
            }
            double step = (end - start) / steps;
            for (int index = 0; index < steps; index++) {
                double s = start + (index + 0.5) * step;
                double y = eyeY + s * unitY;
                total += FogDayLaw.extinctionAt(layerExtinction, y, topY) * step;
            }
        }
        return total;
    }

    private static double integrateBlowingNumerically(double groundExtinction, double heightScale, double groundHeight,
            double eyeY, double unitY, double enter, double exit, int steps) {
        if (unitY != 0.0) {
            double cross = (groundHeight - eyeY) / unitY;
            if (cross > enter && cross < exit) {
                return integrateBlowingRange(groundExtinction, heightScale, groundHeight, eyeY, unitY, enter, cross,
                        steps)
                        + integrateBlowingRange(groundExtinction, heightScale, groundHeight, eyeY, unitY, cross, exit,
                                steps);
            }
        }
        return integrateBlowingRange(groundExtinction, heightScale, groundHeight, eyeY, unitY, enter, exit, steps);
    }

    private static double integrateBlowingRange(double groundExtinction, double heightScale, double groundHeight,
            double eyeY, double unitY, double start, double end, int steps) {
        double step = (end - start) / steps;
        double sum = 0.0;
        for (int index = 0; index < steps; index++) {
            double s = start + (index + 0.5) * step;
            double y = eyeY + s * unitY;
            sum += BlowingSnowLaw.extinctionAt(groundExtinction, heightScale, y, groundHeight) * step;
        }
        return sum;
    }

    private static void update(WeatherLaw law, double stepSeconds, float rainLevel, float thunderLevel,
            double surfaceTemperature, double windLevel) {
        update(law, stepSeconds, rainLevel, thunderLevel, false, surfaceTemperature, windLevel);
    }

    private static void update(WeatherLaw law, double stepSeconds, float rainLevel, float thunderLevel,
            boolean weatherHeld, double surfaceTemperature, double windLevel) {
        law.update(stepSeconds, rainLevel, thunderLevel, weatherHeld, surfaceTemperature, windLevel, SNOW_VISIBILITY,
                BLIZZARD_VISIBILITY, HEIGHT_SCALE, SNOW_DECAY_LENGTH, BLIZZARD_DECAY_LENGTH, WIND_SCALE, DAY_TICKS,
                SNOW_STRUCTURE_SHARE, BLIZZARD_STRUCTURE_SHARE);
    }

    private static void assertRow(GameTestHelper helper, String caseName, double[] weights, int row) {
        for (ShapeCategory type : ShapeCategory.values()) {
            assertClose(helper, "the " + typeName(type) + " share " + caseName, weights[type.ordinal()],
                    SnowCrystalMix.rowWeight(row, type), VALUE_TOLERANCE);
        }
    }

    private static void assertShares(GameTestHelper helper, String caseName, double gameCelsius, double windLevel,
            double expectedSizeShare, double expectedFallShare) {
        double[] weights = new double[SnowCrystalMix.TYPE_COUNT];
        SnowCrystalMix.weigh(gameCelsius, windLevel, weights);
        assertClose(helper, "the size share of " + caseName, SnowCrystalMix.sizeShare(weights), expectedSizeShare,
                VALUE_TOLERANCE);
        assertClose(helper, "the fall share of " + caseName, SnowCrystalMix.fallShare(weights), expectedFallShare,
                VALUE_TOLERANCE);
    }

    private static String typeName(ShapeCategory type) {
        return type.name().toLowerCase(Locale.ROOT);
    }

    private static double sum(double[] weights) {
        double sum = 0.0;
        for (double weight : weights) {
            sum += weight;
        }
        return sum;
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
