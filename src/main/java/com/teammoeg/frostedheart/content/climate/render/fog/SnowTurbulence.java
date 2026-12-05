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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * A periodic, divergence-free 3D turbulent velocity field baked once on a background thread from random Fourier modes
 * over a 64-block cube, normalized by a single scalar to RMS 1 per axis.
 * Modes are grouped in cyclic axis triplets with amplitudes perpendicular to the discrete central-difference wave
 * vector, so the baked grid has near-zero central-difference divergence and identical energy on all three axes without
 * unequal per-axis scaling.
 * Plain Java with no client types so GameTests can check the field and simulate turbulent flake density directly.
 */
public final class SnowTurbulence {
    /**
     * Voxels per side of the periodic 3D velocity texture.
     */
    public static final int SIZE = 64;
    public static final int MASK = SIZE - 1;
    public static final long DEFAULT_SEED = 20261129L;
    /**
     * Wavelength range in blocks of the Fourier modes on the base 64-block tile.
     */
    public static final double MIN_WAVELENGTH = 4.0;
    public static final double MAX_WAVELENGTH = 32.0;
    public static final double MIN_WAVE_NUMBER = SIZE / MAX_WAVELENGTH;
    public static final double MAX_WAVE_NUMBER = SIZE / MIN_WAVELENGTH;
    /**
     * Tile periods in blocks at snowTurbulenceScale = 1 for the primary and rotated secondary reads. Both exceed the
     * 40-block flake box so no pattern repeats inside the view.
     */
    public static final double PRIMARY_TILE_BLOCKS = 64.0;
    public static final double SECONDARY_TILE_BLOCKS = 41.0;
    /**
     * Equal weights with sum of squares 1 so combining two independent unit-RMS scales preserves unit RMS per axis.
     */
    public static final double PRIMARY_WEIGHT = Math.sqrt(0.5);
    public static final double SECONDARY_WEIGHT = Math.sqrt(0.5);
    /**
     * Horizontal drift multiplier and vertical drift share of the secondary scale so the two scales slide past each
     * other without repeating.
     */
    public static final double SECONDARY_DRIFT_SHARE = 0.9;
    public static final double SECONDARY_VERTICAL_DRIFT_SHARE = 0.15;
    /**
     * Exact rational proper rotation matrix R in SO(3) (R^T R = I, det(R) = +1) used to sample the secondary tile
     * without axis alignment, matching SNOW_TURB_ROTATION in snow_flake_update.fsh.
     */
    public static final double ROTATION_00 = 4.0 / 9.0;
    public static final double ROTATION_01 = -4.0 / 9.0;
    public static final double ROTATION_02 = 7.0 / 9.0;
    public static final double ROTATION_10 = 8.0 / 9.0;
    public static final double ROTATION_11 = 1.0 / 9.0;
    public static final double ROTATION_12 = -4.0 / 9.0;
    public static final double ROTATION_20 = 1.0 / 9.0;
    public static final double ROTATION_21 = 8.0 / 9.0;
    public static final double ROTATION_22 = 4.0 / 9.0;

    private static final int BAND_COUNT = 6;
    private static final int[] TRIPLETS_PER_BAND = {10, 16, 16, 16, 16, 16};
    private static final int MAX_AXIS_K = (int) Math.floor(MAX_WAVE_NUMBER);

    private final float[] rgba;

    private SnowTurbulence(float[] rgba) {
        this.rgba = rgba;
    }

