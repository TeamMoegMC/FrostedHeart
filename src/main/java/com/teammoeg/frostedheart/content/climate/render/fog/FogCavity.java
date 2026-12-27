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
 * The math and shared constants of the wind-direction-free fog cavity enclosure map, which fog_cavity_build.fsh and
 * snow_walk.glsl repeat on the GPU, so that GameTests and fog selftest can check them without an OpenGL context.
 * <p>
 * Deep narrow open-sky cavities such as ravines and walled alleys hold less blowing snow than exposed plains, so the
 * weather fog thins toward fogCavityShare and its moving wisps fade out below the cavity's enclosure surface while
 * falling snow brakes horizontally and settles onto the floor. The enclosure surface h_cav(x, z) and the lower lip of
 * the two walls that define it are scanned from FarHeights no-leaves heights on a world-aligned 512 by 512 grid (1
 * block per texel, +-256 blocks around the window center) along four axes (+-X, +-Z, +-(X+Z), +-(X-Z)) up to about 32
 * blocks at ENCLOSURE_SLOPE = 0.65. Each direction's wall is the column with the highest sloped height h - 0.65 * d,
 * the nearest one on a tie, and its lip is that column's own height. Along each axis, a 3-texel perpendicular minimum
 * erases thin posts narrower than 3 blocks, and combining min(lowerLip, 0.5 * (h_pos + h_neg)) of the sloped heights
 * produces a wall-to-wall flat surface clamped to the lower lip while giving single cliff feet, wide valleys and gentle
 * V-valleys no thinning. Taking the maximum over all four axes keeps ravines nearly isotropic at 0, 22.5 and 45
 * degrees.
 * <p>
 * Below h_cav, the fog density decays exponentially with depth over the weather's decay length toward an effective
 * floor that ramps smoothly from 1.0 in calm wind to fogCavityShare in windy weather, and fog structure contrast fades
 * out by the same depth decay.
 */
public final class FogCavity {
    /**
     * Horizontal radius in blocks around the eye within which a cavity surface above the eye expands the vanilla fog
     * culling bound. Outside this radius, open ground keeps its pre-cavity culling distance.
     */
    public static final int NEAR_CAVITY_RADIUS = 8;
    /**
     * Texels along each axis of the world-aligned cavity enclosure map (1 block per texel).
     */
    public static final int MAP_SIZE = 512;
    /**
     * Half of MAP_SIZE, the reach in blocks around the window center along each horizontal axis.
     */
    public static final int HALF_SIZE = MAP_SIZE / 2;
    /**
     * Offset in blocks from FarHeights's minimum corner to the cavity map's minimum corner, centering the 512 by 512
     * map inside the 1024 by 1024 FarHeights window.
     */
    public static final int OFFSET_IN_FAR_HEIGHTS = (FarHeights.SIZE - MAP_SIZE) / 2;
    /**
     * Reach in blocks along each cardinal axis (+-X and +-Z), equal to 1 + sum of CARDINAL_STRIDES.
     */
    public static final int CARDINAL_REACH = 32;
    /**
     * Reach in diagonal steps along each diagonal axis (+-(X+Z) and +-(X-Z)), equal to 1 + sum of DIAGONAL_STRIDES
     * (23 * sqrt(2) = 32.53 blocks).
     */
    public static final int DIAGONAL_REACH = 23;
    /**
     * Number of doubling scan passes for the cardinal batch after its initial resample pass.
     */
    public static final int CARDINAL_SCAN_PASSES = 5;
    /**
     * Number of doubling scan passes for the diagonal batch after its initial resample pass.
     */
    public static final int DIAGONAL_SCAN_PASSES = 5;
    /**
     * Index of the final pass of the cardinal batch (passes 0..5 are cardinal).
     */
    public static final int CARDINAL_FINAL_PASS = CARDINAL_SCAN_PASSES;
    /**
     * Index of the first pass of the diagonal batch (passes 6..11 are diagonal).
     */
    public static final int DIAGONAL_FIRST_PASS = CARDINAL_SCAN_PASSES + 1;
    /**
     * Index of the final pass of the diagonal batch.
     */
    public static final int DIAGONAL_FINAL_PASS = DIAGONAL_FIRST_PASS + DIAGONAL_SCAN_PASSES;
    /**
     * Index of the horizontal height-matched bilateral Gaussian feathering pass.
     */
    public static final int BLUR_X_PASS = DIAGONAL_FINAL_PASS + 1;
    /**
     * Index of the vertical height-matched bilateral Gaussian feathering and publish pass.
     */
    public static final int BLUR_Z_PASS = BLUR_X_PASS + 1;
    /**
     * Number of separable bilateral Gaussian feathering passes after the four-axis scans.
     */
    public static final int BLUR_PASSES = 2;
    /**
     * Total GPU passes of one full cavity map rebuild (6 cardinal, 6 diagonal, 2 bilateral blur).
     */
    public static final int TOTAL_PASSES = (CARDINAL_SCAN_PASSES + 1) + (DIAGONAL_SCAN_PASSES + 1) + BLUR_PASSES;
    /**
     * Minimum opposing-wall slope (blocks dropped per block distance) required to enclose a cavity. An open canyon
     * requires depth / width > ENCLOSURE_SLOPE / 2 = 0.325 to begin enclosing at its floor, leaving gentle 1:2
     * V-valleys and shallow ditches unthinned while strongly enclosing deep ravines.
     */
    public static final double ENCLOSURE_SLOPE = 0.65;
    /**
     * Euclidean step length in blocks of one diagonal grid step (1, 1) or (1, -1).
     */
    public static final double DIAGONAL_STEP = Math.sqrt(2.0);
    /**
     * Smoothstep ramp width in blocks over which lip-capped mutual enclosure rises from 0 to full strength once both
     * opposing walls exceed the local column height.
     */
    public static final double MUTUAL_RAMP = 0.75;
    /**
     * Half-width in texels of each separable bilateral Gaussian feathering pass.
     */
    public static final int BLUR_RADIUS = 5;
    /**
     * Standard deviation in texels of each separable bilateral Gaussian feathering pass.
     */
    public static final double BLUR_SIGMA = 2.2;
    /**
     * Maximum terrain height difference in blocks allowed between neighbors during bilateral cavity feathering and
     * height-matched 2x2 sampling.
     */
    public static final double BLUR_HEIGHT_TOLERANCE = 2.5;
    /**
     * Minimum smoothed surface lift in blocks required to publish an enclosing cavity surface instead of NO_HEIGHT.
     */
    public static final double MINIMUM_LIFT = 1.0e-4;
    /**
     * Wind speed in blocks per second at or below which cavity thinning is completely off.
     */
    public static final double CALM_WIND_SPEED = 0.5;
    /**
     * Wind speed in blocks per second at or above which cavity thinning reaches its full fogCavityShare strength.
     */
    public static final double FULL_WIND_SPEED = 6.0;
    /**
     * Sentinel height for unknown or open columns, matching FarHeights.UNKNOWN.
     */
    public static final double NO_HEIGHT = FarHeights.UNKNOWN;
    /**
     * Any height at or below this threshold counts as no enclosing surface.
     */
    public static final double NO_HEIGHT_THRESHOLD = -30000.0;
    /**
     * Distance in blocks along either horizontal axis beyond which a published cavity map is discarded immediately
     * after a teleport instead of waiting for the next rebuild.
     */
    public static final int MAX_DRIFT_BLOCKS = 256;

