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
import com.mojang.serialization.Codec;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeaves;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafOrientation;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafSpriteIds;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafTextureGenerator;
import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.client.renderer.texture.atlas.sources.LazyLoadedImage;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Programmatic {@link SpriteSource} appended to the blocks atlas loader to synthesize Fast-mode opaque bases
 * and multi-tier snow overlay sprites for every discovered {@link net.minecraft.world.level.block.LeavesBlock} texture.
 */
@OnlyIn(Dist.CLIENT)
public final class SnowyLeafSpriteSource implements SpriteSource {
    public static final ResourceLocation BLOCKS_ATLAS_INFO = new ResourceLocation("blocks");
    public static final SnowyLeafSpriteSource INSTANCE = new SnowyLeafSpriteSource();

    private static final SpriteSourceType TYPE = new SpriteSourceType(Codec.unit(INSTANCE));

    private SnowyLeafSpriteSource() {
    }

    @Override
    public void run(ResourceManager resourceManager, Output output) {
        Set<ResourceLocation> leafTextures = SnowyLeafTextureDiscovery.discoverLeafTextures(resourceManager);
        int registeredTextures = 0;

        for (ResourceLocation sourceTextureId : leafTextures) {
            ResourceLocation textureFile = TEXTURE_ID_CONVERTER.idToFile(sourceTextureId);
            Optional<Resource> resource = resourceManager.getResource(textureFile);
            if (resource.isEmpty()) {
                continue;
            }

            LazyLoadedImage lazyImage = new LazyLoadedImage(
                    textureFile,
                    resource.get(),
                    SnowyLeafSpriteIds.GENERATED_SPRITES_PER_TEXTURE
            );
            SharedLeafTexture sharedTexture = new SharedLeafTexture(sourceTextureId, resource.get(), lazyImage);

            ResourceLocation opaqueId = SnowyLeafSpriteIds.opaqueBase(sourceTextureId);
            output.add(opaqueId, new OpaqueBaseSpriteSupplier(sharedTexture, opaqueId));

            for (int tier = 1; tier <= SnowyLeaves.MAX_TIER; tier++) {
                ResourceLocation frostedId = SnowyLeafSpriteIds.frostedBase(sourceTextureId, tier);
                output.add(frostedId, new FrostedBaseSpriteSupplier(sharedTexture, frostedId, tier, false));

                ResourceLocation frostedOpaqueId = SnowyLeafSpriteIds.frostedOpaqueBase(sourceTextureId, tier);
                output.add(frostedOpaqueId, new FrostedBaseSpriteSupplier(sharedTexture, frostedOpaqueId, tier, true));
            }

            for (SnowyLeafOrientation orientation : SnowyLeafOrientation.values()) {
                for (int tier = 1; tier <= SnowyLeaves.MAX_TIER; tier++) {
                    ResourceLocation overlayId = SnowyLeafSpriteIds.snowOverlay(sourceTextureId, tier, orientation);
                    output.add(overlayId, new SnowOverlaySpriteSupplier(sharedTexture, overlayId, orientation, tier));
                }
            }

            for (int tier = 1; tier <= SnowyLeaves.MAX_TIER; tier++) {
                ResourceLocation drapedId = SnowyLeafSpriteIds.drapedSideOverlay(sourceTextureId, tier);
                output.add(drapedId, new DrapedSideOverlaySpriteSupplier(sharedTexture, drapedId, tier));
            }
            registeredTextures++;
        }

        FHMain.LOGGER.debug(
                "Registered snowy leaf procedural sprites for {} leaf textures ({} sprites)",
                registeredTextures,
                registeredTextures * SnowyLeafSpriteIds.GENERATED_SPRITES_PER_TEXTURE
        );
    }

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }

    private record DecodedFrame(int[] pixels, int width, int height) {
    }

    private static final class SharedLeafTexture {
        private final ResourceLocation sourceTextureId;
        private final Resource resource;
        private final LazyLoadedImage lazyImage;
        private final int[][][] overlaysByOrientation = new int[SnowyLeafOrientation.values().length][][];
        private DecodedFrame decodedFrame;
        private boolean loadFailed;

        private SharedLeafTexture(
                ResourceLocation sourceTextureId,
                Resource resource,
                LazyLoadedImage lazyImage
        ) {
            this.sourceTextureId = sourceTextureId;
            this.resource = resource;
            this.lazyImage = lazyImage;
        }

        @Nullable
        private synchronized DecodedFrame getDecodedFrame() {
            if (this.decodedFrame != null) {
                return this.decodedFrame;
            }
            if (this.loadFailed) {
                return null;
            }
            try {
                NativeImage image = this.lazyImage.get();
                FrameSize frameSize = readFrameSize(this.resource, image.getWidth(), image.getHeight());
                int frameWidth = frameSize.width();
                int frameHeight = frameSize.height();
                int[] pixels;
                if (frameWidth == image.getWidth() && frameHeight == image.getHeight()) {
                    pixels = image.getPixelsRGBA();
                } else {
                    pixels = new int[frameWidth * frameHeight];
                    for (int y = 0; y < frameHeight; y++) {
                        int rowOffset = y * frameWidth;
                        for (int x = 0; x < frameWidth; x++) {
                            pixels[rowOffset + x] = image.getPixelRGBA(x, y);
                        }
                    }
                }
                this.decodedFrame = new DecodedFrame(pixels, frameWidth, frameHeight);
                return this.decodedFrame;
            } catch (IOException | IllegalArgumentException exception) {
                this.loadFailed = true;
                FHMain.LOGGER.warn(
                        "Failed to load leaf texture {} for snowy leaf synthesis",
                        this.sourceTextureId,
                        exception
                );
                return null;
            }
        }

        @Nullable
        private synchronized int[] getOverlayPixels(SnowyLeafOrientation orientation, int tier) {
            DecodedFrame frame = getDecodedFrame();
            if (frame == null) {
                return null;
            }
            int orientationIndex = orientation.ordinal();
            int[][] cachedTiers = this.overlaysByOrientation[orientationIndex];
            if (cachedTiers == null) {
                cachedTiers = SnowyLeafTextureGenerator.generateSnowOverlays(
                        frame.pixels(),
                        frame.width(),
                        frame.height(),
                        this.sourceTextureId,
                        orientation
                );
                this.overlaysByOrientation[orientationIndex] = cachedTiers;
            }
            int tierIndex = tier - 1;
            if (tierIndex < 0 || tierIndex >= cachedTiers.length) {
                return null;
            }
            return cachedTiers[tierIndex];
        }

        @Nullable
        private synchronized int[] getDrapedSideOverlayPixels(int tier) {
            DecodedFrame frame = getDecodedFrame();
            if (frame == null) {
                return null;
            }
            int[] sideOverlay = getOverlayPixels(SnowyLeafOrientation.SIDE, tier);
            if (sideOverlay == null) {
                return null;
            }
            return SnowyLeafTextureGenerator.generateDrapedSideOverlay(
                    sideOverlay,
                    frame.pixels(),
                    frame.width(),
                    frame.height(),
                    this.sourceTextureId,
                    tier
            );
        }

        private void release() {
            this.lazyImage.release();
        }

        private static FrameSize readFrameSize(Resource resource, int imageWidth, int imageHeight) {
            try {
                AnimationMetadataSection animation = resource.metadata()
                        .getSection(AnimationMetadataSection.SERIALIZER)
                        .orElse(AnimationMetadataSection.EMPTY);
                FrameSize frameSize = animation.calculateFrameSize(imageWidth, imageHeight);
                if (frameSize.width() > 0
                        && frameSize.height() > 0
                        && frameSize.width() <= imageWidth
                        && frameSize.height() <= imageHeight) {
                    return frameSize;
                }
            } catch (Exception ignored) {
                return new FrameSize(imageWidth, imageHeight);
            }
            return new FrameSize(imageWidth, imageHeight);
        }
    }

    private static final class OpaqueBaseSpriteSupplier implements SpriteSupplier {
        private final SharedLeafTexture sharedTexture;
        private final ResourceLocation spriteId;
        private final AtomicBoolean released = new AtomicBoolean(false);

        private OpaqueBaseSpriteSupplier(SharedLeafTexture sharedTexture, ResourceLocation spriteId) {
            this.sharedTexture = sharedTexture;
            this.spriteId = spriteId;
        }

        @Override
        @Nullable
        public SpriteContents get() {
            try {
                DecodedFrame frame = this.sharedTexture.getDecodedFrame();
                if (frame == null) {
                    return null;
                }
                int[] opaquePixels = SnowyLeafTextureGenerator.generateOpaqueBase(
                        frame.pixels(),
                        frame.width(),
                        frame.height()
                );
                NativeImage image = SnowSpriteContents.createImageFromPixels(opaquePixels, frame.width(), frame.height());
                return new SpriteContents(
                        this.spriteId,
                        new FrameSize(frame.width(), frame.height()),
                        image,
                        AnimationMetadataSection.EMPTY,
                        null
                );
            } finally {
                releaseOnce();
            }
        }

        @Override
        public void discard() {
            releaseOnce();
        }

        private void releaseOnce() {
            if (this.released.compareAndSet(false, true)) {
                this.sharedTexture.release();
            }
        }
    }

    private static final class SnowOverlaySpriteSupplier implements SpriteSupplier {
        private final SharedLeafTexture sharedTexture;
        private final ResourceLocation spriteId;
        private final SnowyLeafOrientation orientation;
        private final int tier;
        private final AtomicBoolean released = new AtomicBoolean(false);

        private SnowOverlaySpriteSupplier(
                SharedLeafTexture sharedTexture,
                ResourceLocation spriteId,
                SnowyLeafOrientation orientation,
                int tier
        ) {
            this.sharedTexture = sharedTexture;
            this.spriteId = spriteId;
            this.orientation = orientation;
            this.tier = tier;
        }

        @Override
        @Nullable
        public SpriteContents get() {
            try {
                DecodedFrame frame = this.sharedTexture.getDecodedFrame();
                if (frame == null) {
                    return null;
                }
                int[] overlayPixels = this.sharedTexture.getOverlayPixels(this.orientation, this.tier);
                if (overlayPixels == null) {
                    return null;
                }
                NativeImage image = SnowSpriteContents.createImageFromPixels(
                        overlayPixels,
                        frame.width(),
                        frame.height()
                );
                return new SnowSpriteContents(
                        this.spriteId,
                        new FrameSize(frame.width(), frame.height()),
                        image
                );
            } finally {
                releaseOnce();
            }
        }

        @Override
        public void discard() {
            releaseOnce();
        }

        private void releaseOnce() {
            if (this.released.compareAndSet(false, true)) {
                this.sharedTexture.release();
            }
        }
    }

    private static final class FrostedBaseSpriteSupplier implements SpriteSupplier {
        private final SharedLeafTexture sharedTexture;
        private final ResourceLocation spriteId;
        private final int tier;
        private final boolean forceOpaque;
        private final AtomicBoolean released = new AtomicBoolean(false);

        private FrostedBaseSpriteSupplier(
                SharedLeafTexture sharedTexture,
                ResourceLocation spriteId,
                int tier,
                boolean forceOpaque
        ) {
            this.sharedTexture = sharedTexture;
            this.spriteId = spriteId;
            this.tier = tier;
            this.forceOpaque = forceOpaque;
        }

        @Override
        @Nullable
        public SpriteContents get() {
            try {
                DecodedFrame frame = this.sharedTexture.getDecodedFrame();
                if (frame == null) {
                    return null;
                }
                int[] frostedPixels = SnowyLeafTextureGenerator.generateFrostedBase(
                        frame.pixels(),
                        frame.width(),
                        frame.height(),
                        this.tier,
                        this.forceOpaque
                );
                NativeImage image = SnowSpriteContents.createImageFromPixels(
                        frostedPixels,
                        frame.width(),
                        frame.height()
                );
                return new SpriteContents(
                        this.spriteId,
                        new FrameSize(frame.width(), frame.height()),
                        image,
                        AnimationMetadataSection.EMPTY,
                        null
                );
            } finally {
                releaseOnce();
            }
        }

        @Override
        public void discard() {
            releaseOnce();
        }

        private void releaseOnce() {
            if (this.released.compareAndSet(false, true)) {
                this.sharedTexture.release();
            }
        }
    }

    private static final class DrapedSideOverlaySpriteSupplier implements SpriteSupplier {
        private final SharedLeafTexture sharedTexture;
        private final ResourceLocation spriteId;
        private final int tier;
        private final AtomicBoolean released = new AtomicBoolean(false);

        private DrapedSideOverlaySpriteSupplier(
                SharedLeafTexture sharedTexture,
                ResourceLocation spriteId,
                int tier
        ) {
            this.sharedTexture = sharedTexture;
            this.spriteId = spriteId;
            this.tier = tier;
        }

        @Override
        @Nullable
        public SpriteContents get() {
            try {
                DecodedFrame frame = this.sharedTexture.getDecodedFrame();
                if (frame == null) {
                    return null;
                }
                int[] drapedPixels = this.sharedTexture.getDrapedSideOverlayPixels(this.tier);
                if (drapedPixels == null) {
                    return null;
                }
                NativeImage image = SnowSpriteContents.createImageFromPixels(
                        drapedPixels,
                        frame.width(),
                        frame.height()
                );
                return new SnowSpriteContents(
                        this.spriteId,
                        new FrameSize(frame.width(), frame.height()),
                        image
                );
            } finally {
                releaseOnce();
            }
        }

        @Override
        public void discard() {
            releaseOnce();
        }

        private void releaseOnce() {
            if (this.released.compareAndSet(false, true)) {
                this.sharedTexture.release();
            }
        }
    }
}