    /**
     * Bakes a 64^3 periodic divergence-free velocity field from the given seed using cosine and sine lookup tables and
     * the angle-sum rule. Allocates and runs once per session on a background thread.
     */
    public static SnowTurbulence generate(long seed) {
        Random random = new Random(seed);
        double[] cosTable = new double[SIZE];
        double[] sinTable = new double[SIZE];
        for (int index = 0; index < SIZE; index++) {
            double angle = 2.0 * Math.PI * index / SIZE;
            cosTable[index] = Math.cos(angle);
            sinTable[index] = Math.sin(angle);
        }

        double[] bandEdges = new double[BAND_COUNT + 1];
        double ratio = MAX_WAVE_NUMBER / MIN_WAVE_NUMBER;
        for (int band = 0; band <= BAND_COUNT; band++) {
            bandEdges[band] = MIN_WAVE_NUMBER * Math.pow(ratio, (double) band / BAND_COUNT);
        }

        List<Mode> modes = new ArrayList<>(276);
        Set<Integer> usedWaveVectors = new HashSet<>();
        for (int band = 0; band < BAND_COUNT; band++) {
            double minK = bandEdges[band];
            double maxK = bandEdges[band + 1];
            double minKSq = minK * minK;
            double maxKSq = maxK * maxK;
            List<int[]> candidates = new ArrayList<>();
            for (int kx = 0; kx <= MAX_AXIS_K; kx++) {
                int minKy = kx == 0 ? 0 : -MAX_AXIS_K;
                for (int ky = minKy; ky <= MAX_AXIS_K; ky++) {
                    int minKz = (kx == 0 && ky == 0) ? 1 : -MAX_AXIS_K;
                    for (int kz = minKz; kz <= MAX_AXIS_K; kz++) {
                        // Skip (k, k, k) whose cyclic permutation is itself so every cyclic triplet has 3 distinct modes:
                        if (kx == ky && ky == kz) {
                            continue;
                        }
                        int kSq = kx * kx + ky * ky + kz * kz;
                        boolean inside = band == 0
                                ? (kSq >= minKSq - 1.0e-9 && kSq <= maxKSq + 1.0e-9)
                                : (kSq > minKSq + 1.0e-9 && kSq <= maxKSq + 1.0e-9);
                        if (inside) {
                            candidates.add(new int[]{kx, ky, kz});
                        }
                    }
                }
            }
            for (int index = candidates.size() - 1; index > 0; index--) {
                int swapIndex = random.nextInt(index + 1);
                int[] swapped = candidates.get(index);
                candidates.set(index, candidates.get(swapIndex));
                candidates.set(swapIndex, swapped);
            }

            List<int[]> chosenTriplets = new ArrayList<>(TRIPLETS_PER_BAND[band]);
            for (int[] candidate : candidates) {
                if (chosenTriplets.size() >= TRIPLETS_PER_BAND[band]) {
                    break;
                }
                int key0 = canonicalKey(candidate[0], candidate[1], candidate[2]);
                int key1 = canonicalKey(candidate[1], candidate[2], candidate[0]);
                int key2 = canonicalKey(candidate[2], candidate[0], candidate[1]);
                if (key0 == key1 || key0 == key2 || key1 == key2) {
                    continue;
                }
                if (usedWaveVectors.contains(key0) || usedWaveVectors.contains(key1)
                        || usedWaveVectors.contains(key2)) {
                    continue;
                }
                usedWaveVectors.add(key0);
                usedWaveVectors.add(key1);
                usedWaveVectors.add(key2);
                chosenTriplets.add(candidate);
            }
            if (chosenTriplets.isEmpty()) {
                continue;
            }
            // Kolmogorov 1D energy integral over [minK, maxK] is proportional to minK^(-2/3) - maxK^(-2/3):
            double bandEnergy = Math.pow(minK, -2.0 / 3.0) - Math.pow(maxK, -2.0 / 3.0);
            double amplitude = Math.sqrt(bandEnergy / (3.0 * chosenTriplets.size()));
            for (int[] wave : chosenTriplets) {
                int kx = wave[0];
                int ky = wave[1];
                int kz = wave[2];
                // Project onto the plane perpendicular to the central-difference wave vector sin(2 * pi * k / SIZE):
                double effX = Math.sin(2.0 * Math.PI * kx / SIZE);
                double effY = Math.sin(2.0 * Math.PI * ky / SIZE);
                double effZ = Math.sin(2.0 * Math.PI * kz / SIZE);
                double effLength = Math.sqrt(effX * effX + effY * effY + effZ * effZ);
                double nx = effX / effLength;
                double ny = effY / effLength;
                double nz = effZ / effLength;
                double e1x;
                double e1y;
                double e1z;
                if (Math.abs(nx) < 0.8) {
                    e1x = 0.0;
                    e1y = -nz;
                    e1z = ny;
                } else {
                    e1x = -nz;
                    e1y = 0.0;
                    e1z = nx;
                }
                double e1Len = Math.sqrt(e1x * e1x + e1y * e1y + e1z * e1z);
                e1x /= e1Len;
                e1y /= e1Len;
                e1z /= e1Len;
                double e2x = ny * e1z - nz * e1y;
                double e2y = nz * e1x - nx * e1z;
                double e2z = nx * e1y - ny * e1x;
                double polarization = random.nextDouble() * 2.0 * Math.PI;
                double cosPol = Math.cos(polarization);
                double sinPol = Math.sin(polarization);
                float ax = (float) (amplitude * (cosPol * e1x + sinPol * e2x));
                float ay = (float) (amplitude * (cosPol * e1y + sinPol * e2y));
                float az = (float) (amplitude * (cosPol * e1z + sinPol * e2z));
                // Cyclic permutations keep a . k_eff == 0 identically and give exact equal energy on all three axes:
                modes.add(new Mode(kx, ky, kz, ax, ay, az, random.nextDouble() * 2.0 * Math.PI));
                modes.add(new Mode(ky, kz, kx, ay, az, ax, random.nextDouble() * 2.0 * Math.PI));
                modes.add(new Mode(kz, kx, ky, az, ax, ay, random.nextDouble() * 2.0 * Math.PI));
            }
        }

        int voxelCount = SIZE * SIZE * SIZE;
        float[] vx = new float[voxelCount];
        float[] vy = new float[voxelCount];
        float[] vz = new float[voxelCount];
        float[] cx = new float[SIZE];
        float[] sx = new float[SIZE];
        float[] cy = new float[SIZE];
        float[] sy = new float[SIZE];
        float[] cz = new float[SIZE];
        float[] sz = new float[SIZE];

        for (Mode mode : modes) {
            double cosPhi = Math.cos(mode.phase);
            double sinPhi = Math.sin(mode.phase);
            for (int index = 0; index < SIZE; index++) {
                int ix = (mode.kx * index) & MASK;
                int iy = (mode.ky * index) & MASK;
                int iz = (mode.kz * index) & MASK;
                cx[index] = (float) cosTable[ix];
                sx[index] = (float) sinTable[ix];
                cy[index] = (float) cosTable[iy];
                sy[index] = (float) sinTable[iy];
                double czBase = cosTable[iz];
                double szBase = sinTable[iz];
                cz[index] = (float) (czBase * cosPhi - szBase * sinPhi);
                sz[index] = (float) (szBase * cosPhi + czBase * sinPhi);
            }
            float ax = mode.ax;
            float ay = mode.ay;
            float az = mode.az;
            for (int z = 0; z < SIZE; z++) {
                float cZ = cz[z];
                float sZ = sz[z];
                int sliceBase = z * SIZE * SIZE;
                for (int y = 0; y < SIZE; y++) {
                    float cY = cy[y];
                    float sY = sy[y];
                    float cYZ = cY * cZ - sY * sZ;
                    float sYZ = sY * cZ + cY * sZ;
                    int rowBase = sliceBase + y * SIZE;
                    for (int x = 0; x < SIZE; x++) {
                        float wave = cx[x] * cYZ - sx[x] * sYZ;
                        int idx = rowBase + x;
                        vx[idx] += ax * wave;
                        vy[idx] += ay * wave;
                        vz[idx] += az * wave;
                    }
                }
            }
        }

        double sumSq = 0.0;
        for (int idx = 0; idx < voxelCount; idx++) {
            double x = vx[idx];
            double y = vy[idx];
            double z = vz[idx];
            sumSq += x * x + y * y + z * z;
        }
        float scale = sumSq > 0.0 ? (float) (1.0 / Math.sqrt(sumSq / (3.0 * voxelCount))) : 0.0F;
        float[] rgba = new float[voxelCount * 4];
        for (int idx = 0; idx < voxelCount; idx++) {
            int base = idx * 4;
            rgba[base] = vx[idx] * scale;
            rgba[base + 1] = vy[idx] * scale;
            rgba[base + 2] = vz[idx] * scale;
            rgba[base + 3] = 0.0F;
        }
        return new SnowTurbulence(rgba);
    }

