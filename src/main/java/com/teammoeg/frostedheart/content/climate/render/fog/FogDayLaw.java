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
 * The fog day law: calm, humid, non-snowy weather from after sunset to after sunrise forms a valley fog layer with a
 * smooth C1 top and zero extinction above the top.
 * Plain Java with no client types so GameTests can reach it directly. Allocates nothing.
 */
public final class FogDayLaw {
    public static final double TICKS_PER_DAY = 24000.0;
    public static final double TICKS_PER_HOUR = 1000.0;
    /**
     * Sunset (hour 12) to one hour after sunset (hour 13) ramps the valley fog in; three hours after sunrise (hour 3)
     * to four hours after sunrise (hour 4) burns it off.
     */
    public static final double EVENING_START_HOUR = 12.0;
    public static final double EVENING_FULL_HOUR = 13.0;
    public static final double MORNING_HOLD_HOUR = 3.0;
    public static final double MORNING_CLEAR_HOUR = 4.0;
    /**
     * Calm wind level at and below which fog days reach full strength, fading out smoothly above it.
     */
    public static final double CALM_WIND_FULL_LEVEL = 15.0;
    public static final double CALM_WIND_FADE_END_LEVEL = 22.0;
    /**
     * Climate humidity (0 to 50) range over which fog days ramp in, reaching full strength at HUMIDITY_FULL.
     */
    public static final double HUMIDITY_START = 26.0;
    public static final double HUMIDITY_FULL = 30.0;
    public static final double MAXIMUM_HUMIDITY = 50.0;
    /**
     * Seconds over which fog day intensity glides in normal play so midnight humidity steps never pop.
     */
    public static final double INTENSITY_TIME_CONSTANT_SECONDS = 10.0;
    /**
     * Jump in day ticks larger than this snaps the smoothed fog day intensity immediately, as after /time set.
     */
    public static final double DAY_TIME_SNAP_TICKS = 100.0;
    /**
     * Shelter decay length in blocks used for fog days, letting doors and eaves hold fog back gently.
     */
    public static final double DECAY_LENGTH = 2.0;
    /**
     * Height in blocks below topY over which valley fog eases smoothly from full density to 0.
     */
    public static final double TOP_FADE_HEIGHT = 8.0;
    /**
     * Horizontal tiling span in blocks of the slow valley mist coverage modulation, a power of two for exact wrapping.
     */
    public static final int COVERAGE_TILE_BLOCKS = 256;
    public static final int COVERAGE_TILE_MASK = COVERAGE_TILE_BLOCKS - 1;
    /**
     * Amplitude of the horizontal coverage modulation around mean 1.0 (0.7 to 1.3).
     */
    public static final double COVERAGE_MODULATION = 0.3;

    private static final double HORIZONTAL_EPSILON = 1.0e-5;

    private FogDayLaw() {
    }

    /**
     * Continuous hour of the Minecraft day in [0, 24), where 0 is sunrise, 6 is noon, 12 is sunset, and 18 is
     * midnight. Returns NaN when dayTicks is not finite.
     */
    public static double dayHour(double dayTicks) {
        if (!Double.isFinite(dayTicks)) {
            return Double.NaN;
        }
        double wrapped = dayTicks % TICKS_PER_DAY;
        if (wrapped < 0.0) {
            wrapped += TICKS_PER_DAY;
        }
        return wrapped / TICKS_PER_HOUR;
    }

    /**
     * Time-of-day factor in [0, 1]: 1 from one hour after sunset through three hours after sunrise, crossfading over
     * one hour at dusk and dawn, and 0 through midday.
     */
    public static double timeFactor(double dayTicks) {
        double hour = dayHour(dayTicks);
        if (Double.isNaN(hour)) {
            return 0.0;
        }
        if (hour >= EVENING_FULL_HOUR || hour <= MORNING_HOLD_HOUR) {
            return 1.0;
        }
        if (hour > EVENING_START_HOUR && hour < EVENING_FULL_HOUR) {
            return smoothstep(EVENING_START_HOUR, EVENING_FULL_HOUR, hour);
        }
        if (hour > MORNING_HOLD_HOUR && hour < MORNING_CLEAR_HOUR) {
            return 1.0 - smoothstep(MORNING_HOLD_HOUR, MORNING_CLEAR_HOUR, hour);
        }
        return 0.0;
    }

    /**
     * Calm-wind factor in [0, 1]: 1 up to CALM_WIND_FULL_LEVEL, fading smoothly to 0 by CALM_WIND_FADE_END_LEVEL.
     */
    public static double windFactor(double windLevel) {
        if (Double.isNaN(windLevel) || windLevel >= CALM_WIND_FADE_END_LEVEL) {
            return 0.0;
        }
        if (windLevel <= CALM_WIND_FULL_LEVEL) {
            return 1.0;
        }
        return 1.0 - smoothstep(CALM_WIND_FULL_LEVEL, CALM_WIND_FADE_END_LEVEL, windLevel);
    }

