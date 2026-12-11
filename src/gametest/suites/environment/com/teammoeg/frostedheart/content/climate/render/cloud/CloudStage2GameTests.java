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

package com.teammoeg.frostedheart.content.climate.render.cloud;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;

/**
 * Pure-Java GameTests verifying CloudNoiseGenerator (determinism, range/mean sanity, exact periodic wrap across all
 * axes) and CloudMotion (world-seed origin, pause/freeze, wind drift, dayTime jump catch-up, deterministic held mode).
 */
@GameTestHolder("frostedheart_calculated_sky")
@PrefixGameTestTemplate(false)
public final class CloudStage2GameTests {
    private static final double EPSILON = 1.0e-9;

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudNoiseIsDeterministicWithHealthyRangeAndMean(GameTestHelper helper) {
        CloudNoiseGenerator.NoiseData first = CloudNoiseGenerator.build(CloudNoiseGenerator.DEFAULT_SEED);
        CloudNoiseGenerator.NoiseData second = CloudNoiseGenerator.build(CloudNoiseGenerator.DEFAULT_SEED);

        helper.assertTrue(Arrays.equals(first.shapeVolume(), second.shapeVolume()),
                "3D cloud shape volume must be deterministic for the same seed");
        helper.assertTrue(Arrays.equals(first.weatherMap(), second.weatherMap()),
                "2D cloud weather map must be deterministic for the same seed");

        assertChannelSanity(helper, "3D shape", first.shapeVolume(), CloudNoiseGenerator.VOLUME_CHANNELS,
                CloudNoiseGenerator.SHAPE_CHANNEL);
        assertChannelSanity(helper, "3D erosion", first.shapeVolume(), CloudNoiseGenerator.VOLUME_CHANNELS,
                CloudNoiseGenerator.EROSION_CHANNEL);
        assertChannelSanity(helper, "2D coverage", first.weatherMap(), CloudNoiseGenerator.WEATHER_CHANNELS,
                CloudNoiseGenerator.COVERAGE_CHANNEL);
        assertChannelSanity(helper, "2D type", first.weatherMap(), CloudNoiseGenerator.WEATHER_CHANNELS,
                CloudNoiseGenerator.TYPE_CHANNEL);

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudNoiseWrapsPeriodicallyAcrossAllAxes(GameTestHelper helper) {
        CloudNoiseGenerator.NoiseData data = CloudNoiseGenerator.build(CloudNoiseGenerator.DEFAULT_SEED);
        byte[] volume = data.shapeVolume();
        byte[] weather = data.weatherMap();

        double[] coordinates = {0.0, 0.125, 0.37, 0.5, 0.89, 0.999};
        for (double u : coordinates) {
            for (double v : coordinates) {
                for (int channel = 0; channel < CloudNoiseGenerator.VOLUME_CHANNELS; channel++) {
                    double base = CloudNoiseGenerator.sampleVolume(volume, channel, u, v, 0.25);
                    double wrapU = CloudNoiseGenerator.sampleVolume(volume, channel, u + 1.0, v, 0.25);
                    double wrapV = CloudNoiseGenerator.sampleVolume(volume, channel, u, v + 1.0, 0.25);
                    double wrapW = CloudNoiseGenerator.sampleVolume(volume, channel, u, v, 1.25);
                    double wrapNeg = CloudNoiseGenerator.sampleVolume(volume, channel, u - 2.0, v + 3.0, -0.75);
                    helper.assertTrue(Math.abs(base - wrapU) < EPSILON, "3D volume must wrap exactly in U");
                    helper.assertTrue(Math.abs(base - wrapV) < EPSILON, "3D volume must wrap exactly in V");
                    helper.assertTrue(Math.abs(base - wrapW) < EPSILON, "3D volume must wrap exactly in W");
                    helper.assertTrue(Math.abs(base - wrapNeg) < EPSILON, "3D volume must wrap across negative shifts");
                }
                for (int channel = 0; channel < CloudNoiseGenerator.WEATHER_CHANNELS; channel++) {
                    double base = CloudNoiseGenerator.sampleWeatherMap(weather, channel, u, v);
                    double wrapU = CloudNoiseGenerator.sampleWeatherMap(weather, channel, u + 1.0, v);
                    double wrapV = CloudNoiseGenerator.sampleWeatherMap(weather, channel, u, v + 1.0);
                    double wrapNeg = CloudNoiseGenerator.sampleWeatherMap(weather, channel, u - 3.0, v + 2.0);
                    helper.assertTrue(Math.abs(base - wrapU) < EPSILON, "2D weather map must wrap exactly in U");
                    helper.assertTrue(Math.abs(base - wrapV) < EPSILON, "2D weather map must wrap exactly in V");
                    helper.assertTrue(Math.abs(base - wrapNeg) < EPSILON, "2D weather map must wrap negatively");
                }
            }
        }

        // Verify smooth continuity across the 3D wrap seam (boundary difference comparable to interior step).
        double seamDeltaSum = 0.0;
        double interiorDeltaSum = 0.0;
        int samples = 0;
        int last = CloudNoiseGenerator.VOLUME_SIZE - 1;
        for (int z = 0; z < CloudNoiseGenerator.VOLUME_SIZE; z += 4) {
            for (int y = 0; y < CloudNoiseGenerator.VOLUME_SIZE; y += 4) {
                double x0 = volumeByte(volume, 0, y, z, CloudNoiseGenerator.SHAPE_CHANNEL);
                double xLast = volumeByte(volume, last, y, z, CloudNoiseGenerator.SHAPE_CHANNEL);
                double xMidA = volumeByte(volume, 31, y, z, CloudNoiseGenerator.SHAPE_CHANNEL);
                double xMidB = volumeByte(volume, 32, y, z, CloudNoiseGenerator.SHAPE_CHANNEL);
                seamDeltaSum += Math.abs(x0 - xLast);
                interiorDeltaSum += Math.abs(xMidB - xMidA);
                samples++;
            }
        }
        double meanSeamDelta = seamDeltaSum / samples;
        double meanInteriorDelta = interiorDeltaSum / samples;
        helper.assertTrue(meanSeamDelta < Math.max(meanInteriorDelta * 2.5, 0.08),
                "3D volume X wrap seam is discontinuous: seam=" + meanSeamDelta + ", interior=" + meanInteriorDelta);

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void cloudMotionPausesDriftsCatchesUpAndHoldsDeterministically(GameTestHelper helper) {
        CloudMotion motionA = new CloudMotion();
        CloudMotion motionB = new CloudMotion();
        motionA.reset(123456789L);
        motionB.reset(987654321L);

        helper.assertTrue(motionA.originX() >= 0.0 && motionA.originX() < CloudMotion.SCROLL_WRAP_METERS,
                "Origin X must stay in wrap range");
        helper.assertTrue(motionA.originZ() >= 0.0 && motionA.originZ() < CloudMotion.SCROLL_WRAP_METERS,
                "Origin Z must stay in wrap range");
        helper.assertTrue(Math.abs(motionA.originX() - motionB.originX()) > 1.0,
                "Different world seeds should derive distinct cloud origins");

        // Initialize dayTicks tracking on first update.
        motionA.update(0.05, 1000.0, 4.0, 0.0, 2.5, false, false);
        double startX = motionA.scrollX();
        double startZ = motionA.scrollZ();
        double startMorph = motionA.morphPhase();

        // Paused frames must not advance scroll or morphPhase.
        motionA.update(0.1, 1002.0, 4.0, 0.0, 2.5, true, false);
        helper.assertTrue(Math.abs(motionA.scrollX() - startX) < EPSILON
                        && Math.abs(motionA.scrollZ() - startZ) < EPSILON
                        && Math.abs(motionA.morphPhase() - startMorph) < EPSILON,
                "Paused frame must not advance cloud motion");

        // Frozen state must not advance scroll or morphPhase.
        motionA.setFrozen(true);
        motionA.update(0.1, 1004.0, 4.0, 0.0, 2.5, false, false);
        helper.assertTrue(Math.abs(motionA.scrollX() - startX) < EPSILON
                        && Math.abs(motionA.morphPhase() - startMorph) < EPSILON,
                "Frozen state must not advance cloud motion");
        motionA.setFrozen(false);

        // Normal wind drift along +X (direction = 0): speed = 4.0 + 2.5 * 4.0 = 14.0 blocks/s.
        motionA.update(0.1, 1006.0, 4.0, 0.0, 2.5, false, false);
        double expectedDeltaX = 14.0 * 0.1;
        double actualDeltaX = wrappedForwardDelta(startX, motionA.scrollX(), CloudMotion.SCROLL_WRAP_METERS);
        helper.assertTrue(Math.abs(actualDeltaX - expectedDeltaX) < 1.0e-6,
                "Expected drift deltaX=" + expectedDeltaX + ", got " + actualDeltaX);
        helper.assertTrue(Math.abs(motionA.scrollZ() - startZ) < 1.0e-6,
                "Drift along direction=0 must not move Z");
        helper.assertTrue(motionA.morphPhase() > startMorph, "Normal update must advance morphPhase");

        // Large dayTime skip (+24000 ticks = 1200 s) must advance proportionally.
        double beforeJumpX = motionA.scrollX();
        double beforeJumpMorph = motionA.morphPhase();
        motionA.update(0.0, 25006.0, 4.0, 0.0, 2.5, false, false);
        double expectedJumpDeltaX = 14.0 * 1200.0;
        double actualJumpDeltaX = wrappedForwardDelta(beforeJumpX, motionA.scrollX(), CloudMotion.SCROLL_WRAP_METERS);
        helper.assertTrue(Math.abs(actualJumpDeltaX - expectedJumpDeltaX) < 1.0e-3,
                "Expected dayTime jump deltaX=" + expectedJumpDeltaX + ", got " + actualJumpDeltaX);
        helper.assertTrue(Math.abs(motionA.morphPhase() - beforeJumpMorph) > 1.0,
                "Large dayTime jump must advance morphPhase");

        // Deterministic held mode must match across independent instances for the same (seed, dayTicks, windDir).
        CloudMotion heldA = new CloudMotion();
        CloudMotion heldB = new CloudMotion();
        heldA.reset(424242L);
        heldB.reset(424242L);
        heldA.update(0.2, 500.0, 8.0, 0.7, 2.5, false, false);
        heldA.update(0.2, 504.0, 8.0, 0.7, 2.5, false, false);
        heldA.update(0.05, 18000.0, 2.0, 0.7, 2.5, false, true);
        heldB.update(0.0, 18000.0, 0.0, 0.7, 2.5, false, true);

        helper.assertTrue(Math.abs(heldA.scrollX() - heldB.scrollX()) < EPSILON
                        && Math.abs(heldA.scrollZ() - heldB.scrollZ()) < EPSILON
                        && Math.abs(heldA.morphPhase() - heldB.morphPhase()) < EPSILON,
                "Deterministic held mode must depend only on (seed, dayTicks, windDirection)");

        helper.succeed();
    }

    private static void assertChannelSanity(GameTestHelper helper, String name, byte[] bytes, int channels,
            int channel) {
        int min = 255;
        int max = 0;
        long sum = 0L;
        int count = bytes.length / channels;
        for (int index = 0; index < count; index++) {
            int value = bytes[index * channels + channel] & 0xFF;
            if (value < min) {
                min = value;
            }
            if (value > max) {
                max = value;
            }
            sum += value;
        }
        double mean = (double) sum / (count * 255.0);
        helper.assertTrue(min == 0 && max == 255,
                name + " channel must span full [0, 255] range, got [" + min + ", " + max + "]");
        helper.assertTrue(mean >= 0.20 && mean <= 0.80,
                name + " channel mean out of healthy range [0.20, 0.80]: " + mean);
    }

    private static double volumeByte(byte[] volume, int x, int y, int z, int channel) {
        int index = CloudNoiseGenerator.VOLUME_CHANNELS
                * (x + y * CloudNoiseGenerator.VOLUME_SIZE + z * CloudNoiseGenerator.VOLUME_SIZE
                        * CloudNoiseGenerator.VOLUME_SIZE)
                + channel;
        return (volume[index] & 0xFF) / 255.0;
    }

    private static double wrappedForwardDelta(double from, double to, double period) {
        double delta = to - from;
        if (delta < 0.0) {
            delta += period;
        }
        return delta;
    }
}
