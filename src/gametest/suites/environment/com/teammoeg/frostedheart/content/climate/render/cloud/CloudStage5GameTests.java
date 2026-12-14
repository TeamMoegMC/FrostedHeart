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

import com.sun.management.ThreadMXBean;
import com.teammoeg.frostedheart.content.climate.render.sky.SkySetting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.management.ManagementFactory;

/**
 * Pure-Java GameTests verifying Stage 5 cloud quality presets, exact cubemap slice coverage across all supported
 * resolutions and slice counts, double-buffered cycle-locked scheduling (swaps, flush triggers, adaptive fast-travel
 * cadence, screenshot settle, zero per-frame allocations), and continuous ray reprojection math.
 */
@GameTestHolder("frostedheart_calculated_sky")
@PrefixGameTestTemplate(false)
public final class CloudStage5GameTests {
    private static final double EPSILON = 1.0e-6;
    private static final ThreadMXBean ALLOCATION_COUNTER = findAllocationCounter();

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudQualityPresetsAndSliceCoverage(GameTestHelper helper) {
        helper.assertTrue(CloudQuality.Preset.byKey("low") == CloudQuality.Preset.LOW,
                "Preset low should resolve by key");
        helper.assertTrue(CloudQuality.Preset.byKey("MEDIUM") == CloudQuality.Preset.MEDIUM,
                "Preset lookup should be case-insensitive");
        helper.assertTrue(CloudQuality.Preset.byKey("high") == CloudQuality.Preset.HIGH,
                "Preset high should resolve by key");
        helper.assertTrue(CloudQuality.Preset.byKey("ultra") == CloudQuality.Preset.ULTRA,
                "Preset ultra should resolve by key");
        helper.assertTrue(CloudQuality.Preset.byKey("unknown") == null,
                "Unknown preset key should return null");

        int defaultFace = CloudQuality.clampFaceSize(SkySetting.CLOUD_FACE_SIZE.defaultValue());
        int defaultSlices = CloudQuality.clampSliceCount(SkySetting.CLOUD_SLICE_COUNT.defaultValue());
        int defaultView = CloudQuality.clampViewSteps(SkySetting.CLOUD_VIEW_STEPS.defaultValue());
        int defaultLight = CloudQuality.clampLightSteps(SkySetting.CLOUD_LIGHT_STEPS.defaultValue());
        helper.assertTrue(CloudQuality.matchingPreset(defaultFace, defaultSlices, defaultView, defaultLight)
                == CloudQuality.Preset.HIGH, "SkySetting cloud quality defaults should match Preset.HIGH");
        helper.assertTrue("custom".equals(CloudQuality.describePreset(384, 6, 48, 4)),
                "Non-preset combinations should describe as custom");

        helper.assertTrue(CloudQuality.clampFaceSize(Double.NaN) == CloudQuality.DEFAULT_FACE_SIZE,
                "NaN face size should fall back to default");
        helper.assertTrue(CloudQuality.clampFaceSize(200.0) == 192, "200 should snap to 192");
        helper.assertTrue(CloudQuality.clampFaceSize(300.0) == 256, "300 should snap to 256");
        helper.assertTrue(CloudQuality.clampFaceSize(400.0) == 384, "400 should snap to 384");
        helper.assertTrue(CloudQuality.clampFaceSize(999.0) == 512, "999 should snap to 512");
        helper.assertTrue(CloudQuality.clampSliceCount(Double.NaN) == CloudQuality.DEFAULT_SLICE_COUNT,
                "NaN slice count should fall back to default");
        helper.assertTrue(CloudQuality.clampSliceCount(2.0) == 1, "2 should snap to 1");
        helper.assertTrue(CloudQuality.clampSliceCount(7.0) == 6, "7 should snap to 6");
        helper.assertTrue(CloudQuality.clampSliceCount(11.0) == 12, "11 should snap to 12");
        helper.assertTrue(CloudQuality.clampSliceCount(20.0) == 16, "20 should snap to 16");
        helper.assertTrue(CloudQuality.clampViewSteps(10.0) == CloudQuality.MIN_VIEW_STEPS,
                "Low view steps should clamp to minimum");
        helper.assertTrue(CloudQuality.clampLightSteps(9.0) == CloudQuality.MAX_LIGHT_STEPS,
                "High light steps should clamp to maximum");

        int[] faces = new int[CloudQuality.MAX_DRAWS_PER_STEP];
        int[] yStarts = new int[CloudQuality.MAX_DRAWS_PER_STEP];
        int[] yHeights = new int[CloudQuality.MAX_DRAWS_PER_STEP];

        for (int faceSize : CloudQuality.SUPPORTED_FACE_SIZES) {
            int sideRows = CloudGeometry.sideFaceActiveRows(faceSize);
            for (int sliceCount : CloudQuality.SUPPORTED_SLICE_COUNTS) {
                int[][] coverage = new int[CloudGeometry.FACE_COUNT][faceSize];
                int totalTexels = 0;
                for (int step = 0; step < sliceCount; step++) {
                    int drawCount = CloudQuality.sliceDrawsForStep(faceSize, sliceCount, step,
                            faces, yStarts, yHeights);
                    helper.assertTrue(drawCount >= 1 && drawCount <= CloudQuality.MAX_DRAWS_PER_STEP,
                            "Draw count out of range: " + drawCount);
                    for (int d = 0; d < drawCount; d++) {
                        int face = faces[d];
                        int yStart = yStarts[d];
                        int yHeight = yHeights[d];
                        helper.assertTrue(face != CloudGeometry.FACE_NEGATIVE_Y,
                                "Slice plan must never march the -Y face");
                        helper.assertTrue(yHeight > 0, "Slice height must be positive");
                        for (int row = yStart; row < yStart + yHeight; row++) {
                            coverage[face][row]++;
                        }
                        totalTexels += faceSize * yHeight;
                    }
                }
                helper.assertTrue(totalTexels == CloudQuality.totalActiveTexels(faceSize),
                        "Total marched texels should equal active upper-hemisphere texels for "
                                + faceSize + " / " + sliceCount);
                for (int face = 0; face < CloudGeometry.FACE_COUNT; face++) {
                    int expectedActive = face == CloudGeometry.FACE_NEGATIVE_Y ? 0
                            : face == CloudGeometry.FACE_POSITIVE_Y ? faceSize : sideRows;
                    for (int row = 0; row < faceSize; row++) {
                        int expectedCount = row < expectedActive ? 1 : 0;
                        helper.assertTrue(coverage[face][row] == expectedCount,
                                "Face " + face + " row " + row + " for " + faceSize + "/" + sliceCount
                                        + " expected count " + expectedCount + ", got " + coverage[face][row]);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudCycleSchedulerSwapAdaptiveAndZeroAlloc(GameTestHelper helper) {
        CloudCycleScheduler scheduler = new CloudCycleScheduler();
        CloudCycleScheduler.Snapshot current = buildSnapshot(0.0, 0.0, 0.0, 0.0, 0.0);

        CloudCycleScheduler.Plan firstPlan = scheduler.planFrame(current, 1.0 / 60.0, false);
        helper.assertTrue(firstPlan.fullFlush, "First frame must trigger synchronous full flush");
        helper.assertTrue(CloudCycleScheduler.FLUSH_INITIAL.equals(firstPlan.flushReason),
                "First flush reason should be initial, got " + firstPlan.flushReason);
        helper.assertTrue(firstPlan.targetCubeIndex == 0 && firstPlan.sliceCountToMarch == 12,
                "First flush should march all 12 slices into cube 0");
        scheduler.commitMarch(firstPlan);
        helper.assertTrue(scheduler.isFrontValid() && scheduler.frontCubeIndex() == 0,
                "Front cube should be 0 and valid after initial flush");

        // Normal walking cadence (4 blocks/s): 1 slice per frame into cube 1, locked snapshot, swaps on slice 12.
        double lockedScrollAtCycleStart = 10.0;
        for (int frame = 0; frame < 12; frame++) {
            current.cameraX = frame * (4.0 / 60.0);
            current.scrollX = lockedScrollAtCycleStart + frame * 0.5;
            CloudCycleScheduler.Plan plan = scheduler.planFrame(current, 1.0 / 60.0, false);
            helper.assertTrue(!plan.fullFlush, "Normal frame " + frame + " should not flush");
            helper.assertTrue(plan.targetCubeIndex == 1, "Back target should be cube 1");
            helper.assertTrue(plan.startSlice == frame && plan.sliceCountToMarch == 1,
                    "Normal cadence should march 1 slice/frame");
            helper.assertTrue(Math.abs(scheduler.backSnapshot().scrollX - lockedScrollAtCycleStart) < EPSILON,
                    "Back snapshot must stay locked to cycle start throughout all 12 slices");
            helper.assertTrue(plan.swapsAfterMarch == (frame == 11),
                    "Cycle should swap only on final slice 11");
            scheduler.commitMarch(plan);
        }
        helper.assertTrue(scheduler.frontCubeIndex() == 1 && scheduler.backCubeIndex() == 0,
                "Front and back cubemap indices should swap atomically on cycle completion");
        helper.assertTrue(Math.abs(scheduler.frontSnapshot().scrollX - lockedScrollAtCycleStart) < EPSILON,
                "Completed back snapshot should become the new front snapshot");

        // Fast travel (32 blocks/s elytra): adaptive cadence doubles to 2 slices/frame -> finishes in 6 frames.
        double startX = current.cameraX;
        double stepDt = 1.0 / 60.0;
        for (int warmup = 0; warmup < 12; warmup++) {
            startX += 32.0 * stepDt;
            current.cameraX = startX;
            CloudCycleScheduler.Plan p = scheduler.planFrame(current, stepDt, false);
            scheduler.commitMarch(p);
        }
        helper.assertTrue(scheduler.isFastTravelActive(),
                "32 blocks/s travel should activate fast-travel cadence, speed=" + scheduler.cameraSpeed());
        // Finish any partial cycle and measure one full fast-travel cycle.
        while (scheduler.isBackInProgress()) {
            startX += 32.0 * stepDt;
            current.cameraX = startX;
            scheduler.commitMarch(scheduler.planFrame(current, stepDt, false));
        }
        int fastFrames = 0;
        int frontBefore = scheduler.frontCubeIndex();
        while (scheduler.frontCubeIndex() == frontBefore && fastFrames < 12) {
            startX += 32.0 * stepDt;
            current.cameraX = startX;
            CloudCycleScheduler.Plan plan = scheduler.planFrame(current, stepDt, false);
            helper.assertTrue(!plan.fullFlush && plan.sliceCountToMarch == 2,
                    "Fast travel should march 2 slices/frame, got " + plan.sliceCountToMarch);
            scheduler.commitMarch(plan);
            fastFrames++;
        }
        helper.assertTrue(fastFrames == 6,
                "12-slice cycle at 2 slices/frame should complete in exactly 6 frames, got " + fastFrames);

        // Zero per-frame allocation check across scheduler + reprojection + slice lookup.
        float[] reproj = new float[4];
        int[] faces = new int[CloudQuality.MAX_DRAWS_PER_STEP];
        int[] yStarts = new int[CloudQuality.MAX_DRAWS_PER_STEP];
        int[] yHeights = new int[CloudQuality.MAX_DRAWS_PER_STEP];
        for (int i = 0; i < 24; i++) {
            current.scrollX = (current.scrollX + 0.1) % CloudMotion.SCROLL_WRAP_METERS;
            CloudCycleScheduler.Plan plan = scheduler.planFrame(current, stepDt, false);
            for (int step = plan.startSlice; step < plan.startSlice + plan.sliceCountToMarch; step++) {
                CloudQuality.sliceDrawsForStep(current.faceSize, current.sliceCount, step, faces, yStarts, yHeights);
            }
            scheduler.commitMarch(plan);
            scheduler.computeReprojection(current.cameraX, current.cameraZ, current.scrollX, current.scrollZ, reproj);
        }
        if (ALLOCATION_COUNTER != null) {
            long threadId = Thread.currentThread().getId();
            long before = ALLOCATION_COUNTER.getThreadAllocatedBytes(threadId);
            for (int i = 0; i < 60; i++) {
                current.scrollX = (current.scrollX + 0.1) % CloudMotion.SCROLL_WRAP_METERS;
                CloudCycleScheduler.Plan plan = scheduler.planFrame(current, stepDt, false);
                for (int step = plan.startSlice; step < plan.startSlice + plan.sliceCountToMarch; step++) {
                    CloudQuality.sliceDrawsForStep(current.faceSize, current.sliceCount, step,
                            faces, yStarts, yHeights);
                }
                scheduler.commitMarch(plan);
                scheduler.computeReprojection(current.cameraX, current.cameraZ, current.scrollX, current.scrollZ,
                        reproj);
            }
            long allocated = ALLOCATION_COUNTER.getThreadAllocatedBytes(threadId) - before;
            helper.assertTrue(allocated == 0L,
                    "CloudCycleScheduler hot path must allocate 0 bytes, allocated " + allocated);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudCycleSchedulerFlushTriggersAndScreenshots(GameTestHelper helper) {
        CloudCycleScheduler scheduler = new CloudCycleScheduler();
        CloudCycleScheduler.Snapshot current = buildSnapshot(0.0, 0.0, 0.0, 100.0, 200.0);
        scheduler.commitMarch(scheduler.planFrame(current, 1.0 / 60.0, false));

        // Teleport > 128 blocks.
        current.cameraX = 200.0;
        CloudCycleScheduler.Plan plan = scheduler.planFrame(current, 1.0 / 60.0, false);
        helper.assertTrue(plan.fullFlush && CloudCycleScheduler.FLUSH_TELEPORT.equals(plan.flushReason),
                "Teleport > 128 blocks should trigger FLUSH_TELEPORT, got " + plan.flushReason);
        scheduler.commitMarch(plan);

        // Sun angle jump > 1 degree.
        double angle = Math.toRadians(28.0 + 2.5);
        current.sunDirectionX = Math.cos(angle);
        current.sunDirectionY = Math.sin(angle);
        plan = scheduler.planFrame(current, 1.0 / 60.0, false);
        helper.assertTrue(plan.fullFlush && CloudCycleScheduler.FLUSH_SUN_JUMP.equals(plan.flushReason),
                "Sun jump > 1 degree should trigger FLUSH_SUN_JUMP, got " + plan.flushReason);
        scheduler.commitMarch(plan);

        // Quality / settings change.
        current.lightSteps = 5;
        plan = scheduler.planFrame(current, 1.0 / 60.0, false);
        helper.assertTrue(plan.fullFlush && CloudCycleScheduler.FLUSH_SETTINGS.equals(plan.flushReason),
                "Quality change should trigger FLUSH_SETTINGS, got " + plan.flushReason);
        scheduler.commitMarch(plan);

        // Weather jump > 0.15.
        current.coverage = 0.85;
        plan = scheduler.planFrame(current, 1.0 / 60.0, false);
        helper.assertTrue(plan.fullFlush && CloudCycleScheduler.FLUSH_WEATHER_JUMP.equals(plan.flushReason),
                "Large coverage jump should trigger FLUSH_WEATHER_JUMP, got " + plan.flushReason);
        scheduler.commitMarch(plan);

        // Explicit flush request.
        scheduler.requestFlush();
        plan = scheduler.planFrame(current, 1.0 / 60.0, false);
        helper.assertTrue(plan.fullFlush && CloudCycleScheduler.FLUSH_REQUESTED.equals(plan.flushReason),
                "requestFlush() should trigger FLUSH_REQUESTED, got " + plan.flushReason);
        scheduler.commitMarch(plan);

        // Resume after prolonged pause (> 1 s).
        scheduler.recordPauseTime(1.5);
        plan = scheduler.planFrame(current, 1.0 / 60.0, false);
        helper.assertTrue(plan.fullFlush && CloudCycleScheduler.FLUSH_PAUSE_RESUME.equals(plan.flushReason),
                "Resume after > 1 s pause should trigger FLUSH_PAUSE_RESUME, got " + plan.flushReason);
        scheduler.commitMarch(plan);

        // Screenshot mode: tiny change triggers synchronous FLUSH_SCREENSHOT, next identical frame does 0 slices.
        current.scrollX += 2.0;
        plan = scheduler.planFrame(current, 1.0 / 60.0, true);
        helper.assertTrue(plan.fullFlush && CloudCycleScheduler.FLUSH_SCREENSHOT.equals(plan.flushReason),
                "Screenshot drift should trigger FLUSH_SCREENSHOT, got " + plan.flushReason);
        scheduler.commitMarch(plan);

        plan = scheduler.planFrame(current, 1.0 / 60.0, true);
        helper.assertTrue(!plan.fullFlush && plan.sliceCountToMarch == 0,
                "Exact settled screenshot frame should march 0 slices, got " + plan.sliceCountToMarch);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudReprojectionAndWrappedDeltaMath(GameTestHelper helper) {
        double forwardWrap = CloudGeometry.wrappedDelta(1.0, CloudMotion.SCROLL_WRAP_METERS - 1.0,
                CloudMotion.SCROLL_WRAP_METERS);
        helper.assertTrue(Math.abs(forwardWrap - 2.0) < EPSILON,
                "Forward scroll wrap delta should be +2.0, got " + forwardWrap);
        double backwardWrap = CloudGeometry.wrappedDelta(CloudMotion.SCROLL_WRAP_METERS - 1.0, 1.0,
                CloudMotion.SCROLL_WRAP_METERS);
        helper.assertTrue(Math.abs(backwardWrap + 2.0) < EPSILON,
                "Backward scroll wrap delta should be -2.0, got " + backwardWrap);

        CloudCycleScheduler scheduler = new CloudCycleScheduler();
        CloudCycleScheduler.Snapshot snap = buildSnapshot(0.0, 0.0, 0.0,
                CloudMotion.SCROLL_WRAP_METERS - 5.0, 100.0);
        scheduler.commitMarch(scheduler.planFrame(snap, 1.0 / 60.0, false));

        // Clouds drift +10 blocks in +X across the 65536 wrap boundary (camera stationary):
        // deltaXZ must be (-10, 0), so looking slightly +X samples straight up in the snapshot.
        float[] reproj = new float[4];
        scheduler.computeReprojection(0.0, 0.0, 5.0, 100.0, reproj);
        helper.assertTrue(Math.abs(reproj[0] + 10.0F) < 1.0e-4F && Math.abs(reproj[1]) < 1.0e-4F,
                "Wind drift +10 X across wrap should yield deltaX = -10, got " + reproj[0]);

        double cloudMidAlt = reproj[2];
        double maxHorizon = reproj[3];
        double[] reprojected = new double[3];
        // A ray pointing at horizontal offset +10 X on the cloud mid-plane should reproject to zenith (0, 1, 0).
        double rayLength = Math.hypot(10.0, cloudMidAlt);
        CloudGeometry.reprojectDirection(10.0 / rayLength, cloudMidAlt / rayLength, 0.0,
                reproj[0], reproj[1], cloudMidAlt, maxHorizon, reprojected);
        helper.assertTrue(Math.abs(reprojected[0]) < 1.0e-3 && reprojected[1] > 0.9999,
                "Drifted cloud at +10 X should reproject back to zenith, got ("
                        + reprojected[0] + ", " + reprojected[1] + ")");

        // Camera moves +20 blocks in +X (scroll stationary, parallaxScale = 1):
        // deltaXZ must be (+20, 0), so looking -20 X behind the player samples zenith in the snapshot.
        scheduler.computeReprojection(20.0, 0.0, CloudMotion.SCROLL_WRAP_METERS - 5.0, 100.0, reproj);
        helper.assertTrue(Math.abs(reproj[0] - 20.0F) < 1.0e-4F,
                "Camera move +20 X should yield deltaX = +20, got " + reproj[0]);
        double behindLength = Math.hypot(20.0, cloudMidAlt);
        CloudGeometry.reprojectDirection(-20.0 / behindLength, cloudMidAlt / behindLength, 0.0,
                reproj[0], reproj[1], cloudMidAlt, maxHorizon, reprojected);
        helper.assertTrue(Math.abs(reprojected[0]) < 1.0e-3 && reprojected[1] > 0.9999,
                "Overhead cloud left -20 X behind moving camera should reproject to zenith, got ("
                        + reprojected[0] + ", " + reprojected[1] + ")");

        // Below-horizon rays stay below the horizon so lower hemisphere never pulls clouds down.
        CloudGeometry.reprojectDirection(0.99, -0.1, 0.0, reproj[0], reproj[1], cloudMidAlt, maxHorizon, reprojected);
        helper.assertTrue(reprojected[1] < 0.0,
                "Below-horizon ray must remain below horizon after reprojection, got y=" + reprojected[1]);
        helper.succeed();
    }

    private static CloudCycleScheduler.Snapshot buildSnapshot(double camX, double camY, double camZ,
            double scrollX, double scrollZ) {
        CloudCycleScheduler.Snapshot snap = new CloudCycleScheduler.Snapshot();
        snap.valid = true;
        snap.cameraX = camX;
        snap.cameraY = camY;
        snap.cameraZ = camZ;
        snap.scrollX = scrollX;
        snap.scrollZ = scrollZ;
        snap.morphPhase = 0.0;
        snap.windDirectionX = 1.0;
        snap.windDirectionZ = 0.0;
        snap.baseAltitude = CloudGeometry.DEFAULT_BASE_ALTITUDE;
        snap.thickness = CloudGeometry.DEFAULT_THICKNESS;
        snap.curvatureRadius = CloudGeometry.DEFAULT_CURVATURE_RADIUS;
        snap.parallaxScale = 1.0;
        double sunElevation = Math.toRadians(28.0);
        snap.sunDirectionX = Math.cos(sunElevation);
        snap.sunDirectionY = Math.sin(sunElevation);
        snap.sunDirectionZ = 0.0;
        snap.coverage = 0.45;
        snap.cloudType = 0.50;
        snap.densityScale = 1.0;
        snap.directLight[0] = 0.7;
        snap.directLight[1] = 0.65;
        snap.directLight[2] = 0.55;
        snap.skyTopLight[0] = 0.1;
        snap.skyTopLight[1] = 0.12;
        snap.skyTopLight[2] = 0.16;
        snap.skyHorizonLight[0] = 0.2;
        snap.skyHorizonLight[1] = 0.22;
        snap.skyHorizonLight[2] = 0.25;
        snap.groundBounceLight[0] = 0.15;
        snap.groundBounceLight[1] = 0.15;
        snap.groundBounceLight[2] = 0.16;
        snap.forwardScatter = 0.80F;
        snap.backScatter = -0.25F;
        snap.backScatterWeight = 0.35F;
        snap.powderStrength = 0.55F;
        snap.groundBounceWeight = 0.45F;
        snap.faceSize = CloudQuality.DEFAULT_FACE_SIZE;
        snap.sliceCount = CloudQuality.DEFAULT_SLICE_COUNT;
        snap.viewSteps = CloudQuality.DEFAULT_VIEW_STEPS;
        snap.lightSteps = CloudQuality.DEFAULT_LIGHT_STEPS;
        snap.computeAerialParams();
        return snap;
    }

    private static ThreadMXBean findAllocationCounter() {
        java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        if (bean instanceof ThreadMXBean sunBean && sunBean.isThreadAllocatedMemorySupported()) {
            if (!sunBean.isThreadAllocatedMemoryEnabled()) {
                sunBean.setThreadAllocatedMemoryEnabled(true);
            }
            return sunBean;
        }
        return null;
    }
}