    /**
     * Humidity factor in [0, 1]: 0 at or below HUMIDITY_START, ramping smoothly to 1 at HUMIDITY_FULL.
     */
    public static double humidityFactor(double humidity) {
        if (Double.isNaN(humidity) || !(humidity > HUMIDITY_START)) {
            return 0.0;
        }
        if (humidity >= HUMIDITY_FULL) {
            return 1.0;
        }
        return smoothstep(HUMIDITY_START, HUMIDITY_FULL, humidity);
    }

    /**
     * Target fog-day intensity in [0, 1] from smoothed wind level, humidity (0..50), snowfall intensity, and day time.
     */
    public static double targetIntensity(double windLevel, double humidity, double snowfallIntensity, double dayTicks) {
        double clearShare = 1.0 - clamp01(snowfallIntensity);
        if (!(clearShare > 0.0)) {
            return 0.0;
        }
        return timeFactor(dayTicks) * windFactor(windLevel) * humidityFactor(humidity) * clearShare;
    }

    /**
     * Full valley layer extinction per block from calibrated visibility and fog-day intensity.
     */
    public static double extinction(double visibility, double intensity) {
        double clamped = clamp01(intensity);
        if (!(clamped > 0.0)) {
            return 0.0;
        }
        return HeightFog.extinctionFromVisibility(visibility) * clamped;
    }

    /**
     * Smooth vertical density profile in [0, 1]: 1 below topY - TOP_FADE_HEIGHT, cubic smoothstep across the top fade
     * band, and strictly 0 at and above topY.
     */
    public static double heightFactor(double y, double topY) {
        if (y >= topY) {
            return 0.0;
        }
        double bottomY = topY - TOP_FADE_HEIGHT;
        if (y <= bottomY) {
            return 1.0;
        }
        double u = (topY - y) / TOP_FADE_HEIGHT;
        return u * u * (3.0 - 2.0 * u);
    }

    /**
     * Valley fog extinction per block at world height y.
     */
    public static double extinctionAt(double layerExtinction, double y, double topY) {
        if (!(layerExtinction > 0.0)) {
            return 0.0;
        }
        return layerExtinction * heightFactor(y, topY);
    }

    /**
     * Exact closed-form optical depth of the smooth-top valley fog layer along [enter, exit]. Strictly 0 when the
     * whole segment lies at or above topY. Matches snowWalkFogDaySegmentDepth in snow_walk.glsl.
     */
    public static double segmentOpticalDepth(double layerExtinction, double topY, double eyeY, double unitY,
            double enter, double exit) {
        if (!(layerExtinction > 0.0) || !(exit > enter)) {
            return 0.0;
        }
        double enterY = eyeY + enter * unitY;
        double exitY = eyeY + exit * unitY;
        if (enterY >= topY && exitY >= topY) {
            return 0.0;
        }
        double bottomY = topY - TOP_FADE_HEIGHT;
        if (enterY <= bottomY && exitY <= bottomY) {
            return layerExtinction * (exit - enter);
        }
        double deltaY = exitY - enterY;
        if (Math.abs(deltaY) < HORIZONTAL_EPSILON) {
            return layerExtinction * heightFactor(0.5 * (enterY + exitY), topY) * (exit - enter);
        }
        double lowY = Math.min(enterY, exitY);
        double highY = Math.max(enterY, exitY);
        double dsPerDy = (exit - enter) / (highY - lowY);
        double depth = 0.0;
        if (lowY < bottomY) {
            double belowHigh = Math.min(highY, bottomY);
            depth += belowHigh - lowY;
        }
        double bandLow = Math.max(lowY, bottomY);
        double bandHigh = Math.min(highY, topY);
        if (bandHigh > bandLow) {
            double uLow = (topY - bandHigh) / TOP_FADE_HEIGHT;
            double uHigh = (topY - bandLow) / TOP_FADE_HEIGHT;
            depth += TOP_FADE_HEIGHT * (smoothstepIntegral(uHigh) - smoothstepIntegral(uLow));
        }
        return layerExtinction * depth * dsPerDy;
    }

    /**
     * Horizontal coverage multiplier around mean 1.0 from a uniform [0, 1] noise sample.
     */
    public static double coverageFactor(double baseSample, double modulation) {
        if (!(modulation > 0.0)) {
            return 1.0;
        }
        double clampedSample = clamp01(baseSample);
        double clampedModulation = Math.min(1.0, modulation);
        return 1.0 + clampedModulation * (2.0 * clampedSample - 1.0);
    }

    private static double smoothstepIntegral(double u) {
        double u3 = u * u * u;
        return u3 * (1.0 - 0.5 * u);
    }

    private static double smoothstep(double low, double high, double value) {
        double t = clamp01((value - low) / (high - low));
        return t * t * (3.0 - 2.0 * t);
    }

    private static double clamp01(double value) {
        if (!(value > 0.0)) {
            return 0.0;
        }
        return Math.min(1.0, value);
    }
}
