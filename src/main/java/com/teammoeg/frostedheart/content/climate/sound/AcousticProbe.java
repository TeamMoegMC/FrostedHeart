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

import com.teammoeg.frostedheart.content.climate.render.fog.SnowFaces;

import java.util.Arrays;

/**
 * Unified pure-Java voxel acoustic probe that populates {@link AcousticFrame} geometry fields with zero per-call
 * heap allocation.
 *
 * <p>Combines four geometry stages in one pass:
 * <ol>
 * <li>32-ray world-locked Fibonacci-sphere integer DDA ({@code R_max = 20}, up to 4 solid blocks penetration) using
 * {@link SnowFaces} face masks and {@link AcousticMaterial} 3-band transmission/absorption, normalized against the
 * exact flat-open-plain ray sum.</li>
 * <li>Capped 2048-cell isotropic 3D BFS (triggered only when {@code directOpenShare < 0.35}, throttled to 5 Hz when
 * stationary/walking inside the same block and immediate on block change or voxel jump) with greedy porous
 * line-of-sight string-pulling for exact Euclidean bend polylines and Maekawa diffraction cutoffs.</li>
 * <li>6-sample upwind heightmap lee check plus ravine zenith/horizon contrast.</li>
 * <li>Energy-conserving narrow-aperture spot clustering partitioned with {@link AcousticFrame#spotShare()}.</li>
 * </ol>
 */
public final class AcousticProbe {
    public static final int RAY_COUNT = 64;
    public static final int MAX_RAY_DISTANCE = 28;
    public static final int MAX_WALL_DEPTH = 4;
    public static final int MAX_LEAF_HITS = 3;
    public static final int EXTERIOR_STEPS_FOR_WALL_CREDIT = 4;
    public static final float MIN_TRANSMISSION_LOW = 0.005F;

    public static final int BFS_RADIUS = 24;
    public static final int BFS_DIAMETER = BFS_RADIUS * 2 + 1;
    public static final int BFS_VOLUME = BFS_DIAMETER * BFS_DIAMETER * BFS_DIAMETER;
    public static final int BFS_MAX_VISITED = 3072;
    public static final float BFS_TRIGGER_OPEN_SHARE = 0.35F;
    public static final int BFS_THROTTLE_TICKS = 4;

    private static final float RAY_OPEN_FADE_START = 10.0F;
    private static final float ROOF_COVERAGE_RADIUS = 1.5F;
    private static final float BFS_BUDGET_FADE_START = 0.40F * BFS_MAX_VISITED;

    private static final int BFS_MIN_OPEN_BITS = 5; // strictly > 0.25 (4/16)
    private static final int LEAF_BFS_OPEN_BITS = 14;
    private static final double RAY_EPSILON = 1.0E-9;
    private static final double INF_T = 1.0E30;
    private static final float MIN_VECTOR_LEN_SQ = 1.0E-10F;
    private static final float BAND_LOW_HZ = 150.0F;
    private static final float BAND_MID_HZ = 1000.0F;
    private static final float BAND_HIGH_HZ = 5000.0F;
    private static final float BFS_APERTURE_GAIN_SCALE = 0.24F;
    private static final float BFS_PORTAL_FADE_START = 0.20F;
    private static final float DIRECT_PORTAL_BLEND_FULL = 0.08F;
    private static final float STRUCTURAL_BASE_LOW = 0.16F;
    private static final float STRUCTURAL_BASE_MID = 0.018F;
    private static final float STRUCTURAL_LOW_FADE_START = 8.0F;
    private static final float STRUCTURAL_LOW_FADE_END = 45.0F;
    private static final float STRUCTURAL_MID_FADE_START = 4.0F;
    private static final float STRUCTURAL_MID_FADE_END = 22.0F;
    private static final int[] OVERBURDEN_DX = {
            0, 6, -6, 0, 0,
            12, -12, 0, 0, 8, -8, 8, -8,
            20, -20, 0, 0, 14, -14, 14, -14
    };
    private static final int[] OVERBURDEN_DZ = {
            0, 0, 0, 6, -6,
            0, 0, 12, -12, 8, 8, -8, -8,
            0, 0, 20, -20, 14, 14, -14, -14
    };
    private static final float[] OVERBURDEN_WINDOW = {
            1.00F, 1.00F, 1.00F, 1.00F, 1.00F,
            0.78F, 0.78F, 0.78F, 0.78F, 0.78F, 0.78F, 0.78F, 0.78F,
            0.25F, 0.25F, 0.25F, 0.25F, 0.25F, 0.25F, 0.25F, 0.25F
    };
    private static final float[] LEE_DISTANCES = {3.0F, 6.0F, 12.0F, 18.0F, 24.0F};
    private static final float[] LEE_LATERAL_OFFSETS = {1.5F, 2.0F, 2.5F, 3.5F, 4.5F};
    private static final float FOLIAGE_NORM = 12.0F;
    private static final float WALL_FOLIAGE_MIN_MID = 0.04F;
    private static final double WALL_FOLIAGE_MAX_DIST = 14.0;
    private static final int MOUTH_FOLIAGE_RAY_STRIDE = 2;
    private static final float MOUTH_FOLIAGE_NORM = FOLIAGE_NORM / (float) MOUTH_FOLIAGE_RAY_STRIDE;
    private static final float FOLIAGE_DIFFRACT_HZ = 1400.0F;
    private static final float WINDOW_HISS_NORM = 0.36F;

    private static final int[] NEIGHBOR_DX = {0, 0, 0, 0, -1, 1};
    private static final int[] NEIGHBOR_DY = {-1, 1, 0, 0, 0, 0};
    private static final int[] NEIGHBOR_DZ = {0, 0, -1, 1, 0, 0};

    private static final float[] RAY_X = new float[RAY_COUNT];
    private static final float[] RAY_Y = new float[RAY_COUNT];
    private static final float[] RAY_Z = new float[RAY_COUNT];
    public static final float OPEN_PLAIN_NORM;

    static {
        double goldenAngle = Math.PI * (3.0 - Math.sqrt(5.0));
        for (int i = 0; i < RAY_COUNT; i++) {
            double y = 1.0 - (2.0 * i + 1.0) / (double) RAY_COUNT;
            double horizontalRadius = Math.sqrt(Math.max(0.0, 1.0 - y * y));
            double theta = goldenAngle * i;
            RAY_X[i] = (float) (horizontalRadius * Math.cos(theta));
            RAY_Y[i] = (float) y;
            RAY_Z[i] = (float) (horizontalRadius * Math.sin(theta));
        }
        OPEN_PLAIN_NORM = computeOpenPlainNorm();
    }

    // Pre-allocated ray-pass scratch arrays
    private final float[] octLow = new float[AcousticFrame.OCT_FACE_COUNT];
    private final float[] octMid = new float[AcousticFrame.OCT_FACE_COUNT];
    private final float[] octHigh = new float[AcousticFrame.OCT_FACE_COUNT];
    private final float[] openOctMid = new float[AcousticFrame.OCT_FACE_COUNT];
    private final float[] openOctHigh = new float[AcousticFrame.OCT_FACE_COUNT];
    private final float[] bfsOctLow = new float[AcousticFrame.OCT_FACE_COUNT];
    private final float[] bfsOctMid = new float[AcousticFrame.OCT_FACE_COUNT];
    private final float[] bfsOctHigh = new float[AcousticFrame.OCT_FACE_COUNT];
    private final float[] structOctLow = new float[AcousticFrame.OCT_FACE_COUNT];
    private final float[] structOctMid = new float[AcousticFrame.OCT_FACE_COUNT];

    // Pre-allocated single-ray output scratch
    private final RayResult rayResult = new RayResult();

    // Pre-allocated BFS state (O(1) stamp clear, zero per-tick allocations)
    private final int[] bfsStamp = new int[BFS_VOLUME];
    private final int[] bfsParent = new int[BFS_VOLUME];
    private final byte[] bfsMinOpenBits = new byte[BFS_VOLUME];
    private final byte[] bfsDepth = new byte[BFS_VOLUME];
    private final int[] bfsQueue = new int[BFS_MAX_VISITED];
    private final int[] bfsPathX = new int[BFS_MAX_VISITED];
    private final int[] bfsPathY = new int[BFS_MAX_VISITED];
    private final int[] bfsPathZ = new int[BFS_MAX_VISITED];
    private final float[] tautX = new float[BFS_MAX_VISITED];
    private final float[] tautY = new float[BFS_MAX_VISITED];
    private final float[] tautZ = new float[BFS_MAX_VISITED];
    private int currentBfsStamp = 0;

    // Cached BFS state across throttled ticks
    private boolean bfsValid;
    private boolean bfsFound;
    private int lastBfsTick = Integer.MIN_VALUE;
    private int lastBfsEyeBlockX = Integer.MIN_VALUE;
    private int lastBfsEyeBlockY = Integer.MIN_VALUE;
    private int lastBfsEyeBlockZ = Integer.MIN_VALUE;
    private double cachedBendX;
    private double cachedBendY;
    private double cachedBendZ;
    private double cachedMouthX;
    private double cachedMouthY;
    private double cachedMouthZ;
    private double cachedApertureX;
    private double cachedApertureY;
    private double cachedApertureZ;
    private float cachedTailPathLen; // length from cachedBend to cachedMouth (0 when straight LOS)
    private boolean cachedStraightLos;
    private float cachedMinOpenShare;
    private float cachedMouthFoliageGain;

    // Last-probe diagnostic readouts (zero alloc, used by GameTests and /weatherSound)
    private float lastDirectOpenShare;
    private boolean lastBfsRan;
    private boolean lastBfsFound;
    private int lastBfsVisitedCount;
    private int lastBfsEnqueuedCount;
    private float lastBfsPathLength;
    private float lastBfsDelta;
    private int lastOpenRayCount;
    private float lastSkyDepth;

