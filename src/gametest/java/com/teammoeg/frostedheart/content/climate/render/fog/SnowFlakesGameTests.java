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
 * Checks the Java twin of the snowflakes: the periodic box, the count drawn from the fog's extinction, the fades, the
 * spreads of each flake's own values, and the drift cap.
 */
@GameTestHolder("frostedheart_weather")
@PrefixGameTestTemplate(false)
public final class SnowFlakesGameTests {
    private static final double TOLERANCE = 1.0e-9;
    private static final double BOX_SIDE = 40.0;

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void flakesWrapIntoTheBoxAndDrawTheirNearestCopy(GameTestHelper helper) {
        checkNear(helper, "wrap of -0.5", SnowFlakes.wrap(-0.5, BOX_SIDE), 39.5);
        checkNear(helper, "wrap of the side", SnowFlakes.wrap(BOX_SIDE, BOX_SIDE), 0.0);
        checkNear(helper, "wrap of 85.25", SnowFlakes.wrap(85.25, BOX_SIDE), 5.25);
        checkNear(helper, "nearest copy of 39 from 1", SnowFlakes.nearestCopyOffset(39.0, 1.0, BOX_SIDE), -2.0);
        checkNear(helper, "nearest copy of 5 from 30", SnowFlakes.nearestCopyOffset(5.0, 30.0, BOX_SIDE), 15.0);
        // A flake that wraps from the top of the box to its bottom moves on by its step, seen from a camera inside:
        double before = SnowFlakes.nearestCopyOffset(39.9, 0.5, BOX_SIDE);
        double after = SnowFlakes.nearestCopyOffset(SnowFlakes.step(39.9, 1.0, 0.2, BOX_SIDE), 0.5, BOX_SIDE);
        checkNear(helper, "step across the wrap", after - before, 0.2);
        // A camera far from the origin sees the same offsets as one inside the box:
        double farCamera = 1.0e7 + 0.5;
        checkNear(helper, "nearest copy from a far camera",
                SnowFlakes.nearestCopyOffset(39.9, SnowFlakes.wrap(farCamera, BOX_SIDE), BOX_SIDE), before);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void flakeCountFollowsTheFogsExtinction(GameTestHelper helper) {
        double extinction = 3.912 / 80.0;
        double share = 0.12;
        double size = 0.08;
        double asked = SnowFlakes.askedCount(extinction, share, size, BOX_SIDE);
        double covered = asked / (BOX_SIDE * BOX_SIDE * BOX_SIDE) * SnowFlakes.meanArea(size);
        helper.assertTrue(Math.abs(covered - share * extinction) < 1.0e-12, "the flakes cover " + covered
                + " per block instead of " + share * extinction);
        // The size share 0.5 + 2 u^3 of an even unit u has the mean square 0.25 + 2 * 0.5 * 2 / 4 + 4 / 7:
        double expectedArea = 0.25 * Math.PI * size * size * (0.25 + 0.5 + 4.0 / 7.0);
        checkNear(helper, "mean area", SnowFlakes.meanArea(size), expectedArea);
        checkNear(helper, "drawn count below the capacity", SnowFlakes.drawnCount(extinction, share, size, BOX_SIDE),
                asked);
        checkNear(helper, "drawn count of a dense fog", SnowFlakes.drawnCount(1.0, 1.0, size, BOX_SIDE),
                SnowFlakes.CAPACITY);
        checkNear(helper, "count without fog", SnowFlakes.drawnCount(0.0, share, size, BOX_SIDE), 0.0);
        checkNear(helper, "count of a NaN extinction", SnowFlakes.drawnCount(Double.NaN, share, size, BOX_SIDE), 0.0);
        checkNear(helper, "count of size 0", SnowFlakes.drawnCount(extinction, share, 0.0, BOX_SIDE), 0.0);
        checkNear(helper, "first flake at a count of 1024", SnowFlakes.countWeight(0, 1024.0), 1.0);
        checkNear(helper, "last flake at a count of 1024", SnowFlakes.countWeight(1023, 1024.0), 1.0 / 1024.0);
        checkNear(helper, "flake past the count", SnowFlakes.countWeight(2000, 1024.0), 0.0);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void streaksAndShelterFadeAsTheyShould(GameTestHelper helper) {
        checkNear(helper, "a flake at rest", SnowFlakes.streakShare(1.0, 0.0), 1.0);
        checkNear(helper, "a streak of pi / 2 pixels", SnowFlakes.streakShare(1.0, 0.5 * Math.PI), 0.5);
        double weightSum = 0.0;
        int flakes = 100000;
        for (int flake = 0; flake < flakes; flake++) {
            double open = SnowFlakes.shelterWeight(flake, 1.0);
            double covered = SnowFlakes.shelterWeight(flake, 0.0);
            if (open != 1.0 || covered != 0.0) {
                helper.fail("flake " + flake + " shows " + open + " in the open and " + covered + " under cover");
                return;
            }
            weightSum += SnowFlakes.shelterWeight(flake, 0.5);
        }
        double meanWeight = weightSum / flakes;
        helper.assertTrue(Math.abs(meanWeight - 0.5) < 0.01, "flakes show " + meanWeight
                + " at the share 0.5 on average instead of 0.5");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void flakeValuesSpreadEvenlyWithinTheirRanges(GameTestHelper helper) {
        int flakes = SnowFlakes.CAPACITY;
        double unitSum = 0.0;
        double fallSum = 0.0;
        double sizeSum = 0.0;
        double squaredSizeSum = 0.0;
        int largeClumps = 0;
        int[] shapeCounts = new int[SnowFlakes.SHAPE_COUNT];
        int turningLeft = 0;
        for (int flake = 0; flake < flakes; flake++) {
            double unit = SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_X);
            double fall = SnowFlakes.fallShare(flake);
            double size = SnowFlakes.sizeShare(flake);
            double rate = Math.abs(SnowFlakes.flutterRate(flake));
            if (!(unit >= 0.0 && unit < 1.0) || !(fall >= SnowFlakes.SLOWEST_FALL_SHARE
                    && fall < SnowFlakes.FASTEST_FALL_SHARE) || !(size >= SnowFlakes.SMALLEST_SIZE_SHARE
                    && size < SnowFlakes.LARGEST_SIZE_SHARE) || !(rate > 2.0 * Math.PI / SnowFlakes.LONGEST_FLUTTER_PERIOD
                    - TOLERANCE && rate <= 2.0 * Math.PI / SnowFlakes.SHORTEST_FLUTTER_PERIOD + TOLERANCE)) {
                helper.fail("flake " + flake + " has the unit " + unit + ", fall share " + fall + ", size share "
                        + size + " and flutter rate " + rate + ", outside their ranges");
                return;
            }
            unitSum += unit;
            fallSum += fall;
            sizeSum += size;
            squaredSizeSum += size * size;
            if (size > 2.0) {
                largeClumps++;
            }
            shapeCounts[SnowFlakes.shapeIndex(flake)]++;
            if (SnowFlakes.flutterRate(flake) < 0.0) {
                turningLeft++;
            }
        }
        double meanUnit = unitSum / flakes;
        double meanFall = fallSum / flakes;
        double meanSize = sizeSum / flakes;
        double meanSquaredSize = squaredSizeSum / flakes;
        double largeShare = (double) largeClumps / flakes;
        double leftShare = (double) turningLeft / flakes;
        helper.assertTrue(Math.abs(meanUnit - 0.5) < 0.005, "the mean unit is " + meanUnit + " instead of 0.5");
        helper.assertTrue(Math.abs(meanFall - 1.0) < 0.005, "the mean fall share is " + meanFall + " instead of 1");
        helper.assertTrue(Math.abs(meanSize - 1.0) < 0.005, "the mean size share is " + meanSize + " instead of 1");
        helper.assertTrue(Math.abs(meanSquaredSize / SnowFlakes.MEAN_SQUARED_SIZE_SHARE - 1.0) < 0.01, "the mean "
                + "square of the size share is " + meanSquaredSize + " instead of "
                + SnowFlakes.MEAN_SQUARED_SIZE_SHARE);
        // A share above 2 needs u^3 above 0.75, which about 9% of the flakes reach:
        helper.assertTrue(largeShare > 0.08 && largeShare < 0.10, largeShare + " of the flakes are large clumps "
                + "instead of about 0.09");
        for (int shape = 0; shape < SnowFlakes.SHAPE_COUNT; shape++) {
            double shapeShare = (double) shapeCounts[shape] / flakes;
            helper.assertTrue(Math.abs(shapeShare * SnowFlakes.SHAPE_COUNT - 1.0) < 0.05, "shape " + shape + " is "
                    + "taken by " + shapeShare + " of the flakes instead of " + 1.0 / SnowFlakes.SHAPE_COUNT);
        }
        helper.assertTrue(Math.abs(leftShare - 0.5) < 0.01, leftShare + " of the flakes turn one way instead of 0.5");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void shapeTilesKeepTheDotsAreaAndShapeStreaksStayShort(GameTestHelper helper) {
        double[] coverages = {0.05, 0.1, 0.27, 1.0};
        for (double coverage : coverages) {
            double halfSide = SnowFlakes.shapeTileScale(coverage);
            // A shape of this coverage on a tile of side 2 * halfSide blocks as much light as a disc of radius 1:
            checkNear(helper, "area blocked at the coverage " + coverage, coverage * 4.0 * halfSide * halfSide,
                    Math.PI);
        }
        checkNear(helper, "tile of an empty shape", SnowFlakes.shapeTileScale(0.0), 0.0);
        checkNear(helper, "tile of a NaN coverage", SnowFlakes.shapeTileScale(Double.NaN), 0.0);
        checkNear(helper, "streak of a dot", SnowFlakes.cappedStreakLength(30.0, 4.0, 0.0), 30.0);
        checkNear(helper, "streak of a full shape", SnowFlakes.cappedStreakLength(30.0, 4.0, 1.0),
                SnowFlakes.LONGEST_SHAPE_STREAK * 4.0);
        checkNear(helper, "streak of a half shape", SnowFlakes.cappedStreakLength(30.0, 4.0, 0.5),
                0.5 * (30.0 + SnowFlakes.LONGEST_SHAPE_STREAK * 4.0));
        checkNear(helper, "short streak of a full shape", SnowFlakes.cappedStreakLength(2.0, 4.0, 1.0), 2.0);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void driftCapKeepsFlakesSteepAndLeavesLightWind(GameTestHelper helper) {
        double snowMaxDrift = 4.0;
        double blizzardMaxDrift = 10.0;
        checkNear(helper, "maxDrift in plain snow", SnowFlakes.maxDrift(snowMaxDrift, blizzardMaxDrift, 0.0),
                snowMaxDrift);
        checkNear(helper, "maxDrift halfway", SnowFlakes.maxDrift(snowMaxDrift, blizzardMaxDrift, 0.5), 7.0);
        checkNear(helper, "maxDrift in a blizzard", SnowFlakes.maxDrift(snowMaxDrift, blizzardMaxDrift, 1.0),
                blizzardMaxDrift);
        double[] fallSpeeds = {0.6, 1.2, 1.8};
        for (double fallSpeed : fallSpeeds) {
            double limit = snowMaxDrift * fallSpeed;
            double previous = 0.0;
            for (int step = 1; step <= 400; step++) {
                double windSpeed = 0.01 * step * limit;
                double drift = SnowFlakes.driftSpeed(windSpeed, fallSpeed, snowMaxDrift);
                if (!(drift > previous) || !(drift < limit) || !(drift <= windSpeed)) {
                    helper.fail("a flake falling at " + fallSpeed + " in a wind of " + windSpeed + " drifts at " + drift
                            + ", after " + previous + " in a lighter wind, against the limit " + limit);
                    return;
                }
                previous = drift;
            }
            double light = SnowFlakes.driftSpeed(0.1 * limit, fallSpeed, snowMaxDrift);
            checkNear(helper, "light wind drift", light, 0.1 * limit / 1.1);
            double strong = SnowFlakes.driftSpeed(3.0 * limit, fallSpeed, snowMaxDrift);
            checkNear(helper, "strong wind drift", strong, 0.75 * limit);
        }
        // Plain snow across wind levels 10, 50 and 100 rises visibly without reaching 4 blocks sideways per fall block:
        double snowDrift10 = SnowFlakes.driftSpeed(SnowFlakes.windSpeed(1.2, 0.5), 0.6, snowMaxDrift);
        double snowDrift50 = SnowFlakes.driftSpeed(SnowFlakes.windSpeed(6.0, 0.5), 0.6, snowMaxDrift);
        double snowDrift100 = SnowFlakes.driftSpeed(SnowFlakes.windSpeed(12.0, 0.5), 0.6, snowMaxDrift);
        helper.assertTrue(snowDrift10 < snowDrift50 && snowDrift50 < snowDrift100,
                "plain snow drift did not rise across wind 10, 50, 100: " + snowDrift10 + ", " + snowDrift50 + ", "
                        + snowDrift100);
        helper.assertTrue(snowDrift50 / 0.6 < 3.0,
                "plain snow at wind 50 drifts too flat: " + (snowDrift50 / 0.6) + " blocks per fall block");
        helper.assertTrue(snowDrift100 > 1.2 * snowDrift50,
                "plain snow wind 100 (" + snowDrift100 + ") is not clearly faster than wind 50 (" + snowDrift50 + ")");
        // Blizzard across wind levels 50, 90 and 100 goes faster and flatter than plain snow:
        double blizzardDrift50 = SnowFlakes.driftSpeed(SnowFlakes.windSpeed(6.0, 0.5), 1.8, blizzardMaxDrift);
        double blizzardDrift90 = SnowFlakes.driftSpeed(SnowFlakes.windSpeed(10.8, 0.5), 1.8, blizzardMaxDrift);
        double blizzardDrift100 = SnowFlakes.driftSpeed(SnowFlakes.windSpeed(12.0, 0.5), 1.8, blizzardMaxDrift);
        helper.assertTrue(blizzardDrift50 < blizzardDrift90 && blizzardDrift90 < blizzardDrift100,
                "blizzard drift did not rise across wind 50, 90, 100: " + blizzardDrift50 + ", " + blizzardDrift90
                        + ", " + blizzardDrift100);
        helper.assertTrue(blizzardDrift90 > 1.5 * blizzardDrift50,
                "blizzard wind 90 (" + blizzardDrift90 + ") is not clearly faster than wind 50 (" + blizzardDrift50
                        + ")");
        // With the drift cap decoupled from crystal fall share, total flake speed never drops as wind rises 10..100:
        double[] weights = new double[SnowCrystalMix.TYPE_COUNT];
        for (double temperature : new double[] {-15.0, -30.0, -50.0, -75.0}) {
            for (double storm : new double[] {0.0, 1.0}) {
                double baseFall = SnowFlakes.fallSpeed(0.6, 1.8, storm);
                double maxDrift = SnowFlakes.maxDrift(snowMaxDrift, blizzardMaxDrift, storm);
                double previousTotal = 0.0;
                for (int windLevel = 10; windLevel <= 100; windLevel += 10) {
                    SnowCrystalMix.weigh(temperature, windLevel, weights);
                    double fall = baseFall * SnowCrystalMix.fallShare(weights);
                    double drift = SnowFlakes.driftSpeed(SnowFlakes.windSpeed(0.12 * windLevel, 0.5), baseFall,
                            maxDrift);
                    double total = Math.hypot(drift, fall);
                    helper.assertTrue(total > previousTotal, "total flake speed dropped at " + temperature
                            + " C, storm " + storm + ", wind " + windLevel + ": " + total + " <= " + previousTotal);
                    previousTotal = total;
                }
            }
        }
        checkNear(helper, "drift without a cap", SnowFlakes.driftSpeed(2.5, 0.6, Double.POSITIVE_INFINITY), 2.5);
        checkNear(helper, "drift with a huge cap", SnowFlakes.driftSpeed(2.5, 0.6, 1.0e12), 2.5);
        checkNear(helper, "drift with the cap 0", SnowFlakes.driftSpeed(2.5, 0.6, 0.0), 0.0);
        checkNear(helper, "drift in calm air", SnowFlakes.driftSpeed(0.0, 0.6, snowMaxDrift), 0.0);
        checkNear(helper, "drift in a NaN wind", SnowFlakes.driftSpeed(Double.NaN, 0.6, snowMaxDrift), 0.0);
        checkNear(helper, "drift at a NaN fall speed", SnowFlakes.driftSpeed(2.5, Double.NaN, snowMaxDrift), 0.0);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void adaptiveBoxTiersKeepColdBlizzardsDenseWithHysteresis(GameTestHelper helper) {
        double baseBox = 40.0;
        checkNear(helper, "tier 0 side", SnowFlakes.boxSideForTier(baseBox, 0), 40.0);
        checkNear(helper, "tier 1 side", SnowFlakes.boxSideForTier(baseBox, 1), 28.0);
        checkNear(helper, "tier 2 side", SnowFlakes.boxSideForTier(baseBox, 2), 20.0);
        checkNear(helper, "small base box floor", SnowFlakes.boxSideForTier(16.0, 2), 16.0);
        checkNear(helper, "fade width for 40-block box", SnowFlakes.boxFadeWidth(40.0, 4.0), 4.0);
        checkNear(helper, "fade width for 28-block box", SnowFlakes.boxFadeWidth(28.0, 4.0), 4.0);
        checkNear(helper, "fade width for 20-block box", SnowFlakes.boxFadeWidth(20.0, 4.0), 3.0);

        double snowExtinction = HeightFog.extinctionFromVisibility(300.0);
        double blizzardExtinction = HeightFog.extinctionFromVisibility(80.0);
        double share = 0.5;
        double[] weights = new double[SnowCrystalMix.TYPE_COUNT];
        // Normal snow at -30 C stays at tier 0:
        SnowCrystalMix.weigh(-30.0, 50.0, weights);
        double sizeMinus30 = 0.08 * SnowCrystalMix.sizeShare(weights);
        helper.assertTrue(SnowFlakes.chooseBoxTier(0, snowExtinction, share, sizeMinus30, baseBox) == 0,
                "plain snow at -30 C shrunk the box unnecessarily");
        // Blizzard at -30 C steps to tier 1 and covers 100% of its target area:
        int tierMinus30 = SnowFlakes.chooseBoxTier(0, blizzardExtinction, share, sizeMinus30, baseBox);
        helper.assertTrue(tierMinus30 == 1, "blizzard at -30 C chose tier " + tierMinus30 + " instead of 1");
        double areaMinus30 = coveredAreaPerBlock(blizzardExtinction, share, sizeMinus30,
                SnowFlakes.boxSideForTier(baseBox, tierMinus30));
        // Cold blizzards at -50 C and -75 C step to tier 2 and stay at least as dense as an unshrunk -30 C blizzard:
        SnowCrystalMix.weigh(-50.0, 90.0, weights);
        double sizeMinus50 = 0.08 * SnowCrystalMix.sizeShare(weights);
        int tierMinus50 = SnowFlakes.chooseBoxTier(tierMinus30, blizzardExtinction, share, sizeMinus50, baseBox);
        helper.assertTrue(tierMinus50 == 2, "blizzard at -50 C chose tier " + tierMinus50 + " instead of 2");
        double areaMinus50 = coveredAreaPerBlock(blizzardExtinction, share, sizeMinus50,
                SnowFlakes.boxSideForTier(baseBox, tierMinus50));
        helper.assertTrue(Math.abs(areaMinus50 - areaMinus30) < 1.0e-9,
                "blizzard at -50 C covered " + areaMinus50 + " instead of full target " + areaMinus30);
        SnowCrystalMix.weigh(-75.0, 90.0, weights);
        double sizeMinus75 = 0.08 * SnowCrystalMix.sizeShare(weights);
        int tierMinus75 = SnowFlakes.chooseBoxTier(tierMinus50, blizzardExtinction, share, sizeMinus75, baseBox);
        helper.assertTrue(tierMinus75 == 2, "blizzard at -75 C chose tier " + tierMinus75 + " instead of 2");
        double areaMinus75 = coveredAreaPerBlock(blizzardExtinction, share, sizeMinus75,
                SnowFlakes.boxSideForTier(baseBox, tierMinus75));
        double oldUnshrunkMinus30 = coveredAreaPerBlock(blizzardExtinction, share, sizeMinus30, baseBox);
        helper.assertTrue(areaMinus75 > oldUnshrunkMinus30,
                "blizzard at -75 C (" + areaMinus75 + ") is sparser than fixed-box -30 C (" + oldUnshrunkMinus30 + ")");

        // Hysteresis holds tier 1 between 0.75 * CAPACITY and CAPACITY at tier 0, then steps back up below 0.75:
        double extinctionAtCap = SnowFlakes.CAPACITY * SnowFlakes.meanArea(0.08) / (share * baseBox * baseBox * baseBox);
        helper.assertTrue(SnowFlakes.chooseBoxTier(1, 0.85 * extinctionAtCap, share, 0.08, baseBox) == 1,
                "tier 1 grew back inside the hysteresis band");
        helper.assertTrue(SnowFlakes.chooseBoxTier(1, 0.70 * extinctionAtCap, share, 0.08, baseBox) == 0,
                "tier 1 did not grow back below the hysteresis band");
        // A base box already at the minimum side never steps down:
        helper.assertTrue(SnowFlakes.chooseBoxTier(0, blizzardExtinction * 10.0, share, sizeMinus75, 16.0) == 0,
                "minimum base box stepped to a redundant tier");
        helper.succeed();
    }

    private static double coveredAreaPerBlock(double extinction, double flakeShare, double flakeSize, double boxSide) {
        double drawn = SnowFlakes.drawnCount(extinction, flakeShare, flakeSize, boxSide);
        return drawn * SnowFlakes.meanArea(flakeSize) / (boxSide * boxSide * boxSide);
    }

    private static void checkNear(GameTestHelper helper, String what, double actual, double expected) {
        helper.assertTrue(Math.abs(actual - expected) <= TOLERANCE * Math.max(1.0, Math.abs(expected)), what + " is "
                + actual + " instead of " + expected);
    }
}
