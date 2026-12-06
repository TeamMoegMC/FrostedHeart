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

package com.teammoeg.frostedheart.content.climate.snowyleaves.texture;

import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeaves;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;

/**
 * Pure-Java procedural synthesizer for snowy leaf overlay sprites and Fast-mode opaque base sprites.
 * Operates on row-major ABGR32 pixel arrays matching NativeImage memory layout without client dependencies.
 */
public final class SnowyLeafTextureGenerator {
    public static final int OPAQUE_ALPHA_THRESHOLD = 128;

    public static final int CREST_RED = 246;
    public static final int CREST_GREEN = 250;
    public static final int CREST_BLUE = 255;

    public static final int MID_RED = 232;
    public static final int MID_GREEN = 240;
    public static final int MID_BLUE = 248;

    public static final int SHADED_RED = 212;
    public static final int SHADED_GREEN = 225;
    public static final int SHADED_BLUE = 238;

    public static final int TRANSPARENT_SNOW_PIXEL = packAbgr(0, MID_RED, MID_GREEN, MID_BLUE);

    private static final double NOISE_WEIGHT = 0.50;
    private static final double DENSITY_WEIGHT = 0.25;
    private static final double LUMINANCE_WEIGHT = 0.15;
    private static final double SIDE_VERTICAL_GRADIENT_SLOPE = 0.30;

    private static final double VALUE_NOISE_WEIGHT = 0.65;
    private static final double TEXEL_HASH_WEIGHT = 0.35;
    private static final double BASE_OCTAVE_WEIGHT = 0.65;
    private static final double COARSE_OCTAVE_WEIGHT = 0.35;

    private static final double SHADE_RANK_WEIGHT = 0.55;
    private static final double SHADE_LUMINANCE_WEIGHT = 0.35;
    private static final double SHADE_BASE_OFFSET = 0.10;
    private static final double SIDE_SHADE_VERTICAL_SHIFT = 0.12;

    private static final long FNV1A_64_OFFSET_BASIS = 0xcbf29ce484222325L;
    private static final long FNV1A_64_PRIME = 0x100000001b3L;

    private SnowyLeafTextureGenerator() {
    }

    /**
     * Packs alpha, red, green, and blue channel bytes into an ABGR32 pixel integer.
     */
    public static int packAbgr(int alpha, int red, int green, int blue) {
        return FastColor.ABGR32.color(alpha & 0xFF, blue & 0xFF, green & 0xFF, red & 0xFF);
    }

    /**
     * Generates a Fast-mode opaque base sprite by copying source RGB verbatim and forcing alpha to 255.
     */
    public static int[] generateOpaqueBase(int[] sourcePixels, int width, int height) {
        if (width <= 0 || height <= 0) {
            return new int[0];
        }
        int pixelCount = width * height;
        int[] opaquePixels = new int[pixelCount];
        int copyCount = Math.min(pixelCount, sourcePixels.length);
        for (int index = 0; index < copyCount; index++) {
            opaquePixels[index] = sourcePixels[index] | 0xFF000000;
        }
        for (int index = copyCount; index < pixelCount; index++) {
            opaquePixels[index] = 0xFF000000;
        }
        return opaquePixels;
    }

    /**
     * Synthesizes all snow overlay tiers (1..MAX_TIER) for one orientation in a single ranking pass.
     */
    public static int[][] generateSnowOverlays(
            int[] sourcePixels,
            int width,
            int height,
            ResourceLocation sourceSpriteId,
            SnowyLeafOrientation orientation
    ) {
        return generateSnowOverlays(sourcePixels, width, height, sourceSpriteId.toString(), orientation);
    }

    /**
     * Synthesizes all snow overlay tiers (1..MAX_TIER) for one orientation using an explicit string seed.
     */
    public static int[][] generateSnowOverlays(
            int[] sourcePixels,
            int width,
            int height,
            String sourceSpriteId,
            SnowyLeafOrientation orientation
    ) {
        int[][] overlays = new int[SnowyLeaves.MAX_TIER][];
        if (width <= 0 || height <= 0) {
            for (int tierIndex = 0; tierIndex < SnowyLeaves.MAX_TIER; tierIndex++) {
                overlays[tierIndex] = new int[0];
            }
            return overlays;
        }

        int pixelCount = width * height;
        if (sourcePixels.length < pixelCount) {
            for (int tierIndex = 0; tierIndex < SnowyLeaves.MAX_TIER; tierIndex++) {
                overlays[tierIndex] = createEmptyOverlay(pixelCount);
            }
            return overlays;
        }

        RankedLeafMask rankedMask = rankOpaquePixels(sourcePixels, width, height, sourceSpriteId, orientation);
        for (int tier = 1; tier <= SnowyLeaves.MAX_TIER; tier++) {
            overlays[tier - 1] = materializeOverlay(rankedMask, width, height, orientation, tier);
        }
        return overlays;
    }

