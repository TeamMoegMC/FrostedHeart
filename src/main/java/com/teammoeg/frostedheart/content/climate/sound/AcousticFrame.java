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

package com.teammoeg.frostedheart.content.climate.sound;

import java.util.Arrays;

/**
 * Mutable zero-allocation acoustic snapshot passed from the main client thread to the dedicated synthesis thread.
 * All float fields are sanitized to finite values within their documented contract ranges before publication.
 */
public final class AcousticFrame {
    public static final int OCT_FACE_COUNT = 6;
    public static final int FACE_EAST = 0;
    public static final int FACE_WEST = 1;
    public static final int FACE_UP = 2;
    public static final int FACE_DOWN = 3;
    public static final int FACE_SOUTH = 4;
    public static final int FACE_NORTH = 5;

    public static final float[] OCT_AXIS_X = {1.0F, -1.0F, 0.0F, 0.0F, 0.0F, 0.0F};
    public static final float[] OCT_AXIS_Y = {0.0F, 0.0F, 1.0F, -1.0F, 0.0F, 0.0F};
    public static final float[] OCT_AXIS_Z = {0.0F, 0.0F, 0.0F, 0.0F, 1.0F, -1.0F};

    public static final float MIN_PORTAL_CUTOFF_HZ = 180.0F;
    public static final float MAX_PORTAL_CUTOFF_HZ = 12000.0F;
    public static final float MIN_MEAN_FREE_PATH = 1.0F;
    public static final float MAX_MEAN_FREE_PATH = 20.0F;
    public static final float MIN_MEAN_ABSORPTION = 0.04F;
    public static final float MAX_MEAN_ABSORPTION = 0.85F;
    public static final float MIN_SPOT_RADIUS = 0.6F;
    public static final float MAX_SPOT_RADIUS = 2.5F;
    /** Share of a narrow opening's mid, high and draft energy moved to the spot emitter per unit of spotWeight. */
    public static final float SPOT_SHARE_PER_WEIGHT = 0.45F;

    private static final float MIN_VECTOR_LENGTH_SQ = 1.0E-12F;

    // Weather scalars
    public float windNorm;
    public float windDirX;
    public float windDirZ;
    public float snowfallIntensity;
    public float stormIntensity;
    public float blowingAmount;
    public boolean coldEnoughToSnow;

    // Camera pose and medium
    public double eyeX;
    public double eyeY;
    public double eyeZ;
    public float lookX;
    public float lookY;
    public float lookZ;
    public float rightX;
    public float rightY;
    public float rightZ;
    public boolean underwater;

    // 6-face octahedral 3-band energies: +X, -X, +Y, -Y, +Z, -Z
    public final float[] octLow = new float[OCT_FACE_COUNT];
    public final float[] octMid = new float[OCT_FACE_COUNT];
    public final float[] octHigh = new float[OCT_FACE_COUNT];

    // Directional feature vectors and geometry scalars
    public float portalDirX;
    public float portalDirY;
    public float portalDirZ;
    public float portalGain;
    public float portalCutoffHz;
    public float apertureNarrowness;

    public float foliageDirX;
    public float foliageDirY;
    public float foliageDirZ;
    public float foliageGain;

    public float windowHissDirX;
    public float windowHissDirY;
    public float windowHissDirZ;
    public float windowHissGain;

    public float leeFactor;
    public float edgeFactor;
    public float enclosure;
    public float meanFreePath;
    public float meanAbsorption;

    // Narrow-aperture mono spot emitter
    public float spotWeight;
    public float spotMid;
    public float spotHigh;
    public float spotHiss;
    public double spotX;
    public double spotY;
    public double spotZ;
    public float spotRadius;

    // Transition hint incremented on nearby block change or underwater flip
    public int snapGeneration;

    public AcousticFrame() {
        reset();
    }

    /**
     * Energy share of the narrow opening that plays through the spot emitter, {@code 0.45 * spotWeight}.
     */
    public float spotShare() {
        return SPOT_SHARE_PER_WEIGHT * spotWeight;
    }