    private static final int CHUNK_WIDTH = 16;
    private static final int[] CARDINAL_STRIDES = {1, 2, 4, 8, 16};
    private static final int[] DIAGONAL_STRIDES = {1, 2, 4, 8, 7};
    private static final float[] BLUR_WEIGHTS = buildBlurWeights();

    private static float[] buildBlurWeights() {
        float[] weights = new float[2 * BLUR_RADIUS + 1];
        float sigma = (float) BLUR_SIGMA;
        for (int offset = -BLUR_RADIUS; offset <= BLUR_RADIUS; offset++) {
            float scaled = offset / sigma;
            weights[offset + BLUR_RADIUS] = (float) Math.exp(-0.5 * scaled * scaled);
        }
        return weights;
    }

    private FogCavity() {
    }

    /**
     * The lowest world block coordinate of the cavity map along one axis for a FarHeights origin chunk.
     * @param originChunk FarHeights.originChunkX or originChunkZ
     */
    public static int minCoordinate(int originChunk) {
        return originChunk * CHUNK_WIDTH + OFFSET_IN_FAR_HEIGHTS;
    }

    /**
     * The stride in texels of cardinal scan pass 1 to CARDINAL_SCAN_PASSES.
     */
    public static int cardinalStride(int pass) {
        if (pass < 1 || pass > CARDINAL_SCAN_PASSES) {
            throw new IllegalArgumentException("Cavity cardinal scan pass " + pass + " is outside 1 to "
                    + CARDINAL_SCAN_PASSES);
        }
        return CARDINAL_STRIDES[pass - 1];
    }

    /**
     * The stride in texels of diagonal scan pass 1 to DIAGONAL_SCAN_PASSES.
     */
    public static int diagonalStride(int pass) {
        if (pass < 1 || pass > DIAGONAL_SCAN_PASSES) {
            throw new IllegalArgumentException("Cavity diagonal scan pass " + pass + " is outside 1 to "
                    + DIAGONAL_SCAN_PASSES);
        }
        return DIAGONAL_STRIDES[pass - 1];
    }

    public static int[] cardinalStrides() {
        return CARDINAL_STRIDES.clone();
    }

    public static int[] diagonalStrides() {
        return DIAGONAL_STRIDES.clone();
    }

    /**
     * Smooth wind factor in [0, 1]: 0 at or below CALM_WIND_SPEED, ramping smoothly to 1 at FULL_WIND_SPEED.
     */
    public static double windFactor(double windSpeed) {
        if (!(windSpeed > CALM_WIND_SPEED) || !Double.isFinite(windSpeed)) {
            return 0.0;
        }
        double t = clamp((windSpeed - CALM_WIND_SPEED) / (FULL_WIND_SPEED - CALM_WIND_SPEED));
        return t * t * (3.0 - 2.0 * t);
    }

    /**
     * The effective minimum fog density share deep inside a cavity for the current fogCavityShare setting and wind
     * speed. Equals 1.0 when calm or when cavityShare >= 1.0, and approaches cavityShare as wind rises to
     * FULL_WIND_SPEED.
     */
    public static double effectiveFloor(double cavityShare, double windSpeed) {
        double share = Double.isFinite(cavityShare) ? clamp(cavityShare) : 1.0;
        if (!(share < 1.0)) {
            return 1.0;
        }
        return 1.0 - windFactor(windSpeed) * (1.0 - share);
    }

    /**
     * Depth-only openness factor exp(-depth / decayLength) in (0, 1] below cavityHeight, and 1.0 at or above
     * cavityHeight or when cavityHeight is missing.
     */
    public static double openFactor(double worldY, double cavityHeight, double decayLength) {
        if (!(cavityHeight > NO_HEIGHT_THRESHOLD)) {
            return 1.0;
        }
        double depth = cavityHeight - worldY;
        if (!(depth > 0.0)) {
            return 1.0;
        }
        double clampedDecay = clampDecayLength(decayLength);
        return Math.exp(-depth / clampedDecay);
    }

    /**
     * The fog density multiplier in [effectiveFloor, 1.0] at height worldY under an enclosure surface cavityHeight,
     * matching snowWalkCavityFactors in snow_walk.glsl.
     */
    public static double cavityFactor(double worldY, double cavityHeight, double decayLength, double effectiveFloor) {
        if (!(effectiveFloor < 1.0)) {
            return 1.0;
        }
        double open = openFactor(worldY, cavityHeight, decayLength);
        return effectiveFloor + (1.0 - effectiveFloor) * open;
    }

    /**
     * The contrast multiplier in [0, 1] applied to FogStructure wisps at depth openness openFactor and wind ramp
     * windFactor, damping moving wisps toward uniform fog deep inside cavities while staying continuous in calm wind.
     */
    public static double wispFactor(double openFactor, double windFactor) {
        double clampedOpen = Double.isFinite(openFactor) ? clamp(openFactor) : 1.0;
        double clampedWind = Double.isFinite(windFactor) ? clamp(windFactor) : 0.0;
        return 1.0 - clampedWind * (1.0 - clampedOpen);
    }

    /**
     * Whether the cavity map needs a rebuild. Because the enclosure surface is purely geometric, it rebuilds only when
     * the FarHeights window moves or its no-leaves heights change, never when the wind turns or changes speed.
     */
    public static boolean needsRebuild(boolean hasPublished, int minX, int minZ, long heightsVersion, int builtMinX,
            int builtMinZ, long builtHeightsVersion) {
        if (!hasPublished) {
            return true;
        }
        return minX != builtMinX || minZ != builtMinZ || heightsVersion != builtHeightsVersion;
    }

