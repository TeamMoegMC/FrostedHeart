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
 * Derives volumetric cloud deck parameters (coverage, cloud type, density scale, overcast factor, daylight
 * attenuation, and horizon overcast blend) from TWR's climate and forecast timeline. Preserves IceWeatherLaw's
 * 24h..8h pre-snow halo forecast window, produces humidity-driven non-snow overcast days, shifts to thin polar
 * stratus in extreme cold, and smooths transitions so snowfall onset never pops. Pure Java, zero allocations.
 */
public final class CloudWeatherLaw {
    public static final double HALO_WINDOW_START_HOURS = 24.0;
    public static final double HALO_WINDOW_CAP_HOURS = 20.0;
    public static final double PRE_FRONT_START_HOURS = 12.0;
    public static final double STORM_APPROACH_HOURS = 8.0;
    public static final double POST_SNOW_RECOVERY_HOURS = 6.0;
    public static final double HALO_WINDOW_MAX_COVERAGE = 0.38;
    public static final double STORM_ONSET_COVERAGE = 0.97;
    public static final double MAXIMUM_HUMIDITY = 50.0;
    public static final double HUMID_OVERCAST_START = 28.0;
    public static final double HUMID_OVERCAST_FULL = 48.0;
    public static final double COLD_STRATUS_START_CELSIUS = -35.0;
    public static final double COLD_STRATUS_FULL_CELSIUS = -55.0;
    public static final double SMOOTHING_SECONDS = 6.0;
    public static final double DAY_TIME_SNAP_TICKS = 100.0;
    public static final double MINIMUM_DENSITY_SCALE = 0.1;
    public static final double MAXIMUM_DENSITY_SCALE = 3.0;

    private static final double SYNOPTIC_PERIOD_1_TICKS = 58000.0;
    private static final double SYNOPTIC_PERIOD_2_TICKS = 131000.0;
    private static final double SYNOPTIC_PHASE_1 = 0.4;
    private static final double SYNOPTIC_PHASE_2 = 1.9;
    private static final double DEFAULT_UNKNOWN_HUMIDITY = 10.0;
    private static final double DEFAULT_UNKNOWN_TEMPERATURE = -20.0;
    private static final double DEFAULT_UNKNOWN_WIND = 20.0;

    private double coverage = 0.25;
    private double cloudType = 0.50;
    private double densityScale = 1.0;
    private double targetCoverage = 0.25;
    private double targetCloudType = 0.50;
    private double targetDensityScale = 1.0;
    private double overcastFactor;
    private double daylightAttenuation = 1.0;
    private double horizonOvercast;

    private double pinnedCoverage = Double.NaN;
    private double pinnedCloudType = Double.NaN;
    private double pinnedDensityScale = Double.NaN;
    private double pinnedOvercast = Double.NaN;

    private boolean initialized;
    private boolean snapNext = true;
    private boolean lastClearPinned;
    private double lastDayTicks = Double.NaN;

    public CloudWeatherLaw() {
    }

