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

package com.teammoeg.frostedheart.content.climate.snowyleaves;

import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafMipmapGenerator;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafOrientation;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafQuadMath;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafSpriteIds;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafTextureGenerator;
import java.util.Arrays;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Headless dedicated-server GameTests for procedural snowy leaf textures and coverage-preserving mipmaps.
 * Verifies cutout hole masking, coverage targets, side seam blending, sprite IDs, and quad UV math.
 */
@GameTestHolder("frostedheart_snowy_leaves")
@PrefixGameTestTemplate(false)
public final class SnowyLeafTextureGameTests {
    private static final ResourceLocation SPRUCE_LEAVES_ID = new ResourceLocation("minecraft", "block/spruce_leaves");
    private static final ResourceLocation OAK_LEAVES_ID = new ResourceLocation("minecraft", "block/oak_leaves");
    private static final ResourceLocation JACK_PINE_LEAVES_ID =
            new ResourceLocation("frostedheart", "block/tree/jack_pine_leaves");
    private static final ResourceLocation CAUPONA_WALNUT_ID = new ResourceLocation("caupona", "block/walnut_leaves");

    private SnowyLeafTextureGameTests() {
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_texture_coverage", timeoutTicks = 20)
    public static void holesCoverageMonotonicSubsetAndPalette(GameTestHelper helper) {
        verifyMaskInvariants(helper, 16, 16, buildSymmetricLeafMask(16, 16), SPRUCE_LEAVES_ID, false);
        verifyMaskInvariants(helper, 32, 32, buildSymmetricLeafMask(32, 32), JACK_PINE_LEAVES_ID, false);
        verifyMaskInvariants(helper, 16, 16, buildFoliageClusterMask(16, 16), OAK_LEAVES_ID, false);
        verifyMaskInvariants(helper, 16, 16, buildFullyOpaqueLeafMask(16, 16), CAUPONA_WALNUT_ID, true);

        // Fully transparent source must yield zero snow pixels with mid-snow RGB.
        int[] transparentSource = new int[16 * 16];
        Arrays.fill(transparentSource, SnowyLeafTextureGenerator.packAbgr(0, 20, 40, 20));
        int[] emptyOverlay = SnowyLeafTextureGenerator.generateSnowOverlay(
                transparentSource,
                16,
                16,
                SPRUCE_LEAVES_ID,
                SnowyLeafOrientation.TOP,
                SnowyLeaves.MAX_TIER
        );
        for (int index = 0; index < emptyOverlay.length; index++) {
            int pixel = emptyOverlay[index];
            helper.assertTrue(FastColor.ABGR32.alpha(pixel) == 0,
                    "fully transparent source must emit zero snowy pixels");
            helper.assertTrue(pixel == SnowyLeafTextureGenerator.TRANSPARENT_SNOW_PIXEL,
                    "empty overlay pixel must carry mid-snow RGB with alpha 0");
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_texture_caps_drape_frost", timeoutTicks = 20)
    public static void capsDrapeAndMildFrostBehaveAsSpecified(GameTestHelper helper) {
        int[] foliage16 = buildFoliageClusterMask(16, 16);
        int[] sideTier1 = SnowyLeafTextureGenerator.generateSnowOverlay(
                foliage16,
                16,
                16,
                OAK_LEAVES_ID,
                SnowyLeafOrientation.SIDE,
                1
        );
        int edgeOpaque = 0;
        int edgeSnow = 0;
        int deepOpaque = 0;
        int deepSnow = 0;
        for (int y = 0; y < 16; y++) {
            int aboveRow = Math.floorMod(y - 1, 16) * 16;
            int aboveTwoRow = Math.floorMod(y - 2, 16) * 16;
            int rowOffset = y * 16;
            for (int x = 0; x < 16; x++) {
                int index = rowOffset + x;
                if (FastColor.ABGR32.alpha(foliage16[index]) < SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                    continue;
                }
                boolean aboveOpaque = FastColor.ABGR32.alpha(foliage16[aboveRow + x])
                        >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD;
                boolean aboveTwoOpaque = FastColor.ABGR32.alpha(foliage16[aboveTwoRow + x])
                        >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD;
                boolean snowy = FastColor.ABGR32.alpha(sideTier1[index])
                        >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD;
                if (!aboveOpaque) {
                    edgeOpaque++;
                    if (snowy) {
                        edgeSnow++;
                    }
                } else if (aboveTwoOpaque) {
                    deepOpaque++;
                    if (snowy) {
                        deepSnow++;
                    }
                }
            }
        }
        helper.assertTrue(edgeOpaque > 0 && deepOpaque > 0, "cluster test mask must have both edges and deep foliage");
        double edgeFraction = edgeSnow / (double) edgeOpaque;
        double deepFraction = deepSnow / (double) deepOpaque;
        helper.assertTrue(edgeFraction > deepFraction,
                "SIDE cluster caps must favor upper cluster edges (" + edgeFraction + ") over deep foliage ("
                        + deepFraction + ")");

        int[][] sideTiers16 = SnowyLeafTextureGenerator.generateSnowOverlays(
                foliage16,
                16,
                16,
                SPRUCE_LEAVES_ID,
                SnowyLeafOrientation.SIDE
        );
        int[] drapeTopBandCounts = new int[SnowyLeaves.MAX_TIER];
        for (int tier = 1; tier <= SnowyLeaves.MAX_TIER; tier++) {
            int[] draped = SnowyLeafTextureGenerator.generateDrapedSideOverlay(
                    sideTiers16[tier - 1],
                    foliage16,
                    16,
                    16,
                    SPRUCE_LEAVES_ID,
                    tier
            );
            for (int x = 0; x < 16; x++) {
                helper.assertTrue(
                        FastColor.ABGR32.alpha(draped[x]) == 255,
                        "draped SIDE top row must be fully snow-covered at x=" + x + " tier=" + tier
                );
            }
            int topHalfSnow = 0;
            int minRed = 255;
            int maxRed = 0;
            for (int y = 0; y < 16; y++) {
                int rowOffset = y * 16;
                for (int x = 0; x < 16; x++) {
                    int index = rowOffset + x;
                    int pixel = draped[index];
                    int alpha = FastColor.ABGR32.alpha(pixel);
                    if (alpha >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                        assertSnowPalettePixel(helper, pixel);
                        int red = FastColor.ABGR32.red(pixel);
                        if (red < minRed) {
                            minRed = red;
                        }
                        if (red > maxRed) {
                            maxRed = red;
                        }
                        if (y < 7) {
                            topHalfSnow++;
                        }
                    } else {
                        helper.assertTrue(pixel == SnowyLeafTextureGenerator.TRANSPARENT_SNOW_PIXEL,
                                "transparent draped pixel must carry mid-snow RGB");
                    }
                    if (y >= 9) {
                        helper.assertTrue(pixel == sideTiers16[tier - 1][index],
                                "drape must leave SIDE overlay untouched below the drape band at ("
                                        + x + "," + y + ") tier=" + tier);
                    }
                }
            }
            if (tier == SnowyLeaves.MAX_TIER) {
                helper.assertTrue(maxRed - minRed >= 45,
                        "tier 3 draped snow must vary visibly across crests and shadows, got red span "
                                + minRed + ".." + maxRed);
            }
            drapeTopBandCounts[tier - 1] = topHalfSnow;
        }
        helper.assertTrue(drapeTopBandCounts[2] >= drapeTopBandCounts[0],
                "tier 3 drape must cover at least as much top band as tier 1");

        // Large snow blotches on tier 3 TOP and SIDE must retain visible rounded-branch shading variation.
        int[] topTier3 = SnowyLeafTextureGenerator.generateSnowOverlay(
                foliage16,
                16,
                16,
                SPRUCE_LEAVES_ID,
                SnowyLeafOrientation.TOP,
                SnowyLeaves.MAX_TIER
        );
        assertSnowBlotchHasShadingVariation(helper, sideTiers16[2], "SIDE tier 3");
        assertSnowBlotchHasShadingVariation(helper, topTier3, "TOP tier 3");

        // Verify mild cool frost tint math preserves untinted sentinel -1 and keeps evergreen contrast.
        for (int tier = 0; tier <= SnowyLeaves.MAX_TIER; tier++) {
            helper.assertTrue(SnowyLeafTextureGenerator.frostTintRgb(-1, tier) == -1,
                    "untinted sentinel -1 must stay -1 at tier " + tier);
        }
        int spruceTint = 0x619961;
        helper.assertTrue(SnowyLeafTextureGenerator.frostTintRgb(spruceTint, 0) == spruceTint,
                "tier 0 frost must leave biome tint untouched");
        int previousSpread = rgbSpread(spruceTint);
        for (int tier = 1; tier <= SnowyLeaves.MAX_TIER; tier++) {
            int frosted = SnowyLeafTextureGenerator.frostTintRgb(spruceTint, tier);
            int spread = rgbSpread(frosted);
            helper.assertTrue(spread < previousSpread,
                    "frost tint spread must decrease monotonically at tier " + tier);
            int red = (frosted >> 16) & 255;
            int green = (frosted >> 8) & 255;
            int blue = frosted & 255;
            helper.assertTrue(green > red,
                    "mild cool frost must retain green foliage contrast at tier " + tier + ": got ("
                            + red + "," + green + "," + blue + ")");
            helper.assertTrue(blue >= red,
                    "mild cool frost must shift slightly cool (blue >= red) at tier " + tier);
            previousSpread = spread;
        }

        // Verify pre-colored frosted base preserves cutout alpha and progressively cools opaque foliage.
        int[] preColored = buildSymmetricLeafMask(16, 16);
        int[] frostedFancy = SnowyLeafTextureGenerator.generateFrostedBase(preColored, 16, 16, 3, false);
        int[] frostedFast = SnowyLeafTextureGenerator.generateFrostedBase(preColored, 16, 16, 3, true);
        int changedOpaque = 0;
        for (int index = 0; index < preColored.length; index++) {
            int sourceAlpha = FastColor.ABGR32.alpha(preColored[index]);
            helper.assertTrue(FastColor.ABGR32.alpha(frostedFast[index]) == 255,
                    "frosted opaque base must force alpha 255");
            if (sourceAlpha < SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                helper.assertTrue(frostedFancy[index] == preColored[index],
                        "fancy frosted base must leave transparent holes unchanged");
                helper.assertTrue((frostedFast[index] & 0x00FFFFFF) == (preColored[index] & 0x00FFFFFF),
                        "fast frosted base must preserve transparent hole RGB verbatim");
            } else {
                helper.assertTrue(FastColor.ABGR32.alpha(frostedFancy[index]) == sourceAlpha,
                        "fancy frosted base must preserve opaque alpha");
                if (frostedFancy[index] != preColored[index]) {
                    changedOpaque++;
                }
            }
        }
        helper.assertTrue(changedOpaque > 0, "tier 3 pre-colored frosted base must frost opaque foliage pixels");

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_texture_opaque_base", timeoutTicks = 20)
    public static void opaqueBasePreservesRgbVerbatimAndForcesFullAlpha(GameTestHelper helper) {
        int width = 16;
        int height = 16;
        int[] source = buildSymmetricLeafMask(width, height);
        // Set explicit dark RGB on transparent holes and semi-transparent pixels.
        source[0] = SnowyLeafTextureGenerator.packAbgr(0, 12, 34, 56);
        source[1] = SnowyLeafTextureGenerator.packAbgr(127, 78, 90, 102);
        source[2] = SnowyLeafTextureGenerator.packAbgr(200, 140, 160, 120);

        int[] opaque = SnowyLeafTextureGenerator.generateOpaqueBase(source, width, height);
        helper.assertTrue(opaque.length == source.length, "opaque base must match source pixel count");

        for (int index = 0; index < source.length; index++) {
            int expected = source[index];
            int actual = opaque[index];
            helper.assertTrue(FastColor.ABGR32.alpha(actual) == 255,
                    "opaque base pixel at " + index + " must have alpha 255");
            helper.assertTrue(FastColor.ABGR32.red(actual) == FastColor.ABGR32.red(expected),
                    "opaque base red mismatch at " + index);
            helper.assertTrue(FastColor.ABGR32.green(actual) == FastColor.ABGR32.green(expected),
                    "opaque base green mismatch at " + index);
            helper.assertTrue(FastColor.ABGR32.blue(actual) == FastColor.ABGR32.blue(expected),
                    "opaque base blue mismatch at " + index);
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_texture_mipmaps", timeoutTicks = 20)
    public static void coveragePreservingMipmapsStayBrightMonotonicAndNonZero(GameTestHelper helper) {
        int[][] masks = new int[][] {
                buildSymmetricLeafMask(16, 16),
                buildSparseLeafMask(16, 16),
                buildFoliageClusterMask(16, 16)
        };

        for (int maskIndex = 0; maskIndex < masks.length; maskIndex++) {
            int[] mask = masks[maskIndex];
            for (SnowyLeafOrientation orientation : SnowyLeafOrientation.values()) {
                int[][] overlays = SnowyLeafTextureGenerator.generateSnowOverlays(
                        mask,
                        16,
                        16,
                        SPRUCE_LEAVES_ID,
                        orientation
                );
                float previousMip1Coverage = 0.0F;
                float previousMip2Coverage = 0.0F;
                float previousMip3Coverage = 0.0F;

                for (int tier = 1; tier <= SnowyLeaves.MAX_TIER; tier++) {
                    int[] levelZero = overlays[tier - 1];
                    int[][] chain = SnowyLeafMipmapGenerator.generateMipChain(levelZero, 16, 16, 4);
                    helper.assertTrue(chain.length == 5, "expected 5 mip levels for maxMip=4");
                    helper.assertTrue(chain[0].length == 256, "mip 0 must be 16x16");
                    helper.assertTrue(chain[1].length == 64, "mip 1 must be 8x8");
                    helper.assertTrue(chain[2].length == 16, "mip 2 must be 4x4");
                    helper.assertTrue(chain[3].length == 4, "mip 3 must be 2x2");
                    helper.assertTrue(chain[4].length == 1, "mip 4 must be 1x1");

                    float levelZeroCoverage = opaqueCoverage(levelZero);
                    for (int mipLevel = 1; mipLevel <= 3; mipLevel++) {
                        int[] mipPixels = chain[mipLevel];
                        for (int pixelIndex = 0; pixelIndex < mipPixels.length; pixelIndex++) {
                            int pixel = mipPixels[pixelIndex];
                            int red = FastColor.ABGR32.red(pixel);
                            int green = FastColor.ABGR32.green(pixel);
                            int blue = FastColor.ABGR32.blue(pixel);
                            helper.assertTrue(
                                    red >= SnowyLeafTextureGenerator.SHADED_RED - 2
                                            && green >= SnowyLeafTextureGenerator.SHADED_GREEN - 2
                                            && blue >= SnowyLeafTextureGenerator.SHADED_BLUE - 2,
                                    "mip " + mipLevel + " pixel must stay bright vanilla snow-white, got ("
                                            + red + "," + green + "," + blue + ") for mask=" + maskIndex
                                            + " orient=" + orientation + " tier=" + tier);
                        }

                        float mipCoverage = opaqueCoverage(mipPixels);
                        helper.assertTrue(mipCoverage > 0.0F,
                                "mip " + mipLevel + " coverage must be non-zero for mask=" + maskIndex
                                        + " orient=" + orientation + " tier=" + tier);
                        float expectedStepTolerance = (1.0F / mipPixels.length) + 1.0e-5F;
                        helper.assertTrue(Math.abs(mipCoverage - levelZeroCoverage) <= expectedStepTolerance,
                                "mip " + mipLevel + " coverage drifted from level 0: level0=" + levelZeroCoverage
                                        + " mip=" + mipCoverage);
                    }

                    float mip1Coverage = opaqueCoverage(chain[1]);
                    float mip2Coverage = opaqueCoverage(chain[2]);
                    float mip3Coverage = opaqueCoverage(chain[3]);
                    if (tier > 1) {
                        helper.assertTrue(mip1Coverage >= previousMip1Coverage,
                                "mip 1 coverage must be monotonic across tiers: prev="
                                        + previousMip1Coverage + " cur=" + mip1Coverage
                                        + " orient=" + orientation + " tier=" + tier);
                        helper.assertTrue(mip2Coverage >= previousMip2Coverage,
                                "mip 2 coverage must be monotonic across tiers: prev="
                                        + previousMip2Coverage + " cur=" + mip2Coverage
                                        + " orient=" + orientation + " tier=" + tier);
                        helper.assertTrue(mip3Coverage >= previousMip3Coverage,
                                "mip 3 coverage must be monotonic across tiers: prev="
                                        + previousMip3Coverage + " cur=" + mip3Coverage
                                        + " orient=" + orientation + " tier=" + tier);
                    }
                    previousMip1Coverage = mip1Coverage;
                    previousMip2Coverage = mip2Coverage;
                    previousMip3Coverage = mip3Coverage;

                    int expectedOneByOneAlpha = levelZeroCoverage >= 0.35F ? 255 : 0;
                    helper.assertTrue(FastColor.ABGR32.alpha(chain[4][0]) == expectedOneByOneAlpha,
                            "1x1 mip alpha mismatch for level0 coverage " + levelZeroCoverage);
                }
            }
        }

        // Verify 32x32 mip dimensions and zero-snow mip chain behavior.
        int[] mask32 = buildSymmetricLeafMask(32, 32);
        int[] overlay32 = SnowyLeafTextureGenerator.generateSnowOverlay(
                mask32,
                32,
                32,
                JACK_PINE_LEAVES_ID,
                SnowyLeafOrientation.TOP,
                2
        );
        int[][] chain32 = SnowyLeafMipmapGenerator.generateMipChain(overlay32, 32, 32, 4);
        helper.assertTrue(chain32[1].length == 16 * 16, "32x32 mip 1 must be 16x16");
        helper.assertTrue(chain32[2].length == 8 * 8, "32x32 mip 2 must be 8x8");
        helper.assertTrue(opaqueCoverage(chain32[1]) > 0.0F, "32x32 mip 1 must preserve snow coverage");
        helper.assertTrue(opaqueCoverage(chain32[2]) > 0.0F, "32x32 mip 2 must preserve snow coverage");

        int[] emptyLevelZero = new int[16 * 16];
        Arrays.fill(emptyLevelZero, SnowyLeafTextureGenerator.TRANSPARENT_SNOW_PIXEL);
        int[][] emptyChain = SnowyLeafMipmapGenerator.generateMipChain(emptyLevelZero, 16, 16, 4);
        for (int mipLevel = 1; mipLevel <= 4; mipLevel++) {
            for (int pixel : emptyChain[mipLevel]) {
                helper.assertTrue(FastColor.ABGR32.alpha(pixel) == 0,
                        "empty mip level " + mipLevel + " must remain transparent");
                helper.assertTrue(FastColor.ABGR32.red(pixel) >= SnowyLeafTextureGenerator.SHADED_RED
                                && FastColor.ABGR32.green(pixel) >= SnowyLeafTextureGenerator.SHADED_GREEN
                                && FastColor.ABGR32.blue(pixel) >= SnowyLeafTextureGenerator.SHADED_BLUE,
                        "empty mip level " + mipLevel + " must carry mid-snow RGB");
            }
        }

        int[] sideOverlay = SnowyLeafTextureGenerator.generateSnowOverlay(
                masks[0],
                16,
                16,
                SPRUCE_LEAVES_ID,
                SnowyLeafOrientation.SIDE,
                3
        );
        int[] drapedOverlay = SnowyLeafTextureGenerator.generateDrapedSideOverlay(
                sideOverlay,
                masks[0],
                16,
                16,
                SPRUCE_LEAVES_ID,
                3
        );
        int[][] drapedChain = SnowyLeafMipmapGenerator.generateMipChain(drapedOverlay, 16, 16, 4);
        for (int mipLevel = 1; mipLevel <= 3; mipLevel++) {
            helper.assertTrue(opaqueCoverage(drapedChain[mipLevel]) > 0.0F,
                    "draped SIDE mip " + mipLevel + " must preserve snow coverage");
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_texture_ids_and_uv", timeoutTicks = 20)
    public static void spriteIdsOrientationAndQuadUvMathAreAccurate(GameTestHelper helper) {
        helper.assertTrue(SnowyLeafSpriteIds.GENERATED_SPRITES_PER_TEXTURE == 19,
                "expected 19 generated sprites per leaf texture");

        helper.assertTrue(
                SnowyLeafSpriteIds.opaqueBase(SPRUCE_LEAVES_ID)
                        .equals(new ResourceLocation("frostedheart", "snowy_leaves/minecraft/block/spruce_leaves/opaque")),
                "unexpected spruce opaque base sprite ID"
        );
        helper.assertTrue(
                SnowyLeafSpriteIds.frostedBase(JACK_PINE_LEAVES_ID, 2)
                        .equals(new ResourceLocation(
                                "frostedheart",
                                "snowy_leaves/frostedheart/block/tree/jack_pine_leaves/t2_frosted"
                        )),
                "unexpected jack pine tier-2 frosted base sprite ID"
        );
        helper.assertTrue(
                SnowyLeafSpriteIds.frostedOpaqueBase(JACK_PINE_LEAVES_ID, 3)
                        .equals(new ResourceLocation(
                                "frostedheart",
                                "snowy_leaves/frostedheart/block/tree/jack_pine_leaves/t3_frosted_opaque"
                        )),
                "unexpected jack pine tier-3 frosted opaque base sprite ID"
        );
        helper.assertTrue(
                SnowyLeafSpriteIds.drapedSideOverlay(SPRUCE_LEAVES_ID, 3)
                        .equals(new ResourceLocation(
                                "frostedheart",
                                "snowy_leaves/minecraft/block/spruce_leaves/t3_side_draped"
                        )),
                "unexpected spruce tier-3 draped side sprite ID"
        );
        helper.assertTrue(
                SnowyLeafSpriteIds.snowOverlay(JACK_PINE_LEAVES_ID, 2, SnowyLeafOrientation.SIDE)
                        .equals(new ResourceLocation(
                                "frostedheart",
                                "snowy_leaves/frostedheart/block/tree/jack_pine_leaves/t2_side"
                        )),
                "unexpected jack pine tier-2 side sprite ID"
        );
        helper.assertTrue(
                SnowyLeafSpriteIds.snowOverlay(CAUPONA_WALNUT_ID, 3, SnowyLeafOrientation.BOTTOM)
                        .equals(new ResourceLocation(
                                "frostedheart",
                                "snowy_leaves/caupona/block/walnut_leaves/t3_bottom"
                        )),
                "unexpected caupona tier-3 bottom sprite ID"
        );
        helper.assertTrue(
                SnowyLeafSpriteIds.isGeneratedSprite(
                        SnowyLeafSpriteIds.snowOverlay(SPRUCE_LEAVES_ID, 1, SnowyLeafOrientation.TOP)
                ),
                "generated snow overlay must be recognized by isGeneratedSprite"
        );
        helper.assertTrue(!SnowyLeafSpriteIds.isGeneratedSprite(SPRUCE_LEAVES_ID),
                "vanilla source sprite must not be treated as generated");

        helper.assertTrue(SnowyLeafOrientation.fromDirection(Direction.UP) == SnowyLeafOrientation.TOP,
                "UP must map to TOP");
        helper.assertTrue(SnowyLeafOrientation.fromDirection(Direction.DOWN) == SnowyLeafOrientation.BOTTOM,
                "DOWN must map to BOTTOM");
        helper.assertTrue(SnowyLeafOrientation.fromDirection(Direction.NORTH) == SnowyLeafOrientation.SIDE,
                "NORTH must map to SIDE");
        helper.assertTrue(SnowyLeafOrientation.fromDirection(Direction.EAST) == SnowyLeafOrientation.SIDE,
                "EAST must map to SIDE");

        assertFloatNear(helper, SnowyLeafQuadMath.remapUv(0.25F, 0.25F, 0.50F, 0.75F, 0.875F), 0.75F, 1.0e-6F,
                "remapUv min endpoint");
        assertFloatNear(helper, SnowyLeafQuadMath.remapUv(0.50F, 0.25F, 0.50F, 0.75F, 0.875F), 0.875F, 1.0e-6F,
                "remapUv max endpoint");
        assertFloatNear(helper, SnowyLeafQuadMath.remapUv(0.375F, 0.25F, 0.50F, 0.75F, 0.875F), 0.8125F, 1.0e-6F,
                "remapUv midpoint");
        assertFloatNear(helper, SnowyLeafQuadMath.remapUv(0.3125F, 0.25F, 0.50F, 0.75F, 0.875F), 0.78125F, 1.0e-6F,
                "remapUv quarter point");
        assertFloatNear(helper, SnowyLeafQuadMath.remapUv(0.25F, 0.25F, 0.25F, 0.60F, 0.80F), 0.60F, 1.0e-6F,
                "remapUv zero-span fallback");

        // Verify packed 4-vertex quad UV remapping (8 ints per vertex, UV at offset 4..5 like DefaultVertexFormat.BLOCK).
        int stride = 8;
        int uvOffset = 4;
        int[] vertices = new int[4 * stride];
        float[] sourceU = new float[] { 0.125F, 0.125F, 0.250F, 0.250F };
        float[] sourceV = new float[] { 0.500F, 0.750F, 0.750F, 0.500F };
        for (int vertexIndex = 0; vertexIndex < 4; vertexIndex++) {
            int base = vertexIndex * stride;
            vertices[base] = vertexIndex + 100;
            vertices[base + uvOffset] = Float.floatToRawIntBits(sourceU[vertexIndex]);
            vertices[base + uvOffset + 1] = Float.floatToRawIntBits(sourceV[vertexIndex]);
        }

        SnowyLeafQuadMath.remapQuadVerticesUv(
                vertices,
                stride,
                uvOffset,
                0.125F,
                0.250F,
                0.500F,
                0.750F,
                0.500F,
                0.625F,
                0.000F,
                0.125F
        );

        float[] expectedU = new float[] { 0.500F, 0.500F, 0.625F, 0.625F };
        float[] expectedV = new float[] { 0.000F, 0.125F, 0.125F, 0.000F };
        for (int vertexIndex = 0; vertexIndex < 4; vertexIndex++) {
            int base = vertexIndex * stride;
            helper.assertTrue(vertices[base] == vertexIndex + 100, "non-UV vertex data must remain untouched");
            assertFloatNear(helper, Float.intBitsToFloat(vertices[base + uvOffset]), expectedU[vertexIndex], 1.0e-6F,
                    "quad vertex U " + vertexIndex);
            assertFloatNear(helper, Float.intBitsToFloat(vertices[base + uvOffset + 1]), expectedV[vertexIndex], 1.0e-6F,
                    "quad vertex V " + vertexIndex);
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_texture_determinism", timeoutTicks = 20)
    public static void synthesisBatchAndMipmapsAreBitForBitDeterministic(GameTestHelper helper) {
        int[] source = buildSymmetricLeafMask(16, 16);

        int[][] batchOverlays = SnowyLeafTextureGenerator.generateSnowOverlays(
                source,
                16,
                16,
                SPRUCE_LEAVES_ID,
                SnowyLeafOrientation.SIDE
        );
        for (int tier = 1; tier <= SnowyLeaves.MAX_TIER; tier++) {
            int[] singleOverlay = SnowyLeafTextureGenerator.generateSnowOverlay(
                    source,
                    16,
                    16,
                    SPRUCE_LEAVES_ID,
                    SnowyLeafOrientation.SIDE,
                    tier
            );
            helper.assertTrue(Arrays.equals(batchOverlays[tier - 1], singleOverlay),
                    "batch and single-tier generation must match bit-for-bit at tier " + tier);
        }

        int[] firstOverlay = batchOverlays[1];
        int[] secondOverlay = SnowyLeafTextureGenerator.generateSnowOverlay(
                source,
                16,
                16,
                SPRUCE_LEAVES_ID,
                SnowyLeafOrientation.SIDE,
                2
        );
        helper.assertTrue(Arrays.equals(firstOverlay, secondOverlay),
                "repeated snow overlay generation must be bit-for-bit identical");

        int[] otherSpriteOverlay = SnowyLeafTextureGenerator.generateSnowOverlay(
                source,
                16,
                16,
                JACK_PINE_LEAVES_ID,
                SnowyLeafOrientation.SIDE,
                2
        );
        helper.assertTrue(!Arrays.equals(firstOverlay, otherSpriteOverlay),
                "distinct source sprite IDs should seed distinct snow patterns");

        int[][] firstChain = SnowyLeafMipmapGenerator.generateMipChain(firstOverlay, 16, 16, 4);
        int[][] secondChain = SnowyLeafMipmapGenerator.generateMipChain(secondOverlay, 16, 16, 4);
        for (int mipLevel = 0; mipLevel <= 4; mipLevel++) {
            helper.assertTrue(Arrays.equals(firstChain[mipLevel], secondChain[mipLevel]),
                    "mip level " + mipLevel + " must be bit-for-bit deterministic");
        }

        int[] firstOpaque = SnowyLeafTextureGenerator.generateOpaqueBase(source, 16, 16);
        int[] secondOpaque = SnowyLeafTextureGenerator.generateOpaqueBase(source, 16, 16);
        helper.assertTrue(Arrays.equals(firstOpaque, secondOpaque),
                "opaque base generation must be bit-for-bit deterministic");

        int[] firstDraped = SnowyLeafTextureGenerator.generateDrapedSideOverlay(
                firstOverlay,
                source,
                16,
                16,
                SPRUCE_LEAVES_ID,
                2
        );
        int[] secondDraped = SnowyLeafTextureGenerator.generateDrapedSideOverlay(
                secondOverlay,
                source,
                16,
                16,
                SPRUCE_LEAVES_ID,
                2
        );
        helper.assertTrue(Arrays.equals(firstDraped, secondDraped),
                "draped SIDE overlay generation must be bit-for-bit deterministic");

        int[] firstFrosted = SnowyLeafTextureGenerator.generateFrostedBase(source, 16, 16, 2, false);
        int[] secondFrosted = SnowyLeafTextureGenerator.generateFrostedBase(source, 16, 16, 2, false);
        helper.assertTrue(Arrays.equals(firstFrosted, secondFrosted),
                "frosted base generation must be bit-for-bit deterministic");

        helper.succeed();
    }

    private static void verifyMaskInvariants(
            GameTestHelper helper,
            int width,
            int height,
            int[] source,
            ResourceLocation spriteId,
            boolean allowFullyOpaque
    ) {
        int opaqueSourceCount = countOpaquePixels(source);
        if (allowFullyOpaque) {
            helper.assertTrue(opaqueSourceCount == source.length,
                    "fully opaque test mask must have zero transparent holes");
        } else {
            helper.assertTrue(opaqueSourceCount > 0 && opaqueSourceCount < source.length,
                    "synthetic test mask must contain both opaque leaves and transparent holes");
        }

        int scaleX = Math.max(1, width / 16);
        int scaleY = Math.max(1, height / 16);

        for (SnowyLeafOrientation orientation : SnowyLeafOrientation.values()) {
            int[][] tiers = SnowyLeafTextureGenerator.generateSnowOverlays(source, width, height, spriteId, orientation);

            for (int tierIndex = 0; tierIndex < tiers.length; tierIndex++) {
                int tier = tierIndex + 1;
                int[] overlay = tiers[tierIndex];
                int opaqueSnowyCount = 0;
                boolean bridgingAllowed = tier >= 2 && orientation != SnowyLeafOrientation.BOTTOM;

                for (int index = 0; index < overlay.length; index++) {
                    int sourceAlpha = FastColor.ABGR32.alpha(source[index]);
                    int snowPixel = overlay[index];
                    int snowAlpha = FastColor.ABGR32.alpha(snowPixel);

                    if (sourceAlpha < SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                        if (!bridgingAllowed) {
                            helper.assertTrue(snowAlpha == 0,
                                    "transparent leaf hole at " + index + " must never receive snow (orient="
                                            + orientation + " tier=" + tier + ")");
                        } else if (snowAlpha >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                            int x = index % width;
                            int y = index / width;
                            int opaqueSnowNeighbors = countOpaqueSnowNeighbors(
                                    source,
                                    overlay,
                                    width,
                                    height,
                                    x,
                                    y,
                                    scaleX,
                                    scaleY
                            );
                            helper.assertTrue(opaqueSnowNeighbors >= 3,
                                    "bridged transparent hole at (" + x + "," + y + ") must be enclosed by >= 3"
                                            + " opaque snowy neighbors, found " + opaqueSnowNeighbors);
                        }
                    }

                    if (snowAlpha >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                        assertSnowPalettePixel(helper, snowPixel);
                        if (sourceAlpha >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                            opaqueSnowyCount++;
                        }
                    } else {
                        helper.assertTrue(snowPixel == SnowyLeafTextureGenerator.TRANSPARENT_SNOW_PIXEL,
                                "non-snowy pixel must carry alpha 0 and mid-snow RGB");
                    }
                }

                int expectedCount = (int) Math.round(opaqueSourceCount * (double) orientation.targetCoverage(tier));
                helper.assertTrue(Math.abs(opaqueSnowyCount - expectedCount) <= 1,
                        "coverage mismatch for " + width + "x" + height + " " + orientation + " tier " + tier
                                + ": expected " + expectedCount + ", got " + opaqueSnowyCount);
            }

            // Strict monotonic subset: tier 1 subset tier 2 subset tier 3.
            for (int index = 0; index < source.length; index++) {
                boolean snow1 = FastColor.ABGR32.alpha(tiers[0][index])
                        >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD;
                boolean snow2 = FastColor.ABGR32.alpha(tiers[1][index])
                        >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD;
                boolean snow3 = FastColor.ABGR32.alpha(tiers[2][index])
                        >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD;
                if (snow1) {
                    helper.assertTrue(snow2, "tier 1 snowy pixel at " + index + " must remain snowy in tier 2");
                }
                if (snow2) {
                    helper.assertTrue(snow3, "tier 2 snowy pixel at " + index + " must remain snowy in tier 3");
                }
            }
        }
    }

    private static void assertSnowPalettePixel(GameTestHelper helper, int snowPixel) {
        int snowAlpha = FastColor.ABGR32.alpha(snowPixel);
        helper.assertTrue(snowAlpha == 255, "snowy pixel must have alpha 255");
        int red = FastColor.ABGR32.red(snowPixel);
        int green = FastColor.ABGR32.green(snowPixel);
        int blue = FastColor.ABGR32.blue(snowPixel);
        helper.assertTrue(
                red >= SnowyLeafTextureGenerator.SHADED_RED
                        && red <= SnowyLeafTextureGenerator.CREST_RED
                        && green >= SnowyLeafTextureGenerator.SHADED_GREEN
                        && green <= SnowyLeafTextureGenerator.CREST_GREEN
                        && blue >= SnowyLeafTextureGenerator.SHADED_BLUE
                        && blue <= SnowyLeafTextureGenerator.CREST_BLUE,
                "snowy pixel RGB out of vanilla snow palette bounds: ("
                        + red + "," + green + "," + blue + ")"
        );
    }

    private static void assertSnowBlotchHasShadingVariation(GameTestHelper helper, int[] overlay, String label) {
        int minRed = 255;
        int maxRed = 0;
        int snowyCount = 0;
        for (int pixel : overlay) {
            if (FastColor.ABGR32.alpha(pixel) >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                int red = FastColor.ABGR32.red(pixel);
                if (red < minRed) {
                    minRed = red;
                }
                if (red > maxRed) {
                    maxRed = red;
                }
                snowyCount++;
            }
        }
        helper.assertTrue(snowyCount > 0, label + " must contain snowy pixels");
        helper.assertTrue(maxRed - minRed >= 45,
                label + " snow blotches must show rounded shading variation, got red span "
                        + minRed + ".." + maxRed);
    }

    private static int countOpaqueSnowNeighbors(
            int[] source,
            int[] overlay,
            int width,
            int height,
            int x,
            int y,
            int scaleX,
            int scaleY
    ) {
        int count = 0;
        int[] neighborIndices = new int[] {
                (Math.floorMod(y - scaleY, height) * width) + x,
                (Math.floorMod(y + scaleY, height) * width) + x,
                (y * width) + Math.floorMod(x - scaleX, width),
                (y * width) + Math.floorMod(x + scaleX, width)
        };
        for (int neighbor : neighborIndices) {
            if (FastColor.ABGR32.alpha(source[neighbor]) >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD
                    && FastColor.ABGR32.alpha(overlay[neighbor]) >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                count++;
            }
        }
        return count;
    }

    private static int rgbSpread(int rgb) {
        int red = (rgb >> 16) & 255;
        int green = (rgb >> 8) & 255;
        int blue = rgb & 255;
        int maximum = Math.max(red, Math.max(green, blue));
        int minimum = Math.min(red, Math.min(green, blue));
        return maximum - minimum;
    }

    private static int[] buildFullyOpaqueLeafMask(int width, int height) {
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                int shade = 70 + (((x * 23) + (y * 31)) % 110);
                int green = Math.min(255, shade + 35);
                pixels[rowOffset + x] = SnowyLeafTextureGenerator.packAbgr(255, shade, green, shade - 8);
            }
        }
        return pixels;
    }

    private static int[] buildSymmetricLeafMask(int width, int height) {
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            int mirroredY = Math.min(y, height - 1 - y);
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                int mirroredX = Math.min(x, width - 1 - x);
                int scaledX = (mirroredX * 16) / width;
                int scaledY = (mirroredY * 16) / height;

                boolean isHole = ((scaledX + scaledY) % 4 == 0) && ((scaledX % 2 == 0) || (scaledY % 2 == 0));
                int alpha;
                if (isHole) {
                    alpha = ((scaledX + scaledY) % 8 == 0) ? 127 : 0;
                } else {
                    alpha = 255;
                }
                int shade = 90 + (((scaledX * 17) + (scaledY * 29)) % 95);
                int green = Math.min(255, shade + 24);
                pixels[rowOffset + x] = SnowyLeafTextureGenerator.packAbgr(alpha, shade, green, shade - 10);
            }
        }
        return pixels;
    }

    private static int[] buildFoliageClusterMask(int width, int height) {
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                int pattern = ((x * 37) ^ (y * 73) ^ ((x + y) * 19)) & 15;
                boolean isHole = pattern < 4;
                int alpha = isHole ? 0 : 255;
                int luminance = 70 + ((pattern * 11) % 110);
                pixels[rowOffset + x] = SnowyLeafTextureGenerator.packAbgr(alpha, luminance, luminance, luminance);
            }
        }
        return pixels;
    }

    private static int[] buildSparseLeafMask(int width, int height) {
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                boolean isOpaque = ((x + y) & 1) == 0;
                int alpha = isOpaque ? 255 : 0;
                int shade = 100 + (((x * 13) + (y * 19)) % 80);
                pixels[rowOffset + x] = SnowyLeafTextureGenerator.packAbgr(alpha, shade, shade + 20, shade);
            }
        }
        return pixels;
    }

    private static int countOpaquePixels(int[] pixels) {
        int count = 0;
        for (int pixel : pixels) {
            if (FastColor.ABGR32.alpha(pixel) >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                count++;
            }
        }
        return count;
    }

    private static float opaqueCoverage(int[] pixels) {
        if (pixels.length == 0) {
            return 0.0F;
        }
        return countOpaquePixels(pixels) / (float) pixels.length;
    }

    private static void assertFloatNear(
            GameTestHelper helper,
            float actual,
            float expected,
            float tolerance,
            String label
    ) {
        helper.assertTrue(Math.abs(actual - expected) <= tolerance,
                label + ": expected " + expected + ", got " + actual);
    }
}