    /**
     * Whether the wall with sloped maximum sloped at distance steps is lower than the wall bestSloped at bestDistance,
     * or as low and nearer, matching lowerWall in fog_cavity_build.fsh.
     */
    public static boolean isLowerWall(float sloped, float distance, float bestSloped, float bestDistance) {
        return sloped < bestSloped || (sloped == bestSloped && distance < bestDistance);
    }

    /**
     * Runs the exact 14-pass GPU cavity enclosure scan (6 cardinal, 6 diagonal, 2 bilateral blur) on the CPU in single
     * precision, writing mapSize by mapSize flat enclosure heights into output (z outer, x inner), matching
     * fog_cavity_build.fsh.
     */
    public static void scan(int mapSize, int[] cardinalStrides, int[] diagonalStrides, SnowLee.HeightLookup heights,
            int minX, int minZ, int windowMinX, int windowMinZ, int windowSize, double slope, boolean applyPerpMin,
            float[] output) {
        scan(mapSize, cardinalStrides, diagonalStrides, heights, minX, minZ, windowMinX, windowMinZ, windowSize, slope,
                applyPerpMin, output, null);
    }

    /**
     * Runs the exact 14-pass GPU cavity enclosure scan (6 cardinal, 6 diagonal, 2 bilateral blur) on the CPU in single
     * precision, writing mapSize by mapSize flat enclosure heights into output and the lower lip of the winning axis's
     * two walls into lipOutput (when non-null), matching fog_cavity_build.fsh.
     */
    public static void scan(int mapSize, int[] cardinalStrides, int[] diagonalStrides, SnowLee.HeightLookup heights,
            int minX, int minZ, int windowMinX, int windowMinZ, int windowSize, double slope, boolean applyPerpMin,
            float[] output, float[] lipOutput) {
        int texelCount = mapSize * mapSize;
        float[] colHeights = new float[texelCount];
        float[] workA = new float[texelCount * 4];
        float[] workB = new float[texelCount * 4];
        float[] distanceWorkA = new float[texelCount * 4];
        float[] distanceWorkB = new float[texelCount * 4];
        float[] bestWorkA = new float[texelCount * 2];
        float[] bestWorkB = new float[texelCount * 2];
        float[] wall = new float[2];
        float[] axisA = new float[2];
        float[] axisB = new float[2];
        float floatSlope = (float) slope;
        float diagSlope = (float) (slope * DIAGONAL_STEP);
        float noHeight = (float) NO_HEIGHT;
        float threshold = (float) NO_HEIGHT_THRESHOLD;
        float heightTolerance = (float) BLUR_HEIGHT_TOLERANCE;
        float minimumLift = (float) MINIMUM_LIFT;

        // Pass 0: cardinal eroded resample one step along +X (0), -X (1), +Z (2), -Z (3) and initial lifts:
        for (int iz = 0; iz < mapSize; iz++) {
            int worldZ = minZ + iz;
            for (int ix = 0; ix < mapSize; ix++) {
                int worldX = minX + ix;
                int index = iz * mapSize + ix;
                float colH = rawHeightAt(null, heights, windowMinX, windowMinZ, windowSize, worldX, worldZ, noHeight);
                colHeights[index] = colH;
                int base = index * 4;
                float plusX = sampleErodedWithDrop(null, heights, windowMinX, windowMinZ, windowSize,
                        worldX + 1, worldZ, 0, 1, floatSlope, applyPerpMin, noHeight, threshold);
                float minusX = sampleErodedWithDrop(null, heights, windowMinX, windowMinZ, windowSize,
                        worldX - 1, worldZ, 0, 1, floatSlope, applyPerpMin, noHeight, threshold);
                float plusZ = sampleErodedWithDrop(null, heights, windowMinX, windowMinZ, windowSize,
                        worldX, worldZ + 1, 1, 0, floatSlope, applyPerpMin, noHeight, threshold);
                float minusZ = sampleErodedWithDrop(null, heights, windowMinX, windowMinZ, windowSize,
                        worldX, worldZ - 1, 1, 0, floatSlope, applyPerpMin, noHeight, threshold);
                workA[base] = plusX;
                workA[base + 1] = minusX;
                workA[base + 2] = plusZ;
                workA[base + 3] = minusZ;
                for (int channel = 0; channel < 4; channel++) {
                    distanceWorkA[base + channel] = 1.0F;
                }
                combineAxisLifts(plusX, 1.0F, minusX, 1.0F, floatSlope, colH, threshold, axisA);
                combineAxisLifts(plusZ, 1.0F, minusZ, 1.0F, floatSlope, colH, threshold, axisB);
                int bestBase = index * 2;
                bestWorkA[bestBase] = axisA[0];
                bestWorkA[bestBase + 1] = axisA[1];
                updateBestLifts(bestWorkA, bestBase, axisB[0], axisB[1]);
            }
        }

        // Passes 1..cardinalStrides.length: cardinal doubling scan with multi-scale best lift updates:
        float[] source = workA;
        float[] target = workB;
        float[] distanceSource = distanceWorkA;
        float[] distanceTarget = distanceWorkB;
        float[] bestSource = bestWorkA;
        float[] bestTarget = bestWorkB;
        for (int pass = 0; pass < cardinalStrides.length; pass++) {
            int stride = cardinalStrides[pass];
            float drop = floatSlope * stride;
            for (int iz = 0; iz < mapSize; iz++) {
                for (int ix = 0; ix < mapSize; ix++) {
                    int index = iz * mapSize + ix;
                    int base = index * 4;
                    scanStep(source, distanceSource, target, distanceTarget, mapSize, ix, iz, stride, 0, 0, base,
                            drop, stride, threshold, wall);
                    float plusX = wall[0];
                    float plusXDist = wall[1];
                    scanStep(source, distanceSource, target, distanceTarget, mapSize, ix, iz, -stride, 0, 1, base,
                            drop, stride, threshold, wall);
                    float minusX = wall[0];
                    float minusXDist = wall[1];
                    scanStep(source, distanceSource, target, distanceTarget, mapSize, ix, iz, 0, stride, 2, base,
                            drop, stride, threshold, wall);
                    float plusZ = wall[0];
                    float plusZDist = wall[1];
                    scanStep(source, distanceSource, target, distanceTarget, mapSize, ix, iz, 0, -stride, 3, base,
                            drop, stride, threshold, wall);
                    float minusZ = wall[0];
                    float minusZDist = wall[1];
                    float colH = colHeights[index];
                    combineAxisLifts(plusX, plusXDist, minusX, minusXDist, floatSlope, colH, threshold, axisA);
                    combineAxisLifts(plusZ, plusZDist, minusZ, minusZDist, floatSlope, colH, threshold, axisB);
                    int bestBase = index * 2;
                    bestTarget[bestBase] = bestSource[bestBase];
                    bestTarget[bestBase + 1] = bestSource[bestBase + 1];
                    updateBestLifts(bestTarget, bestBase, axisA[0], axisA[1]);
                    updateBestLifts(bestTarget, bestBase, axisB[0], axisB[1]);
                }
            }
            float[] swap = source;
            source = target;
            target = swap;
            float[] distanceSwap = distanceSource;
            distanceSource = distanceTarget;
            distanceTarget = distanceSwap;
            float[] bestSwap = bestSource;
            bestSource = bestTarget;
            bestTarget = bestSwap;
        }

        // Pass 6: diagonal eroded resample one step along (+1,+1), (-1,-1), (+1,-1), (-1,+1):
        for (int iz = 0; iz < mapSize; iz++) {
            int worldZ = minZ + iz;
            for (int ix = 0; ix < mapSize; ix++) {
                int worldX = minX + ix;
                int index = iz * mapSize + ix;
                int base = index * 4;
                float pp = sampleErodedWithDrop(null, heights, windowMinX, windowMinZ, windowSize,
                        worldX + 1, worldZ + 1, 1, -1, diagSlope, applyPerpMin, noHeight, threshold);
                float mm = sampleErodedWithDrop(null, heights, windowMinX, windowMinZ, windowSize,
                        worldX - 1, worldZ - 1, 1, -1, diagSlope, applyPerpMin, noHeight, threshold);
                float pm = sampleErodedWithDrop(null, heights, windowMinX, windowMinZ, windowSize,
                        worldX + 1, worldZ - 1, 1, 1, diagSlope, applyPerpMin, noHeight, threshold);
                float mp = sampleErodedWithDrop(null, heights, windowMinX, windowMinZ, windowSize,
                        worldX - 1, worldZ + 1, 1, 1, diagSlope, applyPerpMin, noHeight, threshold);
                target[base] = pp;
                target[base + 1] = mm;
                target[base + 2] = pm;
                target[base + 3] = mp;
                for (int channel = 0; channel < 4; channel++) {
                    distanceTarget[base + channel] = 1.0F;
                }
                float colH = colHeights[index];
                combineAxisLifts(pp, 1.0F, mm, 1.0F, diagSlope, colH, threshold, axisA);
                combineAxisLifts(pm, 1.0F, mp, 1.0F, diagSlope, colH, threshold, axisB);
                int bestBase = index * 2;
                bestTarget[bestBase] = bestSource[bestBase];
                bestTarget[bestBase + 1] = bestSource[bestBase + 1];
                updateBestLifts(bestTarget, bestBase, axisA[0], axisA[1]);
                updateBestLifts(bestTarget, bestBase, axisB[0], axisB[1]);
            }
        }
        {
            float[] swap = source;
            source = target;
            target = swap;
            float[] distanceSwap = distanceSource;
            distanceSource = distanceTarget;
            distanceTarget = distanceSwap;
            float[] bestSwap = bestSource;
            bestSource = bestTarget;
            bestTarget = bestSwap;
        }

        // Passes 7..11: diagonal doubling scan with multi-scale best lift updates:
        for (int pass = 0; pass < diagonalStrides.length; pass++) {
            int stride = diagonalStrides[pass];
            float drop = diagSlope * stride;
            for (int iz = 0; iz < mapSize; iz++) {
                for (int ix = 0; ix < mapSize; ix++) {
                    int index = iz * mapSize + ix;
                    int base = index * 4;
                    scanStep(source, distanceSource, target, distanceTarget, mapSize, ix, iz, stride, stride, 0,
                            base, drop, stride, threshold, wall);
                    float pp = wall[0];
                    float ppDist = wall[1];
                    scanStep(source, distanceSource, target, distanceTarget, mapSize, ix, iz, -stride, -stride, 1,
                            base, drop, stride, threshold, wall);
                    float mm = wall[0];
                    float mmDist = wall[1];
                    scanStep(source, distanceSource, target, distanceTarget, mapSize, ix, iz, stride, -stride, 2,
                            base, drop, stride, threshold, wall);
                    float pm = wall[0];
                    float pmDist = wall[1];
                    scanStep(source, distanceSource, target, distanceTarget, mapSize, ix, iz, -stride, stride, 3,
                            base, drop, stride, threshold, wall);
                    float mp = wall[0];
                    float mpDist = wall[1];
                    float colH = colHeights[index];
                    combineAxisLifts(pp, ppDist, mm, mmDist, diagSlope, colH, threshold, axisA);
                    combineAxisLifts(pm, pmDist, mp, mpDist, diagSlope, colH, threshold, axisB);
                    int bestBase = index * 2;
                    bestTarget[bestBase] = bestSource[bestBase];
                    bestTarget[bestBase + 1] = bestSource[bestBase + 1];
                    updateBestLifts(bestTarget, bestBase, axisA[0], axisA[1]);
                    updateBestLifts(bestTarget, bestBase, axisB[0], axisB[1]);
                }
            }
            float[] swap = source;
            source = target;
            target = swap;
            float[] distanceSwap = distanceSource;
            distanceSource = distanceTarget;
            distanceTarget = distanceSwap;
            float[] bestSwap = bestSource;
            bestSource = bestTarget;
            bestTarget = bestSwap;
        }

        // Pass 12: horizontal height-matched bilateral Gaussian over bestSource -> bestTarget:
        for (int iz = 0; iz < mapSize; iz++) {
            int rowStart = iz * mapSize;
            for (int ix = 0; ix < mapSize; ix++) {
                int index = rowStart + ix;
                int bestBase = index * 2;
                float colH = colHeights[index];
                if (!(colH > threshold)) {
                    bestTarget[bestBase] = 0.0F;
                    bestTarget[bestBase + 1] = 0.0F;
                    continue;
                }
                float accSurf = 0.0F;
                float accBrake = 0.0F;
                float weightSum = 0.0F;
                for (int offset = -BLUR_RADIUS; offset <= BLUR_RADIUS; offset++) {
                    int sampleX = clampIndex(ix + offset, mapSize);
                    int sampleIdx = rowStart + sampleX;
                    float sampleH = colHeights[sampleIdx];
                    if (sampleH > threshold && Math.abs(sampleH - colH) <= heightTolerance) {
                        float weight = BLUR_WEIGHTS[offset + BLUR_RADIUS];
                        int sampleBase = sampleIdx * 2;
                        accSurf += weight * bestSource[sampleBase];
                        accBrake += weight * bestSource[sampleBase + 1];
                        weightSum += weight;
                    }
                }
                if (weightSum > 0.0F) {
                    bestTarget[bestBase] = accSurf / weightSum;
                    bestTarget[bestBase + 1] = accBrake / weightSum;
                } else {
                    bestTarget[bestBase] = 0.0F;
                    bestTarget[bestBase + 1] = 0.0F;
                }
            }
        }

        // Pass 13: vertical height-matched bilateral Gaussian over bestTarget -> output and optional lipOutput:
        for (int iz = 0; iz < mapSize; iz++) {
            for (int ix = 0; ix < mapSize; ix++) {
                int index = iz * mapSize + ix;
                float colH = colHeights[index];
                float pubSurf = noHeight;
                float pubLip = noHeight;
                if (colH > threshold) {
                    float accSurf = 0.0F;
                    float accBrake = 0.0F;
                    float weightSum = 0.0F;
                    for (int offset = -BLUR_RADIUS; offset <= BLUR_RADIUS; offset++) {
                        int sampleZ = clampIndex(iz + offset, mapSize);
                        int sampleIdx = sampleZ * mapSize + ix;
                        float sampleH = colHeights[sampleIdx];
                        if (sampleH > threshold && Math.abs(sampleH - colH) <= heightTolerance) {
                            float weight = BLUR_WEIGHTS[offset + BLUR_RADIUS];
                            int sampleBase = sampleIdx * 2;
                            accSurf += weight * bestTarget[sampleBase];
                            accBrake += weight * bestTarget[sampleBase + 1];
                            weightSum += weight;
                        }
                    }
                    if (weightSum > 0.0F) {
                        float smoothedSurf = accSurf / weightSum;
                        float smoothedBrake = accBrake / weightSum;
                        if (smoothedSurf > minimumLift) {
                            pubSurf = colH + smoothedSurf;
                            pubLip = colH + Math.max(smoothedSurf, smoothedBrake);
                        }
                    }
                }
                output[index] = pubSurf;
                if (lipOutput != null) {
                    lipOutput[index] = pubLip;
                }
            }
        }
    }