    public int size() {
        return SIZE;
    }

    /**
     * Packed RGBA float buffer of length SIZE * SIZE * SIZE * 4 (x inner, y middle, z outer, alpha 0) for direct upload
     * to a GL_RGBA16F 3D texture.
     */
    public float[] rgba() {
        return rgba;
    }

    public float velocityX(int x, int y, int z) {
        return rgba[voxelOffset(x, y, z)];
    }

    public float velocityY(int x, int y, int z) {
        return rgba[voxelOffset(x, y, z) + 1];
    }

    public float velocityZ(int x, int y, int z) {
        return rgba[voxelOffset(x, y, z) + 2];
    }

    /**
     * Trilinearly samples the periodic 3D field at normalized UVW coordinates, matching OpenGL GL_LINEAR + GL_REPEAT.
     */
    public void sampleTrilinear(double u, double v, double w, double[] out) {
        double fx = wrapUnit(u) * SIZE - 0.5;
        double fy = wrapUnit(v) * SIZE - 0.5;
        double fz = wrapUnit(w) * SIZE - 0.5;
        int x0 = (int) Math.floor(fx);
        int y0 = (int) Math.floor(fy);
        int z0 = (int) Math.floor(fz);
        double tx = fx - x0;
        double ty = fy - y0;
        double tz = fz - z0;
        int ix0 = x0 & MASK;
        int iy0 = y0 & MASK;
        int iz0 = z0 & MASK;
        int ix1 = (x0 + 1) & MASK;
        int iy1 = (y0 + 1) & MASK;
        int iz1 = (z0 + 1) & MASK;
        int o000 = ((iz0 * SIZE + iy0) * SIZE + ix0) * 4;
        int o100 = ((iz0 * SIZE + iy0) * SIZE + ix1) * 4;
        int o010 = ((iz0 * SIZE + iy1) * SIZE + ix0) * 4;
        int o110 = ((iz0 * SIZE + iy1) * SIZE + ix1) * 4;
        int o001 = ((iz1 * SIZE + iy0) * SIZE + ix0) * 4;
        int o101 = ((iz1 * SIZE + iy0) * SIZE + ix1) * 4;
        int o011 = ((iz1 * SIZE + iy1) * SIZE + ix0) * 4;
        int o111 = ((iz1 * SIZE + iy1) * SIZE + ix1) * 4;
        double wx0 = 1.0 - tx;
        double wy0 = 1.0 - ty;
        double wz0 = 1.0 - tz;
        for (int axis = 0; axis < 3; axis++) {
            double c00 = rgba[o000 + axis] * wx0 + rgba[o100 + axis] * tx;
            double c10 = rgba[o010 + axis] * wx0 + rgba[o110 + axis] * tx;
            double c01 = rgba[o001 + axis] * wx0 + rgba[o101 + axis] * tx;
            double c11 = rgba[o011 + axis] * wx0 + rgba[o111 + axis] * tx;
            double c0 = c00 * wy0 + c10 * ty;
            double c1 = c01 * wy0 + c11 * ty;
            out[axis] = c0 * wz0 + c1 * tz;
        }
    }

