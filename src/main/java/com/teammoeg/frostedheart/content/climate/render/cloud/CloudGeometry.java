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

/**
 * Pure geometry math for the curved volumetric cloud shell, OpenGL cubemap face directions, sky-to-world celestial
 * rotation, and horizontal ray reprojection. Holds no client or OpenGL dependencies so server-side GameTests verify
 * the exact formulas shared with the cloud shaders.
 */
public final class CloudGeometry {
    /**
     * Minimum cloud base altitude in blocks above sea level, strictly above the overworld build limit.
     */
    public static final double MIN_BASE_ALTITUDE = 320.0;
    public static final double MAX_BASE_ALTITUDE = 2500.0;
    public static final double DEFAULT_BASE_ALTITUDE = 800.0;
    public static final double MIN_THICKNESS = 120.0;
    public static final double MAX_THICKNESS = 1500.0;
    public static final double DEFAULT_THICKNESS = 550.0;
    public static final double MIN_CURVATURE_RADIUS = 10000.0;
    public static final double MAX_CURVATURE_RADIUS = 100000.0;
    public static final double DEFAULT_CURVATURE_RADIUS = 40000.0;
    /**
     * Minimum vertical clearance in blocks kept between the clamped observer altitude and the cloud base.
     */
    public static final double OBSERVER_CLEARANCE = 64.0;
    /**
     * Extra rows rendered below the horizon on the four side faces so seamless bilinear filtering at y = 0 reads clean
     * transparent clear-sky texels.
     */
    public static final int HORIZON_SKIRT_ROWS = 2;
    public static final double REPROJECTION_MIN_DIR_Y = 0.08;

    public static final int FACE_POSITIVE_X = 0;
    public static final int FACE_NEGATIVE_X = 1;
    public static final int FACE_POSITIVE_Y = 2;
    public static final int FACE_NEGATIVE_Y = 3;
    public static final int FACE_POSITIVE_Z = 4;
    public static final int FACE_NEGATIVE_Z = 5;
    public static final int FACE_COUNT = 6;

    private CloudGeometry() {
    }

    /**
     * Clamps the cloud base altitude in blocks above sea level so clouds never descend into world build height.
     */
    public static double clampBaseAltitude(double baseAltitude) {
        if (!Double.isFinite(baseAltitude)) {
            return DEFAULT_BASE_ALTITUDE;
        }
        return Math.max(MIN_BASE_ALTITUDE, Math.min(MAX_BASE_ALTITUDE, baseAltitude));
    }

    /**
     * Clamps the cloud deck thickness in blocks to its valid range.
     */
    public static double clampThickness(double thickness) {
        if (!Double.isFinite(thickness)) {
            return DEFAULT_THICKNESS;
        }
        return Math.max(MIN_THICKNESS, Math.min(MAX_THICKNESS, thickness));
    }

    /**
     * Clamps the spherical shell curvature radius in blocks to its valid range.
     */
    public static double clampCurvatureRadius(double curvatureRadius) {
        if (!Double.isFinite(curvatureRadius)) {
            return DEFAULT_CURVATURE_RADIUS;
        }
        return Math.max(MIN_CURVATURE_RADIUS, Math.min(MAX_CURVATURE_RADIUS, curvatureRadius));
    }

    /**
     * Clamps the observer altitude above sea level below the cloud base so high flight never breaks shell entry.
     */
    public static double clampObserverAltitude(double observerAboveSea, double baseAltitude) {
        double clampedBase = clampBaseAltitude(baseAltitude);
        double maximumObserver = clampedBase - OBSERVER_CLEARANCE;
        if (!Double.isFinite(observerAboveSea)) {
            return 0.0;
        }
        return Math.min(observerAboveSea, maximumObserver);
    }

    /**
     * Number of active rows starting from row 0 on each side face (+X, -X, +Z, -Z), covering the upper hemisphere plus
     * the horizon skirt below y = 0.
     */
    public static int sideFaceActiveRows(int faceSize) {
        return Math.min(faceSize, faceSize / 2 + HORIZON_SKIRT_ROWS);
    }

    /**
     * Distance along a horizontal ray at y = 0 from the observer to the outer edge of the curved cloud shell.
     */
    public static double maxHorizonDistance(double observerAboveSea, double baseAltitude, double thickness,
            double curvatureRadius) {
        double clampedBase = clampBaseAltitude(baseAltitude);
        double clampedThickness = clampThickness(thickness);
        double clampedRadius = clampCurvatureRadius(curvatureRadius);
        double observerY = clampObserverAltitude(observerAboveSea, clampedBase);
        double observerRadius = clampedRadius + observerY;
        double deltaOuter = (clampedBase + clampedThickness) - observerY;
        return Math.sqrt(deltaOuter * (2.0 * observerRadius + deltaOuter));
    }

