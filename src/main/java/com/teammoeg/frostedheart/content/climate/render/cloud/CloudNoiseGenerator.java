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

import java.util.Random;

/**
 * Pure-Java procedural generator for the tileable 3D cloud morphology volume and 2D mesoscale weather map.
 * Safe to run on background threads and on dedicated servers/GameTests with no OpenGL or Minecraft client imports.
 */
public final class CloudNoiseGenerator {
    public static final int VOLUME_SIZE = 64;
    public static final int VOLUME_MASK = VOLUME_SIZE - 1;
    public static final int VOLUME_CHANNELS = 2;
    public static final int SHAPE_CHANNEL = 0;
    public static final int EROSION_CHANNEL = 1;
    public static final int VOLUME_TEXEL_COUNT = VOLUME_SIZE * VOLUME_SIZE * VOLUME_SIZE;
    public static final int VOLUME_BYTE_COUNT = VOLUME_TEXEL_COUNT * VOLUME_CHANNELS;

    public static final int WEATHER_SIZE = 256;
    public static final int WEATHER_MASK = WEATHER_SIZE - 1;
    public static final int WEATHER_CHANNELS = 2;
    public static final int COVERAGE_CHANNEL = 0;
    public static final int TYPE_CHANNEL = 1;
    public static final int WEATHER_TEXEL_COUNT = WEATHER_SIZE * WEATHER_SIZE;
    public static final int WEATHER_BYTE_COUNT = WEATHER_TEXEL_COUNT * WEATHER_CHANNELS;

    public static final long DEFAULT_SEED = 0x434C4F5544533032L;

    private static final int PERMUTATION_SIZE = 256;
    private static final int PERMUTATION_MASK = PERMUTATION_SIZE - 1;

    private CloudNoiseGenerator() {
    }

    /**
     * Immutable pair of generated RG8 byte arrays ready for GPU upload.
     */
    public record NoiseData(byte[] shapeVolume, byte[] weatherMap) {
    }

    /**
     * Builds both the 64^3 RG8 shape/erosion volume and the 256^2 RG8 weather map using the default deterministic seed.
     */
    public static NoiseData buildDefault() {
        return build(DEFAULT_SEED);
    }

    /**
     * Builds both the 64^3 RG8 shape/erosion volume and the 256^2 RG8 weather map for the given seed.
     */
    public static NoiseData build(long seed) {
        byte[] volume = new byte[VOLUME_BYTE_COUNT];
        byte[] weather = new byte[WEATHER_BYTE_COUNT];
        buildShapeVolume(seed, volume);
        buildWeatherMap(seed ^ 0x9E3779B97F4A7C15L, weather);
        return new NoiseData(volume, weather);
    }

    /**
     * Fills a 64^3 RG8 tileable 3D volume: channel 0 holds Perlin-Worley base shape and channel 1 holds 3-octave
     * inverted Worley erosion detail.
     */
    public static void buildShapeVolume(long seed, byte[] texels) {
        if (texels.length != VOLUME_BYTE_COUNT) {
            throw new IllegalArgumentException("Shape volume needs " + VOLUME_BYTE_COUNT + " bytes, got "
                    + texels.length);
        }
        Random random = new Random(seed);
        int[] perlinPerm = buildPermutation(random);
        float[] shapeWorley4 = buildWorleyJitters3D(random, 4);
        float[] shapeWorley8 = buildWorleyJitters3D(random, 8);
        float[] shapeWorley16 = buildWorleyJitters3D(random, 16);
        float[] erosionWorley4 = buildWorleyJitters3D(random, 4);
        float[] erosionWorley8 = buildWorleyJitters3D(random, 8);
        float[] erosionWorley16 = buildWorleyJitters3D(random, 16);

        float[] shapeValues = new float[VOLUME_TEXEL_COUNT];
        float[] erosionValues = new float[VOLUME_TEXEL_COUNT];
        float invSize = 1.0F / VOLUME_SIZE;

        int index = 0;
        for (int z = 0; z < VOLUME_SIZE; z++) {
            float pz = (z + 0.5F) * invSize;
            for (int y = 0; y < VOLUME_SIZE; y++) {
                float py = (y + 0.5F) * invSize;
                for (int x = 0; x < VOLUME_SIZE; x++) {
                    float px = (x + 0.5F) * invSize;

                    float perlin = perlinFbm3D(perlinPerm, px, py, pz);
                    float worleyBase = worleyFbm3D(shapeWorley4, shapeWorley8, shapeWorley16, px, py, pz);
                    // Schneider Perlin-Worley dilation: Worley billows sculpted by low-frequency Perlin.
                    float perlinWorley = remap(perlin, -(1.0F - worleyBase), 1.0F, 0.0F, 1.0F);
                    shapeValues[index] = perlinWorley;

                    erosionValues[index] = worleyFbm3D(erosionWorley4, erosionWorley8, erosionWorley16, px, py, pz);
                    index++;
                }
            }
        }

        normalizeIntoChannel(shapeValues, texels, VOLUME_CHANNELS, SHAPE_CHANNEL);
        normalizeIntoChannel(erosionValues, texels, VOLUME_CHANNELS, EROSION_CHANNEL);
    }