    /**
     * Evaluates the two-scale rotated turbulence velocity at a flake offset from the camera, matching snowTurbulenceAt
     * in snow_flake_update.fsh. Allocates nothing when scratch buffers are supplied.
     */
    public void sampleTwoScale(double eyeUv1X, double eyeUv1Y, double eyeUv1Z, double eyeUv2X, double eyeUv2Y,
            double eyeUv2Z, double offsetX, double offsetY, double offsetZ, double scale, double strength,
            double[] scratch1, double[] scratch2, double[] out) {
        if (!(strength > 0.0) || !Double.isFinite(strength)) {
            out[0] = 0.0;
            out[1] = 0.0;
            out[2] = 0.0;
            return;
        }
        double safeScale = clampScale(scale);
        double invTile1 = 1.0 / (PRIMARY_TILE_BLOCKS * safeScale);
        double invTile2 = 1.0 / (SECONDARY_TILE_BLOCKS * safeScale);
        sampleTrilinear(eyeUv1X + offsetX * invTile1, eyeUv1Y + offsetY * invTile1, eyeUv1Z + offsetZ * invTile1,
                scratch1);
        double rotX = ROTATION_00 * offsetX + ROTATION_01 * offsetY + ROTATION_02 * offsetZ;
        double rotY = ROTATION_10 * offsetX + ROTATION_11 * offsetY + ROTATION_12 * offsetZ;
        double rotZ = ROTATION_20 * offsetX + ROTATION_21 * offsetY + ROTATION_22 * offsetZ;
        sampleTrilinear(eyeUv2X + rotX * invTile2, eyeUv2Y + rotY * invTile2, eyeUv2Z + rotZ * invTile2, scratch2);
        // Turn secondary velocity back with R^T so div(R^T u(R x)) = div(u) = 0:
        double u2x = ROTATION_00 * scratch2[0] + ROTATION_10 * scratch2[1] + ROTATION_20 * scratch2[2];
        double u2y = ROTATION_01 * scratch2[0] + ROTATION_11 * scratch2[1] + ROTATION_21 * scratch2[2];
        double u2z = ROTATION_02 * scratch2[0] + ROTATION_12 * scratch2[1] + ROTATION_22 * scratch2[2];
        out[0] = (scratch1[0] * PRIMARY_WEIGHT + u2x * SECONDARY_WEIGHT) * strength;
        out[1] = (scratch1[1] * PRIMARY_WEIGHT + u2y * SECONDARY_WEIGHT) * strength;
        out[2] = (scratch1[2] * PRIMARY_WEIGHT + u2z * SECONDARY_WEIGHT) * strength;
    }

