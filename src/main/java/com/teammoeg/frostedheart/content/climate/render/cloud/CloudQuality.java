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

import javax.annotation.Nullable;

/**
 * Runtime volumetric cloud quality presets, parameter clamping, and spatial slice partitioning across the five active
 * upper-hemisphere cubemap faces. Pure Java with zero per-frame allocations so server-side GameTests verify exact
 * slice coverage and preset resolution.
 */
public final class CloudQuality {
    public static final int[] SUPPORTED_FACE_SIZES = {192, 256, 384, 512};
    public static final int[] SUPPORTED_SLICE_COUNTS = {1, 6, 12, 16};
    public static final int DEFAULT_FACE_SIZE = 384;
    public static final int DEFAULT_SLICE_COUNT = 12;
    public static final int MIN_VIEW_STEPS = 24;
    public static final int MAX_VIEW_STEPS = 64;
    public static final int DEFAULT_VIEW_STEPS = 48;
    public static final int MIN_LIGHT_STEPS = 3;
    public static final int MAX_LIGHT_STEPS = 5;
    public static final int DEFAULT_LIGHT_STEPS = 4;
    /**
     * Maximum number of face draw rectangles emitted by a single slice step (all 5 active faces when sliceCount == 1).
     */
    public static final int MAX_DRAWS_PER_STEP = 5;

    private static final int[] SIDE_FACES = {
            CloudGeometry.FACE_POSITIVE_X,
            CloudGeometry.FACE_NEGATIVE_X,
            CloudGeometry.FACE_POSITIVE_Z,
            CloudGeometry.FACE_NEGATIVE_Z
    };
    private static final int[] ALL_ACTIVE_FACES = {
            CloudGeometry.FACE_POSITIVE_X,
            CloudGeometry.FACE_NEGATIVE_X,
            CloudGeometry.FACE_POSITIVE_Y,
            CloudGeometry.FACE_POSITIVE_Z,
            CloudGeometry.FACE_NEGATIVE_Z
    };

    public enum Preset {
        LOW("low", 192, 12, 32, 3),
        MEDIUM("medium", 256, 12, 40, 4),
        HIGH("high", 384, 12, 48, 4),
        ULTRA("ultra", 512, 12, 64, 5);

        private final String key;
        private final int faceSize;
        private final int sliceCount;
        private final int viewSteps;
        private final int lightSteps;

        Preset(String key, int faceSize, int sliceCount, int viewSteps, int lightSteps) {
            this.key = key;
            this.faceSize = faceSize;
            this.sliceCount = sliceCount;
            this.viewSteps = viewSteps;
            this.lightSteps = lightSteps;
        }

        public String key() {
            return key;
        }

        public int faceSize() {
            return faceSize;
        }

        public int sliceCount() {
            return sliceCount;
        }

        public int viewSteps() {
            return viewSteps;
        }

        public int lightSteps() {
            return lightSteps;
        }

        @Nullable
        public static Preset byKey(String key) {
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

    private CloudQuality() {
    }

    /**
     * Snaps a configured cubemap face resolution to the nearest supported size in {192, 256, 384, 512}.
     */
    public static int clampFaceSize(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_FACE_SIZE;
        }
        return snapNearest(value, SUPPORTED_FACE_SIZES);
    }

    /**
     * Snaps a configured amortization slice count to the nearest supported value in {1, 6, 12, 16}.
     */
    public static int clampSliceCount(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_SLICE_COUNT;
        }
        return snapNearest(value, SUPPORTED_SLICE_COUNTS);
    }