    /**
     * Resets cached BFS state (for example on dimension change or world unload).
     */
    public void reset() {
        bfsValid = false;
        bfsFound = false;
        cachedMouthFoliageGain = 0.0F;
        lastBfsTick = Integer.MIN_VALUE;
        lastBfsEyeBlockX = Integer.MIN_VALUE;
        lastBfsEyeBlockY = Integer.MIN_VALUE;
        lastBfsEyeBlockZ = Integer.MIN_VALUE;
        lastDirectOpenShare = 0.0F;
        lastBfsRan = false;
        lastBfsFound = false;
        lastBfsVisitedCount = 0;
        lastBfsEnqueuedCount = 0;
        lastBfsPathLength = 0.0F;
        lastBfsDelta = 0.0F;
        lastOpenRayCount = 0;
        lastSkyDepth = 0.0F;
    }

    /**
     * Convenience overload that forces an immediate BFS evaluation when sheltered (used in GameTests).
     */
    public void probe(AcousticBlockReader reader, double eyeX, double eyeY, double eyeZ,
            float windDirX, float windDirZ, AcousticFrame outFrame) {
        probe(reader, eyeX, eyeY, eyeZ, windDirX, windDirZ, 0, true, outFrame);
    }

    /**
     * Probes the voxel environment around {@code (eyeX, eyeY, eyeZ)} and writes all geometry, portal, foliage,
     * window hiss, lee, room, and spot-emitter fields into {@code outFrame}. Allocates nothing.
     */
    public void probe(AcousticBlockReader reader, double eyeX, double eyeY, double eyeZ,
            float windDirX, float windDirZ, int tickCount, boolean forceImmediate, AcousticFrame outFrame) {
        Arrays.fill(octLow, 0.0F);
        Arrays.fill(octMid, 0.0F);
        Arrays.fill(octHigh, 0.0F);
        Arrays.fill(openOctMid, 0.0F);
        Arrays.fill(openOctHigh, 0.0F);
        Arrays.fill(bfsOctLow, 0.0F);
        Arrays.fill(bfsOctMid, 0.0F);
        Arrays.fill(bfsOctHigh, 0.0F);

        float windLenSq = windDirX * windDirX + windDirZ * windDirZ;
        float normWindX;
        float normWindZ;
        if (windLenSq < MIN_VECTOR_LEN_SQ) {
            normWindX = 1.0F;
            normWindZ = 0.0F;
        } else {
            float invWind = (float) (1.0 / Math.sqrt(windLenSq));
            normWindX = windDirX * invWind;
            normWindZ = windDirZ * invWind;
        }
        float upwindX = -normWindX;
        float upwindZ = -normWindZ;

        int eyeBlockX = floorToInt(eyeX);
        int eyeBlockY = floorToInt(eyeY);
        int eyeBlockZ = floorToInt(eyeZ);
        float roofCoverage = computeRoofCoverage(reader, eyeX, eyeY, eyeZ);

        float directOpenEnergySum = 0.0F;
        int openRayCount = 0;
        float openDirSumX = 0.0F;
        float openDirSumY = 0.0F;
        float openDirSumZ = 0.0F;
        float openDistWeightedSum = 0.0F;
        float openWeightSum = 0.0F;

        float foliageVecX = 0.0F;
        float foliageVecY = 0.0F;
        float foliageVecZ = 0.0F;
        float foliageTotal = 0.0F;

        float windowHissVecX = 0.0F;
        float windowHissVecY = 0.0F;
        float windowHissVecZ = 0.0F;
        float windowHissTotal = 0.0F;

        float hitDistSum = 0.0F;
        float absorptionSum = 0.0F;
        int absorptionCount = 0;

        int horizRayCount = 0;
        float horizOpenSum = 0.0F;
        int upperRayCount = 0;
        float upperOpenSum = 0.0F;
        float upperNearBlockedSum = 0.0F;

        // 1. 32-ray world-locked Fibonacci-sphere DDA
        for (int i = 0; i < RAY_COUNT; i++) {
            float rx = RAY_X[i];
            float ry = RAY_Y[i];
            float rz = RAY_Z[i];
            marchRay(reader, eyeX, eyeY, eyeZ, rx, ry, rz, rayResult);

            hitDistSum += rayResult.hitDist;
            if (rayResult.recordedHit) {
                absorptionSum += rayResult.hitAbsorption;
                absorptionCount++;
            }

            if (rayResult.eL > 0.0F || rayResult.eM > 0.0F || rayResult.eH > 0.0F) {
                projectOctahedral(rx, ry, rz, rayResult.eL, rayResult.eM, rayResult.eH, octLow, octMid, octHigh);
            }

            if (rayResult.directOpenCredit > 0.0F) {
                float credit = rayResult.directOpenCredit;
                directOpenEnergySum += credit;
                openRayCount++;
                openDirSumX += rx * credit;
                openDirSumY += ry * credit;
                openDirSumZ += rz * credit;
                float apertureDist = rayResult.firstExteriorDist >= 0.0F ? rayResult.firstExteriorDist : rayResult.hitDist;
                openDistWeightedSum += apertureDist * credit;
                openWeightSum += credit;
                projectOctahedralMidHigh(rx, ry, rz, rayResult.eM, rayResult.eH, openOctMid, openOctHigh);
            }

            if (Math.abs(ry) < 0.45F) {
                horizRayCount++;
                horizOpenSum += rayResult.directOpenCredit;
            }
            if (ry >= -0.15F) {
                upperRayCount++;
                if (rayResult.directOpenCredit > 0.0F) {
                    upperOpenSum += rayResult.directOpenCredit;
                } else if (rayResult.recordedHit) {
                    upperNearBlockedSum += smoothstep(18.0F, 2.0F, rayResult.hitDist);
                }
            }

            if (rayResult.foliageWeight > 0.0F) {
                foliageVecX += rx * rayResult.foliageWeight;
                foliageVecY += ry * rayResult.foliageWeight;
                foliageVecZ += rz * rayResult.foliageWeight;
                foliageTotal += rayResult.foliageWeight;
            }

            if (rayResult.glassCreditHigh > 0.0F) {
                windowHissVecX += rx * rayResult.glassCreditHigh;
                windowHissVecY += ry * rayResult.glassCreditHigh;
                windowHissVecZ += rz * rayResult.glassCreditHigh;
                windowHissTotal += rayResult.glassCreditHigh;
            }
        }

        // Normalize direct octahedral bands by OPEN_PLAIN_NORM and clamp each band sum to <= 1.0
        float invPlainNorm = 1.0F / OPEN_PLAIN_NORM;
        for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
            octLow[face] *= invPlainNorm;
            octMid[face] *= invPlainNorm;
            octHigh[face] *= invPlainNorm;
            openOctMid[face] *= invPlainNorm;
            openOctHigh[face] *= invPlainNorm;
        }
        clampBandSum(octLow);
        clampBandSum(octMid);
        clampBandSum(octHigh);

        float directOpenShare = clamp(directOpenEnergySum * invPlainNorm, 0.0F, 1.0F);
        float horizOpenShare = horizRayCount > 0 ? clamp(horizOpenSum / horizRayCount, 0.0F, 1.0F) : 0.0F;
        float upperOpenShare = upperRayCount > 0 ? clamp(upperOpenSum / upperRayCount, 0.0F, 1.0F) : 0.0F;
        float upperNearBlockedShare = upperRayCount > 0 ? clamp(upperNearBlockedSum / upperRayCount, 0.0F, 1.0F) : 0.0F;

        lastDirectOpenShare = directOpenShare;
        lastOpenRayCount = openRayCount;

        // 2. Capped isotropic 3D BFS for sheltered / cave / doorway diffraction
        boolean shouldHaveBfs = directOpenShare < BFS_TRIGGER_OPEN_SHARE && roofCoverage > 0.0F;
        boolean bfsRanNow = false;
        if (shouldHaveBfs) {
            boolean movedVoxel = eyeBlockX != lastBfsEyeBlockX
                    || eyeBlockY != lastBfsEyeBlockY
                    || eyeBlockZ != lastBfsEyeBlockZ;
            boolean tickElapsed = lastBfsTick == Integer.MIN_VALUE
                    || (tickCount - lastBfsTick) >= BFS_THROTTLE_TICKS
                    || tickCount < lastBfsTick;
            if (forceImmediate || !bfsValid || movedVoxel || tickElapsed) {
                runBfs(reader, eyeX, eyeY, eyeZ, eyeBlockX, eyeBlockY, eyeBlockZ);
                bfsValid = true;
                lastBfsTick = tickCount;
                lastBfsEyeBlockX = eyeBlockX;
                lastBfsEyeBlockY = eyeBlockY;
                lastBfsEyeBlockZ = eyeBlockZ;
                bfsRanNow = true;
            }
        } else {
            bfsValid = false;
            bfsFound = false;
            cachedMouthFoliageGain = 0.0F;
            lastBfsVisitedCount = 0;
            lastBfsEnqueuedCount = 0;
        }
        lastBfsRan = bfsRanNow;
        lastBfsFound = bfsValid && bfsFound;

        float bfsBendDirX = upwindX;
        float bfsBendDirY = 0.0F;
        float bfsBendDirZ = upwindZ;
        float bfsPathLen = 0.0F;
        float bfsDelta = 0.0F;
        float bfsCutoffHz = AcousticFrame.MAX_PORTAL_CUTOFF_HZ;
        float bfsBaseGain = 0.0F;
        float bfsApertureDist = 2.0F;

