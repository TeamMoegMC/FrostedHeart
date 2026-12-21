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

package com.teammoeg.frostedheart.content.scenario.client.gui.layered.gl;

import java.io.IOException;

import com.mojang.blaze3d.systems.RenderSystem;
import com.teammoeg.chorda.client.ui.CGuiHelper;
import com.teammoeg.chorda.math.Rect;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.RenderParams;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;

/** A layer-owned texture. Source coordinates are image pixels, destinations are canvas units. */
public final class GLImageContent extends GLLayerContent {
	private final LayerTexture texture;
	private final Rect destination, source;
	private final float opacity;
	private int version = -1;

	public GLImageContent(ResourceLocation image, Rect destination, Rect source, int z, float opacity) {
		super(z);
		this.texture = new LayerTexture(image);
		this.destination = destination;
		this.source = source;
		this.opacity = Mth.clamp(opacity, 0, 1);
	}

	@Override
	protected void renderContents(RenderParams params) {
		if (opacity <= 0) return;
		if (version != resourceVersion) {
			texture.reload();
			version = resourceVersion;
		}
		if (texture.width == 0 || texture.height == 0) return;

		int sx = source.getX(), sy = source.getY();
		int sw = source.getW() < 0 ? texture.width : source.getW();
		int sh = source.getH() < 0 ? texture.height : source.getH();
		int left = Math.max(0, sx), top = Math.max(0, sy);
		int right = Math.min(texture.width, sx + sw), bottom = Math.min(texture.height, sy + sh);
		if (left >= right || top >= bottom) return;

		// Clip out-of-bounds source pixels without repeating or stretching the visible part.
		float scaleX = width(destination.getW()) / sw, scaleY = height(destination.getH()) / sh;
		var pose = params.graphics.pose();
		pose.translate(destination.getX() + (left - sx) * scaleX, destination.getY() + (top - sy) * scaleY, 0);
		pose.scale(scaleX, scaleY, 1);
		RenderSystem.setShaderTexture(0, texture.getId());
		CGuiHelper.blit(pose, 0, 0, right - left, bottom - top, left, top, right - left, bottom - top,
				texture.width, texture.height, opacity * params.opacity);
	}

	@Override
	public void close() {
		texture.releaseId();
		version = -1;
	}

	/** Capture dimensions during vanilla decoding so cropping needs no second decode or GPU readback. */
	private static final class LayerTexture extends SimpleTexture {
		private int width, height;

		LayerTexture(ResourceLocation image) {
			super(image);
		}

		void reload() {
			try {
				load(Minecraft.getInstance().getResourceManager());
			} catch (IOException e) {
				width = height = 0;
				releaseId();
				FHMain.LOGGER.error("Could not load scenario image {}", location, e);
			}
		}

		@Override
		protected TextureImage getTextureImage(ResourceManager manager) {
			var image = super.getTextureImage(manager);
			try {
				var pixels = image.getImage();
				width = pixels.getWidth();
				height = pixels.getHeight();
			} catch (IOException e) {
				// SimpleTexture.load propagates the stored exception via throwIfError().
				width = height = 0;
			}
			return image;
		}
	}
}
