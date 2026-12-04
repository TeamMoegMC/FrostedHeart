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
 * Checks FogPassTiming numeric accessors and reset behavior, and WeatherTimingSummary compact 2-line formatting.
 */
@GameTestHolder("frostedheart_weather")
@PrefixGameTestTemplate(false)
public final class WeatherTimingGameTests {
    private static final double TOLERANCE = 1.0e-9;

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void fogPassTimingNumericAccessorsAndReset(GameTestHelper helper) {
        FogPassTiming timing = new FogPassTiming();
        helper.assertTrue(!timing.hasCpuSamples(), "fresh FogPassTiming must not have CPU samples");
        helper.assertTrue(!timing.hasGpuSamples(true), "fresh FogPassTiming must not have GPU samples");
        checkNear(helper, "fresh total GPU ms", timing.meanTotalGpuMillis(true), 0.0);
        checkNear(helper, "fresh total CPU ms", timing.meanTotalCpuMillis(), 0.0);
        checkNear(helper, "out-of-range low pass GPU ms", timing.meanGpuMillis(-1, true), 0.0);
        checkNear(helper, "out-of-range high pass GPU ms", timing.meanGpuMillis(FogPassTiming.PASS_COUNT + 1, true),
                0.0);

        long clock = 10_000_000L;
        long[] frame1Gpu = {10_000L, 20_000L, 150_000L, 20_000L, 40_000L, 110_000L, 60_000L, 50_000L};
        long[] frame2Gpu = {20_000L, 30_000L, 170_000L, 16_000L, 50_000L, 114_000L, 70_000L, 50_000L};
        recordCpuFrame(timing, clock, 5_000L);
        clock += 5_000_000L;
        recordCpuFrame(timing, clock, 15_000L);
        timing.recordGpuFrame(frame1Gpu);
        timing.recordGpuFrame(frame2Gpu);

        helper.assertTrue(timing.hasCpuSamples() && timing.cpuFrameCount() == 2, "expected 2 CPU frames");
        helper.assertTrue(timing.hasGpuSamples(true) && timing.gpuFrameCount() == 2, "expected 2 GPU frames");
        helper.assertTrue(!timing.hasGpuSamples(false), "hasGpuSamples(false) must be false");
        checkNear(helper, "unsupported GPU total ms", timing.meanTotalGpuMillis(false), 0.0);
        checkNear(helper, "mean inject GPU ms", timing.meanGpuMillis(FogPassTiming.PASS_INJECT, true), 0.160);
        checkNear(helper, "mean integrate GPU ms", timing.meanGpuMillis(FogPassTiming.PASS_INTEGRATE, true), 0.018);
        checkNear(helper, "mean lamp GPU ms", timing.meanGpuMillis(FogPassTiming.PASS_LAMP_GLOW, true), 0.112);

        double sumPassesGpu = 0.0;
        double sumPassesCpu = 0.0;
        for (int pass = 0; pass < FogPassTiming.PASS_COUNT; pass++) {
            sumPassesGpu += timing.meanGpuMillis(pass, true);
            sumPassesCpu += timing.meanCpuMillis(pass);
        }
        checkNear(helper, "mean total GPU equals sum of passes", timing.meanTotalGpuMillis(true), sumPassesGpu);
        checkNear(helper, "mean total GPU value", timing.meanTotalGpuMillis(true), 0.490);
        checkNear(helper, "mean total CPU equals sum of passes", timing.meanTotalCpuMillis(), sumPassesCpu);
        checkNear(helper, "mean total CPU value", timing.meanTotalCpuMillis(), 0.080);

        timing.reset();
        helper.assertTrue(!timing.hasCpuSamples() && timing.cpuFrameCount() == 0, "reset must clear CPU samples");
        helper.assertTrue(!timing.hasGpuSamples(true) && timing.gpuFrameCount() == 0, "reset must clear GPU samples");
        checkNear(helper, "post-reset total GPU ms", timing.meanTotalGpuMillis(true), 0.0);
        checkNear(helper, "post-reset total CPU ms", timing.meanTotalCpuMillis(), 0.0);
        checkNear(helper, "post-reset inject GPU ms", timing.meanGpuMillis(FogPassTiming.PASS_INJECT, true), 0.0);

        long[] postResetGpu = {1_000L, 2_000L, 80_000L, 12_000L, 5_000L, 40_000L, 30_000L, 10_000L};
        timing.recordGpuFrame(postResetGpu);
        helper.assertTrue(timing.gpuFrameCount() == 1, "expected 1 GPU frame after reset");
        checkNear(helper, "post-reset fresh inject GPU ms", timing.meanGpuMillis(FogPassTiming.PASS_INJECT, true),
                0.080);
        checkNear(helper, "post-reset fresh total GPU ms", timing.meanTotalGpuMillis(true), 0.180);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void weatherTimingSummaryFormatsActiveSkippedAndInactiveStates(GameTestHelper helper) {
        String[] blizzardLines = WeatherTimingSummary.format(
                "high", "high", "high",
                "", 0.468, 0.080, 0.158, 0.018, 0.112,
                "", 0.250, 0.044, 0.180, 0.065,
                "skipped", 0.350, 0.050,
                "", 0.024);
        String expectedLine1 = "Weather: GPU 0.942 ms, CPU 0.145 ms (presets: fog high, snow high, clouds high)";
        String expectedLine2 = "Fog 0.468 (inj 0.158, int 0.018, lamp 0.112) | Snow 0.474 (upd 0.250, beh 0.044, "
                + "draw 0.180) | Clouds 0.000 (skipped) | Sky 0.024";
        helper.assertTrue(expectedLine1.equals(blizzardLines[0]),
                "blizzard line 1 mismatch:\n  got:      " + blizzardLines[0] + "\n  expected: " + expectedLine1);
        helper.assertTrue(expectedLine2.equals(blizzardLines[1]),
                "blizzard line 2 mismatch:\n  got:      " + blizzardLines[1] + "\n  expected: " + expectedLine2);

        // Active clouds add into Weather total while Sky stays separate; zero behind pass prints 0.000:
        String[] activeCloudLines = WeatherTimingSummary.format(
                "medium", "low", "custom",
                "", 0.350, 0.050, 0.090, 0.012, 0.060,
                "", 0.110, 0.000, 0.065, 0.030,
                "", 0.200, 0.020,
                "", 0.030);
        String expectedActiveLine1 = "Weather: GPU 0.725 ms, CPU 0.100 ms (presets: fog medium, snow low, clouds "
                + "custom)";
        String expectedActiveLine2 = "Fog 0.350 (inj 0.090, int 0.012, lamp 0.060) | Snow 0.175 (upd 0.110, beh 0.000, "
                + "draw 0.065) | Clouds 0.200 | Sky 0.030";
        helper.assertTrue(expectedActiveLine1.equals(activeCloudLines[0]),
                "active clouds line 1 mismatch: " + activeCloudLines[0]);
        helper.assertTrue(expectedActiveLine2.equals(activeCloudLines[1]),
                "active clouds line 2 mismatch: " + activeCloudLines[1]);

        // Inactive/paused/off systems contribute 0.000 even if non-zero or non-finite values are supplied:
        String[] idleLines = WeatherTimingSummary.format(
                "ultra", "ultra", "high",
                "idle", 0.500, 0.100, Double.NaN, -1.0, 0.100,
                "off", 0.400, 0.050, 0.200, 0.090,
                "paused", 0.150, 0.040,
                "off", 0.025);
        String expectedIdleLine1 = "Weather: GPU 0.000 ms, CPU 0.000 ms (presets: fog ultra, snow ultra, clouds high)";
        String expectedIdleLine2 = "Fog 0.000 (idle) | Snow 0.000 (off) | Clouds 0.000 (paused) | Sky 0.000 (off)";
        helper.assertTrue(expectedIdleLine1.equals(idleLines[0]), "idle line 1 mismatch: " + idleLines[0]);
        helper.assertTrue(expectedIdleLine2.equals(idleLines[1]), "idle line 2 mismatch: " + idleLines[1]);
        helper.succeed();
    }

    private static void recordCpuFrame(FogPassTiming timing, long startNanos, long perPassNanos) {
        long clock = startNanos;
        timing.beginFrame();
        for (int pass = 0; pass < FogPassTiming.PASS_COUNT; pass++) {
            timing.beginSegment(pass, clock);
            clock += perPassNanos;
            timing.endSegment(pass, clock);
        }
        timing.endFrame();
    }

    private static void checkNear(GameTestHelper helper, String what, double actual, double expected) {
        helper.assertTrue(Math.abs(actual - expected) <= TOLERANCE * Math.max(1.0, Math.abs(expected)),
                what + " is " + actual + " instead of " + expected);
    }
}
