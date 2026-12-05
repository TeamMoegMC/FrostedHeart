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
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

import java.util.Locale;

/**
 * Checks the baked 3D divergence-free turbulence velocity field (SnowTurbulence) for periodicity, divergence,
 * spectral band, normalization, seed determinism, rotation orthogonality, and large-coordinate drift precision,
 * and simulates 30 s of near-box flake motion (standing and walking, with snowInertia 0 and 1) to verify that
 * flakes do not trap or pile up unevenly.
 */
@GameTestHolder("frostedheart_weather")
@PrefixGameTestTemplate(false)
public final class SnowTurbulenceGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();

    @GameTest(template = "phase0a_empty", timeoutTicks = 120)
    public static void turbulenceFieldIsPeriodicDivergenceFreeBandLimitedAndDeterministic(GameTestHelper helper) {
        long startNanos = System.nanoTime();
        SnowTurbulence field = SnowTurbulence.generate(SnowTurbulence.DEFAULT_SEED);
        double elapsedMillis = (System.nanoTime() - startNanos) * 1.0e-6;
        LOGGER.info("SnowTurbulence 64^3 baked in {} ms", String.format(Locale.ROOT, "%.1f", elapsedMillis));
        helper.assertTrue(elapsedMillis < 2000.0,
                "SnowTurbulence bake took " + elapsedMillis + " ms, exceeding 2000 ms");

        // Determinism by seed and distinctness across seeds:
        SnowTurbulence repeat = SnowTurbulence.generate(SnowTurbulence.DEFAULT_SEED);
        SnowTurbulence other = SnowTurbulence.generate(SnowTurbulence.DEFAULT_SEED + 1L);
        float[] rgbaA = field.rgba();
        float[] rgbaB = repeat.rgba();
        float[] rgbaOther = other.rgba();
        boolean otherDiffers = false;
        for (int index = 0; index < rgbaA.length; index++) {
            if (rgbaA[index] != rgbaB[index]) {
                helper.fail("SnowTurbulence differed at index " + index + " for identical seed");
                return;
            }
            if (Math.abs(rgbaA[index] - rgbaOther[index]) > 1.0e-3F) {
                otherDiffers = true;
            }
        }
        helper.assertTrue(otherDiffers, "SnowTurbulence did not change when the seed changed");

        // Zero mean and unit RMS per axis:
        for (int axis = 0; axis < 3; axis++) {
            double mean = field.axisMean(axis);
            double rms = field.axisRms(axis);
            helper.assertTrue(Math.abs(mean) < 1.0e-4, "axis " + axis + " mean was " + mean + ", expected near 0");
            helper.assertTrue(Math.abs(rms - 1.0) < 1.0e-4, "axis " + axis + " RMS was " + rms + ", expected 1.0");
        }

        // Exact central-difference divergence-free property in float32 and after FP16 quantization:
        double divRatio = field.centralDifferenceDivergenceRatio();
        double halfDivRatio = halfPrecisionDivergenceRatio(field);
        LOGGER.info("SnowTurbulence divergence ratio: float32={}, float16={}",
                String.format(Locale.ROOT, "%.2e", divRatio), String.format(Locale.ROOT, "%.2e", halfDivRatio));
        helper.assertTrue(divRatio < 1.0e-5, "float32 divergence ratio was " + divRatio + ", expected < 1e-5");
        helper.assertTrue(halfDivRatio < 0.01, "float16 divergence ratio was " + halfDivRatio + ", expected < 0.01");

        // Periodicity across all three faces:
        double[] sampleA = new double[3];
        double[] sampleB = new double[3];
        double[][] coords = {{0.0, 0.25, 0.75}, {0.13, 0.0, 0.42}, {0.61, 0.89, 0.0}, {0.9999, 0.37, 0.51}};
        for (double[] coord : coords) {
            field.sampleTrilinear(coord[0], coord[1], coord[2], sampleA);
            field.sampleTrilinear(coord[0] + 1.0, coord[1] - 2.0, coord[2] + 3.0, sampleB);
            for (int axis = 0; axis < 3; axis++) {
                helper.assertTrue(Math.abs(sampleA[axis] - sampleB[axis]) < 1.0e-9,
                        "trilinear wrap mismatch on axis " + axis + ": " + sampleA[axis] + " vs " + sampleB[axis]);
            }
        }

        // Proper rotation R in SO(3): R^T R = I and det(R) = +1:
        double[][] rot = {
                {SnowTurbulence.ROTATION_00, SnowTurbulence.ROTATION_01, SnowTurbulence.ROTATION_02},
                {SnowTurbulence.ROTATION_10, SnowTurbulence.ROTATION_11, SnowTurbulence.ROTATION_12},
                {SnowTurbulence.ROTATION_20, SnowTurbulence.ROTATION_21, SnowTurbulence.ROTATION_22}
        };
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                double dot = rot[0][i] * rot[0][j] + rot[1][i] * rot[1][j] + rot[2][i] * rot[2][j];
                double expected = i == j ? 1.0 : 0.0;
                helper.assertTrue(Math.abs(dot - expected) < 1.0e-12,
                        "R^T R (" + i + ", " + j + ") was " + dot + " instead of " + expected);
            }
        }
        double det = rot[0][0] * (rot[1][1] * rot[2][2] - rot[1][2] * rot[2][1])
                - rot[0][1] * (rot[1][0] * rot[2][2] - rot[1][2] * rot[2][0])
                + rot[0][2] * (rot[1][0] * rot[2][1] - rot[1][1] * rot[2][0]);
        helper.assertTrue(Math.abs(det - 1.0) < 1.0e-12, "det(R) was " + det + " instead of +1");

        // 3D FFT spectral check: virtually all energy lies inside [MIN_WAVE_NUMBER, MAX_WAVE_NUMBER], with low-k
        // carrying more energy than high-k:
        double[] spectral = measureSpectralEnergy(field);
        double inBandShare = spectral[0];
        double lowBandEnergy = spectral[1];
        double highBandEnergy = spectral[2];
        LOGGER.info("SnowTurbulence spectrum: inBandShare={}, lowK={}, highK={}",
                String.format(Locale.ROOT, "%.6f", inBandShare),
                String.format(Locale.ROOT, "%.4f", lowBandEnergy),
                String.format(Locale.ROOT, "%.4f", highBandEnergy));
        helper.assertTrue(inBandShare > 0.9999,
                "in-band spectral energy share was " + inBandShare + ", expected > 0.9999");
        helper.assertTrue(lowBandEnergy > highBandEnergy,
                "low-k energy (" + lowBandEnergy + ") did not exceed high-k energy (" + highBandEnergy + ")");

        // Two-scale helper, scale clamping, strength formula, and large-coordinate DriftTracker precision:
        helper.assertTrue(SnowTurbulence.clampScale(0.25) == 1.0, "clampScale(0.25) was not 1.0");
        helper.assertTrue(SnowTurbulence.clampScale(Double.NaN) == 1.0, "clampScale(NaN) was not 1.0");
        helper.assertTrue(SnowTurbulence.clampScale(2.5) == 2.5, "clampScale(2.5) was not 2.5");
        helper.assertTrue(SnowTurbulence.strength(0.0, 5.0) == 0.0, "strength(0, 5) was not 0");
        helper.assertTrue(Math.abs(SnowTurbulence.strength(0.8, 3.0) - 2.4) < 1.0e-12,
                "strength(0.8, 3.0) was not 2.4");

        double[] scratch1 = new double[3];
        double[] scratch2 = new double[3];
        double[] out = new double[3];
        field.sampleTwoScale(0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 5.0, -3.0, 7.0, 1.0, 0.0, scratch1, scratch2, out);
        helper.assertTrue(out[0] == 0.0 && out[1] == 0.0 && out[2] == 0.0,
                "sampleTwoScale at strength 0 was non-zero");

        SnowTurbulence.DriftTracker tracker = new SnowTurbulence.DriftTracker();
        tracker.advance(0.5, 4.0, 0.35, 1.0);
        float[] uv1A = new float[3];
        float[] uv1B = new float[3];
        float[] uv2A = new float[3];
        float[] uv2B = new float[3];
        double baseCoord = 1.0e7;
        tracker.primaryEyeUv(baseCoord, 64.0, -baseCoord, 1.0, uv1A);
        tracker.primaryEyeUv(baseCoord + 1.0, 64.0, -baseCoord, 1.0, uv1B);
        tracker.secondaryEyeUv(baseCoord, 64.0, -baseCoord, 1.0, uv2A);
        tracker.secondaryEyeUv(baseCoord + 1.0, 64.0, -baseCoord, 1.0, uv2B);
        for (int axis = 0; axis < 3; axis++) {
            helper.assertTrue(uv1A[axis] >= 0.0F && uv1A[axis] < 1.0F && uv2A[axis] >= 0.0F && uv2A[axis] < 1.0F,
                    "DriftTracker UV out of [0, 1) on axis " + axis);
        }
        double deltaUv1 = uv1B[0] - uv1A[0];
        if (deltaUv1 < -0.5) {
            deltaUv1 += 1.0;
        }
        helper.assertTrue(Math.abs(deltaUv1 - 1.0 / SnowTurbulence.PRIMARY_TILE_BLOCKS) < 1.0e-5,
                "DriftTracker lost precision at 1e7: deltaUv1 = " + deltaUv1);

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 240)
    public static void turbulentFlakeDensityTwinStaysTrapFreeStandingAndWalking(GameTestHelper helper) {
        SnowTurbulence field = SnowTurbulence.generate(SnowTurbulence.DEFAULT_SEED);
        double[][] cases = {
                // inertiaScale, camVelX, camVelY, camVelZ
                {0.0, 0.0, 0.0, 0.0},
                {0.0, 4.3, 0.0, -1.5},
                {1.0, 0.0, 0.0, 0.0},
                {1.0, 4.3, 0.0, -1.5}
        };
        String[] labels = {
                "standing inertia=0",
                "walking inertia=0",
                "standing inertia=1",
                "walking inertia=1"
        };
        for (int caseIndex = 0; caseIndex < cases.length; caseIndex++) {
            double inertiaScale = cases[caseIndex][0];
            double[] stats = simulateTurbulentBox(field, inertiaScale, cases[caseIndex][1], cases[caseIndex][2],
                    cases[caseIndex][3]);
            double finalMin = stats[0];
            double finalMax = stats[1];
            double meanMin = stats[2];
            double meanMax = stats[3];
            double exitedShare = stats[4];
            LOGGER.info("Turbulence 30s twin ({}): finalMin={}, finalMax={}, last10sMeanMin={}, last10sMeanMax={}, "
                            + "exitedShare={}",
                    labels[caseIndex],
                    String.format(Locale.ROOT, "%.3f", finalMin),
                    String.format(Locale.ROOT, "%.3f", finalMax),
                    String.format(Locale.ROOT, "%.3f", meanMin),
                    String.format(Locale.ROOT, "%.3f", meanMax),
                    String.format(Locale.ROOT, "%.4f", exitedShare));
            helper.assertTrue(Double.isFinite(finalMin) && Double.isFinite(finalMax),
                    labels[caseIndex] + " produced non-finite density");
            helper.assertTrue(exitedShare >= 0.98,
                    labels[caseIndex] + " left too many trapped flakes: exitedShare = " + exitedShare);
            if (inertiaScale == 0.0) {
                helper.assertTrue(finalMin >= 0.55 && finalMax <= 1.60,
                        labels[caseIndex] + " instantaneous sub-box band was [" + finalMin + ", " + finalMax + "]");
                helper.assertTrue(meanMin >= 0.72 && meanMax <= 1.32,
                        labels[caseIndex] + " 10s mean sub-box band was [" + meanMin + ", " + meanMax + "]");
            } else {
                helper.assertTrue(finalMin >= 0.40 && finalMax <= 2.25,
                        labels[caseIndex] + " instantaneous sub-box band was [" + finalMin + ", " + finalMax + "]");
                helper.assertTrue(meanMin >= 0.65 && meanMax <= 1.45,
                        labels[caseIndex] + " 10s mean sub-box band was [" + meanMin + ", " + meanMax + "]");
            }
        }
        helper.succeed();
    }

    /**
     * Simulates 8192 flakes in a 40-block box for 30 s (900 frames at 30 Hz) with two-scale moving turbulence,
     * crystal categories, drag step, 3.5-block step clamp, and six-face local-inflow re-entry.
     * Returns {finalMinRatio, finalMaxRatio, last10sMeanMinRatio, last10sMeanMaxRatio, exitedShare}.
     */
    private static double[] simulateTurbulentBox(SnowTurbulence field, double inertiaScale, double camVelX,
            double camVelY, double camVelZ) {
        int flakeCount = 8192;
        int totalFrames = 900;
        int meanStartFrame = 601;
        double dt = 1.0 / 30.0;
        double boxSide = 40.0;
        double halfSide = 0.5 * boxSide;
        double windDirection = 0.3;
        double flakeWindSpeed = 3.0;
        double windX = flakeWindSpeed * Math.cos(windDirection);
        double windZ = flakeWindSpeed * Math.sin(windDirection);
        double baseFallSpeed = 1.0;
        double turbScale = 1.0;
        double turbStrength = SnowTurbulence.strength(0.8, flakeWindSpeed);

        double[] mixWeights = new double[SnowFlakes.CATEGORY_COUNT];
        SnowCrystalMix.weigh(-10.0, 50.0, mixWeights);
        double[] fallShares = new double[SnowFlakes.CATEGORY_COUNT];
        double[] taus = new double[SnowFlakes.CATEGORY_COUNT];
        for (int cat = 0; cat < SnowFlakes.CATEGORY_COUNT; cat++) {
            fallShares[cat] = SnowCrystalMix.typeFallShare(cat);
            taus[cat] = SnowCrystalMix.typeResponseSeconds(cat);
        }

        SnowTurbulence.DriftTracker drift = new SnowTurbulence.DriftTracker();
        float[] uv1 = new float[3];
        float[] uv2 = new float[3];
        double[] scratch1 = new double[3];
        double[] scratch2 = new double[3];
        double[] turbVel = new double[3];
        double[] nextVelOut = new double[3];
        double[] dispOut = new double[3];
        double[] stepScratch = new double[3];
        double[] reentry = new double[3];
        double[] currentOwnFall = new double[1];
        SnowLee.RelativeStepLookup stepLookup = (fx, fy, fz, outStep) -> {
            field.sampleTwoScale(uv1[0], uv1[1], uv1[2], uv2[0], uv2[1], uv2[2], fx, fy, fz,
                    turbScale, turbStrength, scratch1, scratch2, turbVel);
            outStep[0] = (windX + turbVel[0]) * dt - camVelX * dt;
            outStep[1] = (-currentOwnFall[0] + turbVel[1]) * dt - camVelY * dt;
            outStep[2] = (windZ + turbVel[2]) * dt - camVelZ * dt;
        };

        double[] ox = new double[flakeCount];
        double[] oy = new double[flakeCount];
        double[] oz = new double[flakeCount];
        double[] vx = new double[flakeCount];
        double[] vy = new double[flakeCount];
        double[] vz = new double[flakeCount];
        int[] categories = new int[flakeCount];
        double[] ownFall = new double[flakeCount];
        boolean[] exited = new boolean[flakeCount];

        double camX = 123.4;
        double camY = 72.0;
        double camZ = -45.6;
        drift.primaryEyeUv(camX, camY, camZ, turbScale, uv1);
        drift.secondaryEyeUv(camX, camY, camZ, turbScale, uv2);
        for (int flake = 0; flake < flakeCount; flake++) {
            int category = SnowCrystalMix.chooseCategory(SnowFlakes.entryCategoryUnit(flake, 0), mixWeights);
            categories[flake] = category;
            ownFall[flake] = baseFallSpeed * fallShares[category] * SnowFlakes.fallShare(flake);
            ox[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_X) - 0.5) * boxSide;
            oy[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Y) - 0.5) * boxSide;
            oz[flake] = (SnowFlakes.unit(flake, SnowFlakes.SALT_POSITION_Z) - 0.5) * boxSide;
            field.sampleTwoScale(uv1[0], uv1[1], uv1[2], uv2[0], uv2[1], uv2[2], ox[flake], oy[flake], oz[flake],
                    turbScale, turbStrength, scratch1, scratch2, turbVel);
            vx[flake] = windX + turbVel[0];
            vy[flake] = -ownFall[flake] + turbVel[1];
            vz[flake] = windZ + turbVel[2];
        }

        int binsPerAxis = 4;
        int totalBins = binsPerAxis * binsPerAxis * binsPerAxis;
        int[] frameCounts = new int[totalBins];
        long[] sumCounts = new long[totalBins];
        int meanFrames = 0;
        double camStepX = camVelX * dt;
        double camStepY = camVelY * dt;
        double camStepZ = camVelZ * dt;

        for (int frame = 1; frame <= totalFrames; frame++) {
            camX += camStepX;
            camY += camStepY;
            camZ += camStepZ;
            drift.advance(dt, flakeWindSpeed, windDirection, turbScale);
            drift.primaryEyeUv(camX, camY, camZ, turbScale, uv1);
            drift.secondaryEyeUv(camX, camY, camZ, turbScale, uv2);
            boolean accumulateMean = frame >= meanStartFrame;
            if (accumulateMean) {
                meanFrames++;
            }
            if (frame == totalFrames) {
                java.util.Arrays.fill(frameCounts, 0);
            }

            for (int flake = 0; flake < flakeCount; flake++) {
                double startX = ox[flake] - camStepX;
                double startY = oy[flake] - camStepY;
                double startZ = oz[flake] - camStepZ;
                field.sampleTwoScale(uv1[0], uv1[1], uv1[2], uv2[0], uv2[1], uv2[2], startX, startY, startZ,
                        turbScale, turbStrength, scratch1, scratch2, turbVel);
                double targetX = windX + turbVel[0];
                double targetY = -ownFall[flake] + turbVel[1];
                double targetZ = windZ + turbVel[2];
                double tau = inertiaScale > 0.0 ? inertiaScale * taus[categories[flake]] : 0.0;
                SnowFlakes.dragStep(vx[flake], vy[flake], vz[flake], targetX, targetY, targetZ, dt, tau,
                        nextVelOut, dispOut);
                double stepX = dispOut[0];
                double stepY = dispOut[1];
                double stepZ = dispOut[2];
                double stepLen = Math.sqrt(stepX * stepX + stepY * stepY + stepZ * stepZ);
                if (stepLen > SnowFlakes.MAX_STEP_BLOCKS) {
                    double clampScale = SnowFlakes.MAX_STEP_BLOCKS / stepLen;
                    stepX *= clampScale;
                    stepY *= clampScale;
                    stepZ *= clampScale;
                }
                double endX = startX + stepX;
                double endY = startY + stepY;
                double endZ = startZ + stepZ;
                if (Math.abs(endX) >= halfSide || Math.abs(endY) >= halfSide || Math.abs(endZ) >= halfSide) {
                    exited[flake] = true;
                    int nextCategory = SnowCrystalMix.chooseCategory(SnowFlakes.entryCategoryUnit(flake, frame),
                            mixWeights);
                    categories[flake] = nextCategory;
                    ownFall[flake] = baseFallSpeed * fallShares[nextCategory] * SnowFlakes.fallShare(flake);
                    currentOwnFall[0] = ownFall[flake];
                    SnowLee.reenterBoxTurbulent(flake, frame, windX * dt, camStepX, -ownFall[flake] * dt - camStepY,
                            -ownFall[flake] * dt - camStepY, windZ * dt, camStepZ, camY, SnowLee.NO_HEIGHT, 0.0,
                            turbStrength * dt, boxSide, stepLookup, stepScratch, reentry);
                    ox[flake] = reentry[0];
                    oy[flake] = reentry[1];
                    oz[flake] = reentry[2];
                    field.sampleTwoScale(uv1[0], uv1[1], uv1[2], uv2[0], uv2[1], uv2[2], ox[flake], oy[flake],
                            oz[flake], turbScale, turbStrength, scratch1, scratch2, turbVel);
                    vx[flake] = windX + turbVel[0];
                    vy[flake] = -ownFall[flake] + turbVel[1];
                    vz[flake] = windZ + turbVel[2];
                } else {
                    ox[flake] = endX;
                    oy[flake] = endY;
                    oz[flake] = endZ;
                    vx[flake] = nextVelOut[0];
                    vy[flake] = nextVelOut[1];
                    vz[flake] = nextVelOut[2];
                }
                if (accumulateMean || frame == totalFrames) {
                    int bx = Math.max(0, Math.min(binsPerAxis - 1,
                            (int) Math.floor((ox[flake] + halfSide) * binsPerAxis / boxSide)));
                    int by = Math.max(0, Math.min(binsPerAxis - 1,
                            (int) Math.floor((oy[flake] + halfSide) * binsPerAxis / boxSide)));
                    int bz = Math.max(0, Math.min(binsPerAxis - 1,
                            (int) Math.floor((oz[flake] + halfSide) * binsPerAxis / boxSide)));
                    int bin = (bz * binsPerAxis + by) * binsPerAxis + bx;
                    if (accumulateMean) {
                        sumCounts[bin]++;
                    }
                    if (frame == totalFrames) {
                        frameCounts[bin]++;
                    }
                }
            }
        }

        double expectedPerBin = (double) flakeCount / totalBins;
        double finalMin = Double.POSITIVE_INFINITY;
        double finalMax = 0.0;
        double meanMin = Double.POSITIVE_INFINITY;
        double meanMax = 0.0;
        for (int bin = 0; bin < totalBins; bin++) {
            double finalRatio = frameCounts[bin] / expectedPerBin;
            double meanRatio = (double) sumCounts[bin] / (meanFrames * expectedPerBin);
            finalMin = Math.min(finalMin, finalRatio);
            finalMax = Math.max(finalMax, finalRatio);
            meanMin = Math.min(meanMin, meanRatio);
            meanMax = Math.max(meanMax, meanRatio);
        }
        int exitedCount = 0;
        for (int flake = 0; flake < flakeCount; flake++) {
            if (exited[flake]) {
                exitedCount++;
            }
        }
        return new double[]{finalMin, finalMax, meanMin, meanMax, (double) exitedCount / flakeCount};
    }

    private static double halfPrecisionDivergenceRatio(SnowTurbulence field) {
        int size = field.size();
        int mask = size - 1;
        float[] rgba = field.rgba();
        float[] qx = new float[size * size * size];
        float[] qy = new float[size * size * size];
        float[] qz = new float[size * size * size];
        for (int index = 0; index < qx.length; index++) {
            qx[index] = quantizeHalf(rgba[index * 4]);
            qy[index] = quantizeHalf(rgba[index * 4 + 1]);
            qz[index] = quantizeHalf(rgba[index * 4 + 2]);
        }
        double divSq = 0.0;
        double gradSq = 0.0;
        for (int z = 0; z < size; z++) {
            int zm = (z - 1) & mask;
            int zp = (z + 1) & mask;
            for (int y = 0; y < size; y++) {
                int ym = (y - 1) & mask;
                int yp = (y + 1) & mask;
                for (int x = 0; x < size; x++) {
                    int xm = (x - 1) & mask;
                    int xp = (x + 1) & mask;
                    int oXp = (z * size + y) * size + xp;
                    int oXm = (z * size + y) * size + xm;
                    int oYp = (z * size + yp) * size + x;
                    int oYm = (z * size + ym) * size + x;
                    int oZp = (zp * size + y) * size + x;
                    int oZm = (zm * size + y) * size + x;
                    double duDx = 0.5 * (qx[oXp] - qx[oXm]);
                    double dvDx = 0.5 * (qy[oXp] - qy[oXm]);
                    double dwDx = 0.5 * (qz[oXp] - qz[oXm]);
                    double duDy = 0.5 * (qx[oYp] - qx[oYm]);
                    double dvDy = 0.5 * (qy[oYp] - qy[oYm]);
                    double dwDy = 0.5 * (qz[oYp] - qz[oYm]);
                    double duDz = 0.5 * (qx[oZp] - qx[oZm]);
                    double dvDz = 0.5 * (qy[oZp] - qy[oZm]);
                    double dwDz = 0.5 * (qz[oZp] - qz[oZm]);
                    double div = duDx + dvDy + dwDz;
                    divSq += div * div;
                    gradSq += duDx * duDx + dvDx * dvDx + dwDx * dwDx
                            + duDy * duDy + dvDy * dvDy + dwDy * dwDy
                            + duDz * duDz + dvDz * dvDz + dwDz * dwDz;
                }
            }
        }
        return gradSq > 0.0 ? Math.sqrt(divSq / gradSq) : 0.0;
    }

    /**
     * Rounds a float32 to IEEE 754 binary16 (matching GL_RGBA16F) and back to float32.
     */
    private static float quantizeHalf(float value) {
        int bits = Float.floatToRawIntBits(value);
        int sign = (bits >>> 16) & 0x8000;
        int exponent = ((bits >>> 23) & 0xFF) - 127 + 15;
        int mantissa = bits & 0x007FFFFF;
        if (exponent <= 0) {
            return sign != 0 ? -0.0F : 0.0F;
        }
        if (exponent >= 31) {
            return value;
        }
        int halfMantissa = (mantissa + 0x1000) >>> 13;
        if (halfMantissa == 0x0400) {
            halfMantissa = 0;
            exponent++;
        }
        int halfExp = exponent - 15 + 127;
        int backBits = ((sign & 0x8000) << 16) | (halfExp << 23) | (halfMantissa << 13);
        return Float.intBitsToFloat(backBits);
    }

    /**
     * Separable 3D radix-2 FFT returning {inBandEnergyShare, lowBandEnergy, highBandEnergy}.
     */
    private static double[] measureSpectralEnergy(SnowTurbulence field) {
        int n = field.size();
        int total = n * n * n;
        double[] re = new double[total];
        double[] im = new double[total];
        double[] lineRe = new double[n];
        double[] lineIm = new double[n];
        double totalEnergy = 0.0;
        double inBandEnergy = 0.0;
        double lowBandEnergy = 0.0;
        double highBandEnergy = 0.0;
        double minKSq = SnowTurbulence.MIN_WAVE_NUMBER * SnowTurbulence.MIN_WAVE_NUMBER - 1.0e-6;
        double maxKSq = SnowTurbulence.MAX_WAVE_NUMBER * SnowTurbulence.MAX_WAVE_NUMBER + 1.0e-6;

        for (int axis = 0; axis < 3; axis++) {
            float[] rgba = field.rgba();
            for (int idx = 0; idx < total; idx++) {
                re[idx] = rgba[idx * 4 + axis];
                im[idx] = 0.0;
            }
            for (int z = 0; z < n; z++) {
                for (int y = 0; y < n; y++) {
                    int base = (z * n + y) * n;
                    for (int x = 0; x < n; x++) {
                        lineRe[x] = re[base + x];
                        lineIm[x] = im[base + x];
                    }
                    fft64(lineRe, lineIm);
                    for (int x = 0; x < n; x++) {
                        re[base + x] = lineRe[x];
                        im[base + x] = lineIm[x];
                    }
                }
            }
            for (int z = 0; z < n; z++) {
                for (int x = 0; x < n; x++) {
                    int base = z * n * n + x;
                    for (int y = 0; y < n; y++) {
                        lineRe[y] = re[base + y * n];
                        lineIm[y] = im[base + y * n];
                    }
                    fft64(lineRe, lineIm);
                    for (int y = 0; y < n; y++) {
                        re[base + y * n] = lineRe[y];
                        im[base + y * n] = lineIm[y];
                    }
                }
            }
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    int base = y * n + x;
                    for (int z = 0; z < n; z++) {
                        lineRe[z] = re[z * n * n + base];
                        lineIm[z] = im[z * n * n + base];
                    }
                    fft64(lineRe, lineIm);
                    for (int z = 0; z < n; z++) {
                        re[z * n * n + base] = lineRe[z];
                        im[z * n * n + base] = lineIm[z];
                    }
                }
            }
            for (int z = 0; z < n; z++) {
                int kz = z <= n / 2 ? z : z - n;
                for (int y = 0; y < n; y++) {
                    int ky = y <= n / 2 ? y : y - n;
                    for (int x = 0; x < n; x++) {
                        int kx = x <= n / 2 ? x : x - n;
                        int idx = (z * n + y) * n + x;
                        double energy = re[idx] * re[idx] + im[idx] * im[idx];
                        double kSq = kx * kx + ky * ky + kz * kz;
                        totalEnergy += energy;
                        if (kSq >= minKSq && kSq <= maxKSq) {
                            inBandEnergy += energy;
                        }
                        if (kSq >= 4.0 - 1.0e-6 && kSq <= 36.0 + 1.0e-6) {
                            lowBandEnergy += energy;
                        }
                        if (kSq >= 100.0 - 1.0e-6 && kSq <= 256.0 + 1.0e-6) {
                            highBandEnergy += energy;
                        }
                    }
                }
            }
        }
        double norm = totalEnergy > 0.0 ? totalEnergy : 1.0;
        return new double[]{inBandEnergy / norm, lowBandEnergy / norm, highBandEnergy / norm};
    }

    private static void fft64(double[] re, double[] im) {
        int n = re.length;
        int j = 0;
        for (int i = 1; i < n; i++) {
            int bit = n >> 1;
            while ((j & bit) != 0) {
                j ^= bit;
                bit >>= 1;
            }
            j ^= bit;
            if (i < j) {
                double tmpRe = re[i];
                double tmpIm = im[i];
                re[i] = re[j];
                im[i] = im[j];
                re[j] = tmpRe;
                im[j] = tmpIm;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double angle = -2.0 * Math.PI / len;
            double wLenRe = Math.cos(angle);
            double wLenIm = Math.sin(angle);
            for (int start = 0; start < n; start += len) {
                double wRe = 1.0;
                double wIm = 0.0;
                int half = len >> 1;
                for (int k = 0; k < half; k++) {
                    int uIdx = start + k;
                    int vIdx = uIdx + half;
                    double vRe = re[vIdx] * wRe - im[vIdx] * wIm;
                    double vIm = re[vIdx] * wIm + im[vIdx] * wRe;
                    re[vIdx] = re[uIdx] - vRe;
                    im[vIdx] = im[uIdx] - vIm;
                    re[uIdx] += vRe;
                    im[uIdx] += vIm;
                    double nextWRe = wRe * wLenRe - wIm * wLenIm;
                    wIm = wRe * wLenIm + wIm * wLenRe;
                    wRe = nextWRe;
                }
            }
        }
    }
}