        float shelterPortalFade = smoothstep(BFS_TRIGGER_OPEN_SHARE, BFS_PORTAL_FADE_START, directOpenShare);
        if (lastBfsFound && shelterPortalFade > 0.0F) {
            double toBendX = cachedBendX - eyeX;
            double toBendY = cachedBendY - eyeY;
            double toBendZ = cachedBendZ - eyeZ;
            double distToBend = Math.sqrt(toBendX * toBendX + toBendY * toBendY + toBendZ * toBendZ);
            if (distToBend > 1.0E-6) {
                bfsBendDirX = (float) (toBendX / distToBend);
                bfsBendDirY = (float) (toBendY / distToBend);
                bfsBendDirZ = (float) (toBendZ / distToBend);
            }

            double toMouthX = cachedMouthX - eyeX;
            double toMouthY = cachedMouthY - eyeY;
            double toMouthZ = cachedMouthZ - eyeZ;
            double directDist = Math.sqrt(toMouthX * toMouthX + toMouthY * toMouthY + toMouthZ * toMouthZ);

            if (cachedStraightLos) {
                bfsPathLen = (float) directDist;
                bfsDelta = 0.0F;
            } else {
                bfsPathLen = (float) (distToBend + cachedTailPathLen);
                bfsDelta = (float) Math.max(0.0, bfsPathLen - directDist);
            }

            double toApX = cachedApertureX - eyeX;
            double toApY = cachedApertureY - eyeY;
            double toApZ = cachedApertureZ - eyeZ;
            bfsApertureDist = (float) Math.sqrt(toApX * toApX + toApY * toApY + toApZ * toApZ);

            bfsCutoffHz = maekawaCutoffHz(bfsDelta);
            float farFade = 1.0F - smoothstep(14.0F, 26.0F, bfsPathLen);
            float budgetFade = 1.0F - smoothstep(BFS_BUDGET_FADE_START, (float) BFS_MAX_VISITED,
                    (float) lastBfsEnqueuedCount);
            bfsBaseGain = clamp(BFS_APERTURE_GAIN_SCALE * cachedMinOpenShare * farFade * budgetFade
                    * shelterPortalFade * roofCoverage / (1.0F + 0.05F * bfsPathLen), 0.0F, 1.0F);

            if (bfsBaseGain > 0.0F) {
                float diffLow = bfsBaseGain * bandLowPassPower(BAND_LOW_HZ, bfsCutoffHz);
                float diffMid = bfsBaseGain * bandLowPassPower(BAND_MID_HZ, bfsCutoffHz);
                float diffHigh = bfsBaseGain * bandLowPassPower(BAND_HIGH_HZ, bfsCutoffHz);
                projectOctahedral(bfsBendDirX, bfsBendDirY, bfsBendDirZ, diffLow, diffMid, diffHigh,
                        bfsOctLow, bfsOctMid, bfsOctHigh);
                for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
                    if (bfsOctLow[face] > octLow[face]) {
                        octLow[face] = bfsOctLow[face];
                    }
                    if (bfsOctMid[face] > octMid[face]) {
                        octMid[face] = bfsOctMid[face];
                    }
                    if (bfsOctHigh[face] > octHigh[face]) {
                        octHigh[face] = bfsOctHigh[face];
                    }
                }
                clampBandSum(octLow);
                clampBandSum(octMid);
                clampBandSum(octHigh);
            }
        }
        lastBfsPathLength = bfsPathLen;
        lastBfsDelta = bfsDelta;

        // 3. Upwind lee check & ravine contrast
        float upwindExposure = computeUpwindExposure(reader, eyeX, eyeY, eyeZ, upwindX, upwindZ);
        float horizLee = smoothstep(0.05F, 0.50F, horizOpenShare);
        float roofLee = mix(1.0F, smoothstep(0.10F, 0.45F, directOpenShare), roofCoverage);
        float leeFactor = clamp(upwindExposure * horizLee * roofLee, 0.0F, 1.0F);

        // 4. Enclosure, room mean free path, mean surface absorption, and continuous structural cave floor
        float enclosure = smoothstep(0.95F, 0.05F, directOpenShare);
        if (roofCoverage > 0.0F && enclosure > 0.0F) {
            applyStructuralOverburdenFloor(reader, eyeX, eyeY, eyeZ, eyeBlockX, eyeBlockZ, enclosure * roofCoverage);
        } else {
            lastSkyDepth = 0.0F;
        }
        float meanFreePath = clamp(hitDistSum / RAY_COUNT,
                AcousticFrame.MIN_MEAN_FREE_PATH, AcousticFrame.MAX_MEAN_FREE_PATH);
        float meanAbsorption = absorptionCount > 0
                ? clamp(absorptionSum / absorptionCount,
                AcousticFrame.MIN_MEAN_ABSORPTION, AcousticFrame.MAX_MEAN_ABSORPTION)
                : 0.78F;

        // 5. Portal direction, cutoff, gain, narrowness, and narrow-aperture spot clustering
        float openConcentration = 0.0F;
        float openMeanDirX = upwindX;
        float openMeanDirY = 0.0F;
        float openMeanDirZ = upwindZ;
        float openMeanDist = 3.0F;
        if (openWeightSum > 1.0E-6F) {
            float dirLen = (float) Math.sqrt(openDirSumX * openDirSumX
                    + openDirSumY * openDirSumY + openDirSumZ * openDirSumZ);
            openConcentration = clamp(dirLen / openWeightSum, 0.0F, 1.0F);
            if (dirLen > 1.0E-6F) {
                openMeanDirX = openDirSumX / dirLen;
                openMeanDirY = openDirSumY / dirLen;
                openMeanDirZ = openDirSumZ / dirLen;
            }
            openMeanDist = openDistWeightedSum / openWeightSum;
        }

        float portalDirX = upwindX;
        float portalDirY = 0.0F;
        float portalDirZ = upwindZ;
        float portalGain = 0.0F;
        float portalCutoffHz = AcousticFrame.MAX_PORTAL_CUTOFF_HZ;
        float apertureNarrowness = 0.0F;

        if (shelterPortalFade > 0.0F) {
            boolean hasDirectPortal = openWeightSum > 0.0F;
            boolean hasBfsPortal = lastBfsFound && bfsBaseGain > 0.0F;
            if (hasDirectPortal || hasBfsPortal) {
                float directPortalGain = directOpenShare * shelterPortalFade;
                float directNarrowness = smoothstep(0.55F, 0.90F, openConcentration)
                        * smoothstep(BFS_TRIGGER_OPEN_SHARE, 0.05F, directOpenShare);
                float bfsStraightness = smoothstep(200.0F, 1500.0F, bfsCutoffHz);
                float bfsNearness = 1.0F - smoothstep(12.0F, 26.0F, bfsPathLen);
                float bfsNarrowness = clamp(0.85F * bfsStraightness * bfsNearness * shelterPortalFade, 0.0F, 1.0F);

                float directBlend;
                if (hasDirectPortal && hasBfsPortal) {
                    directBlend = smoothstep(0.0F, DIRECT_PORTAL_BLEND_FULL, directOpenShare);
                } else {
                    directBlend = hasDirectPortal ? 1.0F : 0.0F;
                }

                float blendedDirX = mix(bfsBendDirX, openMeanDirX, directBlend);
                float blendedDirY = mix(bfsBendDirY, openMeanDirY, directBlend);
                float blendedDirZ = mix(bfsBendDirZ, openMeanDirZ, directBlend);
                float dirLen = (float) Math.sqrt(blendedDirX * blendedDirX
                        + blendedDirY * blendedDirY + blendedDirZ * blendedDirZ);
                if (dirLen > 1.0E-6F) {
                    portalDirX = blendedDirX / dirLen;
                    portalDirY = blendedDirY / dirLen;
                    portalDirZ = blendedDirZ / dirLen;
                } else if (hasDirectPortal) {
                    portalDirX = openMeanDirX;
                    portalDirY = openMeanDirY;
                    portalDirZ = openMeanDirZ;
                } else {
                    portalDirX = bfsBendDirX;
                    portalDirY = bfsBendDirY;
                    portalDirZ = bfsBendDirZ;
                }

                float rawCutoffHz = mix(bfsCutoffHz, AcousticFrame.MAX_PORTAL_CUTOFF_HZ, directBlend);
                portalCutoffHz = mix(AcousticFrame.MAX_PORTAL_CUTOFF_HZ, rawCutoffHz, shelterPortalFade);
                portalGain = clamp(Math.max(directPortalGain, bfsBaseGain), 0.0F, 1.0F);
                apertureNarrowness = clamp(mix(bfsNarrowness, directNarrowness, directBlend), 0.0F, 1.0F);
            }
        }

        // Edge factor: high near doorways, trapdoors, cliffs, eaves, ravine rims; 0 on flat plains and sealed rooms.
        float rayEdge = 4.0F * upperOpenShare * upperNearBlockedShare;
        float bfsEdge = lastBfsFound ? portalGain * 2.5F * smoothstep(200.0F, 2000.0F, portalCutoffHz) : 0.0F;
        float edgeFactor = clamp(Math.max(rayEdge, bfsEdge), 0.0F, 1.0F);

        // Spot emitter clustering (indoors / under roof looking out a focused narrow opening)
        float spotWeight = 0.0F;
        float spotMid = 0.0F;
        float spotHigh = 0.0F;
        float spotHiss = 0.0F;
        double spotX = eyeX;
        double spotY = eyeY;
        double spotZ = eyeZ;
        float spotRadius = 1.0F;

        if (roofCoverage > 0.0F && directOpenShare < 0.32F) {
            float clusterDirX = 0.0F;
            float clusterDirY = 0.0F;
            float clusterDirZ = 0.0F;
            float clusterConcentration = 0.0F;
            float clusterDist = 2.0F;
            boolean hasCluster = false;
            boolean bfsOnlyCluster = false;

            if (openWeightSum > 0.0F && openConcentration > 0.65F) {
                clusterDirX = openMeanDirX;
                clusterDirY = openMeanDirY;
                clusterDirZ = openMeanDirZ;
                clusterConcentration = openConcentration;
                clusterDist = openMeanDist;
                if (lastBfsFound && bfsDelta < 0.5F && openRayCount <= 2) {
                    clusterDist = bfsApertureDist;
                }
                hasCluster = true;
            } else if (openWeightSum == 0.0F && lastBfsFound && bfsBaseGain > 0.0F && bfsDelta < 0.6F) {
                clusterDirX = bfsBendDirX;
                clusterDirY = bfsBendDirY;
                clusterDirZ = bfsBendDirZ;
                clusterConcentration = 0.90F;
                clusterDist = bfsApertureDist;
                hasCluster = true;
                bfsOnlyCluster = true;
            }

            if (hasCluster) {
                spotWeight = smoothstep(0.65F, 0.88F, clusterConcentration)
                        * smoothstep(0.32F, 0.14F, directOpenShare)
                        * roofCoverage;
                if (bfsOnlyCluster) {
                    spotWeight *= smoothstep(0.6F, 0.0F, bfsDelta) * smoothstep(14.0F, 4.0F, clusterDist);
                } else {
                    spotWeight *= smoothstep(22.0F, 10.0F, clusterDist)
                            * smoothstep(0.0F, 0.03F, directOpenShare);
                }
                spotWeight = clamp(spotWeight, 0.0F, 1.0F);
                if (spotWeight > 0.0F) {
                    float clampedDist = clamp(clusterDist, 1.5F, 12.0F);
                    spotX = eyeX + clusterDirX * clampedDist;
                    spotY = eyeY + clusterDirY * clampedDist;
                    spotZ = eyeZ + clusterDirZ * clampedDist;
                    spotRadius = clamp(0.6F + 2.2F * (1.0F - clusterConcentration),
                            AcousticFrame.MIN_SPOT_RADIUS, AcousticFrame.MAX_SPOT_RADIUS);

                    float spotShare = AcousticFrame.SPOT_SHARE_PER_WEIGHT * spotWeight;
                    for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
                        float apertureMid = Math.min(octMid[face], Math.max(openOctMid[face], bfsOctMid[face]));
                        float apertureHigh = Math.min(octHigh[face], Math.max(openOctHigh[face], bfsOctHigh[face]));
                        float movedMid = apertureMid * spotShare;
                        float movedHigh = apertureHigh * spotShare;
                        octMid[face] -= movedMid;
                        octHigh[face] -= movedHigh;
                        spotMid += movedMid;
                        spotHigh += movedHigh;
                    }
                    spotHiss = portalGain * spotShare;
                }
            }
        }

        // 6. Write outputs into AcousticFrame (caller sets weather & camera fields, then publishes/sanitizes)
        for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
            outFrame.octLow[face] = octLow[face];
            outFrame.octMid[face] = octMid[face];
            outFrame.octHigh[face] = octHigh[face];
        }

        outFrame.portalDirX = portalDirX;
        outFrame.portalDirY = portalDirY;
        outFrame.portalDirZ = portalDirZ;
        outFrame.portalGain = portalGain;
        outFrame.portalCutoffHz = portalCutoffHz;
        outFrame.apertureNarrowness = apertureNarrowness;

        float directFoliageGain = foliageTotal > 1.0E-6F
                ? clamp(foliageTotal / FOLIAGE_NORM, 0.0F, 1.0F)
                : 0.0F;
        float bfsFoliageGain = 0.0F;
        if (lastBfsFound && bfsBaseGain > 0.0F && cachedMouthFoliageGain > 0.0F) {
            bfsFoliageGain = clamp(cachedMouthFoliageGain * bfsBaseGain
                    * bandLowPassPower(FOLIAGE_DIFFRACT_HZ, bfsCutoffHz), 0.0F, 1.0F);
        }
        float combinedFoliageGain = Math.max(directFoliageGain, bfsFoliageGain);
        if (combinedFoliageGain > 1.0E-6F) {
            float dirX = foliageVecX;
            float dirY = foliageVecY;
            float dirZ = foliageVecZ;
            if (bfsFoliageGain > 1.0E-6F) {
                float bfsWeight = bfsFoliageGain * FOLIAGE_NORM;
                dirX += bfsBendDirX * bfsWeight;
                dirY += bfsBendDirY * bfsWeight;
                dirZ += bfsBendDirZ * bfsWeight;
            }
            float fLen = (float) Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
            if (fLen > 1.0E-6F) {
                outFrame.foliageDirX = dirX / fLen;
                outFrame.foliageDirY = dirY / fLen;
                outFrame.foliageDirZ = dirZ / fLen;
            } else {
                outFrame.foliageDirX = 0.0F;
                outFrame.foliageDirY = 1.0F;
                outFrame.foliageDirZ = 0.0F;
            }
            outFrame.foliageGain = combinedFoliageGain;
        } else {
            outFrame.foliageDirX = 0.0F;
            outFrame.foliageDirY = 1.0F;
            outFrame.foliageDirZ = 0.0F;
            outFrame.foliageGain = 0.0F;
        }

        if (windowHissTotal > 1.0E-6F) {
            float wLen = (float) Math.sqrt(windowHissVecX * windowHissVecX
                    + windowHissVecY * windowHissVecY + windowHissVecZ * windowHissVecZ);
            if (wLen > 1.0E-6F) {
                outFrame.windowHissDirX = windowHissVecX / wLen;
                outFrame.windowHissDirY = windowHissVecY / wLen;
                outFrame.windowHissDirZ = windowHissVecZ / wLen;
            } else {
                outFrame.windowHissDirX = 0.0F;
                outFrame.windowHissDirY = 0.0F;
                outFrame.windowHissDirZ = -1.0F;
            }
            outFrame.windowHissGain = clamp(windowHissTotal / WINDOW_HISS_NORM, 0.0F, 1.0F);
        } else {
            outFrame.windowHissDirX = 0.0F;
            outFrame.windowHissDirY = 0.0F;
            outFrame.windowHissDirZ = -1.0F;
            outFrame.windowHissGain = 0.0F;
        }

        outFrame.leeFactor = leeFactor;
        outFrame.edgeFactor = edgeFactor;
        outFrame.enclosure = enclosure;
        outFrame.meanFreePath = meanFreePath;
        outFrame.meanAbsorption = meanAbsorption;

        outFrame.spotWeight = spotWeight;
        outFrame.spotMid = spotMid;
        outFrame.spotHigh = spotHigh;
        outFrame.spotHiss = spotHiss;
        outFrame.spotX = spotX;
        outFrame.spotY = spotY;
        outFrame.spotZ = spotZ;
        outFrame.spotRadius = spotRadius;
    }

    public float lastDirectOpenShare() {
        return lastDirectOpenShare;
    }

    public boolean lastBfsRan() {
        return lastBfsRan;
    }

    public boolean lastBfsFound() {
        return lastBfsFound;
    }

    public int lastBfsVisitedCount() {
        return lastBfsVisitedCount;
    }

    public float lastBfsPathLength() {
        return lastBfsPathLength;
    }

    public float lastBfsDelta() {
        return lastBfsDelta;
    }

    public int lastOpenRayCount() {
        return lastOpenRayCount;
    }

    public float lastSkyDepth() {
        return lastSkyDepth;
    }

    private static float computeRoofCoverage(AcousticBlockReader reader, double eyeX, double eyeY, double eyeZ) {
        int minIx = floorToInt(eyeX - ROOF_COVERAGE_RADIUS);
        int maxIx = floorToInt(eyeX + ROOF_COVERAGE_RADIUS);
        int minIz = floorToInt(eyeZ - ROOF_COVERAGE_RADIUS);
        int maxIz = floorToInt(eyeZ + ROOF_COVERAGE_RADIUS);
        float totalWeight = 0.0F;
        float roofWeight = 0.0F;
        for (int ix = minIx; ix <= maxIx; ix++) {
            float wx = 1.0F - Math.abs((ix + 0.5F) - (float) eyeX) / ROOF_COVERAGE_RADIUS;
            if (wx <= 0.0F) {
                continue;
            }
            for (int iz = minIz; iz <= maxIz; iz++) {
                float wz = 1.0F - Math.abs((iz + 0.5F) - (float) eyeZ) / ROOF_COVERAGE_RADIUS;
                if (wz <= 0.0F) {
                    continue;
                }
                float weight = wx * wz;
                totalWeight += weight;
                if (eyeY < reader.noLeavesHeightAt(ix, iz)) {
                    roofWeight += weight;
                }
            }
        }
        return totalWeight > 0.0F ? clamp(roofWeight / totalWeight, 0.0F, 1.0F) : 0.0F;
    }

    private void applyStructuralOverburdenFloor(AcousticBlockReader reader, double eyeX, double eyeY, double eyeZ,
            int eyeBlockX, int eyeBlockZ, float enclosure) {
        float bestLow = 0.0F;
        float bestMid = 0.0F;
        float minSkyDist = Float.MAX_VALUE;
        float dirX = 0.0F;
        float dirY = 0.0F;
        float dirZ = 0.0F;
        float dirWeightSum = 0.0F;

        for (int i = 0; i < OVERBURDEN_DX.length; i++) {
            int dx = OVERBURDEN_DX[i];
            int dz = OVERBURDEN_DZ[i];
            float window = OVERBURDEN_WINDOW[i];
            int skyY = reader.noLeavesHeightAt(eyeBlockX + dx, eyeBlockZ + dz);
            float dy = Math.max(0.0F, (float) (skyY - eyeY));
            float distSq = (float) (dx * dx + dz * dz) + dy * dy;
            float skyDist = (float) Math.sqrt(distSq);
            if (skyDist < minSkyDist) {
                minSkyDist = skyDist;
            }

            float lowFade = 1.0F - smoothstep(STRUCTURAL_LOW_FADE_START, STRUCTURAL_LOW_FADE_END, skyDist);
            float sampleLow = STRUCTURAL_BASE_LOW * lowFade * lowFade * window;
            if (sampleLow > bestLow) {
                bestLow = sampleLow;
            }

            float midFade = 1.0F - smoothstep(STRUCTURAL_MID_FADE_START, STRUCTURAL_MID_FADE_END, skyDist);
            float sampleMid = STRUCTURAL_BASE_MID * midFade * midFade * window;
            if (sampleMid > bestMid) {
                bestMid = sampleMid;
            }

            if (sampleLow > 1.0E-5F) {
                float invDist = skyDist > 1.0E-3F ? 1.0F / skyDist : 1.0F;
                float sy = skyDist > 1.0E-3F ? dy * invDist : 1.0F;
                dirX += dx * invDist * sampleLow;
                dirY += sy * sampleLow;
                dirZ += dz * invDist * sampleLow;
                dirWeightSum += sampleLow;
            }
        }

        lastSkyDepth = minSkyDist < Float.MAX_VALUE ? minSkyDist : 0.0F;
        bestLow *= enclosure;
        bestMid *= enclosure;
        if (bestLow <= 1.0E-6F && bestMid <= 1.0E-6F) {
            return;
        }

        float skyDirX = 0.0F;
        float skyDirY = 1.0F;
        float skyDirZ = 0.0F;
        if (dirWeightSum > 1.0E-6F) {
            float len = (float) Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
            if (len > 1.0E-6F) {
                skyDirX = dirX / len;
                skyDirY = dirY / len;
                skyDirZ = dirZ / len;
            }
        }

        Arrays.fill(structOctLow, 0.0F);
        Arrays.fill(structOctMid, 0.0F);
        float diffuseShare = 0.70F;
        float directionalShare = 1.0F - diffuseShare;
        float uniformLow = bestLow * diffuseShare / AcousticFrame.OCT_FACE_COUNT;
        float uniformMid = bestMid * diffuseShare / AcousticFrame.OCT_FACE_COUNT;
        for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
            structOctLow[face] = uniformLow;
            structOctMid[face] = uniformMid;
        }
        float wx = skyDirX * skyDirX;
        float wy = skyDirY * skyDirY;
        float wz = skyDirZ * skyDirZ;
        int faceX = skyDirX >= 0.0F ? AcousticFrame.FACE_EAST : AcousticFrame.FACE_WEST;
        int faceY = skyDirY >= 0.0F ? AcousticFrame.FACE_UP : AcousticFrame.FACE_DOWN;
        int faceZ = skyDirZ >= 0.0F ? AcousticFrame.FACE_SOUTH : AcousticFrame.FACE_NORTH;
        structOctLow[faceX] += bestLow * directionalShare * wx;
        structOctLow[faceY] += bestLow * directionalShare * wy;
        structOctLow[faceZ] += bestLow * directionalShare * wz;
        structOctMid[faceX] += bestMid * directionalShare * wx;
        structOctMid[faceY] += bestMid * directionalShare * wy;
        structOctMid[faceZ] += bestMid * directionalShare * wz;

        for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
            if (structOctLow[face] > octLow[face]) {
                octLow[face] = structOctLow[face];
            }
            if (structOctMid[face] > octMid[face]) {
                octMid[face] = structOctMid[face];
            }
        }
        clampBandSum(octLow);
        clampBandSum(octMid);
    }

    /**
     * Maekawa diffraction low-pass cutoff frequency in Hz for Euclidean path excess {@code delta} in blocks.
     */
    public static float maekawaCutoffHz(float delta) {
        if (delta <= 0.0F) {
            return AcousticFrame.MAX_PORTAL_CUTOFF_HZ;
        }
        double cutoff = 12000.0 / (1.0 + 18.0 * Math.pow(delta, 1.2));
        return clamp((float) cutoff, AcousticFrame.MIN_PORTAL_CUTOFF_HZ, AcousticFrame.MAX_PORTAL_CUTOFF_HZ);
    }

    private static float bandLowPassPower(float bandHz, float cutoffHz) {
        if (cutoffHz >= AcousticFrame.MAX_PORTAL_CUTOFF_HZ - 1.0F) {
            return 1.0F;
        }
        float ratio = bandHz / cutoffHz;
        return 1.0F / (1.0F + ratio * ratio);
    }

    private static void marchRay(AcousticBlockReader reader, double eyeX, double eyeY, double eyeZ,
            float dirX, float dirY, float dirZ, RayResult out) {
        out.reset();

        int ax = floorToInt(eyeX);
        int ay = floorToInt(eyeY);
        int az = floorToInt(eyeZ);

        int stepX = dirX >= 0.0F ? 1 : -1;
        int stepY = dirY >= 0.0F ? 1 : -1;
        int stepZ = dirZ >= 0.0F ? 1 : -1;

        double tDeltaX = Math.abs(dirX) > RAY_EPSILON ? Math.abs(1.0 / dirX) : INF_T;
        double tDeltaY = Math.abs(dirY) > RAY_EPSILON ? Math.abs(1.0 / dirY) : INF_T;
        double tDeltaZ = Math.abs(dirZ) > RAY_EPSILON ? Math.abs(1.0 / dirZ) : INF_T;

        double tMaxX = Math.abs(dirX) > RAY_EPSILON
                ? (stepX > 0 ? (ax + 1.0 - eyeX) : (eyeX - ax)) * tDeltaX
                : INF_T;
        double tMaxY = Math.abs(dirY) > RAY_EPSILON
                ? (stepY > 0 ? (ay + 1.0 - eyeY) : (eyeY - ay)) * tDeltaY
                : INF_T;
        double tMaxZ = Math.abs(dirZ) > RAY_EPSILON
                ? (stepZ > 0 ? (az + 1.0 - eyeZ) : (eyeZ - az)) * tDeltaZ
                : INF_T;

        int maskA = reader.maskSetAt(ax, ay, az);
        boolean inSolidCell = false;
        int wallDepth = 0;
        int leafHits = 0;
        int exteriorAirSteps = 0;
        float firstExteriorDist = ay >= reader.noLeavesHeightAt(ax, az) ? 0.0F : -1.0F;
        boolean hitGlass = false;

        float tL = 1.0F;
        float tM = 1.0F;
        float tH = 1.0F;

        double t = 0.0;
        boolean terminated = false;
        boolean wallFoliageScan = false;

        while (true) {
            int nx = ax;
            int ny = ay;
            int nz = az;
            int exitFace;
            if (tMaxX <= tMaxY && tMaxX <= tMaxZ) {
                t = tMaxX;
                tMaxX += tDeltaX;
                nx += stepX;
                exitFace = stepX > 0 ? AcousticBlockReader.FACE_EAST : AcousticBlockReader.FACE_WEST;
            } else if (tMaxY <= tMaxZ) {
                t = tMaxY;
                tMaxY += tDeltaY;
                ny += stepY;
                exitFace = stepY > 0 ? AcousticBlockReader.FACE_UP : AcousticBlockReader.FACE_DOWN;
            } else {
                t = tMaxZ;
                tMaxZ += tDeltaZ;
                nz += stepZ;
                exitFace = stepZ > 0 ? AcousticBlockReader.FACE_SOUTH : AcousticBlockReader.FACE_NORTH;
            }

            if (t > MAX_RAY_DISTANCE || (wallFoliageScan && t > WALL_FOLIAGE_MAX_DIST)) {
                break;
            }

            int maskB = reader.maskSetAt(nx, ny, nz);

            // Mandatory order: check leaves BEFORE face openShare (SnowFaces gives LEAVES_MASK_SET all-zero masks).
            if (reader.isLeaves(maskB)) {
                inSolidCell = false;
                boolean isSkyB = ny >= reader.noLeavesHeightAt(nx, nz);
                if (leafHits < MAX_LEAF_HITS) {
                    leafHits++;
                    tL *= AcousticMaterial.LEAVES.tLow;
                    tM *= AcousticMaterial.LEAVES.tMid;
                    tH *= AcousticMaterial.LEAVES.tHigh;
                    if (wallDepth == 0 || wallFoliageScan || isSkyB) {
                        out.foliageWeight += tM / (1.0F + 0.15F * (float) t);
                    }
                }
                if (wallFoliageScan) {
                    if (leafHits >= MAX_LEAF_HITS) {
                        terminated = true;
                        break;
                    }
                } else if (wallDepth > 0) {
                    if (isSkyB) {
                        out.eL = tL;
                        out.eM = tM;
                        out.eH = tH;
                        if (hitGlass) {
                            out.glassCreditHigh = tH;
                        }
                        if (tM >= WALL_FOLIAGE_MIN_MID && t <= WALL_FOLIAGE_MAX_DIST && leafHits < MAX_LEAF_HITS) {
                            wallFoliageScan = true;
                        } else {
                            terminated = true;
                            break;
                        }
                    }
                } else if (isSkyB) {
                    exteriorAirSteps++;
                    if (firstExteriorDist < 0.0F) {
                        firstExteriorDist = (float) t;
                    }
                }
                ax = nx;
                ay = ny;
                az = nz;
                maskA = maskB;
                continue;
            }

            int maskExitA = reader.faceMask(maskA, exitFace);
            int maskEnterB = reader.faceMask(maskB, exitFace ^ 1);

            if (wallFoliageScan) {
                int openBits = 16 - Integer.bitCount(maskExitA | maskEnterB);
                if (openBits == 0) {
                    terminated = true;
                    break;
                }
                ax = nx;
                ay = ny;
                az = nz;
                maskA = maskB;
                continue;
            }

            if (inSolidCell) {
                if (maskEnterB != SnowFaces.FULL_MASK) {
                    if (hasClosedFace(reader, maskB)) {
                        // Moving along the plane of adjacent thin barriers (e.g., stacked glass panes): stay inside
                        // the single-layer barrier without double-charging transmission on the exit face.
                        ax = nx;
                        ay = ny;
                        az = nz;
                        maskA = maskB;
                        continue;
                    }
                    // Exited solid cell A into open or porous cell B.
                    inSolidCell = false;
                    if (maskEnterB != 0) {
                        float openShare = (16 - Integer.bitCount(maskEnterB)) / 16.0F;
                        AcousticMaterial porousMat = reader.materialAt(nx, ny, nz);
                        tL *= mix(porousMat.tLow, 1.0F, openShare);
                        tM *= mix(porousMat.tMid, 1.0F, openShare);
                        tH *= mix(porousMat.tHigh, 1.0F, openShare);
                    }
                    if (ny >= reader.noLeavesHeightAt(nx, nz)) {
                        out.eL = tL;
                        out.eM = tM;
                        out.eH = tH;
                        if (hitGlass) {
                            out.glassCreditHigh = tH;
                        }
                        if (tM >= WALL_FOLIAGE_MIN_MID && t <= WALL_FOLIAGE_MAX_DIST && leafHits < MAX_LEAF_HITS) {
                            wallFoliageScan = true;
                        } else {
                            terminated = true;
                            break;
                        }
                    }
                } else {
                    // Continuing into another solid block inside the barrier.
                    AcousticMaterial solidMat = reader.materialAt(nx, ny, nz);
                    if (solidMat.glassWindow) {
                        hitGlass = true;
                    }
                    tL *= solidMat.tLow;
                    tM *= solidMat.tMid;
                    tH *= solidMat.tHigh;
                    wallDepth++;
                    if (wallDepth >= MAX_WALL_DEPTH || tL < MIN_TRANSMISSION_LOW) {
                        terminated = true;
                        break;
                    }
                }
            } else {
                int union = maskExitA | maskEnterB;
                int openBits = 16 - Integer.bitCount(union);
                if (openBits > 0) {
                    if (openBits < 16) {
                        float openShare = openBits / 16.0F;
                        AcousticMaterial obstructingMat = maskEnterB != 0
                                ? reader.materialAt(nx, ny, nz)
                                : reader.materialAt(ax, ay, az);
                        tL *= mix(obstructingMat.tLow, 1.0F, openShare);
                        tM *= mix(obstructingMat.tMid, 1.0F, openShare);
                        tH *= mix(obstructingMat.tHigh, 1.0F, openShare);
                    }
                    boolean isSkyB = ny >= reader.noLeavesHeightAt(nx, nz);
                    if (wallDepth > 0) {
                        if (isSkyB) {
                            out.eL = tL;
                            out.eM = tM;
                            out.eH = tH;
                            if (hitGlass) {
                                out.glassCreditHigh = tH;
                            }
                            if (tM >= WALL_FOLIAGE_MIN_MID && t <= WALL_FOLIAGE_MAX_DIST && leafHits < MAX_LEAF_HITS) {
                                wallFoliageScan = true;
                            } else {
                                terminated = true;
                                break;
                            }
                        }
                    } else if (isSkyB) {
                        exteriorAirSteps++;
                        if (firstExteriorDist < 0.0F) {
                            firstExteriorDist = (float) t;
                        }
                    }
                } else {
                    // Closed barrier on boundary A -> B.
                    boolean barrierInB = (maskEnterB == SnowFaces.FULL_MASK)
                            || (Integer.bitCount(maskEnterB) >= Integer.bitCount(maskExitA));
                    AcousticMaterial barrierMat = barrierInB
                            ? reader.materialAt(nx, ny, nz)
                            : reader.materialAt(ax, ay, az);

                    if (!out.recordedHit) {
                        out.recordedHit = true;
                        out.hitDist = (float) t;
                        out.hitAbsorption = barrierMat.absorption;
                    }

                    if (wallDepth == 0 && exteriorAirSteps >= EXTERIOR_STEPS_FOR_WALL_CREDIT) {
                        float openCredit = smoothstep(3.0F, 6.0F, (float) exteriorAirSteps);
                        float wallExcess = (float) (reader.noLeavesHeightAt(nx, nz) - eyeY);
                        if (wallExcess > 0.0F && t > 1.0E-4) {
                            float wallSlope = wallExcess / (float) t;
                            openCredit *= (1.0F - smoothstep(0.35F, 1.0F, wallSlope));
                        }
                        if (firstExteriorDist > 0.0F) {
                            openCredit *= (1.0F - smoothstep(RAY_OPEN_FADE_START, (float) MAX_RAY_DISTANCE,
                                    firstExteriorDist));
                        }
                        if (openCredit > 0.0F) {
                            out.eL = openCredit * tL;
                            out.eM = openCredit * tM;
                            out.eH = openCredit * tH;
                            out.directOpenCredit = openCredit * tL;
                            out.firstExteriorDist = firstExteriorDist;
                            terminated = true;
                            break;
                        }
                    }

                    if (barrierMat.glassWindow) {
                        hitGlass = true;
                    }
                    tL *= barrierMat.tLow;
                    tM *= barrierMat.tMid;
                    tH *= barrierMat.tHigh;
                    wallDepth++;
                    if (wallDepth >= MAX_WALL_DEPTH || tL < MIN_TRANSMISSION_LOW) {
                        terminated = true;
                        break;
                    }
                    if (barrierInB) {
                        inSolidCell = true;
                    } else {
                        // Thin closed barrier flush on exit face of A; cell B is already past it.
                        inSolidCell = false;
                        if (ny >= reader.noLeavesHeightAt(nx, nz)) {
                            out.eL = tL;
                            out.eM = tM;
                            out.eH = tH;
                            if (hitGlass) {
                                out.glassCreditHigh = tH;
                            }
                            if (tM >= WALL_FOLIAGE_MIN_MID && t <= WALL_FOLIAGE_MAX_DIST && leafHits < MAX_LEAF_HITS) {
                                wallFoliageScan = true;
                            } else {
                                terminated = true;
                                break;
                            }
                        }
                    }
                }
            }

            ax = nx;
            ay = ny;
            az = nz;
            maskA = maskB;
        }

        if (!terminated && wallDepth == 0 && exteriorAirSteps > 0) {
            float rangeFade = firstExteriorDist > 0.0F
                    ? (1.0F - smoothstep(RAY_OPEN_FADE_START, (float) MAX_RAY_DISTANCE, firstExteriorDist))
                    : 1.0F;
            if (rangeFade > 0.0F) {
                out.eL = tL * rangeFade;
                out.eM = tM * rangeFade;
                out.eH = tH * rangeFade;
                out.directOpenCredit = tL * rangeFade;
                out.firstExteriorDist = firstExteriorDist;
            }
        }
    }

    private void runBfs(AcousticBlockReader reader, double eyeX, double eyeY, double eyeZ,
            int eyeBlockX, int eyeBlockY, int eyeBlockZ) {
        currentBfsStamp++;
        if (currentBfsStamp == 0) {
            Arrays.fill(bfsStamp, 0);
            currentBfsStamp = 1;
        }

        int startIdx = bfsIndex(BFS_RADIUS, BFS_RADIUS, BFS_RADIUS);
        bfsStamp[startIdx] = currentBfsStamp;
        bfsParent[startIdx] = -1;
        bfsMinOpenBits[startIdx] = 16;
        bfsDepth[startIdx] = 0;

        int head = 0;
        int tail = 0;
        bfsQueue[tail++] = startIdx;
        int visited = 1;
        int mouthIdx = -1;
        int mouthLayerDepth = Integer.MAX_VALUE;
        double bestMouthDistSq = Double.MAX_VALUE;

        while (head < tail) {
            int currIdx = bfsQueue[head++];
            int currDepth = bfsDepth[currIdx] & 0xFF;
            if (currDepth >= mouthLayerDepth) {
                break;
            }
            int czLocal = currIdx % BFS_DIAMETER;
            int tmp = currIdx / BFS_DIAMETER;
            int cyLocal = tmp % BFS_DIAMETER;
            int cxLocal = tmp / BFS_DIAMETER;

            int cx = eyeBlockX + cxLocal - BFS_RADIUS;
            int cy = eyeBlockY + cyLocal - BFS_RADIUS;
            int cz = eyeBlockZ + czLocal - BFS_RADIUS;
            int maskCurr = reader.maskSetAt(cx, cy, cz);
            int currMinOpen = bfsMinOpenBits[currIdx] & 0xFF;

            for (int face = 0; face < SnowFaces.FACE_COUNT; face++) {
                int ndx = cxLocal + NEIGHBOR_DX[face];
                int ndy = cyLocal + NEIGHBOR_DY[face];
                int ndz = czLocal + NEIGHBOR_DZ[face];
                if (ndx < 0 || ndx >= BFS_DIAMETER
                        || ndy < 0 || ndy >= BFS_DIAMETER
                        || ndz < 0 || ndz >= BFS_DIAMETER) {
                    continue;
                }
                int nextIdx = bfsIndex(ndx, ndy, ndz);
                if (bfsStamp[nextIdx] == currentBfsStamp) {
                    continue;
                }

                int nx = cx + NEIGHBOR_DX[face];
                int ny = cy + NEIGHBOR_DY[face];
                int nz = cz + NEIGHBOR_DZ[face];
                int maskNext = reader.maskSetAt(nx, ny, nz);

                int openBits;
                if (reader.isLeaves(maskNext)) {
                    openBits = LEAF_BFS_OPEN_BITS;
                } else {
                    int union = reader.faceMask(maskCurr, face) | reader.faceMask(maskNext, face ^ 1);
                    openBits = 16 - Integer.bitCount(union);
                }
                if (openBits < BFS_MIN_OPEN_BITS) {
                    continue;
                }

                bfsStamp[nextIdx] = currentBfsStamp;
                bfsParent[nextIdx] = currIdx;
                bfsMinOpenBits[nextIdx] = (byte) Math.min(currMinOpen, openBits);
                int nextDepth = currDepth + 1;
                bfsDepth[nextIdx] = (byte) Math.min(nextDepth, 255);
                visited++;

                if (ny >= reader.noLeavesHeightAt(nx, nz)) {
                    double dxEye = (nx + 0.5) - eyeX;
                    double dyEye = (ny + 0.5) - eyeY;
                    double dzEye = (nz + 0.5) - eyeZ;
                    double distSq = dxEye * dxEye + dyEye * dyEye + dzEye * dzEye;
                    if (nextDepth < mouthLayerDepth || distSq < bestMouthDistSq) {
                        mouthLayerDepth = nextDepth;
                        bestMouthDistSq = distSq;
                        mouthIdx = nextIdx;
                    }
                    continue;
                }

                if (mouthIdx < 0 && tail < BFS_MAX_VISITED) {
                    bfsQueue[tail++] = nextIdx;
                }
            }
        }

        lastBfsVisitedCount = visited;
        lastBfsEnqueuedCount = tail;
        if (mouthIdx < 0) {
            bfsFound = false;
            cachedMouthFoliageGain = 0.0F;
            return;
        }

        // Reconstruct voxel path from start -> mouth
        int pathLen = 0;
        int cursor = mouthIdx;
        while (cursor >= 0 && pathLen < BFS_MAX_VISITED) {
            int lz = cursor % BFS_DIAMETER;
            int tmp = cursor / BFS_DIAMETER;
            int ly = tmp % BFS_DIAMETER;
            int lx = tmp / BFS_DIAMETER;
            bfsPathX[pathLen] = eyeBlockX + lx - BFS_RADIUS;
            bfsPathY[pathLen] = eyeBlockY + ly - BFS_RADIUS;
            bfsPathZ[pathLen] = eyeBlockZ + lz - BFS_RADIUS;
            pathLen++;
            cursor = bfsParent[cursor];
        }
        // Reverse in place so index 0 is eye cell and index pathLen - 1 is mouth cell
        for (int a = 0, b = pathLen - 1; a < b; a++, b--) {
            int tx = bfsPathX[a];
            bfsPathX[a] = bfsPathX[b];
            bfsPathX[b] = tx;
            int ty = bfsPathY[a];
            bfsPathY[a] = bfsPathY[b];
            bfsPathY[b] = ty;
            int tz = bfsPathZ[a];
            bfsPathZ[a] = bfsPathZ[b];
            bfsPathZ[b] = tz;
        }

        // Greedy porous line-of-sight string-pulling to collapse Manhattan steps into taut Euclidean segments
        int tautCount = 0;
        tautX[tautCount] = (float) eyeX;
        tautY[tautCount] = (float) eyeY;
        tautZ[tautCount] = (float) eyeZ;
        tautCount++;

        int anchor = 0;
        while (anchor < pathLen - 1 && tautCount < BFS_MAX_VISITED) {
            double ax = anchor == 0 ? eyeX : (bfsPathX[anchor] + 0.5);
            double ay = anchor == 0 ? eyeY : (bfsPathY[anchor] + 0.5);
            double az = anchor == 0 ? eyeZ : (bfsPathZ[anchor] + 0.5);

            int chosen = anchor + 1;
            for (int candidate = pathLen - 1; candidate > anchor + 1; candidate--) {
                double bx = bfsPathX[candidate] + 0.5;
                double by = bfsPathY[candidate] + 0.5;
                double bz = bfsPathZ[candidate] + 0.5;
                if (hasPorousLineOfSight(reader, ax, ay, az, bx, by, bz)) {
                    chosen = candidate;
                    break;
                }
            }
            tautX[tautCount] = bfsPathX[chosen] + 0.5F;
            tautY[tautCount] = bfsPathY[chosen] + 0.5F;
            tautZ[tautCount] = bfsPathZ[chosen] + 0.5F;
            tautCount++;
            anchor = chosen;
        }

        cachedMouthX = bfsPathX[pathLen - 1] + 0.5;
        cachedMouthY = bfsPathY[pathLen - 1] + 0.5;
        cachedMouthZ = bfsPathZ[pathLen - 1] + 0.5;
        if (pathLen >= 2) {
            cachedApertureX = 0.5 * (bfsPathX[pathLen - 1] + bfsPathX[pathLen - 2]) + 0.5;
            cachedApertureY = 0.5 * (bfsPathY[pathLen - 1] + bfsPathY[pathLen - 2]) + 0.5;
            cachedApertureZ = 0.5 * (bfsPathZ[pathLen - 1] + bfsPathZ[pathLen - 2]) + 0.5;
        } else {
            cachedApertureX = cachedMouthX;
            cachedApertureY = cachedMouthY;
            cachedApertureZ = cachedMouthZ;
        }

        cachedBendX = tautX[1];
        cachedBendY = tautY[1];
        cachedBendZ = tautZ[1];
        cachedStraightLos = (tautCount == 2);

        double tailLen = 0.0;
        for (int s = 1; s < tautCount - 1; s++) {
            double segX = tautX[s + 1] - tautX[s];
            double segY = tautY[s + 1] - tautY[s];
            double segZ = tautZ[s + 1] - tautZ[s];
            tailLen += Math.sqrt(segX * segX + segY * segY + segZ * segZ);
        }
        cachedTailPathLen = (float) tailLen;
        cachedMinOpenShare = (bfsMinOpenBits[mouthIdx] & 0xFF) / 16.0F;
        cachedMouthFoliageGain = sampleMouthFoliage(reader, cachedMouthX, cachedMouthY, cachedMouthZ);
        bfsFound = true;
    }

    private static float sampleMouthFoliage(AcousticBlockReader reader,
            double originX, double originY, double originZ) {
        int startX = floorToInt(originX);
        int startY = floorToInt(originY);
        int startZ = floorToInt(originZ);
        int startMask = reader.maskSetAt(startX, startY, startZ);
        float total = 0.0F;

        for (int ray = 0; ray < RAY_COUNT; ray += MOUTH_FOLIAGE_RAY_STRIDE) {
            float dirX = RAY_X[ray];
            float dirY = RAY_Y[ray];
            float dirZ = RAY_Z[ray];

            int ax = startX;
            int ay = startY;
            int az = startZ;
            int maskA = startMask;

            int stepX = dirX >= 0.0F ? 1 : -1;
            int stepY = dirY >= 0.0F ? 1 : -1;
            int stepZ = dirZ >= 0.0F ? 1 : -1;

            double tDeltaX = Math.abs(dirX) > RAY_EPSILON ? Math.abs(1.0 / dirX) : INF_T;
            double tDeltaY = Math.abs(dirY) > RAY_EPSILON ? Math.abs(1.0 / dirY) : INF_T;
            double tDeltaZ = Math.abs(dirZ) > RAY_EPSILON ? Math.abs(1.0 / dirZ) : INF_T;

            double tMaxX = Math.abs(dirX) > RAY_EPSILON
                    ? (stepX > 0 ? (ax + 1.0 - originX) : (originX - ax)) * tDeltaX
                    : INF_T;
            double tMaxY = Math.abs(dirY) > RAY_EPSILON
                    ? (stepY > 0 ? (ay + 1.0 - originY) : (originY - ay)) * tDeltaY
                    : INF_T;
            double tMaxZ = Math.abs(dirZ) > RAY_EPSILON
                    ? (stepZ > 0 ? (az + 1.0 - originZ) : (originZ - az)) * tDeltaZ
                    : INF_T;

            int leafHits = 0;
            float leafMid = 1.0F;
            while (true) {
                int nx = ax;
                int ny = ay;
                int nz = az;
                double t;
                int exitFace;
                if (tMaxX <= tMaxY && tMaxX <= tMaxZ) {
                    t = tMaxX;
                    tMaxX += tDeltaX;
                    nx += stepX;
                    exitFace = stepX > 0 ? AcousticBlockReader.FACE_EAST : AcousticBlockReader.FACE_WEST;
                } else if (tMaxY <= tMaxZ) {
                    t = tMaxY;
                    tMaxY += tDeltaY;
                    ny += stepY;
                    exitFace = stepY > 0 ? AcousticBlockReader.FACE_UP : AcousticBlockReader.FACE_DOWN;
                } else {
                    t = tMaxZ;
                    tMaxZ += tDeltaZ;
                    nz += stepZ;
                    exitFace = stepZ > 0 ? AcousticBlockReader.FACE_SOUTH : AcousticBlockReader.FACE_NORTH;
                }

                if (t > WALL_FOLIAGE_MAX_DIST) {
                    break;
                }

                int maskB = reader.maskSetAt(nx, ny, nz);
                if (reader.isLeaves(maskB)) {
                    leafHits++;
                    leafMid *= AcousticMaterial.LEAVES.tMid;
                    total += leafMid / (1.0F + 0.15F * (float) t);
                    if (leafHits >= MAX_LEAF_HITS) {
                        break;
                    }
                    ax = nx;
                    ay = ny;
                    az = nz;
                    maskA = maskB;
                    continue;
                }

                int openBits = 16 - Integer.bitCount(
                        reader.faceMask(maskA, exitFace) | reader.faceMask(maskB, exitFace ^ 1));
                if (openBits == 0) {
                    break;
                }
                ax = nx;
                ay = ny;
                az = nz;
                maskA = maskB;
            }
        }
        return clamp(total / MOUTH_FOLIAGE_NORM, 0.0F, 1.0F);
    }

    /**
     * Lightweight porous-voxel DDA test between two world points. Handles exact diagonal grid-corner ties so
     * straight 45-degree diagonal corridors report zero diffraction excess.
     */
    private static boolean hasPorousLineOfSight(AcousticBlockReader reader,
            double x0, double y0, double z0, double x1, double y1, double z1) {
        int vx = floorToInt(x0);
        int vy = floorToInt(y0);
        int vz = floorToInt(z0);
        int endX = floorToInt(x1);
        int endY = floorToInt(y1);
        int endZ = floorToInt(z1);
        if (vx == endX && vy == endY && vz == endZ) {
            return true;
        }

        double dx = x1 - x0;
        double dy = y1 - y0;
        double dz = z1 - z0;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < RAY_EPSILON) {
            return true;
        }

        double dirX = dx / length;
        double dirY = dy / length;
        double dirZ = dz / length;

        int stepX = dirX >= 0.0 ? 1 : -1;
        int stepY = dirY >= 0.0 ? 1 : -1;
        int stepZ = dirZ >= 0.0 ? 1 : -1;

        double tDeltaX = Math.abs(dirX) > RAY_EPSILON ? Math.abs(1.0 / dirX) : INF_T;
        double tDeltaY = Math.abs(dirY) > RAY_EPSILON ? Math.abs(1.0 / dirY) : INF_T;
        double tDeltaZ = Math.abs(dirZ) > RAY_EPSILON ? Math.abs(1.0 / dirZ) : INF_T;

        double tMaxX = Math.abs(dirX) > RAY_EPSILON
                ? (stepX > 0 ? (vx + 1.0 - x0) : (x0 - vx)) * tDeltaX
                : INF_T;
        double tMaxY = Math.abs(dirY) > RAY_EPSILON
                ? (stepY > 0 ? (vy + 1.0 - y0) : (y0 - vy)) * tDeltaY
                : INF_T;
        double tMaxZ = Math.abs(dirZ) > RAY_EPSILON
                ? (stepZ > 0 ? (vz + 1.0 - z0) : (z0 - vz)) * tDeltaZ
                : INF_T;

        int maskCurr = reader.maskSetAt(vx, vy, vz);
        int maxSteps = Math.abs(endX - vx) + Math.abs(endY - vy) + Math.abs(endZ - vz) + 4;

        for (int step = 0; step < maxSteps; step++) {
            if (vx == endX && vy == endY && vz == endZ) {
                return true;
            }

            // Handle exact XZ diagonal tie cleanly by allowing whichever side of the corner is porous.
            if (Math.abs(tMaxX - tMaxZ) < 1.0E-7 && tMaxX < tMaxY) {
                int faceX = stepX > 0 ? AcousticBlockReader.FACE_EAST : AcousticBlockReader.FACE_WEST;
                int faceZ = stepZ > 0 ? AcousticBlockReader.FACE_SOUTH : AcousticBlockReader.FACE_NORTH;
                int maskX = reader.maskSetAt(vx + stepX, vy, vz);
                int maskZ = reader.maskSetAt(vx, vy, vz + stepZ);
                boolean porousX = isFacePorous(reader, maskCurr, faceX, maskX);
                boolean porousZ = isFacePorous(reader, maskCurr, faceZ, maskZ);
                if (!porousX && !porousZ) {
                    return false;
                }
                int maskDiag = reader.maskSetAt(vx + stepX, vy, vz + stepZ);
                boolean passViaX = porousX && isFacePorous(reader, maskX, faceZ, maskDiag);
                boolean passViaZ = porousZ && isFacePorous(reader, maskZ, faceX, maskDiag);
                if (!passViaX && !passViaZ) {
                    return false;
                }
                tMaxX += tDeltaX;
                tMaxZ += tDeltaZ;
                vx += stepX;
                vz += stepZ;
                maskCurr = maskDiag;
                continue;
            }

            int nx = vx;
            int ny = vy;
            int nz = vz;
            int exitFace;
            if (tMaxX <= tMaxY && tMaxX <= tMaxZ) {
                tMaxX += tDeltaX;
                nx += stepX;
                exitFace = stepX > 0 ? AcousticBlockReader.FACE_EAST : AcousticBlockReader.FACE_WEST;
            } else if (tMaxY <= tMaxZ) {
                tMaxY += tDeltaY;
                ny += stepY;
                exitFace = stepY > 0 ? AcousticBlockReader.FACE_UP : AcousticBlockReader.FACE_DOWN;
            } else {
                tMaxZ += tDeltaZ;
                nz += stepZ;
                exitFace = stepZ > 0 ? AcousticBlockReader.FACE_SOUTH : AcousticBlockReader.FACE_NORTH;
            }

            int maskNext = reader.maskSetAt(nx, ny, nz);
            if (!isFacePorous(reader, maskCurr, exitFace, maskNext)) {
                return false;
            }
            vx = nx;
            vy = ny;
            vz = nz;
            maskCurr = maskNext;
        }
        return vx == endX && vy == endY && vz == endZ;
    }

    private static boolean hasClosedFace(AcousticBlockReader reader, int maskSet) {
        if (maskSet == SnowFaces.EMPTY_MASK_SET || reader.isLeaves(maskSet)) {
            return false;
        }
        if (maskSet == SnowFaces.FULL_MASK_SET) {
            return true;
        }
        for (int face = 0; face < SnowFaces.FACE_COUNT; face++) {
            if (reader.faceMask(maskSet, face) == SnowFaces.FULL_MASK) {
                return true;
            }
        }
        return false;
    }

    private static boolean isFacePorous(AcousticBlockReader reader, int maskA, int exitFace, int maskB) {
        if (reader.isLeaves(maskB)) {
            return true;
        }
        int union = reader.faceMask(maskA, exitFace) | reader.faceMask(maskB, exitFace ^ 1);
        return (16 - Integer.bitCount(union)) >= BFS_MIN_OPEN_BITS;
    }

    /**
     * Upwind heightmap lee check at 3, 6, 12, 18, and 24 blocks upwind using a 3-point lateral median at each
     * distance so isolated tree trunks or posts do not falsely mute outdoor snow hiss and buffeting.
     */
    private static float computeUpwindExposure(AcousticBlockReader reader,
            double eyeX, double eyeY, double eyeZ, float upwindX, float upwindZ) {
        float lateralX = -upwindZ;
        float lateralZ = upwindX;
        float maxShelter = 0.0F;
        for (int i = 0; i < LEE_DISTANCES.length; i++) {
            float dist = LEE_DISTANCES[i];
            float offset = LEE_LATERAL_OFFSETS[i];
            double baseX = eyeX + upwindX * dist;
            double baseZ = eyeZ + upwindZ * dist;
            float center = sampleUpwindShelter(reader, baseX, baseZ, eyeY, dist);
            float left = sampleUpwindShelter(reader, baseX + lateralX * offset, baseZ + lateralZ * offset, eyeY, dist);
            float right = sampleUpwindShelter(reader, baseX - lateralX * offset, baseZ - lateralZ * offset, eyeY, dist);
            float bandShelter = median3(left, center, right);
            if (bandShelter > maxShelter) {
                maxShelter = bandShelter;
            }
        }
        return clamp(1.0F - maxShelter, 0.0F, 1.0F);
    }

    private static float median3(float a, float b, float c) {
        if (a <= b) {
            if (b <= c) {
                return b;
            }
            return a <= c ? c : a;
        }
        if (a <= c) {
            return a;
        }
        return b <= c ? c : b;
    }

    private static float sampleUpwindShelter(AcousticBlockReader reader,
            double sampleX, double sampleZ, double eyeY, float distance) {
        int colHeight = reader.noLeavesHeightAt(floorToInt(sampleX), floorToInt(sampleZ));
        float excess = (float) (colHeight - eyeY);
        if (excess <= 0.0F) {
            return 0.0F;
        }
        float slope = excess / distance;
        return smoothstep(0.08F, 0.35F, slope);
    }

    private static void projectOctahedral(float rx, float ry, float rz,
            float eL, float eM, float eH, float[] outLow, float[] outMid, float[] outHigh) {
        float wx = rx * rx;
        float wy = ry * ry;
        float wz = rz * rz;
        int faceX = rx >= 0.0F ? AcousticFrame.FACE_EAST : AcousticFrame.FACE_WEST;
        int faceY = ry >= 0.0F ? AcousticFrame.FACE_UP : AcousticFrame.FACE_DOWN;
        int faceZ = rz >= 0.0F ? AcousticFrame.FACE_SOUTH : AcousticFrame.FACE_NORTH;

        outLow[faceX] += eL * wx;
        outLow[faceY] += eL * wy;
        outLow[faceZ] += eL * wz;

        outMid[faceX] += eM * wx;
        outMid[faceY] += eM * wy;
        outMid[faceZ] += eM * wz;

        outHigh[faceX] += eH * wx;
        outHigh[faceY] += eH * wy;
        outHigh[faceZ] += eH * wz;
    }

    private static void projectOctahedralMidHigh(float rx, float ry, float rz,
            float eM, float eH, float[] outMid, float[] outHigh) {
        float wx = rx * rx;
        float wy = ry * ry;
        float wz = rz * rz;
        int faceX = rx >= 0.0F ? AcousticFrame.FACE_EAST : AcousticFrame.FACE_WEST;
        int faceY = ry >= 0.0F ? AcousticFrame.FACE_UP : AcousticFrame.FACE_DOWN;
        int faceZ = rz >= 0.0F ? AcousticFrame.FACE_SOUTH : AcousticFrame.FACE_NORTH;

        outMid[faceX] += eM * wx;
        outMid[faceY] += eM * wy;
        outMid[faceZ] += eM * wz;

        outHigh[faceX] += eH * wx;
        outHigh[faceY] += eH * wy;
        outHigh[faceZ] += eH * wz;
    }

    private static void clampBandSum(float[] band) {
        float sum = 0.0F;
        for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
            sum += band[face];
        }
        if (sum > 1.0F) {
            float scale = 1.0F / sum;
            for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
                band[face] *= scale;
            }
        }
    }

    private static int bfsIndex(int dx, int dy, int dz) {
        return (dx * BFS_DIAMETER + dy) * BFS_DIAMETER + dz;
    }

    private static float computeOpenPlainNorm() {
        AcousticBlockReader flatPlain = new AcousticBlockReader() {
            @Override
            public int maskSetAt(int x, int y, int z) {
                return y <= 0 ? SnowFaces.FULL_MASK_SET : SnowFaces.EMPTY_MASK_SET;
            }

            @Override
            public int faceMask(int maskSet, int face) {
                return maskSet == SnowFaces.FULL_MASK_SET ? SnowFaces.FULL_MASK : 0;
            }

            @Override
            public boolean isLeaves(int maskSet) {
                return false;
            }

            @Override
            public AcousticMaterial materialAt(int x, int y, int z) {
                return y <= 0 ? AcousticMaterial.SNOW_WOOL : AcousticMaterial.AIR_POROUS;
            }

            @Override
            public int noLeavesHeightAt(int x, int z) {
                return 1;
            }
        };
        RayResult result = new RayResult();
        float total = 0.0F;
        for (int i = 0; i < RAY_COUNT; i++) {
            marchRay(flatPlain, 0.5, 1.6, 0.5, RAY_X[i], RAY_Y[i], RAY_Z[i], result);
            total += result.eL;
        }
        return total > 0.0F ? total : 18.0F;
    }

    private static int floorToInt(double value) {
        int i = (int) value;
        return value < i ? i - 1 : i;
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp(float value, float min, float max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        if (edge0 == edge1) {
            return x < edge0 ? 0.0F : 1.0F;
        }
        float t = clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static final class RayResult {
        float eL;
        float eM;
        float eH;
        float directOpenCredit;
        float firstExteriorDist;
        float foliageWeight;
        float glassCreditHigh;
        boolean recordedHit;
        float hitDist;
        float hitAbsorption;

        void reset() {
            eL = 0.0F;
            eM = 0.0F;
            eH = 0.0F;
            directOpenCredit = 0.0F;
            firstExteriorDist = -1.0F;
            foliageWeight = 0.0F;
            glassCreditHigh = 0.0F;
            recordedHit = false;
            hitDist = MAX_RAY_DISTANCE;
            hitAbsorption = 0.0F;
        }
    }
}