    /**
     * Independent brute-force evaluation of one texel (texelX, texelZ) of the flat cavity enclosure map across all four
     * opposing-wall axes and both bilateral feathering passes, for verifying scan in GameTests.
     */
    public static float bruteForceTexel(int mapSize, int cardinalReach, int diagonalReach,
            SnowLee.HeightLookup heights, int minX, int minZ, int windowMinX, int windowMinZ, int windowSize,
            double slope, boolean applyPerpMin, int texelX, int texelZ) {
        float[] result = new float[2];
        bruteForceTexelPair(mapSize, cardinalReach, diagonalReach, heights, minX, minZ, windowMinX, windowMinZ,
                windowSize, slope, applyPerpMin, texelX, texelZ, result);
        return result[0];
    }

    /**
     * Independent brute-force evaluation of both the flat cavity enclosure height (out[0]) and the lower lip of the
     * winning axis's two walls (out[1]) at one texel (texelX, texelZ), for verifying scan in GameTests.
     */
    public static void bruteForceTexelPair(int mapSize, int cardinalReach, int diagonalReach,
            SnowLee.HeightLookup heights, int minX, int minZ, int windowMinX, int windowMinZ, int windowSize,
            double slope, boolean applyPerpMin, int texelX, int texelZ, float[] out) {
        float noHeight = (float) NO_HEIGHT;
        float threshold = (float) NO_HEIGHT_THRESHOLD;
        float heightTolerance = (float) BLUR_HEIGHT_TOLERANCE;
        float minimumLift = (float) MINIMUM_LIFT;
        float floatSlope = (float) slope;
        float diagSlope = (float) (slope * DIAGONAL_STEP);
        float centerH = rawHeightAt(null, heights, windowMinX, windowMinZ, windowSize, minX + texelX, minZ + texelZ,
                noHeight);
        if (!(centerH > threshold)) {
            out[0] = noHeight;
            out[1] = noHeight;
            return;
        }
        float[] rawLift = new float[2];
        float[] axisLift = new float[2];
        float vAccSurf = 0.0F;
        float vAccBrake = 0.0F;
        float vWeightSum = 0.0F;
        for (int dz = -BLUR_RADIUS; dz <= BLUR_RADIUS; dz++) {
            int sampleZ = clampIndex(texelZ + dz, mapSize);
            float rowCenterH = rawHeightAt(null, heights, windowMinX, windowMinZ, windowSize, minX + texelX,
                    minZ + sampleZ, noHeight);
            if (!(rowCenterH > threshold) || Math.abs(rowCenterH - centerH) > heightTolerance) {
                continue;
            }
            float hAccSurf = 0.0F;
            float hAccBrake = 0.0F;
            float hWeightSum = 0.0F;
            for (int dx = -BLUR_RADIUS; dx <= BLUR_RADIUS; dx++) {
                int sampleX = clampIndex(texelX + dx, mapSize);
                float sampleH = rawHeightAt(null, heights, windowMinX, windowMinZ, windowSize, minX + sampleX,
                        minZ + sampleZ, noHeight);
                if (!(sampleH > threshold) || Math.abs(sampleH - rowCenterH) > heightTolerance) {
                    continue;
                }
                bruteForceRawLifts(null, heights, mapSize, cardinalReach, diagonalReach, minX, minZ, windowMinX,
                        windowMinZ, windowSize, floatSlope, diagSlope, applyPerpMin, sampleX, sampleZ, sampleH,
                        noHeight, threshold, rawLift, axisLift);
                float hw = BLUR_WEIGHTS[dx + BLUR_RADIUS];
                hAccSurf += hw * rawLift[0];
                hAccBrake += hw * rawLift[1];
                hWeightSum += hw;
            }
            float horizSurf = hWeightSum > 0.0F ? hAccSurf / hWeightSum : 0.0F;
            float horizBrake = hWeightSum > 0.0F ? hAccBrake / hWeightSum : 0.0F;
            float vw = BLUR_WEIGHTS[dz + BLUR_RADIUS];
            vAccSurf += vw * horizSurf;
            vAccBrake += vw * horizBrake;
            vWeightSum += vw;
        }
        if (vWeightSum > 0.0F) {
            float smoothedSurf = vAccSurf / vWeightSum;
            float smoothedBrake = vAccBrake / vWeightSum;
            if (smoothedSurf > minimumLift) {
                out[0] = centerH + smoothedSurf;
                out[1] = centerH + Math.max(smoothedSurf, smoothedBrake);
                return;
            }
        }
        out[0] = noHeight;
        out[1] = noHeight;
    }

