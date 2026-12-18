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

import com.teammoeg.frostedheart.content.climate.render.sky.SkySetting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Checks SnowQuality presets, parameter clamping, active near-flake capacity packing in SnowFlakes, far-field
 * shell count partition of unity and budget scaling in SnowFarField, and shader uniform contracts.
 */
@GameTestHolder("frostedheart_weather")
@PrefixGameTestTemplate(false)
public final class SnowQualityGameTests {
    private static final double TOLERANCE = 1.0e-9;

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void snowQualityPresetsAndClamping(GameTestHelper helper) {
        helper.assertTrue(SnowQuality.Preset.byKey("low") == SnowQuality.Preset.LOW, "byKey(low) failed");
        helper.assertTrue(SnowQuality.Preset.byKey("MEDIUM") == SnowQuality.Preset.MEDIUM, "byKey(MEDIUM) failed");
        helper.assertTrue(SnowQuality.Preset.byKey("High") == SnowQuality.Preset.HIGH, "byKey(High) failed");
        helper.assertTrue(SnowQuality.Preset.byKey("ultra") == SnowQuality.Preset.ULTRA, "byKey(ultra) failed");
        helper.assertTrue(SnowQuality.Preset.byKey(null) == null, "byKey(null) should return null");
        helper.assertTrue(SnowQuality.Preset.byKey("invalid") == null, "byKey(invalid) should return null");

        SnowQuality.Preset high = SnowQuality.Preset.HIGH;
        helper.assertTrue(high.maxFlakes() == (int) Math.round(SkySetting.SNOW_MAX_FLAKES.defaultValue()),
                "HIGH maxFlakes should match SkySetting default");
        helper.assertTrue(Math.abs(high.nearRadius() - SkySetting.SNOW_NEAR_RADIUS.defaultValue()) <= TOLERANCE,
                "HIGH nearRadius should match SkySetting default");
        helper.assertTrue(high.farShells() == (int) Math.round(SkySetting.SNOW_FAR_SHELLS.defaultValue()),
                "HIGH farShells should match SkySetting default");
        helper.assertTrue(Math.abs(high.farBudgetScale() - SkySetting.SNOW_FAR_BUDGET_SCALE.defaultValue())
                        <= TOLERANCE,
                "HIGH farBudgetScale should match SkySetting default");

        for (SnowQuality.Preset preset : SnowQuality.Preset.values()) {
            helper.assertTrue(preset.maxFlakes() % SnowFlakes.STATE_WIDTH == 0,
                    preset.key() + " maxFlakes must divide STATE_WIDTH evenly");
            helper.assertTrue(preset.maxFlakes() % SnowFlakes.COMPUTE_GROUP_SIZE == 0,
                    preset.key() + " maxFlakes must divide COMPUTE_GROUP_SIZE evenly");
            helper.assertTrue(preset.maxFlakes() % SnowFlakes.COMPACT_GROUP_SIZE == 0,
                    preset.key() + " maxFlakes must divide COMPACT_GROUP_SIZE evenly");
            SnowQuality.Preset matched = SnowQuality.matchingPreset(preset.maxFlakes(), preset.nearRadius(),
                    preset.farShells(), preset.farBudgetScale());
            helper.assertTrue(matched == preset, "matchingPreset failed for " + preset.key());
            String described = SnowQuality.describePreset(preset.maxFlakes(), preset.nearRadius() + 1.0e-5,
                    preset.farShells(), preset.farBudgetScale() - 1.0e-5);
            helper.assertTrue(preset.key().equals(described), "describePreset drifted for " + preset.key());
        }

        helper.assertTrue("custom".equals(SnowQuality.describePreset(65536, 18.0, 3, 0.65)),
                "perturbed maxFlakes should describe as custom");
        helper.assertTrue("custom".equals(SnowQuality.describePreset(98304, 18.0, 2, 0.65)),
                "perturbed farShells should describe as custom");
        helper.assertTrue("custom".equals(SnowQuality.describePreset(98304, 18.0, 3, 0.80)),
                "perturbed farBudgetScale should describe as custom");

        helper.assertTrue(SnowQuality.clampMaxFlakes(0.0) == SnowQuality.MINIMUM_MAX_FLAKES,
                "clampMaxFlakes below minimum failed");
        helper.assertTrue(SnowQuality.clampMaxFlakes(999999.0) == SnowFlakes.CAPACITY,
                "clampMaxFlakes above maximum failed");
        helper.assertTrue(SnowQuality.clampMaxFlakes(65536.0 + 100.0) == 65536,
                "clampMaxFlakes should snap down to nearest 512 multiple");
        helper.assertTrue(SnowQuality.clampMaxFlakes(65536.0 + 400.0) == 66048,
                "clampMaxFlakes should snap up to nearest 512 multiple");
        helper.assertTrue(SnowQuality.clampMaxFlakes(Double.NaN) == SnowQuality.Preset.HIGH.maxFlakes(),
                "clampMaxFlakes(NaN) should return HIGH maxFlakes");

        helper.assertTrue(SnowQuality.clampFarShells(0.0) == 1, "clampFarShells below minimum failed");
        helper.assertTrue(SnowQuality.clampFarShells(9.0) == SnowFarField.SHELL_COUNT,
                "clampFarShells above maximum failed");
        helper.assertTrue(SnowQuality.clampFarShells(Double.NaN) == SnowQuality.Preset.HIGH.farShells(),
                "clampFarShells(NaN) should return HIGH farShells");

        helper.assertTrue(Math.abs(SnowQuality.clampNearRadius(2.0) - SkySetting.SNOW_NEAR_RADIUS.minimum())
                <= TOLERANCE, "clampNearRadius below minimum failed");
        helper.assertTrue(Math.abs(SnowQuality.clampNearRadius(99.0) - SkySetting.SNOW_NEAR_RADIUS.maximum())
                <= TOLERANCE, "clampNearRadius above maximum failed");
        helper.assertTrue(Math.abs(SnowQuality.clampNearRadius(Double.NaN) - high.nearRadius()) <= TOLERANCE,
                "clampNearRadius(NaN) failed");

        helper.assertTrue(Math.abs(SnowQuality.clampFarBudgetScale(0.0) - SkySetting.SNOW_FAR_BUDGET_SCALE.minimum())
                <= TOLERANCE, "clampFarBudgetScale below minimum failed");
        helper.assertTrue(Math.abs(SnowQuality.clampFarBudgetScale(5.0) - SkySetting.SNOW_FAR_BUDGET_SCALE.maximum())
                <= TOLERANCE, "clampFarBudgetScale above maximum failed");
        helper.assertTrue(Math.abs(SnowQuality.clampFarBudgetScale(Double.NaN) - high.farBudgetScale()) <= TOLERANCE,
                "clampFarBudgetScale(NaN) failed");

        helper.assertTrue(SnowQuality.Preset.LOW.maxFlakes() < SnowQuality.Preset.MEDIUM.maxFlakes()
                        && SnowQuality.Preset.MEDIUM.maxFlakes() < SnowQuality.Preset.HIGH.maxFlakes()
                        && SnowQuality.Preset.HIGH.maxFlakes() < SnowQuality.Preset.ULTRA.maxFlakes(),
                "maxFlakes should rise strictly across presets");
        helper.assertTrue(SnowQuality.Preset.LOW.nearRadius() < SnowQuality.Preset.MEDIUM.nearRadius()
                        && SnowQuality.Preset.MEDIUM.nearRadius() < SnowQuality.Preset.HIGH.nearRadius()
                        && SnowQuality.Preset.HIGH.nearRadius() < SnowQuality.Preset.ULTRA.nearRadius(),
                "nearRadius should rise strictly across presets");
        helper.assertTrue(SnowQuality.Preset.LOW.farBudgetScale() < SnowQuality.Preset.MEDIUM.farBudgetScale()
                        && SnowQuality.Preset.MEDIUM.farBudgetScale() < SnowQuality.Preset.HIGH.farBudgetScale()
                        && SnowQuality.Preset.HIGH.farBudgetScale() < SnowQuality.Preset.ULTRA.farBudgetScale(),
                "farBudgetScale should rise strictly across presets");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void snowFlakesActiveCapacitySizingAndDisjointPacking(GameTestHelper helper) {
        double snowExt = HeightFog.VISIBILITY_OPTICAL_DEPTH / 300.0;
        double blizzardExt = HeightFog.VISIBILITY_OPTICAL_DEPTH / 80.0;
        double fullBlowingExt = BlowingSnowLaw.groundExtinction(32.0, 1.0);
        double fullBlowingHb = BlowingSnowLaw.heightScale(1.0);
        SnowFlakes.FrameSizing sizing = new SnowFlakes.FrameSizing();
        SnowFlakes.FrameSizing scratch = new SnowFlakes.FrameSizing();

        int[] capacities = {16384, 32768, 65536, 98304, SnowFlakes.CAPACITY};
        for (int maxFlakes : capacities) {
            double capped = SnowFlakes.drawnCount(1.0, 1.0, 0.08, 40.0, maxFlakes);
            checkNear(helper, "drawnCount cap at " + maxFlakes, capped, maxFlakes);

            // Moderate snowfall + strong blowing snow fills both falling and blowing ranges disjointly:
            SnowFlakes.computeFrameSizing(0, false, true, true, 36.0, snowExt, 0.5, 0.08, 0.08, true, fullBlowingExt,
                    fullBlowingHb, true, maxFlakes, sizing);
            helper.assertTrue(sizing.fallingInstances > 0 && sizing.fallingInstances <= maxFlakes,
                    "fallingInstances out of bounds at maxFlakes " + maxFlakes + ": " + sizing.fallingInstances);
            helper.assertTrue(sizing.blowingGrainStart >= sizing.fallingInstances
                            && sizing.blowingGrainStart <= maxFlakes,
                    "blowingGrainStart overlapped fallingInstances at maxFlakes " + maxFlakes);
            helper.assertTrue(sizing.blowingGrainStart + sizing.blowingInstances == maxFlakes,
                    "blowingInstances did not match maxFlakes - blowingGrainStart at " + maxFlakes);
            if (sizing.blowingInstances > 0) {
                double expectedTopWeight = Math.min(1.0, sizing.blowingDrawnCount / SnowFlakes.COUNT_FADE_FLAKES);
                checkNear(helper, "top blowing grain weight at " + maxFlakes,
                        SnowFlakes.blowingGrainCountWeight(maxFlakes - 1, sizing.blowingDrawnCount, maxFlakes),
                        expectedTopWeight);
                checkNear(helper, "out-of-range blowing grain zero weight at " + maxFlakes,
                        SnowFlakes.blowingGrainCountWeight(maxFlakes, sizing.blowingDrawnCount, maxFlakes), 0.0);
                double tail = SnowFlakes.blowingGrainCountWeight(sizing.blowingGrainStart, sizing.blowingDrawnCount,
                        maxFlakes);
                helper.assertTrue(tail > 0.0 && tail <= expectedTopWeight + TOLERANCE,
                        "tail blowing grain weight out of (0, expectedTopWeight] at " + maxFlakes + ": " + tail);
            }

            // Clear windy blowing snow (zero falling) reaches full weight 1.0 at maxFlakes - 1 for every capacity:
            SnowFlakes.computeFrameSizing(0, false, true, true, 36.0, 0.0, 0.5, 0.08, 0.08, true, fullBlowingExt,
                    fullBlowingHb, true, maxFlakes, sizing);
            helper.assertTrue(sizing.fallingInstances == 0 && sizing.blowingDrawnCount >= SnowFlakes.COUNT_FADE_FLAKES,
                    "clear blowing snow should fill at least COUNT_FADE_FLAKES at maxFlakes " + maxFlakes);
            checkNear(helper, "clear top blowing grain full weight at " + maxFlakes,
                    SnowFlakes.blowingGrainCountWeight(maxFlakes - 1, sizing.blowingDrawnCount, maxFlakes), 1.0);

            // Hysteresis in chooseBoxTier scales directly with maxFlakes:
            double baseBox = 40.0;
            double extinctionAtCap = maxFlakes * SnowFlakes.meanArea(0.08) / (0.5 * baseBox * baseBox * baseBox);
            helper.assertTrue(SnowFlakes.chooseBoxTier(1, 0.85 * extinctionAtCap, 0.5, 0.08, baseBox, maxFlakes) == 1,
                    "chooseBoxTier did not hold tier 1 inside hysteresis band for maxFlakes " + maxFlakes);
            helper.assertTrue(SnowFlakes.chooseBoxTier(1, 0.70 * extinctionAtCap, 0.5, 0.08, baseBox, maxFlakes) == 0,
                    "chooseBoxTier did not step back up below hysteresis band for maxFlakes " + maxFlakes);

            // Blizzard shrinks box when askedCount exceeds maxFlakes:
            int blizzardTier = SnowFlakes.chooseBoxTier(0, blizzardExt, 0.5, 0.055, baseBox, maxFlakes);
            helper.assertTrue(blizzardTier >= 1, "blizzard should shrink 40-block box at maxFlakes " + maxFlakes);
        }

        // froxelSnowReach drops monotonically as active far shell count drops 3 -> 2 -> 1:
        double reach3 = SnowFlakes.froxelSnowReach(0, false, true, 36.0, snowExt, 0.5, 0.08, 0.08, false, 0.0, 0.0,
                true, true, 192.0, false, 0.15, 0.25, 98304, 3, scratch);
        double reach2 = SnowFlakes.froxelSnowReach(0, false, true, 36.0, snowExt, 0.5, 0.08, 0.08, false, 0.0, 0.0,
                true, true, 192.0, false, 0.15, 0.25, 98304, 2, scratch);
        double reach1 = SnowFlakes.froxelSnowReach(0, false, true, 36.0, snowExt, 0.5, 0.08, 0.08, false, 0.0, 0.0,
                true, true, 192.0, false, 0.15, 0.25, 98304, 1, scratch);
        checkNear(helper, "froxelSnowReach with 3 shells", reach3, 144.0);
        checkNear(helper, "froxelSnowReach with 2 shells", reach2, 72.0);
        checkNear(helper, "froxelSnowReach with 1 shell", reach1, 36.0);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void snowFarFieldShellCountPartitionOfUnityAndBudgetScale(GameTestHelper helper) {
        double mildExt = HeightFog.VISIBILITY_OPTICAL_DEPTH / 300.0;
        double[] boxSides = {40.0, 36.0, 28.0, 24.0, 20.0};

        for (int maxShells = 1; maxShells <= SnowFarField.SHELL_COUNT; maxShells++) {
            for (double boxSide : boxSides) {
                double halfSide = 0.5 * boxSide;
                double edgeFade = SnowFlakes.boxFadeWidth(boxSide, 4.0);
                double maxRange = SnowFarField.maxRange(boxSide, 192.0, mildExt, false, maxShells);
                double expectedReach = (1 << maxShells) * halfSide;
                checkNear(helper, "maxRange for " + maxShells + " shells box " + boxSide, maxRange, expectedReach);

                for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                    boolean active = SnowFarField.isShellActive(shell, halfSide, edgeFade, maxRange, maxShells);
                    helper.assertTrue(active == (shell < maxShells),
                            "isShellActive mismatch for shell " + shell + " maxShells " + maxShells);
                }

                // Partition of unity everywhere up to outerFadeStart:
                double outerFadeStart = Math.max(halfSide, maxRange * (1.0 - SnowFarField.INTER_SHELL_FADE_SHARE));
                for (int step = 0; step <= 200; step++) {
                    double dist = outerFadeStart * step / 200.0;
                    double sum = SnowFarField.nearBoxWeight(dist, halfSide, edgeFade);
                    for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                        double weight = SnowFarField.shellWeight(shell, dist, halfSide, edgeFade, maxRange, maxShells);
                        helper.assertTrue(weight >= 0.0, "Negative shell weight at d=" + dist);
                        if (shell >= maxShells) {
                            checkNear(helper, "inactive shell weight", weight, 0.0);
                        }
                        sum += weight;
                    }
                    helper.assertTrue(Math.abs(sum - 1.0) < 1.0e-12,
                            "Partition of unity failed for maxShells=" + maxShells + " box=" + boxSide + " d=" + dist
                                    + ": sum=" + sum);
                }

                // Single clean outer fade (0.5 at midpoint, never squared to 0.25 by an unused next-shell transition):
                double outerMid = 0.5 * (outerFadeStart + maxRange);
                double outerMidSum = 0.0;
                for (int shell = 0; shell < maxShells; shell++) {
                    outerMidSum += SnowFarField.shellWeight(shell, outerMid, halfSide, edgeFade, maxRange, maxShells);
                }
                checkNear(helper, "single outer fade midpoint for maxShells=" + maxShells + " box=" + boxSide,
                        outerMidSum, 0.5);

                // Outer boundary reaches exactly 0 for every shell:
                for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                    checkNear(helper, "outer boundary zero weight",
                            SnowFarField.shellWeight(shell, maxRange, halfSide, edgeFade, maxRange, maxShells), 0.0);
                }
            }
        }