    /**
     * Evaluates the world-locked, divergence-free boundary-layer turbulence velocity for blowing snow grains:
     * horizontally repeated by an exact integer factor and vertically squashed by verticalAspect (u_y = alpha * v_y,
     * y_sample = worldY / alpha) so div(u) stays identically zero, matching snowBlowingTurbulenceAt in
     * snow_flake_update.fsh. Allocates nothing when scratch buffers are supplied.
     */
    public void sampleTwoScaleBlowing(double eyeUv1X, double eyeUv1Y, double eyeUv1Z, double eyeUv2X, double eyeUv2Y,
            double eyeUv2Z, double offsetX, double offsetY, double offsetZ, double cameraWorldY, double scale,
            double strength, double horizontalRepeat, double verticalAspect, double[] scratch1, double[] scratch2,
            double[] out) {
        if (!(strength > 0.0) || !Double.isFinite(strength) || !(verticalAspect > 0.0)) {
            out[0] = 0.0;
            out[1] = 0.0;
            out[2] = 0.0;
            return;
        }
        double safeScale = clampScale(scale);
        double invTile1 = horizontalRepeat / (PRIMARY_TILE_BLOCKS * safeScale);
        double invTile2 = horizontalRepeat / (SECONDARY_TILE_BLOCKS * safeScale);
        double worldY = cameraWorldY + offsetY;
        double stretchedY = offsetY + (1.0 / verticalAspect - 1.0) * worldY;
        sampleTrilinear(horizontalRepeat * eyeUv1X + offsetX * invTile1,
                horizontalRepeat * eyeUv1Y + stretchedY * invTile1,
                horizontalRepeat * eyeUv1Z + offsetZ * invTile1, scratch1);
        double rotX = ROTATION_00 * offsetX + ROTATION_01 * stretchedY + ROTATION_02 * offsetZ;
        double rotY = ROTATION_10 * offsetX + ROTATION_11 * stretchedY + ROTATION_12 * offsetZ;
        double rotZ = ROTATION_20 * offsetX + ROTATION_21 * stretchedY + ROTATION_22 * offsetZ;
        sampleTrilinear(horizontalRepeat * eyeUv2X + rotX * invTile2,
                horizontalRepeat * eyeUv2Y + rotY * invTile2,
                horizontalRepeat * eyeUv2Z + rotZ * invTile2, scratch2);
        double u2x = ROTATION_00 * scratch2[0] + ROTATION_10 * scratch2[1] + ROTATION_20 * scratch2[2];
        double u2y = ROTATION_01 * scratch2[0] + ROTATION_11 * scratch2[1] + ROTATION_21 * scratch2[2];
        double u2z = ROTATION_02 * scratch2[0] + ROTATION_12 * scratch2[1] + ROTATION_22 * scratch2[2];
        out[0] = (scratch1[0] * PRIMARY_WEIGHT + u2x * SECONDARY_WEIGHT) * strength;
        out[1] = (scratch1[1] * PRIMARY_WEIGHT + u2y * SECONDARY_WEIGHT) * strength * verticalAspect;
        out[2] = (scratch1[2] * PRIMARY_WEIGHT + u2z * SECONDARY_WEIGHT) * strength;
    }