    /**
     * Resets every field to a silent, finite default state.
     */
    public void reset() {
        windNorm = 0.0F;
        windDirX = 1.0F;
        windDirZ = 0.0F;
        snowfallIntensity = 0.0F;
        stormIntensity = 0.0F;
        blowingAmount = 0.0F;
        coldEnoughToSnow = false;

        eyeX = 0.0;
        eyeY = 0.0;
        eyeZ = 0.0;
        lookX = 0.0F;
        lookY = 0.0F;
        lookZ = -1.0F;
        rightX = 1.0F;
        rightY = 0.0F;
        rightZ = 0.0F;
        underwater = false;

        Arrays.fill(octLow, 0.0F);
        Arrays.fill(octMid, 0.0F);
        Arrays.fill(octHigh, 0.0F);

        portalDirX = 0.0F;
        portalDirY = 0.0F;
        portalDirZ = -1.0F;
        portalGain = 0.0F;
        portalCutoffHz = MAX_PORTAL_CUTOFF_HZ;
        apertureNarrowness = 0.0F;

        foliageDirX = 0.0F;
        foliageDirY = 1.0F;
        foliageDirZ = 0.0F;
        foliageGain = 0.0F;

        windowHissDirX = 0.0F;
        windowHissDirY = 0.0F;
        windowHissDirZ = -1.0F;
        windowHissGain = 0.0F;

        leeFactor = 1.0F;
        edgeFactor = 0.0F;
        enclosure = 0.0F;
        meanFreePath = MAX_MEAN_FREE_PATH;
        meanAbsorption = 0.78F;

        spotWeight = 0.0F;
        spotMid = 0.0F;
        spotHigh = 0.0F;
        spotHiss = 0.0F;
        spotX = 0.0;
        spotY = 0.0;
        spotZ = 0.0;
        spotRadius = 1.0F;

        snapGeneration = 0;
    }

    /**
     * Copies all fields from the given source snapshot without allocating.
     */
    public void copyFrom(AcousticFrame source) {
        windNorm = source.windNorm;
        windDirX = source.windDirX;
        windDirZ = source.windDirZ;
        snowfallIntensity = source.snowfallIntensity;
        stormIntensity = source.stormIntensity;
        blowingAmount = source.blowingAmount;
        coldEnoughToSnow = source.coldEnoughToSnow;

        eyeX = source.eyeX;
        eyeY = source.eyeY;
        eyeZ = source.eyeZ;
        lookX = source.lookX;
        lookY = source.lookY;
        lookZ = source.lookZ;
        rightX = source.rightX;
        rightY = source.rightY;
        rightZ = source.rightZ;
        underwater = source.underwater;

        System.arraycopy(source.octLow, 0, octLow, 0, OCT_FACE_COUNT);
        System.arraycopy(source.octMid, 0, octMid, 0, OCT_FACE_COUNT);
        System.arraycopy(source.octHigh, 0, octHigh, 0, OCT_FACE_COUNT);

        portalDirX = source.portalDirX;
        portalDirY = source.portalDirY;
        portalDirZ = source.portalDirZ;
        portalGain = source.portalGain;
        portalCutoffHz = source.portalCutoffHz;
        apertureNarrowness = source.apertureNarrowness;

        foliageDirX = source.foliageDirX;
        foliageDirY = source.foliageDirY;
        foliageDirZ = source.foliageDirZ;
        foliageGain = source.foliageGain;

        windowHissDirX = source.windowHissDirX;
        windowHissDirY = source.windowHissDirY;
        windowHissDirZ = source.windowHissDirZ;
        windowHissGain = source.windowHissGain;

        leeFactor = source.leeFactor;
        edgeFactor = source.edgeFactor;
        enclosure = source.enclosure;
        meanFreePath = source.meanFreePath;
        meanAbsorption = source.meanAbsorption;

        spotWeight = source.spotWeight;
        spotMid = source.spotMid;
        spotHigh = source.spotHigh;
        spotHiss = source.spotHiss;
        spotX = source.spotX;
        spotY = source.spotY;
        spotZ = source.spotZ;
        spotRadius = source.spotRadius;

        snapGeneration = source.snapGeneration;
    }

