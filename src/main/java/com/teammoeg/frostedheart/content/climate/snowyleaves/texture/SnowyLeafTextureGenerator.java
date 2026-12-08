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
 * Pure-Java procedural synthesizer for snowy leaf overlay sprites, hanging side drapes,
 * Fast-mode opaque bases, and cold winter foliage frosting.
 * Operates on row-major ABGR32 pixel arrays matching NativeImage memory layout without client dependencies.
 */
public final class SnowyLeafTextureGenerator {
    public static final int OPAQUE_ALPHA_THRESHOLD = 128;

    public static final int CREST_RED = 255;
    public static final int CREST_GREEN = 255;
    public static final int CREST_BLUE = 255;

    public static final int MID_RED = 218;
    public static final int MID_GREEN = 239;
    public static final int MID_BLUE = 242;

    public static final int SHADED_RED = 170;
    public static final int SHADED_GREEN = 205;
    public static final int SHADED_BLUE = 214;

    public static final int TRANSPARENT_SNOW_PIXEL = packAbgr(0, MID_RED, MID_GREEN, MID_BLUE);

    private static final double EXPOSURE_WEIGHT = 0.36;
    private static final double OPEN_WEIGHT = 0.08;
    private static final double SUPPORT_WEIGHT = 0.12;
    private static final double RELIEF_WEIGHT = 0.18;
    private static final double NOISE_WEIGHT = 0.18;
    private static final double HASH_WEIGHT = 0.08;
    private static final double STACK_BONUS = 0.22;
    private static final double NEIGHBOR_BONUS = 0.08;
    private static final double RUN_PENALTY = 0.38;
    private static final int MAX_RUN = 5;
    private static final int MAX_CLUMP = 6;
    private static final double CLUMP_PENALTY = 0.30;
    private static final int NOISE_CELLS = 4;
    private static final int PINHOLE_BRIDGE_MIN_TIER = 2;
    private static final int PINHOLE_BRIDGE_MIN_NEIGHBORS = 3;
    private static final int PAD_PROFILE_MAX_SCAN = 5;
    private static final double SPARKLE_CHANCE = 0.16;
    private static final double[] TIER_TONE_OFFSET = { -0.08, -0.03, 0.0 };

    private static final int[] DRAPE_MINIMUM_DEPTH = { 1, 2, 3 };
    private static final int[] DRAPE_MAXIMUM_DEPTH = { 2, 4, 6 };
    private static final int DRAPE_CLEAR_ROWS = 1;

    private static final double[] FROST_DESATURATE = { 0.25, 0.48, 0.65 };
    private static final double[] FROST_WHITEN = { 0.03, 0.07, 0.12 };
    private static final int FROST_TARGET_RED = 175;
    private static final int FROST_TARGET_GREEN = 200;
    private static final int FROST_TARGET_BLUE = 218;
    private static final double PRE_COLORED_GRAY_SCALE = 0.60;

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
     * Applies progressive cold winter foliage frost to a biome tint color while preserving untinted sentinel -1.
     */
    public static int frostTintRgb(int rgb, int tier) {
        if (tier <= 0 || rgb == -1) {
            return rgb;
        }
        int tierIndex = Math.min(SnowyLeaves.MAX_TIER - 1, tier - 1);
        double desaturate = FROST_DESATURATE[tierIndex];
        double whiten = FROST_WHITEN[tierIndex];
        double red = (rgb >> 16) & 255;
        double green = (rgb >> 8) & 255;
        double blue = rgb & 255;
        double luminance = (0.299 * red) + (0.587 * green) + (0.114 * blue);
        int outRed = clampByte((int) Math.round(lerp(lerp(red, luminance, desaturate), FROST_TARGET_RED, whiten)));
        int outGreen = clampByte((int) Math.round(lerp(lerp(green, luminance, desaturate), FROST_TARGET_GREEN, whiten)));
        int outBlue = clampByte((int) Math.round(lerp(lerp(blue, luminance, desaturate), FROST_TARGET_BLUE, whiten)));
        int preservedAlpha = rgb & 0xFF000000;
        return preservedAlpha | (outRed << 16) | (outGreen << 8) | outBlue;
    }

    /**
     * Generates a frosted base sprite for untinted pre-colored leaf textures (Fancy cutout or Fast opaque).
     */
    public static int[] generateFrostedBase(
            int[] sourcePixels,
            int width,
            int height,
            int tier,
            boolean forceOpaque
    ) {
        if (width <= 0 || height <= 0) {
            return new int[0];
        }
        int pixelCount = width * height;
        int[] output = new int[pixelCount];
        int copyCount = Math.min(pixelCount, sourcePixels.length);
        double meanOpaqueLuminance = computeMeanOpaqueLuminance(sourcePixels, copyCount);
        for (int index = 0; index < copyCount; index++) {
            int pixel = sourcePixels[index];
            if (tier > 0 && FastColor.ABGR32.alpha(pixel) >= OPAQUE_ALPHA_THRESHOLD) {
                pixel = frostPreColoredPixel(pixel, meanOpaqueLuminance, tier);
            }
            if (forceOpaque) {
                pixel |= 0xFF000000;
            }
            output[index] = pixel;
        }
        if (forceOpaque) {
            for (int index = copyCount; index < pixelCount; index++) {
                output[index] = 0xFF000000;
            }
        }
        return output;
    }