        // Budget scale reduces budget-bound blizzard flakesPerCell monotonically while keeping clusterEnergy in bounds:
        double blizzardExt = HeightFog.VISIBILITY_OPTICAL_DEPTH / 80.0;
        double boxSide = 20.0;
        double halfSide = 10.0;
        double edgeFade = SnowFlakes.boxFadeWidth(boxSide, 4.0);
        double flakeSize = 0.04;
        double nearDensity = SnowFlakes.drawnCount(blizzardExt, 0.5, flakeSize, boxSide)
                / (boxSide * boxSide * boxSide);
        double maxRange = SnowFarField.maxRange(boxSide, 192.0, blizzardExt, true, 3);
        SnowFarField.ShellLod lod = new SnowFarField.ShellLod();
        SnowFarField.ShellLod defaultLod = new SnowFarField.ShellLod();
        double[] scales = {0.25, 0.50, 0.65, 1.00};
        for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
            double previousFlakes = 0.0;
            for (double scale : scales) {
                SnowFarField.computeShellLod(shell, nearDensity, flakeSize, halfSide, edgeFade, maxRange, 3, scale,
                        lod);
                helper.assertTrue(lod.batchCount >= 1 && lod.flakesPerCell > 0.0,
                        "Active shell " + shell + " produced zero flakes at scale " + scale);
                helper.assertTrue(lod.flakesPerCell >= previousFlakes - TOLERANCE,
                        "flakesPerCell dropped as budgetScale rose on shell " + shell);
                helper.assertTrue(lod.clusterEnergy >= 1.0
                                && lod.clusterEnergy <= SnowFarField.MAX_CLUSTER_ENERGIES[shell] + TOLERANCE,
                        "clusterEnergy out of bounds on shell " + shell + " at scale " + scale);
                previousFlakes = lod.flakesPerCell;
            }
            SnowFarField.computeShellLod(shell, nearDensity, flakeSize, halfSide, edgeFade, maxRange, defaultLod);
            checkNear(helper, "scale=1.0 flakesPerCell parity shell " + shell, lod.flakesPerCell,
                    defaultLod.flakesPerCell);
            helper.assertTrue(lod.batchCount == defaultLod.batchCount, "scale=1.0 batchCount parity shell " + shell);
        }

        // Inactive shell past maxShells produces zero batches:
        SnowFarField.computeShellLod(2, nearDensity, flakeSize, halfSide, edgeFade, maxRange, 2, 1.0, lod);
        helper.assertTrue(lod.batchCount == 0 && lod.flakesPerCell == 0.0,
                "Shell 2 should be inactive when maxShells == 2");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void snowQualityShaderUniformContractsMatchJava(GameTestHelper helper) {
        String[] activeCapacityShaders = {"snow_flake_update.comp", "snow_flake_look.comp", "snow_flake_look.fsh"};
        for (String shader : activeCapacityShaders) {
            String source = readShaderSource(helper, shader);
            if (source == null) {
                return;
            }
            helper.assertTrue(source.contains("uniform int activeCapacity;"),
                    shader + " must declare uniform int activeCapacity;");
        }
        String[] activeShellShaders = {"snow_far_generate.comp", "snow_far_generate.glsl"};
        for (String shader : activeShellShaders) {
            String source = readShaderSource(helper, shader);
            if (source == null) {
                return;
            }
            helper.assertTrue(source.contains("uniform int activeShellCount;"),
                    shader + " must declare uniform int activeShellCount;");
        }
        helper.succeed();
    }

    private static String readShaderSource(GameTestHelper helper, String shaderFile) {
        String resourcePath = "/assets/frostedheart/shaders/" + shaderFile;
        try (InputStream stream = SnowQuality.class.getResourceAsStream(resourcePath)) {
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

    private static void checkNear(GameTestHelper helper, String what, double actual, double expected) {
        helper.assertTrue(Math.abs(actual - expected) <= TOLERANCE * Math.max(1.0, Math.abs(expected)),
                what + " is " + actual + " instead of " + expected);
    }
}