    private static void bruteForceRawLifts(short[] farNoLeaves, SnowLee.HeightLookup heights, int mapSize,
            int cardinalReach, int diagonalReach, int minX, int minZ, int windowMinX, int windowMinZ, int windowSize,
            float floatSlope, float diagSlope, boolean applyPerpMin, int texelX, int texelZ, float columnHeight,
            float noHeight, float threshold, float[] bestOut, float[] axisScratch) {
        bestOut[0] = 0.0F;
        bestOut[1] = 0.0F;
        bruteForceMultiscaleAxis(farNoLeaves, heights, mapSize, cardinalReach, minX, minZ, windowMinX, windowMinZ,
                windowSize, 1, 0, 0, 1, floatSlope, applyPerpMin, texelX, texelZ, columnHeight, noHeight, threshold,
                bestOut, axisScratch);
        bruteForceMultiscaleAxis(farNoLeaves, heights, mapSize, cardinalReach, minX, minZ, windowMinX, windowMinZ,
                windowSize, 0, 1, 1, 0, floatSlope, applyPerpMin, texelX, texelZ, columnHeight, noHeight, threshold,
                bestOut, axisScratch);
        bruteForceMultiscaleAxis(farNoLeaves, heights, mapSize, diagonalReach, minX, minZ, windowMinX, windowMinZ,
                windowSize, 1, 1, 1, -1, diagSlope, applyPerpMin, texelX, texelZ, columnHeight, noHeight, threshold,
                bestOut, axisScratch);
        bruteForceMultiscaleAxis(farNoLeaves, heights, mapSize, diagonalReach, minX, minZ, windowMinX, windowMinZ,
                windowSize, 1, -1, 1, 1, diagSlope, applyPerpMin, texelX, texelZ, columnHeight, noHeight, threshold,
                bestOut, axisScratch);
    }

