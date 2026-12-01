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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the plain-Java math twin of far-field snowfall (SnowFarField) and its shared shader constants: shell bounds
 * and visibility clamping, exact near-to-far and inter-shell partition of unity, double-precision drift wrapping far
 * from the world origin, cell packing and conservative annulus culling, area-preserving LOD extinction equality, and
 * 3D SnowField to 2D FarHeights shelter crossfade.
 */
@GameTestHolder("frostedheart_weather")
@PrefixGameTestTemplate(false)
public final class SnowFarFieldGameTests {
    private static final double TOLERANCE = 1.0e-9;
    private static final Pattern GLSL_CONST_PATTERN = Pattern.compile(
            "^\\s*const\\s+(?:int|uint|float)\\s+([A-Z0-9_]+)\\s*=\\s*([^;]+);");

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void shellBoundsAndVisibilityClampingFollowAdaptiveTiers(GameTestHelper helper) {
        // Mild snow in tier-0 box 40 (halfSide 20): nominal 8 * 20 = 160 <= froxelRange 192:
        double mildExt = HeightFog.VISIBILITY_OPTICAL_DEPTH / 300.0;
        double mildRange = SnowFarField.maxRange(40.0, 192.0, mildExt, false);
        checkNear(helper, "mild snow max range", mildRange, 160.0);
        for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
            helper.assertTrue(SnowFarField.isShellActive(shell, 20.0, 4.0, mildRange),
                    "Mild snow shell " + shell + " should be active");
        }
        checkNear(helper, "tier-0 shell 0 inner", SnowFarField.shellInnerBound(0, 20.0, 4.0), 16.0);
        checkNear(helper, "tier-0 shell 0 outer", SnowFarField.shellOuterBound(0, 20.0, mildRange), 40.0);
        checkNear(helper, "tier-0 shell 1 outer", SnowFarField.shellOuterBound(1, 20.0, mildRange), 80.0);
        checkNear(helper, "tier-0 shell 2 outer", SnowFarField.shellOuterBound(2, 20.0, mildRange), 160.0);

        // Tight froxelRange clamps outer shell cleanly:
        double clampedRange = SnowFarField.maxRange(40.0, 64.0, mildExt, false);
        checkNear(helper, "froxel-clamped max range", clampedRange, 64.0);
        helper.assertTrue(SnowFarField.isShellActive(0, 20.0, 4.0, clampedRange), "Shell 0 active at range 64");
        helper.assertTrue(SnowFarField.isShellActive(1, 20.0, 4.0, clampedRange), "Shell 1 active at range 64");
        helper.assertTrue(!SnowFarField.isShellActive(2, 20.0, 4.0, clampedRange),
                "Shell 2 should be skipped when froxelRange = 64 < 4 * halfSide * 0.85");

        // Dense whiteout in tier-2 box 20 (halfSide 10, vis 20 -> cutoff ~31.9 blocks):
        double whiteoutExt = HeightFog.VISIBILITY_OPTICAL_DEPTH / 20.0;
        double openWhiteoutRange = SnowFarField.maxRange(20.0, 192.0, whiteoutExt, false);
        helper.assertTrue(openWhiteoutRange > 25.0 && openWhiteoutRange < 35.0,
                "Open whiteout range should clamp around 32 blocks, got " + openWhiteoutRange);
        helper.assertTrue(SnowFarField.isShellActive(0, 10.0, 3.0, openWhiteoutRange), "Whiteout shell 0 active");
        helper.assertTrue(SnowFarField.isShellActive(1, 10.0, 3.0, openWhiteoutRange), "Whiteout shell 1 active");
        helper.assertTrue(!SnowFarField.isShellActive(2, 10.0, 3.0, openWhiteoutRange),
                "Open whiteout should skip invisible shell 2");

        // Sheltered camera looking out a cave mouth gets SHELTERED_EYE_RANGE_MARGIN so distant storm stays visible:
        double shelteredWhiteoutRange = SnowFarField.maxRange(20.0, 192.0, whiteoutExt, true);
        checkNear(helper, "sheltered whiteout range reaches 8 * halfSide", shelteredWhiteoutRange, 80.0);
        helper.assertTrue(SnowFarField.isShellActive(2, 10.0, 3.0, shelteredWhiteoutRange),
                "Sheltered eye should keep shell 2 active up to 80 blocks");