    /**
     * Clamps every scalar to its contract range, replaces non-finite values with safe defaults, and normalizes unit
     * direction vectors in place.
     */
    public void sanitize() {
        windNorm = clampFinite(windNorm, 0.0F, 1.0F, 0.0F);
        normalizeWindDir();
        snowfallIntensity = clampFinite(snowfallIntensity, 0.0F, 1.0F, 0.0F);
        stormIntensity = clampFinite(stormIntensity, 0.0F, 1.0F, 0.0F);
        blowingAmount = clampFinite(blowingAmount, 0.0F, 1.0F, 0.0F);

        eyeX = finiteDouble(eyeX, 0.0);
        eyeY = finiteDouble(eyeY, 0.0);
        eyeZ = finiteDouble(eyeZ, 0.0);
        normalizeLook();
        normalizeRight();

        for (int face = 0; face < OCT_FACE_COUNT; face++) {
            octLow[face] = clampFinite(octLow[face], 0.0F, 1.0F, 0.0F);
            octMid[face] = clampFinite(octMid[face], 0.0F, 1.0F, 0.0F);
            octHigh[face] = clampFinite(octHigh[face], 0.0F, 1.0F, 0.0F);
        }

        normalizePortalDir();
        portalGain = clampFinite(portalGain, 0.0F, 1.0F, 0.0F);
        portalCutoffHz = clampFinite(portalCutoffHz, MIN_PORTAL_CUTOFF_HZ, MAX_PORTAL_CUTOFF_HZ, MAX_PORTAL_CUTOFF_HZ);
        apertureNarrowness = clampFinite(apertureNarrowness, 0.0F, 1.0F, 0.0F);

        normalizeFoliageDir();
        foliageGain = clampFinite(foliageGain, 0.0F, 1.0F, 0.0F);

        normalizeWindowHissDir();
        windowHissGain = clampFinite(windowHissGain, 0.0F, 1.0F, 0.0F);

        leeFactor = clampFinite(leeFactor, 0.0F, 1.0F, 1.0F);
        edgeFactor = clampFinite(edgeFactor, 0.0F, 1.0F, 0.0F);
        enclosure = clampFinite(enclosure, 0.0F, 1.0F, 0.0F);
        meanFreePath = clampFinite(meanFreePath, MIN_MEAN_FREE_PATH, MAX_MEAN_FREE_PATH, MAX_MEAN_FREE_PATH);
        meanAbsorption = clampFinite(meanAbsorption, MIN_MEAN_ABSORPTION, MAX_MEAN_ABSORPTION, 0.78F);

        spotWeight = clampFinite(spotWeight, 0.0F, 1.0F, 0.0F);
        if (spotWeight <= 0.0F) {
            spotMid = 0.0F;
            spotHigh = 0.0F;
            spotHiss = 0.0F;
        } else {
            spotMid = clampFinite(spotMid, 0.0F, 1.0F, 0.0F);
            spotHigh = clampFinite(spotHigh, 0.0F, 1.0F, 0.0F);
            spotHiss = clampFinite(spotHiss, 0.0F, 1.0F, 0.0F);
        }
        spotX = finiteDouble(spotX, eyeX);
        spotY = finiteDouble(spotY, eyeY);
        spotZ = finiteDouble(spotZ, eyeZ);
        spotRadius = clampFinite(spotRadius, MIN_SPOT_RADIUS, MAX_SPOT_RADIUS, 1.0F);
    }

    private void normalizeWindDir() {
        float x = finiteFloat(windDirX, 1.0F);
        float z = finiteFloat(windDirZ, 0.0F);
        float lenSq = x * x + z * z;
        if (lenSq < MIN_VECTOR_LENGTH_SQ) {
            windDirX = 1.0F;
            windDirZ = 0.0F;
            return;
        }
        float invLen = (float) (1.0 / Math.sqrt(lenSq));
        windDirX = x * invLen;
        windDirZ = z * invLen;
    }

    private void normalizeLook() {
        float x = finiteFloat(lookX, 0.0F);
        float y = finiteFloat(lookY, 0.0F);
        float z = finiteFloat(lookZ, -1.0F);
        float lenSq = x * x + y * y + z * z;
        if (lenSq < MIN_VECTOR_LENGTH_SQ) {
            lookX = 0.0F;
            lookY = 0.0F;
            lookZ = -1.0F;
            return;
        }
        float invLen = (float) (1.0 / Math.sqrt(lenSq));
        lookX = x * invLen;
        lookY = y * invLen;
        lookZ = z * invLen;
    }