    /**
     * Advances the cloud weather state for one frame. Allocates nothing.
     */
    public void update(double stepSeconds, double hoursUntilSnow, double hoursSinceSnow, double snowfallIntensity,
            double stormIntensity, boolean isCloudyClimate, double humidity, double temperature, double windLevel,
            double dayTicks, boolean clearWeatherPinned, double daylightDimmingStrength, double horizonOvercastStrength,
            boolean snap) {
        double safeHumidity = Double.isFinite(humidity) ? clamp(humidity, 0.0, MAXIMUM_HUMIDITY)
                : DEFAULT_UNKNOWN_HUMIDITY;
        double safeTemperature = Double.isFinite(temperature) ? temperature : DEFAULT_UNKNOWN_TEMPERATURE;
        double safeWind = Double.isFinite(windLevel) ? clamp(windLevel, 0.0, 100.0) : DEFAULT_UNKNOWN_WIND;
        double synoptic01 = synopticWave(dayTicks);

        double coldStratusFactor = 1.0 - smoothstep(COLD_STRATUS_FULL_CELSIUS, COLD_STRATUS_START_CELSIUS,
                safeTemperature);
        double humidOvercast = smoothstep(HUMID_OVERCAST_START, HUMID_OVERCAST_FULL, safeHumidity);

        double dryCoverage = 0.10 + 0.14 * smoothstep(0.0, HUMID_OVERCAST_START, safeHumidity) + 0.06 * synoptic01;
        double humidCoverage = 0.65 + 0.20 * synoptic01;
        double clearCoverage = lerp(dryCoverage, humidCoverage, humidOvercast);

        double clearType = lerp(0.48 + 0.08 * synoptic01, 0.62, humidOvercast);
        clearType = lerp(clearType, 0.14, coldStratusFactor);

        double windDensityBoost = 0.08 * clamp01(safeWind / 100.0);
        double clearDensity = lerp(0.95, 1.12, humidOvercast) + windDensityBoost;
        clearDensity = lerp(clearDensity, 0.70, coldStratusFactor);

        double computedCoverage = clearCoverage;
        double computedType = clearType;
        double computedDensity = clearDensity;

        if (!clearWeatherPinned) {
            double untilSnow = Double.isNaN(hoursUntilSnow) ? Double.POSITIVE_INFINITY : Math.max(0.0, hoursUntilSnow);
            double sinceSnow = Double.isNaN(hoursSinceSnow) ? Double.POSITIVE_INFINITY : Math.max(0.0, hoursSinceSnow);
            double snow = clamp01(snowfallIntensity);
            double storm = clamp01(stormIntensity);

            if (isCloudyClimate) {
                computedCoverage = Math.max(computedCoverage, 0.78 + 0.06 * synoptic01);
                computedType = Math.max(computedType, 0.65);
                computedDensity = Math.max(computedDensity, 1.15);
            }

            if (untilSnow < HALO_WINDOW_START_HOURS && untilSnow >= STORM_APPROACH_HOURS) {
                double capFade = smoothstep(HALO_WINDOW_START_HOURS, HALO_WINDOW_CAP_HOURS, untilSnow);
                double haloCap = lerp(1.0, HALO_WINDOW_MAX_COVERAGE, capFade);
                computedCoverage = Math.min(computedCoverage, haloCap);
                if (untilSnow < PRE_FRONT_START_HOURS) {
                    double preFront = smoothstep(PRE_FRONT_START_HOURS, STORM_APPROACH_HOURS, untilSnow);
                    computedCoverage = lerp(computedCoverage, HALO_WINDOW_MAX_COVERAGE, preFront);
                    computedType = lerp(computedType, Math.max(computedType, 0.55), preFront);
                    computedDensity = lerp(computedDensity, Math.max(computedDensity, 1.00), preFront);
                }
            } else if (untilSnow < STORM_APPROACH_HOURS) {
                double t = clamp01((STORM_APPROACH_HOURS - untilSnow) / STORM_APPROACH_HOURS);
                double approachCurve = t + 0.32 * t * (1.0 - t);
                double smoothT = smoothstep(0.0, 1.0, t);
                computedCoverage = HALO_WINDOW_MAX_COVERAGE
                        + (STORM_ONSET_COVERAGE - HALO_WINDOW_MAX_COVERAGE) * approachCurve;
                computedType = lerp(Math.max(clearType, 0.55), 0.95, smoothT);
                computedDensity = lerp(Math.max(clearDensity, 1.00), 1.35 + windDensityBoost, smoothT);
            }

            if (sinceSnow < POST_SNOW_RECOVERY_HOURS) {
                double remnant = 1.0 - smoothstep(0.0, POST_SNOW_RECOVERY_HOURS, sinceSnow);
                double postCoverage = lerp(clearCoverage, 0.96, remnant);
                double postType = lerp(clearType, 0.85, remnant);
                double postDensity = lerp(clearDensity, 1.35, remnant);
                computedCoverage = Math.max(computedCoverage, postCoverage);
                computedType = Math.max(computedType, postType);
                computedDensity = Math.max(computedDensity, postDensity);
            }

            if (snow > 0.0) {
                double snowBlend = smoothstep(0.0, 0.25, snow);
                double snowCoverage = 0.96 + 0.04 * storm;
                double snowType = 0.92 + 0.08 * storm;
                double snowDensity = 1.35 + 0.30 * storm;
                computedCoverage = lerp(computedCoverage, Math.max(computedCoverage, snowCoverage), snowBlend);
                computedType = lerp(computedType, Math.max(computedType, snowType), snowBlend);
                computedDensity = lerp(computedDensity, Math.max(computedDensity, snowDensity), snowBlend);
            }
        }

        targetCoverage = Double.isFinite(pinnedCoverage) ? pinnedCoverage : clamp01(computedCoverage);
        targetCloudType = Double.isFinite(pinnedCloudType) ? pinnedCloudType : clamp01(computedType);
        targetDensityScale = Double.isFinite(pinnedDensityScale) ? pinnedDensityScale
                : clamp(computedDensity, MINIMUM_DENSITY_SCALE, MAXIMUM_DENSITY_SCALE);

        boolean timeJumped = Double.isFinite(dayTicks) && Double.isFinite(lastDayTicks)
                && Math.abs(dayTicks - lastDayTicks) > DAY_TIME_SNAP_TICKS;
        lastDayTicks = dayTicks;
        boolean clearPinChanged = clearWeatherPinned != lastClearPinned;
        lastClearPinned = clearWeatherPinned;
        boolean immediate = !initialized || snap || snapNext || timeJumped || clearPinChanged;
        snapNext = false;
        initialized = true;

        coverage = smooth(coverage, targetCoverage, stepSeconds, immediate || Double.isFinite(pinnedCoverage));
        cloudType = smooth(cloudType, targetCloudType, stepSeconds, immediate || Double.isFinite(pinnedCloudType));
        densityScale = smooth(densityScale, targetDensityScale, stepSeconds,
                immediate || Double.isFinite(pinnedDensityScale));

        if (Double.isFinite(pinnedOvercast)) {
            overcastFactor = pinnedOvercast;
        } else {
            double coverageTerm = smoothstep(0.15, 0.96, coverage);
            double densityBoost = clamp01((densityScale - 0.85) / 0.55);
            overcastFactor = clamp01(Math.pow(coverageTerm, 1.35) * (0.88 + 0.12 * densityBoost));
        }

        double dimming = clamp(daylightDimmingStrength, 0.0, 0.9);
        daylightAttenuation = 1.0 - dimming * overcastFactor;
        horizonOvercast = clamp01(horizonOvercastStrength) * overcastFactor;
    }

