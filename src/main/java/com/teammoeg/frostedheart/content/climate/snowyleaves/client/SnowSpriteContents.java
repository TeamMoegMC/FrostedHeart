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

package com.teammoeg.frostedheart.content.climate.snowyleaves.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafMipmapGenerator;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * {@link SpriteContents} subclass for synthesized snow overlay sprites that builds coverage-preserving mipmaps
 * via {@link SnowyLeafMipmapGenerator} instead of vanilla or Embeddium alpha-averaging mipmap generators.
 */
@OnlyIn(Dist.CLIENT)
public class SnowSpriteContents extends SpriteContents {
    public SnowSpriteContents(ResourceLocation name, FrameSize frameSize, NativeImage originalImage) {
        super(name, frameSize, originalImage, AnimationMetadataSection.EMPTY, null);
    }

    @Override
    public void increaseMipLevel(int mipLevel) {
        if (mipLevel + 1 <= this.byMipLevel.length) {
            return;
        }
        NativeImage baseImage = this.byMipLevel[0];
        int width = baseImage.getWidth();
        int height = baseImage.getHeight();
        int[] basePixels = baseImage.getPixelsRGBA();
        int[][] mipChain = SnowyLeafMipmapGenerator.generateMipChain(basePixels, width, height, mipLevel);

        NativeImage[] levels = new NativeImage[mipLevel + 1];
        System.arraycopy(this.byMipLevel, 0, levels, 0, this.byMipLevel.length);
        int firstNewLevel = this.byMipLevel.length;
        try {
            for (int level = firstNewLevel; level <= mipLevel; level++) {
                int mipWidth = SnowyLeafMipmapGenerator.mipDimension(width, level);
                int mipHeight = SnowyLeafMipmapGenerator.mipDimension(height, level);
                NativeImage mipImage = createImageFromPixels(mipChain[level], mipWidth, mipHeight);
                levels[level] = mipImage;
            }
            this.byMipLevel = levels;
        } catch (Throwable throwable) {
            for (int level = firstNewLevel; level <= mipLevel; level++) {
                if (levels[level] != null) {
                    levels[level].close();
                }
            }
            throw throwable;
        }
    }

    /**
     * Copies a row-major ABGR32 pixel array into a freshly allocated {@link NativeImage}.
     */
    static NativeImage createImageFromPixels(int[] pixels, int width, int height) {
        NativeImage image = new NativeImage(width, height, false);
        try {
            for (int y = 0; y < height; y++) {
                int rowOffset = y * width;
                for (int x = 0; x < width; x++) {
                    image.setPixelRGBA(x, y, pixels[rowOffset + x]);
                }
            }
            return image;
        } catch (Throwable throwable) {
            image.close();
            throw throwable;
        }
    }
}