    /**
     * Fills a 256^2 RG8 tileable 2D weather map: channel 0 holds mesoscale cloud footprints and channel 1 holds local
     * cloud-type variation.
     */
    public static void buildWeatherMap(long seed, byte[] texels) {
        if (texels.length != WEATHER_BYTE_COUNT) {
            throw new IllegalArgumentException("Weather map needs " + WEATHER_BYTE_COUNT + " bytes, got "
                    + texels.length);
        }
        Random random = new Random(seed);
        int[] coveragePerm = buildPermutation(random);
        int[] typePerm = buildPermutation(random);
        float[] worley4 = buildWorleyJitters2D(random, 4);
        float[] worley8 = buildWorleyJitters2D(random, 8);

        float[] coverageValues = new float[WEATHER_TEXEL_COUNT];
        float[] typeValues = new float[WEATHER_TEXEL_COUNT];
        float invSize = 1.0F / WEATHER_SIZE;

        int index = 0;
        for (int y = 0; y < WEATHER_SIZE; y++) {
            float py = (y + 0.5F) * invSize;
            for (int x = 0; x < WEATHER_SIZE; x++) {
                float px = (x + 0.5F) * invSize;

                float perlinCoverage = perlinFbm2D(coveragePerm, px, py, 4);
                float worleyCoverage = 0.65F * (1.0F - worley2D(worley4, 4, px * 4.0F, py * 4.0F))
                        + 0.35F * (1.0F - worley2D(worley8, 8, px * 8.0F, py * 8.0F));
                coverageValues[index] = 0.62F * perlinCoverage + 0.38F * worleyCoverage;

                typeValues[index] = perlinFbm2D(typePerm, px, py, 3);
                index++;
            }
        }

        normalizeIntoChannel(coverageValues, texels, WEATHER_CHANNELS, COVERAGE_CHANNEL);
        normalizeIntoChannel(typeValues, texels, WEATHER_CHANNELS, TYPE_CHANNEL);
    }

    /**
     * Samples one channel of the 64^3 volume with periodic trilinear filtering.
     */
    public static double sampleVolume(byte[] texels, int channel, double u, double v, double w) {
        double x = u * VOLUME_SIZE - 0.5;
        double y = v * VOLUME_SIZE - 0.5;
        double z = w * VOLUME_SIZE - 0.5;
        int lowX = (int) Math.floor(x);
        int lowY = (int) Math.floor(y);
        int lowZ = (int) Math.floor(z);
        double fx = x - lowX;
        double fy = y - lowY;
        double fz = z - lowZ;
        int highX = (lowX + 1) & VOLUME_MASK;
        int highY = (lowY + 1) & VOLUME_MASK;
        int highZ = (lowZ + 1) & VOLUME_MASK;
        lowX &= VOLUME_MASK;
        lowY &= VOLUME_MASK;
        lowZ &= VOLUME_MASK;

        double v000 = volumeTexel(texels, channel, lowX, lowY, lowZ);
        double v100 = volumeTexel(texels, channel, highX, lowY, lowZ);
        double v010 = volumeTexel(texels, channel, lowX, highY, lowZ);
        double v110 = volumeTexel(texels, channel, highX, highY, lowZ);
        double v001 = volumeTexel(texels, channel, lowX, lowY, highZ);
        double v101 = volumeTexel(texels, channel, highX, lowY, highZ);
        double v011 = volumeTexel(texels, channel, lowX, highY, highZ);
        double v111 = volumeTexel(texels, channel, highX, highY, highZ);

        double c00 = lerp(fx, v000, v100);
        double c10 = lerp(fx, v010, v110);
        double c01 = lerp(fx, v001, v101);
        double c11 = lerp(fx, v011, v111);
        return lerp(fz, lerp(fy, c00, c10), lerp(fy, c01, c11));
    }

