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
        verifyMaskInvariants(helper, 16, 16, buildSymmetricLeafMask(16, 16), SPRUCE_LEAVES_ID);
        verifyMaskInvariants(helper, 32, 32, buildSymmetricLeafMask(32, 32), JACK_PINE_LEAVES_ID);
        verifyMaskInvariants(helper, 16, 16, buildFoliageClusterMask(16, 16), OAK_LEAVES_ID);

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

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_texture_gradient", timeoutTicks = 20)
    public static void sideOrientationHasSmoothGradientAndBlendedSeams(GameTestHelper helper) {
        ResourceLocation[] spriteIds = new ResourceLocation[] {
                SPRUCE_LEAVES_ID,
                OAK_LEAVES_ID,
                JACK_PINE_LEAVES_ID,
                CAUPONA_WALNUT_ID
        };

        int[] symmetric16 = buildSymmetricLeafMask(16, 16);
        int[] symmetric32 = buildSymmetricLeafMask(32, 32);
        int[] foliage16 = buildFoliageClusterMask(16, 16);

        for (ResourceLocation spriteId : spriteIds) {
            for (int tier = 1; tier <= SnowyLeaves.MAX_TIER; tier++) {
                assertTopHeavierThanBottom(helper, symmetric16, 16, 16, spriteId, tier);
                assertTopHeavierThanBottom(helper, symmetric32, 32, 32, spriteId, tier);
            }
            assertStackedSideSeamsBlend(helper, symmetric16, 16, 16, spriteId);
            assertStackedSideSeamsBlend(helper, foliage16, 16, 16, spriteId);
            assertStackedSideSeamsBlend(helper, symmetric32, 32, 32, spriteId);
        }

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
                            helper.assertTrue(red >= 200 && green >= 200 && blue >= 200,
                                    "mip " + mipLevel + " pixel must stay bright cool-white (RGB >= 200), got ("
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
                helper.assertTrue(FastColor.ABGR32.red(pixel) >= 200
                                && FastColor.ABGR32.green(pixel) >= 200
                                && FastColor.ABGR32.blue(pixel) >= 200,
                        "empty mip level " + mipLevel + " must carry mid-snow RGB");
            }
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_texture_ids_and_uv", timeoutTicks = 20)
    public static void spriteIdsOrientationAndQuadUvMathAreAccurate(GameTestHelper helper) {
        helper.assertTrue(SnowyLeafSpriteIds.GENERATED_SPRITES_PER_TEXTURE == 10,
                "expected 10 generated sprites per leaf texture");

        helper.assertTrue(
                SnowyLeafSpriteIds.opaqueBase(SPRUCE_LEAVES_ID)
                        .equals(new ResourceLocation("frostedheart", "snowy_leaves/minecraft/block/spruce_leaves/opaque")),
                "unexpected spruce opaque base sprite ID"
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

        helper.succeed();
    }

    private static void verifyMaskInvariants(
            GameTestHelper helper,
            int width,
            int height,
            int[] source,
            ResourceLocation spriteId
    ) {
        int opaqueSourceCount = countOpaquePixels(source);
        helper.assertTrue(opaqueSourceCount > 0 && opaqueSourceCount < source.length,
                "synthetic test mask must contain both opaque leaves and transparent holes");

        for (SnowyLeafOrientation orientation : SnowyLeafOrientation.values()) {
            int[][] tiers = SnowyLeafTextureGenerator.generateSnowOverlays(source, width, height, spriteId, orientation);

            for (int tierIndex = 0; tierIndex < tiers.length; tierIndex++) {
                int tier = tierIndex + 1;
                int[] overlay = tiers[tierIndex];
                int snowyCount = 0;

                for (int index = 0; index < overlay.length; index++) {
                    int sourceAlpha = FastColor.ABGR32.alpha(source[index]);
                    int snowPixel = overlay[index];
                    int snowAlpha = FastColor.ABGR32.alpha(snowPixel);

                    if (sourceAlpha < SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                        helper.assertTrue(snowAlpha == 0,
                                "transparent leaf hole at " + index + " must never receive snow (orient="
                                        + orientation + " tier=" + tier + ")");
                    }

                    if (snowAlpha >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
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
                                "snowy pixel RGB out of cool-white palette bounds: ("
                                        + red + "," + green + "," + blue + ")"
                        );
                        snowyCount++;
                    } else {
                        helper.assertTrue(snowPixel == SnowyLeafTextureGenerator.TRANSPARENT_SNOW_PIXEL,
                                "non-snowy pixel must carry alpha 0 and mid-snow RGB");
                    }
                }

                int expectedCount = (int) Math.round(opaqueSourceCount * (double) orientation.targetCoverage(tier));
                helper.assertTrue(Math.abs(snowyCount - expectedCount) <= 1,
                        "coverage mismatch for " + width + "x" + height + " " + orientation + " tier " + tier
                                + ": expected " + expectedCount + ", got " + snowyCount);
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

    private static void assertTopHeavierThanBottom(
            GameTestHelper helper,
            int[] source,
            int width,
            int height,
            ResourceLocation spriteId,
            int tier
    ) {
        int[] overlay = SnowyLeafTextureGenerator.generateSnowOverlay(
                source,
                width,
                height,
                spriteId,
                SnowyLeafOrientation.SIDE,
                tier
        );
        int halfHeight = height / 2;
        double topDensity = rowBandDensity(source, overlay, width, 0, halfHeight - 1);
        double bottomDensity = rowBandDensity(source, overlay, width, halfHeight, height - 1);
        helper.assertTrue(topDensity > bottomDensity,
                "SIDE top-half snow density (" + topDensity + ") must strictly exceed bottom-half density ("
                        + bottomDensity + ") for " + spriteId + " " + width + "x" + height + " tier " + tier);
    }

    private static void assertStackedSideSeamsBlend(
            GameTestHelper helper,
            int[] source,
            int width,
            int height,
            ResourceLocation spriteId
    ) {
        int[][] tiers = SnowyLeafTextureGenerator.generateSnowOverlays(
                source,
                width,
                height,
                spriteId,
                SnowyLeafOrientation.SIDE
        );
        int quarterHeight = height / 4;
        double tier3Bottom = rowBandDensity(source, tiers[2], width, height - quarterHeight, height - 1);
        double tier2Top = rowBandDensity(source, tiers[1], width, 0, quarterHeight - 1);
        double tier2Bottom = rowBandDensity(source, tiers[1], width, height - quarterHeight, height - 1);
        double tier1Top = rowBandDensity(source, tiers[0], width, 0, quarterHeight - 1);

        helper.assertTrue(Math.abs(tier3Bottom - tier2Top) <= 0.22,
                "SIDE seam 3->2 jump too large for " + spriteId + " " + width + "x" + height
                        + ": t3Bottom=" + tier3Bottom + ", t2Top=" + tier2Top);
        helper.assertTrue(Math.abs(tier2Bottom - tier1Top) <= 0.22,
                "SIDE seam 2->1 jump too large for " + spriteId + " " + width + "x" + height
                        + ": t2Bottom=" + tier2Bottom + ", t1Top=" + tier1Top);
        helper.assertTrue(tier2Bottom >= 0.20,
                "SIDE tier 2 bottom quarter must retain snow instead of forming a hard stripe for "
                        + spriteId + ": t2Bottom=" + tier2Bottom);
    }

    private static double rowBandDensity(int[] source, int[] overlay, int width, int firstRow, int lastRow) {
        int opaqueCount = 0;
        int snowyCount = 0;
        for (int y = firstRow; y <= lastRow; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                int index = rowOffset + x;
                if (FastColor.ABGR32.alpha(source[index]) >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                    opaqueCount++;
                }
                if (FastColor.ABGR32.alpha(overlay[index]) >= SnowyLeafTextureGenerator.OPAQUE_ALPHA_THRESHOLD) {
                    snowyCount++;
                }
            }
        }
        return opaqueCount == 0 ? 0.0 : snowyCount / (double) opaqueCount;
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
