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
 * Runtime weather fog quality presets and parameter clamping across froxel resolution, shelter range, 3D structures,
 * and lamp glow marching. Pure Java with zero per-frame allocations so server-side GameTests verify preset matching
 * and step-stride snapping.
 */
public final class FogQuality {
    public static final int[] SUPPORTED_LAMP_STEP_CELLS = {1, 2, 4};
    public static final int DEFAULT_LAMP_STEP_CELLS = 4;
    private static final double MATCH_TOLERANCE = 1.0e-3;

    public enum Preset {
        LOW("low", 16, 96.0, 16.0, 48.0, 0.0, 8, 4),
        MEDIUM("medium", 12, 128.0, 24.0, 64.0, 0.0, 6, 4),
        HIGH("high", 10, 160.0, 28.0, 80.0, 0.5, 4, 4),
        ULTRA("ultra", 8, 192.0, 32.0, 96.0, 0.5, 4, 2);

        private final String key;
        private final int froxelDivisor;
        private final double froxelRange;
        private final double fieldRadius;
        private final double structureRange;
        private final double structureErosion;
        private final int lampDivisor;
        private final int lampStepCells;

        Preset(String key, int froxelDivisor, double froxelRange, double fieldRadius, double structureRange,
                double structureErosion, int lampDivisor, int lampStepCells) {
            this.key = key;
            this.froxelDivisor = froxelDivisor;
            this.froxelRange = froxelRange;
            this.fieldRadius = fieldRadius;
            this.structureRange = structureRange;
            this.structureErosion = structureErosion;
            this.lampDivisor = lampDivisor;
            this.lampStepCells = lampStepCells;
        }

        public String key() {
            return key;
        }

        public int froxelDivisor() {
            return froxelDivisor;
        }

        public double froxelRange() {
            return froxelRange;
        }

        public double fieldRadius() {
            return fieldRadius;
        }

        public double structureRange() {
            return structureRange;
        }

        public double structureErosion() {
            return structureErosion;
        }

        public int lampDivisor() {
            return lampDivisor;
        }

        public int lampStepCells() {
            return lampStepCells;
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

    private FogQuality() {
    }

    /**
     * Snaps a configured lamp fog 3D DDA stride to the nearest supported value in {1, 2, 4}.
     */
    public static int clampLampStepCells(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_LAMP_STEP_CELLS;
        }
        return snapNearest(value, SUPPORTED_LAMP_STEP_CELLS);
    }

    /**
     * Clamps a configured lamp glow target divisor to SkySetting.FOG_LAMP_DIVISOR's integer range.
     */
    public static int clampLampDivisor(double value) {
        if (!Double.isFinite(value)) {
            return Preset.HIGH.lampDivisor();
        }
        double clamped = Math.max(SkySetting.FOG_LAMP_DIVISOR.minimum(),
                Math.min(SkySetting.FOG_LAMP_DIVISOR.maximum(), value));
        return (int) Math.round(clamped);
    }

    /**
     * Clamps a configured shelter field radius to SkySetting.FOG_FIELD_RADIUS's range.
     */
    public static double clampFieldRadius(double value) {
        return clampSetting(SkySetting.FOG_FIELD_RADIUS, value);
    }

    /**
     * Clamps a configured fog structure range to SkySetting.FOG_STRUCTURE_RANGE's range.
     */
    public static double clampStructureRange(double value) {
        return clampSetting(SkySetting.FOG_STRUCTURE_RANGE, value);
    }

    /**
     * Clamps a configured fog structure erosion weight to SkySetting.FOG_STRUCTURE_EROSION's range.
     */
    public static double clampStructureErosion(double value) {
        return clampSetting(SkySetting.FOG_STRUCTURE_EROSION, value);
    }

    /**
     * Returns the Preset whose parameters match the given runtime values within float config tolerance, or null for
     * custom settings.
     */
    @Nullable
    public static Preset matchingPreset(int froxelDivisor, double froxelRange, double fieldRadius,
            double structureRange, double structureErosion, int lampDivisor, int lampStepCells) {
        int snappedLampStep = clampLampStepCells(lampStepCells);
        for (Preset preset : Preset.values()) {
            if (preset.froxelDivisor == froxelDivisor
                    && Math.abs(preset.froxelRange - froxelRange) <= MATCH_TOLERANCE
                    && Math.abs(preset.fieldRadius - fieldRadius) <= MATCH_TOLERANCE
                    && Math.abs(preset.structureRange - structureRange) <= MATCH_TOLERANCE
                    && Math.abs(preset.structureErosion - structureErosion) <= MATCH_TOLERANCE
                    && preset.lampDivisor == lampDivisor
                    && preset.lampStepCells == snappedLampStep) {
                return preset;
            }
        }
        return null;
    }

    /**
     * Human-readable preset key for status readouts, or "custom" when settings do not match a named preset.
     */
    public static String describePreset(int froxelDivisor, double froxelRange, double fieldRadius,
            double structureRange, double structureErosion, int lampDivisor, int lampStepCells) {
        Preset preset = matchingPreset(froxelDivisor, froxelRange, fieldRadius, structureRange, structureErosion,
                lampDivisor, lampStepCells);
        return preset != null ? preset.key() : "custom";
    }

    private static double clampSetting(SkySetting setting, double value) {
        if (!Double.isFinite(value)) {
            return setting.defaultValue();
        }
        return Math.max(setting.minimum(), Math.min(setting.maximum(), value));
    }

    private static int snapNearest(double value, int[] supported) {
        int best = supported[0];
        double bestDistance = Math.abs(value - best);
        for (int index = 1; index < supported.length; index++) {
            int candidate = supported[index];
            double distance = Math.abs(value - candidate);
            if (distance < bestDistance) {
                best = candidate;
                bestDistance = distance;
            }
        }
        return best;
    }
}