        // Extreme opaque fog whose cutoff falls inside halfSide skips all far shells cleanly:
        double opaqueExt = HeightFog.VISIBILITY_OPTICAL_DEPTH / 4.0;
        checkNear(helper, "opaque cutoff inside near box", SnowFarField.maxRange(20.0, 192.0, opaqueExt, false), 0.0);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void shellWeightsPartitionUnityAcrossNearSeamAndInterShellFades(GameTestHelper helper) {
        double[] boxSides = {40.0, 28.0, 20.0};
        for (double boxSide : boxSides) {
            double halfSide = 0.5 * boxSide;
            double edgeFade = SnowFlakes.boxFadeWidth(boxSide, 4.0);
            double maxRange = 8.0 * halfSide;
            double outerFadeStart = maxRange * (1.0 - SnowFarField.INTER_SHELL_FADE_SHARE);

            // Partition of unity everywhere up to outerFadeStart:
            for (int step = 0; step <= 500; step++) {
                double dist = outerFadeStart * step / 500.0;
                double wNear = SnowFarField.nearBoxWeight(dist, halfSide, edgeFade);
                double w0 = SnowFarField.shellWeight(0, dist, halfSide, edgeFade, maxRange);
                double w1 = SnowFarField.shellWeight(1, dist, halfSide, edgeFade, maxRange);
                double w2 = SnowFarField.shellWeight(2, dist, halfSide, edgeFade, maxRange);
                double sum = wNear + w0 + w1 + w2;
                helper.assertTrue(Math.abs(sum - 1.0) < 1.0e-12,
                        "Partition of unity failed for box " + boxSide + " at d=" + dist + ": sum=" + sum);
                helper.assertTrue(wNear >= 0.0 && w0 >= 0.0 && w1 >= 0.0 && w2 >= 0.0,
                        "Negative shell weight at d=" + dist);
            }

            // Inside the near-to-far seam only near + shell 0 contribute and sum to 1:
            double seamMid = halfSide - 0.5 * edgeFade;
            double seamNear = SnowFarField.nearBoxWeight(seamMid, halfSide, edgeFade);
            double seamFar0 = SnowFarField.shellWeight(0, seamMid, halfSide, edgeFade, maxRange);
            checkNear(helper, "near seam midpoint weight", seamNear, 0.5);
            checkNear(helper, "shell 0 seam midpoint weight", seamFar0, 0.5);
            checkNear(helper, "shell 1 zero at near seam",
                    SnowFarField.shellWeight(1, seamMid, halfSide, edgeFade, maxRange), 0.0);

            // Inter-shell crossfades at 2 * halfSide and 4 * halfSide:
            double s01Mid = 2.0 * halfSide * (1.0 - 0.5 * SnowFarField.INTER_SHELL_FADE_SHARE);
            checkNear(helper, "shell 0 at 0->1 midpoint",
                    SnowFarField.shellWeight(0, s01Mid, halfSide, edgeFade, maxRange), 0.5);
            checkNear(helper, "shell 1 at 0->1 midpoint",
                    SnowFarField.shellWeight(1, s01Mid, halfSide, edgeFade, maxRange), 0.5);

            double s12Mid = 4.0 * halfSide * (1.0 - 0.5 * SnowFarField.INTER_SHELL_FADE_SHARE);
            checkNear(helper, "shell 1 at 1->2 midpoint",
                    SnowFarField.shellWeight(1, s12Mid, halfSide, edgeFade, maxRange), 0.5);
            checkNear(helper, "shell 2 at 1->2 midpoint",
                    SnowFarField.shellWeight(2, s12Mid, halfSide, edgeFade, maxRange), 0.5);

            // Outer boundary reaches exactly 0:
            checkNear(helper, "shell 2 zero at maxRange",
                    SnowFarField.shellWeight(2, maxRange, halfSide, edgeFade, maxRange), 0.0);
            checkNear(helper, "shell 0 turbulence full at seam",
                    SnowFarField.shell0TurbulenceFade(halfSide, halfSide), 1.0);
            checkNear(helper, "shell 0 turbulence zero at 2 * halfSide",
                    SnowFarField.shell0TurbulenceFade(2.0 * halfSide, halfSide), 0.0);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void doublePrecisionDriftWrapKeepsWorldPositionsAndCellIdsExact(GameTestHelper helper) {
        SnowFarField.DriftTracker tracker = new SnowFarField.DriftTracker();
        int[] baseIdBefore = new int[3];
        float[] originBefore = new float[3];
        int[] baseIdAfter = new int[3];
        float[] originAfter = new float[3];

        // Start far from the world origin (10 million blocks out) to test precision preservation:
        double camX = 10_000_000.25;
        double camY = 72.75;
        double camZ = -9_999_999.125;

        double windVelX = 7.5;
        double fallSpeed = 2.25;
        double windVelZ = -5.0;
        double dt = 0.05;

        // Track one permanent cell per cell size (4, 8, 16, 32) across wraps AND camera moves:
        int[] cellSizes = {4, 8, 16, 32};
        int[] trackedCellX = new int[cellSizes.length];
        int[] trackedCellY = new int[cellSizes.length];
        int[] trackedCellZ = new int[cellSizes.length];
        double[] expectedWorldX = new double[cellSizes.length];
        double[] expectedWorldY = new double[cellSizes.length];
        double[] expectedWorldZ = new double[cellSizes.length];
        double posUnitX = 0.37;
        double posUnitY = 0.61;
        double posUnitZ = 0.83;

        for (int index = 0; index < cellSizes.length; index++) {
            int cellSize = cellSizes[index];
            tracker.gridFrame(cellSize, camX, camY, camZ, baseIdBefore, originBefore);
            int localX = 2;
            int localY = -1;
            int localZ = 1;
            trackedCellX[index] = baseIdBefore[0] + localX;
            trackedCellY[index] = baseIdBefore[1] + localY;
            trackedCellZ[index] = baseIdBefore[2] + localZ;
            expectedWorldX[index] = camX + (localX + posUnitX) * cellSize + originBefore[0];
            expectedWorldY[index] = camY + (localY + posUnitY) * cellSize + originBefore[1];
            expectedWorldZ[index] = camZ + (localZ + posUnitZ) * cellSize + originBefore[2];
        }

        // Advance 600 steps (30 seconds -> 225 blocks drifted, wrapping 4-block ~56 times and 32-block ~7 times):
        for (int step = 0; step < 600; step++) {
            tracker.advance(dt, windVelX, fallSpeed, windVelZ);
            camX += 0.31;
            camY -= 0.07;
            camZ -= 0.23;
            for (int index = 0; index < cellSizes.length; index++) {
                int cellSize = cellSizes[index];
                expectedWorldX[index] += windVelX * dt;
                expectedWorldY[index] -= fallSpeed * dt;
                expectedWorldZ[index] += windVelZ * dt;

                // Drift fraction must stay strictly inside [0, cellSize):
                for (int axis = 0; axis < 3; axis++) {
                    double frac = tracker.driftFraction(cellSize, axis);
                    helper.assertTrue(frac >= 0.0 && frac < cellSize,
                            "Cell size " + cellSize + " axis " + axis + " drift fraction out of [0, " + cellSize
                                    + "): " + frac);
                }

                tracker.gridFrame(cellSize, camX, camY, camZ, baseIdAfter, originAfter);
                int localX = trackedCellX[index] - baseIdAfter[0];
                int localY = trackedCellY[index] - baseIdAfter[1];
                int localZ = trackedCellZ[index] - baseIdAfter[2];
                double actualWorldX = camX + (localX + posUnitX) * cellSize + originAfter[0];
                double actualWorldY = camY + (localY + posUnitY) * cellSize + originAfter[1];
                double actualWorldZ = camZ + (localZ + posUnitZ) * cellSize + originAfter[2];
                helper.assertTrue(Math.abs(actualWorldX - expectedWorldX[index]) < 1.0e-3,
                        "Drift wrap discontinuity X on cellSize " + cellSize + " step " + step + ": diff="
                                + (actualWorldX - expectedWorldX[index]));
                helper.assertTrue(Math.abs(actualWorldY - expectedWorldY[index]) < 1.0e-3,
                        "Drift wrap discontinuity Y on cellSize " + cellSize + " step " + step + ": diff="
                                + (actualWorldY - expectedWorldY[index]));
                helper.assertTrue(Math.abs(actualWorldZ - expectedWorldZ[index]) < 1.0e-3,
                        "Drift wrap discontinuity Z on cellSize " + cellSize + " step " + step + ": diff="
                                + (actualWorldZ - expectedWorldZ[index]));
            }
        }

        // Harmonic flutter wraps smoothly across FLUTTER_CYCLE_SECONDS for all harmonics {2, 3, 4}:
        double beforeWrap = SnowFarField.FLUTTER_CYCLE_SECONDS - 1.0e-5;
        double afterWrap = 1.0e-5;
        for (int harmonic : new int[]{2, 3, 4}) {
            double rate = harmonic * (2.0 * Math.PI / SnowFarField.FLUTTER_CYCLE_SECONDS);
            double cosDiff = Math.abs(Math.cos(rate * beforeWrap) - Math.cos(rate * afterWrap));
            double sinDiff = Math.abs(Math.sin(rate * beforeWrap) - Math.sin(rate * afterWrap));
            helper.assertTrue(cosDiff < 1.0e-3 && sinDiff < 1.0e-3,
                    "Harmonic " + harmonic + " flutter popped across wrap: cosDiff=" + cosDiff + " sinDiff="
                            + sinDiff);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void cellBatchPackingAndAnnulusCullingAreConservative(GameTestHelper helper) {
        int[] coords = {-127, -32, -1, 0, 1, 32, 127};
        for (int lx : coords) {
            for (int ly : new int[]{-127, 0, 127}) {
                for (int lz : new int[]{-64, 0, 64}) {
                    for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                        for (int batch : new int[]{0, 1, 15, SnowFarField.MAX_BATCHES_PER_CELL - 1}) {
                            for (int stream : new int[]{SnowFarField.DRIFT_STREAM_WIND,
                                    SnowFarField.DRIFT_STREAM_VERTICAL}) {
                                int key = SnowFarField.packCellBatchKey(lx, ly, lz, shell, batch, stream);
                                helper.assertTrue(SnowFarField.unpackLocalX(key) == lx,
                                        "unpackLocalX mismatch for " + lx);
                                helper.assertTrue(SnowFarField.unpackLocalY(key) == ly,
                                        "unpackLocalY mismatch for " + ly);
                                helper.assertTrue(SnowFarField.unpackLocalZ(key) == lz,
                                        "unpackLocalZ mismatch for " + lz);
                                helper.assertTrue(SnowFarField.unpackShell(key) == shell,
                                        "unpackShell mismatch for " + shell);
                                helper.assertTrue(SnowFarField.unpackBatchIndex(key) == batch,
                                        "unpackBatchIndex mismatch for " + batch);
                                helper.assertTrue(SnowFarField.unpackDriftStream(key) == stream,
                                        "unpackDriftStream mismatch for " + stream);
                            }
                        }
                    }
                }
            }
        }

        // Dual-stream wind/vertical cavity crossfade partitions unity cleanly and decorrelates hashes:
        for (double open : new double[]{0.0, 0.25, 0.5, 0.75, 1.0}) {
            double windW = SnowFarField.driftStreamWeight(SnowFarField.DRIFT_STREAM_WIND, true, open);
            double vertW = SnowFarField.driftStreamWeight(SnowFarField.DRIFT_STREAM_VERTICAL, true, open);
            checkNear(helper, "dual-stream partition at cavityOpen " + open, windW + vertW, 1.0);
            checkNear(helper, "wind stream weight at cavityOpen " + open, windW, open);
            checkNear(helper, "vertical stream weight at cavityOpen " + open, vertW, 1.0 - open);
        }
        checkNear(helper, "no cavity map wind weight",
                SnowFarField.driftStreamWeight(SnowFarField.DRIFT_STREAM_WIND, false, 0.0), 1.0);
        checkNear(helper, "no cavity map vertical weight",
                SnowFarField.driftStreamWeight(SnowFarField.DRIFT_STREAM_VERTICAL, false, 0.0), 0.0);
        checkNear(helper, "vertical fall speed without downdraft",
                SnowFarField.cavityVerticalFallSpeed(2.0, 8.0, 0.0), 2.0);
        checkNear(helper, "vertical fall speed with downdraft",
                SnowFarField.cavityVerticalFallSpeed(2.0, 10.0, 0.25),
                2.0 + 10.0 * 0.25 * (1.0 - SnowLee.CAVITY_WIND_FLOOR));
        helper.assertTrue(
                SnowFarField.flakeHash(5, 10, -3, 7, 0, SnowFarField.DRIFT_STREAM_WIND)
                        != SnowFarField.flakeHash(5, 10, -3, 7, 0, SnowFarField.DRIFT_STREAM_VERTICAL),
                "Wind and vertical drift streams must hash to distinct flake identities");

        // Conservative annulus culling: a cell completely inside inner bound or completely outside outer bound culls,
        // while any cell touching the padded annulus survives:
        double inner = 16.0;
        double outer = 40.0;
        double pad = 2.0;
        helper.assertTrue(SnowFarField.isCellOutsideShellAnnulus(-4.0, -4.0, -4.0, 8.0, pad, inner, outer),
                "Center cell [-4, 4] padded to [-6, 6] should cull inside inner=16");
        helper.assertTrue(!SnowFarField.isCellOutsideShellAnnulus(8.0, 0.0, 0.0, 8.0, pad, inner, outer),
                "Cell [8, 16] padded to [6, 18] crosses inner=16 and must survive");
        helper.assertTrue(!SnowFarField.isCellOutsideShellAnnulus(34.0, 0.0, 0.0, 8.0, pad, inner, outer),
                "Cell [34, 42] overlaps outer=40 and must survive");
        helper.assertTrue(SnowFarField.isCellOutsideShellAnnulus(43.0, 0.0, 0.0, 8.0, pad, inner, outer),
                "Cell [43, 51] padded to [41, 53] is strictly past outer=40 and must cull");

        // gridHalf stays strictly within signed 8-bit packed range even at max snowNearRadius = 32:
        for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
            double shellOuter = SnowFarField.shellOuterBound(shell, 32.0, 512.0);
            int half = SnowFarField.gridHalf(shellOuter, SnowFarField.CELL_SIZES[shell], 3.0);
            helper.assertTrue(half >= 1 && half < SnowFarField.CELL_COORD_BIAS,
                    "gridHalf out of packable bounds for shell " + shell + ": " + half);
        }

        // Per-cell turbulence pad matches seam peak inside halfSide, fades monotonically to 0 at 2 * halfSide, and
        // stays 0 for the vertical cavity stream and outer shells:
        double halfSide = 10.0;
        double flutter = 0.35;
        double swirl = 0.5;
        double turbStrength = 6.0;
        double basePad = Math.max(SnowFarField.CELL_BASE_PAD, SnowFarField.cellFlutterPad(flutter, swirl));
        double fullSeamPad = SnowFarField.cellPad(0, flutter, swirl, turbStrength);
        checkNear(helper, "wind shell 0 pad at seam",
                SnowFarField.cellPadAtDistance(0, SnowFarField.DRIFT_STREAM_WIND, halfSide, halfSide, flutter, swirl,
                        turbStrength),
                fullSeamPad);
        checkNear(helper, "wind shell 0 pad at outer boundary",
                SnowFarField.cellPadAtDistance(0, SnowFarField.DRIFT_STREAM_WIND, 2.0 * halfSide, halfSide, flutter,
                        swirl, turbStrength),
                basePad);
        double midPad = SnowFarField.cellPadAtDistance(0, SnowFarField.DRIFT_STREAM_WIND, 1.5 * halfSide, halfSide,
                flutter, swirl, turbStrength);
        helper.assertTrue(midPad > basePad && midPad < fullSeamPad,
                "Wind shell 0 pad at 1.5 * halfSide should lie strictly between basePad and seam pad: " + midPad);
        checkNear(helper, "vertical shell 0 pad has no turbulence",
                SnowFarField.cellPadAtDistance(0, SnowFarField.DRIFT_STREAM_VERTICAL, halfSide, halfSide, flutter,
                        swirl, turbStrength),
                basePad);
        checkNear(helper, "wind shell 1 pad has no turbulence",
                SnowFarField.cellPadAtDistance(1, SnowFarField.DRIFT_STREAM_WIND, halfSide, halfSide, flutter, swirl,
                        turbStrength),
                basePad);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void areaPreservingLodMatchesNearExtinctionAcrossAllWeatherRegimes(GameTestHelper helper) {
        SnowFarField.ShellLod lod = new SnowFarField.ShellLod();
        // Test light snow (box 40), standard snow (box 40), cold tier-1 (box 28), and heavy tier-2 blizzard (box 20):
        double[][] regimes = {
                {40.0, 0.004, 0.5, 0.08},
                {40.0, HeightFog.VISIBILITY_OPTICAL_DEPTH / 300.0, 0.5, 0.08},
                {28.0, HeightFog.VISIBILITY_OPTICAL_DEPTH / 140.0, 0.5, 0.055},
                {20.0, HeightFog.VISIBILITY_OPTICAL_DEPTH / 80.0, 0.5, 0.04}
        };
        for (double[] regime : regimes) {
            double boxSide = regime[0];
            double extinction = regime[1];
            double flakeShare = regime[2];
            double flakeSize = regime[3];
            double halfSide = 0.5 * boxSide;
            double edgeFade = SnowFlakes.boxFadeWidth(boxSide, 4.0);
            double drawnCount = SnowFlakes.drawnCount(extinction, flakeShare, flakeSize, boxSide);
            double nearDensity = drawnCount / (boxSide * boxSide * boxSide);
            double nearArea = SnowFlakes.meanArea(flakeSize);
            double nearExtinction = nearDensity * nearArea;
            double maxRange = SnowFarField.maxRange(boxSide, 192.0, extinction, false);

            for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                SnowFarField.computeShellLod(shell, nearDensity, flakeSize, halfSide, edgeFade, maxRange, lod);
                if (!SnowFarField.isShellActive(shell, halfSide, edgeFade, maxRange)) {
                    helper.assertTrue(lod.batchCount == 0, "Inactive shell should have batchCount 0");
                    continue;
                }
                int expectedCellSize = SnowFarField.cellSize(shell, boxSide);
                helper.assertTrue(lod.cellSize == expectedCellSize,
                        "Expected cellSize " + expectedCellSize + " for box " + boxSide + " shell " + shell
                                + ", got " + lod.cellSize);
                checkNear(helper, "true-perspective radiusScale box " + boxSide + " shell " + shell,
                        lod.radiusScale, 1.0);
                helper.assertTrue(lod.batchCount >= 1 && lod.batchCount <= SnowFarField.MAX_BATCHES_PER_CELL,
                        "batchCount out of bounds on shell " + shell + ": " + lod.batchCount);
                helper.assertTrue(lod.flakesPerCell > 0.0
                                && lod.flakesPerCell <= lod.batchCount * SnowFarField.BATCH_SIZE,
                        "flakesPerCell inconsistent with batchCount: " + lod.flakesPerCell);
                helper.assertTrue(lod.clusterEnergy >= 1.0
                                && lod.clusterEnergy <= SnowFarField.MAX_CLUSTER_ENERGIES[shell] + 1.0e-12,
                        "clusterEnergy out of gentle cap on shell " + shell + ": " + lod.clusterEnergy);
                double cellVol = Math.pow(lod.cellSize, 3.0);
                double farDensity = lod.flakesPerCell / cellVol;
                double farArea = SnowFlakes.meanArea(flakeSize * lod.radiusScale);
                double farExtinction = farDensity * farArea * lod.clusterEnergy;
                if (shell == 0) {
                    // Shell 0 keeps near-1:1 physical flake density even at the 131k blizzard cap:
                    helper.assertTrue(farDensity >= 0.95 * nearDensity,
                            "Shell 0 physical density dropped too far below near on box " + boxSide + ": "
                                    + farDensity + " vs " + nearDensity);
                }
                // When uncapped by MAX_CLUSTER_ENERGIES (e.g., Shell 0 or moderate Shell 1), extinction matches near:
                if (lod.clusterEnergy < SnowFarField.MAX_CLUSTER_ENERGIES[shell] - 1.0e-9) {
                    checkNear(helper, "uncapped extinction parity box " + boxSide + " shell " + shell,
                            farExtinction, nearExtinction);
                } else {
                    helper.assertTrue(farExtinction > 0.0 && farExtinction <= nearExtinction + 1.0e-12,
                            "Capped extinction should stay positive and not exceed near extinction");
                }
            }
        }

        // Effective peak alpha is exact linear at clusterEnergy == 1, continuous across 1, caps sub-pixel boost at
        // CLUSTER_ALPHA_CAP, and leaves resolved flakes (baseAlpha >= CLUSTER_ALPHA_CAP) unchanged:
        checkNear(helper, "linear peak alpha", SnowFarField.effectivePeakAlpha(0.5, 0.6, 0.4, 1.0), 0.12);
        double smallCluster = SnowFarField.effectivePeakAlpha(1.0, 0.05, 0.2, 2.0);
        checkNear(helper, "overlapping cluster alpha", smallCluster, 1.0 - Math.pow(1.0 - 0.01, 2.0));
        double atOne = SnowFarField.effectivePeakAlpha(1.0, 1.0, 0.8, 1.0);
        double justAboveOne = SnowFarField.effectivePeakAlpha(1.0, 1.0, 0.8, 1.0002);
        helper.assertTrue(Math.abs(justAboveOne - atOne) < 1.0e-3,
                "Cluster alpha should be continuous across clusterEnergy = 1: " + atOne + " vs " + justAboveOne);
        checkNear(helper, "sub-pixel boost caps at CLUSTER_ALPHA_CAP",
                SnowFarField.effectivePeakAlpha(1.0, 0.25, 1.0, 6.0), SnowFarField.CLUSTER_ALPHA_CAP);
        checkNear(helper, "resolved clump above cap keeps exact baseAlpha",
                SnowFarField.effectivePeakAlpha(0.75, 1.0, 0.8, 6.0), 0.75 * 0.8);
        checkNear(helper, "full-coverage seam flake keeps exact alpha",
                SnowFarField.effectivePeakAlpha(0.75, 1.0, 1.0, 2.0), 0.75);
        double heavyCluster = SnowFarField.effectivePeakAlpha(0.75, 1.0, 0.5, 10.0);
        checkNear(helper, "weight scales linearly outside sub-pixel cap",
                heavyCluster, 0.75 * SnowFarField.CLUSTER_ALPHA_CAP);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void shelterDecodingAndCrossfadeMatchSnowFieldAndFarHeights(GameTestHelper helper) {
        float[] table = new float[SnowFogWalk.TABLE_SIZE];
        for (double decay : new double[]{0.25, 1.5, 4.0, 4.3}) {
            SnowFogWalk.buildTable(decay, table);
            for (int distanceByte = 0; distanceByte < SnowFogWalk.TABLE_SIZE; distanceByte++) {
                double analytic = SnowFarField.fieldShelterShare(distanceByte, decay);
                double expected = table[distanceByte];
                if (expected < 0.0) {
                    helper.assertTrue(analytic < 0.0, "Byte " + distanceByte + " should decode negative (UNREAD)");
                } else {
                    helper.assertTrue(Math.abs(analytic - expected) < 1.0e-6,
                            "Analytic field share mismatch at byte " + distanceByte + " decay " + decay + ": "
                                    + analytic + " vs " + expected);
                }
            }
        }

        // Inside 56 blocks with full shownBox: pure SnowField share:
        checkNear(helper, "inside 56 blocks pure SnowField",
                SnowFarField.combinedShelterShare(32.0, 20.0, true, 1.0, 0.2, 1.0), 0.2);
        // Midpoint of 56..64 crossfade (60 blocks): exact 50/50 blend between SnowField and FarHeights:
        checkNear(helper, "at 60 blocks 50/50 crossfade",
                SnowFarField.combinedShelterShare(60.0, 20.0, true, 1.0, 0.2, 1.0), 0.6);
        // At and beyond 64 blocks: pure FarHeights:
        checkNear(helper, "at 64 blocks pure FarHeights",
                SnowFarField.combinedShelterShare(64.0, 20.0, true, 1.0, 0.2, 1.0), 1.0);
        checkNear(helper, "at 90 blocks pure FarHeights",
                SnowFarField.combinedShelterShare(90.0, 20.0, true, 1.0, 0.2, 0.0), 0.0);
        // Outside shownBox or UNREAD (-1): clean fallback to FarHeights:
        checkNear(helper, "outside shownBox falls back to FarHeights",
                SnowFarField.combinedShelterShare(30.0, -1.0, true, 1.0, 0.2, 1.0), 1.0);
        checkNear(helper, "UNREAD byte falls back to FarHeights",
                SnowFarField.combinedShelterShare(30.0, 20.0, true, 1.0, -1.0, 0.0), 0.0);
        // Approaching shownBox edge (shownEdgeDist = 3 -> (3 + 1) / 8 = 0.5):
        checkNear(helper, "shownBox edge crossfade",
                SnowFarField.combinedShelterShare(30.0, 3.0, true, 1.0, 0.2, 1.0), 0.6);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void stripAtlasTexelPackingAndDepthTileDimensions(GameTestHelper helper) {
        helper.assertTrue(SnowFarField.BATCH_TILE_WIDTH * SnowFarField.BATCH_TILE_HEIGHT == SnowFarField.BATCH_SIZE,
                "Batch tile area must equal BATCH_SIZE");
        helper.assertTrue(SnowFarField.STRIP_ATLAS_WIDTH == SnowFarField.TILES_PER_ROW * SnowFarField.BATCH_TILE_WIDTH,
                "Strip atlas width must equal tiles per row times batch tile width");
        helper.assertTrue(SnowFarField.STRIP_ATLAS_STRIPS == SnowFarField.CELL_TF_CAPACITY,
                "Strip atlas capacity must match Pass 1 CELL_TF_CAPACITY");

        // Every tile index maps 1-to-1 to a unique non-overlapping 8x4 tile and round-trips through 1-uint packing:
        int[] sampleTiles = {0, 1, 127, 128, 129, 512, 16384, 32768, 49152, SnowFarField.STRIP_ATLAS_STRIPS - 1};
        for (int tileIndex : sampleTiles) {
            int tileRow = tileIndex / SnowFarField.TILES_PER_ROW;
            int tileCol = tileIndex - tileRow * SnowFarField.TILES_PER_ROW;
            int baseX = tileCol * SnowFarField.BATCH_TILE_WIDTH;
            int baseY = tileRow * SnowFarField.BATCH_TILE_HEIGHT;
            helper.assertTrue(baseX + SnowFarField.BATCH_TILE_WIDTH <= SnowFarField.STRIP_ATLAS_WIDTH
                            && baseY + SnowFarField.BATCH_TILE_HEIGHT <= SnowFarField.STRIP_ATLAS_HEIGHT,
                    "Tile " + tileIndex + " falls outside the far-field atlas");
            for (int ly = 0; ly < SnowFarField.BATCH_TILE_HEIGHT; ly++) {
                for (int lx = 0; lx < SnowFarField.BATCH_TILE_WIDTH; lx++) {
                    int x = baseX + lx;
                    int y = baseY + ly;
                    int packed = SnowFarField.packVisibleTexel(x, y);
                    helper.assertTrue(SnowFarField.unpackVisibleTexelX(packed) == x,
                            "Unpacked x mismatch for tile " + tileIndex + " offset (" + lx + ", " + ly + ")");
                    helper.assertTrue(SnowFarField.unpackVisibleTexelY(packed) == y,
                            "Unpacked y mismatch for tile " + tileIndex + " offset (" + lx + ", " + ly + ")");
                }
            }
        }

        // Two-step and three-step 4x4 Hi-Z reductions must match ceil(n / 16) and ceil(n / 64) for every viewport size:
        helper.assertTrue(SnowFarField.depthQuarterDimension(1920) == 480
                        && SnowFarField.depthTileDimension(1920) == 120
                        && SnowFarField.depthCoarseDimension(1920) == 30,
                "1920px width should reduce to 480 quarter, 120 16x16 tiles, and 30 64x64 coarse tiles");
        helper.assertTrue(SnowFarField.depthQuarterDimension(1080) == 270
                        && SnowFarField.depthTileDimension(1080) == 68
                        && SnowFarField.depthCoarseDimension(1080) == 17,
                "1080px height should reduce to 270 quarter, 68 16x16 tiles, and 17 64x64 coarse tiles");
        for (int dimension = 1; dimension <= 4096; dimension++) {
            int quarter = SnowFarField.depthQuarterDimension(dimension);
            int twoStep = SnowFarField.depthQuarterDimension(quarter);
            int direct = SnowFarField.depthTileDimension(dimension);
            helper.assertTrue(twoStep == direct,
                    "Two-step 4x4 reduction " + twoStep + " differs from direct 16x16 tile count " + direct
                            + " for dimension " + dimension);
            int threeStep = SnowFarField.depthQuarterDimension(twoStep);
            int directCoarse = SnowFarField.depthCoarseDimension(dimension);
            helper.assertTrue(threeStep == directCoarse,
                    "Three-step 4x4 reduction " + threeStep + " differs from direct 64x64 tile count " + directCoarse
                            + " for dimension " + dimension);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void computeDispatchCountsAndShapeMetaPackingAreExact(GameTestHelper helper) {
        helper.assertTrue(SnowFarField.COMPUTE_GENERATE_GROUP_SIZE
                        == SnowFarField.BATCH_SIZE * SnowFarField.COMPUTE_BATCHES_PER_GROUP,
                "Compute generate group size must equal BATCH_SIZE * COMPUTE_BATCHES_PER_GROUP");
        helper.assertTrue(SnowFarField.COMPUTE_CONTROL_INTS * Integer.BYTES >= 96,
                "Compute control buffer must hold dispatch command, 4 draw commands and 4 counters");
        helper.assertTrue(SnowFarField.COMPUTE_DISPATCH_INDIRECT_OFFSET == 0L
                        && SnowFarField.COMPUTE_DOT_DRAW_OFFSET == 16L
                        && SnowFarField.COMPUTE_SHAPE_DRAW_OFFSET == 32L
                        && SnowFarField.COMPUTE_BEHIND_DOT_DRAW_OFFSET == 48L
                        && SnowFarField.COMPUTE_BEHIND_SHAPE_DRAW_OFFSET == 64L,
                "Compute indirect command offsets must match std430 FarControlBuffer layout");

        // Pass 1 cell cull group counts:
        helper.assertTrue(SnowFarField.computeCullGroupCount(0) == 0, "Zero cells need 0 groups");
        helper.assertTrue(SnowFarField.computeCullGroupCount(1) == 1, "1 cell needs 1 group");
        helper.assertTrue(SnowFarField.computeCullGroupCount(64) == 1, "64 cells need 1 group");
        helper.assertTrue(SnowFarField.computeCullGroupCount(65) == 2, "65 cells need 2 groups");
        helper.assertTrue(SnowFarField.computeCullGroupCount(3375) == 53, "15^3 cells need 53 groups");

        // Pass 2 generate group counts cap cleanly within OpenGL 4.3's 65535 minimum workgroup count:
        helper.assertTrue(SnowFarField.computeGenerateGroupCount(0) == 0, "Zero batches need 0 groups");
        helper.assertTrue(SnowFarField.computeGenerateGroupCount(1) == 1, "1 batch needs 1 group");
        helper.assertTrue(SnowFarField.computeGenerateGroupCount(2) == 1, "2 batches need 1 group");
        helper.assertTrue(SnowFarField.computeGenerateGroupCount(3) == 2, "3 batches need 2 groups");
        int maxGroups = SnowFarField.computeGenerateGroupCount(SnowFarField.CELL_TF_CAPACITY);
        helper.assertTrue(maxGroups == 32768 && maxGroups <= 65535,
                "Max Pass 2 groups must cap at 32768 <= 65535, got " + maxGroups);
        helper.assertTrue(SnowFarField.computeGenerateGroupCount(SnowFarField.CELL_TF_CAPACITY + 9999) == maxGroups,
                "Overflowing batch counts must clamp to maxGroups");

        // Shape metadata bit-packing round-trips all 48 shape indices, arbitrary 16-bit dotAlpha bits and weights:
        int[] halfPatterns = {0x0000, 0x1234, 0x3C00, 0x7BFF, 0xFFFF};
        double[] weights = {0.0, SnowFarField.COMPUTE_MIN_SHAPE_WEIGHT, 0.25, 0.5, 0.75, 1.0};
        for (int shapeIndex = 0; shapeIndex < SnowFlakes.SHAPE_COUNT; shapeIndex++) {
            for (int halfBits : halfPatterns) {
                for (double weight : weights) {
                    int packed = SnowFarField.packShapeMeta(halfBits, weight, shapeIndex);
                    helper.assertTrue(SnowFarField.unpackShapeDotAlphaBits(packed) == halfBits,
                            "dotAlpha bits corrupted for shape " + shapeIndex);
                    helper.assertTrue(SnowFarField.unpackShapeIndex(packed) == shapeIndex,
                            "shapeIndex mismatch for shape " + shapeIndex);
                    double unpackedWeight = SnowFarField.unpackShapeWeight(packed);
                    helper.assertTrue(Math.abs(unpackedWeight - weight) <= 0.5 / SnowFarField.COMPUTE_SHAPE_WEIGHT_MAX
                                    + 1.0e-12,
                            "shapeWeight quantization error too large: " + unpackedWeight + " vs " + weight);
                    if (weight >= SnowFarField.COMPUTE_MIN_SHAPE_WEIGHT) {
                        helper.assertTrue(unpackedWeight > 0.0,
                                "Weights at or above COMPUTE_MIN_SHAPE_WEIGHT must quantize positive");
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void farShaderConstantsMatchJavaDefinitions(GameTestHelper helper) {
        Map<String, Double> cullGlsl = parseShaderConstants(helper, "snow_far_cull.glsl");
        Map<String, Double> genGlsl = parseShaderConstants(helper, "snow_far_generate.glsl");
        Map<String, Double> compactGlsl = parseShaderConstants(helper, "snow_far_compact.glsl");
        Map<String, Double> drawGlsl = parseShaderConstants(helper, "snow_far_draw.glsl");
        Map<String, Double> nearLookGlsl = parseShaderConstants(helper, "snow_flake_look.fsh");
        Map<String, Double> fogInjectGlsl = parseShaderConstants(helper, "weather_fog_inject.fsh");
        Map<String, Double> computeCullGlsl = parseShaderConstants(helper, "snow_far_cull.comp");
        Map<String, Double> computeGenGlsl = parseShaderConstants(helper, "snow_far_generate.comp");
        Map<String, Double> drawIndirectGlsl = parseShaderConstants(helper, "snow_far_draw_indirect.glsl");
        if (cullGlsl == null || genGlsl == null || compactGlsl == null || drawGlsl == null || nearLookGlsl == null
                || fogInjectGlsl == null || computeCullGlsl == null || computeGenGlsl == null
                || drawIndirectGlsl == null) {
            return;
        }

        // snow_far_cull.glsl:
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_MAX_BATCHES_PER_CELL",
                SnowFarField.MAX_BATCHES_PER_CELL, 0.0);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_CELL_COORD_BIAS",
                SnowFarField.CELL_COORD_BIAS, 0.0);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_CAVITY_CULL_SAMPLES",
                SnowFarField.CAVITY_CULL_SAMPLES, 0.0);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_CAVITY_MAP_SIZE",
                SnowLee.CAVITY_MAP_SIZE, 0.0);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_HEIGHTS_SIZE", FarHeights.SIZE, 0.0);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_HEIGHTS_MASK", FarHeights.SIZE - 1, 0.0);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_UNKNOWN_HEIGHT", FarHeights.UNKNOWN, 0.0);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_NO_HEIGHT_THRESHOLD",
                SnowLee.NO_HEIGHT_THRESHOLD, 0.0);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_NEAREST_W", SnowFarField.NEAREST_W, 1.0e-6);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_LEAST_RADIUS_PIXELS",
                SnowFarField.LEAST_RADIUS_PIXELS, 1.0e-6);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_SPRITE_REACH",
                SnowFarField.SPRITE_REACH, 1.0e-6);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_CELL_BASE_PAD",
                SnowFarField.CELL_BASE_PAD, 1.0e-6);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_COARSE_DEPTH_TILE_SHIFT",
                SnowFarField.COARSE_DEPTH_TILE_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_CULL_DEPTH_TILE_MAX_COUNT",
                SnowFarField.CULL_DEPTH_TILE_MAX_COUNT, 0.0);
        checkShaderConstant(helper, "snow_far_cull.glsl", cullGlsl, "FAR_DEPTH_CULL_MARGIN",
                SnowFarField.DEPTH_CULL_MARGIN, 1.0e-9);

        // snow_far_generate.glsl:
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_SHELL_COUNT",
                SnowFarField.SHELL_COUNT, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_BATCH_SIZE",
                SnowFarField.BATCH_SIZE, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_CELL_COORD_BIAS",
                SnowFarField.CELL_COORD_BIAS, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_INTER_SHELL_FADE_SHARE",
                SnowFarField.INTER_SHELL_FADE_SHARE, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_FIELD_RADIUS",
                SnowFarField.FIELD_RADIUS, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_FIELD_CROSSFADE_WIDTH",
                SnowFarField.FIELD_CROSSFADE_WIDTH, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_FIELD_CAP", SnowField.CAP, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_FIELD_UNREAD", SnowField.UNREAD, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_FLUTTER_CYCLE_SECONDS",
                SnowFarField.FLUTTER_CYCLE_SECONDS, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_TURBULENCE_DISP_SECONDS",
                SnowFarField.TURBULENCE_DISP_SECONDS, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_TURBULENCE_MAX_DISP",
                SnowFarField.TURBULENCE_MAX_DISP, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_TURBULENCE_PEAK_FACTOR",
                SnowFarField.TURBULENCE_PEAK_FACTOR, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_NEAREST_W",
                SnowFarField.NEAREST_W, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_LEAST_RADIUS_PIXELS",
                SnowFarField.LEAST_RADIUS_PIXELS, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_SPRITE_REACH",
                SnowFarField.SPRITE_REACH, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_CLUSTER_SATURATION_THRESHOLD",
                SnowFarField.CLUSTER_SATURATION_THRESHOLD, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_CLUSTER_ALPHA_CAP",
                SnowFarField.CLUSTER_ALPHA_CAP, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_DRAW_SHAPE_STRIDE",
                SnowFarField.DRAW_SHAPE_STRIDE, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_STRIP_ATLAS_WIDTH",
                SnowFarField.STRIP_ATLAS_WIDTH, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_STRIP_ATLAS_HEIGHT",
                SnowFarField.STRIP_ATLAS_HEIGHT, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_BATCH_TILE_WIDTH",
                SnowFarField.BATCH_TILE_WIDTH, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_BATCH_TILE_HEIGHT",
                SnowFarField.BATCH_TILE_HEIGHT, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_TILES_PER_ROW",
                SnowFarField.TILES_PER_ROW, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_STRIP_ATLAS_STRIPS",
                SnowFarField.STRIP_ATLAS_STRIPS, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_SHAPE_REACH",
                SnowFlakes.SHAPE_REACH, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_LONGEST_SHAPE_STREAK",
                SnowFlakes.LONGEST_SHAPE_STREAK, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_DEPTH_TILE_SHIFT",
                SnowFarField.DEPTH_TILE_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_DEPTH_TILE_MAX_COUNT",
                SnowFarField.DEPTH_TILE_MAX_COUNT, 0.0);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_DEPTH_CULL_MARGIN",
                SnowFarField.DEPTH_CULL_MARGIN, 1.0e-9);
        checkShaderConstant(helper, "snow_far_generate.glsl", genGlsl, "FAR_VISIBLE_CONTRAST_THRESHOLD",
                SnowFarField.VISIBLE_CONTRAST_THRESHOLD, 1.0e-9);