    /**
     * Synthesizes all snow overlay tiers (1..MAX_TIER) for one orientation in a single greedy growth pass.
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

        int scaleX = Math.max(1, width / 16);
        int scaleY = Math.max(1, height / 16);
        boolean[] opaqueMask = new boolean[pixelCount];
        int opaqueCount = 0;
        for (int index = 0; index < pixelCount; index++) {
            if (FastColor.ABGR32.alpha(sourcePixels[index]) >= OPAQUE_ALPHA_THRESHOLD) {
                opaqueMask[index] = true;
                opaqueCount++;
            }
        }
        if (opaqueCount == 0) {
            for (int tierIndex = 0; tierIndex < SnowyLeaves.MAX_TIER; tierIndex++) {
                overlays[tierIndex] = createEmptyOverlay(pixelCount);
            }
            return overlays;
        }

        boolean allOpaque = opaqueCount == pixelCount;
        double[] relief = computeRelief(sourcePixels, opaqueMask, pixelCount);
        long seed = fnv1a64(sourceSpriteId + ":" + orientation.serializedName());
        double[] branchMound = computeBranchMoundField(relief, opaqueMask, width, height, scaleX, scaleY, seed);
        double[] baseScores = new double[pixelCount];
        int[] capDepth = new int[pixelCount];
        int noiseGridWidth = Math.max(1, width / NOISE_CELLS);
        int noiseGridHeight = Math.max(1, height / NOISE_CELLS);

        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                int index = rowOffset + x;
                if (!opaqueMask[index]) {
                    continue;
                }
                double noise = sampleWrappedValueNoise(
                        seed,
                        11L,
                        x,
                        y,
                        width,
                        height,
                        noiseGridWidth,
                        noiseGridHeight
                );
                double hash = hashToUnitDouble(seed, x, y, 3L);
                if (orientation == SnowyLeafOrientation.SIDE) {
                    int depth = 0;
                    int maxDepth = 4 * scaleY;
                    while (depth < maxDepth
                            && opaqueMask[(Math.floorMod(y - depth - 1, height) * width) + x]) {
                        depth++;
                    }
                    int normalizedDepth = depth / scaleY;
                    capDepth[index] = normalizedDepth;
                    int open = 0;
                    if (depth == 0) {
                        int maxOpen = 3 * scaleY;
                        while (open < maxOpen
                                && !opaqueMask[(Math.floorMod(y - open - 1, height) * width) + x]) {
                            open++;
                        }
                    }
                    int support = 0;
                    int supportY = Math.floorMod(y + scaleY, height) * width;
                    for (int offsetX = -1; offsetX <= 1; offsetX++) {
                        int sampleX = Math.floorMod(x + (offsetX * scaleX), width);
                        if (opaqueMask[supportY + sampleX]) {
                            support++;
                        }
                    }
                    double exposure = computeExposure(normalizedDepth);
                    baseScores[index] = (EXPOSURE_WEIGHT * exposure)
                            + (OPEN_WEIGHT * (open / (3.0 * scaleY)))
                            + (SUPPORT_WEIGHT * (support / 3.0))
                            + (RELIEF_WEIGHT * relief[index])
                            + (NOISE_WEIGHT * noise)
                            + (HASH_WEIGHT * hash);
                } else if (orientation == SnowyLeafOrientation.TOP) {
                    int dense = 0;
                    for (int offsetY = -1; offsetY <= 1; offsetY++) {
                        int sampleRow = Math.floorMod(y + (offsetY * scaleY), height) * width;
                        for (int offsetX = -1; offsetX <= 1; offsetX++) {
                            int sampleX = Math.floorMod(x + (offsetX * scaleX), width);
                            if (opaqueMask[sampleRow + sampleX]) {
                                dense++;
                            }
                        }
                    }
                    baseScores[index] = (0.36 * relief[index])
                            + (0.20 * (dense / 9.0))
                            + (0.22 * noise)
                            + (0.22 * hash);
                } else {
                    baseScores[index] = (0.55 * relief[index]) + (0.45 * hash);
                }
            }
        }

        int[] targetCounts = new int[SnowyLeaves.MAX_TIER];
        for (int tierIndex = 0; tierIndex < SnowyLeaves.MAX_TIER; tierIndex++) {
            int tier = tierIndex + 1;
            int count = (int) Math.round(opaqueCount * (double) orientation.targetCoverage(tier));
            targetCounts[tierIndex] = Math.max(0, Math.min(opaqueCount, count));
        }

        boolean[] snowMask = new boolean[pixelCount];
        int[] clumpParent = new int[pixelCount];
        int[] clumpSize = new int[pixelCount];
        for (int index = 0; index < pixelCount; index++) {
            clumpParent[index] = index;
            clumpSize[index] = 1;
        }

        int placedCount = 0;
        int tierCursor = 0;
        while (tierCursor < SnowyLeaves.MAX_TIER && targetCounts[tierCursor] <= placedCount) {
            overlays[tierCursor] = materializeTierOverlay(
                    snowMask,
                    opaqueMask,
                    relief,
                    branchMound,
                    capDepth,
                    allOpaque,
                    width,
                    height,
                    scaleX,
                    scaleY,
                    orientation,
                    tierCursor + 1,
                    seed
            );
            tierCursor++;
        }

        double[] latestScore = new double[pixelCount];
        ScoreHeap heap = new ScoreHeap(pixelCount * 6);
        for (int index = 0; index < pixelCount; index++) {
            if (opaqueMask[index]) {
                latestScore[index] = baseScores[index]
                        + computeDynamicTerm(
                                snowMask,
                                clumpParent,
                                clumpSize,
                                index,
                                width,
                                height,
                                orientation,
                                scaleX,
                                scaleY
                        );
                heap.push(latestScore[index], index);
            }
        }

        int[] neighbors = new int[4];
        while (tierCursor < SnowyLeaves.MAX_TIER && !heap.isEmpty()) {
            double poppedScore = heap.topScore();
            int candidate = heap.pop();
            if (snowMask[candidate] || poppedScore != latestScore[candidate]) {
                continue;
            }
            double currentScore = baseScores[candidate]
                    + computeDynamicTerm(
                            snowMask,
                            clumpParent,
                            clumpSize,
                            candidate,
                            width,
                            height,
                            orientation,
                            scaleX,
                            scaleY
                    );
            if (currentScore < poppedScore) {
                latestScore[candidate] = currentScore;
                heap.push(currentScore, candidate);
                continue;
            }

            snowMask[candidate] = true;
            placedCount++;
            int x = candidate % width;
            int y = candidate / width;
            neighbors[0] = (y * width) + Math.floorMod(x - 1, width);
            neighbors[1] = (y * width) + Math.floorMod(x + 1, width);
            neighbors[2] = (Math.floorMod(y - 1, height) * width) + x;
            neighbors[3] = (Math.floorMod(y + 1, height) * width) + x;
            for (int neighbor : neighbors) {
                if (snowMask[neighbor] && neighbor != candidate) {
                    unionClumps(clumpParent, clumpSize, candidate, neighbor);
                }
            }
            for (int neighbor : neighbors) {
                if (!opaqueMask[neighbor] || snowMask[neighbor]) {
                    continue;
                }
                double updatedScore = baseScores[neighbor]
                        + computeDynamicTerm(
                                snowMask,
                                clumpParent,
                                clumpSize,
                                neighbor,
                                width,
                                height,
                                orientation,
                                scaleX,
                                scaleY
                        );
                if (updatedScore > latestScore[neighbor]) {
                    latestScore[neighbor] = updatedScore;
                    heap.push(updatedScore, neighbor);
                }
            }

            while (tierCursor < SnowyLeaves.MAX_TIER && targetCounts[tierCursor] <= placedCount) {
                overlays[tierCursor] = materializeTierOverlay(
                        snowMask,
                        opaqueMask,
                        relief,
                        branchMound,
                        capDepth,
                        allOpaque,
                        width,
                        height,
                        scaleX,
                        scaleY,
                        orientation,
                        tierCursor + 1,
                        seed
                );
                tierCursor++;
            }
        }

        while (tierCursor < SnowyLeaves.MAX_TIER) {
            overlays[tierCursor] = materializeTierOverlay(
                    snowMask,
                    opaqueMask,
                    relief,
                    branchMound,
                    capDepth,
                    allOpaque,
                    width,
                    height,
                    scaleX,
                    scaleY,
                    orientation,
                    tierCursor + 1,
                    seed
            );
            tierCursor++;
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
        int[][] overlays = generateSnowOverlays(sourcePixels, width, height, sourceSpriteId, orientation);
        int tierIndex = Math.max(0, Math.min(SnowyLeaves.MAX_TIER - 1, tier - 1));
        return overlays[tierIndex];
    }

    /**
     * Adds a scalloped snowy-grass-style snow drape under a snow layer to a finished SIDE overlay.
     */
    public static int[] generateDrapedSideOverlay(
            int[] sideOverlay,
            int[] sourcePixels,
            int width,
            int height,
            ResourceLocation sourceSpriteId,
            int tier
    ) {
        return generateDrapedSideOverlay(sideOverlay, sourcePixels, width, height, sourceSpriteId.toString(), tier);
    }