    private static void bruteForceMultiscaleAxis(short[] farNoLeaves, SnowLee.HeightLookup heights, int mapSize,
            int reach, int minX, int minZ, int windowMinX, int windowMinZ, int windowSize, int dx, int dz, int perpX,
            int perpZ, float stepSlope, boolean applyPerpMin, int texelX, int texelZ, float columnHeight,
            float noHeight, float threshold, float[] bestOut, float[] axisScratch) {
        float posBest = noHeight;
        float posDist = 1.0F;
        float negBest = noHeight;
        float negDist = 1.0F;
        boolean posInBounds = true;
        boolean negInBounds = true;
        int nextCheckpoint = 1;
        for (int step = 1; step <= reach; step++) {
            if (posInBounds) {
                int sx = texelX + dx * (step - 1);
                int sz = texelZ + dz * (step - 1);
                if (sx < 0 || sx >= mapSize || sz < 0 || sz >= mapSize) {
                    posInBounds = false;
                } else {
                    float value = sampleErodedWithDrop(farNoLeaves, heights, windowMinX, windowMinZ, windowSize,
                            minX + sx + dx, minZ + sz + dz, perpX, perpZ, stepSlope * step, applyPerpMin, noHeight,
                            threshold);
                    if (value > threshold && value > posBest) {
                        posBest = value;
                        posDist = step;
                    }
                }
            }
            if (negInBounds) {
                int sx = texelX - dx * (step - 1);
                int sz = texelZ - dz * (step - 1);
                if (sx < 0 || sx >= mapSize || sz < 0 || sz >= mapSize) {
                    negInBounds = false;
                } else {
                    float value = sampleErodedWithDrop(farNoLeaves, heights, windowMinX, windowMinZ, windowSize,
                            minX + sx - dx, minZ + sz - dz, perpX, perpZ, stepSlope * step, applyPerpMin, noHeight,
                            threshold);
                    if (value > threshold && value > negBest) {
                        negBest = value;
                        negDist = step;
                    }
                }
            }
            if (step == nextCheckpoint || step == reach) {
                combineAxisLifts(posBest, posDist, negBest, negDist, stepSlope, columnHeight, threshold, axisScratch);
                updateBestLifts(bestOut, 0, axisScratch[0], axisScratch[1]);
                if (step == nextCheckpoint) {
                    nextCheckpoint *= 2;
                }
            }
        }
    }

    private static void combineAxisLifts(float positiveSloped, float positiveDistance, float negativeSloped,
            float negativeDistance, float stepSlope, float columnHeight, float threshold, float[] liftOut) {
        if (!(columnHeight > threshold) || !(positiveSloped > threshold) || !(negativeSloped > threshold)) {
            liftOut[0] = 0.0F;
            liftOut[1] = 0.0F;
            return;
        }
        float posLip = positiveSloped + stepSlope * positiveDistance;
        float negLip = negativeSloped + stepSlope * negativeDistance;
        float lowerLip = Math.min(posLip, negLip);
        float cappedPos = lowerLip - stepSlope * positiveDistance;
        float cappedNeg = lowerLip - stepSlope * negativeDistance;
        float mutualMargin = Math.min(cappedPos, cappedNeg) - columnHeight;
        if (!(mutualMargin > 0.0F)) {
            liftOut[0] = 0.0F;
            liftOut[1] = 0.0F;
            return;
        }
        float t = Math.max(0.0F, Math.min(1.0F, mutualMargin / (float) MUTUAL_RAMP));
        float gate = t * t * (3.0F - 2.0F * t);
        float rawSurfaceLift = Math.max(0.0F, 0.5F * (cappedPos + cappedNeg) - columnHeight);
        float rawBrakeLift = Math.max(rawSurfaceLift, lowerLip - columnHeight);
        liftOut[0] = gate * rawSurfaceLift;
        liftOut[1] = gate * rawBrakeLift;
    }

    private static void updateBestLifts(float[] best, int bestBase, float candidateSurface, float candidateBrake) {
        float currentSurface = best[bestBase];
        if (candidateSurface > currentSurface) {
            best[bestBase] = candidateSurface;
            best[bestBase + 1] = candidateBrake;
        } else if (candidateSurface == currentSurface) {
            best[bestBase + 1] = Math.max(best[bestBase + 1], candidateBrake);
        }
    }