    /**
     * Resets smoothed state for a new world or level change while preserving active pins.
     */
    public void reset() {
        initialized = false;
        snapNext = true;
        lastClearPinned = false;
        lastDayTicks = Double.NaN;
        coverage = 0.25;
        cloudType = 0.50;
        densityScale = 1.0;
        targetCoverage = 0.25;
        targetCloudType = 0.50;
        targetDensityScale = 1.0;
        overcastFactor = 0.0;
        daylightAttenuation = 1.0;
        horizonOvercast = 0.0;
    }

    /**
     * Makes the next update snap smoothed values immediately to their targets.
     */
    public void snapNextUpdate() {
        snapNext = true;
    }

    public void pinCoverage(double value) {
        double next = Double.isNaN(value) ? Double.NaN : clamp01(value);
        if (Double.doubleToLongBits(next) != Double.doubleToLongBits(pinnedCoverage)) {
            pinnedCoverage = next;
            snapNext = true;
        }
    }

    public void pinCloudType(double value) {
        double next = Double.isNaN(value) ? Double.NaN : clamp01(value);
        if (Double.doubleToLongBits(next) != Double.doubleToLongBits(pinnedCloudType)) {
            pinnedCloudType = next;
            snapNext = true;
        }
    }

    public void pinDensityScale(double value) {
        double next = Double.isNaN(value) ? Double.NaN : clamp(value, MINIMUM_DENSITY_SCALE, MAXIMUM_DENSITY_SCALE);
        if (Double.doubleToLongBits(next) != Double.doubleToLongBits(pinnedDensityScale)) {
            pinnedDensityScale = next;
            snapNext = true;
        }
    }

    public void pinOvercast(double value) {
        double next = Double.isNaN(value) ? Double.NaN : clamp01(value);
        if (Double.doubleToLongBits(next) != Double.doubleToLongBits(pinnedOvercast)) {
            pinnedOvercast = next;
            snapNext = true;
        }
    }

    public void clearPins() {
        pinCoverage(Double.NaN);
        pinCloudType(Double.NaN);
        pinDensityScale(Double.NaN);
        pinOvercast(Double.NaN);
    }

    public double pinnedCoverage() {
        return pinnedCoverage;
    }

    public double pinnedCloudType() {
        return pinnedCloudType;
    }

    public double pinnedDensityScale() {
        return pinnedDensityScale;
    }

    public double pinnedOvercast() {
        return pinnedOvercast;
    }

    public double coverage() {
        return coverage;
    }

    public double cloudType() {
        return cloudType;
    }

    public double densityScale() {
        return densityScale;
    }

    public double targetCoverage() {
        return targetCoverage;
    }

    public double targetCloudType() {
        return targetCloudType;
    }

    public double targetDensityScale() {
        return targetDensityScale;
    }

    public double overcastFactor() {
        return overcastFactor;
    }

    public double daylightAttenuation() {
        return daylightAttenuation;
    }

    public double horizonOvercast() {
        return horizonOvercast;
    }

    /**
     * Slow multi-day synoptic modulation in [0, 1] from synced world dayTicks.
     */
    public static double synopticWave(double dayTicks) {
        if (!Double.isFinite(dayTicks)) {
            return 0.5;
        }
        double wave1 = Math.sin(2.0 * Math.PI * dayTicks / SYNOPTIC_PERIOD_1_TICKS + SYNOPTIC_PHASE_1);
        double wave2 = Math.sin(2.0 * Math.PI * dayTicks / SYNOPTIC_PERIOD_2_TICKS + SYNOPTIC_PHASE_2);
        return clamp01(0.5 + 0.5 * (0.65 * wave1 + 0.35 * wave2));
    }

    private static double smooth(double current, double target, double stepSeconds, boolean immediate) {
        if (immediate || Double.isNaN(current)) {
            return target;
        }
        if (!(stepSeconds > 0.0)) {
            return current;
        }
        return current + (target - current) * (1.0 - Math.exp(-stepSeconds / SMOOTHING_SECONDS));
    }

    private static double smoothstep(double edge0, double edge1, double value) {
        double t = clamp01((value - edge0) / (edge1 - edge0));
        return t * t * (3.0 - 2.0 * t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static double clamp01(double value) {
        if (!(value > 0.0)) {
            return 0.0;
        }
        return Math.min(1.0, value);
    }

    private static double clamp(double value, double min, double max) {
        if (!(value > min)) {
            return min;
        }
        return Math.min(max, value);
    }
}