    /**
     * Synthesizes a snow overlay sprite for a leaf texture at the given tier and face orientation.
     */
    public static int[] generateSnowOverlay(
            int[] sourcePixels,
            int width,
            int height,
            ResourceLocation sourceSpriteId,
            SnowyLeafOrientation orientation,
            int tier
    ) {
        return generateSnowOverlay(
                sourcePixels,
                width,
                height,
                sourceSpriteId.toString(),
                orientation,
                tier
        );
    }

    /**
     * Synthesizes a snow overlay sprite for a leaf texture using an explicit string seed identifier.
     */
    public static int[] generateSnowOverlay(
            int[] sourcePixels,
            int width,
            int height,
            String sourceSpriteId,
            SnowyLeafOrientation orientation,
            int tier
    ) {
        if (width <= 0 || height <= 0) {
            return new int[0];
        }
        int pixelCount = width * height;
        if (tier <= 0 || sourcePixels.length < pixelCount) {
            return createEmptyOverlay(pixelCount);
        }

        RankedLeafMask rankedMask = rankOpaquePixels(sourcePixels, width, height, sourceSpriteId, orientation);
        return materializeOverlay(rankedMask, width, height, orientation, tier);
    }

    private static RankedLeafMask rankOpaquePixels(
            int[] sourcePixels,
            int width,
            int height,
            String sourceSpriteId,
            SnowyLeafOrientation orientation
    ) {
        int pixelCount = width * height;
        boolean[] opaqueMask = new boolean[pixelCount];
        int opaqueCount = 0;
        for (int index = 0; index < pixelCount; index++) {
            if (FastColor.ABGR32.alpha(sourcePixels[index]) >= OPAQUE_ALPHA_THRESHOLD) {
                opaqueMask[index] = true;
                opaqueCount++;
            }
        }
        if (opaqueCount == 0) {
            return new RankedLeafMask(new int[0], new double[0]);
        }

        double[] scores = new double[pixelCount];
        double[] luminances = new double[pixelCount];
        int[] opaqueIndices = new int[opaqueCount];

        long seed = fnv1a64(sourceSpriteId + ":" + orientation.serializedName());
        int baseCellSize = Math.max(1, width / 8);
        int baseGridWidth = Math.max(1, width / baseCellSize);
        int baseGridHeight = Math.max(1, height / baseCellSize);
        int coarseCellSize = baseCellSize * 2;
        int coarseGridWidth = Math.max(1, width / coarseCellSize);
        int coarseGridHeight = Math.max(1, height / coarseCellSize);

        int cursor = 0;
        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                int index = rowOffset + x;
                if (!opaqueMask[index]) {
                    continue;
                }

                double density = computeNeighborhoodDensity(opaqueMask, width, height, x, y);
                double baseOctave = sampleWrappedValueNoise(
                        seed,
                        1L,
                        x,
                        y,
                        width,
                        height,
                        baseGridWidth,
                        baseGridHeight
                );
                double coarseOctave = sampleWrappedValueNoise(
                        seed,
                        2L,
                        x,
                        y,
                        width,
                        height,
                        coarseGridWidth,
                        coarseGridHeight
                );
                double valueNoise = (BASE_OCTAVE_WEIGHT * baseOctave) + (COARSE_OCTAVE_WEIGHT * coarseOctave);
                double texelHash = hashToUnitDouble(seed, x, y, 3L);
                double noise = (VALUE_NOISE_WEIGHT * valueNoise) + (TEXEL_HASH_WEIGHT * texelHash);

                int sourcePixel = sourcePixels[index];
                double luminance = ((0.299 * FastColor.ABGR32.red(sourcePixel))
                        + (0.587 * FastColor.ABGR32.green(sourcePixel))
                        + (0.114 * FastColor.ABGR32.blue(sourcePixel))) / 255.0;

                luminances[index] = luminance;
                scores[index] = (NOISE_WEIGHT * noise)
                        + (DENSITY_WEIGHT * density)
                        + (LUMINANCE_WEIGHT * luminance);
                opaqueIndices[cursor++] = index;
            }
        }

        int[] mergeScratch = new int[opaqueCount];
        sortIndicesDescending(opaqueIndices, mergeScratch, scores, 0, opaqueCount);

        if (orientation == SnowyLeafOrientation.SIDE) {
            // Rank-normalize the 2D score onto [0, 1] before adding the vertical slope so seams blend seamlessly.
            double divisor = Math.max(1, opaqueCount - 1);
            for (int rank = 0; rank < opaqueCount; rank++) {
                int pixelIndex = opaqueIndices[rank];
                double normalizedBase = opaqueCount <= 1 ? 1.0 : 1.0 - (rank / divisor);
                int y = pixelIndex / width;
                double normalizedV = (y + 0.5) / (double) height;
                scores[pixelIndex] = normalizedBase + (SIDE_VERTICAL_GRADIENT_SLOPE * (0.5 - normalizedV));
            }
            sortIndicesDescending(opaqueIndices, mergeScratch, scores, 0, opaqueCount);
        }

        return new RankedLeafMask(opaqueIndices, luminances);
    }

    private static int[] materializeOverlay(
            RankedLeafMask rankedMask,
            int width,
            int height,
            SnowyLeafOrientation orientation,
            int tier
    ) {
        int[] output = createEmptyOverlay(width * height);
        int opaqueCount = rankedMask.rankedIndices.length;
        if (opaqueCount == 0 || tier <= 0) {
            return output;
        }

        int targetSnowCount = (int) Math.round(opaqueCount * (double) orientation.targetCoverage(tier));
        if (targetSnowCount < 0) {
            targetSnowCount = 0;
        } else if (targetSnowCount > opaqueCount) {
            targetSnowCount = opaqueCount;
        }

        for (int rank = 0; rank < targetSnowCount; rank++) {
            int pixelIndex = rankedMask.rankedIndices[rank];
            int y = pixelIndex / width;
            double normalizedV = (y + 0.5) / (double) height;
            double rankStrength = targetSnowCount <= 1
                    ? 1.0
                    : 1.0 - (rank / (double) (targetSnowCount - 1));
            double sideTopShift = orientation == SnowyLeafOrientation.SIDE
                    ? SIDE_SHADE_VERTICAL_SHIFT * (1.0 - (2.0 * normalizedV))
                    : 0.0;
            double shade = clampUnit(
                    (SHADE_RANK_WEIGHT * rankStrength)
                            + (SHADE_LUMINANCE_WEIGHT * rankedMask.luminances[pixelIndex])
                            + SHADE_BASE_OFFSET
                            + sideTopShift
            );
            output[pixelIndex] = shadeSnowPixel(shade);
        }

        return output;
    }

    private static int[] createEmptyOverlay(int pixelCount) {
        int[] output = new int[pixelCount];
        Arrays.fill(output, TRANSPARENT_SNOW_PIXEL);
        return output;
    }

    private static void sortIndicesDescending(
            int[] indices,
            int[] scratch,
            double[] scores,
            int startInclusive,
            int endExclusive
    ) {
        int length = endExclusive - startInclusive;
        if (length <= 1) {
            return;
        }
        int midpoint = startInclusive + (length / 2);
        sortIndicesDescending(indices, scratch, scores, startInclusive, midpoint);
        sortIndicesDescending(indices, scratch, scores, midpoint, endExclusive);

        int leftCursor = startInclusive;
        int rightCursor = midpoint;
        int outCursor = startInclusive;
        while (leftCursor < midpoint && rightCursor < endExclusive) {
            int leftIndex = indices[leftCursor];
            int rightIndex = indices[rightCursor];
            if (compareScoreDescending(scores, leftIndex, rightIndex) <= 0) {
                scratch[outCursor++] = leftIndex;
                leftCursor++;
            } else {
                scratch[outCursor++] = rightIndex;
                rightCursor++;
            }
        }
        while (leftCursor < midpoint) {
            scratch[outCursor++] = indices[leftCursor++];
        }
        while (rightCursor < endExclusive) {
            scratch[outCursor++] = indices[rightCursor++];
        }
        System.arraycopy(scratch, startInclusive, indices, startInclusive, length);
    }

    private static int compareScoreDescending(double[] scores, int firstIndex, int secondIndex) {
        int scoreOrder = Double.compare(scores[secondIndex], scores[firstIndex]);
        if (scoreOrder != 0) {
            return scoreOrder;
        }
        return Integer.compare(firstIndex, secondIndex);
    }

    private static double computeNeighborhoodDensity(
            boolean[] opaqueMask,
            int width,
            int height,
            int centerX,
            int centerY
    ) {
        int opaqueNeighbors = 0;
        for (int offsetY = -1; offsetY <= 1; offsetY++) {
            int sampleY = clampIndex(centerY + offsetY, height);
            int rowOffset = sampleY * width;
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                int sampleX = clampIndex(centerX + offsetX, width);
                if (opaqueMask[rowOffset + sampleX]) {
                    opaqueNeighbors++;
                }
            }
        }
        return opaqueNeighbors / 9.0;
    }

    private static double sampleWrappedValueNoise(
            long seed,
            long octaveSalt,
            int x,
            int y,
            int width,
            int height,
            int gridWidth,
            int gridHeight
    ) {
        double gridX = ((x + 0.5) * gridWidth) / (double) width;
        double gridY = ((y + 0.5) * gridHeight) / (double) height;
        int cellX0 = Math.floorMod((int) Math.floor(gridX), gridWidth);
        int cellY0 = Math.floorMod((int) Math.floor(gridY), gridHeight);
        int cellX1 = (cellX0 + 1) % gridWidth;
        int cellY1 = (cellY0 + 1) % gridHeight;

        double fractionX = gridX - Math.floor(gridX);
        double fractionY = gridY - Math.floor(gridY);
        double smoothX = fractionX * fractionX * (3.0 - (2.0 * fractionX));
        double smoothY = fractionY * fractionY * (3.0 - (2.0 * fractionY));

        double topLeft = hashToUnitDouble(seed, cellX0, cellY0, octaveSalt);
        double topRight = hashToUnitDouble(seed, cellX1, cellY0, octaveSalt);
        double bottomLeft = hashToUnitDouble(seed, cellX0, cellY1, octaveSalt);
        double bottomRight = hashToUnitDouble(seed, cellX1, cellY1, octaveSalt);

        double topMix = lerp(topLeft, topRight, smoothX);
        double bottomMix = lerp(bottomLeft, bottomRight, smoothX);
        return lerp(topMix, bottomMix, smoothY);
    }

    private static int shadeSnowPixel(double shade) {
        int snowRed;
        int snowGreen;
        int snowBlue;
        if (shade <= 0.5) {
            double segment = shade * 2.0;
            snowRed = lerpChannel(SHADED_RED, MID_RED, segment);
            snowGreen = lerpChannel(SHADED_GREEN, MID_GREEN, segment);
            snowBlue = lerpChannel(SHADED_BLUE, MID_BLUE, segment);
        } else {
            double segment = (shade - 0.5) * 2.0;
            snowRed = lerpChannel(MID_RED, CREST_RED, segment);
            snowGreen = lerpChannel(MID_GREEN, CREST_GREEN, segment);
            snowBlue = lerpChannel(MID_BLUE, CREST_BLUE, segment);
        }
        return packAbgr(255, snowRed, snowGreen, snowBlue);
    }

    private static int lerpChannel(int start, int end, double factor) {
        int value = (int) Math.round(start + ((end - start) * factor));
        if (value < 0) {
            return 0;
        }
        if (value > 255) {
            return 255;
        }
        return value;
    }

    private static double lerp(double start, double end, double factor) {
        return start + ((end - start) * factor);
    }

    private static double clampUnit(double value) {
        if (value < 0.0) {
            return 0.0;
        }
        if (value > 1.0) {
            return 1.0;
        }
        return value;
    }

    private static int clampIndex(int coordinate, int limit) {
        if (coordinate < 0) {
            return 0;
        }
        if (coordinate >= limit) {
            return limit - 1;
        }
        return coordinate;
    }

    private static long fnv1a64(String input) {
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        long hash = FNV1A_64_OFFSET_BASIS;
        for (byte value : bytes) {
            hash ^= (value & 0xFFL);
            hash *= FNV1A_64_PRIME;
        }
        return hash;
    }

    private static double hashToUnitDouble(long seed, int x, int y, long salt) {
        long mixed = seed
                ^ (x * 0x9E3779B97F4A7C15L)
                ^ (y * 0xBF58476D1CE4E5B9L)
                ^ (salt * 0x94D049BB133111EBL);
        mixed = mix64(mixed);
        return (mixed >>> 11) * (1.0 / (double) (1L << 53));
    }

    private static long mix64(long value) {
        long result = value;
        result ^= (result >>> 30);
        result *= 0xBF58476D1CE4E5B9L;
        result ^= (result >>> 27);
        result *= 0x94D049BB133111EBL;
        result ^= (result >>> 31);
        return result;
    }

    private record RankedLeafMask(int[] rankedIndices, double[] luminances) {
    }
}