    /**
     * Zero-allocation cached CPU query that checks whether the flat cavity enclosure surface rises above eyeY anywhere
     * within NEAR_CAVITY_RADIUS blocks of the eye block, so the vanilla fog culling bound counts cavity thinning only
     * when the eye is near an enclosing cavity. Not thread safe.
     */
    public static final class NearCavityQuery {
        private static final int RADIUS = NEAR_CAVITY_RADIUS;
        private static final int RADIUS_SQUARED = RADIUS * RADIUS;
        private static final int RAW_MARGIN = RADIUS + BLUR_RADIUS;
        private static final int RAW_SIDE = 2 * RAW_MARGIN + 1;
        private static final int HORIZ_X_SIDE = 2 * RADIUS + 1;
        private final float[] rawLiftGrid = new float[RAW_SIDE * RAW_SIDE];
        private final float[] colHeightGrid = new float[RAW_SIDE * RAW_SIDE];
        private final float[] horizLiftGrid = new float[RAW_SIDE * HORIZ_X_SIDE];
        private final float[] bestScratch = new float[2];
        private final float[] axisScratch = new float[2];
        private FarHeights cachedFarHeights;
        private int cachedCenterX;
        private int cachedCenterZ;
        private int cachedOriginChunkX;
        private int cachedOriginChunkZ;
        private long cachedHeightsVersion;
        private boolean hasCached;
        private float cachedMaxHeight = (float) NO_HEIGHT;

        /**
         * Whether any column within NEAR_CAVITY_RADIUS blocks of (centerX, centerZ) has flat cavity enclosure height
         * strictly above eyeY. Allocates nothing and caches the scan until the eye enters a new column or FarHeights
         * changes.
         */
        public boolean hasCavityAbove(FarHeights farHeights, int centerX, int centerZ, double eyeY) {
            return maxCavityHeightNear(farHeights, centerX, centerZ) > eyeY;
        }

        /**
         * Highest flat cavity enclosure height h_cav within NEAR_CAVITY_RADIUS blocks of (centerX, centerZ) for a
         * placed FarHeights window. Allocates nothing.
         */
        public float maxCavityHeightNear(FarHeights farHeights, int centerX, int centerZ) {
            if (farHeights == null || !farHeights.isPlaced()) {
                return (float) NO_HEIGHT;
            }
            int originChunkX = farHeights.originChunkX();
            int originChunkZ = farHeights.originChunkZ();
            long heightsVersion = farHeights.noLeavesChangeCount();
            if (hasCached && cachedFarHeights == farHeights && cachedCenterX == centerX && cachedCenterZ == centerZ
                    && cachedOriginChunkX == originChunkX && cachedOriginChunkZ == originChunkZ
                    && cachedHeightsVersion == heightsVersion) {
                return cachedMaxHeight;
            }
            int minX = minCoordinate(originChunkX);
            int minZ = minCoordinate(originChunkZ);
            int windowMinX = originChunkX * CHUNK_WIDTH;
            int windowMinZ = originChunkZ * CHUNK_WIDTH;
            float maxHeight = computeMaxHeightNear(farHeights.noLeavesHeights(), null, MAP_SIZE, minX, minZ,
                    windowMinX, windowMinZ, FarHeights.SIZE, centerX, centerZ);
            cachedFarHeights = farHeights;
            cachedCenterX = centerX;
            cachedCenterZ = centerZ;
            cachedOriginChunkX = originChunkX;
            cachedOriginChunkZ = originChunkZ;
            cachedHeightsVersion = heightsVersion;
            cachedMaxHeight = maxHeight;
            hasCached = true;
            return maxHeight;
        }

        /**
         * Highest flat cavity enclosure height h_cav within NEAR_CAVITY_RADIUS blocks of (centerX, centerZ) for a
         * synthetic height lookup in GameTests. Allocates nothing.
         */
        public float maxCavityHeightNear(SnowLee.HeightLookup heights, int mapSize, int minX, int minZ, int windowMinX,
                int windowMinZ, int windowSize, int centerX, int centerZ) {
            return computeMaxHeightNear(null, heights, mapSize, minX, minZ, windowMinX, windowMinZ, windowSize,
                    centerX, centerZ);
        }

        public void clear() {
            hasCached = false;
            cachedFarHeights = null;
            cachedMaxHeight = (float) NO_HEIGHT;
        }

