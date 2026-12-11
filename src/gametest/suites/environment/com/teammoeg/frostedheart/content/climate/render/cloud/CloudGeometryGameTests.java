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

import com.teammoeg.frostedheart.content.climate.render.sky.SkyLight;
import com.teammoeg.frostedheart.content.climate.render.sky.SkySetting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Pure-Java GameTests verifying CloudGeometry's curved shell intersection, above-build-height clamps, OpenGL Table
 * 8.19 cubemap face continuity across all eight upper hemisphere edges, celestial sky-to-world rotation, and
 * horizontal ray reprojection.
 */
@GameTestHolder("frostedheart_calculated_sky")
@PrefixGameTestTemplate(false)
public final class CloudGeometryGameTests {
    private static final double DISTANCE_TOLERANCE = 1.0e-6;
    private static final double DIRECTION_TOLERANCE = 1.0e-12;
    private static final double HEIGHT_TOLERANCE = 1.0e-6;

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void shellIntersectionAboveAtAndBelowHorizon(GameTestHelper helper) {
        double[] hit = new double[2];
        double observerAboveSea = 12.0;
        double baseAltitude = CloudGeometry.DEFAULT_BASE_ALTITUDE;
        double thickness = CloudGeometry.DEFAULT_THICKNESS;
        double curvatureRadius = CloudGeometry.DEFAULT_CURVATURE_RADIUS;

        double[] nonPositiveDirYs = {0.0, -1.0e-6, -0.5, -1.0};
        for (double dirY : nonPositiveDirYs) {
            boolean intersected = CloudGeometry.intersectShell(dirY, observerAboveSea, baseAltitude, thickness,
                    curvatureRadius, hit);
            helper.assertTrue(!intersected && hit[0] == 0.0 && hit[1] == 0.0,
                    "Ray with dirY=" + dirY + " must not intersect the upper cloud shell");
        }

        boolean zenithHit = CloudGeometry.intersectShell(1.0, observerAboveSea, baseAltitude, thickness,
                curvatureRadius, hit);
        helper.assertTrue(zenithHit, "Zenith ray must intersect cloud shell");
        double expectedZenithEnter = baseAltitude - observerAboveSea;
        double expectedZenithExit = expectedZenithEnter + thickness;
        helper.assertTrue(Math.abs(hit[0] - expectedZenithEnter) < DISTANCE_TOLERANCE,
                "Zenith tEnter=" + hit[0] + " expected " + expectedZenithEnter);
        helper.assertTrue(Math.abs(hit[1] - expectedZenithExit) < DISTANCE_TOLERANCE,
                "Zenith tExit=" + hit[1] + " expected " + expectedZenithExit);

        double maxHorizon = CloudGeometry.maxHorizonDistance(observerAboveSea, baseAltitude, thickness,
                curvatureRadius);
        double[] slantedDirYs = {0.01, 0.05, 0.2, 0.5, 0.9, 1.0};
        double previousEnter = Double.POSITIVE_INFINITY;
        double previousExit = Double.POSITIVE_INFINITY;
        for (double dirY : slantedDirYs) {
            boolean intersected = CloudGeometry.intersectShell(dirY, observerAboveSea, baseAltitude, thickness,
                    curvatureRadius, hit);
            helper.assertTrue(intersected, "Upward ray dirY=" + dirY + " must intersect cloud shell");
            helper.assertTrue(hit[0] > 0.0 && hit[1] > hit[0] && hit[1] < maxHorizon,
                    "Invalid shell bounds for dirY=" + dirY + ": tEnter=" + hit[0] + ", tExit=" + hit[1]
                            + ", maxHorizon=" + maxHorizon);
            helper.assertTrue(hit[0] < previousEnter && hit[1] < previousExit,
                    "Shell distances must decrease monotonically with elevation at dirY=" + dirY);
            previousEnter = hit[0];
            previousExit = hit[1];

            double horizontal = Math.sqrt(Math.max(0.0, 1.0 - dirY * dirY));
            double enterFraction = CloudGeometry.heightFraction(horizontal * hit[0], observerAboveSea + dirY * hit[0],
                    0.0, baseAltitude, thickness, curvatureRadius);
            double exitFraction = CloudGeometry.heightFraction(horizontal * hit[1], observerAboveSea + dirY * hit[1],
                    0.0, baseAltitude, thickness, curvatureRadius);
            double midDistance = 0.5 * (hit[0] + hit[1]);
            double midFraction = CloudGeometry.heightFraction(horizontal * midDistance,
                    observerAboveSea + dirY * midDistance, 0.0, baseAltitude, thickness, curvatureRadius);
            helper.assertTrue(Math.abs(enterFraction) < HEIGHT_TOLERANCE,
                    "Entry height fraction=" + enterFraction + " expected 0 for dirY=" + dirY);
            helper.assertTrue(Math.abs(exitFraction - 1.0) < HEIGHT_TOLERANCE,
                    "Exit height fraction=" + exitFraction + " expected 1 for dirY=" + dirY);
            helper.assertTrue(midFraction > 0.1 && midFraction < 0.9,
                    "Midpoint height fraction=" + midFraction + " out of interior range for dirY=" + dirY);
        }

        boolean grazingHit = CloudGeometry.intersectShell(1.0e-7, observerAboveSea, baseAltitude, thickness,
                curvatureRadius, hit);
        helper.assertTrue(grazingHit && Math.abs(hit[1] - maxHorizon) < 1.0,
                "Grazing ray tExit=" + hit[1] + " should converge to maxHorizon=" + maxHorizon);

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void baseAltitudeAndObserverClampsStayAboveBuildHeight(GameTestHelper helper) {
        helper.assertTrue(CloudGeometry.clampBaseAltitude(192.0) == CloudGeometry.MIN_BASE_ALTITUDE,
                "Vanilla cloud height 192 must clamp to >= 320");
        helper.assertTrue(CloudGeometry.clampBaseAltitude(-50.0) == CloudGeometry.MIN_BASE_ALTITUDE,
                "Negative cloud base altitude must clamp to >= 320");
        helper.assertTrue(CloudGeometry.clampBaseAltitude(Double.NaN) == CloudGeometry.DEFAULT_BASE_ALTITUDE,
                "NaN cloud base altitude must fall back to default");
        helper.assertTrue(CloudGeometry.clampBaseAltitude(5000.0) == CloudGeometry.MAX_BASE_ALTITUDE,
                "Excessive cloud base altitude must clamp to maximum");

        double clampedObserver = CloudGeometry.clampObserverAltitude(1200.0, 800.0);
        helper.assertTrue(clampedObserver == 800.0 - CloudGeometry.OBSERVER_CLEARANCE,
                "High observer altitude=" + clampedObserver + " must keep clearance below cloud base");

        double[] hit = new double[2];
        boolean intersected = CloudGeometry.intersectShell(1.0, 2000.0, 192.0, 550.0, 40000.0, hit);
        helper.assertTrue(intersected && Math.abs(hit[0] - CloudGeometry.OBSERVER_CLEARANCE) < DISTANCE_TOLERANCE,
                "Clamped observer must still enter shell cleanly with clearance " + CloudGeometry.OBSERVER_CLEARANCE);

        helper.assertTrue("cloudsEnabled".equals(SkySetting.CLOUDS_ENABLED.key())
                && SkySetting.CLOUDS_ENABLED.isSwitch() && SkySetting.CLOUDS_ENABLED.defaultValue() == 1.0,
                "cloudsEnabled setting must default to on");
        helper.assertTrue(SkySetting.CLOUD_BASE_ALTITUDE.minimum() >= CloudGeometry.MIN_BASE_ALTITUDE,
                "cloudBaseAltitude config minimum must stay >= 320");
        helper.assertTrue(SkySetting.CLOUD_BASE_ALTITUDE.defaultValue() == CloudGeometry.DEFAULT_BASE_ALTITUDE,
                "cloudBaseAltitude default must match CloudGeometry");

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void cubemapFaceDirectionsAndUpperEdgeContinuity(GameTestHelper helper) {
        double[] dirA = new double[3];
        double[] dirB = new double[3];

        double[][] expectedCenters = {
                {1.0, 0.0, 0.0},
                {-1.0, 0.0, 0.0},
                {0.0, 1.0, 0.0},
                {0.0, -1.0, 0.0},
                {0.0, 0.0, 1.0},
                {0.0, 0.0, -1.0}
        };
        for (int face = 0; face < CloudGeometry.FACE_COUNT; face++) {
            CloudGeometry.faceDirection(face, 0.0, 0.0, dirA);
            assertDirectionEquals(helper, "Center of face " + face, dirA, expectedCenters[face]);
        }

        double[] fullEdgeSamples = {-1.0, -0.75, -0.25, 0.0, 0.25, 0.75, 1.0};
        for (double t : fullEdgeSamples) {
            CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_Y, 1.0, t, dirA);
            CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_X, -t, -1.0, dirB);
            assertDirectionEquals(helper, "+Y/+X edge t=" + t, dirA, dirB);

            CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_Y, -1.0, t, dirA);
            CloudGeometry.faceDirection(CloudGeometry.FACE_NEGATIVE_X, t, -1.0, dirB);
            assertDirectionEquals(helper, "+Y/-X edge t=" + t, dirA, dirB);

            CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_Y, t, 1.0, dirA);
            CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_Z, t, -1.0, dirB);
            assertDirectionEquals(helper, "+Y/+Z edge t=" + t, dirA, dirB);

            CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_Y, t, -1.0, dirA);
            CloudGeometry.faceDirection(CloudGeometry.FACE_NEGATIVE_Z, -t, -1.0, dirB);
            assertDirectionEquals(helper, "+Y/-Z edge t=" + t, dirA, dirB);
        }

        double[] upperSideSamples = {-1.0, -0.75, -0.5, -0.25, 0.0};
        for (double v : upperSideSamples) {
            CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_X, -1.0, v, dirA);
            CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_Z, 1.0, v, dirB);
            assertDirectionEquals(helper, "+X/+Z edge v=" + v, dirA, dirB);

            CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_Z, -1.0, v, dirA);
            CloudGeometry.faceDirection(CloudGeometry.FACE_NEGATIVE_X, 1.0, v, dirB);
            assertDirectionEquals(helper, "+Z/-X edge v=" + v, dirA, dirB);

            CloudGeometry.faceDirection(CloudGeometry.FACE_NEGATIVE_X, -1.0, v, dirA);
            CloudGeometry.faceDirection(CloudGeometry.FACE_NEGATIVE_Z, 1.0, v, dirB);
            assertDirectionEquals(helper, "-X/-Z edge v=" + v, dirA, dirB);

            CloudGeometry.faceDirection(CloudGeometry.FACE_NEGATIVE_Z, -1.0, v, dirA);
            CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_X, 1.0, v, dirB);
            assertDirectionEquals(helper, "-Z/+X edge v=" + v, dirA, dirB);
        }

        int faceSize = 256;
        int activeRows = CloudGeometry.sideFaceActiveRows(faceSize);
        helper.assertTrue(activeRows == 130, "Expected 130 active rows for faceSize 256, got " + activeRows);
        double lastUpperV = ((faceSize / 2 - 0.5) / faceSize) * 2.0 - 1.0;
        double firstSkirtV = ((faceSize / 2 + 0.5) / faceSize) * 2.0 - 1.0;
        double secondSkirtV = ((faceSize / 2 + 1.5) / faceSize) * 2.0 - 1.0;
        CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_X, 0.0, lastUpperV, dirA);
        helper.assertTrue(dirA[1] > 0.0, "Row N/2 - 1 must stay above the horizon");
        CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_X, 0.0, firstSkirtV, dirA);
        helper.assertTrue(dirA[1] < 0.0, "First skirt row N/2 must lie below the horizon");
        CloudGeometry.faceDirection(CloudGeometry.FACE_POSITIVE_X, 0.0, secondSkirtV, dirA);
        helper.assertTrue(dirA[1] < 0.0, "Second skirt row N/2 + 1 must lie below the horizon");

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void skyToWorldMatchesSunMoonAndReprojection(GameTestHelper helper) {
        SkyLight sun = new SkyLight();
        double[] world = new double[3];
        double[] angles = {0.0, 0.4, 1.2, Math.PI * 0.5, 2.5, Math.PI, 4.7, 5.9};
        for (double angle : angles) {
            sun.set(SkyLight.Kind.SUN, angle, 1.0);
            CloudGeometry.skyToWorld(angle, 0.0, 1.0, 0.0, world);
            helper.assertTrue(Math.abs(world[0] - sun.x()) < 1.0e-6 && Math.abs(world[1] - sun.y()) < 1.0e-6
                    && Math.abs(world[2]) < DIRECTION_TOLERANCE,
                    "skyToWorld sun mismatch at angle " + angle);

            CloudGeometry.skyToWorld(angle, 0.0, -1.0, 0.0, world);
            helper.assertTrue(Math.abs(world[0] + sun.x()) < 1.0e-6 && Math.abs(world[1] + sun.y()) < 1.0e-6
                    && Math.abs(world[2]) < DIRECTION_TOLERANCE,
                    "skyToWorld moon mismatch at angle " + angle);
        }

        double[] reproj = new double[3];
        double length = Math.sqrt(0.3 * 0.3 + 0.6 * 0.6 + 0.7 * 0.7);
        double dx = 0.3 / length;
        double dy = 0.6 / length;
        double dz = 0.7 / length;
        CloudGeometry.reprojectDirection(dx, dy, dz, 0.0, 0.0, 1075.0, 10000.0, reproj);
        assertDirectionEquals(helper, "Zero-delta reprojection", reproj, new double[]{dx, dy, dz});

        CloudGeometry.reprojectDirection(dx, dy, dz, 120.0, -80.0, 1075.0, 10000.0, reproj);
        double reprojLength = Math.sqrt(reproj[0] * reproj[0] + reproj[1] * reproj[1] + reproj[2] * reproj[2]);
        helper.assertTrue(Math.abs(reprojLength - 1.0) < DIRECTION_TOLERANCE && reproj[0] > dx && reproj[2] < dz,
                "Non-zero reprojection must shift horizontally and stay unit length");

        helper.succeed();
    }

    private static void assertDirectionEquals(GameTestHelper helper, String label, double[] actual, double[] expected) {
        double error = Math.max(Math.abs(actual[0] - expected[0]),
                Math.max(Math.abs(actual[1] - expected[1]), Math.abs(actual[2] - expected[2])));
        helper.assertTrue(error < DIRECTION_TOLERANCE, label + " mismatch: actual=(" + actual[0] + ", " + actual[1]
                + ", " + actual[2] + ") expected=(" + expected[0] + ", " + expected[1] + ", " + expected[2]
                + "), error=" + error);
    }
}