    /**
     * Intersects an upward unit ray with the curved cloud shell centered at (0, -curvatureRadius, 0) relative to sea
     * level. Writes the entry distance to result[0] and the exit distance to result[1]. Returns false for rays at or
     * below the horizon (dirY <= 0).
     */
    public static boolean intersectShell(double dirY, double observerAboveSea, double baseAltitude, double thickness,
            double curvatureRadius, double[] result) {
        if (!(dirY > 0.0)) {
            result[0] = 0.0;
            result[1] = 0.0;
            return false;
        }
        double clampedBase = clampBaseAltitude(baseAltitude);
        double clampedThickness = clampThickness(thickness);
        double clampedRadius = clampCurvatureRadius(curvatureRadius);
        double observerY = clampObserverAltitude(observerAboveSea, clampedBase);
        double observerRadius = clampedRadius + observerY;
        double deltaEnter = clampedBase - observerY;
        double deltaExit = deltaEnter + clampedThickness;
        double projection = observerRadius * dirY;
        double discriminantEnter = deltaEnter * (2.0 * observerRadius + deltaEnter);
        double discriminantExit = deltaExit * (2.0 * observerRadius + deltaExit);
        result[0] = discriminantEnter / (Math.sqrt(projection * projection + discriminantEnter) + projection);
        result[1] = discriminantExit / (Math.sqrt(projection * projection + discriminantExit) + projection);
        return true;
    }

    /**
     * Normalized vertical height fraction in [0, 1] inside the curved cloud shell for a point at horizontal offset
     * (offsetX, offsetZ) from the observer and vertical height yAboveSea above sea level.
     */
    public static double heightFraction(double offsetX, double yAboveSea, double offsetZ, double baseAltitude,
            double thickness, double curvatureRadius) {
        double clampedBase = clampBaseAltitude(baseAltitude);
        double clampedThickness = clampThickness(thickness);
        double clampedRadius = clampCurvatureRadius(curvatureRadius);
        double horizontalSquared = offsetX * offsetX + offsetZ * offsetZ;
        double verticalRadius = clampedRadius + yAboveSea;
        double curvedLift = horizontalSquared
                / (Math.sqrt(horizontalSquared + verticalRadius * verticalRadius) + verticalRadius);
        double altitudeAboveSea = yAboveSea + curvedLift;
        double fraction = (altitudeAboveSea - clampedBase) / clampedThickness;
        return Math.max(0.0, Math.min(1.0, fraction));
    }

    /**
     * Unit world direction for an OpenGL cubemap face (OpenGL Specification Table 8.19) at normalized face coordinates
     * u and v in [-1, 1], written to result[0..2].
     */
    public static void faceDirection(int face, double u, double v, double[] result) {
        double x;
        double y;
        double z;
        switch (face) {
            case FACE_POSITIVE_X:
                x = 1.0;
                y = -v;
                z = -u;
                break;
            case FACE_NEGATIVE_X:
                x = -1.0;
                y = -v;
                z = u;
                break;
            case FACE_POSITIVE_Y:
                x = u;
                y = 1.0;
                z = v;
                break;
            case FACE_NEGATIVE_Y:
                x = u;
                y = -1.0;
                z = -v;
                break;
            case FACE_POSITIVE_Z:
                x = u;
                y = -v;
                z = 1.0;
                break;
            case FACE_NEGATIVE_Z:
                x = -u;
                y = -v;
                z = -1.0;
                break;
            default:
                throw new IllegalArgumentException("Unknown cubemap face index: " + face);
        }
        double inverseLength = 1.0 / Math.sqrt(x * x + y * y + z * z);
        result[0] = x * inverseLength;
        result[1] = y * inverseLength;
        result[2] = z * inverseLength;
    }

    /**
     * Transforms a local sky-sphere direction from vanilla LevelRenderer.renderSky's celestial space by
     * R_Y(-90 degrees) * R_X(timeOfDayAngle) into world space, written to result[0..2].
     */
    public static void skyToWorld(double timeOfDayAngle, double localX, double localY, double localZ, double[] result) {
        double cosAngle = Math.cos(timeOfDayAngle);
        double sinAngle = Math.sin(timeOfDayAngle);
        double rotatedY = localY * cosAngle - localZ * sinAngle;
        double rotatedZ = localY * sinAngle + localZ * cosAngle;
        result[0] = -rotatedZ;
        result[1] = rotatedY;
        result[2] = localX;
    }

    /**
     * Shortest signed difference (current - previous) on a periodic coordinate of the given period.
     */
    public static double wrappedDelta(double current, double previous, double period) {
        double delta = current - previous;
        if (!(period > 0.0) || !Double.isFinite(delta)) {
            return 0.0;
        }
        double halfPeriod = 0.5 * period;
        if (delta > halfPeriod) {
            delta -= Math.floor((delta + halfPeriod) / period) * period;
        } else if (delta < -halfPeriod) {
            delta += Math.floor((-delta + halfPeriod) / period) * period;
        }
        return delta;
    }

    /**
     * Reprojects a viewing direction by a horizontal world-space offset deltaXZ at the cloud deck's approximate mid
     * altitude, writing the normalized direction to result[0..2].
     */
    public static void reprojectDirection(double dirX, double dirY, double dirZ, double deltaX, double deltaZ,
            double cloudMidAltitude, double maxHorizonDistance, double[] result) {
        double clampedDirY = Math.max(dirY, REPROJECTION_MIN_DIR_Y);
        double approxDistance = Math.min(cloudMidAltitude / clampedDirY, maxHorizonDistance);
        double rx = dirX * approxDistance + deltaX;
        double ry = dirY * approxDistance;
        double rz = dirZ * approxDistance + deltaZ;
        double length = Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (length > 0.0) {
            double inverseLength = 1.0 / length;
            result[0] = rx * inverseLength;
            result[1] = ry * inverseLength;
            result[2] = rz * inverseLength;
        } else {
            result[0] = dirX;
            result[1] = dirY;
            result[2] = dirZ;
        }
    }
}