    private void normalizeRight() {
        float x = finiteFloat(rightX, 1.0F);
        float y = finiteFloat(rightY, 0.0F);
        float z = finiteFloat(rightZ, 0.0F);
        float lenSq = x * x + y * y + z * z;
        if (lenSq < MIN_VECTOR_LENGTH_SQ) {
            rightX = 1.0F;
            rightY = 0.0F;
            rightZ = 0.0F;
            return;
        }
        float invLen = (float) (1.0 / Math.sqrt(lenSq));
        rightX = x * invLen;
        rightY = y * invLen;
        rightZ = z * invLen;
    }

    private void normalizePortalDir() {
        float x = finiteFloat(portalDirX, 0.0F);
        float y = finiteFloat(portalDirY, 0.0F);
        float z = finiteFloat(portalDirZ, -1.0F);
        float lenSq = x * x + y * y + z * z;
        if (lenSq < MIN_VECTOR_LENGTH_SQ) {
            portalDirX = 0.0F;
            portalDirY = 0.0F;
            portalDirZ = -1.0F;
            return;
        }
        float invLen = (float) (1.0 / Math.sqrt(lenSq));
        portalDirX = x * invLen;
        portalDirY = y * invLen;
        portalDirZ = z * invLen;
    }

    private void normalizeFoliageDir() {
        float x = finiteFloat(foliageDirX, 0.0F);
        float y = finiteFloat(foliageDirY, 1.0F);
        float z = finiteFloat(foliageDirZ, 0.0F);
        float lenSq = x * x + y * y + z * z;
        if (lenSq < MIN_VECTOR_LENGTH_SQ) {
            foliageDirX = 0.0F;
            foliageDirY = 1.0F;
            foliageDirZ = 0.0F;
            return;
        }
        float invLen = (float) (1.0 / Math.sqrt(lenSq));
        foliageDirX = x * invLen;
        foliageDirY = y * invLen;
        foliageDirZ = z * invLen;
    }

    private void normalizeWindowHissDir() {
        float x = finiteFloat(windowHissDirX, 0.0F);
        float y = finiteFloat(windowHissDirY, 0.0F);
        float z = finiteFloat(windowHissDirZ, -1.0F);
        float lenSq = x * x + y * y + z * z;
        if (lenSq < MIN_VECTOR_LENGTH_SQ) {
            windowHissDirX = 0.0F;
            windowHissDirY = 0.0F;
            windowHissDirZ = -1.0F;
            return;
        }
        float invLen = (float) (1.0 / Math.sqrt(lenSq));
        windowHissDirX = x * invLen;
        windowHissDirY = y * invLen;
        windowHissDirZ = z * invLen;
    }

    private static float finiteFloat(float value, float fallback) {
        return Float.isFinite(value) ? value : fallback;
    }

    private static double finiteDouble(double value, double fallback) {
        return Double.isFinite(value) ? value : fallback;
    }

    private static float clampFinite(float value, float min, float max, float fallback) {
        if (!Float.isFinite(value)) {
            return fallback;
        }
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    /**
     * Zero-allocation triple-buffered snapshot handoff between one writer thread and one reader thread.
     * The writer and reader never access the same AcousticFrame instance simultaneously.
     */
    public static final class SnapshotBuffer {
        private AcousticFrame writeSlot = new AcousticFrame();
        private AcousticFrame readySlot = new AcousticFrame();
        private AcousticFrame readSlot = new AcousticFrame();
        private boolean hasReady = false;

        /**
         * Returns the writer-owned frame for mutation on the producer thread.
         */
        public AcousticFrame beginWrite() {
            return writeSlot;
        }

        /**
         * Sanitizes the writer-owned frame and publishes it atomically as the newest snapshot.
         */
        public void publish() {
            writeSlot.sanitize();
            synchronized (this) {
                AcousticFrame previousReady = readySlot;
                readySlot = writeSlot;
                writeSlot = previousReady;
                hasReady = true;
            }
        }

        /**
         * Acquires the latest published snapshot for the consumer thread.
         */
        public AcousticFrame acquireRead() {
            synchronized (this) {
                if (hasReady) {
                    AcousticFrame previousRead = readSlot;
                    readSlot = readySlot;
                    readySlot = previousRead;
                    hasReady = false;
                }
                return readSlot;
            }
        }

        /**
         * Resets all three slots to their silent default state.
         */
        public synchronized void reset() {
            writeSlot.reset();
            readySlot.reset();
            readSlot.reset();
            hasReady = false;
        }
    }
}