    /**
     * Samples one channel of the 256^2 weather map with periodic bilinear filtering.
     */
    public static double sampleWeatherMap(byte[] texels, int channel, double u, double v) {
        double x = u * WEATHER_SIZE - 0.5;
        double y = v * WEATHER_SIZE - 0.5;
        int lowX = (int) Math.floor(x);
        int lowY = (int) Math.floor(y);
        double fx = x - lowX;
        double fy = y - lowY;
        int highX = (lowX + 1) & WEATHER_MASK;
        int highY = (lowY + 1) & WEATHER_MASK;
        lowX &= WEATHER_MASK;
        lowY &= WEATHER_MASK;

        double v00 = weatherTexel(texels, channel, lowX, lowY);
        double v10 = weatherTexel(texels, channel, highX, lowY);
        double v01 = weatherTexel(texels, channel, lowX, highY);
        double v11 = weatherTexel(texels, channel, highX, highY);
        return lerp(fy, lerp(fx, v00, v10), lerp(fx, v01, v11));
    }

    private static double volumeTexel(byte[] texels, int channel, int x, int y, int z) {
        int offset = VOLUME_CHANNELS * (x + y * VOLUME_SIZE + z * VOLUME_SIZE * VOLUME_SIZE) + channel;
        return (texels[offset] & 0xFF) / 255.0;
    }

    private static double weatherTexel(byte[] texels, int channel, int x, int y) {
        int offset = WEATHER_CHANNELS * (x + y * WEATHER_SIZE) + channel;
        return (texels[offset] & 0xFF) / 255.0;
    }

    private static void normalizeIntoChannel(float[] values, byte[] texels, int channels, int channel) {
        float minValue = Float.POSITIVE_INFINITY;
        float maxValue = Float.NEGATIVE_INFINITY;
        for (int index = 0; index < values.length; index++) {
            float value = values[index];
            if (value < minValue) {
                minValue = value;
            }
            if (value > maxValue) {
                maxValue = value;
            }
        }
        float span = maxValue - minValue;
        float invSpan = span > 1.0e-6F ? 1.0F / span : 0.0F;
        for (int index = 0; index < values.length; index++) {
            float normalized = span > 1.0e-6F ? (values[index] - minValue) * invSpan : 0.5F;
            int quantized = Math.round(clamp(normalized, 0.0F, 1.0F) * 255.0F);
            texels[channels * index + channel] = (byte) quantized;
        }
    }

    private static int[] buildPermutation(Random random) {
        int[] permutation = new int[PERMUTATION_SIZE];
        for (int index = 0; index < PERMUTATION_SIZE; index++) {
            permutation[index] = index;
        }
        for (int index = PERMUTATION_SIZE - 1; index > 0; index--) {
            int swapIndex = random.nextInt(index + 1);
            int kept = permutation[index];
            permutation[index] = permutation[swapIndex];
            permutation[swapIndex] = kept;
        }
        return permutation;
    }

    private static float[] buildWorleyJitters3D(Random random, int cells) {
        float[] jitters = new float[3 * cells * cells * cells];
        for (int index = 0; index < jitters.length; index++) {
            jitters[index] = random.nextFloat();
        }
        return jitters;
    }

    private static float[] buildWorleyJitters2D(Random random, int cells) {
        float[] jitters = new float[2 * cells * cells];
        for (int index = 0; index < jitters.length; index++) {
            jitters[index] = random.nextFloat();
        }
        return jitters;
    }

    private static float worleyFbm3D(float[] jitters4, float[] jitters8, float[] jitters16,
            float px, float py, float pz) {
        float octave0 = 1.0F - worley3D(jitters4, 4, px * 4.0F, py * 4.0F, pz * 4.0F);
        float octave1 = 1.0F - worley3D(jitters8, 8, px * 8.0F, py * 8.0F, pz * 8.0F);
        float octave2 = 1.0F - worley3D(jitters16, 16, px * 16.0F, py * 16.0F, pz * 16.0F);
        return 0.625F * octave0 + 0.25F * octave1 + 0.125F * octave2;
    }