        private float computeMaxHeightNear(short[] farNoLeaves, SnowLee.HeightLookup lookup, int mapSize, int minX,
                int minZ, int windowMinX, int windowMinZ, int windowSize, int centerX, int centerZ) {
            float floatSlope = (float) ENCLOSURE_SLOPE;
            float diagSlope = (float) (ENCLOSURE_SLOPE * DIAGONAL_STEP);
            float noHeight = (float) NO_HEIGHT;
            float threshold = (float) NO_HEIGHT_THRESHOLD;
            float heightTolerance = (float) BLUR_HEIGHT_TOLERANCE;
            float minimumLift = (float) MINIMUM_LIFT;

            for (int gz = 0; gz < RAW_SIDE; gz++) {
                int worldZ = centerZ + gz - RAW_MARGIN;
                int texelZ = clampIndex(worldZ - minZ, mapSize);
                int row = gz * RAW_SIDE;
                for (int gx = 0; gx < RAW_SIDE; gx++) {
                    int worldX = centerX + gx - RAW_MARGIN;
                    int texelX = clampIndex(worldX - minX, mapSize);
                    int slot = row + gx;
                    float colH = rawHeightAt(farNoLeaves, lookup, windowMinX, windowMinZ, windowSize,
                            minX + texelX, minZ + texelZ, noHeight);
                    colHeightGrid[slot] = colH;
                    if (colH > threshold) {
                        bruteForceRawLifts(farNoLeaves, lookup, mapSize, CARDINAL_REACH, DIAGONAL_REACH, minX, minZ,
                                windowMinX, windowMinZ, windowSize, floatSlope, diagSlope, true, texelX, texelZ,
                                colH, noHeight, threshold, bestScratch, axisScratch);
                        rawLiftGrid[slot] = bestScratch[0];
                    } else {
                        rawLiftGrid[slot] = 0.0F;
                    }
                }
            }

            for (int gz = 0; gz < RAW_SIDE; gz++) {
                int rawRow = gz * RAW_SIDE;
                int horizRow = gz * HORIZ_X_SIDE;
                for (int hx = 0; hx < HORIZ_X_SIDE; hx++) {
                    int gx = hx + BLUR_RADIUS;
                    float rowColH = colHeightGrid[rawRow + gx];
                    if (!(rowColH > threshold)) {
                        horizLiftGrid[horizRow + hx] = 0.0F;
                        continue;
                    }
                    float acc = 0.0F;
                    float weightSum = 0.0F;
                    for (int offset = -BLUR_RADIUS; offset <= BLUR_RADIUS; offset++) {
                        int sampleSlot = rawRow + gx + offset;
                        float sampleH = colHeightGrid[sampleSlot];
                        if (sampleH > threshold && Math.abs(sampleH - rowColH) <= heightTolerance) {
                            float weight = BLUR_WEIGHTS[offset + BLUR_RADIUS];
                            acc += weight * rawLiftGrid[sampleSlot];
                            weightSum += weight;
                        }
                    }
                    horizLiftGrid[horizRow + hx] = weightSum > 0.0F ? acc / weightSum : 0.0F;
                }
            }

            float best = noHeight;
            for (int oz = -RADIUS; oz <= RADIUS; oz++) {
                int worldZ = centerZ + oz;
                if (worldZ < minZ || worldZ >= minZ + mapSize) {
                    continue;
                }
                int gz = oz + RAW_MARGIN;
                for (int ox = -RADIUS; ox <= RADIUS; ox++) {
                    if (ox * ox + oz * oz > RADIUS_SQUARED) {
                        continue;
                    }
                    int worldX = centerX + ox;
                    if (worldX < minX || worldX >= minX + mapSize) {
                        continue;
                    }
                    int gx = ox + RAW_MARGIN;
                    int hx = ox + RADIUS;
                    float centerH = colHeightGrid[gz * RAW_SIDE + gx];
                    if (!(centerH > threshold)) {
                        continue;
                    }
                    float acc = 0.0F;
                    float weightSum = 0.0F;
                    for (int offset = -BLUR_RADIUS; offset <= BLUR_RADIUS; offset++) {
                        int sampleGz = gz + offset;
                        float sampleH = colHeightGrid[sampleGz * RAW_SIDE + gx];
                        if (sampleH > threshold && Math.abs(sampleH - centerH) <= heightTolerance) {
                            float weight = BLUR_WEIGHTS[offset + BLUR_RADIUS];
                            acc += weight * horizLiftGrid[sampleGz * HORIZ_X_SIDE + hx];
                            weightSum += weight;
                        }
                    }
                    if (weightSum > 0.0F) {
                        float smoothedSurf = acc / weightSum;
                        if (smoothedSurf > minimumLift) {
                            float surface = centerH + smoothedSurf;
                            if (surface > best) {
                                best = surface;
                            }
                        }
                    }
                }
            }
            return best;
        }
    }

    private static void scanWall(float[] source, float[] distanceSource, int mapSize, int ix, int iz, int offsetX,
            int offsetZ, int channel, float drop, int stride, float threshold, float[] wallOut) {
        int index = (iz * mapSize + ix) * 4 + channel;
        float sloped = source[index];
        float distance = distanceSource[index];
        int sampleX = ix + offsetX;
        int sampleZ = iz + offsetZ;
        if (sampleX >= 0 && sampleX < mapSize && sampleZ >= 0 && sampleZ < mapSize) {
            int sampleIndex = (sampleZ * mapSize + sampleX) * 4 + channel;
            float neighbor = source[sampleIndex];
            if (neighbor > threshold && neighbor - drop > sloped) {
                sloped = neighbor - drop;
                distance = distanceSource[sampleIndex] + stride;
            }
        }
        wallOut[0] = sloped;
        wallOut[1] = distance;
    }

    private static void scanStep(float[] source, float[] distanceSource, float[] target, float[] distanceTarget,
            int mapSize, int ix, int iz, int offsetX, int offsetZ, int channel, int base, float drop, int stride,
            float threshold, float[] wall) {
        scanWall(source, distanceSource, mapSize, ix, iz, offsetX, offsetZ, channel, drop, stride, threshold, wall);
        target[base + channel] = wall[0];
        distanceTarget[base + channel] = wall[1];
    }

    private static float rawHeightAt(short[] farNoLeaves, SnowLee.HeightLookup lookup, int windowMinX, int windowMinZ,
            int windowSize, int colX, int colZ, float noHeight) {
        if (colX < windowMinX || colX >= windowMinX + windowSize || colZ < windowMinZ
                || colZ >= windowMinZ + windowSize) {
            return noHeight;
        }
        short height = farNoLeaves != null ? farNoLeaves[FarHeights.texelOf(colX, colZ)]
                : lookup.heightAt(colX, colZ);
        if (height <= FarHeights.UNKNOWN) {
            return noHeight;
        }
        return height;
    }

    private static float sampleErodedWithDrop(short[] farNoLeaves, SnowLee.HeightLookup lookup, int windowMinX,
            int windowMinZ, int windowSize, int colX, int colZ, int perpX, int perpZ, float drop, boolean applyPerpMin,
            float noHeight, float threshold) {
        float center = rawHeightAt(farNoLeaves, lookup, windowMinX, windowMinZ, windowSize, colX, colZ, noHeight);
        if (!(center > threshold)) {
            return noHeight;
        }
        float eroded = center;
        if (applyPerpMin) {
            float minusH = rawHeightAt(farNoLeaves, lookup, windowMinX, windowMinZ, windowSize, colX - perpX,
                    colZ - perpZ, noHeight);
            float plusH = rawHeightAt(farNoLeaves, lookup, windowMinX, windowMinZ, windowSize, colX + perpX,
                    colZ + perpZ, noHeight);
            if (!(minusH > threshold) || !(plusH > threshold)) {
                return noHeight;
            }
            eroded = Math.min(center, Math.min(minusH, plusH));
        }
        float value = eroded - drop;
        return value > threshold ? value : noHeight;
    }

    private static int clampIndex(int index, int size) {
        return Math.max(0, Math.min(size - 1, index));
    }

    private static double clampDecayLength(double decayLength) {
        if (!(decayLength >= SnowFogWalk.MINIMUM_DECAY_LENGTH)) {
            return SnowFogWalk.MINIMUM_DECAY_LENGTH;
        }
        return Math.min(SnowFogWalk.MAXIMUM_DECAY_LENGTH, decayLength);
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