    /**
     * Root-mean-square of one velocity component over the whole 64^3 grid.
     */
    public double axisRms(int axis) {
        int voxelCount = SIZE * SIZE * SIZE;
        double sumSq = 0.0;
        for (int idx = 0; idx < voxelCount; idx++) {
            double value = rgba[idx * 4 + axis];
            sumSq += value * value;
        }
        return Math.sqrt(sumSq / voxelCount);
    }

    /**
     * Mean of one velocity component over the whole 64^3 grid.
     */
    public double axisMean(int axis) {
        int voxelCount = SIZE * SIZE * SIZE;
        double sum = 0.0;
        for (int idx = 0; idx < voxelCount; idx++) {
            sum += rgba[idx * 4 + axis];
        }
        return sum / voxelCount;
    }

    /**
     * Ratio of central-difference divergence RMS to central-difference Frobenius gradient RMS over the periodic grid.
     */
    public double centralDifferenceDivergenceRatio() {
        double divSq = 0.0;
        double gradSq = 0.0;
        for (int z = 0; z < SIZE; z++) {
            int zm = (z - 1) & MASK;
            int zp = (z + 1) & MASK;
            for (int y = 0; y < SIZE; y++) {
                int ym = (y - 1) & MASK;
                int yp = (y + 1) & MASK;
                for (int x = 0; x < SIZE; x++) {
                    int xm = (x - 1) & MASK;
                    int xp = (x + 1) & MASK;
                    double duDx = 0.5 * (velocityX(xp, y, z) - velocityX(xm, y, z));
                    double dvDx = 0.5 * (velocityY(xp, y, z) - velocityY(xm, y, z));
                    double dwDx = 0.5 * (velocityZ(xp, y, z) - velocityZ(xm, y, z));
                    double duDy = 0.5 * (velocityX(x, yp, z) - velocityX(x, ym, z));
                    double dvDy = 0.5 * (velocityY(x, yp, z) - velocityY(x, ym, z));
                    double dwDy = 0.5 * (velocityZ(x, yp, z) - velocityZ(x, ym, z));
                    double duDz = 0.5 * (velocityX(x, y, zp) - velocityX(x, y, zm));
                    double dvDz = 0.5 * (velocityY(x, y, zp) - velocityY(x, y, zm));
                    double dwDz = 0.5 * (velocityZ(x, y, zp) - velocityZ(x, y, zm));
                    double div = duDx + dvDy + dwDz;
                    divSq += div * div;
                    gradSq += duDx * duDx + dvDx * dvDx + dwDx * dwDx
                            + duDy * duDy + dvDy * dvDy + dwDy * dwDy
                            + duDz * duDz + dvDz * dvDz + dwDz * dwDz;
                }
            }
        }
        return gradSq > 0.0 ? Math.sqrt(divSq / gradSq) : 0.0;
    }

    /**
     * Clamps snowTurbulenceScale to 1 or more so both tiles stay larger than the 40-block box.
     */
    public static double clampScale(double scale) {
        if (!Double.isFinite(scale) || scale < 1.0) {
            return 1.0;
        }
        return scale;
    }

    /**
     * Computes the combined turbulent velocity RMS in blocks per second: snowTurbulence times the flake drift speed.
     */
    public static double strength(double setting, double flakeDriftSpeed) {
        if (!(setting > 0.0) || !Double.isFinite(setting) || !(flakeDriftSpeed > 0.0)
                || !Double.isFinite(flakeDriftSpeed)) {
            return 0.0;
        }
        return setting * flakeDriftSpeed;
    }

    private static int voxelOffset(int x, int y, int z) {
        return (((z & MASK) * SIZE + (y & MASK)) * SIZE + (x & MASK)) * 4;
    }

    private static double wrapUnit(double value) {
        return value - Math.floor(value);
    }

    private static int canonicalKey(int kx, int ky, int kz) {
        int cx = kx;
        int cy = ky;
        int cz = kz;
        if (cx < 0 || (cx == 0 && cy < 0) || (cx == 0 && cy == 0 && cz < 0)) {
            cx = -cx;
            cy = -cy;
            cz = -cz;
        }
        return ((cx + 32) << 12) | ((cy + 32) << 6) | (cz + 32);
    }

    private static final class Mode {
        private final int kx;
        private final int ky;
        private final int kz;
        private final float ax;
        private final float ay;
        private final float az;
        private final double phase;