        // snow_far_compact.glsl:
        checkShaderConstant(helper, "snow_far_compact.glsl", compactGlsl, "FAR_BATCH_TILE_WIDTH",
                SnowFarField.BATCH_TILE_WIDTH, 0.0);
        checkShaderConstant(helper, "snow_far_compact.glsl", compactGlsl, "FAR_BATCH_TILE_HEIGHT",
                SnowFarField.BATCH_TILE_HEIGHT, 0.0);
        checkShaderConstant(helper, "snow_far_compact.glsl", compactGlsl, "FAR_TILES_PER_ROW",
                SnowFarField.TILES_PER_ROW, 0.0);
        checkShaderConstant(helper, "snow_far_compact.glsl", compactGlsl, "FAR_STRIP_ATLAS_STRIPS",
                SnowFarField.STRIP_ATLAS_STRIPS, 0.0);
        checkShaderConstant(helper, "snow_far_compact.glsl", compactGlsl, "FAR_TEXEL_Y_SHIFT",
                SnowFarField.TEXEL_Y_SHIFT, 0.0);

        // snow_far_draw.glsl:
        checkShaderConstant(helper, "snow_far_draw.glsl", drawGlsl, "FAR_LEAST_RADIUS_PIXELS",
                SnowFarField.LEAST_RADIUS_PIXELS, 1.0e-6);
        checkShaderConstant(helper, "snow_far_draw.glsl", drawGlsl, "FAR_SPRITE_REACH",
                SnowFarField.SPRITE_REACH, 1.0e-6);
        checkShaderConstant(helper, "snow_far_draw.glsl", drawGlsl, "FAR_PROFILE_INNER",
                SnowFarField.PROFILE_INNER, 1.0e-6);
        checkShaderConstant(helper, "snow_far_draw.glsl", drawGlsl, "FAR_PROFILE_OUTER",
                SnowFarField.PROFILE_OUTER, 1.0e-6);
        checkShaderConstant(helper, "snow_far_draw.glsl", drawGlsl, "FAR_DRAW_SHAPE_STRIDE",
                SnowFarField.DRAW_SHAPE_STRIDE, 0.0);
        checkShaderConstant(helper, "snow_far_draw.glsl", drawGlsl, "FAR_SHAPE_SIZE", SnowFlakes.SHAPE_SIZE, 0.0);
        checkShaderConstant(helper, "snow_far_draw.glsl", drawGlsl, "FAR_SHAPE_REACH", SnowFlakes.SHAPE_REACH, 1.0e-6);
        checkShaderConstant(helper, "snow_far_draw.glsl", drawGlsl, "FAR_TEXEL_Y_SHIFT",
                SnowFarField.TEXEL_Y_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_far_draw.glsl", drawGlsl, "FAR_TEXEL_X_MASK",
                SnowFarField.TEXEL_X_MASK, 0.0);