    /**
     * Adds a contoured snowy-grass-style snow drape under a snow layer using an explicit string seed.
     */
    public static int[] generateDrapedSideOverlay(
            int[] sideOverlay,
            int[] sourcePixels,
            int width,
            int height,
            String sourceSpriteId,
            int tier
    ) {
        if (width <= 0 || height <= 0) {
            return new int[0];
        }
        int pixelCount = width * height;
        if (tier <= 0 || sourcePixels.length < pixelCount || sideOverlay.length < pixelCount) {
            return createEmptyOverlay(pixelCount);
        }

        int tierIndex = Math.max(0, Math.min(SnowyLeaves.MAX_TIER - 1, tier - 1));
        int scaleX = Math.max(1, width / 16);
        int scaleY = Math.max(1, height / 16);
        long seed = fnv1a64(sourceSpriteId + ":drape");
        boolean[] opaqueMask = new boolean[pixelCount];
        for (int index = 0; index < pixelCount; index++) {
            if (FastColor.ABGR32.alpha(sourcePixels[index]) >= OPAQUE_ALPHA_THRESHOLD) {
                opaqueMask[index] = true;
            }
        }
        double[] relief = computeRelief(sourcePixels, opaqueMask, pixelCount);
        double[] mound = computeBranchMoundField(relief, opaqueMask, width, height, scaleX, scaleY, seed);

        int[] output = Arrays.copyOf(sideOverlay, pixelCount);
        int[] depths = new int[width];
        int waveGridWidth = Math.max(1, width / (4 * scaleX));
        int minimumDepth = DRAPE_MINIMUM_DEPTH[tierIndex];
        int depthSpan = DRAPE_MAXIMUM_DEPTH[tierIndex] - minimumDepth;

        for (int x = 0; x < width; x++) {
            double wave = sampleWrappedValueNoise(seed, 31L, x, 0, width, 1, waveGridWidth, 1);
            double jitter = hashToUnitDouble(seed, x / scaleX, 0, 37L);
            double mix = (0.85 * wave) + (0.15 * jitter);
            int columnDepth = (int) Math.round((minimumDepth + (mix * depthSpan)) * scaleY);
            depths[x] = Math.max(0, Math.min(height, columnDepth));
        }

        int[] smoothedDepths = Arrays.copyOf(depths, width);
        for (int x = 0; x < width; x++) {
            int left = depths[Math.floorMod(x - scaleX, width)];
            int right = depths[Math.floorMod(x + scaleX, width)];
            int neighborMin = Math.min(left, right);
            if (depths[x] < neighborMin) {
                smoothedDepths[x] = neighborMin;
            }
        }

        for (int x = 0; x < width; x++) {
            int depth = smoothedDepths[x];
            int bridgeLimit = Math.min(depth + scaleY, height);
            while (depth < bridgeLimit && !opaqueMask[(depth * width) + x]) {
                depth++;
            }

            int clearEnd = Math.min(depth + (DRAPE_CLEAR_ROWS * scaleY), height);
            for (int y = depth; y < clearEnd; y++) {
                output[(y * width) + x] = TRANSPARENT_SNOW_PIXEL;
            }

            int leftX = Math.floorMod(x - scaleX, width);
            int rightX = Math.floorMod(x + scaleX, width);
            double scallopBulge = (smoothedDepths[x] - ((smoothedDepths[leftX] + smoothedDepths[rightX]) * 0.5))
                    / (double) Math.max(1, scaleY);

            for (int y = 0; y < depth; y++) {
                int index = (y * width) + x;
                int aboveRow = Math.floorMod(y - scaleY, height) * width;
                int belowRow = Math.floorMod(y + scaleY, height) * width;
                double branchSlope = (0.65 * (mound[belowRow + x] - mound[aboveRow + x]))
                        + (0.35 * (mound[(y * width) + rightX] - mound[(y * width) + leftX]));
                double contour = (0.38 * (mound[index] - 0.5))
                        + (0.46 * branchSlope)
                        + (0.06 * scallopBulge);

                double tone;
                if (y >= depth - scaleY) {
                    tone = 0.14 + (0.24 * (mound[index] - 0.5));
                } else if (y < scaleY) {
                    tone = 0.88 + (0.24 * (mound[index] - 0.5)) + (0.22 * branchSlope);
                } else {
                    double bodySpan = Math.max(1.0, depth - (2.0 * scaleY));
                    double verticalFraction = (y - scaleY) / bodySpan;
                    double baseCurve = 0.78 - (0.44 * Math.pow(clampUnit(verticalFraction), 1.1));
                    tone = baseCurve + contour;
                }
                tone += 0.08 * (hashToUnitDouble(seed, x, y, 41L) - 0.5);
                output[index] = shadeSnowPixel(clampUnit(tone));
            }
        }

        return output;
    }

