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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the Java twin of the snowflakes: the periodic box, the count drawn from the fog's extinction, the fades, the
 * spreads of each flake's own values, and the drift cap.
 */
@GameTestHolder("frostedheart_weather")
@PrefixGameTestTemplate(false)
public final class SnowFlakesGameTests {
    private static final double TOLERANCE = 1.0e-9;
    private static final double BOX_SIDE = 40.0;
    private static final Pattern GLSL_CONST_PATTERN = Pattern.compile(
            "^\\s*const\\s+(?:int|uint|float)\\s+([A-Z0-9_]+)\\s*=\\s*([^;]+);");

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
            // For 48 shapes across 131072 flakes, one binomial standard deviation is about 1.9% per bin:
            helper.assertTrue(Math.abs(shapeShare * SnowFlakes.SHAPE_COUNT - 1.0) < 0.08, "shape " + shape + " is "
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
        checkNear(helper, "maxDrift in a blizzard with a cap of 0", SnowFlakes.maxDrift(snowMaxDrift, 0.0, 1.0), 0.0);
        checkNear(helper, "maxDrift halfway with a cap of 0", SnowFlakes.maxDrift(snowMaxDrift, 0.0, 0.5),
                0.5 * snowMaxDrift);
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

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void dragStepIsExactBoundedAndMatchesZeroInertiaBaseline(GameTestHelper helper) {
        double[] nextVelocity = new double[3];
        double[] displacement = new double[3];

        // tau = 0 reproduces the zero-inertia baseline exactly:
        SnowFlakes.dragStep(5.0, -3.0, 2.0, 1.5, -0.8, -0.4, 0.05, 0.0, nextVelocity, displacement);
        checkNear(helper, "tau=0 velocity x", nextVelocity[0], 1.5);
        checkNear(helper, "tau=0 velocity y", nextVelocity[1], -0.8);
        checkNear(helper, "tau=0 velocity z", nextVelocity[2], -0.4);
        checkNear(helper, "tau=0 displacement x", displacement[0], 1.5 * 0.05);
        checkNear(helper, "tau=0 displacement y", displacement[1], -0.8 * 0.05);
        checkNear(helper, "tau=0 displacement z", displacement[2], -0.4 * 0.05);
        checkNear(helper, "tau=0 responseTime with snowInertia=0", SnowFlakes.responseTimeSeconds(0, 0.0), 0.0);

        // Multi-step zero-inertia motion matches SnowFlakes.step identically:
        double posX = 39.2;
        double posY = 12.5;
        double posZ = 0.4;
        double refX = posX;
        double refY = posY;
        double refZ = posZ;
        double velX = 10.0;
        double velY = -5.0;
        double velZ = -4.0;
        for (int step = 0; step < 40; step++) {
            double targetX = 2.4;
            double targetY = -0.9;
            double targetZ = -1.1;
            double dt = 0.025;
            SnowFlakes.dragStep(velX, velY, velZ, targetX, targetY, targetZ, dt, 0.0, nextVelocity, displacement);
            velX = nextVelocity[0];
            velY = nextVelocity[1];
            velZ = nextVelocity[2];
            posX = SnowFlakes.wrap(posX + displacement[0], BOX_SIDE);
            posY = SnowFlakes.wrap(posY + displacement[1], BOX_SIDE);
            posZ = SnowFlakes.wrap(posZ + displacement[2], BOX_SIDE);
            refX = SnowFlakes.step(refX, targetX, dt, BOX_SIDE);
            refY = SnowFlakes.step(refY, targetY, dt, BOX_SIDE);
            refZ = SnowFlakes.step(refZ, targetZ, dt, BOX_SIDE);
        }
        checkNear(helper, "baseline x", posX, refX);
        checkNear(helper, "baseline y", posY, refY);
        checkNear(helper, "baseline z", posZ, refZ);

        // Bounded at dt = 0.25 s with tau = 0.05 s (stall cap):
        double v0x = -6.0;
        double v0y = 4.0;
        double v0z = 8.0;
        double vtx = 3.0;
        double vty = -1.2;
        double vtz = -2.0;
        SnowFlakes.dragStep(v0x, v0y, v0z, vtx, vty, vtz, 0.25, 0.05, nextVelocity, displacement);
        helper.assertTrue(nextVelocity[0] > v0x && nextVelocity[0] < vtx,
                "stall-step velocity x out of bounds: " + nextVelocity[0]);
        helper.assertTrue(nextVelocity[1] < v0y && nextVelocity[1] > vty,
                "stall-step velocity y out of bounds: " + nextVelocity[1]);
        helper.assertTrue(nextVelocity[2] < v0z && nextVelocity[2] > vtz,
                "stall-step velocity z out of bounds: " + nextVelocity[2]);
        for (int axis = 0; axis < 3; axis++) {
            double avgVel = displacement[axis] / 0.25;
            double lo = Math.min(axis == 0 ? v0x : (axis == 1 ? v0y : v0z), axis == 0 ? vtx : (axis == 1 ? vty : vtz));
            double hi = Math.max(axis == 0 ? v0x : (axis == 1 ? v0y : v0z), axis == 0 ? vtx : (axis == 1 ? vty : vtz));
            helper.assertTrue(Double.isFinite(displacement[axis]) && avgVel > lo && avgVel < hi,
                    "stall-step average velocity on axis " + axis + " was " + avgVel + ", outside (" + lo + ", " + hi
                            + ")");
        }

        // 100 small steps match 1 large step in constant air:
        double totalDt = 0.25;
        double tau = 0.08;
        double[] oneVel = new double[3];
        double[] oneDisp = new double[3];
        SnowFlakes.dragStep(v0x, v0y, v0z, vtx, vty, vtz, totalDt, tau, oneVel, oneDisp);
        double curX = v0x;
        double curY = v0y;
        double curZ = v0z;
        double sumDispX = 0.0;
        double sumDispY = 0.0;
        double sumDispZ = 0.0;
        double smallDt = totalDt / 100.0;
        for (int step = 0; step < 100; step++) {
            SnowFlakes.dragStep(curX, curY, curZ, vtx, vty, vtz, smallDt, tau, nextVelocity, displacement);
            curX = nextVelocity[0];
            curY = nextVelocity[1];
            curZ = nextVelocity[2];
            sumDispX += displacement[0];
            sumDispY += displacement[1];
            sumDispZ += displacement[2];
        }
        helper.assertTrue(Math.abs(curX - oneVel[0]) < 1.0e-9 && Math.abs(curY - oneVel[1]) < 1.0e-9
                && Math.abs(curZ - oneVel[2]) < 1.0e-9, "100 small drag steps differed in velocity from 1 large step");
        helper.assertTrue(Math.abs(sumDispX - oneDisp[0]) < 1.0e-9 && Math.abs(sumDispY - oneDisp[1]) < 1.0e-9
                && Math.abs(sumDispZ - oneDisp[2]) < 1.0e-9,
                "100 small drag steps differed in displacement from 1 large step");

        // Small-ratio Taylor series matches (1 - exp(-x)) / x across the threshold:
        for (double ratio : new double[] {1.0e-7, 1.0e-4, 0.01, 0.049, 0.05, 0.051, 1.0, 5.0}) {
            double exact = (1.0 - Math.exp(-ratio)) / ratio;
            double actual = SnowFlakes.dragPhi1(ratio);
            helper.assertTrue(Math.abs(actual - exact) < 1.0e-8,
                    "dragPhi1(" + ratio + ") was " + actual + " instead of " + exact);
        }

        // Speed cap with flutter keeps total drawn move within MAX_STEP_BLOCKS:
        double[] fastStep = {6.0, -3.0, 2.0};
        SnowFlakes.clampStepWithFlutter(fastStep, 1.2);
        double clampedLen = Math.sqrt(fastStep[0] * fastStep[0] + fastStep[1] * fastStep[1] + fastStep[2] * fastStep[2]);
        checkNear(helper, "clamped center step with 1.2 flutter", clampedLen, SnowFlakes.MAX_STEP_BLOCKS - 1.2);

        // Six-face inflow flux matches non-turbulent baseline at s=0 and preserves net flux m for s>0:
        for (double meanStep : new double[] {-2.0, -0.3, 0.0, 0.3, 2.0}) {
            checkNear(helper, "inflowFlux(m, 0)", SnowFlakes.inflowFlux(meanStep, 0.0), Math.max(0.0, meanStep));
            double fPos = SnowFlakes.inflowFlux(meanStep, 0.8);
            double fNeg = SnowFlakes.inflowFlux(-meanStep, 0.8);
            helper.assertTrue(fPos > 0.0 && fNeg > 0.0, "turbulent inflow flux must be positive on both faces");
            checkNear(helper, "net flux difference", fPos - fNeg, meanStep);
        }
        double[] baselineEntry = new double[3];
        double[] zeroTurbEntry = new double[3];
        for (int flake = 0; flake < 256; flake++) {
            SnowLee.reenterBoxOffset(flake, 7, 0.15, 0.02, -0.05, -0.05, -0.08, 0.01, 64.0, SnowLee.NO_HEIGHT, 2.0,
                    BOX_SIDE, baselineEntry);
            SnowLee.reenterBoxOffset(flake, 7, 0.15, 0.02, -0.05, -0.05, -0.08, 0.01, 64.0, SnowLee.NO_HEIGHT, 2.0, 0.0,
                    BOX_SIDE, zeroTurbEntry);
            for (int axis = 0; axis < 3; axis++) {
                checkNear(helper, "zero-turb re-entry baseline axis " + axis, zeroTurbEntry[axis], baselineEntry[axis]);
            }
        }
        int[] faceCounts = new int[6];
        double[] turbEntry = new double[3];
        for (int flake = 0; flake < 6000; flake++) {
            SnowLee.reenterBoxOffset(flake, 11, 0.12, 0.0, -0.04, -0.04, 0.03, 0.0, 64.0, SnowLee.NO_HEIGHT, 2.0, 0.25,
                    BOX_SIDE, turbEntry);
            if (turbEntry[0] < -19.0) {
                faceCounts[0]++;
            } else if (turbEntry[0] > 19.0) {
                faceCounts[1]++;
            } else if (turbEntry[1] > 19.0) {
                faceCounts[2]++;
            } else if (turbEntry[1] < -19.0) {
                faceCounts[3]++;
            } else if (turbEntry[2] < -19.0) {
                faceCounts[4]++;
            } else if (turbEntry[2] > 19.0) {
                faceCounts[5]++;
            }
        }
        for (int face = 0; face < 6; face++) {
            helper.assertTrue(faceCounts[face] > 100, "turbulent six-face re-entry placed only " + faceCounts[face]
                    + " flakes on face " + face);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void categoryChoiceAndPerFlakeMeanAreaMatchTheMix(GameTestHelper helper) {
        double[] weights = new double[SnowCrystalMix.TYPE_COUNT];
        double baseSize = 0.08;
        double baseFall = 1.2;
        double[] temperatures = {-5.0, -15.0, -20.0, -30.0, -45.0, -60.0, -75.0, -90.0};
        double[] windLevels = {0.0, 50.0, 70.0, 90.0, 100.0};

        for (double temperature : temperatures) {
            for (double windLevel : windLevels) {
                SnowCrystalMix.weigh(temperature, windLevel, weights);
                // Exact analytical equality of expected drawn area and fall speed over the mix:
                double expectedArea = 0.0;
                double expectedFall = 0.0;
                for (int category = 0; category < SnowCrystalMix.TYPE_COUNT; category++) {
                    expectedArea += weights[category]
                            * SnowFlakes.meanArea(baseSize * SnowCrystalMix.typeSizeShare(category));
                    expectedFall += weights[category] * baseFall * SnowCrystalMix.typeFallShare(category);
                }
                double mixArea = SnowFlakes.meanArea(baseSize * SnowCrystalMix.sizeShare(weights));
                double mixFall = baseFall * SnowCrystalMix.fallShare(weights);
                checkNear(helper, "mean area equality at " + temperature + " C, wind " + windLevel, expectedArea,
                        mixArea);
                checkNear(helper, "mean fall equality at " + temperature + " C, wind " + windLevel, expectedFall,
                        mixFall);

                // Boundary units 0, 1 - eps, and 1 must never pick a zero-weight category:
                for (double boundaryUnit : new double[] {0.0, Math.nextDown(1.0), 1.0}) {
                    int chosen = SnowCrystalMix.chooseCategory(boundaryUnit, weights);
                    helper.assertTrue(weights[chosen] > 0.0, "chooseCategory(" + boundaryUnit + ") picked zero-weight "
                            + "category " + chosen + " at " + temperature + " C, wind " + windLevel);
                }
            }
        }

        // Monte Carlo check over all CAPACITY flakes at -30 C wind 70 (mixed dendrite, plate, aggregate, fragment):
        SnowCrystalMix.weigh(-30.0, 70.0, weights);
        int[] categoryCounts = new int[SnowCrystalMix.TYPE_COUNT];
        int[] shapeCounts = new int[SnowFlakes.SHAPE_COUNT];
        double areaSum = 0.0;
        double fallSum = 0.0;
        for (int flake = 0; flake < SnowFlakes.CAPACITY; flake++) {
            int category = SnowCrystalMix.chooseCategory(SnowFlakes.entryCategoryUnit(flake, 3), weights);
            categoryCounts[category]++;
            int shape = SnowFlakes.shapeIndexForCategory(flake, category);
            helper.assertTrue(shape >= category * SnowFlakes.SHAPES_PER_CATEGORY
                    && shape < (category + 1) * SnowFlakes.SHAPES_PER_CATEGORY,
                    "shape " + shape + " fell outside category " + category);
            shapeCounts[shape]++;
            int splatShape = SnowFlakes.splatShapeIndex(flake);
            helper.assertTrue(splatShape >= 0 && splatShape < SnowFlakes.SHAPES_PER_CATEGORY,
                    "splat shape " + splatShape + " was not an aggregate clump");
            double diameter = baseSize * SnowCrystalMix.typeSizeShare(category) * SnowFlakes.sizeShare(flake);
            areaSum += 0.25 * Math.PI * diameter * diameter;
            fallSum += baseFall * SnowCrystalMix.typeFallShare(category) * SnowFlakes.fallShare(flake);
        }
        for (int category = 0; category < SnowCrystalMix.TYPE_COUNT; category++) {
            double observedShare = (double) categoryCounts[category] / SnowFlakes.CAPACITY;
            helper.assertTrue(Math.abs(observedShare - weights[category]) < 0.006, "category " + category
                    + " observed share " + observedShare + " differed from weight " + weights[category]);
            if (weights[category] > 0.05) {
                for (int offset = 0; offset < SnowFlakes.SHAPES_PER_CATEGORY; offset++) {
                    int shape = category * SnowFlakes.SHAPES_PER_CATEGORY + offset;
                    double expectedPerShape = weights[category] / SnowFlakes.SHAPES_PER_CATEGORY;
                    double actualPerShape = (double) shapeCounts[shape] / SnowFlakes.CAPACITY;
                    helper.assertTrue(Math.abs(actualPerShape / expectedPerShape - 1.0) < 0.08,
                            "shape " + shape + " share " + actualPerShape + " differed from " + expectedPerShape);
                }
            }
        }
        double empiricalMeanArea = areaSum / SnowFlakes.CAPACITY;
        double expectedMeanArea = SnowFlakes.meanArea(baseSize * SnowCrystalMix.sizeShare(weights));
        helper.assertTrue(Math.abs(empiricalMeanArea / expectedMeanArea - 1.0) < 0.015,
                "empirical mean area " + empiricalMeanArea + " differed from SnowFlakes.meanArea " + expectedMeanArea);
        double empiricalMeanFall = fallSum / SnowFlakes.CAPACITY;
        double expectedMeanFall = baseFall * SnowCrystalMix.fallShare(weights);
        helper.assertTrue(Math.abs(empiricalMeanFall / expectedMeanFall - 1.0) < 0.015,
                "empirical mean fall " + empiricalMeanFall + " differed from mix fall " + expectedMeanFall);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void blowingGrainCountFollowsExtinctionAndLeavesFallingFlakesFirst(GameTestHelper helper) {
        double baseSize = 0.08;
        double flakeShare = 0.5;
        double boxSide = 40.0;
        double grainSize = SnowFlakes.blowingGrainSize(baseSize);
        double expectedDefaultSize = Math.max(baseSize * SnowCrystalMix.typeSizeShare(SnowFlakes.CATEGORY_FRAGMENT),
                SnowFlakes.BLOWING_GRAIN_MINIMUM_SIZE);
        checkNear(helper, "default blowing grain size", grainSize, expectedDefaultSize);

        // Drawn size stays above the drawing floor even when snowFlakeSize is set very small:
        double tinyGrainSize = SnowFlakes.blowingGrainSize(0.01);
        checkNear(helper, "floored blowing grain size", tinyGrainSize, SnowFlakes.BLOWING_GRAIN_MINIMUM_SIZE);
        for (int flake = 0; flake < 2048; flake++) {
            double diameter = SnowFlakes.blowingGrainDiameter(0.01, flake);
            helper.assertTrue(diameter >= SnowFlakes.BLOWING_GRAIN_MINIMUM_DIAMETER - TOLERANCE,
                    "blowing grain diameter " + diameter + " fell below floor");
        }

        // Calm air produces zero blowing grains:
        checkNear(helper, "calm blowing grain asked count",
                SnowFlakes.blowingGrainAskedCount(0.0, 1.0, flakeShare, grainSize, boxSide), 0.0);
        checkNear(helper, "calm blowing grain drawn count",
                SnowFlakes.blowingGrainDrawnCount(0.0, 0.0, 1.0, flakeShare, grainSize, boxSide), 0.0);
        helper.assertTrue(SnowFlakes.blowingGrainStartIndex(0.0, 0.0) == SnowFlakes.CAPACITY,
                "zero blowing grains should place blowingGrainStart at CAPACITY");

        // Clear windy day (fallingDrawnCount == 0, blowingExtinction > 0) spawns blowing grains scaling with
        // BlowingSnowLaw's extinction * heightScale:
        double moderateAmount = BlowingSnowLaw.amount(60.0, 0.0, false);
        double moderateExt = BlowingSnowLaw.groundExtinction(32.0, moderateAmount);
        double moderateHb = BlowingSnowLaw.heightScale(moderateAmount);
        double moderateAsked = SnowFlakes.blowingGrainAskedCount(moderateExt, moderateHb, flakeShare, grainSize,
                boxSide);
        double moderateDrawn = SnowFlakes.blowingGrainDrawnCount(0.0, moderateExt, moderateHb, flakeShare, grainSize,
                boxSide);
        helper.assertTrue(moderateAsked > 5000.0 && moderateAsked < SnowFlakes.CAPACITY,
                "moderate clear blowing snow asked " + moderateAsked + " grains");
        checkNear(helper, "moderate clear blowing drawn equals asked", moderateDrawn, moderateAsked);
        double doubledExtAsked = SnowFlakes.blowingGrainAskedCount(2.0 * moderateExt, moderateHb, flakeShare,
                grainSize, boxSide);
        checkNear(helper, "blowing grain count doubles with extinction", doubledExtAsked, 2.0 * moderateAsked);
        double doubledHbAsked = SnowFlakes.blowingGrainAskedCount(moderateExt, 2.0 * moderateHb, flakeShare,
                grainSize, boxSide);
        checkNear(helper, "blowing grain count doubles with height scale", doubledHbAsked, 2.0 * moderateAsked);

        // Full blowing snow on a clear windy day caps cleanly at CAPACITY:
        double fullExt = BlowingSnowLaw.groundExtinction(32.0, 1.0);
        double fullHb = BlowingSnowLaw.heightScale(1.0);
        double fullClearDrawn = SnowFlakes.blowingGrainDrawnCount(0.0, fullExt, fullHb, flakeShare, grainSize, boxSide);
        helper.assertTrue(fullClearDrawn > 0.0 && fullClearDrawn <= SnowFlakes.CAPACITY,
                "full clear blowing drawn count out of bounds: " + fullClearDrawn);

        // Falling flakes are counted first inside CAPACITY; blowing grains take only the remaining capacity and
        // occupy disjoint indices counting down from CAPACITY - 1:
        double partialFalling = 100000.5;
        double remainingBlowing = SnowFlakes.blowingGrainDrawnCount(partialFalling, fullExt, fullHb, flakeShare,
                grainSize, boxSide);
        checkNear(helper, "blowing grains capped by remaining capacity", remainingBlowing,
                SnowFlakes.CAPACITY - partialFalling);
        int fallingInstances = (int) Math.ceil(partialFalling);
        int blowingStart = SnowFlakes.blowingGrainStartIndex(partialFalling, remainingBlowing);
        helper.assertTrue(blowingStart >= fallingInstances && blowingStart < SnowFlakes.CAPACITY,
                "blowingGrainStart " + blowingStart + " overlapped fallingInstances " + fallingInstances);
        checkNear(helper, "top blowing grain has full countWeight",
                SnowFlakes.blowingGrainCountWeight(SnowFlakes.CAPACITY - 1, remainingBlowing), 1.0);
        double tailWeight = SnowFlakes.blowingGrainCountWeight(blowingStart, remainingBlowing);
        helper.assertTrue(tailWeight > 0.0 && tailWeight < 0.01,
                "tail blowing grain weight was " + tailWeight + ", expected small positive fade");

        // When falling snow fills CAPACITY completely, zero blowing grains are drawn:
        double zeroRemaining = SnowFlakes.blowingGrainDrawnCount(SnowFlakes.CAPACITY, fullExt, fullHb, flakeShare,
                grainSize, boxSide);
        checkNear(helper, "full falling capacity leaves zero blowing grains", zeroRemaining, 0.0);
        helper.assertTrue(SnowFlakes.blowingGrainStartIndex(SnowFlakes.CAPACITY, zeroRemaining) == SnowFlakes.CAPACITY,
                "full falling capacity should leave blowingGrainStart at CAPACITY");

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 60)
    public static void blowingGrainEntryHeightUsesLocalGroundNotCameraGround(GameTestHelper helper) {
        // Stepped terrain: camera stands on a high cliff ledge (H = 84 for x >= 0, camY = 85.6) while upwind plain
        // (x < 0, z >= -8) sits at H = 72, an abyss strip (x < 0, z < -14) sits at H = 20 (below box), and
        // (x < 0, -14 <= z < -8) is UNKNOWN.
        SnowLee.HeightLookup steppedTerrain = (x, z) -> {
            if (x >= 0) {
                return (short) 84;
            }
            if (z < -14) {
                return (short) 20;
            }
            if (z < -8) {
                return FarHeights.UNKNOWN;
            }
            return (short) 72;
        };
        double camX = 2.5;
        double camY = 85.6;
        double camZ = 0.5;
        double boxSide = 40.0;
        double halfSide = 0.5 * boxSide;
        double dt = 1.0 / 30.0;
        double[] offset = new double[3];
        double[] heightScales = {BlowingSnowLaw.MINIMUM_HEIGHT_SCALE, BlowingSnowLaw.MAXIMUM_HEIGHT_SCALE};
        double[] turbSteps = {0.0, 2.4 * dt};
        for (double hb : heightScales) {
            double maxAllowedAbove = SnowFlakes.BLOWING_GRAIN_GROUND_CLEARANCE
                    + SnowFlakes.BLOWING_ENTRY_HEIGHT_MULTIPLES * hb + 1.0e-5;
            double m = SnowFlakes.BLOWING_ENTRY_HEIGHT_MULTIPLES;
            double theoreticalMeanAbove = hb * (1.0 - (1.0 + m) * Math.exp(-m)) / (1.0 - Math.exp(-m));
            for (double turbStep : turbSteps) {
                int validPlainCount = 0;
                int validCliffCount = 0;
                int invalidAbyssCount = 0;
                int invalidUnknownCount = 0;
                double heightAboveSum = 0.0;
                int totalValid = 0;
                for (int flake = 0; flake < 8192; flake++) {
                    boolean valid = SnowFlakes.blowingGrainReenterOffset(SnowFlakes.CAPACITY - 1 - flake, 17,
                            3.0 * dt, 0.0, 0.0, 0.0, turbStep, camX, camY, camZ, hb, boxSide, steppedTerrain, offset);
                    int colX = (int) Math.floor(camX + offset[0]);
                    int colZ = (int) Math.floor(camZ + offset[2]);
                    short localGround = steppedTerrain.heightAt(colX, colZ);
                    if (localGround <= SnowLee.NO_HEIGHT_THRESHOLD) {
                        helper.assertFalse(valid, "blowing grain over UNKNOWN column should be invalid");
                        invalidUnknownCount++;
                        continue;
                    }
                    if (localGround == 20) {
                        helper.assertFalse(valid, "blowing grain over deep abyss below box should be invalid");
                        invalidAbyssCount++;
                        continue;
                    }
                    double worldY = camY + offset[1];
                    double aboveLocal = worldY - localGround;
                    helper.assertTrue(valid, "blowing grain over ground " + localGround + " inside box was invalid");
                    helper.assertTrue(Math.abs(offset[1]) < halfSide,
                            "valid blowing grain offsetY " + offset[1] + " fell outside box");
                    helper.assertTrue(aboveLocal >= SnowFlakes.BLOWING_GRAIN_GROUND_CLEARANCE - 1.0e-5
                                    && aboveLocal <= maxAllowedAbove,
                            "blowing grain entered " + aboveLocal + " blocks above local ground " + localGround
                                    + " (Hb=" + hb + "), outside [" + SnowFlakes.BLOWING_GRAIN_GROUND_CLEARANCE + ", "
                                    + maxAllowedAbove + "]");
                    heightAboveSum += aboveLocal - SnowFlakes.BLOWING_GRAIN_GROUND_CLEARANCE;
                    totalValid++;
                    if (localGround == 72) {
                        // Proves entry height was measured from the plain (72), NOT the camera's cliff (84):
                        helper.assertTrue(worldY < 84.0,
                                "plain blowing grain entered at worldY=" + worldY + ", not below camera ground 84");
                        validPlainCount++;
                    } else if (localGround == 84) {
                        validCliffCount++;
                    }
                }
                helper.assertTrue(validPlainCount > 1000,
                        "expected > 1000 upwind plain entries, got " + validPlainCount);
                helper.assertTrue(invalidUnknownCount > 100 && invalidAbyssCount > 100,
                        "expected entries over both UNKNOWN (" + invalidUnknownCount + ") and abyss ("
                                + invalidAbyssCount + ") columns");
                if (turbStep > 0.0) {
                    helper.assertTrue(validCliffCount > 50,
                            "turbulent crosswind/downwind re-entry should also enter cliff columns, got "
                                    + validCliffCount);
                }
                double empiricalMean = heightAboveSum / totalValid;
                helper.assertTrue(Math.abs(empiricalMean / theoreticalMeanAbove - 1.0) < 0.06,
                        "blowing grain mean entry height above clearance was " + empiricalMean
                                + " instead of truncated-exponential mean " + theoreticalMeanAbove + " (Hb=" + hb + ")");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 240)
    public static void blowingGrainsStay3DWithoutIcePuddlesOrPitTrapping(GameTestHelper helper) {
        SnowTurbulence field = SnowTurbulence.generate(SnowTurbulence.DEFAULT_SEED);
        // Verify blowing boundary-layer turbulence is world-locked across camera wraps and divergence-free in 3D:
        SnowTurbulence.DriftTracker lockTracker = new SnowTurbulence.DriftTracker();
        lockTracker.advance(4.5, 3.0, 0.35, 1.0);
        float[] uv1A = new float[3];
        float[] uv2A = new float[3];
        float[] uv1B = new float[3];
        float[] uv2B = new float[3];
        double[] scratchA = new double[3];
        double[] scratchB = new double[3];
        double[] velA = new double[3];
        double[] velB = new double[3];
        double repeat = SnowFlakes.BLOWING_TURBULENCE_HORIZONTAL_REPEAT;
        for (double testHb : new double[]{0.5, 3.0}) {
            double alpha = SnowFlakes.blowingTurbulenceVerticalAspect(testHb);
            lockTracker.primaryEyeUv(12.3, 65.6, -4.1, 1.0, uv1A);
            lockTracker.secondaryEyeUv(12.3, 65.6, -4.1, 1.0, uv2A);
            lockTracker.primaryEyeUv(145.7, 132.4, 88.2, 1.0, uv1B);
            lockTracker.secondaryEyeUv(145.7, 132.4, 88.2, 1.0, uv2B);
            field.sampleTwoScaleBlowing(uv1A[0], uv1A[1], uv1A[2], uv2A[0], uv2A[1], uv2A[2], 5.0, 0.4, -2.0, 65.6,
                    1.0, 2.5, repeat, alpha, scratchA, scratchB, velA);
            field.sampleTwoScaleBlowing(uv1B[0], uv1B[1], uv1B[2], uv2B[0], uv2B[1], uv2B[2],
                    12.3 + 5.0 - 145.7, 65.6 + 0.4 - 132.4, -4.1 - 2.0 - 88.2, 132.4,
                    1.0, 2.5, repeat, alpha, scratchA, scratchB, velB);
            for (int axis = 0; axis < 3; axis++) {
                helper.assertTrue(Math.abs(velA[axis] - velB[axis]) < 1.0e-4,
                        "blowing turbulence was not world-locked on axis " + axis + " at Hb=" + testHb + ": "
                                + velA[axis] + " vs " + velB[axis]);
            }
            // Central-difference 3D divergence ratio at sample points above ground:
            double epsX = 0.05;
            double epsY = 0.05 * alpha;
            double divSq = 0.0;
            double gradSq = 0.0;
            for (int p = 0; p < 64; p++) {
                double px = ((p & 3) - 1.5) * 4.0;
                double py = (((p >> 2) & 3) + 0.5) * 0.4 * testHb;
                double pz = (((p >> 4) & 3) - 1.5) * 4.0;
                field.sampleTwoScaleBlowing(uv1A[0], uv1A[1], uv1A[2], uv2A[0], uv2A[1], uv2A[2],
                        px + epsX, py, pz, 65.6, 1.0, 1.0, repeat, alpha, scratchA, scratchB, velA);
                field.sampleTwoScaleBlowing(uv1A[0], uv1A[1], uv1A[2], uv2A[0], uv2A[1], uv2A[2],
                        px - epsX, py, pz, 65.6, 1.0, 1.0, repeat, alpha, scratchA, scratchB, velB);
                double duDx = (velA[0] - velB[0]) / (2.0 * epsX);
                double dvDx = (velA[1] - velB[1]) / (2.0 * epsX);
                double dwDx = (velA[2] - velB[2]) / (2.0 * epsX);
                field.sampleTwoScaleBlowing(uv1A[0], uv1A[1], uv1A[2], uv2A[0], uv2A[1], uv2A[2],
                        px, py + epsY, pz, 65.6, 1.0, 1.0, repeat, alpha, scratchA, scratchB, velA);
                field.sampleTwoScaleBlowing(uv1A[0], uv1A[1], uv1A[2], uv2A[0], uv2A[1], uv2A[2],
                        px, py - epsY, pz, 65.6, 1.0, 1.0, repeat, alpha, scratchA, scratchB, velB);
                double duDy = (velA[0] - velB[0]) / (2.0 * epsY);
                double dvDy = (velA[1] - velB[1]) / (2.0 * epsY);
                double dwDy = (velA[2] - velB[2]) / (2.0 * epsY);
                field.sampleTwoScaleBlowing(uv1A[0], uv1A[1], uv1A[2], uv2A[0], uv2A[1], uv2A[2],
                        px, py, pz + epsX, 65.6, 1.0, 1.0, repeat, alpha, scratchA, scratchB, velA);
                field.sampleTwoScaleBlowing(uv1A[0], uv1A[1], uv1A[2], uv2A[0], uv2A[1], uv2A[2],
                        px, py, pz - epsX, 65.6, 1.0, 1.0, repeat, alpha, scratchA, scratchB, velB);
                double duDz = (velA[0] - velB[0]) / (2.0 * epsX);
                double dvDz = (velA[1] - velB[1]) / (2.0 * epsX);
                double dwDz = (velA[2] - velB[2]) / (2.0 * epsX);
                double div = duDx + dvDy + dwDz;
                divSq += div * div;
                gradSq += duDx * duDx + dvDx * dvDx + dwDx * dwDx + duDy * duDy + dvDy * dvDy + dwDy * dwDy
                        + duDz * duDz + dvDz * dvDz + dwDz * dwDz;
            }
            double divRatio = Math.sqrt(divSq / gradSq);
            helper.assertTrue(divRatio < 0.08,
                    "blowing turbulence divergence ratio was " + divRatio + " at Hb=" + testHb);
        }

        double[] blizzardRiver = simulateBlowingLayer(field, (x, z) -> (short) 64, null, 65.6, 20.0, 4.15, 1.0, 3.0,
                0.8, 1.0, false);
        double[] lightRiver = simulateBlowingLayer(field, (x, z) -> (short) 64, null, 65.6, 40.0, 1.66, 0.33, 0.5,
                0.8, 1.0, false);
        // Sheltered 12x12 pit (floor 56, rim 64):
        int mapSize = 256;
        int halfMap = mapSize / 2;
        SnowLee.HeightLookup pitTerrain = (x, z) -> (x >= -6 && x < 6 && z >= -6 && z < 6) ? (short) 56 : (short) 64;
        float[] cavSurf = new float[mapSize * mapSize];
        float[] cavRim = new float[mapSize * mapSize];
        FogCavity.scan(mapSize, FogCavity.cardinalStrides(), FogCavity.diagonalStrides(), pitTerrain, -halfMap,
                -halfMap, -halfMap, -halfMap, mapSize, FogCavity.ENCLOSURE_SLOPE, true, cavSurf, cavRim);
        SnowFlakes.CavityOpenLookup pitCavity = (wx, wy, wz, groundH) -> {
            int cx = Math.max(0, Math.min(mapSize - 1, (int) Math.floor(wx) + halfMap));
            int cz = Math.max(0, Math.min(mapSize - 1, (int) Math.floor(wz) + halfMap));
            int idx = cz * mapSize + cx;
            double brake = SnowLee.cavityBrakeHeight(cavSurf[idx], cavRim[idx], groundH);
            return SnowLee.brakeOpenFactorAt(wy, brake, 2.0);
        };
        double[] pitStats = simulateBlowingLayer(field, pitTerrain, pitCavity, 60.0, 20.0, 4.15, 1.0, 3.0, 0.8, 1.0,
                true);

        // {meanTileMin, meanTileMax, finalTileMax, surfaceSheetShare, activeShare, pitRelativeDensity}
        helper.assertTrue(blizzardRiver[0] >= 0.55 && blizzardRiver[1] <= 1.50,
                "blizzard river 10s horizontal tile band was [" + blizzardRiver[0] + ", " + blizzardRiver[1]
                        + "], indicating horizontal clumping/puddles");
        helper.assertTrue(blizzardRiver[2] <= 2.10,
                "blizzard river final tile peak was " + blizzardRiver[2] + ", indicating 2D puddles");
        helper.assertTrue(blizzardRiver[3] < 0.20,
                "blizzard river collapsed onto ice surface: share below 0.15 blocks was " + blizzardRiver[3]);
        helper.assertTrue(blizzardRiver[4] > 0.70,
                "blizzard river active blowing grain share dropped to " + blizzardRiver[4]);

        helper.assertTrue(lightRiver[0] >= 0.50 && lightRiver[1] <= 1.60,
                "light-drift river 10s horizontal tile band was [" + lightRiver[0] + ", " + lightRiver[1] + "]");
        helper.assertTrue(lightRiver[3] < 0.45,
                "light-drift river collapsed onto ice surface: share below 0.15 blocks was " + lightRiver[3]);
        helper.assertTrue(lightRiver[4] > 0.65,
                "light-drift river active blowing grain share dropped to " + lightRiver[4]);

        helper.assertTrue(pitStats[5] < 0.12,
                "sheltered pit trapped blowing grains: visible pit density relative to open rim was " + pitStats[5]);
        helper.succeed();
    }

    /**
     * Simulates 4096 blowing grains over 30 s (900 frames at 30 Hz) using SnowTurbulence, equal-axis 3D turbulence,
     * SnowFlakes.dragStep, open-ground deposition re-entry, and cavity fading.
     */
    private static double[] simulateBlowingLayer(SnowTurbulence field, SnowLee.HeightLookup heights,
            SnowFlakes.CavityOpenLookup cavityLookup, double camY, double boxSide, double flakeWindSpeed,
            double baseOwnFall, double hb, double turbSetting, double inertiaScale, boolean measurePit) {
        int count = 4096;
        int totalFrames = 900;
        int meanStart = 601;
        double dt = 1.0 / 30.0;
        double halfSide = 0.5 * boxSide;
        double windDir = 0.25;
        double windX = flakeWindSpeed * Math.cos(windDir);
        double windZ = flakeWindSpeed * Math.sin(windDir);
        double turbStrength = SnowTurbulence.strength(turbSetting, flakeWindSpeed);
        double safeScale = Math.max(0.5, hb);
        double maxLayerHeight = SnowFlakes.BLOWING_LAYER_TOP_MULTIPLES * safeScale;
        double verticalAspect = SnowFlakes.blowingTurbulenceVerticalAspect(hb);
        double horizontalRepeat = SnowFlakes.BLOWING_TURBULENCE_HORIZONTAL_REPEAT;
        double tau = inertiaScale * SnowCrystalMix.typeResponseSeconds(SnowFlakes.CATEGORY_FRAGMENT);

        SnowTurbulence.DriftTracker drift = new SnowTurbulence.DriftTracker();
        float[] uv1 = new float[3];
        float[] uv2 = new float[3];
        double[] s1 = new double[3];
        double[] s2 = new double[3];
        double[] turb = new double[3];
        double[] turbScratch = new double[3];
        double[] nextVelOut = new double[3];
        double[] dispOut = new double[3];
        double[] reentry = new double[3];
        SnowLee.RelativeStepLookup turbStepLookup = (ox, oy, oz, out) -> {
            field.sampleTwoScaleBlowing(uv1[0], uv1[1], uv1[2], uv2[0], uv2[1], uv2[2], ox, oy, oz, camY, 1.0,
                    turbStrength, horizontalRepeat, verticalAspect, s1, s2, turb);
            out[0] = turb[0] * dt;
            out[1] = turb[1] * dt;
            out[2] = turb[2] * dt;
        };

        double[] ox = new double[count];
        double[] oy = new double[count];
        double[] oz = new double[count];
        double[] vx = new double[count];
        double[] vy = new double[count];
        double[] vz = new double[count];
        boolean[] stopped = new boolean[count];

        drift.primaryEyeUv(0.0, camY, 0.0, 1.0, uv1);
        drift.secondaryEyeUv(0.0, camY, 0.0, 1.0, uv2);
        for (int i = 0; i < count; i++) {
            int flake = SnowFlakes.CAPACITY - 1 - i;
            ox[i] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_X) - 0.5) * boxSide;
            oz[i] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Z) - 0.5) * boxSide;
            double g = heights.heightAt((int) Math.floor(ox[i]), (int) Math.floor(oz[i]));
            double wy = g + SnowFlakes.BLOWING_GRAIN_GROUND_CLEARANCE
                    + SnowFlakes.blowingGrainEntryHeight(SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Y), hb);
            oy[i] = Math.max(-halfSide + 0.01, Math.min(halfSide - 0.01, wy - camY));
            double cavOpen = cavityLookup != null ? cavityLookup.cavityOpenAt(ox[i], wy, oz[i], g) : 1.0;
            stopped[i] = Math.abs(wy - camY) >= halfSide || cavOpen < 0.25;
            field.sampleTwoScaleBlowing(uv1[0], uv1[1], uv1[2], uv2[0], uv2[1], uv2[2], ox[i], oy[i], oz[i], camY, 1.0,
                    turbStrength, horizontalRepeat, verticalAspect, s1, s2, turb);
            double ws = SnowLee.cavityWindScale(cavOpen);
            vx[i] = (windX + turb[0]) * ws;
            vy[i] = turb[1] * ws;
            vz[i] = (windZ + turb[2]) * ws;
        }

        int tiles = 4;
        int tileCount = tiles * tiles;
        long[] sumTileCounts = new long[tileCount];
        int[] finalTileCounts = new int[tileCount];
        long totalMeanActive = 0;
        long totalSurfaceSheet = 0;
        double pitVisibleSum = 0.0;
        double rimVisibleSum = 0.0;
        int meanFrames = 0;

        for (int frame = 1; frame <= totalFrames; frame++) {
            drift.advance(dt, flakeWindSpeed, windDir, 1.0);
            drift.primaryEyeUv(0.0, camY, 0.0, 1.0, uv1);
            drift.secondaryEyeUv(0.0, camY, 0.0, 1.0, uv2);
            boolean measure = frame >= meanStart;
            if (measure) {
                meanFrames++;
            }
            for (int i = 0; i < count; i++) {
                int flake = SnowFlakes.CAPACITY - 1 - i;
                double ownFall = baseOwnFall * SnowFlakes.fallShare(flake);
                double wy = camY + oy[i];
                double g = heights.heightAt((int) Math.floor(ox[i]), (int) Math.floor(oz[i]));
                double cavOpen = cavityLookup != null ? cavityLookup.cavityOpenAt(ox[i], wy, oz[i], g) : 1.0;
                double ws = SnowLee.cavityWindScale(cavOpen);
                double stepX;
                double stepY;
                double stepZ;
                if (stopped[i]) {
                    stepX = windX * ws * dt;
                    stepY = 0.0;
                    stepZ = windZ * ws * dt;
                    nextVelOut[0] = windX * ws;
                    nextVelOut[1] = 0.0;
                    nextVelOut[2] = windZ * ws;
                } else {
                    double h = Math.max(0.0, wy - g);
                    double topSettle = smoothstep(safeScale, SnowFlakes.BLOWING_ENTRY_HEIGHT_MULTIPLES * safeScale, h);
                    double settle = ownFall * Math.max(topSettle, 1.0 - ws);
                    field.sampleTwoScaleBlowing(uv1[0], uv1[1], uv1[2], uv2[0], uv2[1], uv2[2], ox[i], oy[i], oz[i],
                            camY, 1.0, turbStrength, horizontalRepeat, verticalAspect, s1, s2, turb);
                    double tx = (windX + turb[0]) * ws;
                    double ty = -settle + turb[1] * ws;
                    double tz = (windZ + turb[2]) * ws;
                    SnowFlakes.dragStep(vx[i], vy[i], vz[i], tx, ty, tz, dt, tau, nextVelOut, dispOut);
                    SnowFlakes.clampStepWithFlutter(dispOut, 0.0);
                    stepX = dispOut[0];
                    stepY = dispOut[1];
                    stepZ = dispOut[2];
                }
                double nx = ox[i] + stepX;
                double ny = oy[i] + stepY;
                double nz = oz[i] + stepZ;
                boolean lofted = !stopped[i] && (camY + ny - g) > maxLayerHeight;
                boolean needReenter = Math.abs(nx) >= halfSide || Math.abs(ny) >= halfSide || Math.abs(nz) >= halfSide
                        || lofted;
                if (!needReenter && !stopped[i]) {
                    double endGround = heights.heightAt((int) Math.floor(nx), (int) Math.floor(nz));
                    if (camY + ny <= endGround) {
                        if (camY + oy[i] > endGround) {
                            // Top-face hit:
                            if (cavOpen >= 0.5) {
                                needReenter = true;
                            } else {
                                stopped[i] = true;
                            }
                        } else {
                            // Side wall hit:
                            stopped[i] = true;
                        }
                    }
                }
                if (needReenter) {
                    boolean valid = SnowFlakes.blowingGrainReenterTurbulent(flake, frame, windX * dt, 0.0, windZ * dt,
                            0.0, turbStrength * dt, 0.0, camY, 0.0, hb, boxSide, heights, cavityLookup, turbStepLookup,
                            turbScratch, reentry);
                    ox[i] = reentry[0];
                    oy[i] = reentry[1];
                    oz[i] = reentry[2];
                    double eg = heights.heightAt((int) Math.floor(ox[i]), (int) Math.floor(oz[i]));
                    double ewy = camY + oy[i];
                    stopped[i] = !valid || ewy <= eg;
                    field.sampleTwoScaleBlowing(uv1[0], uv1[1], uv1[2], uv2[0], uv2[1], uv2[2], ox[i], oy[i], oz[i],
                            camY, 1.0, turbStrength, horizontalRepeat, verticalAspect, s1, s2, turb);
                    double eCav = cavityLookup != null ? cavityLookup.cavityOpenAt(ox[i], ewy, oz[i], eg) : 1.0;
                    double eWs = SnowLee.cavityWindScale(eCav);
                    vx[i] = (windX + turb[0]) * eWs;
                    vy[i] = turb[1] * eWs;
                    vz[i] = (windZ + turb[2]) * eWs;
                } else {
                    ox[i] = nx;
                    oy[i] = ny;
                    oz[i] = nz;
                    vx[i] = nextVelOut[0];
                    vy[i] = nextVelOut[1];
                    vz[i] = nextVelOut[2];
                }

                if (measure && !stopped[i]) {
                    double fwy = camY + oy[i];
                    double fg = heights.heightAt((int) Math.floor(ox[i]), (int) Math.floor(oz[i]));
                    double h = fwy - fg;
                    totalMeanActive++;
                    if (h < 0.15) {
                        totalSurfaceSheet++;
                    }
                    int tx = Math.max(0, Math.min(tiles - 1, (int) Math.floor((ox[i] + halfSide) * tiles / boxSide)));
                    int tz = Math.max(0, Math.min(tiles - 1, (int) Math.floor((oz[i] + halfSide) * tiles / boxSide)));
                    int tile = tz * tiles + tx;
                    sumTileCounts[tile]++;
                    if (frame == totalFrames) {
                        finalTileCounts[tile]++;
                    }
                    if (measurePit) {
                        double cOpen = cavityLookup != null ? cavityLookup.cavityOpenAt(ox[i], fwy, oz[i], fg) : 1.0;
                        double gFade = smoothstep(0.0, Math.min(SnowFlakes.BLOWING_GROUND_FADE_HEIGHT, 0.25 * safeScale),
                                h);
                        double tFade = 1.0 - smoothstep(2.5 * safeScale, maxLayerHeight, h);
                        double cFade = smoothstep(0.15, 0.75, cOpen);
                        double vis = gFade * tFade * cFade;
                        if (ox[i] >= -6.0 && ox[i] < 6.0 && oz[i] >= -6.0 && oz[i] < 6.0) {
                            if (fwy < 62.0) {
                                pitVisibleSum += vis;
                            }
                        } else {
                            rimVisibleSum += vis;
                        }
                    }
                }
            }
        }

        double expectedPerTile = (double) totalMeanActive / tileCount;
        double meanTileMin = Double.POSITIVE_INFINITY;
        double meanTileMax = 0.0;
        double finalActive = 0.0;
        for (int tile = 0; tile < tileCount; tile++) {
            finalActive += finalTileCounts[tile];
        }
        double expectedFinalTile = finalActive / tileCount;
        double finalTileMax = 0.0;
        for (int tile = 0; tile < tileCount; tile++) {
            double ratio = expectedPerTile > 0.0 ? sumTileCounts[tile] / expectedPerTile : 0.0;
            meanTileMin = Math.min(meanTileMin, ratio);
            meanTileMax = Math.max(meanTileMax, ratio);
            double finalRatio = expectedFinalTile > 0.0 ? finalTileCounts[tile] / expectedFinalTile : 0.0;
            finalTileMax = Math.max(finalTileMax, finalRatio);
        }
        double surfaceSheetShare = totalMeanActive > 0 ? (double) totalSurfaceSheet / totalMeanActive : 1.0;
        double activeShare = (double) totalMeanActive / ((double) meanFrames * count);
        double pitArea = 12.0 * 12.0;
        double rimArea = boxSide * boxSide - pitArea;
        double pitDensity = pitVisibleSum / pitArea;
        double rimDensity = rimVisibleSum / Math.max(1.0, rimArea);
        double pitRelative = rimDensity > 0.0 ? pitDensity / rimDensity : 0.0;
        return new double[]{meanTileMin, meanTileMax, finalTileMax, surfaceSheetShare, activeShare, pitRelative};
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void entryOcclusionStopsTallCaveRoofsWallsAndSlabsAcrossAllThreeZones(GameTestHelper helper) {
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState topSlab = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
        BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState();

        // Zone 1 (SnowShapeVolume, +-32 around (0, 64, 0)):
        // 1-block roof at y = 92 (28 blocks above camera) covering x in [-10, 10], z in [-10, 10],
        // open upwind mouth for x < -10:
        SnowShapeVolume zone1Roof = new SnowShapeVolume(new SnowShapes());
        zone1Roof.fill(0, 64, 0);
        for (int x = -10; x <= 10; x++) {
            for (int z = -10; z <= 10; z++) {
                zone1Roof.onBlockChanged(x, 92, z, stone);
            }
        }
        SnowLee.HeightLookup roof92Heights = (x, z) -> (x >= -10 && x <= 10 && z >= -10 && z <= 10) ? (short) 93
                : (short) 60;
        SnowFlakes.FieldDistanceLookup openField = (x, y, z) -> 0;

        // Calm vertical entry under 28-block roof (box top at y = 84 < 92): blocked in Zone 1!
        helper.assertTrue(SnowFlakes.isEntryOccluded(zone1Roof, openField, roof92Heights, null, 7, 0.3,
                        0.5, 84.0, 0.5, 0.0, 0.0, 0.6, 120.0),
                "Calm vertical flake under 28-block-high roof should be occluded in Zone 1");
        // Diagonal wind blowing in through open upwind mouth (wind +X, ray marches -X and +Y, passes x = -11 at y = 86):
        helper.assertTrue(!SnowFlakes.isEntryOccluded(zone1Roof, openField, roof92Heights, null, 7, 0.3,
                        -8.0, 84.0, 0.5, 4.0, 0.0, 1.0, 120.0),
                "Flake entering diagonally through open upwind cave mouth should remain clear");
        // Deeper under roof in same wind (hits 1-block roof at x = 0..10 before reaching mouth):
        helper.assertTrue(SnowFlakes.isEntryOccluded(zone1Roof, openField, roof92Heights, null, 7, 0.3,
                        8.0, 84.0, 0.5, 2.0, 0.0, 1.0, 120.0),
                "Flake deeper under 28-block roof should hit roof along slanted backward ray");

        // Thin 0.5-block top-slab roof at y = 90: DDA must never skip a half-block slab!
        SnowShapeVolume slabVolume = new SnowShapeVolume(new SnowShapes());
        slabVolume.fill(0, 64, 0);
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                slabVolume.onBlockChanged(x, 90, z, topSlab);
            }
        }
        helper.assertTrue(SnowFlakes.isEntryOccluded(slabVolume, openField, (x, z) -> (short) 91, null, 11, 0.3,
                        0.5, 84.0, 0.5, 0.0, 0.0, 0.6, 120.0),
                "Zone 1 DDA must catch a 0.5-block top-slab roof");

        // Tall forest canopy (25 blocks overhead at y = 89): passes deterministically at leafPorosity = 0.30!
        SnowShapeVolume canopyVolume = new SnowShapeVolume(new SnowShapes());
        canopyVolume.fill(0, 64, 0);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                canopyVolume.onBlockChanged(x, 89, z, leaves);
            }
        }
        int passedLeaves = 0;
        int canopySamples = 400;
        for (int flake = 0; flake < canopySamples; flake++) {
            boolean occluded = SnowFlakes.isEntryOccluded(canopyVolume, openField, (x, z) -> (short) 60, null,
                    flake, 0.30, 0.5, 84.0, 0.5, 0.0, 0.0, 0.6, 120.0);
            boolean expectedPass = SnowFlakes.leafPassUnit(flake, 0, 89, 0) < 0.30;
            helper.assertTrue(occluded == !expectedPass,
                    "Overhead leaf occlusion should match deterministic leafPassUnit for flake " + flake);
            if (!occluded) {
                passedLeaves++;
            }
        }
        double passShare = (double) passedLeaves / canopySamples;
        helper.assertTrue(passShare >= 0.22 && passShare <= 0.38,
                "Overhead leaf pass share should be near leafPorosity 0.30, got " + passShare);

        // Zone 2 (SnowField 32..64 blocks away): 1-block roof at y = 114 (50 blocks above camera at y = 64),
        // with skylight at x in [-4, 4), z in [-4, 4):
        SnowShapeVolume emptyZone1 = new SnowShapeVolume(new SnowShapes());
        emptyZone1.fill(0, 64, 0);
        SnowFlakes.FieldDistanceLookup zone2CaveField = (x, y, z) -> {
            if (x < -64 || x > 63 || y < 0 || y > 127 || z < -64 || z > 63) {
                return SnowField.UNREAD;
            }
            boolean inSkylight = x >= -4 && x < 4 && z >= -4 && z < 4;
            if (inSkylight) {
                return 0;
            }
            if (y == 114) {
                return SnowField.SHELTERED;
            }
            return y < 114 ? 48 : 0;
        };
        SnowLee.HeightLookup zone2Heights = (x, z) -> (x >= -4 && x < 4 && z >= -4 && z < 4) ? (short) 60 : (short) 115;
        helper.assertTrue(SnowFlakes.isEntryOccluded(emptyZone1, zone2CaveField, zone2Heights, null, 3, 0.3,
                        8.5, 84.0, 0.5, 0.0, 0.0, 0.6, 130.0),
                "50-block-high roof in Zone 2 must occlude entering flake");
        helper.assertTrue(!SnowFlakes.isEntryOccluded(emptyZone1, zone2CaveField, zone2Heights, null, 3, 0.3,
                        0.5, 84.0, 0.5, 0.08, 0.0, 4.0, 130.0),
                "Vertical wind-braked skylight in Zone 2 must pass via fieldByte == 0 shortcut");

        // Zone 3 (beyond +-64 via noLeavesHeights): 80-block-high cavern roof at y = 144 with skylight:
        SnowFlakes.FieldDistanceLookup deepCavernField = (x, y, z) -> {
            if (x < -64 || x > 63 || y < 0 || y > 127 || z < -64 || z > 63) {
                return SnowField.UNREAD;
            }
            boolean inSkylight = x >= -4 && x < 4 && z >= -4 && z < 4;
            return inSkylight ? 0 : 40;
        };
        SnowLee.HeightLookup deepCavernHeights = (x, z) -> (x >= -4 && x < 4 && z >= -4 && z < 4)
                ? (short) 60 : (short) 145;
        helper.assertTrue(SnowFlakes.isEntryOccluded(emptyZone1, deepCavernField, deepCavernHeights, null, 5, 0.3,
                        10.5, 84.0, 0.5, 0.0, 0.0, 0.6, 160.0),
                "80-block-high cavern roof must occlude via Zone 3 noLeavesHeights");
        helper.assertTrue(!SnowFlakes.isEntryOccluded(emptyZone1, deepCavernField, deepCavernHeights, null, 5, 0.3,
                        0.5, 84.0, 0.5, 0.05, 0.0, 3.5, 160.0),
                "80-block-high skylight must remain clear in Zone 3");

        // Upwind wall 25 blocks upwind (Zone 1) and 45 blocks upwind (Zone 2) beyond halfSide = 20:
        SnowShapeVolume wall25 = new SnowShapeVolume(new SnowShapes());
        wall25.fill(0, 64, 0);
        for (int y = 60; y <= 90; y++) {
            for (int z = -10; z <= 10; z++) {
                wall25.onBlockChanged(-25, y, z, stone);
            }
        }
        helper.assertTrue(SnowFlakes.isEntryOccluded(wall25, openField, (x, z) -> x == -25 ? (short) 91 : (short) 60,
                        null, 9, 0.3, -15.0, 70.0, 0.5, 6.0, 0.0, 1.2, 100.0),
                "Upwind wall 25 blocks away (past halfSide) must cast wind shadow in Zone 1");
        helper.assertTrue(!SnowFlakes.isEntryOccluded(wall25, openField, (x, z) -> x == -25 ? (short) 91 : (short) 60,
                        null, 9, 0.3, -15.0, 92.0, 0.5, 6.0, 0.0, 1.2, 100.0),
                "Flake above 25-block upwind wall must remain clear");

        SnowFlakes.FieldDistanceLookup wall45Field = (x, y, z) -> {
            if (x < -64 || x > 63 || y < 0 || y > 127 || z < -64 || z > 63) {
                return SnowField.UNREAD;
            }
            return (x == -45 && y <= 90) ? SnowField.SHELTERED : 0;
        };
        helper.assertTrue(SnowFlakes.isEntryOccluded(emptyZone1, wall45Field,
                        (x, z) -> x == -45 ? (short) 91 : (short) 60, null, 9, 0.3, -15.0, 70.0, 0.5,
                        6.0, 0.0, 1.2, 100.0),
                "Upwind wall 45 blocks away must cast wind shadow in Zone 2");

        // Rounded snowy hill 40 blocks upwind rising at slope 0.40 (H == S, leeSlope = -0.40 along +X wind):
        SnowFlakes.FieldDistanceLookup roundedHillField = (x, y, z) -> {
            if (x < -64 || x > 63 || y < 0 || y > 127 || z < -64 || z > 63) {
                return SnowField.UNREAD;
            }
            double hillH = 64.0 + Math.max(0.0, -x) * 0.40;
            return y < (int) Math.floor(hillH) ? SnowField.SHELTERED : 0;
        };
        SnowLee.HeightLookup roundedHillHeights = (x, z) -> (short) Math.floor(64.0 + Math.max(0.0, -x) * 0.40);
        SnowFlakes.TerrainSlopeLookup roundedHillSlope = (wx, wz, out) -> {
            out[0] = -0.40;
            out[1] = 64.0 + Math.max(0.0, -wx) * 0.40;
        };
        helper.assertTrue(!SnowFlakes.isEntryOccluded(emptyZone1, roundedHillField, roundedHillHeights,
                        roundedHillSlope, 13, 0.3, -10.0, 70.0, 0.5, 12.0, 0.0, 1.8, 120.0),
                "Terrain-following lift must clear a rounded snowy hill without casting a false dry shadow");

        // SnowField UNREAD / shownBox lag fallback during fast flight must never falsely stop open-sky flakes:
        SnowFlakes.FieldDistanceLookup unreadField = (x, y, z) -> SnowField.UNREAD;
        helper.assertTrue(!SnowFlakes.isEntryOccluded(emptyZone1, unreadField, (x, z) -> (short) 64, null, 15, 0.3,
                        0.5, 80.0, 0.5, 6.0, 0.0, 1.2, 100.0),
                "Unread SnowField cells during fast flight must fall through to open sky instead of blocking");

        // Open sky above highestSurface exits immediately clear even if a lookup were solid below:
        helper.assertTrue(!SnowFlakes.isEntryOccluded(emptyZone1, (x, y, z) -> SnowField.SHELTERED,
                        (x, z) -> (short) 64, null, 17, 0.3, 0.5, 105.0, 0.5, 6.0, 0.0, 1.2, 100.0),
                "Entry above highestSurface must early-out clear immediately");

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void nearComputeConstantsAndPackingAreExact(GameTestHelper helper) {
        helper.assertTrue(SnowFlakes.SHAPE_COUNT <= 64,
                "Near compute 6-bit shape index field requires SHAPE_COUNT <= 64, got " + SnowFlakes.SHAPE_COUNT);
        helper.assertTrue(SnowFlakes.CAPACITY % SnowFlakes.COMPUTE_GROUP_SIZE == 0,
                "CAPACITY must divide COMPUTE_GROUP_SIZE evenly");
        helper.assertTrue(SnowFlakes.COMPUTE_DISPATCH_GROUPS == SnowFlakes.CAPACITY / SnowFlakes.COMPUTE_GROUP_SIZE
                        && SnowFlakes.COMPUTE_DISPATCH_GROUPS <= 65535,
                "COMPUTE_DISPATCH_GROUPS must equal CAPACITY / COMPUTE_GROUP_SIZE and fit in 65535");
        helper.assertTrue(SnowFlakes.COMPUTE_DOT_CAPACITY == SnowFlakes.CAPACITY
                        && SnowFlakes.COMPUTE_SHAPE_CAPACITY == SnowFlakes.CAPACITY
                        && SnowFlakes.COMPUTE_SPLAT_CAPACITY == SnowFlakes.CAPACITY,
                "Near dot, shape and splat SSBO capacities must all match CAPACITY");
        helper.assertTrue(SnowFlakes.COMPUTE_STATE_OFFSET == 0
                        && SnowFlakes.COMPUTE_SPLAT_OFFSET == SnowFlakes.CAPACITY
                        && SnowFlakes.COMPUTE_VELOCITY_OFFSET == 2 * SnowFlakes.CAPACITY
                        && SnowFlakes.COMPUTE_STATE_VEC4S == 3 * SnowFlakes.CAPACITY,
                "Near SoA state offsets must partition three contiguous CAPACITY vec4 regions");
        helper.assertTrue(SnowFlakes.COMPUTE_BEHIND_DOT_OFFSET == 0
                        && SnowFlakes.COMPUTE_BEHIND_SHAPE_OFFSET == SnowFlakes.CAPACITY
                        && SnowFlakes.COMPUTE_BEHIND_SPLAT_OFFSET == 2 * SnowFlakes.CAPACITY
                        && SnowFlakes.COMPUTE_BEHIND_INDEX_ENTRIES == 3 * SnowFlakes.CAPACITY,
                "Near behind-translucent index partitions must each hold CAPACITY entries");
        helper.assertTrue(SnowFlakes.COMPUTE_CONTROL_INTS * Integer.BYTES >= 128,
                "Near control buffer must hold 6 draw commands and 6 counters");
        helper.assertTrue(SnowFlakes.COMPUTE_DOT_DRAW_OFFSET == 0L
                        && SnowFlakes.COMPUTE_SHAPE_DRAW_OFFSET == 16L
                        && SnowFlakes.COMPUTE_SPLAT_DRAW_OFFSET == 32L
                        && SnowFlakes.COMPUTE_BEHIND_DOT_DRAW_OFFSET == 48L
                        && SnowFlakes.COMPUTE_BEHIND_SHAPE_DRAW_OFFSET == 64L
                        && SnowFlakes.COMPUTE_BEHIND_SPLAT_DRAW_OFFSET == 80L,
                "Near indirect command offsets must match std430 NearControlBuffer layout");

        int[] halfPatterns = {0x0000, 0x1234, 0x3C00, 0x7BFF, 0xFFFF};
        double[] weights = {0.0, SnowFlakes.COMPUTE_MIN_SHAPE_WEIGHT, 0.25, 0.5, 0.75, 1.0};
        for (int shapeIndex = 0; shapeIndex < SnowFlakes.SHAPE_COUNT; shapeIndex++) {
            for (int halfBits : halfPatterns) {
                for (double weight : weights) {
                    int packed = SnowFlakes.packShapeMeta(halfBits, weight, shapeIndex);
                    helper.assertTrue(SnowFlakes.unpackShapeLowHalfBits(packed) == halfBits,
                            "Low half bits corrupted for shape " + shapeIndex);
                    helper.assertTrue(SnowFlakes.unpackShapeIndex(packed) == shapeIndex,
                            "shapeIndex mismatch for shape " + shapeIndex);
                    double unpackedWeight = SnowFlakes.unpackShapeWeight(packed);
                    helper.assertTrue(Math.abs(unpackedWeight - weight)
                                    <= 0.5 / SnowFlakes.COMPUTE_SHAPE_WEIGHT_MAX + 1.0e-12,
                            "shapeWeight quantization error too large: " + unpackedWeight + " vs " + weight);
                    if (weight >= SnowFlakes.COMPUTE_MIN_SHAPE_WEIGHT) {
                        helper.assertTrue(unpackedWeight > 0.0,
                                "Weights at or above COMPUTE_MIN_SHAPE_WEIGHT must quantize positive");
                    }
                }
            }
        }

        double[] turnUnits = {0.0, 0.125, 0.25, 0.5, 0.75, 0.9999};
        for (int halfBits : halfPatterns) {
            for (double turnUnit : turnUnits) {
                int packed = SnowFlakes.packSplatMipTurn(halfBits, turnUnit);
                helper.assertTrue(SnowFlakes.unpackSplatMipHalfBits(packed) == halfBits,
                        "Splat mip half bits corrupted");
                double expectedRadians = turnUnit * 2.0 * Math.PI;
                double actualRadians = SnowFlakes.unpackSplatTurnRadians(packed);
                helper.assertTrue(Math.abs(actualRadians - expectedRadians)
                                <= (2.0 * Math.PI / SnowFlakes.COMPUTE_TURN_STEPS) + 1.0e-12,
                        "Splat turn error too large: " + actualRadians + " vs " + expectedRadians);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void nearComputeShaderConstantsAndContractsMatchJava(GameTestHelper helper) {
        Map<String, Double> updateComp = parseShaderConstants(helper, "snow_flake_update.comp");
        Map<String, Double> lookComp = parseShaderConstants(helper, "snow_flake_look.comp");
        Map<String, Double> drawIndirect = parseShaderConstants(helper, "snow_flakes_draw_indirect.glsl");
        if (updateComp == null || lookComp == null || drawIndirect == null) {
            return;
        }

        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "NEAR_COMPUTE_GROUP_SIZE",
                SnowFlakes.COMPUTE_GROUP_SIZE, 0.0);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "NEAR_COMPUTE_DISPATCH_GROUPS",
                SnowFlakes.COMPUTE_DISPATCH_GROUPS, 0.0);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "NEAR_STATE_OFFSET",
                SnowFlakes.COMPUTE_STATE_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "NEAR_SPLAT_OFFSET",
                SnowFlakes.COMPUTE_SPLAT_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "NEAR_VELOCITY_OFFSET",
                SnowFlakes.COMPUTE_VELOCITY_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "SNOW_SUBSTEP_BLOCKS",
                SnowFlakes.SUBSTEP_BLOCKS, 1.0e-6);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "SNOW_MOST_SUBSTEPS",
                SnowFlakes.MOST_SUBSTEPS, 0.0);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "SNOW_HIT_REFINEMENTS",
                SnowFlakes.HIT_REFINEMENTS, 0.0);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "SNOW_ENTRY_OCCLUSION_ZONE1_MAX_STEPS",
                SnowFlakes.ENTRY_OCCLUSION_ZONE1_MAX_STEPS, 0.0);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "SNOW_ENTRY_OCCLUSION_ZONE2_MAX_STEPS",
                SnowFlakes.ENTRY_OCCLUSION_ZONE2_MAX_STEPS, 0.0);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "SNOW_ENTRY_OCCLUSION_ZONE2_STEP",
                SnowFlakes.ENTRY_OCCLUSION_ZONE2_STEP, 1.0e-6);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "SNOW_ENTRY_OCCLUSION_VERTICAL_RATIO",
                SnowFlakes.ENTRY_OCCLUSION_VERTICAL_RATIO, 1.0e-6);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "SNOW_FIELD_SHELTERED",
                SnowField.SHELTERED, 0.0);
        checkShaderConstant(helper, "snow_flake_update.comp", updateComp, "SNOW_FIELD_UNREAD",
                SnowField.UNREAD, 0.0);

        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_COMPUTE_GROUP_SIZE",
                SnowFlakes.COMPUTE_GROUP_SIZE, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_STATE_OFFSET",
                SnowFlakes.COMPUTE_STATE_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_SPLAT_OFFSET",
                SnowFlakes.COMPUTE_SPLAT_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_VELOCITY_OFFSET",
                SnowFlakes.COMPUTE_VELOCITY_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_DOT_CAPACITY",
                SnowFlakes.COMPUTE_DOT_CAPACITY, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_SHAPE_CAPACITY",
                SnowFlakes.COMPUTE_SHAPE_CAPACITY, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_SPLAT_CAPACITY",
                SnowFlakes.COMPUTE_SPLAT_CAPACITY, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_BEHIND_DOT_OFFSET",
                SnowFlakes.COMPUTE_BEHIND_DOT_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_BEHIND_SHAPE_OFFSET",
                SnowFlakes.COMPUTE_BEHIND_SHAPE_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_BEHIND_SPLAT_OFFSET",
                SnowFlakes.COMPUTE_BEHIND_SPLAT_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_QUAD_VERTICES",
                SnowFlakes.COMPUTE_QUAD_VERTICES, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_SHAPE_WEIGHT_MAX",
                SnowFlakes.COMPUTE_SHAPE_WEIGHT_MAX, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_SHAPE_WEIGHT_SHIFT",
                SnowFlakes.COMPUTE_SHAPE_WEIGHT_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_SHAPE_INDEX_SHIFT",
                SnowFlakes.COMPUTE_SHAPE_INDEX_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_SHAPE_INDEX_MASK",
                SnowFlakes.COMPUTE_SHAPE_INDEX_MASK, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_MIN_SHAPE_WEIGHT",
                SnowFlakes.COMPUTE_MIN_SHAPE_WEIGHT, 1.0e-7);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_TURN_STEPS",
                SnowFlakes.COMPUTE_TURN_STEPS, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_TURN_MASK",
                SnowFlakes.COMPUTE_TURN_MASK, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "NEAR_TURN_SHIFT",
                SnowFlakes.COMPUTE_TURN_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "SNOW_SHAPE_SIZE",
                SnowFlakes.SHAPE_SIZE, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "SNOW_SHAPE_REACH",
                SnowFlakes.SHAPE_REACH, 1.0e-6);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "SNOW_LONGEST_SHAPE_STREAK",
                SnowFlakes.LONGEST_SHAPE_STREAK, 1.0e-6);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "SNOW_DEPTH_TILE_SHIFT",
                SnowFarField.DEPTH_TILE_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "SNOW_DEPTH_TILE_MAX_COUNT",
                SnowFarField.DEPTH_TILE_MAX_COUNT, 0.0);
        checkShaderConstant(helper, "snow_flake_look.comp", lookComp, "SNOW_DEPTH_CULL_MARGIN",
                SnowFarField.DEPTH_CULL_MARGIN, 1.0e-9);

        checkShaderConstant(helper, "snow_flakes_draw_indirect.glsl", drawIndirect, "NEAR_QUAD_VERTICES",
                SnowFlakes.COMPUTE_QUAD_VERTICES, 0.0);
        checkShaderConstant(helper, "snow_flakes_draw_indirect.glsl", drawIndirect, "NEAR_BEHIND_DOT_OFFSET",
                SnowFlakes.COMPUTE_BEHIND_DOT_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flakes_draw_indirect.glsl", drawIndirect, "NEAR_BEHIND_SHAPE_OFFSET",
                SnowFlakes.COMPUTE_BEHIND_SHAPE_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flakes_draw_indirect.glsl", drawIndirect, "NEAR_BEHIND_SPLAT_OFFSET",
                SnowFlakes.COMPUTE_BEHIND_SPLAT_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flakes_draw_indirect.glsl", drawIndirect, "NEAR_SHAPE_WEIGHT_MAX",
                SnowFlakes.COMPUTE_SHAPE_WEIGHT_MAX, 0.0);
        checkShaderConstant(helper, "snow_flakes_draw_indirect.glsl", drawIndirect, "NEAR_SHAPE_WEIGHT_SHIFT",
                SnowFlakes.COMPUTE_SHAPE_WEIGHT_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_flakes_draw_indirect.glsl", drawIndirect, "NEAR_SHAPE_INDEX_SHIFT",
                SnowFlakes.COMPUTE_SHAPE_INDEX_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_flakes_draw_indirect.glsl", drawIndirect, "NEAR_SHAPE_INDEX_MASK",
                SnowFlakes.COMPUTE_SHAPE_INDEX_MASK, 0.0);
        checkShaderConstant(helper, "snow_flakes_draw_indirect.glsl", drawIndirect, "NEAR_TURN_STEPS",
                SnowFlakes.COMPUTE_TURN_STEPS, 0.0);
        checkShaderConstant(helper, "snow_flakes_draw_indirect.glsl", drawIndirect, "NEAR_TURN_MASK",
                SnowFlakes.COMPUTE_TURN_MASK, 0.0);
        checkShaderConstant(helper, "snow_flakes_draw_indirect.glsl", drawIndirect, "NEAR_TURN_SHIFT",
                SnowFlakes.COMPUTE_TURN_SHIFT, 0.0);

        String updateSource = readShaderSource(helper, "snow_flake_update.comp");
        String lookSource = readShaderSource(helper, "snow_flake_look.comp");
        String drawSource = readShaderSource(helper, "snow_flakes_draw_indirect.glsl");
        if (updateSource == null || lookSource == null || drawSource == null) {
            return;
        }
        String expectedLayout = "layout(local_size_x = 64, local_size_y = 1, local_size_z = 1) in;";
        helper.assertTrue(updateSource.contains(expectedLayout),
                "snow_flake_update.comp must use a 64-thread workgroup");
        helper.assertTrue(lookSource.contains(expectedLayout),
                "snow_flake_look.comp must use a 64-thread workgroup");
        helper.assertTrue(updateSource.contains("snowField") && updateSource.contains("snowEntryOccluded"),
                "snow_flake_update.comp must perform 3-zone snowField entry occlusion");
        helper.assertTrue(!drawSource.contains("GEOMETRY_SHADER"),
                "snow_flakes_draw_indirect.glsl must not use a geometry shader");
        helper.assertTrue(!drawSource.contains("depthTiles"),
                "snow_flakes_draw_indirect.glsl should not sample depthTiles after compute look culling");

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void snowDebugShadersMatchConstantsAndContracts(GameTestHelper helper) {
        Map<String, Double> surfaceConstants = parseShaderConstants(helper, "snow_debug_surface.fsh");
        String flakesSource = readShaderSource(helper, "snow_debug_flakes.glsl");
        String surfaceSource = readShaderSource(helper, "snow_debug_surface.fsh");
        if (surfaceConstants == null || flakesSource == null || surfaceSource == null) {
            return;
        }

        checkShaderConstant(helper, "snow_debug_surface.fsh", surfaceConstants, "SNOW_DEBUG_MODE_LEE", 1.0, 0.0);
        checkShaderConstant(helper, "snow_debug_surface.fsh", surfaceConstants, "SNOW_DEBUG_MODE_CAVITY", 2.0, 0.0);
        checkShaderConstant(helper, "snow_debug_surface.fsh", surfaceConstants, "SNOW_DEBUG_MODE_ENTRY", 3.0, 0.0);
        checkShaderConstant(helper, "snow_debug_surface.fsh", surfaceConstants, "SNOW_DEBUG_MODE_SLOPE", 4.0, 0.0);
        checkShaderConstant(helper, "snow_debug_surface.fsh", surfaceConstants, "SNOW_VOLUME_SIZE",
                SnowShapeVolume.SIZE, 0.0);
        checkShaderConstant(helper, "snow_debug_surface.fsh", surfaceConstants, "SNOW_ENTRY_OCCLUSION_ZONE1_MAX_STEPS",
                SnowFlakes.ENTRY_OCCLUSION_ZONE1_MAX_STEPS, 0.0);
        checkShaderConstant(helper, "snow_debug_surface.fsh", surfaceConstants, "SNOW_ENTRY_OCCLUSION_ZONE2_MAX_STEPS",
                SnowFlakes.ENTRY_OCCLUSION_ZONE2_MAX_STEPS, 0.0);
        checkShaderConstant(helper, "snow_debug_surface.fsh", surfaceConstants, "SNOW_ENTRY_OCCLUSION_ZONE2_STEP",
                SnowFlakes.ENTRY_OCCLUSION_ZONE2_STEP, 1.0e-6);
        checkShaderConstant(helper, "snow_debug_surface.fsh", surfaceConstants,
                "SNOW_ENTRY_OCCLUSION_VERTICAL_RATIO", SnowFlakes.ENTRY_OCCLUSION_VERTICAL_RATIO, 1.0e-6);
        checkShaderConstant(helper, "snow_debug_surface.fsh", surfaceConstants, "SNOW_FIELD_SHELTERED",
                SnowField.SHELTERED, 0.0);
        checkShaderConstant(helper, "snow_debug_surface.fsh", surfaceConstants, "SNOW_FIELD_UNREAD",
                SnowField.UNREAD, 0.0);

        helper.assertTrue(flakesSource.contains("SNOW_DEBUG_COMPUTE_STATE")
                        && flakesSource.contains("NearStateSoaBuffer")
                        && flakesSource.contains("uniform sampler2D flakeState;"),
                "snow_debug_flakes.glsl must support both compute SSBO and GL 4.1 texture state");
        helper.assertTrue(flakesSource.contains("SNOW_STOPPED_PHASE")
                        && flakesSource.contains("snowLeeWeightAt")
                        && flakesSource.contains("snowCavityWindScale"),
                "snow_debug_flakes.glsl must classify stopped, lee-hidden, and cavity-braked flakes");
        helper.assertTrue(surfaceSource.contains("snowDebugEntryCode")
                        && surfaceSource.contains("debugLeeColor")
                        && surfaceSource.contains("debugCavityColor")
                        && surfaceSource.contains("debugSlopeColor"),
                "snow_debug_surface.fsh must implement lee, cavity, entry, and slope overlays");

        helper.succeed();
    }

    private static String readShaderSource(GameTestHelper helper, String shaderFile) {
        String resourcePath = "/assets/frostedheart/shaders/" + shaderFile;
        try (InputStream stream = SnowFlakes.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                helper.fail("Shader resource " + resourcePath + " was not found on the classpath");
                return null;
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            helper.fail("Failed to read shader resource " + resourcePath + ": " + exception.getMessage());
            return null;
        }
    }

    private static Map<String, Double> parseShaderConstants(GameTestHelper helper, String shaderFile) {
        String source = readShaderSource(helper, shaderFile);
        if (source == null) {
            return null;
        }
        Map<String, Double> constants = new HashMap<>();
        String[] lines = source.split("\\R");
        for (String line : lines) {
            Matcher matcher = GLSL_CONST_PATTERN.matcher(line);
            if (!matcher.find()) {
                continue;
            }
            String name = matcher.group(1);
            String valueText = matcher.group(2).trim();
            if (valueText.endsWith("u") || valueText.endsWith("U")) {
                valueText = valueText.substring(0, valueText.length() - 1);
            }
            try {
                constants.put(name, Double.parseDouble(valueText));
            } catch (NumberFormatException ignored) {
                // Skip non-literal expressions.
            }
        }
        return constants;
    }

    private static void checkShaderConstant(GameTestHelper helper, String fileName, Map<String, Double> constants,
            String name, double expected, double tolerance) {
        Double actual = constants.get(name);
        helper.assertTrue(actual != null, fileName + " is missing const " + name);
        helper.assertTrue(Math.abs(actual - expected) <= tolerance, fileName + " defines " + name + " = " + actual
                + " instead of Java value " + expected);
    }

    private static double smoothstep(double edge0, double edge1, double x) {
        double t = Math.max(0.0, Math.min(1.0, (x - edge0) / Math.max(1.0e-9, edge1 - edge0)));
        return t * t * (3.0 - 2.0 * t);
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