    /**
     * Clamps the fine ray-march view step count to [MIN_VIEW_STEPS, MAX_VIEW_STEPS].
     */
    public static int clampViewSteps(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_VIEW_STEPS;
        }
        int rounded = (int) Math.round(value);
        return Math.max(MIN_VIEW_STEPS, Math.min(MAX_VIEW_STEPS, rounded));
    }

    /**
     * Clamps the light-march tap count to [MIN_LIGHT_STEPS, MAX_LIGHT_STEPS].
     */
    public static int clampLightSteps(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_LIGHT_STEPS;
        }
        int rounded = (int) Math.round(value);
        return Math.max(MIN_LIGHT_STEPS, Math.min(MAX_LIGHT_STEPS, rounded));
    }

    /**
     * Returns the Preset whose parameters exactly match the given clamped settings, or null for custom settings.
     */
    @Nullable
    public static Preset matchingPreset(int faceSize, int sliceCount, int viewSteps, int lightSteps) {
        for (Preset preset : Preset.values()) {
            if (preset.faceSize == faceSize && preset.sliceCount == sliceCount
                    && preset.viewSteps == viewSteps && preset.lightSteps == lightSteps) {
                return preset;
            }
        }
        return null;
    }

    /**
     * Human-readable preset name for status readouts, or "custom" when settings do not match a named preset.
     */
    public static String describePreset(int faceSize, int sliceCount, int viewSteps, int lightSteps) {
        Preset preset = matchingPreset(faceSize, sliceCount, viewSteps, lightSteps);
        return preset != null ? preset.key() : "custom";
    }

    /**
     * Populates the face index, starting row, and row height for every draw in one cycle slice step without allocating.
     * Across stepIndex in [0, sliceCount), every active texel on +Y (0..faceSize) and all four side faces
     * (0..sideFaceActiveRows) is covered exactly once with zero overlap and zero gaps.
     *
     * @return the number of draw rectangles written into outFaces, outYStarts, and outYHeights (1..MAX_DRAWS_PER_STEP)
     */
    public static int sliceDrawsForStep(int faceSize, int sliceCount, int stepIndex, int[] outFaces, int[] outYStarts,
            int[] outYHeights) {
        int clampedFace = clampFaceSize(faceSize);
        int clampedSlices = clampSliceCount(sliceCount);
        if (stepIndex < 0 || stepIndex >= clampedSlices) {
            throw new IllegalArgumentException("Slice step " + stepIndex + " out of range for " + clampedSlices);
        }
        int sideRows = CloudGeometry.sideFaceActiveRows(clampedFace);
        if (clampedSlices == 1) {
            for (int index = 0; index < ALL_ACTIVE_FACES.length; index++) {
                int face = ALL_ACTIVE_FACES[index];
                outFaces[index] = face;
                outYStarts[index] = 0;
                outYHeights[index] = face == CloudGeometry.FACE_POSITIVE_Y ? clampedFace : sideRows;
            }
            return ALL_ACTIVE_FACES.length;
        }

        int topStrips;
        int sideStrips;
        if (clampedSlices == 6) {
            topStrips = 2;
            sideStrips = 1;
        } else if (clampedSlices == 12) {
            topStrips = 4;
            sideStrips = 2;
        } else {
            topStrips = 4;
            sideStrips = 3;
        }

        if (stepIndex < topStrips) {
            int yStart = (clampedFace * stepIndex) / topStrips;
            int yEnd = (clampedFace * (stepIndex + 1)) / topStrips;
            outFaces[0] = CloudGeometry.FACE_POSITIVE_Y;
            outYStarts[0] = yStart;
            outYHeights[0] = yEnd - yStart;
            return 1;
        }

        int sideIndex = stepIndex - topStrips;
        int sideFaceSlot = sideIndex / sideStrips;
        int strip = sideIndex % sideStrips;
        int yStart = (sideRows * strip) / sideStrips;
        int yEnd = (sideRows * (strip + 1)) / sideStrips;
        outFaces[0] = SIDE_FACES[sideFaceSlot];
        outYStarts[0] = yStart;
        outYHeights[0] = yEnd - yStart;
        return 1;
    }

    /**
     * Active upper-hemisphere texels across all five active faces (excluding the -Y face).
     */
    public static int totalActiveTexels(int faceSize) {
        int clampedFace = clampFaceSize(faceSize);
        int sideRows = CloudGeometry.sideFaceActiveRows(clampedFace);
        return clampedFace * clampedFace + 4 * clampedFace * sideRows;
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