    private static int[] materializeTierOverlay(
            boolean[] opaqueSnowMask,
            boolean[] opaqueMask,
            double[] relief,
            double[] branchMound,
            int[] capDepth,
            boolean allOpaque,
            int width,
            int height,
            int scaleX,
            int scaleY,
            SnowyLeafOrientation orientation,
            int tier,
            long seed
    ) {
        boolean[] finalSnowMask = applyEnclosedPinholeBridging(
                opaqueSnowMask,
                opaqueMask,
                width,
                height,
                scaleX,
                scaleY,
                orientation,
                tier
        );
        return shadeOverlay(
                finalSnowMask,
                opaqueMask,
                relief,
                branchMound,
                capDepth,
                allOpaque,
                width,
                height,
                scaleX,
                scaleY,
                orientation,
                tier,
                seed
        );
    }

    /**
     * Bridges transparent 1-texel pinholes enclosed on at least 3 sides by opaque snowy foliage on TOP/SIDE tiers 2..3.
     * Single non-cascading pass guarantees strict tier subset monotonicity while keeping open gaps transparent.
     */
    private static boolean[] applyEnclosedPinholeBridging(
            boolean[] opaqueSnowMask,
            boolean[] opaqueMask,
            int width,
            int height,
            int scaleX,
            int scaleY,
            SnowyLeafOrientation orientation,
            int tier
    ) {
        if (tier < PINHOLE_BRIDGE_MIN_TIER || orientation == SnowyLeafOrientation.BOTTOM) {
            return opaqueSnowMask;
        }
        boolean[] bridged = Arrays.copyOf(opaqueSnowMask, opaqueSnowMask.length);
        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            int aboveRow = Math.floorMod(y - scaleY, height) * width;
            int belowRow = Math.floorMod(y + scaleY, height) * width;
            for (int x = 0; x < width; x++) {
                int index = rowOffset + x;
                if (opaqueMask[index] || bridged[index]) {
                    continue;
                }
                int snowyNeighbors = 0;
                if (opaqueSnowMask[aboveRow + x]) {
                    snowyNeighbors++;
                }
                if (opaqueSnowMask[belowRow + x]) {
                    snowyNeighbors++;
                }
                if (opaqueSnowMask[rowOffset + Math.floorMod(x - scaleX, width)]) {
                    snowyNeighbors++;
                }
                if (opaqueSnowMask[rowOffset + Math.floorMod(x + scaleX, width)]) {
                    snowyNeighbors++;
                }
                if (snowyNeighbors >= PINHOLE_BRIDGE_MIN_NEIGHBORS) {
                    bridged[index] = true;
                }
            }
        }
        return bridged;
    }

    /**
     * Builds a smooth periodic heightfield combining branch-scale undulation noise and smoothed foliage relief,
     * so wide snow cushions shade like rounded branches catching light across varying angles.
     */
    private static double[] computeBranchMoundField(
            double[] relief,
            boolean[] opaqueMask,
            int width,
            int height,
            int scaleX,
            int scaleY,
            long seed
    ) {
        int pixelCount = width * height;
        double[] smoothedRelief = new double[pixelCount];
        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                double sum = 0.0;
                int count = 0;
                for (int offsetY = -1; offsetY <= 1; offsetY++) {
                    int sampleRow = Math.floorMod(y + (offsetY * scaleY), height) * width;
                    for (int offsetX = -1; offsetX <= 1; offsetX++) {
                        int sampleIndex = sampleRow + Math.floorMod(x + (offsetX * scaleX), width);
                        if (opaqueMask[sampleIndex]) {
                            sum += relief[sampleIndex];
                            count++;
                        }
                    }
                }
                smoothedRelief[rowOffset + x] = count > 0 ? sum / count : 0.5;
            }
        }

        int coarseCellsX = Math.max(2, width / (4 * scaleX));
        int coarseCellsY = Math.max(2, height / (4 * scaleY));
        int fineCellsX = Math.max(4, width / (2 * scaleX));
        int fineCellsY = Math.max(4, height / (2 * scaleY));
        double[] mound = new double[pixelCount];
        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                int index = rowOffset + x;
                double coarse = sampleWrappedValueNoise(seed, 71L, x, y, width, height, coarseCellsX, coarseCellsY);
                double fine = sampleWrappedValueNoise(seed, 79L, x, y, width, height, fineCellsX, fineCellsY);
                mound[index] = (0.44 * coarse) + (0.26 * fine) + (0.30 * smoothedRelief[index]);
            }
        }
        return mound;
    }

    private static double computeExposure(int normalizedDepth) {
        if (normalizedDepth == 0) {
            return 1.0;
        }
        if (normalizedDepth == 1) {
            return 0.55;
        }
        if (normalizedDepth == 2) {
            return 0.25;
        }
        return 0.05;
    }

    private static double computeDynamicTerm(
            boolean[] snowMask,
            int[] clumpParent,
            int[] clumpSize,
            int index,
            int width,
            int height,
            SnowyLeafOrientation orientation,
            int scaleX,
            int scaleY
    ) {
        int x = index % width;
        int y = index / width;
        boolean left = snowMask[(y * width) + Math.floorMod(x - 1, width)];
        boolean right = snowMask[(y * width) + Math.floorMod(x + 1, width)];
        double term = 0.0;
        if (orientation == SnowyLeafOrientation.SIDE) {
            boolean above = snowMask[(Math.floorMod(y - 1, height) * width) + x];
            if (above) {
                term += STACK_BONUS;
            }
            if (left || right) {
                term += NEIGHBOR_BONUS;
            }
            int run = 1;
            for (int step = 1; step <= width && snowMask[(y * width) + Math.floorMod(x - step, width)]; step++) {
                run++;
            }
            for (int step = 1; step <= width && snowMask[(y * width) + Math.floorMod(x + step, width)]; step++) {
                run++;
            }
            if (run > MAX_RUN * scaleX) {
                term -= RUN_PENALTY;
            }
        } else if (orientation == SnowyLeafOrientation.TOP) {
            boolean up = snowMask[(Math.floorMod(y - 1, height) * width) + x];
            boolean down = snowMask[(Math.floorMod(y + 1, height) * width) + x];
            if (left || right || up || down) {
                term += NEIGHBOR_BONUS * 2.0;
            }
            int combinedClumpSize = clumpSizeIfAdded(snowMask, clumpParent, clumpSize, index, width, height);
            if (combinedClumpSize > MAX_CLUMP * scaleX * scaleY) {
                term -= CLUMP_PENALTY;
            }
        }
        return term;
    }

    private static int clumpSizeIfAdded(
            boolean[] snowMask,
            int[] clumpParent,
            int[] clumpSize,
            int index,
            int width,
            int height
    ) {
        int x = index % width;
        int y = index / width;
        int left = (y * width) + Math.floorMod(x - 1, width);
        int right = (y * width) + Math.floorMod(x + 1, width);
        int up = (Math.floorMod(y - 1, height) * width) + x;
        int down = (Math.floorMod(y + 1, height) * width) + x;
        int rootLeft = snowMask[left] ? findClumpRoot(clumpParent, left) : -1;
        int rootRight = snowMask[right] ? findClumpRoot(clumpParent, right) : -1;
        int rootUp = snowMask[up] ? findClumpRoot(clumpParent, up) : -1;
        int rootDown = snowMask[down] ? findClumpRoot(clumpParent, down) : -1;
        int total = 1;
        if (rootLeft >= 0) {
            total += clumpSize[rootLeft];
        }
        if (rootRight >= 0 && rootRight != rootLeft) {
            total += clumpSize[rootRight];
        }
        if (rootUp >= 0 && rootUp != rootLeft && rootUp != rootRight) {
            total += clumpSize[rootUp];
        }
        if (rootDown >= 0 && rootDown != rootLeft && rootDown != rootRight && rootDown != rootUp) {
            total += clumpSize[rootDown];
        }
        return total;
    }

    private static int findClumpRoot(int[] clumpParent, int index) {
        int root = index;
        while (clumpParent[root] != root) {
            root = clumpParent[root];
        }
        int cursor = index;
        while (clumpParent[cursor] != root) {
            int next = clumpParent[cursor];
            clumpParent[cursor] = root;
            cursor = next;
        }
        return root;
    }

    private static void unionClumps(int[] clumpParent, int[] clumpSize, int first, int second) {
        int rootFirst = findClumpRoot(clumpParent, first);
        int rootSecond = findClumpRoot(clumpParent, second);
        if (rootFirst == rootSecond) {
            return;
        }
        if (clumpSize[rootFirst] < clumpSize[rootSecond]) {
            int swap = rootFirst;
            rootFirst = rootSecond;
            rootSecond = swap;
        }
        clumpParent[rootSecond] = rootFirst;
        clumpSize[rootFirst] += clumpSize[rootSecond];
    }

    private static int[] shadeOverlay(
            boolean[] snowMask,
            boolean[] opaqueMask,
            double[] relief,
            double[] branchMound,
            int[] capDepth,
            boolean allOpaque,
            int width,
            int height,
            int scaleX,
            int scaleY,
            SnowyLeafOrientation orientation,
            int tier,
            long seed
    ) {
        int[] output = createEmptyOverlay(width * height);
        double tierToneOffset = TIER_TONE_OFFSET[Math.min(SnowyLeaves.MAX_TIER - 1, tier - 1)];
        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            int aboveRow = Math.floorMod(y - scaleY, height) * width;
            int belowRow = Math.floorMod(y + scaleY, height) * width;
            for (int x = 0; x < width; x++) {
                int index = rowOffset + x;
                if (!snowMask[index]) {
                    continue;
                }
                int leftX = Math.floorMod(x - scaleX, width);
                int rightX = Math.floorMod(x + scaleX, width);
                boolean above = snowMask[aboveRow + x];
                boolean below = snowMask[belowRow + x];
                boolean left = snowMask[rowOffset + leftX];
                boolean right = snowMask[rowOffset + rightX];
                double grain = 0.10 * (hashToUnitDouble(seed, x, y, 21L) - 0.5);
                double moundHeight = branchMound[index] - 0.5;
                double slopeY = branchMound[belowRow + x] - branchMound[aboveRow + x];
                double slopeX = branchMound[rowOffset + rightX] - branchMound[rowOffset + leftX];
                double tone;
                boolean sparkle = false;

                if (orientation == SnowyLeafOrientation.SIDE) {
                    int distanceAbove = 0;
                    while (distanceAbove < PAD_PROFILE_MAX_SCAN
                            && snowMask[(Math.floorMod(y - ((distanceAbove + 1) * scaleY), height) * width) + x]) {
                        distanceAbove++;
                    }
                    int distanceBelow = 0;
                    while (distanceBelow < PAD_PROFILE_MAX_SCAN
                            && snowMask[(Math.floorMod(y + ((distanceBelow + 1) * scaleY), height) * width) + x]) {
                        distanceBelow++;
                    }

                    double branchSlope = (0.72 * slopeY) + (0.28 * slopeX);
                    if (distanceAbove == 0 && distanceBelow == 0) {
                        tone = 0.78 + (0.26 * moundHeight) + (0.30 * branchSlope);
                    } else {
                        double verticalPosition = distanceAbove / (double) (distanceAbove + distanceBelow);
                        double padProfile = 0.94 - (0.72 * Math.pow(verticalPosition, 1.15));
                        boolean deepInterior = distanceAbove >= 1 && distanceBelow >= 1;
                        double moundGain = deepInterior ? 0.54 : 0.30;
                        double slopeGain = deepInterior ? 0.68 : 0.38;
                        tone = padProfile + (moundGain * moundHeight) + (slopeGain * branchSlope);
                    }
                    if (!left && !right) {
                        tone -= 0.08;
                    } else if (!left || !right) {
                        tone -= 0.04;
                    }
                    if (!opaqueMask[index]) {
                        tone -= 0.08;
                    }
                    if (!above) {
                        boolean crestCandidate = (capDepth[index] == 0) || (allOpaque && relief[index] > 0.6);
                        sparkle = crestCandidate && hashToUnitDouble(seed, x, y, 59L) < SPARKLE_CHANCE;
                    } else if (moundHeight > 0.16 && slopeY > 0.04) {
                        sparkle = hashToUnitDouble(seed, x, y, 61L) < (SPARKLE_CHANCE * 0.5);
                    }
                } else if (orientation == SnowyLeafOrientation.TOP) {
                    boolean litEdge = !above || !left;
                    boolean shadeEdge = !below || !right;
                    double topSlope = (0.55 * slopeY) + (0.45 * slopeX);
                    tone = 0.54
                            + (litEdge ? 0.16 : 0.0)
                            - (shadeEdge && !litEdge ? 0.20 : 0.0)
                            + (0.64 * moundHeight)
                            + (0.88 * topSlope);
                    if (!opaqueMask[index]) {
                        tone -= 0.10;
                    }
                    sparkle = tone > 0.74
                            && (relief[index] > 0.55 || moundHeight > 0.12)
                            && hashToUnitDouble(seed, x, y, 59L) < SPARKLE_CHANCE;
                } else {
                    tone = 0.30 + (0.28 * moundHeight) + (0.20 * slopeY);
                }

                tone += grain + (0.08 * (relief[index] - 0.5)) + tierToneOffset;
                if (sparkle) {
                    output[index] = packAbgr(255, CREST_RED, CREST_GREEN, CREST_BLUE);
                } else {
                    output[index] = shadeSnowPixel(clampUnit(tone));
                }
            }
        }
        return output;
    }

    private static double[] computeRelief(int[] sourcePixels, boolean[] opaqueMask, int pixelCount) {
        double[] luminance = new double[pixelCount];
        double minimum = Double.MAX_VALUE;
        double maximum = -Double.MAX_VALUE;
        for (int index = 0; index < pixelCount; index++) {
            if (!opaqueMask[index]) {
                continue;
            }
            int pixel = sourcePixels[index];
            double value = (0.299 * FastColor.ABGR32.red(pixel))
                    + (0.587 * FastColor.ABGR32.green(pixel))
                    + (0.114 * FastColor.ABGR32.blue(pixel));
            luminance[index] = value;
            if (value < minimum) {
                minimum = value;
            }
            if (value > maximum) {
                maximum = value;
            }
        }
        double range = maximum - minimum;
        double[] relief = new double[pixelCount];
        for (int index = 0; index < pixelCount; index++) {
            if (opaqueMask[index]) {
                relief[index] = range > 1.0e-6 ? (luminance[index] - minimum) / range : 0.5;
            }
        }
        return relief;
    }

    private static double computeMeanOpaqueLuminance(int[] sourcePixels, int count) {
        double sum = 0.0;
        int opaqueCount = 0;
        for (int index = 0; index < count; index++) {
            int pixel = sourcePixels[index];
            if (FastColor.ABGR32.alpha(pixel) >= OPAQUE_ALPHA_THRESHOLD) {
                sum += (0.299 * FastColor.ABGR32.red(pixel))
                        + (0.587 * FastColor.ABGR32.green(pixel))
                        + (0.114 * FastColor.ABGR32.blue(pixel));
                opaqueCount++;
            }
        }
        if (opaqueCount == 0) {
            return 128.0;
        }
        return sum / opaqueCount;
    }

    private static int frostPreColoredPixel(int sourceAbgr, double meanSourceLuminance, int tier) {
        int tierIndex = Math.min(SnowyLeaves.MAX_TIER - 1, tier - 1);
        double desaturate = FROST_DESATURATE[tierIndex];
        double whiten = FROST_WHITEN[tierIndex];
        int rawRed = FastColor.ABGR32.red(sourceAbgr);
        int rawGreen = FastColor.ABGR32.green(sourceAbgr);
        int rawBlue = FastColor.ABGR32.blue(sourceAbgr);
        int alpha = FastColor.ABGR32.alpha(sourceAbgr);
        double pixelLuminance = (0.299 * rawRed) + (0.587 * rawGreen) + (0.114 * rawBlue);
        double normalizedGray = meanSourceLuminance > 1.0
                ? clampUnit((pixelLuminance / meanSourceLuminance) * PRE_COLORED_GRAY_SCALE)
                : 0.5;
        int outRed = clampByte((int) Math.round(
                lerp(lerp(rawRed, pixelLuminance, desaturate), normalizedGray * FROST_TARGET_RED, whiten)
        ));
        int outGreen = clampByte((int) Math.round(
                lerp(lerp(rawGreen, pixelLuminance, desaturate), normalizedGray * FROST_TARGET_GREEN, whiten)
        ));
        int outBlue = clampByte((int) Math.round(
                lerp(lerp(rawBlue, pixelLuminance, desaturate), normalizedGray * FROST_TARGET_BLUE, whiten)
        ));
        return packAbgr(alpha, outRed, outGreen, outBlue);
    }

    private static int shadeSnowPixel(double tone) {
        int red;
        int green;
        int blue;
        if (tone <= 0.5) {
            double segment = tone * 2.0;
            red = lerpChannel(SHADED_RED, MID_RED, segment);
            green = lerpChannel(SHADED_GREEN, MID_GREEN, segment);
            blue = lerpChannel(SHADED_BLUE, MID_BLUE, segment);
        } else {
            double segment = (tone - 0.5) * 2.0;
            red = lerpChannel(MID_RED, CREST_RED, segment);
            green = lerpChannel(MID_GREEN, CREST_GREEN, segment);
            blue = lerpChannel(MID_BLUE, CREST_BLUE, segment);
        }
        return packAbgr(255, red, green, blue);
    }

    private static int[] createEmptyOverlay(int pixelCount) {
        int[] output = new int[pixelCount];
        Arrays.fill(output, TRANSPARENT_SNOW_PIXEL);
        return output;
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

    private static int lerpChannel(int start, int end, double fraction) {
        return clampByte((int) Math.round(start + ((end - start) * fraction)));
    }

    private static int clampByte(int value) {
        if (value < 0) {
            return 0;
        }
        if (value > 255) {
            return 255;
        }
        return value;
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

    private static double lerp(double start, double end, double fraction) {
        return start + ((end - start) * fraction);
    }

    private static long fnv1a64(String text) {
        long hash = FNV1A_64_OFFSET_BASIS;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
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
        mixed ^= (mixed >>> 30);
        mixed *= 0xBF58476D1CE4E5B9L;
        mixed ^= (mixed >>> 27);
        mixed *= 0x94D049BB133111EBL;
        mixed ^= (mixed >>> 31);
        return ((mixed >>> 11) & ((1L << 53) - 1)) / (double) (1L << 53);
    }

    /**
     * Binary max heap of texel scores with deterministic lower-index tie breaking.
     */
    private static final class ScoreHeap {
        private double[] scores;
        private int[] items;
        private int size;

        private ScoreHeap(int capacity) {
            int initialCapacity = Math.max(16, capacity);
            this.scores = new double[initialCapacity];
            this.items = new int[initialCapacity];
        }

        private boolean isEmpty() {
            return this.size == 0;
        }

        private double topScore() {
            return this.scores[0];
        }

        private void push(double score, int item) {
            if (this.size == this.scores.length) {
                this.scores = Arrays.copyOf(this.scores, this.size * 2);
                this.items = Arrays.copyOf(this.items, this.size * 2);
            }
            int position = this.size++;
            while (position > 0) {
                int parent = (position - 1) / 2;
                if (!comesBefore(score, item, this.scores[parent], this.items[parent])) {
                    break;
                }
                this.scores[position] = this.scores[parent];
                this.items[position] = this.items[parent];
                position = parent;
            }
            this.scores[position] = score;
            this.items[position] = item;
        }

        private int pop() {
            int top = this.items[0];
            this.size--;
            if (this.size > 0) {
                double score = this.scores[this.size];
                int item = this.items[this.size];
                int position = 0;
                while (true) {
                    int child = (position * 2) + 1;
                    if (child >= this.size) {
                        break;
                    }
                    if (child + 1 < this.size
                            && comesBefore(
                                    this.scores[child + 1],
                                    this.items[child + 1],
                                    this.scores[child],
                                    this.items[child]
                            )) {
                        child++;
                    }
                    if (!comesBefore(this.scores[child], this.items[child], score, item)) {
                        break;
                    }
                    this.scores[position] = this.scores[child];
                    this.items[position] = this.items[child];
                    position = child;
                }
                this.scores[position] = score;
                this.items[position] = item;
            }
            return top;
        }

        private static boolean comesBefore(double score, int item, double otherScore, int otherItem) {
            return score > otherScore || (score == otherScore && item < otherItem);
        }
    }
}
