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

import javax.annotation.Nullable;

/**
 * Runtime snowfall quality presets and parameter clamping across active near-flake capacity, near box radius, active
 * far-field shell count, and far-field per-shell budget scaling. Pure Java with zero per-frame allocations so
 * server-side GameTests verify preset matching and snapping.
 */
public final class SnowQuality {
    public static final int MINIMUM_MAX_FLAKES = 16384;
    public static final int MAXIMUM_MAX_FLAKES = SnowFlakes.CAPACITY;
    public static final int MAX_FLAKES_STEP = SnowFlakes.STATE_WIDTH;
    public static final int MINIMUM_FAR_SHELLS = 1;
    public static final int MAXIMUM_FAR_SHELLS = SnowFarField.SHELL_COUNT;
    private static final double MATCH_TOLERANCE = 1.0e-3;

    public enum Preset {
        LOW("low", 32768, 12.0, 2, 0.25),
        MEDIUM("medium", 65536, 16.0, 2, 0.50),
        HIGH("high", 98304, 18.0, 3, 0.65),
        ULTRA("ultra", 131072, 20.0, 3, 1.00);

        private final String key;
        private final int maxFlakes;
        private final double nearRadius;
        private final int farShells;
        private final double farBudgetScale;

        Preset(String key, int maxFlakes, double nearRadius, int farShells, double farBudgetScale) {
            this.key = key;
            this.maxFlakes = maxFlakes;
            this.nearRadius = nearRadius;
            this.farShells = farShells;
            this.farBudgetScale = farBudgetScale;
        }

        public String key() {
            return key;
        }

        public int maxFlakes() {
            return maxFlakes;
        }

        public double nearRadius() {
            return nearRadius;
        }

        public int farShells() {
            return farShells;
        }

        public double farBudgetScale() {
            return farBudgetScale;
        }

        @Nullable
        public static Preset byKey(@Nullable String key) {
            if (key == null) {
                return null;
            }
            for (Preset preset : values()) {
                if (preset.key.equalsIgnoreCase(key)) {
                    return preset;
                }
            }
            return null;
        }
    }

    private SnowQuality() {
    }

    /**
     * Clamps and snaps a configured active near-flake capacity to the nearest multiple of SnowFlakes.STATE_WIDTH (512)
     * inside [MINIMUM_MAX_FLAKES, MAXIMUM_MAX_FLAKES].
     */
    public static int clampMaxFlakes(double value) {
        if (!Double.isFinite(value)) {
            return Preset.HIGH.maxFlakes();
        }
        double clamped = Math.max(MINIMUM_MAX_FLAKES, Math.min(MAXIMUM_MAX_FLAKES, value));
        int rows = (int) Math.round(clamped / MAX_FLAKES_STEP);
        return Math.max(MINIMUM_MAX_FLAKES, Math.min(MAXIMUM_MAX_FLAKES, rows * MAX_FLAKES_STEP));
    }

    /**
     * Clamps a configured near-flake box half-side radius to SkySetting.SNOW_NEAR_RADIUS's range.
     */
    public static double clampNearRadius(double value) {
        return clampSetting(SkySetting.SNOW_NEAR_RADIUS, value);
    }

    /**
     * Clamps a configured active far-field shell count to [MINIMUM_FAR_SHELLS, MAXIMUM_FAR_SHELLS].
     */
    public static int clampFarShells(double value) {
        if (!Double.isFinite(value)) {
            return Preset.HIGH.farShells();
        }
        double clamped = Math.max(MINIMUM_FAR_SHELLS, Math.min(MAXIMUM_FAR_SHELLS, value));
        return (int) Math.round(clamped);
    }

    /**
     * Clamps a configured far-field per-shell flake budget scale to SkySetting.SNOW_FAR_BUDGET_SCALE's range.
     */
    public static double clampFarBudgetScale(double value) {
        return clampSetting(SkySetting.SNOW_FAR_BUDGET_SCALE, value);
    }

    /**
     * Returns the Preset whose parameters match the given runtime values within float config tolerance, or null for
     * custom settings.
     */
    @Nullable
    public static Preset matchingPreset(int maxFlakes, double nearRadius, int farShells, double farBudgetScale) {
        int snappedMaxFlakes = clampMaxFlakes(maxFlakes);
        int clampedFarShells = clampFarShells(farShells);
        for (Preset preset : Preset.values()) {
            if (preset.maxFlakes == snappedMaxFlakes
                    && Math.abs(preset.nearRadius - nearRadius) <= MATCH_TOLERANCE
                    && preset.farShells == clampedFarShells
                    && Math.abs(preset.farBudgetScale - farBudgetScale) <= MATCH_TOLERANCE) {
                return preset;
            }
        }
        return null;
    }

    /**
     * Human-readable preset key for status readouts, or "custom" when settings do not match a named preset.
     */
    public static String describePreset(int maxFlakes, double nearRadius, int farShells, double farBudgetScale) {
        Preset preset = matchingPreset(maxFlakes, nearRadius, farShells, farBudgetScale);
        return preset != null ? preset.key() : "custom";
    }

    private static double clampSetting(SkySetting setting, double value) {
        if (!Double.isFinite(value)) {
            return setting.defaultValue();
        }
        return Math.max(setting.minimum(), Math.min(setting.maximum(), value));
    }
}
