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

/**
 * The blowing snow law: how strongly wind lifts loose snow off the ground, how tall the drifting layer grows, and the
 * closed-form optical depth of that exponential layer along a ray segment above the real ground height.
 * Plain Java with no client types so GameTests can reach it directly. Allocates nothing.
 */
public final class BlowingSnowLaw {
    /**
     * Wind level at and below which wind does not lift snow off the ground.
     */
    public static final double WIND_START_LEVEL = 45.0;
    /**
     * Wind level at and above which wind reaches full blowing snow strength.
     */
    public static final double WIND_FULL_LEVEL = 80.0;
    /**
     * Minimum freshness kept by old wind-packed snow so gales still raise a low drift.
     */
    public static final double FRESHNESS_FLOOR = 0.3;
    /**
     * Climate hours over which snow freshness decays toward FRESHNESS_FLOOR.
     */
    public static final double FRESHNESS_DECAY_HOURS = 24.0;
    /**
     * Scale height in blocks of light drifting snow near the ground.
     */
    public static final double MINIMUM_HEIGHT_SCALE = 0.5;
    /**
     * Scale height in blocks of full blowing snow above eye level.
     */
    public static final double MAXIMUM_HEIGHT_SCALE = 3.0;
    /**
     * Minimum structure share used to streak blowing snow along the wind when structures are enabled.
     */
    public static final double STRUCTURE_MINIMUM_SHARE = 0.6;
    /**
     * Integer coordinate scales applied to the 3D fog structure pattern so blowing snow streaks longer along the wind
     * without wrapping seams.
     */
    public static final double STRUCTURE_UP_SCALE = 2.0;
    public static final double STRUCTURE_ACROSS_SCALE = 3.0;
    /**
     * Height above ground in multiples of the scale height past which the blowing layer's extinction is negligible.
     */
    public static final double MAXIMUM_HEIGHT_MULTIPLES = 15.0;
    /**
     * Highest hours-since-snow value that the client command and screenshot harness pin.
     */
    public static final double HIGHEST_PINNED_HOURS_SINCE_SNOW = 240.0;

    private BlowingSnowLaw() {
    }

    /**
     * Wind factor in [0, 1] ramping smoothly from WIND_START_LEVEL to WIND_FULL_LEVEL.
     */
    public static double windFactor(double windLevel) {
        if (!(windLevel > WIND_START_LEVEL)) {
            return 0.0;
        }
        if (windLevel >= WIND_FULL_LEVEL) {
            return 1.0;
        }
        double t = (windLevel - WIND_START_LEVEL) / (WIND_FULL_LEVEL - WIND_START_LEVEL);
        return t * t * (3.0 - 2.0 * t);
    }

    /**
     * Snow freshness in [FRESHNESS_FLOOR, 1]. Actively falling snow counts as hour 0, and unknown or infinite hours
     * fall back to FRESHNESS_FLOOR.
     */
    public static double freshness(double hoursSinceSnow, boolean snowing) {
        if (snowing) {
            return 1.0;
        }
        if (Double.isNaN(hoursSinceSnow) || hoursSinceSnow < 0.0 || Double.isInfinite(hoursSinceSnow)) {
            return FRESHNESS_FLOOR;
        }
        return Math.max(FRESHNESS_FLOOR, Math.exp(-hoursSinceSnow / FRESHNESS_DECAY_HOURS));
    }

    /**
     * Blowing snow amount in [0, 1] from the smoothed wind level, climate hours since snow ended, and whether snow is
     * currently falling.
     */
    public static double amount(double windLevel, double hoursSinceSnow, boolean snowing) {
        double wind = windFactor(windLevel);
        if (!(wind > 0.0)) {
            return 0.0;
        }
        return wind * freshness(hoursSinceSnow, snowing);
    }

    /**
     * Exponential scale height in blocks of the blowing layer, growing from MINIMUM_HEIGHT_SCALE to
     * MAXIMUM_HEIGHT_SCALE with the blowing amount.
     */
    public static double heightScale(double amount) {
        double clamped = clamp01(amount);
        return MINIMUM_HEIGHT_SCALE + (MAXIMUM_HEIGHT_SCALE - MINIMUM_HEIGHT_SCALE) * clamped;
    }

    /**
     * Extinction per block right at the ground surface (y = H) from the calibrated ground visibility at full amount.
     */
    public static double groundExtinction(double visibility, double amount) {
        double clamped = clamp01(amount);
        if (!(clamped > 0.0)) {
            return 0.0;
        }
        return HeightFog.extinctionFromVisibility(visibility) * clamped;
    }

    /**
     * Extinction per block at world height y above a column whose real ground height is groundHeight.
     */
    public static double extinctionAt(double groundExtinction, double heightScale, double y, double groundHeight) {
        if (!(groundExtinction > 0.0) || !(heightScale > 0.0) || y < groundHeight) {
            return 0.0;
        }
        double exponent = (y - groundHeight) / heightScale;
        if (exponent > HeightFog.MAXIMUM_EXPONENT) {
            return 0.0;
        }
        return groundExtinction * Math.exp(-exponent);
    }

    /**
     * Closed-form optical depth of the exponential blowing snow layer along the sub-segment of [enter, exit] that lies
     * at or above groundHeight. Matches snowWalkBlowingSegmentDepth in snow_walk.glsl.
     */
    public static double segmentOpticalDepth(double groundExtinction, double heightScale, double groundHeight,
            double eyeY, double unitY, double enter, double exit) {
        if (!(groundExtinction > 0.0) || !(heightScale > 0.0) || !(exit > enter)) {
            return 0.0;
        }
        double enterY = eyeY + enter * unitY;
        double exitY = eyeY + exit * unitY;
        if (enterY < groundHeight && exitY < groundHeight) {
            return 0.0;
        }
        double lowestY = Math.min(enterY, exitY);
        if (lowestY - groundHeight > MAXIMUM_HEIGHT_MULTIPLES * heightScale) {
            return 0.0;
        }
        double clippedEnter = enter;
        double clippedExit = exit;
        double clippedEnterY = enterY;
        double clippedExitY = exitY;
        if (enterY < groundHeight) {
            double cross = (groundHeight - eyeY) / unitY;
            clippedEnter = Math.max(enter, Math.min(exit, cross));
            clippedEnterY = groundHeight;
        } else if (exitY < groundHeight) {
            double cross = (groundHeight - eyeY) / unitY;
            clippedExit = Math.max(enter, Math.min(exit, cross));
            clippedExitY = groundHeight;
        }
        double length = clippedExit - clippedEnter;
        if (!(length > 0.0)) {
            return 0.0;
        }
        double startHeight = Math.max(0.0, clippedEnterY - groundHeight);
        double exponent = startHeight / heightScale;
        if (exponent > HeightFog.MAXIMUM_EXPONENT) {
            return 0.0;
        }
        double startExtinction = groundExtinction * Math.exp(-exponent);
        return HeightFog.opticalDepth(startExtinction, length, clippedExitY - clippedEnterY, heightScale);
    }

    /**
     * Structure share for blowing snow streaks, keeping 0 when fog structures are turned off.
     */
    public static double structureShare(double baseStructureShare) {
        if (!(baseStructureShare > 0.0)) {
            return 0.0;
        }
        return Math.min(1.0, Math.max(baseStructureShare, STRUCTURE_MINIMUM_SHARE));
    }

    private static double clamp01(double value) {
        if (!(value > 0.0)) {
            return 0.0;
        }
        return Math.min(1.0, value);
    }
}