        // snow_flake_look.fsh:
        checkShaderConstant(helper, "snow_flake_look.fsh", nearLookGlsl, "SNOW_DEPTH_TILE_SHIFT",
                SnowFarField.DEPTH_TILE_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_flake_look.fsh", nearLookGlsl, "SNOW_DEPTH_TILE_MAX_COUNT",
                SnowFarField.DEPTH_TILE_MAX_COUNT, 0.0);
        checkShaderConstant(helper, "snow_flake_look.fsh", nearLookGlsl, "SNOW_DEPTH_CULL_MARGIN",
                SnowFarField.DEPTH_CULL_MARGIN, 1.0e-9);

        // weather_fog_inject.fsh:
        checkShaderConstant(helper, "weather_fog_inject.fsh", fogInjectGlsl, "FOG_DEPTH_TILE_SHIFT",
                SnowFarField.DEPTH_TILE_SHIFT, 0.0);

        String farCompactSource = readShaderSource(helper, "snow_far_compact.glsl");
        String farDrawSource = readShaderSource(helper, "snow_far_draw.glsl");
        if (farCompactSource == null || farDrawSource == null) {
            return;
        }
        helper.assertTrue(farCompactSource.contains("layout(points, max_vertices = 32) out;"),
                "snow_far_compact.glsl is missing 32-vertex point compaction output");
        helper.assertTrue(farCompactSource.contains("flat out uint farVisibleTexel;"),
                "snow_far_compact.glsl is missing farVisibleTexel transform feedback output");
        helper.assertTrue(farDrawSource.contains("in uint farVisibleTexel;"),
                "snow_far_draw.glsl is missing compacted farVisibleTexel input");
        helper.assertTrue(farDrawSource.contains("layout(triangle_strip, max_vertices = 4) out;"),
                "snow_far_draw.glsl is missing 4-vertex quad expansion geometry stage");
        helper.assertTrue(!farDrawSource.contains("depthTiles"),
                "snow_far_draw.glsl should not sample depthTiles after Pass 2A culling");

