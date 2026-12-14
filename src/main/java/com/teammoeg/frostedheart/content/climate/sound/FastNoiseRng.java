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

/**
 * Zero-allocation xoshiro128+ noise generator for audio-rate white noise and control-rate Gaussian noise.
 * Each instance is one independent stream, so decorrelated voices must each own their own instance.
 */
public final class FastNoiseRng {
    /** Standard deviation of {@link #nextBipolar()}, which is uniform on [-1, 1). */
    public static final float BIPOLAR_RMS = 0.57735026F;

    private static final float UNIT_FLOAT_SCALE = 0x1.0p-24F;
    private static final float BIPOLAR_FLOAT_SCALE = 0x1.0p-23F;

    private int state0;
    private int state1;
    private int state2;
    private int state3;
    private boolean hasSpareGaussian;
    private float spareGaussian;

    public FastNoiseRng(long seed) {
        setSeed(seed);
    }

    /**
     * Restarts the stream from a seed expanded with SplitMix64, so nearby seeds give unrelated streams.
     */
    public void setSeed(long seed) {
        long mixed = seed;
        mixed += 0x9E3779B97F4A7C15L;
        long first = splitMix64(mixed);
        mixed += 0x9E3779B97F4A7C15L;
        long second = splitMix64(mixed);
        state0 = (int) first;
        state1 = (int) (first >>> 32);
        state2 = (int) second;
        state3 = (int) (second >>> 32);
        if ((state0 | state1 | state2 | state3) == 0) {
            state0 = 0x6D2B79F5;
        }
        hasSpareGaussian = false;
        spareGaussian = 0.0F;
    }

    /**
     * Returns the next raw 32-bit output. The upper bits are the strongest.
     */
    public int nextInt() {
        int result = state0 + state3;
        int shifted = state1 << 9;
        state2 ^= state0;
        state3 ^= state1;
        state1 ^= state2;
        state0 ^= state3;
        state2 ^= shifted;
        state3 = Integer.rotateLeft(state3, 11);
        return result;
    }

    /**
     * Uniform value in [0, 1).
     */
    public float nextFloat() {
        return (nextInt() >>> 8) * UNIT_FLOAT_SCALE;
    }

    /**
     * Uniform value in [-1, 1) with standard deviation {@link #BIPOLAR_RMS}.
     */
    public float nextBipolar() {
        return (nextInt() >> 8) * BIPOLAR_FLOAT_SCALE;
    }

    /**
     * Unit-variance Gaussian value from the Marsaglia polar method, caching the second value of each pair.
     */
    public float nextGaussian() {
        if (hasSpareGaussian) {
            hasSpareGaussian = false;
            return spareGaussian;
        }
        float first;
        float second;
        float radiusSquared;
        do {
            first = nextBipolar();
            second = nextBipolar();
            radiusSquared = first * first + second * second;
        } while (radiusSquared >= 1.0F || radiusSquared == 0.0F);
        float scale = (float) Math.sqrt(-2.0 * Math.log(radiusSquared) / radiusSquared);
        spareGaussian = second * scale;
        hasSpareGaussian = true;
        return first * scale;
    }

    private static long splitMix64(long value) {
        long mixed = value;
        mixed = (mixed ^ (mixed >>> 30)) * 0xBF58476D1CE4E5B9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94D049BB133111EBL;
        return mixed ^ (mixed >>> 31);
    }
}