    private static float worley3D(float[] jitters, int cells, float x, float y, float z) {
        int cellX = fastFloor(x);
        int cellY = fastFloor(y);
        int cellZ = fastFloor(z);
        int mask = cells - 1;
        float minDistanceSquared = Float.POSITIVE_INFINITY;
        for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
            int featureZ = cellZ + offsetZ;
            int wrappedZ = (featureZ & mask) * cells;
            for (int offsetY = -1; offsetY <= 1; offsetY++) {
                int featureY = cellY + offsetY;
                int wrappedYZ = (wrappedZ + (featureY & mask)) * cells;
                for (int offsetX = -1; offsetX <= 1; offsetX++) {
                    int featureX = cellX + offsetX;
                    int jitterIndex = 3 * (wrappedYZ + (featureX & mask));
                    float dx = featureX + jitters[jitterIndex] - x;
                    float dy = featureY + jitters[jitterIndex + 1] - y;
                    float dz = featureZ + jitters[jitterIndex + 2] - z;
                    float distanceSquared = dx * dx + dy * dy + dz * dz;
                    if (distanceSquared < minDistanceSquared) {
                        minDistanceSquared = distanceSquared;
                    }
                }
            }
        }
        return Math.min(1.0F, (float) Math.sqrt(minDistanceSquared));
    }

    private static float worley2D(float[] jitters, int cells, float x, float y) {
        int cellX = fastFloor(x);
        int cellY = fastFloor(y);
        int mask = cells - 1;
        float minDistanceSquared = Float.POSITIVE_INFINITY;
        for (int offsetY = -1; offsetY <= 1; offsetY++) {
            int featureY = cellY + offsetY;
            int wrappedY = (featureY & mask) * cells;
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                int featureX = cellX + offsetX;
                int jitterIndex = 2 * (wrappedY + (featureX & mask));
                float dx = featureX + jitters[jitterIndex] - x;
                float dy = featureY + jitters[jitterIndex + 1] - y;
                float distanceSquared = dx * dx + dy * dy;
                if (distanceSquared < minDistanceSquared) {
                    minDistanceSquared = distanceSquared;
                }
            }
        }
        return Math.min(1.0F, (float) Math.sqrt(minDistanceSquared));
    }

    private static float perlinFbm3D(int[] permutation, float px, float py, float pz) {
        float sum = 0.0F;
        float amplitude = 0.5F;
        float weightSum = 0.0F;
        int cells = 4;
        for (int octave = 0; octave < 4; octave++) {
            sum += amplitude * gradientNoise3D(permutation, cells, px * cells, py * cells, pz * cells);
            weightSum += amplitude;
            amplitude *= 0.5F;
            cells <<= 1;
        }
        return clamp(0.5F + 0.5F * (sum / weightSum), 0.0F, 1.0F);
    }

    private static float perlinFbm2D(int[] permutation, float px, float py, int octaves) {
        float sum = 0.0F;
        float amplitude = 0.5F;
        float weightSum = 0.0F;
        int cells = 2;
        for (int octave = 0; octave < octaves; octave++) {
            sum += amplitude * gradientNoise2D(permutation, cells, px * cells, py * cells);
            weightSum += amplitude;
            amplitude *= 0.5F;
            cells <<= 1;
        }
        return clamp(0.5F + 0.5F * (sum / weightSum), 0.0F, 1.0F);
    }

    private static float gradientNoise3D(int[] permutation, int cells, float x, float y, float z) {
        int cellX = fastFloor(x);
        int cellY = fastFloor(y);
        int cellZ = fastFloor(z);
        float fx = x - cellX;
        float fy = y - cellY;
        float fz = z - cellZ;
        int mask = cells - 1;
        int lowX = cellX & mask;
        int lowY = cellY & mask;
        int lowZ = cellZ & mask;
        int highX = (lowX + 1) & mask;
        int highY = (lowY + 1) & mask;
        int highZ = (lowZ + 1) & mask;

        float v000 = gradient3D(hash3D(permutation, lowX, lowY, lowZ), fx, fy, fz);
        float v100 = gradient3D(hash3D(permutation, highX, lowY, lowZ), fx - 1.0F, fy, fz);
        float v010 = gradient3D(hash3D(permutation, lowX, highY, lowZ), fx, fy - 1.0F, fz);
        float v110 = gradient3D(hash3D(permutation, highX, highY, lowZ), fx - 1.0F, fy - 1.0F, fz);
        float v001 = gradient3D(hash3D(permutation, lowX, lowY, highZ), fx, fy, fz - 1.0F);
        float v101 = gradient3D(hash3D(permutation, highX, lowY, highZ), fx - 1.0F, fy, fz - 1.0F);
        float v011 = gradient3D(hash3D(permutation, lowX, highY, highZ), fx, fy - 1.0F, fz - 1.0F);
        float v111 = gradient3D(hash3D(permutation, highX, highY, highZ), fx - 1.0F, fy - 1.0F, fz - 1.0F);

        float ux = fade(fx);
        float uy = fade(fy);
        float uz = fade(fz);
        float x00 = lerp(ux, v000, v100);
        float x10 = lerp(ux, v010, v110);
        float x01 = lerp(ux, v001, v101);
        float x11 = lerp(ux, v011, v111);
        return lerp(uz, lerp(uy, x00, x10), lerp(uy, x01, x11));
    }

    private static float gradientNoise2D(int[] permutation, int cells, float x, float y) {
        int cellX = fastFloor(x);
        int cellY = fastFloor(y);
        float fx = x - cellX;
        float fy = y - cellY;
        int mask = cells - 1;
        int lowX = cellX & mask;
        int lowY = cellY & mask;
        int highX = (lowX + 1) & mask;
        int highY = (lowY + 1) & mask;

        float v00 = gradient2D(hash2D(permutation, lowX, lowY), fx, fy);
        float v10 = gradient2D(hash2D(permutation, highX, lowY), fx - 1.0F, fy);
        float v01 = gradient2D(hash2D(permutation, lowX, highY), fx, fy - 1.0F);
        float v11 = gradient2D(hash2D(permutation, highX, highY), fx - 1.0F, fy - 1.0F);

        float ux = fade(fx);
        float uy = fade(fy);
        return lerp(uy, lerp(ux, v00, v10), lerp(ux, v01, v11));
    }

    private static int hash3D(int[] permutation, int x, int y, int z) {
        int hx = permutation[x & PERMUTATION_MASK];
        int hy = permutation[(hx + y) & PERMUTATION_MASK];
        return permutation[(hy + z) & PERMUTATION_MASK];
    }

    private static int hash2D(int[] permutation, int x, int y) {
        int hx = permutation[x & PERMUTATION_MASK];
        return permutation[(hx + y) & PERMUTATION_MASK];
    }

    private static float gradient3D(int hash, float x, float y, float z) {
        int corner = hash & 15;
        float first = corner < 8 ? x : y;
        float second = corner < 4 ? y : (corner == 12 || corner == 14 ? x : z);
        float firstTerm = (corner & 1) == 0 ? first : -first;
        float secondTerm = (corner & 2) == 0 ? second : -second;
        return firstTerm + secondTerm;
    }

    private static float gradient2D(int hash, float x, float y) {
        int direction = hash & 7;
        switch (direction) {
            case 0:
                return x + y;
            case 1:
                return -x + y;
            case 2:
                return x - y;
            case 3:
                return -x - y;
            case 4:
                return x;
            case 5:
                return -x;
            case 6:
                return y;
            default:
                return -y;
        }
    }

    private static float fade(float value) {
        return value * value * value * (value * (value * 6.0F - 15.0F) + 10.0F);
    }

    private static float remap(float value, float lowIn, float highIn, float lowOut, float highOut) {
        float span = highIn - lowIn;
        if (Math.abs(span) < 1.0e-6F) {
            return lowOut;
        }
        return lowOut + ((value - lowIn) / span) * (highOut - lowOut);
    }

    private static float lerp(float t, float a, float b) {
        return a + t * (b - a);
    }

    private static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }

    private static float clamp(float value, float minimum, float maximum) {
        if (value < minimum) {
            return minimum;
        }
        if (value > maximum) {
            return maximum;
        }
        return value;
    }

    private static int fastFloor(float value) {
        int truncated = (int) value;
        return value < truncated ? truncated - 1 : truncated;
    }
}