        // snow_far_cull.comp:
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_MAX_BATCHES_PER_CELL",
                SnowFarField.MAX_BATCHES_PER_CELL, 0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_CELL_COORD_BIAS",
                SnowFarField.CELL_COORD_BIAS, 0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_CAVITY_CULL_SAMPLES",
                SnowFarField.CAVITY_CULL_SAMPLES, 0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_CAVITY_MAP_SIZE",
                SnowLee.CAVITY_MAP_SIZE, 0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_HEIGHTS_SIZE", FarHeights.SIZE, 0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_HEIGHTS_MASK", FarHeights.SIZE - 1,
                0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_UNKNOWN_HEIGHT", FarHeights.UNKNOWN,
                0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_NO_HEIGHT_THRESHOLD",
                SnowLee.NO_HEIGHT_THRESHOLD, 0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_NEAREST_W", SnowFarField.NEAREST_W,
                1.0e-6);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_LEAST_RADIUS_PIXELS",
                SnowFarField.LEAST_RADIUS_PIXELS, 1.0e-6);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_SPRITE_REACH",
                SnowFarField.SPRITE_REACH, 1.0e-6);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_CELL_BASE_PAD",
                SnowFarField.CELL_BASE_PAD, 1.0e-6);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_COARSE_DEPTH_TILE_SHIFT",
                SnowFarField.COARSE_DEPTH_TILE_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_CULL_DEPTH_TILE_MAX_COUNT",
                SnowFarField.CULL_DEPTH_TILE_MAX_COUNT, 0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_DEPTH_CULL_MARGIN",
                SnowFarField.DEPTH_CULL_MARGIN, 1.0e-9);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_CELL_CAPACITY",
                SnowFarField.CELL_TF_CAPACITY, 0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_COMPUTE_CULL_GROUP_SIZE",
                SnowFarField.COMPUTE_CULL_GROUP_SIZE, 0.0);
        checkShaderConstant(helper, "snow_far_cull.comp", computeCullGlsl, "FAR_COMPUTE_BATCHES_PER_GROUP",
                SnowFarField.COMPUTE_BATCHES_PER_GROUP, 0.0);

        // snow_far_generate.comp:
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_SHELL_COUNT",
                SnowFarField.SHELL_COUNT, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_BATCH_SIZE",
                SnowFarField.BATCH_SIZE, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_CELL_COORD_BIAS",
                SnowFarField.CELL_COORD_BIAS, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_CELL_CAPACITY",
                SnowFarField.CELL_TF_CAPACITY, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_VISIBLE_CAPACITY",
                SnowFarField.VISIBLE_TF_CAPACITY, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_SHAPE_CAPACITY",
                SnowFarField.COMPUTE_SHAPE_CAPACITY, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_COMPUTE_GENERATE_GROUP_SIZE",
                SnowFarField.COMPUTE_GENERATE_GROUP_SIZE, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_QUAD_VERTICES",
                SnowFarField.COMPUTE_QUAD_VERTICES, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_SHAPE_WEIGHT_MAX",
                SnowFarField.COMPUTE_SHAPE_WEIGHT_MAX, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_SHAPE_WEIGHT_SHIFT",
                SnowFarField.COMPUTE_SHAPE_WEIGHT_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_SHAPE_INDEX_SHIFT",
                SnowFarField.COMPUTE_SHAPE_INDEX_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_INTER_SHELL_FADE_SHARE",
                SnowFarField.INTER_SHELL_FADE_SHARE, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_FIELD_RADIUS",
                SnowFarField.FIELD_RADIUS, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_FIELD_CROSSFADE_WIDTH",
                SnowFarField.FIELD_CROSSFADE_WIDTH, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_FIELD_CAP", SnowField.CAP, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_FIELD_UNREAD", SnowField.UNREAD,
                0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_FLUTTER_CYCLE_SECONDS",
                SnowFarField.FLUTTER_CYCLE_SECONDS, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_TURBULENCE_DISP_SECONDS",
                SnowFarField.TURBULENCE_DISP_SECONDS, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_TURBULENCE_MAX_DISP",
                SnowFarField.TURBULENCE_MAX_DISP, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_TURBULENCE_PEAK_FACTOR",
                SnowFarField.TURBULENCE_PEAK_FACTOR, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_NEAREST_W", SnowFarField.NEAREST_W,
                1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_LEAST_RADIUS_PIXELS",
                SnowFarField.LEAST_RADIUS_PIXELS, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_SPRITE_REACH",
                SnowFarField.SPRITE_REACH, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_CLUSTER_SATURATION_THRESHOLD",
                SnowFarField.CLUSTER_SATURATION_THRESHOLD, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_CLUSTER_ALPHA_CAP",
                SnowFarField.CLUSTER_ALPHA_CAP, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_SHAPE_REACH",
                SnowFlakes.SHAPE_REACH, 1.0e-6);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_LONGEST_SHAPE_STREAK",
                SnowFlakes.LONGEST_SHAPE_STREAK, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_DEPTH_TILE_SHIFT",
                SnowFarField.DEPTH_TILE_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_DEPTH_TILE_MAX_COUNT",
                SnowFarField.DEPTH_TILE_MAX_COUNT, 0.0);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_DEPTH_CULL_MARGIN",
                SnowFarField.DEPTH_CULL_MARGIN, 1.0e-9);
        checkShaderConstant(helper, "snow_far_generate.comp", computeGenGlsl, "FAR_VISIBLE_CONTRAST_THRESHOLD",
                SnowFarField.VISIBLE_CONTRAST_THRESHOLD, 1.0e-9);

        // snow_far_draw_indirect.glsl:
        checkShaderConstant(helper, "snow_far_draw_indirect.glsl", drawIndirectGlsl, "FAR_SPRITE_REACH",
                SnowFarField.SPRITE_REACH, 1.0e-6);
        checkShaderConstant(helper, "snow_far_draw_indirect.glsl", drawIndirectGlsl, "FAR_PROFILE_INNER",
                SnowFarField.PROFILE_INNER, 1.0e-6);
        checkShaderConstant(helper, "snow_far_draw_indirect.glsl", drawIndirectGlsl, "FAR_PROFILE_OUTER",
                SnowFarField.PROFILE_OUTER, 1.0e-6);
        checkShaderConstant(helper, "snow_far_draw_indirect.glsl", drawIndirectGlsl, "FAR_SHAPE_SIZE",
                SnowFlakes.SHAPE_SIZE, 0.0);
        checkShaderConstant(helper, "snow_far_draw_indirect.glsl", drawIndirectGlsl, "FAR_SHAPE_REACH",
                SnowFlakes.SHAPE_REACH, 1.0e-6);
        checkShaderConstant(helper, "snow_far_draw_indirect.glsl", drawIndirectGlsl, "FAR_QUAD_VERTICES",
                SnowFarField.COMPUTE_QUAD_VERTICES, 0.0);
        checkShaderConstant(helper, "snow_far_draw_indirect.glsl", drawIndirectGlsl, "FAR_SHAPE_WEIGHT_MAX",
                SnowFarField.COMPUTE_SHAPE_WEIGHT_MAX, 0.0);
        checkShaderConstant(helper, "snow_far_draw_indirect.glsl", drawIndirectGlsl, "FAR_SHAPE_WEIGHT_SHIFT",
                SnowFarField.COMPUTE_SHAPE_WEIGHT_SHIFT, 0.0);
        checkShaderConstant(helper, "snow_far_draw_indirect.glsl", drawIndirectGlsl, "FAR_SHAPE_INDEX_SHIFT",
                SnowFarField.COMPUTE_SHAPE_INDEX_SHIFT, 0.0);

        String computeCullSource = readShaderSource(helper, "snow_far_cull.comp");
        String computeGenSource = readShaderSource(helper, "snow_far_generate.comp");
        String drawIndirectSource = readShaderSource(helper, "snow_far_draw_indirect.glsl");
        if (computeCullSource == null || computeGenSource == null || drawIndirectSource == null) {
            return;
        }
        helper.assertTrue(computeCullSource.contains("layout(local_size_x = 64, local_size_y = 1, local_size_z = 1) in;"),
                "snow_far_cull.comp must use a 64-thread workgroup");
        helper.assertTrue(computeGenSource.contains("layout(local_size_x = 64, local_size_y = 1, local_size_z = 1) in;"),
                "snow_far_generate.comp must use a 64-thread workgroup");
        helper.assertTrue(!drawIndirectSource.contains("GEOMETRY_SHADER"),
                "snow_far_draw_indirect.glsl must not use a geometry shader");
        helper.assertTrue(!drawIndirectSource.contains("depthTiles"),
                "snow_far_draw_indirect.glsl should not sample depthTiles after compute Pass 2 culling");

        helper.succeed();
    }

    private static String readShaderSource(GameTestHelper helper, String shaderFile) {
        String resourcePath = "/assets/frostedheart/shaders/" + shaderFile;
        try (InputStream stream = SnowFarField.class.getResourceAsStream(resourcePath)) {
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

    private static void checkNear(GameTestHelper helper, String what, double actual, double expected) {
        helper.assertTrue(Math.abs(actual - expected) <= TOLERANCE * Math.max(1.0, Math.abs(expected)),
                what + " is " + actual + " instead of " + expected);
    }
}
