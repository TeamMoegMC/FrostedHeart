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

import com.mojang.logging.LogUtils;
import com.teammoeg.frostedheart.content.climate.render.sky.SkySetting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the smoothed macro terrain surface S and relief lee map twin (SnowLee) against independent brute-force
 * references on synthetic terrain layouts, verifies overhang behavior, terrain-following vertical velocity, sub-box
 * flake density over a hill, rebuild trigger rules, and shared GLSL constants across all snow and cavity shaders.
 */
@GameTestHolder("frostedheart_weather")
@PrefixGameTestTemplate(false)
public final class SnowLeeGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double TOLERANCE = 1.0e-9;
    private static final float SCAN_TOLERANCE = 2.0e-3F;
    private static final int TEST_MAP = 256;
    private static final int TEST_HALF = TEST_MAP / 2;
    private static final int TEST_SMOOTH = TEST_MAP / SnowLee.SMOOTH_SCALE;
    private static final int TEST_REACH = 128;
    private static final int[] TEST_STRIDES = {1, 2, 4, 8, 16, 32, 64};
    private static final short GROUND = 64;
    private static final Pattern GLSL_CONST_PATTERN = Pattern.compile(
            "^\\s*const\\s+(?:int|uint|float)\\s+([A-Z0-9_]+)\\s*=\\s*([^;]+);");

    @GameTest(template = "phase0a_empty", timeoutTicks = 120)
    public static void smoothTerrainAndReliefScanMatchBruteForceOnAllShapes(GameTestHelper helper) {
        float[] smooth = new float[TEST_SMOOTH * TEST_SMOOTH];
        float[] smoothScratchA = new float[2 * TEST_SMOOTH * TEST_SMOOTH];
        float[] smoothScratchB = new float[2 * TEST_SMOOTH * TEST_SMOOTH];
        float[] leeOut = new float[TEST_MAP * TEST_MAP];
        float[] slopeOut = new float[TEST_MAP * TEST_MAP];
        float[] rawA = new float[TEST_MAP * TEST_MAP];
        float[] rawB = new float[TEST_MAP * TEST_MAP];
        float[] relA = new float[TEST_MAP * TEST_MAP];
        float[] relB = new float[TEST_MAP * TEST_MAP];
        double slope = 0.21;

        // 0. Normalized Gaussian smoothing matches brute force 2D sum and does not droop next to UNKNOWN columns:
        SnowLee.HeightLookup partialFlat = (x, z) -> x < -40 ? FarHeights.UNKNOWN : GROUND;
        SnowLee.buildSmoothHeights(TEST_MAP, partialFlat, -TEST_HALF, -TEST_HALF, smooth, smoothScratchA,
                smoothScratchB);
        int[] checkCoords = {0, 10, 44, 64, 90, 127};
        for (int tz : checkCoords) {
            for (int tx : checkCoords) {
                float expected = SnowLee.bruteForceSmoothTexel(TEST_MAP, partialFlat, -TEST_HALF, -TEST_HALF, tx, tz);
                float actual = smooth[tz * TEST_SMOOTH + tx];
                checkFloatNear(helper, "partialFlat smooth at (" + tx + ", " + tz + ")", actual, expected, 1.0e-2F);
                if (tx >= 44) {
                    checkFloatNear(helper, "normalized smooth next to UNKNOWN", actual, GROUND, 1.0e-2F);
                }
            }
        }

        // 1. Plain: S = 64 everywhere, h_lee < 64, terrainSlope = 0, full snow everywhere:
        SnowLee.HeightLookup plain = (x, z) -> GROUND;
        runSmoothAndScan(plain, TEST_MAP, TEST_STRIDES, 1.0, 0.0, slope, true, smooth, smoothScratchA, smoothScratchB,
                leeOut, slopeOut, rawA, rawB, relA, relB);
        assertScanMatchesBruteForceSampled(helper, "plain", plain, smooth, 1.0, 0.0, slope, true, leeOut);
        float plainLee = SnowLee.sampleBilinear(leeOut, TEST_MAP, 0.5, 0.5, 1.0, 0.0);
        float plainSlope = SnowLee.sampleBilinear(slopeOut, TEST_MAP, 0.5, 0.5, 1.0, 0.0);
        helper.assertTrue(plainLee < GROUND, "plain got lee height " + plainLee + " instead of below " + GROUND);
        checkFloatNear(helper, "plain terrain slope", plainSlope, 0.0F, 1.0e-3F);

        // 2. Rounded 60-block hill centered at x = -56, z = 0 (radius 88 raised cosine, foot at x = +32):
        // leaves the plain behind it (x = 40..100, where terrain is 64) its full snow (h_lee <= 64):
        SnowLee.HeightLookup roundedHill = (x, z) -> {
            double dx = x + 56.0;
            double dz = z;
            double radius = Math.sqrt(dx * dx + dz * dz);
            if (radius >= 88.0) {
                return GROUND;
            }
            double rise = 60.0 * 0.5 * (1.0 + Math.cos(Math.PI * radius / 88.0));
            return (short) Math.round(GROUND + rise);
        };
        runSmoothAndScan(roundedHill, TEST_MAP, TEST_STRIDES, 1.0, 0.0, slope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        assertScanMatchesBruteForceSampled(helper, "rounded 60-block hill", roundedHill, smooth, 1.0, 0.0, slope, true,
                leeOut);
        // Upwind slope has positive slope, downwind slope has negative slope:
        float hillUpwindSlope = SnowLee.sampleBilinear(slopeOut, TEST_MAP, -85.5, 0.5, 1.0, 0.0);
        float hillDownwindSlope = SnowLee.sampleBilinear(slopeOut, TEST_MAP, -25.5, 0.5, 1.0, 0.0);
        helper.assertTrue(hillUpwindSlope > 0.3F, "hill upwind slope was " + hillUpwindSlope + ", expected > 0.3");
        helper.assertTrue(hillDownwindSlope < -0.3F, "hill downwind slope was " + hillDownwindSlope
                + ", expected < -0.3");
        // Plain behind the rounded hill (x = 40..100, where terrain is back to 64) keeps full snow (h_lee <= H):
        for (int x = 40; x <= 100; x += 10) {
            float lee = SnowLee.sampleBilinear(leeOut, TEST_MAP, x + 0.5, 0.5, 1.0, 0.0);
            short terrain = roundedHill.heightAt(x, 0);
            if (lee > terrain) {
                helper.fail("rounded 60-block hill cast lee " + lee + " onto plain of height " + terrain + " at x = "
                        + x);
                return;
            }
        }

        // 3. Sharp 45-degree ridge (50 blocks tall at x = -50, foot at x = 0): lee behind crest, reattaches past foot:
        SnowLee.HeightLookup sharpRidge = (x, z) -> (short) Math.max(GROUND, 114 - Math.abs(x + 50));
        runSmoothAndScan(sharpRidge, TEST_MAP, TEST_STRIDES, 1.0, 0.0, slope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        assertScanMatchesBruteForceSampled(helper, "45-degree ridge", sharpRidge, smooth, 1.0, 0.0, slope, true, leeOut);
        float behindRidgeCrest = SnowLee.sampleBilinear(leeOut, TEST_MAP, -44.5, 0.5, 1.0, 0.0);
        helper.assertTrue(behindRidgeCrest > sharpRidge.heightAt(-45, 0) + 1.0F,
                "45-degree ridge crest cast no separation lee, got " + behindRidgeCrest);
        // Far past foot (x = 50, 50 blocks past foot = 100 blocks from crest) has reattached (raw scan would be 93!):
        float farPastRidge = SnowLee.sampleBilinear(leeOut, TEST_MAP, 50.5, 0.5, 1.0, 0.0);
        helper.assertTrue(farPastRidge <= GROUND, "45-degree ridge failed to reattach by x = 50, got " + farPastRidge);

        // 4a. 20-block cliff downwind (plateau 84 for x <= -20, plain 64 for x > -20): lee behind rim, reattaches ~48:
        SnowLee.HeightLookup downwindCliff = (x, z) -> x <= -20 ? (short) 84 : GROUND;
        runSmoothAndScan(downwindCliff, TEST_MAP, TEST_STRIDES, 1.0, 0.0, slope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        assertScanMatchesBruteForceSampled(helper, "downwind 20-block cliff", downwindCliff, smooth, 1.0, 0.0, slope,
                true, leeOut);
        float cliffRim = SnowLee.sampleBilinear(leeOut, TEST_MAP, -18.5, 0.5, 1.0, 0.0);
        helper.assertTrue(cliffRim > 81.0F && cliffRim <= 84.0F,
                "20-block cliff rim lee at t=1 was " + cliffRim + " instead of near 83");
        float cliffMid = SnowLee.sampleBilinear(leeOut, TEST_MAP, -9.5, 0.5, 1.0, 0.0);
        helper.assertTrue(cliffMid > 72.0F, "20-block cliff lee 10 blocks behind was " + cliffMid + ", expected > 72");
        float cliffReattached = SnowLee.sampleBilinear(leeOut, TEST_MAP, 40.5, 0.5, 1.0, 0.0);
        helper.assertTrue(cliffReattached <= GROUND,
                "20-block cliff lee did not reattach by 60 blocks behind, got " + cliffReattached);

        // 4b. 20-block cliff upwind foot (plain 64 for x < 20, plateau 84 for x >= 20): NO false lee at upwind foot:
        SnowLee.HeightLookup upwindCliff = (x, z) -> x >= 20 ? (short) 84 : GROUND;
        runSmoothAndScan(upwindCliff, TEST_MAP, TEST_STRIDES, 1.0, 0.0, slope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        assertScanMatchesBruteForceSampled(helper, "upwind 20-block cliff", upwindCliff, smooth, 1.0, 0.0, slope,
                true, leeOut);
        for (int x = 0; x <= 19; x++) {
            float upwindLee = SnowLee.sampleBilinear(leeOut, TEST_MAP, x + 0.5, 0.5, 1.0, 0.0);
            if (upwindLee > GROUND) {
                helper.fail("20-block cliff cast false lee " + upwindLee + " at upwind foot x = " + x);
                return;
            }
        }

        // 5. House (8x8 footprint, 5 blocks tall at x in [-24, -17], z in [-4, 3]): keeps its lee:
        SnowLee.HeightLookup house = (x, z) -> (x >= -24 && x <= -17 && z >= -4 && z <= 3) ? (short) 69 : GROUND;
        runSmoothAndScan(house, TEST_MAP, TEST_STRIDES, 1.0, 0.0, slope, true, smooth, smoothScratchA, smoothScratchB,
                leeOut, slopeOut, rawA, rawB, relA, relB);
        assertScanMatchesBruteForceSampled(helper, "8x8 house", house, smooth, 1.0, 0.0, slope, true, leeOut);
        float behindHouse = SnowLee.sampleBilinear(leeOut, TEST_MAP, -6.5, 0.5, 1.0, 0.0);
        helper.assertTrue(behindHouse > 66.0F && behindHouse < 67.5F,
                "8x8 house lee 10 blocks behind was " + behindHouse + " instead of about 66.8");

        // 6. 1-block-thick, 7-wide wall at x = -20, z in [-3, 3], height 68: keeps its lee, wall top stays open:
        SnowLee.HeightLookup wall = (x, z) -> (x == -20 && z >= -3 && z <= 3) ? (short) 68 : GROUND;
        runSmoothAndScan(wall, TEST_MAP, TEST_STRIDES, 1.0, 0.0, slope, true, smooth, smoothScratchA, smoothScratchB,
                leeOut, slopeOut, rawA, rawB, relA, relB);
        assertScanMatchesBruteForceSampled(helper, "7-wide wall", wall, smooth, 1.0, 0.0, slope, true, leeOut);
        float wallTop = SnowLee.sampleBilinear(leeOut, TEST_MAP, -19.5, 0.5, 1.0, 0.0);
        helper.assertTrue(wallTop < GROUND, "wall top got lee " + wallTop + " instead of below " + GROUND);
        float behindWall = SnowLee.sampleBilinear(leeOut, TEST_MAP, -9.5, 0.5, 1.0, 0.0);
        helper.assertTrue(behindWall > 65.5F && behindWall < 66.2F,
                "7-wide wall lee 10 blocks behind was " + behindWall + " instead of about 65.9");

        // Diagonal 45-degree wind over a 1-block-thick long wall: keeps its lee and matches brute force:
        double diag = Math.sqrt(0.5);
        SnowLee.HeightLookup longWall = (x, z) -> (x == -8 && z >= -40 && z <= 40) ? (short) 74 : GROUND;
        runSmoothAndScan(longWall, TEST_MAP, TEST_STRIDES, diag, diag, slope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        assertScanMatchesBruteForceSampled(helper, "diagonal 1-thick wall", longWall, smooth, diag, diag, slope, true,
                leeOut);
        float diagLee = SnowLee.sampleBilinear(leeOut, TEST_MAP, 0.5, 0.5, diag, diag);
        helper.assertTrue(diagLee > 70.0F && diagLee < 72.5F,
                "diagonal 1-thick wall lee was " + diagLee + " instead of about 71.3");

        // 7. 1-block tower at 0, 30, 45 deg and 2-wide pillar cast NO lee; 3-wide wall keeps its lee:
        SnowLee.HeightLookup tower = (x, z) -> (x == -20 && z == 0) ? (short) 84 : GROUND;
        double[] towerAngles = {0.0, Math.toRadians(30.0), Math.toRadians(45.0)};
        for (double angle : towerAngles) {
            double dirX = Math.cos(angle);
            double dirZ = Math.sin(angle);
            runSmoothAndScan(tower, TEST_MAP, TEST_STRIDES, dirX, dirZ, slope, true, smooth, smoothScratchA,
                    smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
            for (int index = 0; index < leeOut.length; index++) {
                if (leeOut[index] > GROUND) {
                    helper.fail("1-block tower at " + Math.toDegrees(angle) + " deg cast lee " + leeOut[index]);
                    return;
                }
            }
        }
        SnowLee.HeightLookup twoWide = (x, z) -> (x == -20 && (z == 0 || z == 1)) ? (short) 84 : GROUND;
        runSmoothAndScan(twoWide, TEST_MAP, TEST_STRIDES, 1.0, 0.0, slope, true, smooth, smoothScratchA, smoothScratchB,
                leeOut, slopeOut, rawA, rawB, relA, relB);
        for (int index = 0; index < leeOut.length; index++) {
            if (leeOut[index] > GROUND) {
                helper.fail("2-wide pillar cast lee " + leeOut[index]);
                return;
            }
        }
        SnowLee.HeightLookup threeWide = (x, z) -> (x == -20 && z >= -1 && z <= 1) ? (short) 84 : GROUND;
        runSmoothAndScan(threeWide, TEST_MAP, TEST_STRIDES, 1.0, 0.0, slope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        float threeWideLee = SnowLee.sampleBilinear(leeOut, TEST_MAP, -9.5, 0.5, 1.0, 0.0);
        helper.assertTrue(threeWideLee > 70.0F, "3-wide wall lee 10 blocks behind was " + threeWideLee
                + ", expected > 70");

        // 8. 70-block mountain + frozen lake + lakeside shelter: bounded wake reattaches near shoreline:
        short lakeHeight = 63;
        short mtnCrest = 133;
        short shelterHeight = 70;
        SnowLee.HeightLookup mountainLakeShelter = (x, z) -> {
            if (x <= -40) {
                return mtnCrest;
            }
            if (x < -5) {
                return (short) (mtnCrest - 2 * (x + 40));
            }
            if (x >= 25 && x <= 32 && z >= -4 && z <= 3) {
                return shelterHeight;
            }
            return lakeHeight;
        };
        double[] lakeSlopes = {0.45, 0.25};
        for (double lakeSlope : lakeSlopes) {
            runSmoothAndScan(mountainLakeShelter, TEST_MAP, TEST_STRIDES, 1.0, 0.0, lakeSlope, true, smooth,
                    smoothScratchA, smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
            assertScanMatchesBruteForceSampled(helper, "70-block mountain lake (c=" + lakeSlope + ")",
                    mountainLakeShelter, smooth, 1.0, 0.0, lakeSlope, true, leeOut);
            float behindCrest = SnowLee.sampleBilinear(leeOut, TEST_MAP, -38.5, 0.5, 1.0, 0.0);
            helper.assertTrue(behindCrest > 130.0F,
                    "70-block mountain (c=" + lakeSlope + ") lee 1 block past crest was " + behindCrest
                            + ", expected > 130");
            float shorePlus20 = SnowLee.sampleBilinear(leeOut, TEST_MAP, 15.5, 0.5, 1.0, 0.0);
            helper.assertTrue(shorePlus20 <= lakeHeight,
                    "70-block mountain (c=" + lakeSlope + ") failed to reattach 20 blocks past shore: got "
                            + shorePlus20);
            float atShelterFront = SnowLee.sampleBilinear(leeOut, TEST_MAP, 24.5, 0.5, 1.0, 0.0);
            double frontShare = SnowLee.leeShare(lakeHeight + 1.0, atShelterFront, lakeHeight, lakeHeight, 3.0);
            checkNear(helper, "lakeside shelter upwind share (c=" + lakeSlope + ")", frontShare, 1.0);
            float behindShelter = SnowLee.sampleBilinear(leeOut, TEST_MAP, 34.5, 0.5, 1.0, 0.0);
            helper.assertTrue(behindShelter > lakeHeight + 4.0F,
                    "lakeside shelter (c=" + lakeSlope + ") failed to cast its own lee: got " + behindShelter);
        }

        // 9. Diagonal ridge across-wind smoothness (no voxel sawteeth along oblique cliff contours):
        SnowLee.HeightLookup diagonalCliff = (x, z) -> (x + z <= 0) ? (short) 84 : GROUND;
        runSmoothAndScan(diagonalCliff, TEST_MAP, TEST_STRIDES, 1.0, 0.0, slope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        double diagSum = 0.0;
        double diagSumSq = 0.0;
        int diagCount = 0;
        for (int step = -40; step <= 40; step++) {
            double zCoord = step * 0.25;
            double xCoord = 10.5 - zCoord;
            double val = SnowLee.sampleBilinear(leeOut, TEST_MAP, xCoord, zCoord, 1.0, 0.0);
            diagSum += val;
            diagSumSq += val * val;
            diagCount++;
        }
        double diagMean = diagSum / diagCount;
        double diagVariance = diagSumSq / diagCount - diagMean * diagMean;
        helper.assertTrue(diagVariance < 0.05,
                "45-degree cliff contour variance was " + diagVariance + ", expected < 0.05");

        double angle25 = Math.toRadians(25.0);
        double cos25 = Math.cos(angle25);
        double sin25 = Math.sin(angle25);
        SnowLee.HeightLookup axisCliff = (x, z) -> x <= 0 ? (short) 84 : GROUND;
        runSmoothAndScan(axisCliff, TEST_MAP, TEST_STRIDES, cos25, sin25, slope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        double obliqueSum = 0.0;
        double obliqueSumSq = 0.0;
        int obliqueCount = 0;
        for (int step = -40; step <= 40; step++) {
            double zCoord = step * 0.25;
            double val = SnowLee.sampleBilinear(leeOut, TEST_MAP, 10.5, zCoord, cos25, sin25);
            obliqueSum += val;
            obliqueSumSq += val * val;
            obliqueCount++;
        }
        double obliqueMean = obliqueSum / obliqueCount;
        double obliqueVariance = obliqueSumSq / obliqueCount - obliqueMean * obliqueMean;
        helper.assertTrue(obliqueVariance < 0.05,
                "25-degree wind cliff contour variance was " + obliqueVariance + ", expected < 0.05");

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 120)
    public static void fullSizeScanReaches256AndDoesNotWrapOutsideWindow(GameTestHelper helper) {
        int[] strides = SnowLee.passStrides();
        int covered = 1;
        for (int stride : strides) {
            helper.assertTrue(stride <= covered, "stride " + stride + " exceeds covered range " + covered
                    + ", leaving a gap in the doubling scan");
            covered += stride;
        }
        helper.assertTrue(covered == SnowLee.REACH, "production strides cover " + covered + " instead of "
                + SnowLee.REACH);

        float[] smooth = new float[SnowLee.SMOOTH_SIZE * SnowLee.SMOOTH_SIZE];
        float[] smoothScratchA = new float[2 * SnowLee.SMOOTH_SIZE * SnowLee.SMOOTH_SIZE];
        float[] smoothScratchB = new float[2 * SnowLee.SMOOTH_SIZE * SnowLee.SMOOTH_SIZE];
        float[] leeOut = new float[SnowLee.MAP_SIZE * SnowLee.MAP_SIZE];
        float[] slopeOut = new float[SnowLee.MAP_SIZE * SnowLee.MAP_SIZE];
        float[] rawA = new float[SnowLee.MAP_SIZE * SnowLee.MAP_SIZE];
        float[] rawB = new float[SnowLee.MAP_SIZE * SnowLee.MAP_SIZE];
        float[] relA = new float[SnowLee.MAP_SIZE * SnowLee.MAP_SIZE];
        float[] relB = new float[SnowLee.MAP_SIZE * SnowLee.MAP_SIZE];
        double slope = 0.02;

        // Narrow 10-block wall 200 blocks upwind (within REACH = 256, below RELIEF_CAP_KNEE), huge mountain downwind:
        SnowLee.HeightLookup terrain = (x, z) -> {
            if (x == -200) {
                return (short) 74;
            }
            if (x >= 400) {
                return (short) 300;
            }
            if (x < -512) {
                return (short) 300;
            }
            return GROUND;
        };
        SnowLee.buildSmoothHeights(SnowLee.MAP_SIZE, terrain, -SnowLee.HALF_SIZE, -SnowLee.HALF_SIZE, smooth,
                smoothScratchA, smoothScratchB);
        SnowLee.scan(SnowLee.MAP_SIZE, strides, terrain, smooth, SnowLee.SMOOTH_SIZE, -SnowLee.HALF_SIZE,
                -SnowLee.HALF_SIZE, 0, 0, -SnowLee.HALF_SIZE, -SnowLee.HALF_SIZE, SnowLee.MAP_SIZE, 1.0, 0.0, slope,
                true, leeOut, slopeOut, rawA, rawB, relA, relB);

        float atAnchor = SnowLee.sampleBilinear(leeOut, SnowLee.MAP_SIZE, 0.5, 0.5, 1.0, 0.0);
        // Raw gives 74 - 4 = 70; thin 1-block wall raises S(-200) by ~0.25 blocks -> S + e_rel ~ 69.75 > GROUND (64):
        helper.assertTrue(atAnchor > 67.0F && atAnchor <= 70.1F,
                "200-block upwind 10-tall wall at anchor was " + atAnchor + " instead of about 69.75");

        // Upwind of the -200 wall (at x = -220), neither the out-of-window wall nor downwind mountain may wrap in:
        float upwindOfWall = SnowLee.sampleBilinear(leeOut, SnowLee.MAP_SIZE, -219.5, 0.5, 1.0, 0.0);
        helper.assertTrue(upwindOfWall <= GROUND, "upwind of wall leaked out-of-window or wrapped terrain: "
                + upwindOfWall);

        // Diagonal out-of-window terrain must not leak in:
        double diag = Math.sqrt(0.5);
        SnowLee.HeightLookup outsideOnly = (x, z) -> (x < -512 || x >= 512 || z < -512 || z >= 512)
                ? (short) 300 : GROUND;
        SnowLee.buildSmoothHeights(SnowLee.MAP_SIZE, outsideOnly, -SnowLee.HALF_SIZE, -SnowLee.HALF_SIZE, smooth,
                smoothScratchA, smoothScratchB);
        SnowLee.scan(SnowLee.MAP_SIZE, strides, outsideOnly, smooth, SnowLee.SMOOTH_SIZE, -SnowLee.HALF_SIZE,
                -SnowLee.HALF_SIZE, 0, 0, -SnowLee.HALF_SIZE, -SnowLee.HALF_SIZE, SnowLee.MAP_SIZE, diag, diag, slope,
                true, leeOut, slopeOut, rawA, rawB, relA, relB);
        float diagCenter = SnowLee.sampleBilinear(leeOut, SnowLee.MAP_SIZE, 0.5, 0.5, diag, diag);
        helper.assertTrue(diagCenter <= GROUND, "diagonal scan leaked out-of-window terrain: " + diagCenter);

        float outOfBounds = SnowLee.sampleBilinear(leeOut, SnowLee.MAP_SIZE, 600.0, 0.0, 1.0, 0.0);
        checkFloatNear(helper, "out-of-bounds lookup", outOfBounds, (float) SnowLee.NO_HEIGHT, 0.01F);

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 60)
    public static void leeShareOverhangVerticalVelocityAndRebuildTriggersBehaveAsDesigned(GameTestHelper helper) {
        // Flat ground and slab/snow layer above columnHeight - 1.0:
        checkNear(helper, "flat ground at ground", SnowLee.leeShare(64.0, 63.85, 64.0, 64.0, 3.0), 1.0);
        checkNear(helper, "slab on flat ground", SnowLee.leeShare(63.5, 63.85, 64.0, 64.0, 3.0), 1.0);
        checkNear(helper, "snow layer on flat ground", SnowLee.leeShare(63.125, 63.85, 64.0, 64.0, 3.0), 1.0);
        checkNear(helper, "flat ground with band 0", SnowLee.leeShare(64.0, 63.85, 64.0, 64.0, 0.0), 1.0);

        // Deep lee and shallow lee tip above ground with C1 open-sky below-band fade:
        checkNear(helper, "deep lee on floor", SnowLee.leeShare(64.0, 70.0, 64.0, 64.0, 3.0), 0.0);
        double tAtSurface = 1.25 / 4.25;
        double expectedAtSurface = tAtSurface * tAtSurface * (3.0 - 2.0 * tAtSurface);
        checkNear(helper, "deep lee at surface", SnowLee.leeShare(70.0, 70.0, 64.0, 64.0, 3.0), expectedAtSurface);
        double tMidAbove = 2.75 / 4.25;
        double expectedMidAbove = tMidAbove * tMidAbove * (3.0 - 2.0 * tMidAbove);
        checkNear(helper, "deep lee halfway above surface", SnowLee.leeShare(71.5, 70.0, 64.0, 64.0, 3.0),
                expectedMidAbove);
        checkNear(helper, "deep lee above band", SnowLee.leeShare(73.0, 70.0, 64.0, 64.0, 3.0), 1.0);
        double tShallow = (65.5 - 63.75) / 2.25;
        double expectedShallow = tShallow * tShallow * (3.0 - 2.0 * tShallow);
        checkNear(helper, "shallow lee halfway through tip band", SnowLee.leeShare(65.5, 65.0, 64.0, 64.0, 3.0),
                expectedShallow);
        checkNear(helper, "sharp band below surface", SnowLee.leeShare(69.99, 70.0, 64.0, 64.0, 0.0), 0.0);
        checkNear(helper, "sharp band at surface", SnowLee.leeShare(70.0, 70.0, 64.0, 64.0, 0.0), 1.0);

        // Ground-level leeShare continuity across leeDepth == 0 (no discontinuous splat cutoff):
        double prevGroundShare = 1.0;
        double maxGroundStep = 0.0;
        for (int step = 0; step <= 70; step++) {
            double sweepLee = 62.5 + step * 0.05;
            double groundShare = SnowLee.leeShare(63.01, sweepLee, 63.0, 63.0, 3.0);
            helper.assertTrue(groundShare <= prevGroundShare + 1.0e-9,
                    "ground leeShare increased from " + prevGroundShare + " to " + groundShare + " at lee=" + sweepLee);
            if (step > 0) {
                maxGroundStep = Math.max(maxGroundStep, prevGroundShare - groundShare);
            }
            prevGroundShare = groundShare;
        }
        helper.assertTrue(maxGroundStep < 0.08,
                "ground leeShare max 0.05-block step was " + maxGroundStep + ", expected < 0.08");
        double justInsideTip = SnowLee.leeShare(63.01, 63.01, 63.0, 63.0, 3.0);
        helper.assertTrue(justInsideTip > 0.99,
                "ground leeShare at leeDepth=0.01 was " + justInsideTip + ", expected > 0.99");

        // Overhang cases (worldY < columnHeight - 1.0):
        // Under a 2-block ravine/cliff lip in cross-wind lee (H = 85, h = 82, S = 74, worldY = 70): hidden!
        checkNear(helper, "under cliff lip in lee", SnowLee.leeShare(70.0, 82.0, 85.0, 74.0, 3.0), 0.0);
        // Under a cave-mouth overhang where even S > h (H = 85, h = 78, S = 80, worldY = 70): still hidden!
        checkNear(helper, "under cliff overhang with S > h", SnowLee.leeShare(70.0, 78.0, 85.0, 80.0, 3.0), 0.0);
        // Under a bridge over an open plain (H = 75, h = 63.8, S = 64, worldY = 68 > h): full snow!
        checkNear(helper, "under bridge over open plain", SnowLee.leeShare(68.0, 63.8, 75.0, 64.0, 3.0), 1.0);
        // Under a high arch above a lee surface (H = 80, h = 71, S = 64, worldY = 72.5, band = 3): fades cleanly!
        checkNear(helper, "under high arch above lee", SnowLee.leeShare(72.5, 71.0, 80.0, 64.0, 3.0), 0.5);

        // Unknown heights give 1.0:
        checkNear(helper, "unknown lee height", SnowLee.leeShare(65.0, SnowLee.NO_HEIGHT, 64.0, 64.0, 3.0), 1.0);
        checkNear(helper, "unknown column height", SnowLee.leeShare(65.0, 70.0, SnowLee.NO_HEIGHT, 64.0, 3.0), 1.0);

        // Per-flake lee weight distribution and salt independence:
        int flakes = 100000;
        double weightSum = 0.0;
        int identicalCount = 0;
        for (int flake = 0; flake < flakes; flake++) {
            double open = SnowLee.leeWeight(flake, 1.0);
            double hidden = SnowLee.leeWeight(flake, 0.0);
            if (open != 1.0 || hidden != 0.0) {
                helper.fail("flake " + flake + " has leeWeight " + open + " at 1 and " + hidden + " at 0");
                return;
            }
            double halfLee = SnowLee.leeWeight(flake, 0.5);
            weightSum += halfLee;
            if (Math.abs(halfLee - SnowFlakes.shelterWeight(flake, 0.5)) < 1.0e-9) {
                identicalCount++;
            }
        }
        double meanWeight = weightSum / flakes;
        helper.assertTrue(Math.abs(meanWeight - 0.5) < 0.01, "mean leeWeight at share 0.5 is " + meanWeight);
        helper.assertTrue(identicalCount < flakes * 0.6, "leeWeight coincided with shelterWeight on " + identicalCount
                + " of " + flakes + " flakes");

        // Terrain-following vertical velocity + lee sinking:
        double ownFall = 0.6;
        double windSpeed = 10.0;
        double leeFall = 2.1;
        // Flat ground, no lee: -ownFall:
        checkNear(helper, "flat ground vy",
                SnowLee.verticalVelocity(66.0, 63.8, 64.0, 64.0, 0.0, ownFall, windSpeed, leeFall), -ownFall);
        // Upwind 1:2 slope (+0.5) at S: -0.6 + 5.0 = +4.4:
        checkNear(helper, "upwind slope at S",
                SnowLee.verticalVelocity(64.0, 63.8, 64.0, 64.0, 0.5, ownFall, windSpeed, leeFall), 4.4);
        // Upwind 1:2 slope at S + 16 (half fade): -0.6 + 2.5 = +1.9:
        checkNear(helper, "upwind slope at S + 16",
                SnowLee.verticalVelocity(80.0, 63.8, 64.0, 64.0, 0.5, ownFall, windSpeed, leeFall), 1.9);
        // Upwind 1:2 slope at S + 32 (faded out): -0.6:
        checkNear(helper, "upwind slope at S + 32",
                SnowLee.verticalVelocity(96.0, 63.8, 64.0, 64.0, 0.5, ownFall, windSpeed, leeFall), -ownFall);
        // Downwind 1:2 slope (-0.5) at S: -0.6 - 5.0 = -5.6:
        checkNear(helper, "downwind slope at S",
                SnowLee.verticalVelocity(64.0, 63.8, 64.0, 64.0, -0.5, ownFall, windSpeed, leeFall), -5.6);
        // Lee sinking on flat ground matches old sinkingFallSpeed:
        checkNear(helper, "flat lee inside",
                SnowLee.verticalVelocity(66.0, 70.0, 64.0, 64.0, 0.0, ownFall, windSpeed, leeFall), -leeFall);
        checkNear(helper, "flat lee halfway above",
                SnowLee.verticalVelocity(73.0, 70.0, 64.0, 64.0, 0.0, ownFall, windSpeed, leeFall),
                -0.5 * (ownFall + leeFall));
        checkNear(helper, "flat lee above fade zone",
                SnowLee.verticalVelocity(76.0, 70.0, 64.0, 64.0, 0.0, ownFall, windSpeed, leeFall), -ownFall);
        // Lee sinking behind cliff with downwind slope (-0.4): sinks at -(2.1 + 4.0) = -6.1:
        checkNear(helper, "cliff lee with downwind slope",
                SnowLee.verticalVelocity(70.0, 75.0, 64.0, 68.0, -0.4, ownFall, windSpeed, leeFall), -6.1);
        // Calm wind disables both terrain-following and lee:
        helper.assertTrue(SnowLee.isCalm(0.0), "wind speed 0.0 was not calm");
        helper.assertTrue(Double.isInfinite(SnowLee.slope(0.6, 0.0, 0.15)), "calm wind slope was finite");
        checkNear(helper, "calm wind vy",
                SnowLee.verticalVelocity(64.0, 70.0, 64.0, 64.0, 0.5, ownFall, 0.0, 0.0), -ownFall);

        // Smooth and lee rebuild triggers:
        helper.assertFalse(SnowLee.needsSmoothRebuild(true, 0, 0, 5L, 0, 0, 5L),
                "identical smooth inputs triggered rebuild");
        helper.assertTrue(SnowLee.needsSmoothRebuild(false, 0, 0, 5L, 0, 0, 5L),
                "missing smooth map did not trigger rebuild");
        helper.assertTrue(SnowLee.needsSmoothRebuild(true, 16, 0, 5L, 0, 0, 5L),
                "window move did not trigger smooth rebuild");
        helper.assertTrue(SnowLee.needsSmoothRebuild(true, 0, 0, 6L, 0, 0, 5L),
                "heights edit did not trigger smooth rebuild");
        helper.assertFalse(SnowLee.needsRebuild(true, 0, 0, 5L, 1.0, 10.0, 0.6, 0.15, 0, 0, 5L, 1.0, 10.0, 0.6, 0.15),
                "identical lee inputs triggered rebuild");
        helper.assertFalse(SnowLee.needsRebuild(true, 0, 0, 5L, -Math.PI + 0.001, 10.0, 0.6, 0.15, 0, 0, 5L,
                Math.PI - 0.001, 10.0, 0.6, 0.15), "small turn across pi/-pi triggered rebuild");
        helper.assertTrue(SnowLee.needsRebuild(true, 0, 0, 5L, 1.0 + Math.toRadians(0.3), 10.0, 0.6, 0.15, 0, 0, 5L,
                1.0, 10.0, 0.6, 0.15), "0.3 deg turn did not trigger rebuild");
        helper.assertTrue(SnowLee.needsRebuild(true, 0, 0, 5L, 1.0, 10.25, 0.6, 0.15, 0, 0, 5L, 1.0, 10.0, 0.6, 0.15),
                "2.5% speed change did not trigger rebuild");
        helper.assertFalse(SnowLee.needsRebuild(true, 0, 0, 5L, 1.0, 10.0, 0.605, 0.15, 0, 0, 5L, 1.0, 10.0, 0.6, 0.15),
                "0.8% fall speed jitter triggered rebuild");
        helper.assertTrue(SnowLee.needsRebuild(true, 0, 0, 5L, 1.0, 10.0, 0.62, 0.15, 0, 0, 5L, 1.0, 10.0, 0.6, 0.15),
                "3.3% fall speed change did not trigger rebuild");

        // Calm snow keeps snowFallSpeed; blizzard blends toward snowBlizzardFallSpeed and snowWindShare:
        checkNear(helper, "calm snow keeps snowFallSpeed", SnowFlakes.fallSpeed(0.6, 1.8, 0.0), 0.6);
        checkNear(helper, "half-storm fall speed", SnowFlakes.fallSpeed(0.6, 1.8, 0.5), 1.2);
        checkNear(helper, "full blizzard fall speed", SnowFlakes.fallSpeed(0.6, 1.8, 1.0), 1.8);
        checkNear(helper, "blizzard flake wind speed", SnowFlakes.windSpeed(12.0, 0.5), 6.0);
        checkNear(helper, "calm flake wind speed", SnowFlakes.windSpeed(0.0, 0.5), 0.0);
        checkNear(helper, "blizzard lee slope at 1-in-3.3", SnowLee.slope(1.8, 6.0, 0.15), 0.45);

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 120)
    public static void flakeCountsInSubBoxesOverHillStayWithinBand(GameTestHelper helper) {
        // Build a 1D rounded hill (slope up to ~0.55) and simulate 16384 flakes for 300 frames (10 s = 2.5 crossings)
        // on a plain, on the upwind slope, on the crest, and on the downwind slope to confirm no compounding bunching
        // or top-of-box pileup occurs.
        SnowLee.HeightLookup hill = (x, z) -> {
            double dx = x;
            double rise = 50.0 * Math.exp(-(dx * dx) / (76.0 * 76.0));
            return (short) Math.round(GROUND + rise);
        };
        float[] smooth = new float[TEST_SMOOTH * TEST_SMOOTH];
        float[] smoothScratchA = new float[2 * TEST_SMOOTH * TEST_SMOOTH];
        float[] smoothScratchB = new float[2 * TEST_SMOOTH * TEST_SMOOTH];
        float[] leeOut = new float[TEST_MAP * TEST_MAP];
        float[] slopeOut = new float[TEST_MAP * TEST_MAP];
        float[] rawA = new float[TEST_MAP * TEST_MAP];
        float[] rawB = new float[TEST_MAP * TEST_MAP];
        float[] relA = new float[TEST_MAP * TEST_MAP];
        float[] relB = new float[TEST_MAP * TEST_MAP];
        double windSpeed = 10.0;
        double fallSpeed = 0.6;
        double leeFill = 0.15;
        double leeSlope = SnowLee.slope(fallSpeed, windSpeed, leeFill);
        double leeFall = SnowLee.leeFallSpeed(leeSlope, windSpeed);
        runSmoothAndScan(hill, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);

        // Plain check: flat ground keeps tight [0.80, 1.25] sub-box density after 300 frames:
        SnowLee.HeightLookup plain = (x, z) -> GROUND;
        float[] plainSmooth = new float[TEST_SMOOTH * TEST_SMOOTH];
        float[] plainLee = new float[TEST_MAP * TEST_MAP];
        float[] plainSlope = new float[TEST_MAP * TEST_MAP];
        runSmoothAndScan(plain, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, plainSmooth, smoothScratchA,
                smoothScratchB, plainLee, plainSlope, rawA, rawB, relA, relB);
        double[] plainBand = simulateHillSubBoxes(plain, plainSmooth, plainLee, plainSlope, 0.0, GROUND + 18.0,
                windSpeed, fallSpeed, leeFall);
        helper.assertTrue(plainBand[0] >= 0.80 && plainBand[1] <= 1.25,
                "plain sub-box density band was [" + plainBand[0] + ", " + plainBand[1] + "] instead of [0.80, 1.25]");

        // Hill checks: upwind slope (x = -54), crest (x = 0), downwind slope (x = +54):
        double[] cameraPositions = {-54.0, 0.0, 54.0};
        String[] labels = {"upwind slope", "crest", "downwind slope"};
        for (int index = 0; index < cameraPositions.length; index++) {
            double camX = cameraPositions[index];
            double camY = hill.heightAt((int) camX, 0) + 18.0;
            double[] band = simulateHillSubBoxes(hill, smooth, leeOut, slopeOut, camX, camY, windSpeed, fallSpeed,
                    leeFall);
            LOGGER.info("Hill sub-box flake density on {} (camX={}): min={}, max={}", labels[index], camX,
                    String.format(java.util.Locale.ROOT, "%.3f", band[0]),
                    String.format(java.util.Locale.ROOT, "%.3f", band[1]));
            helper.assertTrue(band[0] >= 0.45 && band[1] <= 2.10,
                    "hill " + labels[index] + " sub-box density band was [" + band[0] + ", " + band[1]
                            + "], outside [0.45, 2.10]");
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 120)
    public static void collidingFlakesApproachingSteepHillFaceKeepEyeLevelSnow(GameTestHelper helper) {
        // 45-degree hill face: plateau 99 for x < -35, 45-degree slope down to 64 over x in [-35, 0], flat plain 64
        // for x > 0, wind blowing off the hill (+X) at full blizzard flake speeds (W = 6.0, f = 1.8, fill = 0.15):
        SnowLee.HeightLookup hillFace = (x, z) -> {
            if (x < -35) {
                return (short) (GROUND + 35);
            }
            if (x <= 0) {
                return (short) (GROUND - x);
            }
            return GROUND;
        };
        float[] smooth = new float[TEST_SMOOTH * TEST_SMOOTH];
        float[] smoothScratchA = new float[2 * TEST_SMOOTH * TEST_SMOOTH];
        float[] smoothScratchB = new float[2 * TEST_SMOOTH * TEST_SMOOTH];
        float[] leeOut = new float[TEST_MAP * TEST_MAP];
        float[] slopeOut = new float[TEST_MAP * TEST_MAP];
        float[] rawA = new float[TEST_MAP * TEST_MAP];
        float[] rawB = new float[TEST_MAP * TEST_MAP];
        float[] relA = new float[TEST_MAP * TEST_MAP];
        float[] relB = new float[TEST_MAP * TEST_MAP];
        double windSpeed = SnowFlakes.windSpeed(12.0, 0.5);
        double fallSpeed = SnowFlakes.fallSpeed(0.6, 1.8, 1.0);
        double leeFill = 0.15;
        double leeBand = 3.0;
        double leeSlope = SnowLee.slope(fallSpeed, windSpeed, leeFill);
        double leeFall = SnowLee.leeFallSpeed(leeSlope, windSpeed);
        runSmoothAndScan(hillFace, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);

        // Baseline on flat plain:
        SnowLee.HeightLookup plain = (x, z) -> GROUND;
        float[] plainSmooth = new float[TEST_SMOOTH * TEST_SMOOTH];
        float[] plainLee = new float[TEST_MAP * TEST_MAP];
        float[] plainSlope = new float[TEST_MAP * TEST_MAP];
        runSmoothAndScan(plain, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, plainSmooth, smoothScratchA,
                smoothScratchB, plainLee, plainSlope, rawA, rawB, relA, relB);
        double plainVisible = simulateCollidingEyeLevelVisible(plain, plainSmooth, plainLee, plainSlope, 0.0,
                GROUND + 1.6, windSpeed, fallSpeed, leeFall, leeBand);
        helper.assertTrue(plainVisible > 0.0, "plain baseline had zero visible eye-level flakes");

        double[] approachDistances = {30.0, 20.0, 14.0, 10.0, 6.0, 4.0};
        for (double dist : approachDistances) {
            double visible = simulateCollidingEyeLevelVisible(hillFace, smooth, leeOut, slopeOut, dist, GROUND + 1.6,
                    windSpeed, fallSpeed, leeFall, leeBand);
            double share = visible / plainVisible;
            LOGGER.info("45-deg hill face approach at x={}: eye-level visible snow share={}", dist,
                    String.format(java.util.Locale.ROOT, "%.3f", share));
            helper.assertTrue(share >= 0.60, "45-deg hill face approach at x=" + dist + " dropped eye-level snow "
                    + "share to " + share + ", below 0.60");
        }

        // At the steeper blizzard slope c = 0.45, walls, houses and 20-block cliffs still cast clean lees:
        SnowLee.HeightLookup wall = (x, z) -> (x == -20 && z >= -3 && z <= 3) ? (short) 68 : GROUND;
        runSmoothAndScan(wall, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        float wallLee = SnowLee.sampleBilinear(leeOut, TEST_MAP, -15.5, 0.5, 1.0, 0.0);
        helper.assertTrue(wallLee > GROUND + 1.5F, "wall lee 4 blocks behind at c=0.45 was " + wallLee);

        SnowLee.HeightLookup house = (x, z) -> (x >= -24 && x <= -17 && z >= -4 && z <= 3) ? (short) 69 : GROUND;
        runSmoothAndScan(house, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        float houseLee = SnowLee.sampleBilinear(leeOut, TEST_MAP, -12.5, 0.5, 1.0, 0.0);
        helper.assertTrue(houseLee > GROUND + 2.0F, "house lee 4 blocks behind at c=0.45 was " + houseLee);

        SnowLee.HeightLookup cliff = (x, z) -> x <= -20 ? (short) 84 : GROUND;
        runSmoothAndScan(cliff, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        float cliffLee = SnowLee.sampleBilinear(leeOut, TEST_MAP, -9.5, 0.5, 1.0, 0.0);
        helper.assertTrue(cliffLee > GROUND + 10.0F, "20-block cliff lee 10 blocks behind at c=0.45 was " + cliffLee);

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 120)
    public static void flakesInCrossWindRavineReachFloorAndOutsideMovesAsBefore(GameTestHelper helper) {
        short floor = 40;
        short rim = 65;
        double windSpeed = SnowFlakes.windSpeed(12.0, 0.5);
        double fallSpeed = SnowFlakes.fallSpeed(0.6, 1.8, 1.0);
        double leeFill = 0.15;
        double leeBand = 3.0;
        double defaultBrakeLength = SkySetting.SNOW_CAVITY_BRAKE_LENGTH.defaultValue();
        double leeSlope = SnowLee.slope(fallSpeed, windSpeed, leeFill);
        double leeFall = SnowLee.leeFallSpeed(leeSlope, windSpeed);
        // Flakes that the downdraft pulls down faster fill the air below the ceiling more thinly, in the ratio of the
        // fall speeds:
        double downdraftSpeed = -SnowLee.cavityDowndraftVelocity(windSpeed, SnowLee.CAVITY_WIND_FLOOR,
                SkySetting.SNOW_CAVITY_DOWNDRAFT.defaultValue());
        double minimumDensity = 0.35 * fallSpeed / (fallSpeed + downdraftSpeed);

        // Smoothstep cavity braking profile properties (C1-smooth at brakeHeight and brakeHeight - brakeLength):
        checkNear(helper, "brakeOpenFactorAt at ceiling", SnowLee.brakeOpenFactorAt(65.0, 65.0, defaultBrakeLength),
                1.0);
        checkNear(helper, "brakeOpenFactorAt at midpoint",
                SnowLee.brakeOpenFactorAt(65.0 - 0.5 * defaultBrakeLength, 65.0, defaultBrakeLength), 0.5);
        checkNear(helper, "brakeOpenFactorAt at ramp bottom",
                SnowLee.brakeOpenFactorAt(65.0 - defaultBrakeLength, 65.0, defaultBrakeLength), 0.0);
        checkNear(helper, "brakeOpenFactorAt deep inside cavity",
                SnowLee.brakeOpenFactorAt(50.0, 65.0, defaultBrakeLength), 0.0);
        checkNear(helper, "brakeWindScaleAt at midpoint",
                SnowLee.brakeWindScaleAt(65.0 - 0.5 * defaultBrakeLength, 65.0, defaultBrakeLength),
                0.5 * (1.0 + SnowLee.CAVITY_WIND_FLOOR));
        double justBelowLip = SnowLee.brakeOpenFactorAt(65.0 - 0.01 * defaultBrakeLength, 65.0, defaultBrakeLength);
        helper.assertTrue(1.0 - justBelowLip < 0.001, "smoothstep braking should have near-zero drop just below lip, "
                + "got drop " + (1.0 - justBelowLip));
        checkNear(helper, "brakeOpenFactorAt zero length at ceiling", SnowLee.brakeOpenFactorAt(65.0, 65.0, 0.0), 1.0);
        checkNear(helper, "brakeOpenFactorAt zero length below ceiling", SnowLee.brakeOpenFactorAt(64.9, 65.0, 0.0),
                0.0);
        // Zero-length and moving-camera sign-split re-entry stay finite and populate both inflow faces across the ramp:
        double[] splitEntry = new double[3];
        int negFaceEntries = 0;
        int posFaceEntries = 0;
        for (int flake = 0; flake < 256; flake++) {
            SnowLee.reenterBoxOffset(flake, 3, 0.2, 0.0, -0.06, -0.06, 0.0, 0.0, 60.0, 65.0, 0.0, 40.0, splitEntry);
            for (int axis = 0; axis < 3; axis++) {
                helper.assertTrue(Double.isFinite(splitEntry[axis]) && Math.abs(splitEntry[axis]) <= 20.0 + 1.0e-6,
                        "zero brakeLength reenterBoxOffset axis " + axis + " out of box: " + splitEntry[axis]);
            }
            SnowLee.reenterBoxOffset(flake, 5, 0.2, 0.1, -0.06, -0.06, 0.0, 0.0, 60.0, 65.0, defaultBrakeLength, 40.0,
                    splitEntry);
            for (int axis = 0; axis < 3; axis++) {
                helper.assertTrue(Double.isFinite(splitEntry[axis]) && Math.abs(splitEntry[axis]) <= 20.0 + 1.0e-6,
                        "sign-split reenterBoxOffset axis " + axis + " out of box: " + splitEntry[axis]);
            }
            if (splitEntry[0] < -19.5) {
                negFaceEntries++;
            } else if (splitEntry[0] > 19.5) {
                posFaceEntries++;
            }
        }
        helper.assertTrue(negFaceEntries > 0 && posFaceEntries > 0, "moving-camera sign-split re-entry should enter "
                + "both -x and +x faces, got neg=" + negFaceEntries + ", pos=" + posFaceEntries);

        float[] smooth = new float[TEST_SMOOTH * TEST_SMOOTH];
        float[] smoothScratchA = new float[2 * TEST_SMOOTH * TEST_SMOOTH];
        float[] smoothScratchB = new float[2 * TEST_SMOOTH * TEST_SMOOTH];
        float[] leeOut = new float[TEST_MAP * TEST_MAP];
        float[] slopeOut = new float[TEST_MAP * TEST_MAP];
        float[] rawA = new float[TEST_MAP * TEST_MAP];
        float[] rawB = new float[TEST_MAP * TEST_MAP];
        float[] relA = new float[TEST_MAP * TEST_MAP];
        float[] relB = new float[TEST_MAP * TEST_MAP];
        float[] cavSurf = new float[TEST_MAP * TEST_MAP];
        float[] cavRim = new float[TEST_MAP * TEST_MAP];

        // 1. 10-block wide, 25-deep cross-wind ravine (air x in [-5, +4], floor 40, rim 65) at floor, mid and upper
        // ledge camera heights (camY = 42, 50, 58, 62):
        SnowLee.HeightLookup ravine10 = (x, z) -> (x <= -6 || x >= 5) ? rim : floor;
        runSmoothAndScan(ravine10, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        FogCavity.scan(TEST_MAP, FogCavity.cardinalStrides(), FogCavity.diagonalStrides(), ravine10, -TEST_HALF,
                -TEST_HALF, -TEST_HALF, -TEST_HALF, TEST_MAP, FogCavity.ENCLOSURE_SLOPE, true, cavSurf, cavRim);
        double[] camHeights = {42.0, 50.0, 58.0, 62.0};
        double[] ravine10Cam58Default = null;
        for (double camY : camHeights) {
            double[] stats = simulateRavineSnow(ravine10, smooth, leeOut, slopeOut, cavSurf, cavRim, -5, 4, floor,
                    0.0, camY, windSpeed, fallSpeed, leeFall, leeBand, defaultBrakeLength);
            if (camY == 58.0) {
                ravine10Cam58Default = stats;
            }
            String hitLabel = floor >= camY - 19.5 ? "visibleFloorHits"
                    : "visibleShaftCrossings(y=" + String.format(java.util.Locale.ROOT, "%.1f", camY - 19.0) + ")";
            LOGGER.info("10-wide 25-deep cross-wind ravine (camY={}, L={}): {}={} [thirds {}, {}, {}], "
                            + "sparseStrip={}m, halfStrip={}m, meanFloorWeight={}, densityRatio={}",
                    camY, defaultBrakeLength, hitLabel, String.format(java.util.Locale.ROOT, "%.0f", stats[0]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[3]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[4]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[5]),
                    String.format(java.util.Locale.ROOT, "%.2f", stats[6]),
                    String.format(java.util.Locale.ROOT, "%.2f", stats[7]),
                    String.format(java.util.Locale.ROOT, "%.3f", stats[1]),
                    String.format(java.util.Locale.ROOT, "%.3f", stats[2]));
            helper.assertTrue(stats[0] >= 250.0, "10-wide ravine at camY=" + camY + " had only " + stats[0]
                    + " " + hitLabel + ", expected >= 250");
            assertFloorThirds(helper, "10-wide 25-deep ravine (camY=" + camY + ")", stats,
                    camY == 42.0 ? 40.0 : 0.0, 100.0, 100.0);
            helper.assertTrue(stats[7] <= 5.0, "10-wide ravine at camY=" + camY + " had half-density strip width "
                    + stats[7] + "m, expected <= 5.0m");
            helper.assertTrue(stats[1] >= 0.90, "10-wide ravine at camY=" + camY + " had mean floor leeWeight "
                    + stats[1] + ", expected >= 0.90");
            helper.assertTrue(stats[2] >= minimumDensity && stats[2] <= 2.20, "10-wide ravine at camY=" + camY
                    + " had air density ratio " + stats[2] + ", outside [" + minimumDensity + ", 2.20]");
        }
        double[] ravine10L1 = simulateRavineSnow(ravine10, smooth, leeOut, slopeOut, cavSurf, cavRim, -5, 4, floor,
                0.0, 58.0, windSpeed, fallSpeed, leeFall, leeBand, 1.0);
        double[] ravine10L3 = simulateRavineSnow(ravine10, smooth, leeOut, slopeOut, cavSurf, cavRim, -5, 4, floor,
                0.0, 58.0, windSpeed, fallSpeed, leeFall, leeBand, 3.0);
        logAndCheckBrakeLengthSweep(helper, "10-wide 25-deep ravine (camY=58.0)", ravine10L1, ravine10Cam58Default,
                ravine10L3, 250.0, 200.0, 40.0, 100.0, 60.0, 100.0);
        logDowndraftSweep("10-wide 25-deep ravine (camY=58.0)", ravine10, smooth, leeOut, slopeOut, cavSurf, cavRim,
                -5, 4, floor, 58.0, windSpeed, fallSpeed, leeFall, leeBand, defaultBrakeLength);

        // 2. 20-block wide, 25-deep cross-wind ravine (air x in [-10, +9], floor 40, rim 65) at camY = 42, 50, 58, 62:
        SnowLee.HeightLookup ravine20 = (x, z) -> (x <= -11 || x >= 10) ? rim : floor;
        runSmoothAndScan(ravine20, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        FogCavity.scan(TEST_MAP, FogCavity.cardinalStrides(), FogCavity.diagonalStrides(), ravine20, -TEST_HALF,
                -TEST_HALF, -TEST_HALF, -TEST_HALF, TEST_MAP, FogCavity.ENCLOSURE_SLOPE, true, cavSurf, cavRim);
        double[] ravine20Cam58Default = null;
        for (double camY : camHeights) {
            double[] stats = simulateRavineSnow(ravine20, smooth, leeOut, slopeOut, cavSurf, cavRim, -10, 9, floor,
                    0.0, camY, windSpeed, fallSpeed, leeFall, leeBand, defaultBrakeLength);
            if (camY == 58.0) {
                ravine20Cam58Default = stats;
            }
            String hitLabel = floor >= camY - 19.5 ? "visibleFloorHits"
                    : "visibleShaftCrossings(y=" + String.format(java.util.Locale.ROOT, "%.1f", camY - 19.0) + ")";
            LOGGER.info("20-wide 25-deep cross-wind ravine (camY={}, L={}): {}={} [thirds {}, {}, {}], "
                            + "sparseStrip={}m, halfStrip={}m, meanFloorWeight={}, densityRatio={}",
                    camY, defaultBrakeLength, hitLabel, String.format(java.util.Locale.ROOT, "%.0f", stats[0]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[3]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[4]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[5]),
                    String.format(java.util.Locale.ROOT, "%.2f", stats[6]),
                    String.format(java.util.Locale.ROOT, "%.2f", stats[7]),
                    String.format(java.util.Locale.ROOT, "%.3f", stats[1]),
                    String.format(java.util.Locale.ROOT, "%.3f", stats[2]));
            helper.assertTrue(stats[0] >= 500.0, "20-wide ravine at camY=" + camY + " had only " + stats[0]
                    + " " + hitLabel + ", expected >= 500");
            assertFloorThirds(helper, "20-wide 25-deep ravine (camY=" + camY + ")", stats, 80.0, 200.0, 200.0);
            helper.assertTrue(stats[7] <= 5.0, "20-wide ravine at camY=" + camY + " had half-density strip width "
                    + stats[7] + "m, expected <= 5.0m");
            helper.assertTrue(stats[1] >= 0.90, "20-wide ravine at camY=" + camY + " had mean floor leeWeight "
                    + stats[1] + ", expected >= 0.90");
            helper.assertTrue(stats[2] >= minimumDensity && stats[2] <= 2.20, "20-wide ravine at camY=" + camY
                    + " had air density ratio " + stats[2] + ", outside [" + minimumDensity + ", 2.20]");
        }
        double[] ravine20L1 = simulateRavineSnow(ravine20, smooth, leeOut, slopeOut, cavSurf, cavRim, -10, 9, floor,
                0.0, 58.0, windSpeed, fallSpeed, leeFall, leeBand, 1.0);
        double[] ravine20L3 = simulateRavineSnow(ravine20, smooth, leeOut, slopeOut, cavSurf, cavRim, -10, 9, floor,
                0.0, 58.0, windSpeed, fallSpeed, leeFall, leeBand, 3.0);
        logAndCheckBrakeLengthSweep(helper, "20-wide 25-deep ravine (camY=58.0)", ravine20L1, ravine20Cam58Default,
                ravine20L3, 500.0, 500.0, 150.0, 200.0, 200.0, 200.0);
        helper.assertTrue(ravine20L3[3] >= 30.0, "20-wide ravine at L=3.0 had only " + ravine20L3[3]
                + " visible floor hits in the upwind third, expected >= 30");

        // 3. 12-deep, 10-wide cross-wind ravine (floor 53, rim 65) with camera on its floor (camY = 54.6):
        short shallowFloor = 53;
        SnowLee.HeightLookup ravine12 = (x, z) -> (x <= -6 || x >= 5) ? rim : shallowFloor;
        runSmoothAndScan(ravine12, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        FogCavity.scan(TEST_MAP, FogCavity.cardinalStrides(), FogCavity.diagonalStrides(), ravine12, -TEST_HALF,
                -TEST_HALF, -TEST_HALF, -TEST_HALF, TEST_MAP, FogCavity.ENCLOSURE_SLOPE, true, cavSurf, cavRim);
        double[] shallowStats = simulateRavineSnow(ravine12, smooth, leeOut, slopeOut, cavSurf, cavRim, -5, 4,
                shallowFloor, 0.0, shallowFloor + 1.6, windSpeed, fallSpeed, leeFall, leeBand, defaultBrakeLength);
        LOGGER.info("10-wide 12-deep cross-wind ravine (camY={}, L={}): visibleFloorHits={} [thirds {}, {}, {}], "
                        + "sparseStrip={}m, halfStrip={}m, meanFloorWeight={}, densityRatio={}",
                shallowFloor + 1.6, defaultBrakeLength, String.format(java.util.Locale.ROOT, "%.0f", shallowStats[0]),
                String.format(java.util.Locale.ROOT, "%.0f", shallowStats[3]),
                String.format(java.util.Locale.ROOT, "%.0f", shallowStats[4]),
                String.format(java.util.Locale.ROOT, "%.0f", shallowStats[5]),
                String.format(java.util.Locale.ROOT, "%.2f", shallowStats[6]),
                String.format(java.util.Locale.ROOT, "%.2f", shallowStats[7]),
                String.format(java.util.Locale.ROOT, "%.3f", shallowStats[1]),
                String.format(java.util.Locale.ROOT, "%.3f", shallowStats[2]));
        helper.assertTrue(shallowStats[0] >= 250.0, "12-deep ravine had only " + shallowStats[0]
                + " visible floor hits, expected >= 250");
        assertFloorThirds(helper, "10-wide 12-deep ravine", shallowStats, 0.0, 100.0, 100.0);
        helper.assertTrue(shallowStats[7] <= 4.5, "12-deep ravine had half-density strip width " + shallowStats[7]
                + "m, expected <= 4.5m");
        helper.assertTrue(shallowStats[1] >= 0.90, "12-deep ravine had mean floor leeWeight " + shallowStats[1]
                + ", expected >= 0.90");
        helper.assertTrue(shallowStats[2] >= minimumDensity && shallowStats[2] <= 2.20,
                "12-deep ravine had air density ratio " + shallowStats[2] + ", outside [" + minimumDensity + ", 2.20]");
        double[] shallowL1 = simulateRavineSnow(ravine12, smooth, leeOut, slopeOut, cavSurf, cavRim, -5, 4,
                shallowFloor, 0.0, shallowFloor + 1.6, windSpeed, fallSpeed, leeFall, leeBand, 1.0);
        double[] shallowL3 = simulateRavineSnow(ravine12, smooth, leeOut, slopeOut, cavSurf, cavRim, -5, 4,
                shallowFloor, 0.0, shallowFloor + 1.6, windSpeed, fallSpeed, leeFall, leeBand, 3.0);
        logAndCheckBrakeLengthSweep(helper, "10-wide 12-deep ravine (camY=54.6)", shallowL1, shallowStats, shallowL3,
                250.0, 220.0, 40.0, 100.0, 80.0, 100.0);

        // 4. 8-wide village street between 6-tall houses (street air x in [-4, +3], floor 64, houses roof 70 at
        // x in [-12, -5] and [4, 11]), camera at eye level (camY = 65.6):
        short streetFloor = GROUND;
        short houseRoof = (short) (GROUND + 6);
        SnowLee.HeightLookup villageStreet = (x, z) -> ((x >= -12 && x <= -5) || (x >= 4 && x <= 11))
                ? houseRoof : streetFloor;
        runSmoothAndScan(villageStreet, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        FogCavity.scan(TEST_MAP, FogCavity.cardinalStrides(), FogCavity.diagonalStrides(), villageStreet, -TEST_HALF,
                -TEST_HALF, -TEST_HALF, -TEST_HALF, TEST_MAP, FogCavity.ENCLOSURE_SLOPE, true, cavSurf, cavRim);
        double[] streetStats = simulateRavineSnow(villageStreet, smooth, leeOut, slopeOut, cavSurf, cavRim, -4, 3,
                streetFloor, 0.0, streetFloor + 1.6, windSpeed, fallSpeed, leeFall, leeBand, defaultBrakeLength);
        LOGGER.info("8-wide street between 6-tall houses (camY={}, L={}): visibleFloorHits={} [thirds {}, {}, {}], "
                        + "sparseStrip={}m, halfStrip={}m, meanFloorWeight={}, densityRatio={}",
                streetFloor + 1.6, defaultBrakeLength, String.format(java.util.Locale.ROOT, "%.0f", streetStats[0]),
                String.format(java.util.Locale.ROOT, "%.0f", streetStats[3]),
                String.format(java.util.Locale.ROOT, "%.0f", streetStats[4]),
                String.format(java.util.Locale.ROOT, "%.0f", streetStats[5]),
                String.format(java.util.Locale.ROOT, "%.2f", streetStats[6]),
                String.format(java.util.Locale.ROOT, "%.2f", streetStats[7]),
                String.format(java.util.Locale.ROOT, "%.3f", streetStats[1]),
                String.format(java.util.Locale.ROOT, "%.3f", streetStats[2]));
        helper.assertTrue(streetStats[0] >= 200.0, "8-wide street had only " + streetStats[0]
                + " visible floor hits, expected >= 200");
        assertFloorThirds(helper, "8-wide village street", streetStats, 0.0, 80.0, 80.0);
        helper.assertTrue(streetStats[7] <= 4.0, "8-wide street had half-density strip width " + streetStats[7]
                + "m, expected <= 4.0m");
        helper.assertTrue(streetStats[1] >= 0.90, "8-wide street had mean floor leeWeight " + streetStats[1]
                + ", expected >= 0.90");
        helper.assertTrue(streetStats[2] >= minimumDensity && streetStats[2] <= 2.20,
                "8-wide street had air density ratio " + streetStats[2] + ", outside [" + minimumDensity + ", 2.20]");
        double[] streetL1 = simulateRavineSnow(villageStreet, smooth, leeOut, slopeOut, cavSurf, cavRim, -4, 3,
                streetFloor, 0.0, streetFloor + 1.6, windSpeed, fallSpeed, leeFall, leeBand, 1.0);
        double[] streetL3 = simulateRavineSnow(villageStreet, smooth, leeOut, slopeOut, cavSurf, cavRim, -4, 3,
                streetFloor, 0.0, streetFloor + 1.6, windSpeed, fallSpeed, leeFall, leeBand, 3.0);
        logAndCheckBrakeLengthSweep(helper, "8-wide street (camY=65.6)", streetL1, streetStats, streetL3,
                200.0, 140.0, 25.0, 80.0, 30.0, 80.0);
        logDowndraftSweep("8-wide street (camY=65.6)", villageStreet, smooth, leeOut, slopeOut, cavSurf, cavRim, -4, 3,
                streetFloor, streetFloor + 1.6, windSpeed, fallSpeed, leeFall, leeBand, defaultBrakeLength);

        // 5. Overhang lip stays dry even with a deep cavity map value overhead:
        double overhangOpen = SnowLee.cavityOpenFactor(50.0, 61.4, 65.0, 60.0, defaultBrakeLength);
        double overhangShare = SnowLee.leeShare(50.0, 62.0, 60.0, 58.0, overhangOpen, leeBand);
        checkNear(helper, "overhang inside cavity stays dry", overhangShare, 0.0);

        // 6. Outside any cavity (plain, wall, house, single cliff), flakes move, re-enter and fade identically to before:
        SnowLee.HeightLookup[] nonCavities = {
                (x, z) -> GROUND,
                (x, z) -> (x == -20 && z >= -3 && z <= 3) ? (short) 68 : GROUND,
                (x, z) -> (x >= -24 && x <= -17 && z >= -4 && z <= 3) ? (short) 69 : GROUND,
                (x, z) -> x <= -20 ? (short) 84 : GROUND
        };
        String[] nonCavityLabels = {"plain", "wall", "house", "single cliff"};
        for (int shapeIndex = 0; shapeIndex < nonCavities.length; shapeIndex++) {
            SnowLee.HeightLookup lookup = nonCavities[shapeIndex];
            FogCavity.scan(TEST_MAP, FogCavity.cardinalStrides(), FogCavity.diagonalStrides(), lookup, -TEST_HALF,
                    -TEST_HALF, -TEST_HALF, -TEST_HALF, TEST_MAP, FogCavity.ENCLOSURE_SLOPE, true, cavSurf, cavRim);
            for (int x = -15; x <= 15; x++) {
                int idx = TEST_HALF * TEST_MAP + (x + TEST_HALF);
                short colH = lookup.heightAt(x, 0);
                double brakeH = SnowLee.cavityBrakeHeight(cavSurf[idx], cavRim[idx], colH);
                double open = SnowLee.cavityOpenFactor(colH + 1.5, cavSurf[idx], cavRim[idx], colH,
                        defaultBrakeLength);
                double scale = SnowLee.cavityWindScale(open);
                helper.assertTrue(brakeH <= SnowLee.NO_HEIGHT_THRESHOLD,
                        nonCavityLabels[shapeIndex] + " got brakeHeight " + brakeH + " at x=" + x);
                checkNear(helper, nonCavityLabels[shapeIndex] + " brakeWindScaleAt at x=" + x,
                        SnowLee.brakeWindScaleAt(colH + 1.5, brakeH, defaultBrakeLength), 1.0);
                checkNear(helper, nonCavityLabels[shapeIndex] + " cavityOpenFactor at x=" + x, open, 1.0);
                checkNear(helper, nonCavityLabels[shapeIndex] + " cavityWindScale at x=" + x, scale, 1.0);
                checkNear(helper, nonCavityLabels[shapeIndex] + " cavitySinkVelocity at x=" + x,
                        SnowLee.cavitySinkVelocity(brakeH, colH - 10.0, windSpeed, scale), 0.0);
                checkNear(helper, nonCavityLabels[shapeIndex] + " cavityDowndraftVelocity at x=" + x,
                        SnowLee.cavityDowndraftVelocity(windSpeed, scale,
                                SkySetting.SNOW_CAVITY_DOWNDRAFT.defaultValue()), 0.0);
                checkNear(helper, nonCavityLabels[shapeIndex] + " cavityCircleRadius at x=" + x,
                        SnowLee.cavityCircleRadius(SkySetting.SNOW_FLUTTER.defaultValue(),
                                SkySetting.SNOW_CAVITY_SWIRL.defaultValue(), open, 1.2),
                        SkySetting.SNOW_FLUTTER.defaultValue() * 1.2);
                double withCav = SnowLee.leeShare(colH + 1.5, colH + 5.0, colH, colH, open, leeBand);
                double withoutCav = SnowLee.leeShare(colH + 1.5, colH + 5.0, colH, colH, leeBand);
                checkNear(helper, nonCavityLabels[shapeIndex] + " leeShare unchanged at x=" + x, withCav, withoutCav);
            }
        }
        // Verify profiled reenterBoxOffset matches plain open-ground reenterBoxOffset bit-for-bit when no cavity
        // intersects the box (both brakeHeight == NO_HEIGHT and brakeHeight <= cameraWorldY - halfSide):
        double[] plainEntry = new double[3];
        double[] profiledEntry = new double[3];
        for (int flake = 0; flake < 256; flake++) {
            double wx = 0.2;
            double cx = 0.05;
            double wz = -0.12;
            double cz = 0.03;
            SnowLee.reenterBoxOffset(flake, 7, wx - cx, -0.06, -0.06, wz - cz, 40.0, plainEntry);
            SnowLee.reenterBoxOffset(flake, 7, wx, cx, -0.06, -0.06, wz, cz, 65.6, SnowLee.NO_HEIGHT,
                    defaultBrakeLength, 40.0, profiledEntry);
            for (int axis = 0; axis < 3; axis++) {
                checkNear(helper, "open-ground reenterBoxOffset axis " + axis + " flake " + flake,
                        profiledEntry[axis], plainEntry[axis]);
            }
            SnowLee.reenterBoxOffset(flake, 7, wx, cx, -0.06, -0.06, wz, cz, 65.6, 40.0, defaultBrakeLength, 40.0,
                    profiledEntry);
            for (int axis = 0; axis < 3; axis++) {
                checkNear(helper, "below-box cavity reenterBoxOffset axis " + axis + " flake " + flake,
                        profiledEntry[axis], plainEntry[axis]);
            }
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 120)
    public static void ravineCeilingStaysAtTheLipAndSteppedRimsKeepFlakesSpread(GameTestHelper helper) {
        short floor = 40;
        short rim = 65;
        short higherGround = 70;
        double windSpeed = SnowFlakes.windSpeed(12.0, 0.5);
        double fallSpeed = SnowFlakes.fallSpeed(0.6, 1.8, 1.0);
        double leeBand = 3.0;
        double brakeLength = SkySetting.SNOW_CAVITY_BRAKE_LENGTH.defaultValue();
        double leeSlope = SnowLee.slope(fallSpeed, windSpeed, 0.15);
        double leeFall = SnowLee.leeFallSpeed(leeSlope, windSpeed);
        float[] smooth = new float[TEST_SMOOTH * TEST_SMOOTH];
        float[] smoothScratchA = new float[2 * TEST_SMOOTH * TEST_SMOOTH];
        float[] smoothScratchB = new float[2 * TEST_SMOOTH * TEST_SMOOTH];
        float[] leeOut = new float[TEST_MAP * TEST_MAP];
        float[] slopeOut = new float[TEST_MAP * TEST_MAP];
        float[] rawA = new float[TEST_MAP * TEST_MAP];
        float[] rawB = new float[TEST_MAP * TEST_MAP];
        float[] relA = new float[TEST_MAP * TEST_MAP];
        float[] relB = new float[TEST_MAP * TEST_MAP];
        float[] cavSurf = new float[TEST_MAP * TEST_MAP];
        float[] cavLip = new float[TEST_MAP * TEST_MAP];

        // Braked flakes sink only where the ceiling rises along the wind, by the clamped slope, and swirl when braked:
        checkNear(helper, "sink under a rising ceiling", SnowLee.cavitySinkVelocity(65.0, 64.0, 6.0, 0.01),
                -6.0 * 0.5 * 0.99);
        checkNear(helper, "sink under a steep rise", SnowLee.cavitySinkVelocity(65.0, 40.0, 6.0, 0.01),
                -6.0 * SnowLee.CAVITY_SLOPE_LIMIT * 0.99);
        checkNear(helper, "no sink under a falling ceiling", SnowLee.cavitySinkVelocity(65.0, 70.0, 6.0, 0.01), 0.0);
        checkNear(helper, "no sink above the ceiling", SnowLee.cavitySinkVelocity(65.0, 60.0, 6.0, 1.0), 0.0);
        checkNear(helper, "swirl radius when fully braked", SnowLee.cavityCircleRadius(0.15, 1.5, 0.0, 1.2),
                1.65 * 1.2);
        checkNear(helper, "downdraft when fully braked", SnowLee.cavityDowndraftVelocity(6.0, 0.01, 0.5),
                -6.0 * 0.5 * 0.99);
        checkNear(helper, "no downdraft above the ceiling", SnowLee.cavityDowndraftVelocity(6.0, 1.0, 0.5), 0.0);
        checkNear(helper, "no downdraft at share 0", SnowLee.cavityDowndraftVelocity(6.0, 0.01, 0.0), 0.0);

        // 1. A 10-wide ravine with ground 5 blocks higher 12 blocks behind each lip brakes only below the lip:
        SnowLee.HeightLookup terraced = (x, z) -> (x <= -18 || x >= 17) ? higherGround
                : ((x <= -6 || x >= 5) ? rim : floor);
        FogCavity.scan(TEST_MAP, FogCavity.cardinalStrides(), FogCavity.diagonalStrides(), terraced, -TEST_HALF,
                -TEST_HALF, -TEST_HALF, -TEST_HALF, TEST_MAP, FogCavity.ENCLOSURE_SLOPE, true, cavSurf, cavLip);
        for (int z = -8; z <= 8; z += 4) {
            for (int x = -24; x <= 24; x++) {
                int idx = (z + TEST_HALF) * TEST_MAP + (x + TEST_HALF);
                short column = terraced.heightAt(x, z);
                double brakeHeight = SnowLee.cavityBrakeHeight(cavSurf[idx], cavLip[idx], column);
                if (column == floor) {
                    helper.assertTrue(Math.abs(brakeHeight - rim) < 1.0e-3, "terraced ravine brakes below "
                            + brakeHeight + " instead of its lip " + rim + " at x=" + x + ", z=" + z);
                } else {
                    helper.assertTrue(!(brakeHeight > SnowLee.NO_HEIGHT_THRESHOLD), "terraced ravine brakes over "
                            + "its ground at x=" + x + ", z=" + z + " below " + brakeHeight);
                }
            }
        }

        // 2. A ravine with uneven rims and stepped walls keeps every column's air below twice the mean density.
        // Its ceiling rises from the upwind step to the rims:
        SnowLee.HeightLookup stepped = (x, z) -> {
            if (x <= -10) {
                return (short) (61 + Math.floorMod(z * 7, 5));
            }
            if (x <= -6) {
                return (short) 58;
            }
            if (x <= 4) {
                return floor;
            }
            if (x <= 7) {
                return (short) 55;
            }
            if (x <= 9) {
                return (short) 60;
            }
            return (short) (66 - Math.floorMod(z * 3, 4));
        };
        runSmoothAndScan(stepped, TEST_MAP, TEST_STRIDES, 1.0, 0.0, leeSlope, true, smooth, smoothScratchA,
                smoothScratchB, leeOut, slopeOut, rawA, rawB, relA, relB);
        FogCavity.scan(TEST_MAP, FogCavity.cardinalStrides(), FogCavity.diagonalStrides(), stepped, -TEST_HALF,
                -TEST_HALF, -TEST_HALF, -TEST_HALF, TEST_MAP, FogCavity.ENCLOSURE_SLOPE, true, cavSurf, cavLip);
        int densityMinX = -9;
        int densityMaxX = 9;
        double densityTop = 64.0;
        double[] withSink = new double[densityMaxX - densityMinX + 1];
        double[] withoutSink = new double[densityMaxX - densityMinX + 1];
        // The downdraft only spreads flakes below the ceiling, so the crowding is measured without it:
        double[] withDowndraft = new double[densityMaxX - densityMinX + 1];
        simulateRavineSnow(stepped, smooth, leeOut, slopeOut, cavSurf, cavLip, densityMinX, densityMaxX, floor, 0.0,
                50.0, windSpeed, fallSpeed, leeFall, leeBand, brakeLength, 0.0, true, withSink, densityTop);
        simulateRavineSnow(stepped, smooth, leeOut, slopeOut, cavSurf, cavLip, densityMinX, densityMaxX, floor, 0.0,
                50.0, windSpeed, fallSpeed, leeFall, leeBand, brakeLength, 0.0, false, withoutSink, densityTop);
        simulateRavineSnow(stepped, smooth, leeOut, slopeOut, cavSurf, cavLip, densityMinX, densityMaxX, floor, 0.0,
                50.0, windSpeed, fallSpeed, leeFall, leeBand, brakeLength,
                SkySetting.SNOW_CAVITY_DOWNDRAFT.defaultValue(), true, withDowndraft, densityTop);
        double[] sinkSpread = densitySpread(withSink);
        double[] plainSpread = densitySpread(withoutSink);
        LOGGER.info("Stepped ravine column densities with sinking: {}", formatDensities(withSink));
        LOGGER.info("Stepped ravine column densities without sinking: {}", formatDensities(withoutSink));
        LOGGER.info("Stepped ravine column densities with sinking and the default downdraft: {}",
                formatDensities(withDowndraft));
        LOGGER.info("Stepped ravine density spread with sinking: mean={}, max/mean={}, min/mean={}; without: mean={}, "
                        + "max/mean={}, min/mean={}",
                String.format(java.util.Locale.ROOT, "%.3f", sinkSpread[0]),
                String.format(java.util.Locale.ROOT, "%.3f", sinkSpread[1]),
                String.format(java.util.Locale.ROOT, "%.3f", sinkSpread[2]),
                String.format(java.util.Locale.ROOT, "%.3f", plainSpread[0]),
                String.format(java.util.Locale.ROOT, "%.3f", plainSpread[1]),
                String.format(java.util.Locale.ROOT, "%.3f", plainSpread[2]));
        helper.assertTrue(sinkSpread[0] > 0.0, "stepped ravine has no flakes in its air");
        helper.assertTrue(sinkSpread[1] <= 2.0, "stepped ravine has a column at " + sinkSpread[1]
                + " times the mean air density, expected at most 2");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void sharedShaderConstantsMatchJavaDefinitions(GameTestHelper helper) {
        Map<String, Double> flakesGlsl = parseShaderConstants(helper, "snow_flakes.glsl");
        Map<String, Double> updateFsh = parseShaderConstants(helper, "snow_flake_update.fsh");
        Map<String, Double> lookFsh = parseShaderConstants(helper, "snow_flake_look.fsh");
        Map<String, Double> drawGlsl = parseShaderConstants(helper, "snow_flakes_draw.glsl");
        Map<String, Double> leeGlsl = parseShaderConstants(helper, "snow_lee.glsl");
        Map<String, Double> leeBuildFsh = parseShaderConstants(helper, "snow_lee_build.fsh");
        Map<String, Double> smoothBuildFsh = parseShaderConstants(helper, "snow_smooth_build.fsh");
        Map<String, Double> cavityBuildFsh = parseShaderConstants(helper, "fog_cavity_build.fsh");
        Map<String, Double> snowWalkGlsl = parseShaderConstants(helper, "snow_walk.glsl");
        if (flakesGlsl == null || updateFsh == null || lookFsh == null || drawGlsl == null || leeGlsl == null
                || leeBuildFsh == null || smoothBuildFsh == null || cavityBuildFsh == null || snowWalkGlsl == null) {
            return;
        }

        // snow_flakes.glsl:
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_STATE_WIDTH", SnowFlakes.STATE_WIDTH, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_LEE", SnowFlakes.SALT_LEE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_POSITION_X",
                SnowFlakes.SALT_POSITION_X, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_POSITION_Y",
                SnowFlakes.SALT_POSITION_Y, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_POSITION_Z",
                SnowFlakes.SALT_POSITION_Z, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_FLUTTER_PHASE",
                SnowFlakes.SALT_FLUTTER_PHASE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_FALL", SnowFlakes.SALT_FALL, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_SIZE", SnowFlakes.SALT_SIZE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_FLUTTER_PERIOD",
                SnowFlakes.SALT_FLUTTER_PERIOD, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_FLUTTER_TURN",
                SnowFlakes.SALT_FLUTTER_TURN, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_FLUTTER_RADIUS",
                SnowFlakes.SALT_FLUTTER_RADIUS, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_BRIGHTNESS",
                SnowFlakes.SALT_BRIGHTNESS, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_SHELTER",
                SnowFlakes.SALT_SHELTER, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_SHAPE", SnowFlakes.SALT_SHAPE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_TURN", SnowFlakes.SALT_TURN, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_TILT", SnowFlakes.SALT_TILT, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SALT_LEAVES", SnowFlakes.SALT_LEAVES, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_STOPPED_PHASE",
                SnowFlakes.STOPPED_PHASE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SPLAT_FACE_STRIDE",
                SnowFlakes.SPLAT_FACE_STRIDE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SPLAT_FACE_COUNT",
                SnowFlakes.SPLAT_FACE_COUNT, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SPLAT_VISIBILITY_STEPS",
                SnowFlakes.SPLAT_VISIBILITY_STEPS, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SLOWEST_FALL_SHARE",
                SnowFlakes.SLOWEST_FALL_SHARE, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_FASTEST_FALL_SHARE",
                SnowFlakes.FASTEST_FALL_SHARE, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SMALLEST_SIZE_SHARE",
                SnowFlakes.SMALLEST_SIZE_SHARE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_LARGEST_SIZE_SHARE",
                SnowFlakes.LARGEST_SIZE_SHARE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SIZE_SKEW", SnowFlakes.SIZE_SKEW, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_CATEGORY_COUNT",
                SnowFlakes.CATEGORY_COUNT, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SHAPES_PER_CATEGORY",
                SnowFlakes.SHAPES_PER_CATEGORY, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SHAPE_COUNT", SnowFlakes.SHAPE_COUNT, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_DRAW_SHAPE_STRIDE",
                SnowFlakes.DRAW_SHAPE_STRIDE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_MAX_STEP_BLOCKS",
                SnowFlakes.MAX_STEP_BLOCKS, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_MINIMUM_CENTER_STEP_BLOCKS",
                SnowFlakes.MINIMUM_CENTER_STEP_BLOCKS, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_INFLOW_TURBULENCE_FACTOR",
                SnowFlakes.INFLOW_TURBULENCE_FACTOR, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_TURB_PRIMARY_TILE",
                SnowTurbulence.PRIMARY_TILE_BLOCKS, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_TURB_SECONDARY_TILE",
                SnowTurbulence.SECONDARY_TILE_BLOCKS, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_TURB_PRIMARY_WEIGHT",
                SnowTurbulence.PRIMARY_WEIGHT, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_TURB_SECONDARY_WEIGHT",
                SnowTurbulence.SECONDARY_WEIGHT, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_CAPACITY", SnowFlakes.CAPACITY, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_CATEGORY_FRAGMENT",
                SnowFlakes.CATEGORY_FRAGMENT, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_CATEGORY_OFFSET",
                SnowFlakes.BLOWING_CATEGORY_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_ENTRY_HEIGHT_MULTIPLES",
                SnowFlakes.BLOWING_ENTRY_HEIGHT_MULTIPLES, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_LAYER_TOP_MULTIPLES",
                SnowFlakes.BLOWING_LAYER_TOP_MULTIPLES, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_GROUND_FLUX_HEIGHT_MULTIPLES",
                SnowFlakes.BLOWING_GROUND_FLUX_HEIGHT_MULTIPLES, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_TURBULENCE_HORIZONTAL_REPEAT",
                SnowFlakes.BLOWING_TURBULENCE_HORIZONTAL_REPEAT, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_TURBULENCE_VERTICAL_ASPECT_PER_SCALE",
                SnowFlakes.BLOWING_TURBULENCE_VERTICAL_ASPECT_PER_SCALE, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_TURBULENCE_MIN_VERTICAL_ASPECT",
                SnowFlakes.BLOWING_TURBULENCE_MIN_VERTICAL_ASPECT, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_TURBULENCE_MAX_VERTICAL_ASPECT",
                SnowFlakes.BLOWING_TURBULENCE_MAX_VERTICAL_ASPECT, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_GRAIN_GROUND_CLEARANCE",
                SnowFlakes.BLOWING_GRAIN_GROUND_CLEARANCE, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_GROUND_FADE_HEIGHT",
                SnowFlakes.BLOWING_GROUND_FADE_HEIGHT, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_GRAIN_MINIMUM_SIZE",
                SnowFlakes.BLOWING_GRAIN_MINIMUM_SIZE, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BLOWING_GRAIN_MINIMUM_DIAMETER",
                SnowFlakes.BLOWING_GRAIN_MINIMUM_DIAMETER, 1.0e-6);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SHORTEST_FLUTTER_PERIOD",
                SnowFlakes.SHORTEST_FLUTTER_PERIOD, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_LONGEST_FLUTTER_PERIOD",
                SnowFlakes.LONGEST_FLUTTER_PERIOD, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SMALLEST_FLUTTER_RADIUS_SHARE",
                SnowFlakes.SMALLEST_FLUTTER_RADIUS_SHARE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_LARGEST_FLUTTER_RADIUS_SHARE",
                SnowFlakes.LARGEST_FLUTTER_RADIUS_SHARE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_DIMMEST_BRIGHTNESS_SHARE",
                SnowFlakes.DIMMEST_BRIGHTNESS_SHARE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_BRIGHTEST_BRIGHTNESS_SHARE",
                SnowFlakes.BRIGHTEST_BRIGHTNESS_SHARE, 0.0);
        checkShaderConstant(helper, "snow_flakes.glsl", flakesGlsl, "SNOW_SHELTER_SOFTNESS",
                SnowFlakes.SHELTER_SOFTNESS, 0.0);

        Set<Integer> salts = new HashSet<>();
        for (Map.Entry<String, Double> entry : flakesGlsl.entrySet()) {
            if (entry.getKey().startsWith("SNOW_SALT_")) {
                int salt = entry.getValue().intValue();
                helper.assertTrue(salt >= 0 && salt < 16, entry.getKey() + " is " + salt + ", outside 0..15");
                helper.assertTrue(salts.add(salt), "duplicate flake hash salt " + salt + " on " + entry.getKey());
            }
        }
        helper.assertTrue(salts.size() == 16, "expected 16 distinct SNOW_SALT_* constants in snow_flakes.glsl, found "
                + salts.size());

        // snow_flake_update.fsh:
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_VOLUME_SIZE",
                SnowShapeVolume.SIZE, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_SHAPE_MASK",
                SnowShapes.SHAPE_MASK, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_LEAVES_FLAG",
                SnowShapes.LEAVES_FLAG, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_FLUID_FLAG",
                SnowShapes.FLUID_FLAG, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_EMPTY_SHAPE",
                SnowShapes.EMPTY_SHAPE, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_FULL_SHAPE",
                SnowShapes.FULL_SHAPE, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_SHAPES_PER_ROW",
                SnowShapes.SHAPES_PER_ROW, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_SUBSTEP_BLOCKS",
                SnowFlakes.SUBSTEP_BLOCKS, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_MOST_SUBSTEPS",
                SnowFlakes.MOST_SUBSTEPS, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_HIT_REFINEMENTS",
                SnowFlakes.HIT_REFINEMENTS, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_REENTRY_RIS_CANDIDATES",
                SnowLee.REENTRY_RIS_CANDIDATES, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_REENTRY_INFLOW_FACE_SAMPLES",
                SnowLee.REENTRY_INFLOW_FACE_SAMPLES, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_REENTRY_TURB_FACE_SAMPLES",
                SnowLee.REENTRY_TURB_FACE_SAMPLES, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_REENTRY_FACE_INSET",
                SnowLee.REENTRY_FACE_INSET, 1.0e-7);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_ENTRY_OCCLUSION_ZONE1_MAX_STEPS",
                SnowFlakes.ENTRY_OCCLUSION_ZONE1_MAX_STEPS, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_ENTRY_OCCLUSION_ZONE2_MAX_STEPS",
                SnowFlakes.ENTRY_OCCLUSION_ZONE2_MAX_STEPS, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_ENTRY_OCCLUSION_ZONE2_STEP",
                SnowFlakes.ENTRY_OCCLUSION_ZONE2_STEP, 1.0e-6);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_ENTRY_OCCLUSION_VERTICAL_RATIO",
                SnowFlakes.ENTRY_OCCLUSION_VERTICAL_RATIO, 1.0e-6);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_FIELD_SHELTERED",
                SnowField.SHELTERED, 0.0);
        checkShaderConstant(helper, "snow_flake_update.fsh", updateFsh, "SNOW_FIELD_UNREAD",
                SnowField.UNREAD, 0.0);

        // snow_flake_look.fsh:
        checkShaderConstant(helper, "snow_flake_look.fsh", lookFsh, "SNOW_COUNT_FADE",
                SnowFlakes.COUNT_FADE_FLAKES, 0.0);
        checkShaderConstant(helper, "snow_flake_look.fsh", lookFsh, "SNOW_SHAPE_REACH", SnowFlakes.SHAPE_REACH,
                1.0e-6);
        checkShaderConstant(helper, "snow_flake_look.fsh", lookFsh, "SNOW_LONGEST_SHAPE_STREAK",
                SnowFlakes.LONGEST_SHAPE_STREAK, 0.0);

        // snow_flakes_draw.glsl:
        checkShaderConstant(helper, "snow_flakes_draw.glsl", drawGlsl, "SNOW_SHAPE_SIZE", SnowFlakes.SHAPE_SIZE, 0.0);
        checkShaderConstant(helper, "snow_flakes_draw.glsl", drawGlsl, "SNOW_SHAPE_REACH", SnowFlakes.SHAPE_REACH,
                1.0e-6);

        // snow_lee.glsl:
        checkLeeShaderConstants(helper, "snow_lee.glsl", leeGlsl);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_SMOOTH_SCALE", SnowLee.SMOOTH_SCALE, 0.0);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_SMOOTH_SIZE", SnowLee.SMOOTH_SIZE, 0.0);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_TERRAIN_FOLLOW_HEIGHT",
                SnowLee.TERRAIN_FOLLOW_HEIGHT, 0.0);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_OVERHANG_MARGIN", SnowLee.OVERHANG_MARGIN, 0.0);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_LEE_OPEN_SKY_BELOW_BAND",
                SnowLee.OPEN_SKY_BELOW_BAND, 1.0e-6);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_LEE_MINIMUM_WIND_SPEED",
                SnowLee.MINIMUM_WIND_SPEED, 0.0);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_CAVITY_MAP_SIZE", SnowLee.CAVITY_MAP_SIZE, 0.0);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_CAVITY_WIND_FLOOR",
                SnowLee.CAVITY_WIND_FLOOR, 1.0e-6);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_CAVITY_SLOPE_DISTANCE",
                SnowLee.CAVITY_SLOPE_DISTANCE, 1.0e-6);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_CAVITY_SLOPE_LIMIT",
                SnowLee.CAVITY_SLOPE_LIMIT, 1.0e-6);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_CAVITY_BILINEAR_HEIGHT_TOLERANCE",
                SnowLee.CAVITY_BILINEAR_HEIGHT_TOLERANCE, 1.0e-6);
        checkShaderConstant(helper, "snow_lee.glsl", leeGlsl, "SNOW_CAVITY_MINIMUM_LIFT",
                SnowLee.CAVITY_MINIMUM_LIFT, 1.0e-7);

        // snow_lee_build.fsh:
        checkLeeShaderConstants(helper, "snow_lee_build.fsh", leeBuildFsh);
        checkShaderConstant(helper, "snow_lee_build.fsh", leeBuildFsh, "SNOW_LEE_SAMPLE_OFFSET",
                SnowLee.SAMPLE_OFFSET, 0.0);
        checkShaderConstant(helper, "snow_lee_build.fsh", leeBuildFsh, "SNOW_SMOOTH_SCALE",
                SnowLee.SMOOTH_SCALE, 0.0);
        checkShaderConstant(helper, "snow_lee_build.fsh", leeBuildFsh, "SNOW_SMOOTH_SIZE",
                SnowLee.SMOOTH_SIZE, 0.0);
        checkShaderConstant(helper, "snow_lee_build.fsh", leeBuildFsh, "SNOW_SMOOTH_GRADIENT_STEP",
                SnowLee.SMOOTH_GRADIENT_STEP, 0.0);
        checkShaderConstant(helper, "snow_lee_build.fsh", leeBuildFsh, "SNOW_LEE_RELIEF_CAP_KNEE",
                SnowLee.RELIEF_CAP_KNEE, 1.0e-6);
        checkShaderConstant(helper, "snow_lee_build.fsh", leeBuildFsh, "SNOW_LEE_RELIEF_CAP_TAIL",
                SnowLee.RELIEF_CAP_TAIL, 1.0e-6);
        checkShaderConstant(helper, "snow_lee_build.fsh", leeBuildFsh, "SNOW_LEE_BLUFF_WAKE_SLOPE",
                SnowLee.BLUFF_WAKE_SLOPE, 1.0e-6);
        checkShaderConstant(helper, "snow_lee_build.fsh", leeBuildFsh, "SNOW_LEE_ACROSS_SMOOTH_RADIUS",
                SnowLee.ACROSS_SMOOTH_RADIUS, 0.0);
        checkShaderConstant(helper, "snow_lee_build.fsh", leeBuildFsh, "SNOW_LEE_ACROSS_SMOOTH_SIGMA",
                SnowLee.ACROSS_SMOOTH_SIGMA, 1.0e-6);
        checkShaderConstant(helper, "snow_lee_build.fsh", leeBuildFsh, "SNOW_LEE_SCAN_PASSES",
                SnowLee.SCAN_PASSES, 0.0);
        checkShaderConstant(helper, "snow_lee_build.fsh", leeBuildFsh, "SNOW_LEE_SMOOTH_ACROSS_PASS",
                SnowLee.SMOOTH_ACROSS_PASS, 0.0);

        // snow_smooth_build.fsh:
        checkShaderConstant(helper, "snow_smooth_build.fsh", smoothBuildFsh, "SNOW_SMOOTH_SCALE",
                SnowLee.SMOOTH_SCALE, 0.0);
        checkShaderConstant(helper, "snow_smooth_build.fsh", smoothBuildFsh, "SNOW_SMOOTH_SIZE",
                SnowLee.SMOOTH_SIZE, 0.0);
        checkShaderConstant(helper, "snow_smooth_build.fsh", smoothBuildFsh, "SNOW_SMOOTH_SIGMA_TEXELS",
                SnowLee.SMOOTH_SIGMA_TEXELS, 0.0);
        checkShaderConstant(helper, "snow_smooth_build.fsh", smoothBuildFsh, "SNOW_SMOOTH_KERNEL_RADIUS",
                SnowLee.SMOOTH_KERNEL_RADIUS, 0.0);
        checkShaderConstant(helper, "snow_smooth_build.fsh", smoothBuildFsh, "SNOW_SMOOTH_MINIMUM_WEIGHT",
                SnowLee.SMOOTH_MINIMUM_WEIGHT, 0.0);
        checkShaderConstant(helper, "snow_smooth_build.fsh", smoothBuildFsh, "SNOW_LEE_FAR_HEIGHTS_MASK",
                FarHeights.SIZE - 1, 0.0);
        checkShaderConstant(helper, "snow_smooth_build.fsh", smoothBuildFsh, "SNOW_LEE_UNKNOWN_HEIGHT",
                FarHeights.UNKNOWN, 0.0);
        checkShaderConstant(helper, "snow_smooth_build.fsh", smoothBuildFsh, "SNOW_LEE_NO_HEIGHT",
                SnowLee.NO_HEIGHT, 0.0);

        // fog_cavity_build.fsh:
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_MAP_SIZE",
                FogCavity.MAP_SIZE, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_FAR_HEIGHTS_SIZE",
                FarHeights.SIZE, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_FAR_HEIGHTS_MASK",
                FarHeights.SIZE - 1, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_UNKNOWN_HEIGHT",
                FarHeights.UNKNOWN, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_NO_HEIGHT",
                FogCavity.NO_HEIGHT, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_NO_HEIGHT_THRESHOLD",
                FogCavity.NO_HEIGHT_THRESHOLD, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_ENCLOSURE_SLOPE",
                FogCavity.ENCLOSURE_SLOPE, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_DIAGONAL_STEP",
                FogCavity.DIAGONAL_STEP, 1.0e-6);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_CARDINAL_FINAL_PASS",
                FogCavity.CARDINAL_FINAL_PASS, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_DIAGONAL_FIRST_PASS",
                FogCavity.DIAGONAL_FIRST_PASS, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_DIAGONAL_FINAL_PASS",
                FogCavity.DIAGONAL_FINAL_PASS, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_BLUR_X_PASS",
                FogCavity.BLUR_X_PASS, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_BLUR_Z_PASS",
                FogCavity.BLUR_Z_PASS, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_MUTUAL_RAMP",
                FogCavity.MUTUAL_RAMP, 1.0e-6);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_BLUR_RADIUS",
                FogCavity.BLUR_RADIUS, 0.0);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_BLUR_SIGMA",
                FogCavity.BLUR_SIGMA, 1.0e-6);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_BLUR_HEIGHT_TOLERANCE",
                FogCavity.BLUR_HEIGHT_TOLERANCE, 1.0e-6);
        checkShaderConstant(helper, "fog_cavity_build.fsh", cavityBuildFsh, "FOG_CAVITY_MINIMUM_LIFT",
                FogCavity.MINIMUM_LIFT, 1.0e-7);

        // snow_walk.glsl cavity and blowing structure constants:
        checkShaderConstant(helper, "snow_walk.glsl", snowWalkGlsl, "FOG_CAVITY_MAP_SIZE", FogCavity.MAP_SIZE, 0.0);
        checkShaderConstant(helper, "snow_walk.glsl", snowWalkGlsl, "FOG_CAVITY_NO_HEIGHT_THRESHOLD",
                FogCavity.NO_HEIGHT_THRESHOLD, 0.0);
        checkShaderConstant(helper, "snow_walk.glsl", snowWalkGlsl, "SNOW_WALK_BLOWING_STRUCTURE_MIN_DEPTH",
                SnowFogWalk.BLOWING_STRUCTURE_MIN_DEPTH, 1.0e-9);

        helper.succeed();
    }

    private static double[] simulateHillSubBoxes(SnowLee.HeightLookup heights, float[] smooth, float[] leeMap,
            float[] slopeMap, double cameraX, double cameraY, double windSpeed, double fallSpeed, double leeFall) {
        int flakeCount = 16384;
        int steps = 300;
        double dt = 1.0 / 30.0;
        double boxSide = 40.0;
        double halfSide = 0.5 * boxSide;
        double[] posX = new double[flakeCount];
        double[] posY = new double[flakeCount];
        double[] posZ = new double[flakeCount];
        double[] ownFall = new double[flakeCount];
        for (int flake = 0; flake < flakeCount; flake++) {
            posX[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_X) - 0.5) * boxSide;
            posY[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Y) - 0.5) * boxSide;
            posZ[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Z) - 0.5) * boxSide;
            ownFall[flake] = fallSpeed * SnowFlakes.fallShare(flake);
        }
        double centerLee = SnowLee.sampleBilinear(leeMap, TEST_MAP, cameraX, 0.0, 1.0, 0.0);
        double centerSlope = SnowLee.sampleBilinear(slopeMap, TEST_MAP, cameraX, 0.0, 1.0, 0.0);
        double centerSmooth = SnowLee.sampleSmoothBilinear(smooth, TEST_SMOOTH, cameraX + TEST_HALF, TEST_HALF);
        double centerColumn = heights.heightAt((int) Math.floor(cameraX), 0);
        double[] reentry = new double[3];
        for (int frame = 1; frame <= steps; frame++) {
            for (int flake = 0; flake < flakeCount; flake++) {
                double worldX = cameraX + posX[flake];
                double worldY = cameraY + posY[flake];
                double worldZ = posZ[flake];
                double leeHeight = SnowLee.sampleBilinear(leeMap, TEST_MAP, worldX, worldZ, 1.0, 0.0);
                double terrainSlope = SnowLee.sampleBilinear(slopeMap, TEST_MAP, worldX, worldZ, 1.0, 0.0);
                double smoothHeight = SnowLee.sampleSmoothBilinear(smooth, TEST_SMOOTH, worldX + TEST_HALF,
                        worldZ + TEST_HALF);
                double columnHeight = heights.heightAt((int) Math.floor(worldX), (int) Math.floor(worldZ));
                double vy = SnowLee.nearVerticalVelocity(worldY, leeHeight, columnHeight, smoothHeight, terrainSlope,
                        ownFall[flake], windSpeed, leeFall, false);
                double nextX = posX[flake] + windSpeed * dt;
                double nextY = posY[flake] + vy * dt;
                double nextZ = posZ[flake];
                if (Math.abs(nextX) >= halfSide || Math.abs(nextY) >= halfSide || Math.abs(nextZ) >= halfSide) {
                    double topVy = SnowLee.nearVerticalVelocity(cameraY + halfSide, centerLee, centerColumn,
                            centerSmooth, centerSlope, ownFall[flake], windSpeed, leeFall, false);
                    double bottomVy = SnowLee.nearVerticalVelocity(cameraY - halfSide, centerLee, centerColumn,
                            centerSmooth, centerSlope, ownFall[flake], windSpeed, leeFall, false);
                    SnowLee.reenterBoxOffset(flake, frame, windSpeed * dt, topVy * dt, bottomVy * dt, 0.0, boxSide,
                            reentry);
                    posX[flake] = reentry[0];
                    posY[flake] = reentry[1];
                    posZ[flake] = reentry[2];
                } else {
                    posX[flake] = nextX;
                    posY[flake] = nextY;
                    posZ[flake] = nextZ;
                }
            }
        }
        // Count flakes in 4x4 sub-boxes over [-16, +16] in x and [-16, +16] in y around the camera (each 8 x 8 x 40):
        int bins = 4;
        int[][] counts = new int[bins][bins];
        for (int flake = 0; flake < flakeCount; flake++) {
            double ox = posX[flake];
            double oy = posY[flake];
            if (ox < -16.0 || ox >= 16.0 || oy < -16.0 || oy >= 16.0) {
                continue;
            }
            int bx = (int) Math.floor((ox + 16.0) / 8.0);
            int by = (int) Math.floor((oy + 16.0) / 8.0);
            counts[bx][by]++;
        }
        double expectedPerBin = flakeCount * (8.0 * 8.0 * boxSide) / (boxSide * boxSide * boxSide);
        double minRatio = Double.POSITIVE_INFINITY;
        double maxRatio = 0.0;
        for (int bx = 0; bx < bins; bx++) {
            for (int by = 0; by < bins; by++) {
                double ratio = counts[bx][by] / expectedPerBin;
                minRatio = Math.min(minRatio, ratio);
                maxRatio = Math.max(maxRatio, ratio);
            }
        }
        return new double[]{minRatio, maxRatio};
    }

    private static double simulateCollidingEyeLevelVisible(SnowLee.HeightLookup heights, float[] smooth,
            float[] leeMap, float[] slopeMap, double cameraX, double cameraY, double windSpeed, double fallSpeed,
            double leeFall, double leeBand) {
        int flakeCount = 16384;
        int steps = 300;
        double dt = 1.0 / 30.0;
        double boxSide = 40.0;
        double halfSide = 0.5 * boxSide;
        double[] posX = new double[flakeCount];
        double[] posY = new double[flakeCount];
        double[] posZ = new double[flakeCount];
        boolean[] stopped = new boolean[flakeCount];
        double[] ownFall = new double[flakeCount];
        for (int flake = 0; flake < flakeCount; flake++) {
            posX[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_X) - 0.5) * boxSide;
            posY[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Y) - 0.5) * boxSide;
            posZ[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Z) - 0.5) * boxSide;
            ownFall[flake] = fallSpeed * SnowFlakes.fallShare(flake);
            double wx = cameraX + posX[flake];
            double wy = cameraY + posY[flake];
            double wz = posZ[flake];
            stopped[flake] = wy < heights.heightAt((int) Math.floor(wx), (int) Math.floor(wz));
        }
        double centerLee = SnowLee.sampleBilinear(leeMap, TEST_MAP, cameraX, 0.0, 1.0, 0.0);
        double centerSlope = SnowLee.sampleBilinear(slopeMap, TEST_MAP, cameraX, 0.0, 1.0, 0.0);
        double centerSmooth = SnowLee.sampleSmoothBilinear(smooth, TEST_SMOOTH, cameraX + TEST_HALF, TEST_HALF);
        double centerColumn = heights.heightAt((int) Math.floor(cameraX), 0);
        double[] reentry = new double[3];
        for (int frame = 1; frame <= steps; frame++) {
            for (int flake = 0; flake < flakeCount; flake++) {
                double vy;
                if (stopped[flake]) {
                    vy = -ownFall[flake];
                } else {
                    double wx = cameraX + posX[flake];
                    double wy = cameraY + posY[flake];
                    double wz = posZ[flake];
                    double leeHeight = SnowLee.sampleBilinear(leeMap, TEST_MAP, wx, wz, 1.0, 0.0);
                    double terrainSlope = SnowLee.sampleBilinear(slopeMap, TEST_MAP, wx, wz, 1.0, 0.0);
                    double smoothHeight = SnowLee.sampleSmoothBilinear(smooth, TEST_SMOOTH, wx + TEST_HALF,
                            wz + TEST_HALF);
                    double columnHeight = heights.heightAt((int) Math.floor(wx), (int) Math.floor(wz));
                    vy = SnowLee.nearVerticalVelocity(wy, leeHeight, columnHeight, smoothHeight, terrainSlope,
                            ownFall[flake], windSpeed, leeFall, true);
                }
                double nextX = posX[flake] + windSpeed * dt;
                double nextY = posY[flake] + vy * dt;
                double nextZ = posZ[flake];
                if (Math.abs(nextX) >= halfSide || Math.abs(nextY) >= halfSide || Math.abs(nextZ) >= halfSide) {
                    double topVy = SnowLee.nearVerticalVelocity(cameraY + halfSide, centerLee, centerColumn,
                            centerSmooth, centerSlope, ownFall[flake], windSpeed, leeFall, true);
                    double bottomVy = SnowLee.nearVerticalVelocity(cameraY - halfSide, centerLee, centerColumn,
                            centerSmooth, centerSlope, ownFall[flake], windSpeed, leeFall, true);
                    SnowLee.reenterBoxOffset(flake, frame, windSpeed * dt, topVy * dt, bottomVy * dt, 0.0, boxSide,
                            reentry);
                    posX[flake] = reentry[0];
                    posY[flake] = reentry[1];
                    posZ[flake] = reentry[2];
                    double wx = cameraX + posX[flake];
                    double wy = cameraY + posY[flake];
                    double wz = posZ[flake];
                    stopped[flake] = wy < heights.heightAt((int) Math.floor(wx), (int) Math.floor(wz));
                } else {
                    if (!stopped[flake]) {
                        double dx = nextX - posX[flake];
                        double dy = nextY - posY[flake];
                        int substeps = SnowFlakes.substepCount(Math.sqrt(dx * dx + dy * dy));
                        for (int sub = 1; sub <= substeps; sub++) {
                            double share = (double) sub / substeps;
                            double wx = cameraX + posX[flake] + dx * share;
                            double wy = cameraY + posY[flake] + dy * share;
                            double wz = posZ[flake];
                            if (wy < heights.heightAt((int) Math.floor(wx), (int) Math.floor(wz))) {
                                stopped[flake] = true;
                                break;
                            }
                        }
                    }
                    posX[flake] = nextX;
                    posY[flake] = nextY;
                    posZ[flake] = nextZ;
                }
            }
        }
        double visibleSum = 0.0;
        for (int flake = 0; flake < flakeCount; flake++) {
            if (stopped[flake]) {
                continue;
            }
            double ox = posX[flake];
            double wy = cameraY + posY[flake];
            if (ox < -3.0 || ox >= 3.0 || wy < GROUND + 0.5 || wy >= GROUND + 4.5) {
                continue;
            }
            double wx = cameraX + ox;
            double wz = posZ[flake];
            double leeHeight = SnowLee.sampleBilinear(leeMap, TEST_MAP, wx, wz, 1.0, 0.0);
            double smoothHeight = SnowLee.sampleSmoothBilinear(smooth, TEST_SMOOTH, wx + TEST_HALF, wz + TEST_HALF);
            double columnHeight = heights.heightAt((int) Math.floor(wx), (int) Math.floor(wz));
            double share = SnowLee.nearLeeShare(wy, leeHeight, columnHeight, smoothHeight, 1.0, leeBand, true);
            visibleSum += SnowLee.leeWeight(flake, share);
        }
        return visibleSum;
    }

    private static void assertFloorThirds(GameTestHelper helper, String label, double[] stats, double minUpwind,
            double minMiddle, double minDownwind) {
        String[] thirdNames = {"upwind third", "middle third", "downwind third"};
        double[] minimums = {minUpwind, minMiddle, minDownwind};
        for (int third = 0; third < 3; third++) {
            if (minimums[third] <= 0.0) {
                continue;
            }
            double hits = stats[3 + third];
            helper.assertTrue(hits >= minimums[third], label + " had only " + hits + " visible floor hits in the "
                    + thirdNames[third] + ", expected >= " + minimums[third]);
        }
    }

    private static void logAndCheckBrakeLengthSweep(GameTestHelper helper, String label, double[] statsL1,
            double[] statsL2, double[] statsL3, double minTotalL1, double minTotalL3, double minUpwindL1,
            double minMidDownL1, double minMidL3, double minDownL3) {
        double[][] sweep = {statsL1, statsL2, statsL3};
        double[] lengths = {1.0, 2.0, 3.0};
        for (int i = 0; i < sweep.length; i++) {
            double[] stats = sweep[i];
            LOGGER.info("Brake length sweep ({}, L={}): visibleFloorHits={} [thirds {}, {}, {}], "
                            + "sparseStrip={}m, halfStrip={}m, meanFloorWeight={}, densityRatio={}",
                    label, lengths[i], String.format(java.util.Locale.ROOT, "%.0f", stats[0]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[3]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[4]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[5]),
                    String.format(java.util.Locale.ROOT, "%.2f", stats[6]),
                    String.format(java.util.Locale.ROOT, "%.2f", stats[7]),
                    String.format(java.util.Locale.ROOT, "%.3f", stats[1]),
                    String.format(java.util.Locale.ROOT, "%.3f", stats[2]));
        }
        helper.assertTrue(statsL1[0] >= minTotalL1, label + " at L=1.0 had only " + statsL1[0]
                + " visible floor hits, expected >= " + minTotalL1);
        assertFloorThirds(helper, label + " (L=1.0)", statsL1, minUpwindL1, minMidDownL1, minMidDownL1);
        helper.assertTrue(statsL1[1] >= 0.90, label + " at L=1.0 had mean floor leeWeight " + statsL1[1]);
        helper.assertTrue(statsL3[0] >= minTotalL3, label + " at L=3.0 had only " + statsL3[0]
                + " visible floor hits, expected >= " + minTotalL3);
        assertFloorThirds(helper, label + " (L=3.0)", statsL3, 0.0, minMidL3, minDownL3);
        helper.assertTrue(statsL3[1] >= 0.90, label + " at L=3.0 had mean floor leeWeight " + statsL3[1]);
    }

    private static double[] simulateRavineSnow(SnowLee.HeightLookup heights, float[] smooth, float[] leeMap,
            float[] slopeMap, float[] cavSurf, float[] cavRim, int airMinX, int airMaxX, short floorHeight,
            double cameraX, double cameraY, double windSpeed, double fallSpeed, double leeFall, double leeBand,
            double brakeLength) {
        return simulateRavineSnow(heights, smooth, leeMap, slopeMap, cavSurf, cavRim, airMinX, airMaxX, floorHeight,
                cameraX, cameraY, windSpeed, fallSpeed, leeFall, leeBand, brakeLength,
                SkySetting.SNOW_CAVITY_DOWNDRAFT.defaultValue(), true, null, 0.0);
    }

    /**
     * Simulates the flakes of the near box over a cross-section with wind along +x. When columnDensities is non-null,
     * it receives the live flake density of each column from airMinX to airMaxX in the air from one block above the
     * terrain up to densityTop, as a share of the box's mean density, or -1 for a column without such air.
     */
    private static double[] simulateRavineSnow(SnowLee.HeightLookup heights, float[] smooth, float[] leeMap,
            float[] slopeMap, float[] cavSurf, float[] cavRim, int airMinX, int airMaxX, short floorHeight,
            double cameraX, double cameraY, double windSpeed, double fallSpeed, double leeFall, double leeBand,
            double brakeLength, double downdraft, boolean sinks, double[] columnDensities, double densityTop) {
        int flakeCount = 8192;
        int warmupSteps = 180;
        int measureSteps = 180;
        double dt = 1.0 / 30.0;
        double boxSide = 40.0;
        double halfSide = 0.5 * boxSide;
        double[] posX = new double[flakeCount];
        double[] posY = new double[flakeCount];
        double[] posZ = new double[flakeCount];
        boolean[] stopped = new boolean[flakeCount];
        double[] ownFall = new double[flakeCount];
        for (int flake = 0; flake < flakeCount; flake++) {
            posX[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_X) - 0.5) * boxSide;
            posY[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Y) - 0.5) * boxSide;
            posZ[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Z) - 0.5) * boxSide;
            ownFall[flake] = fallSpeed * SnowFlakes.fallShare(flake);
            double wx = cameraX + posX[flake];
            double wy = cameraY + posY[flake];
            double wz = posZ[flake];
            stopped[flake] = wy < heights.heightAt((int) Math.floor(wx), (int) Math.floor(wz));
        }
        int camColX = (int) Math.floor(cameraX);
        int camIdx = TEST_HALF * TEST_MAP + (camColX + TEST_HALF);
        double centerColumn = heights.heightAt(camColX, 0);
        double centerLee = SnowLee.sampleBilinear(leeMap, TEST_MAP, cameraX, 0.0, 1.0, 0.0);
        double centerSlope = SnowLee.sampleBilinear(slopeMap, TEST_MAP, cameraX, 0.0, 1.0, 0.0);
        double centerSmooth = SnowLee.sampleSmoothBilinear(smooth, TEST_SMOOTH, cameraX + TEST_HALF, TEST_HALF);
        double centerBrakeHeight = SnowLee.cavityBrakeHeight(cavSurf[camIdx], cavRim[camIdx], centerColumn);
        double topWindScale = SnowLee.brakeWindScaleAt(cameraY + halfSide, centerBrakeHeight, brakeLength);
        double bottomWindScale = SnowLee.brakeWindScaleAt(cameraY - halfSide, centerBrakeHeight, brakeLength);
        double[] reentry = new double[3];

        double floorSpan = (airMaxX - airMinX) + 1.0;
        boolean floorInBox = floorHeight >= cameraY - halfSide + 0.5;
        double measureY = floorInBox ? floorHeight : cameraY - halfSide + 1.0;
        int binsPerBlock = 4;
        int stripBins = (int) Math.round(floorSpan * binsPerBlock);
        double[] binHits = new double[stripBins];
        double visibleFloorHits = 0.0;
        double rawFloorHits = 0.0;
        double[] thirdHits = new double[3];
        int densitySnapshotFrames = 15;
        int densitySnapshots = 0;
        double[] columnCounts = new double[columnDensities != null ? columnDensities.length : 0];
        for (int frame = 1; frame <= warmupSteps + measureSteps; frame++) {
            boolean measuring = frame > warmupSteps;
            for (int flake = 0; flake < flakeCount; flake++) {
                double vx;
                double vy;
                if (stopped[flake]) {
                    vx = windSpeed * SnowLee.brakeWindScaleAt(cameraY + posY[flake], centerBrakeHeight, brakeLength);
                    vy = -ownFall[flake];
                } else {
                    double wx = cameraX + posX[flake];
                    double wy = cameraY + posY[flake];
                    double wz = posZ[flake];
                    int colX = (int) Math.floor(wx);
                    int colZ = (int) Math.floor(wz);
                    double columnHeight = heights.heightAt(colX, colZ);
                    int cIdx = Math.max(0, Math.min(TEST_MAP - 1, colZ + TEST_HALF)) * TEST_MAP
                            + Math.max(0, Math.min(TEST_MAP - 1, colX + TEST_HALF));
                    double brakeHeight = SnowLee.cavityBrakeHeight(cavSurf[cIdx], cavRim[cIdx], columnHeight);
                    double cavOpen = SnowLee.brakeOpenFactorAt(wy, brakeHeight, brakeLength);
                    double windScale = SnowLee.cavityWindScale(cavOpen);
                    vx = windSpeed * windScale;
                    double leeHeight = SnowLee.sampleBilinear(leeMap, TEST_MAP, wx, wz, 1.0, 0.0);
                    double terrainSlope = SnowLee.sampleBilinear(slopeMap, TEST_MAP, wx, wz, 1.0, 0.0);
                    double smoothHeight = SnowLee.sampleSmoothBilinear(smooth, TEST_SMOOTH, wx + TEST_HALF,
                            wz + TEST_HALF);
                    vy = SnowLee.nearVerticalVelocity(wy, leeHeight, columnHeight, smoothHeight, terrainSlope,
                            ownFall[flake], windSpeed * windScale, leeFall * windScale, true)
                            + SnowLee.cavityDowndraftVelocity(windSpeed, windScale, downdraft);
                    if (sinks) {
                        vy += SnowLee.cavitySinkVelocity(brakeHeight, flowCeilingAt(heights, cavSurf, cavRim,
                                wx - SnowLee.CAVITY_SLOPE_DISTANCE, wz), windSpeed, windScale);
                    }
                }
                double nextX = posX[flake] + vx * dt;
                double nextY = posY[flake] + vy * dt;
                double nextZ = posZ[flake];
                if (Math.abs(nextX) >= halfSide || Math.abs(nextY) >= halfSide || Math.abs(nextZ) >= halfSide) {
                    double topVy = SnowLee.nearVerticalVelocity(cameraY + halfSide, centerLee, centerColumn,
                            centerSmooth, centerSlope, ownFall[flake], windSpeed * topWindScale,
                            leeFall * topWindScale, true)
                            + SnowLee.cavityDowndraftVelocity(windSpeed, topWindScale, downdraft);
                    double bottomVy = SnowLee.nearVerticalVelocity(cameraY - halfSide, centerLee, centerColumn,
                            centerSmooth, centerSlope, ownFall[flake], windSpeed * bottomWindScale,
                            leeFall * bottomWindScale, true)
                            + SnowLee.cavityDowndraftVelocity(windSpeed, bottomWindScale, downdraft);
                    SnowLee.reenterBoxOffset(flake, frame, windSpeed * dt, 0.0, topVy * dt, bottomVy * dt, 0.0, 0.0,
                            cameraY, centerBrakeHeight, brakeLength, boxSide, reentry);
                    posX[flake] = reentry[0];
                    posY[flake] = reentry[1];
                    posZ[flake] = reentry[2];
                    double wx = cameraX + posX[flake];
                    double wy = cameraY + posY[flake];
                    double wz = posZ[flake];
                    stopped[flake] = wy < heights.heightAt((int) Math.floor(wx), (int) Math.floor(wz));
                } else {
                    if (!stopped[flake]) {
                        double dx = nextX - posX[flake];
                        double dy = nextY - posY[flake];
                        int substeps = SnowFlakes.substepCount(Math.sqrt(dx * dx + dy * dy));
                        double prevWy = cameraY + posY[flake];
                        for (int sub = 1; sub <= substeps; sub++) {
                            double share = (double) sub / substeps;
                            double wx = cameraX + posX[flake] + dx * share;
                            double wy = cameraY + posY[flake] + dy * share;
                            double wz = posZ[flake];
                            int colX = (int) Math.floor(wx);
                            int colZ = (int) Math.floor(wz);
                            short colH = heights.heightAt(colX, colZ);
                            if (wy < colH) {
                                stopped[flake] = true;
                                if (floorInBox && measuring && colX >= airMinX && colX <= airMaxX
                                        && colH == floorHeight && prevWy >= floorHeight) {
                                    int cIdx = Math.max(0, Math.min(TEST_MAP - 1, colZ + TEST_HALF)) * TEST_MAP
                                            + Math.max(0, Math.min(TEST_MAP - 1, colX + TEST_HALF));
                                    double cavOpen = SnowLee.cavityOpenFactor(floorHeight, cavSurf[cIdx], cavRim[cIdx],
                                            floorHeight, brakeLength);
                                    double leeHeight = SnowLee.sampleBilinear(leeMap, TEST_MAP, wx, wz, 1.0, 0.0);
                                    double smoothHeight = SnowLee.sampleSmoothBilinear(smooth, TEST_SMOOTH,
                                            wx + TEST_HALF, wz + TEST_HALF);
                                    double leeShare = SnowLee.nearLeeShare(floorHeight, leeHeight, floorHeight,
                                            smoothHeight, cavOpen, leeBand, true);
                                    double weight = SnowLee.leeWeight(flake, leeShare);
                                    visibleFloorHits += weight;
                                    rawFloorHits += 1.0;
                                    int third = Math.max(0, Math.min(2, (int) Math.floor(3.0 * (wx - airMinX)
                                            / floorSpan)));
                                    thirdHits[third] += weight;
                                    int bin = Math.max(0, Math.min(stripBins - 1,
                                            (int) Math.floor((wx - airMinX) * binsPerBlock)));
                                    binHits[bin] += weight;
                                }
                                break;
                            }
                            if (!floorInBox && measuring && colX >= airMinX && colX <= airMaxX
                                    && colH == floorHeight && prevWy >= measureY && wy < measureY) {
                                int cIdx = Math.max(0, Math.min(TEST_MAP - 1, colZ + TEST_HALF)) * TEST_MAP
                                        + Math.max(0, Math.min(TEST_MAP - 1, colX + TEST_HALF));
                                double cavOpen = SnowLee.cavityOpenFactor(measureY, cavSurf[cIdx], cavRim[cIdx],
                                        floorHeight, brakeLength);
                                double leeHeight = SnowLee.sampleBilinear(leeMap, TEST_MAP, wx, wz, 1.0, 0.0);
                                double smoothHeight = SnowLee.sampleSmoothBilinear(smooth, TEST_SMOOTH,
                                        wx + TEST_HALF, wz + TEST_HALF);
                                double leeShare = SnowLee.nearLeeShare(measureY, leeHeight, floorHeight,
                                        smoothHeight, cavOpen, leeBand, true);
                                double weight = SnowLee.leeWeight(flake, leeShare);
                                visibleFloorHits += weight;
                                rawFloorHits += 1.0;
                                int third = Math.max(0, Math.min(2, (int) Math.floor(3.0 * (wx - airMinX)
                                        / floorSpan)));
                                thirdHits[third] += weight;
                                int bin = Math.max(0, Math.min(stripBins - 1,
                                        (int) Math.floor((wx - airMinX) * binsPerBlock)));
                                binHits[bin] += weight;
                            }
                            prevWy = wy;
                        }
                    }
                    posX[flake] = nextX;
                    posY[flake] = nextY;
                    posZ[flake] = nextZ;
                }
            }
            if (columnDensities != null && measuring && frame % densitySnapshotFrames == 0) {
                densitySnapshots++;
                for (int flake = 0; flake < flakeCount; flake++) {
                    double wx = cameraX + posX[flake];
                    double wy = cameraY + posY[flake];
                    int colX = (int) Math.floor(wx);
                    if (stopped[flake] || colX < airMinX || colX > airMaxX || !(wy < densityTop)) {
                        continue;
                    }
                    if (wy >= heights.heightAt(colX, (int) Math.floor(posZ[flake])) + 1.0) {
                        columnCounts[colX - airMinX] += 1.0;
                    }
                }
            }
        }
        if (columnDensities != null) {
            double boxDensity = flakeCount / (boxSide * boxSide * boxSide);
            for (int column = 0; column < columnDensities.length; column++) {
                int colX = airMinX + column;
                double volume = 0.0;
                for (int colZ = -(int) halfSide; colZ < (int) halfSide; colZ++) {
                    double bottom = Math.max(heights.heightAt(colX, colZ) + 1.0, cameraY - halfSide);
                    double top = Math.min(densityTop, cameraY + halfSide);
                    volume += Math.max(0.0, top - bottom);
                }
                columnDensities[column] = volume > 0.0 && densitySnapshots > 0
                        ? columnCounts[column] / (densitySnapshots * volume * boxDensity) : -1.0;
            }
        }
        // Measure live flake density inside the cavity air volume inside the simulation box:
        double sampleBottom = Math.max(floorHeight + 1.0, cameraY - halfSide + 1.0);
        double sampleTop = Math.min(cameraY + halfSide - 1.0, Math.min(sampleBottom + 14.0, centerBrakeHeight));
        double sampleHeight = Math.max(4.0, sampleTop - sampleBottom);
        int liveInRavine = 0;
        for (int flake = 0; flake < flakeCount; flake++) {
            if (stopped[flake]) {
                continue;
            }
            double wx = cameraX + posX[flake];
            double wy = cameraY + posY[flake];
            if (wx >= airMinX && wx < airMaxX + 1 && wy >= sampleBottom && wy < sampleBottom + sampleHeight) {
                liveInRavine++;
            }
        }
        double steadyPerBlock = thirdHits[2] / (floorSpan / 3.0);
        double sparseStripWidth = floorSpan;
        double halfStripWidth = floorSpan;
        if (steadyPerBlock > 0.0 && stripBins >= 2) {
            double prevDensity = 0.0;
            double prevX = 0.0;
            for (int bin = 0; bin < stripBins - 1; bin++) {
                double windowDensity = (binHits[bin] + binHits[bin + 1]) * (0.5 * binsPerBlock);
                double centerX = (bin + 1.0) / binsPerBlock;
                if (sparseStripWidth == floorSpan && windowDensity >= 0.1 * steadyPerBlock) {
                    double share = windowDensity > prevDensity
                            ? (0.1 * steadyPerBlock - prevDensity) / (windowDensity - prevDensity) : 0.0;
                    sparseStripWidth = prevX + Math.max(0.0, Math.min(1.0, share)) * (centerX - prevX);
                }
                if (halfStripWidth == floorSpan && windowDensity >= 0.5 * steadyPerBlock) {
                    double share = windowDensity > prevDensity
                            ? (0.5 * steadyPerBlock - prevDensity) / (windowDensity - prevDensity) : 0.0;
                    halfStripWidth = prevX + Math.max(0.0, Math.min(1.0, share)) * (centerX - prevX);
                    break;
                }
                prevDensity = windowDensity;
                prevX = centerX;
            }
        }
        double expectedLive = flakeCount * (floorSpan * sampleHeight * boxSide) / (boxSide * boxSide * boxSide);
        double meanWeight = rawFloorHits > 0.0 ? visibleFloorHits / rawFloorHits : 0.0;
        return new double[]{visibleFloorHits, meanWeight, liveInRavine / expectedLive, thirdHits[0], thirdHits[1],
                thirdHits[2], sparseStripWidth, halfStripWidth};
    }

    private static void logDowndraftSweep(String label, SnowLee.HeightLookup heights, float[] smooth, float[] leeMap,
            float[] slopeMap, float[] cavSurf, float[] cavLip, int airMinX, int airMaxX, short floorHeight,
            double cameraY, double windSpeed, double fallSpeed, double leeFall, double leeBand, double brakeLength) {
        double[] shares = {0.0, 0.3};
        for (double share : shares) {
            double[] stats = simulateRavineSnow(heights, smooth, leeMap, slopeMap, cavSurf, cavLip, airMinX, airMaxX,
                    floorHeight, 0.0, cameraY, windSpeed, fallSpeed, leeFall, leeBand, brakeLength, share, true, null,
                    0.0);
            LOGGER.info("Downdraft sweep ({}, share={}): visibleFloorHits={} [thirds {}, {}, {}], halfStrip={}m, "
                            + "densityRatio={}",
                    label, share, String.format(java.util.Locale.ROOT, "%.0f", stats[0]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[3]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[4]),
                    String.format(java.util.Locale.ROOT, "%.0f", stats[5]),
                    String.format(java.util.Locale.ROOT, "%.2f", stats[7]),
                    String.format(java.util.Locale.ROOT, "%.3f", stats[2]));
        }
    }

    private static double flowCeilingAt(SnowLee.HeightLookup heights, float[] cavSurf, float[] cavLip, double x,
            double z) {
        int colX = (int) Math.floor(x);
        int colZ = (int) Math.floor(z);
        int index = Math.max(0, Math.min(TEST_MAP - 1, colZ + TEST_HALF)) * TEST_MAP
                + Math.max(0, Math.min(TEST_MAP - 1, colX + TEST_HALF));
        return SnowLee.cavityFlowCeiling(cavSurf[index], cavLip[index], heights.heightAt(colX, colZ));
    }

    /**
     * The mean of the column densities that have air, and the largest and smallest of them as shares of the mean.
     */
    private static double[] densitySpread(double[] columnDensities) {
        double sum = 0.0;
        int count = 0;
        double largest = 0.0;
        double smallest = Double.POSITIVE_INFINITY;
        for (double density : columnDensities) {
            if (density < 0.0) {
                continue;
            }
            sum += density;
            count++;
            largest = Math.max(largest, density);
            smallest = Math.min(smallest, density);
        }
        double mean = count > 0 ? sum / count : 0.0;
        if (!(mean > 0.0)) {
            return new double[]{0.0, 0.0, 0.0};
        }
        return new double[]{mean, largest / mean, smallest / mean};
    }

    private static String formatDensities(double[] columnDensities) {
        StringBuilder text = new StringBuilder();
        for (double density : columnDensities) {
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(String.format(java.util.Locale.ROOT, "%.2f", density));
        }
        return text.toString();
    }

    private static void runSmoothAndScan(SnowLee.HeightLookup heights, int mapSize, int[] strides, double dirX,
            double dirZ, double slope, boolean applyAcrossMin, float[] smooth, float[] smoothScratchA,
            float[] smoothScratchB, float[] leeOut, float[] slopeOut, float[] rawA, float[] rawB, float[] relA,
            float[] relB) {
        int half = mapSize / 2;
        int smoothSize = mapSize / SnowLee.SMOOTH_SCALE;
        SnowLee.buildSmoothHeights(mapSize, heights, -half, -half, smooth, smoothScratchA, smoothScratchB);
        SnowLee.scan(mapSize, strides, heights, smooth, smoothSize, -half, -half, 0, 0, -half, -half, mapSize, dirX,
                dirZ, slope, applyAcrossMin, leeOut, slopeOut, rawA, rawB, relA, relB);
    }

    private static void assertScanMatchesBruteForceSampled(GameTestHelper helper, String label,
            SnowLee.HeightLookup heights, float[] smooth, double dirX, double dirZ, double slope,
            boolean applyAcrossMin, float[] leeOut) {
        for (int iy = 0; iy < TEST_MAP; iy += 16) {
            for (int ix = 0; ix < TEST_MAP; ix += 8) {
                float actual = leeOut[iy * TEST_MAP + ix];
                float expected = SnowLee.bruteForceLeeTexel(TEST_MAP, TEST_REACH, heights, smooth, TEST_SMOOTH,
                        -TEST_HALF, -TEST_HALF, 0, 0, -TEST_HALF, -TEST_HALF, TEST_MAP, dirX, dirZ, slope,
                        applyAcrossMin, ix, iy);
                if (Math.abs(actual - expected) > SCAN_TOLERANCE) {
                    helper.fail(label + " scan differs from brute force at texel (" + ix + ", " + iy + "): got "
                            + actual + " instead of " + expected);
                    return;
                }
            }
        }
    }

    private static void checkLeeShaderConstants(GameTestHelper helper, String fileName,
            Map<String, Double> constants) {
        checkShaderConstant(helper, fileName, constants, "SNOW_LEE_MAP_SIZE", SnowLee.MAP_SIZE, 0.0);
        checkShaderConstant(helper, fileName, constants, "SNOW_LEE_HALF_SIZE", SnowLee.HALF_SIZE, 0.0);
        checkShaderConstant(helper, fileName, constants, "SNOW_LEE_FAR_HEIGHTS_SIZE", FarHeights.SIZE, 0.0);
        checkShaderConstant(helper, fileName, constants, "SNOW_LEE_FAR_HEIGHTS_MASK", FarHeights.SIZE - 1, 0.0);
        checkShaderConstant(helper, fileName, constants, "SNOW_LEE_UNKNOWN_HEIGHT", FarHeights.UNKNOWN, 0.0);
        checkShaderConstant(helper, fileName, constants, "SNOW_LEE_NO_HEIGHT", SnowLee.NO_HEIGHT, 0.0);
        checkShaderConstant(helper, fileName, constants, "SNOW_LEE_NO_HEIGHT_THRESHOLD",
                SnowLee.NO_HEIGHT_THRESHOLD, 0.0);
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 120)
    public static void snowfallDrawPrecomputeSplit(GameTestHelper helper) {
        String updateSource = readShaderSource(helper, "snow_flake_update.fsh");
        String lookSource = readShaderSource(helper, "snow_flake_look.fsh");
        String compactSource = readShaderSource(helper, "snow_flakes_compact.glsl");
        String drawSource = readShaderSource(helper, "snow_flakes_draw.glsl");
        if (updateSource == null || lookSource == null || compactSource == null || drawSource == null) {
            return;
        }
        String[] requiredMotionOutputs = {"out vec4 nextState;", "out vec4 nextSplat;", "out vec4 nextVelocity;"};
        for (String output : requiredMotionOutputs) {
            helper.assertTrue(updateSource.contains(output),
                    "snow_flake_update.fsh is missing output declaration: " + output);
        }
        String[] requiredLookOutputs = {"out vec4 flakeDrawColor;", "out vec4 flakeDrawPos;",
                "out vec4 flakeDrawStreak;", "out vec4 splatDrawColor;"};
        for (String output : requiredLookOutputs) {
            helper.assertTrue(lookSource.contains(output),
                    "snow_flake_look.fsh is missing output declaration: " + output);
        }
        helper.assertTrue(lookSource.contains("uniform sampler2D flakeVelocity;"),
                "snow_flake_look.fsh is missing flakeVelocity sampler");
        helper.assertTrue(lookSource.contains("uniform sampler2D depthTiles;"),
                "snow_flake_look.fsh is missing depthTiles Hi-Z sampler");
        helper.assertTrue(!lookSource.contains("snowLeeVerticalVelocityAt"),
                "snow_flake_look.fsh should read stored velocity instead of recomputing lee vertical velocity");
        helper.assertTrue(SnowFlakes.STATE_WIDTH % SnowFlakes.COMPACT_GROUP_SIZE == 0,
                "SnowFlakes.COMPACT_GROUP_SIZE must divide STATE_WIDTH evenly");
        Map<String, Double> compactGlsl = parseShaderConstants(helper, "snow_flakes_compact.glsl");
        if (compactGlsl == null) {
            return;
        }
        checkShaderConstant(helper, "snow_flakes_compact.glsl", compactGlsl, "SNOW_COMPACT_GROUP_SIZE",
                SnowFlakes.COMPACT_GROUP_SIZE, 0.0);
        helper.assertTrue(compactSource.contains("layout(points, max_vertices = 32) out;"),
                "snow_flakes_compact.glsl is missing batched point compaction geometry output");
        helper.assertTrue(compactSource.contains("flat out uint visibleEntry;"),
                "snow_flakes_compact.glsl is missing visibleEntry transform feedback output");
        helper.assertTrue(drawSource.contains("in uint visibleEntry;"),
                "snow_flakes_draw.glsl is missing compacted visibleEntry input");
        helper.assertTrue(drawSource.contains("layout(triangle_strip, max_vertices = 4) out;"),
                "snow_flakes_draw.glsl is missing quad expansion geometry stage");
        String[] requiredDrawSamplers = {"uniform sampler2D flakeDrawPos;", "uniform sampler2D flakeDrawColor;",
                "uniform sampler2D flakeDrawStreak;", "uniform sampler2D splatDrawColor;"};
        for (String sampler : requiredDrawSamplers) {
            helper.assertTrue(drawSource.contains(sampler),
                    "snow_flakes_draw.glsl is missing precomputed sampler: " + sampler);
        }
        String[] forbiddenDrawLookups = {"shareVolume", "excesses", "leeMap", "cavityMap", "lampLightmap",
                "lampShownLevelAt", "depthTiles"};
        for (String lookup : forbiddenDrawLookups) {
            helper.assertTrue(!drawSource.contains(lookup),
                    "snow_flakes_draw.glsl should not perform precomputed lookup: " + lookup);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 120)
    public static void snowFlakeFrustumCullConservative(GameTestHelper helper) {
        float screenWidth = 1920.0F;
        float screenHeight = 1080.0F;
        float[] fovs = {(float) Math.toRadians(50.0), (float) Math.toRadians(70.0), (float) Math.toRadians(110.0)};
        float[] pitches = {0.0F, 0.45F, -0.6F};
        float[] yaws = {0.0F, 1.1F, -2.3F};
        float[] radii = {0.05F, 0.5F, 2.0F};
        float[] minPixelRadii = {0.0F, 1.6F};
        float[] planeScales = new float[4];
        Vector4f clipCenter = new Vector4f();
        Vector4f clipSample = new Vector4f();
        Matrix4f viewProjection = new Matrix4f();
        Matrix4f projection = new Matrix4f();
        Matrix4f view = new Matrix4f();
        float[][] sampleDirections = {
                {0.0F, 0.0F, 0.0F},
                {1.0F, 0.0F, 0.0F}, {-1.0F, 0.0F, 0.0F},
                {0.0F, 1.0F, 0.0F}, {0.0F, -1.0F, 0.0F},
                {0.0F, 0.0F, 1.0F}, {0.0F, 0.0F, -1.0F},
                {0.57735F, 0.57735F, 0.57735F}, {-0.57735F, 0.57735F, 0.57735F},
                {0.57735F, -0.57735F, 0.57735F}, {-0.57735F, -0.57735F, 0.57735F},
                {0.57735F, 0.57735F, -0.57735F}, {-0.57735F, 0.57735F, -0.57735F},
                {0.57735F, -0.57735F, -0.57735F}, {-0.57735F, -0.57735F, -0.57735F}
        };
        int culledCount = 0;
        int visibleCount = 0;
        for (int angleIndex = 0; angleIndex < fovs.length; angleIndex++) {
            projection.setPerspective(fovs[angleIndex], screenWidth / screenHeight, 0.05F, 256.0F);
            view.rotationXYZ(pitches[angleIndex], yaws[angleIndex], 0.15F * angleIndex);
            viewProjection.set(projection).mul(view);
            SnowFlakes.frustumPlaneScales(viewProjection.m00(), viewProjection.m10(), viewProjection.m20(),
                    viewProjection.m01(), viewProjection.m11(), viewProjection.m21(), viewProjection.m03(),
                    viewProjection.m13(), viewProjection.m23(), planeScales);
            for (float minPixels : minPixelRadii) {
                float ndcPadX = 2.0F * minPixels / screenWidth;
                float ndcPadY = 2.0F * minPixels / screenHeight;
                for (float radius : radii) {
                    for (int gx = -3; gx <= 3; gx++) {
                        for (int gy = -2; gy <= 2; gy++) {
                            for (int gz = -3; gz <= 3; gz++) {
                                float cx = gx * 6.0F;
                                float cy = gy * 6.0F;
                                float cz = gz * 6.0F;
                                clipCenter.set(cx, cy, cz, 1.0F).mul(viewProjection);
                                boolean culled = SnowFlakes.isOutsideFrustum(clipCenter.x, clipCenter.y, clipCenter.w,
                                        radius, planeScales, screenWidth, screenHeight, minPixels);
                                if (culled) {
                                    culledCount++;
                                    for (float[] direction : sampleDirections) {
                                        float sx = cx + direction[0] * radius;
                                        float sy = cy + direction[1] * radius;
                                        float sz = cz + direction[2] * radius;
                                        clipSample.set(sx, sy, sz, 1.0F).mul(viewProjection);
                                        if (clipSample.w > 0.05F) {
                                            float ndcX = clipSample.x / clipSample.w;
                                            float ndcY = clipSample.y / clipSample.w;
                                            boolean onScreen = ndcX >= -1.0F - ndcPadX && ndcX <= 1.0F + ndcPadX
                                                    && ndcY >= -1.0F - ndcPadY && ndcY <= 1.0F + ndcPadY;
                                            helper.assertTrue(!onScreen, "False frustum cull for sphere (" + cx + ", "
                                                    + cy + ", " + cz + ") r=" + radius + " sample NDC=(" + ndcX + ", "
                                                    + ndcY + ")");
                                        }
                                    }
                                } else {
                                    visibleCount++;
                                }
                            }
                        }
                    }
                }
            }
        }
        helper.assertTrue(culledCount > 0 && visibleCount > 0,
                "Frustum cull test should exercise both culled (" + culledCount + ") and visible (" + visibleCount
                        + ") spheres");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void volumetricReentryKeepsSkylightInvariantAcrossCameraPositions(GameTestHelper helper) {
        double roofY = 85.0;
        double floorY = 60.0;
        double camY = 70.0;
        double boxSide = 20.0;
        double windX = 12.0;
        double ownFall = 1.8;
        double downdraft = 0.5;
        double brakeLength = 2.0;
        SnowTurbulence sharedTurb = SnowTurbulence.generate(SnowTurbulence.DEFAULT_SEED);

        // 4x4 skylight shaft: density stays invariant whether the camera stands under the opening or under the roof
        // upwind, downwind, or crosswind, and stays bounded near the wall-straddling face without starvation or spikes:
        double smallHoleHalf = 2.0;
        for (double turbRatio : new double[]{0.0, 0.5}) {
            SnowTurbulence turb = turbRatio > 0.0 ? sharedTurb : null;
            double underSkylight = simulateSkylightDensity(0.0, camY, 0.0, roofY, floorY, smallHoleHalf, boxSide,
                    windX, ownFall, downdraft, brakeLength, turbRatio, turb);
            double underRoofUpwind = simulateSkylightDensity(-6.0, camY, 0.0, roofY, floorY, smallHoleHalf, boxSide,
                    windX, ownFall, downdraft, brakeLength, turbRatio, turb);
            double underRoofDownwind = simulateSkylightDensity(6.0, camY, 0.0, roofY, floorY, smallHoleHalf, boxSide,
                    windX, ownFall, downdraft, brakeLength, turbRatio, turb);
            double nearBoundary = simulateSkylightDensity(7.8, camY, 0.0, roofY, floorY, smallHoleHalf, boxSide,
                    windX, ownFall, downdraft, brakeLength, turbRatio, turb);
            double underRoofCrosswind = simulateSkylightDensity(0.0, camY, 6.0, roofY, floorY, smallHoleHalf, boxSide,
                    windX, ownFall, downdraft, brakeLength, turbRatio, turb);

            double minInterior = Math.min(Math.min(underSkylight, underRoofUpwind),
                    Math.min(underRoofDownwind, underRoofCrosswind));
            double maxInterior = Math.max(Math.max(underSkylight, underRoofUpwind),
                    Math.max(underRoofDownwind, underRoofCrosswind));
            helper.assertTrue(minInterior >= 0.60,
                    "4x4 skylight relative density starved (turbRatio=" + turbRatio + "): under=" + underSkylight
                            + ", upwind=" + underRoofUpwind + ", downwind=" + underRoofDownwind
                            + ", crosswind=" + underRoofCrosswind);
            helper.assertTrue(maxInterior / minInterior <= 1.35,
                    "4x4 skylight density varied too much with camera position (turbRatio=" + turbRatio + "): min="
                            + minInterior + ", max=" + maxInterior + " (under=" + underSkylight + ", upwind="
                            + underRoofUpwind + ", downwind=" + underRoofDownwind + ", cross=" + underRoofCrosswind
                            + ")");
            helper.assertTrue(nearBoundary >= 0.60 && nearBoundary <= 1.45,
                    "4x4 skylight near-boundary density out of [0.60, 1.45] (turbRatio=" + turbRatio + "): "
                            + nearBoundary);
        }

        // Wide 8x8 skylight with the -X box face sitting on or just outside the upwind rim (camX = +5.8 and +6.0):
        // interior velocity guard prevents horizontal wall-teleportation spikes while keeping all spots populated:
        double wideHoleHalf = 4.0;
        for (double turbRatio : new double[]{0.0, 0.5}) {
            SnowTurbulence turb = turbRatio > 0.0 ? sharedTurb : null;
            double under = simulateSkylightDensity(0.0, camY, 0.0, roofY, floorY, wideHoleHalf, boxSide, windX,
                    ownFall, downdraft, brakeLength, turbRatio, turb);
            double upwind = simulateSkylightDensity(-6.0, camY, 0.0, roofY, floorY, wideHoleHalf, boxSide, windX,
                    ownFall, downdraft, brakeLength, turbRatio, turb);
            double nearBoundary = simulateSkylightDensity(5.8, camY, 0.0, roofY, floorY, wideHoleHalf, boxSide, windX,
                    ownFall, downdraft, brakeLength, turbRatio, turb);
            double downwind = simulateSkylightDensity(6.0, camY, 0.0, roofY, floorY, wideHoleHalf, boxSide, windX,
                    ownFall, downdraft, brakeLength, turbRatio, turb);
            double cross = simulateSkylightDensity(0.0, camY, 6.0, roofY, floorY, wideHoleHalf, boxSide, windX,
                    ownFall, downdraft, brakeLength, turbRatio, turb);
            double minDensity = Math.min(Math.min(under, upwind), Math.min(Math.min(nearBoundary, downwind), cross));
            double maxDensity = Math.max(Math.max(under, upwind), Math.max(Math.max(nearBoundary, downwind), cross));
            helper.assertTrue(minDensity >= 0.55 && maxDensity <= 1.55,
                    "Wide 8x8 skylight density out of [0.55, 1.55] (turbRatio=" + turbRatio + "): under=" + under
                            + ", upwind=" + upwind + ", nearBoundary=" + nearBoundary + ", downwind=" + downwind
                            + ", cross=" + cross);
        }

        // Deep ravine standing on the floor (42% of the box underground): per-flake stopped velocity keeps live air
        // density close to 1.0 without underground depletion:
        for (double turbRatio : new double[]{0.0, 0.5}) {
            SnowTurbulence turb = turbRatio > 0.0 ? sharedTurb : null;
            double ravineDensity = simulateSkylightDensity(0.0, camY, 0.0, 95.0, 68.4, 200.0, boxSide, windX, ownFall,
                    downdraft, brakeLength, turbRatio, turb);
            helper.assertTrue(ravineDensity >= 0.85 && ravineDensity <= 1.15,
                    "Deep ravine floor density drifted (turbRatio=" + turbRatio + "): " + ravineDensity);
        }
        helper.succeed();
    }

    private static double simulateSkylightDensity(double camX, double camY, double camZ, double roofY, double floorY,
            double holeHalf, double boxSide, double windX, double ownFall, double downdraft, double brakeLength,
            double turbRatio, SnowTurbulence turbField) {
        int count = 2500;
        double halfSide = 0.5 * boxSide;
        double dt = 0.05;
        int warmupFrames = 140;
        int measureFrames = 120;
        double turbStrength = windX * turbRatio;
        SnowTurbulence.DriftTracker drift = new SnowTurbulence.DriftTracker();
        float[] uv1 = new float[3];
        float[] uv2 = new float[3];
        double[] scratch1 = new double[3];
        double[] scratch2 = new double[3];
        double[] turbVel = new double[3];
        double[] stepScratch = new double[3];
        double[] reentry = new double[3];
        double[] stoppedVel = new double[3];

        double[] ox = new double[count];
        double[] oy = new double[count];
        double[] oz = new double[count];
        boolean[] stopped = new boolean[count];
        for (int flake = 0; flake < count; flake++) {
            ox[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_X) - 0.5) * boxSide;
            oy[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Y) - 0.5) * boxSide;
            oz[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Z) - 0.5) * boxSide;
            double wx = camX + ox[flake];
            double wy = camY + oy[flake];
            double wz = camZ + oz[flake];
            boolean inHole = Math.abs(wx) < holeHalf && Math.abs(wz) < holeHalf;
            stopped[flake] = !inHole || wy < floorY;
        }

        SnowLee.RelativeStepLookup stepLookup = (fx, fy, fz, out) -> {
            double wx = camX + fx;
            double wy = camY + fy;
            double wz = camZ + fz;
            boolean inHole = Math.abs(wx) < holeHalf && Math.abs(wz) < holeHalf;
            double brakeHeight = inHole ? roofY : SnowLee.NO_HEIGHT;
            double windScale = SnowLee.brakeWindScaleAt(wy, brakeHeight, brakeLength);
            double vy = -ownFall + SnowLee.cavityDowndraftVelocity(windX, windScale, downdraft);
            double tx = 0.0;
            double ty = 0.0;
            double tz = 0.0;
            if (turbField != null) {
                turbField.sampleTwoScale(uv1[0], uv1[1], uv1[2], uv2[0], uv2[1], uv2[2], fx, fy, fz, 1.0,
                        turbStrength, scratch1, scratch2, turbVel);
                tx = turbVel[0] * windScale;
                ty = turbVel[1] * windScale;
                tz = turbVel[2] * windScale;
            }
            out[0] = (windX * windScale + tx) * dt;
            out[1] = (vy + ty) * dt;
            out[2] = tz * dt;
        };

        // Overlap volume between skylight shaft and the camera box:
        double overlapMinX = Math.max(-holeHalf, camX - halfSide);
        double overlapMaxX = Math.min(holeHalf, camX + halfSide);
        double overlapMinZ = Math.max(-holeHalf, camZ - halfSide);
        double overlapMaxZ = Math.min(holeHalf, camZ + halfSide);
        double overlapMinY = Math.max(floorY, camY - halfSide);
        double overlapMaxY = Math.min(roofY, camY + halfSide);
        double overlapVolume = Math.max(0.0, overlapMaxX - overlapMinX)
                * Math.max(0.0, overlapMaxZ - overlapMinZ)
                * Math.max(0.0, overlapMaxY - overlapMinY);
        double expectedPerFrame = count * (overlapVolume / (boxSide * boxSide * boxSide));

        long aliveInHoleSum = 0L;
        for (int frame = 1; frame <= warmupFrames + measureFrames; frame++) {
            if (turbField != null) {
                drift.advance(dt, windX, 0.0, 1.0);
                drift.primaryEyeUv(camX, camY, camZ, 1.0, uv1);
                drift.secondaryEyeUv(camX, camY, camZ, 1.0, uv2);
            }
            boolean measure = frame > warmupFrames;
            for (int flake = 0; flake < count; flake++) {
                double wx = camX + ox[flake];
                double wy = camY + oy[flake];
                double wz = camZ + oz[flake];
                boolean inHole = Math.abs(wx) < holeHalf && Math.abs(wz) < holeHalf;
                double brakeHeight = inHole ? roofY : SnowLee.NO_HEIGHT;
                double vx;
                double vy;
                double vz;
                if (stopped[flake]) {
                    double tx = 0.0;
                    double ty = 0.0;
                    double tz = 0.0;
                    if (turbField != null) {
                        turbField.sampleTwoScale(uv1[0], uv1[1], uv1[2], uv2[0], uv2[1], uv2[2], ox[flake], oy[flake],
                                oz[flake], 1.0, turbStrength, scratch1, scratch2, turbVel);
                        tx = turbVel[0];
                        ty = turbVel[1];
                        tz = turbVel[2];
                    }
                    SnowLee.stoppedVelocity(wy, brakeHeight, brakeLength, windX, 0.0, ownFall, downdraft, tx, ty, tz,
                            stoppedVel);
                    vx = stoppedVel[0];
                    vy = stoppedVel[1];
                    vz = stoppedVel[2];
                } else {
                    stepLookup.relativeStepAt(ox[flake], oy[flake], oz[flake], stepScratch);
                    vx = stepScratch[0] / dt;
                    vy = stepScratch[1] / dt;
                    vz = stepScratch[2] / dt;
                }
                double nx = ox[flake] + vx * dt;
                double ny = oy[flake] + vy * dt;
                double nz = oz[flake] + vz * dt;
                if (Math.abs(nx) >= halfSide || Math.abs(ny) >= halfSide || Math.abs(nz) >= halfSide) {
                    SnowLee.reenterBoxVolumetric(flake, frame, windX * dt, 0.0, ownFall * dt, 0.0, 0.0, 0.0, windX,
                            downdraft, 0.0, dt, turbStrength * dt, true, false, boxSide, stepLookup, stepScratch,
                            reentry);
                    ox[flake] = reentry[0];
                    oy[flake] = reentry[1];
                    oz[flake] = reentry[2];
                    double ewx = camX + ox[flake];
                    double ewy = camY + oy[flake];
                    double ewz = camZ + oz[flake];
                    boolean entryInHole = Math.abs(ewx) < holeHalf && Math.abs(ewz) < holeHalf;
                    // Entry occlusion stops any flake entering under the surrounding roof or below the floor:
                    stopped[flake] = !entryInHole || ewy < floorY;
                } else {
                    ox[flake] = nx;
                    oy[flake] = ny;
                    oz[flake] = nz;
                    if (!stopped[flake]) {
                        double nwx = camX + nx;
                        double nwy = camY + ny;
                        double nwz = camZ + nz;
                        boolean nextInHole = Math.abs(nwx) < holeHalf && Math.abs(nwz) < holeHalf;
                        if (!nextInHole || nwy < floorY) {
                            stopped[flake] = true;
                        }
                    }
                }
                if (measure && !stopped[flake]) {
                    double mwx = camX + ox[flake];
                    double mwy = camY + oy[flake];
                    double mwz = camZ + oz[flake];
                    if (Math.abs(mwx) < holeHalf && Math.abs(mwz) < holeHalf && mwy >= floorY && mwy < roofY) {
                        aliveInHoleSum++;
                    }
                }
            }
        }
        return expectedPerFrame > 0.0 ? (aliveInHoleSum / (double) measureFrames) / expectedPerFrame : 0.0;
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void volumetricReentryConservesOpenPlainAndMovingCameraDensity(GameTestHelper helper) {
        int count = 4000;
        double boxSide = 40.0;
        double halfSide = 0.5 * boxSide;
        double windX = 8.0;
        double windZ = 3.0;
        double windSpeed = Math.hypot(windX, windZ);
        double ownFall = 1.2;
        double dt = 0.05;
        double camStepX = 0.25;
        double camStepY = -0.10;
        double camStepZ = 0.15;
        SnowTurbulence turbField = SnowTurbulence.generate(SnowTurbulence.DEFAULT_SEED);
        double[] scratch1 = new double[3];
        double[] scratch2 = new double[3];
        double[] turbVel = new double[3];
        float[] uv1 = new float[3];
        float[] uv2 = new float[3];

        for (double turbRatio : new double[]{0.0, 0.5}) {
            double turbStrength = windSpeed * turbRatio;
            SnowTurbulence.DriftTracker drift = new SnowTurbulence.DriftTracker();
            double[] ox = new double[count];
            double[] oy = new double[count];
            double[] oz = new double[count];
            for (int flake = 0; flake < count; flake++) {
                ox[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_X) - 0.5) * boxSide;
                oy[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Y) - 0.5) * boxSide;
                oz[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Z) - 0.5) * boxSide;
            }
            SnowLee.RelativeStepLookup openLookup = (fx, fy, fz, out) -> {
                double tx = 0.0;
                double ty = 0.0;
                double tz = 0.0;
                if (turbStrength > 0.0) {
                    turbField.sampleTwoScale(uv1[0], uv1[1], uv1[2], uv2[0], uv2[1], uv2[2], fx, fy, fz, 1.0,
                            turbStrength, scratch1, scratch2, turbVel);
                    tx = turbVel[0];
                    ty = turbVel[1];
                    tz = turbVel[2];
                }
                out[0] = (windX + tx) * dt - camStepX;
                out[1] = (-ownFall + ty) * dt - camStepY;
                out[2] = (windZ + tz) * dt - camStepZ;
            };
            double[] stepScratch = new double[3];
            double[] reentry = new double[3];
            int bins = 4;
            long[] binCounts = new long[bins * bins * bins];
            int warmupFrames = 120;
            int measureFrames = 80;
            double camX = 0.0;
            double camY = 100.0;
            double camZ = 0.0;
            for (int frame = 1; frame <= warmupFrames + measureFrames; frame++) {
                camX += camStepX;
                camY += camStepY;
                camZ += camStepZ;
                if (turbStrength > 0.0) {
                    drift.advance(dt, windX, windZ, 1.0);
                    drift.primaryEyeUv(camX, camY, camZ, 1.0, uv1);
                    drift.secondaryEyeUv(camX, camY, camZ, 1.0, uv2);
                }
                boolean measure = frame > warmupFrames;
                for (int flake = 0; flake < count; flake++) {
                    openLookup.relativeStepAt(ox[flake], oy[flake], oz[flake], stepScratch);
                    double nx = ox[flake] + stepScratch[0];
                    double ny = oy[flake] + stepScratch[1];
                    double nz = oz[flake] + stepScratch[2];
                    if (Math.abs(nx) >= halfSide || Math.abs(ny) >= halfSide || Math.abs(nz) >= halfSide) {
                        SnowLee.reenterBoxVolumetric(flake, frame, windX * dt, camStepX, ownFall * dt, camStepY,
                                windZ * dt, camStepZ, windSpeed, 0.5, 0.25 * windSpeed, dt, turbStrength * dt, true,
                                true, boxSide, openLookup, stepScratch, reentry);
                        ox[flake] = reentry[0];
                        oy[flake] = reentry[1];
                        oz[flake] = reentry[2];
                    } else {
                        ox[flake] = nx;
                        oy[flake] = ny;
                        oz[flake] = nz;
                    }
                    if (measure) {
                        int bx = Math.max(0,
                                Math.min(bins - 1, (int) Math.floor((ox[flake] + halfSide) * bins / boxSide)));
                        int by = Math.max(0,
                                Math.min(bins - 1, (int) Math.floor((oy[flake] + halfSide) * bins / boxSide)));
                        int bz = Math.max(0,
                                Math.min(bins - 1, (int) Math.floor((oz[flake] + halfSide) * bins / boxSide)));
                        binCounts[(bz * bins + by) * bins + bx]++;
                    }
                }
            }
            double expected = (double) count * measureFrames / (bins * bins * bins);
            double minRatio = Double.POSITIVE_INFINITY;
            double maxRatio = 0.0;
            for (long binCount : binCounts) {
                double ratio = binCount / expected;
                minRatio = Math.min(minRatio, ratio);
                maxRatio = Math.max(maxRatio, ratio);
            }
            helper.assertTrue(minRatio >= 0.72 && maxRatio <= 1.35,
                    "Volumetric re-entry distorted moving-camera open-plain density (turbRatio=" + turbRatio
                            + "): minRatio=" + minRatio + ", maxRatio=" + maxRatio);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 120)
    public static void nearLeeLeavesCollidingOverhangsAlone(GameTestHelper helper) {
        helper.assertFalse(SnowLee.collisionOwnsOverhang(-40000.0, SnowLee.NO_HEIGHT, true),
                "collisionOwnsOverhang must return false for NO_HEIGHT even at very negative y");
        helper.assertFalse(SnowLee.collisionOwnsOverhang(-40000.0, SnowLee.NO_HEIGHT, false),
                "collisionOwnsOverhang must return false for NO_HEIGHT when collision is off");
        helper.assertTrue(SnowLee.collisionOwnsOverhang(62.5, 64.0, true),
                "collisionOwnsOverhang should return true under an overhang when colliding");
        helper.assertFalse(SnowLee.collisionOwnsOverhang(62.5, 64.0, false),
                "collisionOwnsOverhang should return false when collision is off");
        helper.assertFalse(SnowLee.collisionOwnsOverhang(63.0, 64.0, true),
                "collisionOwnsOverhang should return false at columnHeight - OVERHANG_MARGIN");

        double[][] overhangCases = {
                {70.0, 82.0, 85.0, 74.0, 0.0},
                {70.0, 78.0, 85.0, 80.0, 0.0},
                {68.0, 63.8, 75.0, 64.0, 1.0},
                {72.5, 71.0, 80.0, 64.0, 0.5}
        };
        for (int index = 0; index < overhangCases.length; index++) {
            double y = overhangCases[index][0];
            double leeHeight = overhangCases[index][1];
            double columnHeight = overhangCases[index][2];
            double smoothHeight = overhangCases[index][3];
            double expectedNoCollision = overhangCases[index][4];
            checkNear(helper, "overhang case " + index + " colliding",
                    SnowLee.nearLeeShare(y, leeHeight, columnHeight, smoothHeight, 1.0, 3.0, true), 1.0);
            double nonColliding = SnowLee.nearLeeShare(y, leeHeight, columnHeight, smoothHeight, 1.0, 3.0, false);
            double farShare = SnowLee.leeShare(y, leeHeight, columnHeight, smoothHeight, 1.0, 3.0);
            checkNear(helper, "overhang case " + index + " non-colliding vs expected", nonColliding,
                    expectedNoCollision);
            checkNear(helper, "overhang case " + index + " non-colliding vs leeShare", nonColliding, farShare);
        }

        double column = 64.0;
        double smooth = 63.0;
        double[] cavityValues = {0.3, 1.0};
        double[] bandValues = {0.0, 3.0};
        for (int yStep = 0; yStep <= 44; yStep++) {
            double y = (column - 1.0) + yStep * 0.25;
            for (int leeStep = 0; leeStep <= 18; leeStep++) {
                double leeHeight = (column - 1.0) + leeStep * 0.5;
                for (double cavityOpen : cavityValues) {
                    for (double band : bandValues) {
                        double expected = SnowLee.leeShare(y, leeHeight, column, smooth, cavityOpen, band);
                        checkNear(helper, "open-sky colliding at y=" + y + " lee=" + leeHeight,
                                SnowLee.nearLeeShare(y, leeHeight, column, smooth, cavityOpen, band, true), expected);
                        checkNear(helper, "open-sky non-colliding at y=" + y + " lee=" + leeHeight,
                                SnowLee.nearLeeShare(y, leeHeight, column, smooth, cavityOpen, band, false), expected);
                    }
                }
            }
        }

        double ownFall = 0.6;
        double windSpeed = 10.0;
        double leeFall = 2.1;
        double overhangColumn = 80.0;
        double noLeeVy = SnowLee.verticalVelocity(70.0, SnowLee.NO_HEIGHT, overhangColumn, 68.0, -0.4, ownFall,
                windSpeed, leeFall);
        double withLeeVy = SnowLee.verticalVelocity(70.0, 75.0, overhangColumn, 68.0, -0.4, ownFall,
                windSpeed, leeFall);
        checkNear(helper, "overhang colliding velocity drops lee sink",
                SnowLee.nearVerticalVelocity(70.0, 75.0, overhangColumn, 68.0, -0.4, ownFall, windSpeed, leeFall, true),
                noLeeVy);
        checkNear(helper, "overhang non-colliding velocity keeps lee sink",
                SnowLee.nearVerticalVelocity(70.0, 75.0, overhangColumn, 68.0, -0.4, ownFall, windSpeed, leeFall, false),
                withLeeVy);
        double openSkyVy = SnowLee.verticalVelocity(70.0, 75.0, 64.0, 68.0, -0.4, ownFall, windSpeed, leeFall);
        checkNear(helper, "open-sky colliding velocity matches verticalVelocity",
                SnowLee.nearVerticalVelocity(70.0, 75.0, 64.0, 68.0, -0.4, ownFall, windSpeed, leeFall, true),
                openSkyVy);
        checkNear(helper, "open-sky non-colliding velocity matches verticalVelocity",
                SnowLee.nearVerticalVelocity(70.0, 75.0, 64.0, 68.0, -0.4, ownFall, windSpeed, leeFall, false),
                openSkyVy);

        String leeSource = readShaderSource(helper, "snow_lee.glsl");
        String lookComp = readShaderSource(helper, "snow_flake_look.comp");
        String lookFsh = readShaderSource(helper, "snow_flake_look.fsh");
        String debugFlakes = readShaderSource(helper, "snow_debug_flakes.glsl");
        String debugSurface = readShaderSource(helper, "snow_debug_surface.fsh");
        String updateComp = readShaderSource(helper, "snow_flake_update.comp");
        String updateFsh = readShaderSource(helper, "snow_flake_update.fsh");
        String farComp = readShaderSource(helper, "snow_far_generate.comp");
        String farGlsl = readShaderSource(helper, "snow_far_generate.glsl");
        if (leeSource == null || lookComp == null || lookFsh == null || debugFlakes == null || debugSurface == null
                || updateComp == null || updateFsh == null || farComp == null || farGlsl == null) {
            return;
        }
        helper.assertTrue(countOccurrences(lookComp, "snowCollisionOwnsOverhang(") >= 1,
                "snow_flake_look.comp must call snowCollisionOwnsOverhang(");
        helper.assertTrue(countOccurrences(lookFsh, "snowCollisionOwnsOverhang(") >= 1,
                "snow_flake_look.fsh must call snowCollisionOwnsOverhang(");
        helper.assertTrue(countOccurrences(debugFlakes, "snowCollisionOwnsOverhang(") >= 1,
                "snow_debug_flakes.glsl must call snowCollisionOwnsOverhang(");
        helper.assertTrue(countOccurrences(updateComp, "snowCollisionOwnsOverhang(") == 2,
                "snow_flake_update.comp must call snowCollisionOwnsOverhang( twice");
        helper.assertTrue(countOccurrences(updateFsh, "snowCollisionOwnsOverhang(") == 2,
                "snow_flake_update.fsh must call snowCollisionOwnsOverhang( twice");
        helper.assertTrue(countOccurrences(farComp, "snowCollisionOwnsOverhang(") == 0,
                "snow_far_generate.comp must not call snowCollisionOwnsOverhang(");
        helper.assertTrue(countOccurrences(farGlsl, "snowCollisionOwnsOverhang(") == 0,
                "snow_far_generate.glsl must not call snowCollisionOwnsOverhang(");

        String[] allLeeConsumers = {leeSource, lookComp, lookFsh, debugFlakes, debugSurface, updateComp, updateFsh,
                farComp, farGlsl};
        String[] allLeeConsumerNames = {"snow_lee.glsl", "snow_flake_look.comp", "snow_flake_look.fsh",
                "snow_debug_flakes.glsl", "snow_debug_surface.fsh", "snow_flake_update.comp",
                "snow_flake_update.fsh", "snow_far_generate.comp", "snow_far_generate.glsl"};
        for (int index = 0; index < allLeeConsumers.length; index++) {
            helper.assertTrue(countOccurrences(allLeeConsumers[index], "snowLeeWeight(") == 0,
                    allLeeConsumerNames[index] + " must not reference renamed snowLeeWeight(");
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 120)
    public static void splatVisibilityFrozenAtHitInShaders(GameTestHelper helper) {
        Map<String, Double> lookFshConstants = parseShaderConstants(helper, "snow_flake_look.fsh");
        Map<String, Double> lookCompConstants = parseShaderConstants(helper, "snow_flake_look.comp");
        Map<String, Double> updateFshConstants = parseShaderConstants(helper, "snow_flake_update.fsh");
        Map<String, Double> updateCompConstants = parseShaderConstants(helper, "snow_flake_update.comp");
        if (lookFshConstants == null || lookCompConstants == null || updateFshConstants == null
                || updateCompConstants == null) {
            return;
        }
        String[] sharedSplatConstants = {"SNOW_SPLAT_LIFT", "SNOW_SPLAT_SHARE_REACH"};
        for (String name : sharedSplatConstants) {
            Double expected = lookFshConstants.get(name);
            helper.assertTrue(expected != null, "snow_flake_look.fsh is missing const " + name);
            checkShaderConstant(helper, "snow_flake_look.comp", lookCompConstants, name, expected, 1.0e-6);
            checkShaderConstant(helper, "snow_flake_update.fsh", updateFshConstants, name, expected, 1.0e-6);
            checkShaderConstant(helper, "snow_flake_update.comp", updateCompConstants, name, expected, 1.0e-6);
        }

        String lookComp = readShaderSource(helper, "snow_flake_look.comp");
        String lookFsh = readShaderSource(helper, "snow_flake_look.fsh");
        String updateComp = readShaderSource(helper, "snow_flake_update.comp");
        String updateFsh = readShaderSource(helper, "snow_flake_update.fsh");
        String drawGlsl = readShaderSource(helper, "snow_flakes_draw.glsl");
        String flakesGlsl = readShaderSource(helper, "snow_flakes.glsl");
        if (lookComp == null || lookFsh == null || updateComp == null || updateFsh == null || drawGlsl == null
                || flakesGlsl == null) {
            return;
        }

        String evaluateNearSplatBody = extractFunctionBody(helper, "snow_flake_look.comp", lookComp,
                "bool evaluateNearSplat(");
        String prepareSplatDrawBody = extractFunctionBody(helper, "snow_flake_look.fsh", lookFsh,
                "void prepareSplatDraw(");
        if (evaluateNearSplatBody == null || prepareSplatDrawBody == null) {
            return;
        }
        helper.assertTrue(!evaluateNearSplatBody.contains("snowShelterWeight"),
                "evaluateNearSplat must not re-evaluate snowShelterWeight");
        helper.assertTrue(!evaluateNearSplatBody.contains("LeeWeight"),
                "evaluateNearSplat must not re-evaluate lee weight");
        helper.assertTrue(!prepareSplatDrawBody.contains("snowShelterWeight"),
                "prepareSplatDraw must not re-evaluate snowShelterWeight");
        helper.assertTrue(!prepareSplatDrawBody.contains("LeeWeight"),
                "prepareSplatDraw must not re-evaluate lee weight");

        int updateCompCalls = countOccurrences(updateComp, "snowSplatVisibilityAtHit(")
                - countOccurrences(updateComp, "float snowSplatVisibilityAtHit(");
        int updateFshCalls = countOccurrences(updateFsh, "snowSplatVisibilityAtHit(")
                - countOccurrences(updateFsh, "float snowSplatVisibilityAtHit(");
        helper.assertTrue(updateCompCalls == 2,
                "snow_flake_update.comp must call snowSplatVisibilityAtHit( twice, found " + updateCompCalls);
        helper.assertTrue(updateFshCalls == 2,
                "snow_flake_update.fsh must call snowSplatVisibilityAtHit( twice, found " + updateFshCalls);
        helper.assertTrue(drawGlsl.contains("snowSplatFace("),
                "snow_flakes_draw.glsl must decode splat face with snowSplatFace(");

        helper.assertTrue(countOccurrences(flakesGlsl, "vec3 snowFaceNormal(") == 1,
                "snow_flakes.glsl must define snowFaceNormal once");
        String[] otherShaders = {"snow_flake_update.comp", "snow_flake_update.fsh", "snow_flake_look.comp",
                "snow_flake_look.fsh", "snow_flakes_draw.glsl", "snow_flakes_draw_indirect.glsl",
                "snow_flakes_compact.glsl", "snow_far_generate.comp", "snow_far_generate.glsl",
                "snow_debug_flakes.glsl", "snow_debug_surface.fsh", "snow_lee.glsl"};
        for (String shaderName : otherShaders) {
            String source = readShaderSource(helper, shaderName);
            if (source == null) {
                return;
            }
            helper.assertTrue(countOccurrences(source, "vec3 snowFaceNormal(") == 0,
                    shaderName + " must not define its own snowFaceNormal");
        }

        helper.succeed();
    }

    private static String extractFunctionBody(GameTestHelper helper, String fileName, String source,
            String signature) {
        int start = source.indexOf(signature);
        if (start < 0) {
            helper.fail(fileName + " is missing function " + signature);
            return null;
        }
        int braceStart = source.indexOf('{', start);
        if (braceStart < 0) {
            helper.fail(fileName + " function " + signature + " has no opening brace");
            return null;
        }
        int depth = 0;
        for (int index = braceStart; index < source.length(); index++) {
            char character = source.charAt(index);
            if (character == '{') {
                depth++;
            } else if (character == '}') {
                depth--;
                if (depth == 0) {
                    return source.substring(braceStart, index + 1);
                }
            }
        }
        helper.fail(fileName + " function " + signature + " has unbalanced braces");
        return null;
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int from = 0;
        while (true) {
            int found = text.indexOf(needle, from);
            if (found < 0) {
                return count;
            }
            count++;
            from = found + needle.length();
        }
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
            Double parsed = parseNumericLiteral(valueText);
            if (parsed != null) {
                constants.put(name, parsed);
            }
        }
        return constants;
    }

    private static Double parseNumericLiteral(String text) {
        String cleaned = text.trim();
        if (cleaned.endsWith("u") || cleaned.endsWith("U")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        if (cleaned.startsWith("0x") || cleaned.startsWith("0X")) {
            try {
                return (double) Long.parseLong(cleaned.substring(2), 16);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        try {
            return Double.parseDouble(cleaned);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static void checkShaderConstant(GameTestHelper helper, String fileName, Map<String, Double> constants,
            String name, double expected, double tolerance) {
        Double actual = constants.get(name);
        helper.assertTrue(actual != null, fileName + " is missing const " + name);
        helper.assertTrue(Math.abs(actual - expected) <= tolerance, fileName + " defines " + name + " = " + actual
                + " instead of Java value " + expected);
    }

    private static void checkFloatNear(GameTestHelper helper, String what, float actual, float expected,
            float tolerance) {
        helper.assertTrue(Math.abs(actual - expected) <= tolerance, what + " is " + actual + " instead of "
                + expected);
    }

    private static void checkNear(GameTestHelper helper, String what, double actual, double expected) {
        helper.assertTrue(Math.abs(actual - expected) <= TOLERANCE * Math.max(1.0, Math.abs(expected)), what + " is "
                + actual + " instead of " + expected);
    }
}
