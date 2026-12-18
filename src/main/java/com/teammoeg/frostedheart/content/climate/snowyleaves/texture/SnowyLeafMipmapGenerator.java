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

import java.util.Arrays;
import net.minecraft.util.FastColor;

/**
 * Pure-Java coverage-preserving mipmap generator for synthesized snow overlay sprites.
 * Averages snowy texels in linear RGB and ranks mip texels by snow coverage to preserve distant cutout density.
 */
public final class SnowyLeafMipmapGenerator {
    private static final float SINGLE_TEXEL_COVERAGE_THRESHOLD = 0.35F;
    private static final double GAMMA = 2.2;
    private static final double INVERSE_GAMMA = 1.0 / GAMMA;

    private static final double[] SRGB_TO_LINEAR = buildSrgbToLinearTable();

    private SnowyLeafMipmapGenerator() {
    }

    /**
     * Computes the mip dimension for a base width or height at the requested mip level.
     */
    public static int mipDimension(int baseDimension, int mipLevel) {
        if (baseDimension <= 0) {
            return 0;
        }
        int clampedMip = Math.max(0, mipLevel);
        if (clampedMip >= 31) {
            return 1;
        }
        return Math.max(1, baseDimension >> clampedMip);
    }

    /**
     * Generates a full mip chain from level 0 through {@code maxMipLevel} inclusive.
     */
    public static int[][] generateMipChain(int[] basePixels, int width, int height, int maxMipLevel) {
        int clampedMaxMip = Math.max(0, maxMipLevel);
        int[][] mipChain = new int[clampedMaxMip + 1][];
        if (width <= 0 || height <= 0) {
            for (int level = 0; level <= clampedMaxMip; level++) {
                mipChain[level] = new int[0];
            }
            return mipChain;
        }

        int basePixelCount = width * height;
        int[] levelZero = new int[basePixelCount];
        int copyCount = Math.min(basePixelCount, basePixels.length);
        System.arraycopy(basePixels, 0, levelZero, 0, copyCount);
        if (copyCount < basePixelCount) {
            Arrays.fill(levelZero, copyCount, basePixelCount, SnowyLeafTextureGenerator.TRANSPARENT_SNOW_PIXEL);
        }
        mipChain[0] = levelZero;

        float targetCoverage = computeOpaqueFraction(levelZero);
        for (int mipLevel = 1; mipLevel <= clampedMaxMip; mipLevel++) {
            mipChain[mipLevel] = generateMipLevel(levelZero, width, height, mipLevel, targetCoverage);
        }
        return mipChain;
    }

    private static int[] generateMipLevel(
            int[] basePixels,
            int width,
            int height,
            int mipLevel,
            float targetCoverage
    ) {
        int mipWidth = mipDimension(width, mipLevel);
        int mipHeight = mipDimension(height, mipLevel);
        int mipTexelCount = mipWidth * mipHeight;

        float[] coverages = new float[mipTexelCount];
        long[] spatialTieBreakers = new long[mipTexelCount];
        int[] snowRgbOnly = new int[mipTexelCount];
        int[] nonZeroIndices = new int[mipTexelCount];
        int nonZeroCount = 0;

        for (int mipY = 0; mipY < mipHeight; mipY++) {
            int startY = (mipY * height) / mipHeight;
            int endY = Math.max(startY + 1, ((mipY + 1) * height) / mipHeight);
            int mipRowOffset = mipY * mipWidth;

            for (int mipX = 0; mipX < mipWidth; mipX++) {
                int startX = (mipX * width) / mipWidth;
                int endX = Math.max(startX + 1, ((mipX + 1) * width) / mipWidth);

                int totalSamples = 0;
                int snowySamples = 0;
                double linearRedSum = 0.0;
                double linearGreenSum = 0.0;
                double linearBlueSum = 0.0;

                for (int sourceY = startY; sourceY < endY; sourceY++) {
                    int sourceRowOffset = sourceY * width;
                    for (int sourceX = startX; sourceX < endX; sourceX++) {
                        int pixel = basePixels[sourceRowOffset + sourceX];
                        totalSamples++;
                        if (FastColor.ABGR32.alpha(pixel) >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                            snowySamples++;
                            linearRedSum += SRGB_TO_LINEAR[FastColor.ABGR32.red(pixel)];
                            linearGreenSum += SRGB_TO_LINEAR[FastColor.ABGR32.green(pixel)];
                            linearBlueSum += SRGB_TO_LINEAR[FastColor.ABGR32.blue(pixel)];
                        }
                    }
                }

                int mipIndex = mipRowOffset + mipX;
                float coverage = totalSamples > 0 ? (snowySamples / (float) totalSamples) : 0.0F;
                coverages[mipIndex] = coverage;
                spatialTieBreakers[mipIndex] = spatialHash(mipX, mipY, mipLevel);

                if (snowySamples > 0) {
                    int averageRed = linearToSrgbByte(linearRedSum / snowySamples);
                    int averageGreen = linearToSrgbByte(linearGreenSum / snowySamples);
                    int averageBlue = linearToSrgbByte(linearBlueSum / snowySamples);
                    snowRgbOnly[mipIndex] = SnowyLeafTextureGenerator.packAbgr(0, averageRed, averageGreen, averageBlue);
                    nonZeroIndices[nonZeroCount++] = mipIndex;
                } else {
                    snowRgbOnly[mipIndex] = SnowyLeafTextureGenerator.TRANSPARENT_SNOW_PIXEL;
                }
            }
        }

        int[] output = new int[mipTexelCount];
        System.arraycopy(snowRgbOnly, 0, output, 0, mipTexelCount);

        if (targetCoverage <= 0.0F || nonZeroCount == 0) {
            return output;
        }

        if (mipTexelCount == 1) {
            int alpha = targetCoverage >= SINGLE_TEXEL_COVERAGE_THRESHOLD ? 255 : 0;
            output[0] = (alpha << 24) | (snowRgbOnly[0] & 0x00FFFFFF);
            return output;
        }

        int targetOpaqueCount = Math.round(targetCoverage * mipTexelCount);
        if (targetOpaqueCount <= 0) {
            targetOpaqueCount = 1;
        }
        if (targetOpaqueCount > nonZeroCount) {
            targetOpaqueCount = nonZeroCount;
        }

        int[] mergeScratch = new int[nonZeroCount];
        sortMipTexelsDescending(nonZeroIndices, mergeScratch, coverages, spatialTieBreakers, 0, nonZeroCount);

        for (int rank = 0; rank < targetOpaqueCount; rank++) {
            int mipIndex = nonZeroIndices[rank];
            output[mipIndex] = 0xFF000000 | (snowRgbOnly[mipIndex] & 0x00FFFFFF);
        }

        return output;
    }