        private Mode(int kx, int ky, int kz, float ax, float ay, float az, double phase) {
            this.kx = kx;
            this.ky = ky;
            this.kz = kz;
            this.ax = ax;
            this.ay = ay;
            this.az = az;
            this.phase = phase;
        }
    }

    /**
     * Tracks the moving tile offsets of both turbulence scales in double precision and reduces camera minus offset
     * modulo each tile on the CPU so shader UV coordinates keep full precision far from the world origin. Allocates
     * nothing after construction.
     */
    public static final class DriftTracker {
        private double primaryUvX;
        private double primaryUvZ;
        private double secondaryUvX;
        private double secondaryUvY;
        private double secondaryUvZ;

        public void reset() {
            primaryUvX = 0.0;
            primaryUvZ = 0.0;
            secondaryUvX = 0.0;
            secondaryUvY = 0.0;
            secondaryUvZ = 0.0;
        }

        /**
         * Advances both tile offsets by one frame of flake mean drift, wrapped into [0, 1) in normalized tile UV.
         */
        public void advance(double stepSeconds, double flakeDriftSpeed, double windDirection, double scale) {
            if (!(stepSeconds > 0.0) || !Double.isFinite(stepSeconds) || !(flakeDriftSpeed > 0.0)
                    || !Double.isFinite(flakeDriftSpeed)) {
                return;
            }
            double safeScale = clampScale(scale);
            double tile1 = PRIMARY_TILE_BLOCKS * safeScale;
            double tile2 = SECONDARY_TILE_BLOCKS * safeScale;
            double driftX = flakeDriftSpeed * Math.cos(windDirection) * stepSeconds;
            double driftZ = flakeDriftSpeed * Math.sin(windDirection) * stepSeconds;
            primaryUvX = wrapUnit(primaryUvX + driftX / tile1);
            primaryUvZ = wrapUnit(primaryUvZ + driftZ / tile1);

            double secWorldX = driftX * SECONDARY_DRIFT_SHARE;
            double secWorldY = flakeDriftSpeed * SECONDARY_VERTICAL_DRIFT_SHARE * stepSeconds;
            double secWorldZ = driftZ * SECONDARY_DRIFT_SHARE;
            double rotX = ROTATION_00 * secWorldX + ROTATION_01 * secWorldY + ROTATION_02 * secWorldZ;
            double rotY = ROTATION_10 * secWorldX + ROTATION_11 * secWorldY + ROTATION_12 * secWorldZ;
            double rotZ = ROTATION_20 * secWorldX + ROTATION_21 * secWorldY + ROTATION_22 * secWorldZ;
            secondaryUvX = wrapUnit(secondaryUvX + rotX / tile2);
            secondaryUvY = wrapUnit(secondaryUvY + rotY / tile2);
            secondaryUvZ = wrapUnit(secondaryUvZ + rotZ / tile2);
        }

        /**
         * Writes the wrapped primary-scale eye UV into out[0..2].
         */
        public void primaryEyeUv(double cameraX, double cameraY, double cameraZ, double scale, float[] out) {
            double tile1 = PRIMARY_TILE_BLOCKS * clampScale(scale);
            out[0] = (float) wrapUnit(cameraX / tile1 - primaryUvX);
            out[1] = (float) wrapUnit(cameraY / tile1);
            out[2] = (float) wrapUnit(cameraZ / tile1 - primaryUvZ);
        }

        /**
         * Writes the wrapped rotated secondary-scale eye UV into out[0..2].
         */
        public void secondaryEyeUv(double cameraX, double cameraY, double cameraZ, double scale, float[] out) {
            double tile2 = SECONDARY_TILE_BLOCKS * clampScale(scale);
            double rotX = ROTATION_00 * cameraX + ROTATION_01 * cameraY + ROTATION_02 * cameraZ;
            double rotY = ROTATION_10 * cameraX + ROTATION_11 * cameraY + ROTATION_12 * cameraZ;
            double rotZ = ROTATION_20 * cameraX + ROTATION_21 * cameraY + ROTATION_22 * cameraZ;
            out[0] = (float) wrapUnit(rotX / tile2 - secondaryUvX);
            out[1] = (float) wrapUnit(rotY / tile2 - secondaryUvY);
            out[2] = (float) wrapUnit(rotZ / tile2 - secondaryUvZ);
        }
    }
}