    private static void sortMipTexelsDescending(
            int[] indices,
            int[] scratch,
            float[] coverages,
            long[] spatialTieBreakers,
            int startInclusive,
            int endExclusive
    ) {
        int length = endExclusive - startInclusive;
        if (length <= 1) {
            return;
        }
        int midpoint = startInclusive + (length / 2);
        sortMipTexelsDescending(indices, scratch, coverages, spatialTieBreakers, startInclusive, midpoint);
        sortMipTexelsDescending(indices, scratch, coverages, spatialTieBreakers, midpoint, endExclusive);

        int leftCursor = startInclusive;
        int rightCursor = midpoint;
        int outCursor = startInclusive;
        while (leftCursor < midpoint && rightCursor < endExclusive) {
            int leftIndex = indices[leftCursor];
            int rightIndex = indices[rightCursor];
            if (compareMipTexels(coverages, spatialTieBreakers, leftIndex, rightIndex) <= 0) {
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

    private static int compareMipTexels(
            float[] coverages,
            long[] spatialTieBreakers,
            int firstIndex,
            int secondIndex
    ) {
        int coverageOrder = Float.compare(coverages[secondIndex], coverages[firstIndex]);
        if (coverageOrder != 0) {
            return coverageOrder;
        }
        int tieBreakerOrder = Long.compareUnsigned(spatialTieBreakers[secondIndex], spatialTieBreakers[firstIndex]);
        if (tieBreakerOrder != 0) {
            return tieBreakerOrder;
        }
        return Integer.compare(firstIndex, secondIndex);
    }

    private static long spatialHash(int x, int y, int mipLevel) {
        long mixed = (x * 0x9E3779B97F4A7C15L)
                ^ (y * 0xBF58476D1CE4E5B9L)
                ^ (mipLevel * 0x94D049BB133111EBL);
        mixed ^= (mixed >>> 30);
        mixed *= 0xBF58476D1CE4E5B9L;
        mixed ^= (mixed >>> 27);
        mixed *= 0x94D049BB133111EBL;
        mixed ^= (mixed >>> 31);
        return mixed;
    }

    private static float computeOpaqueFraction(int[] pixels) {
        if (pixels.length == 0) {
            return 0.0F;
        }
        int snowyCount = 0;
        for (int pixel : pixels) {
            if (FastColor.ABGR32.alpha(pixel) >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                snowyCount++;
            }
        }
        return snowyCount / (float) pixels.length;
    }

    private static double[] buildSrgbToLinearTable() {
        double[] table = new double[256];
        for (int channel = 0; channel < 256; channel++) {
            table[channel] = Math.pow(channel / 255.0, GAMMA);
        }
        return table;
    }

    private static int linearToSrgbByte(double linearValue) {
        double clamped = Math.max(0.0, Math.min(1.0, linearValue));
        int encoded = (int) Math.round(Math.pow(clamped, INVERSE_GAMMA) * 255.0);
        if (encoded < 0) {
            return 0;
        }
        if (encoded > 255) {
            return 255;
        }
        return encoded;
    }
}
