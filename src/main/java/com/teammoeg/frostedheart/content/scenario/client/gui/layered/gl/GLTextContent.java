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

import java.util.List;

import com.teammoeg.frostedheart.content.scenario.client.gui.layered.RenderParams;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/** Minecraft glyphs laid out in logical pixels, independent of GUI scale and window size. */
public final class GLTextContent extends GLLayerContent {
	private final Component text;
	private final float x, y, w, h, opacity;
	private final boolean shadow;
	private final int size;
	private List<FormattedCharSequence> lines;
	private int version;

	public GLTextContent(Component text, float x, float y, float w, float h, int z, boolean shadow, int size, float opacity) {
		super(z);
		this.text = text;
		this.x = x;
		this.y = y;
		this.w = width(w);
		this.h = height(h);
		this.shadow = shadow;
		this.size = size > 0 ? size : 9;
		this.opacity = Mth.clamp(opacity, 0, 1);
	}

	@Override
	protected void renderContents(RenderParams params) {
		int alpha = Math.round(255 * opacity * params.opacity);
		// Font treats alpha values below four as an omitted alpha channel.
		if (alpha < 4 || w <= 0 || h <= 0) return;
		var font = Minecraft.getInstance().font;
		float scale = (float) size / font.lineHeight;
		if (lines == null || version != resourceVersion) {
			lines = font.split(text, Math.max(1, (int) (w / scale)));
			version = resourceVersion;
		}
		params.clip(x, y, x + w, y + h);
		try {
			var pose = params.graphics.pose();
			pose.translate(x, y, 0);
			pose.scale(scale, scale, 1);
			int color = (alpha << 24) | 0xFFFFFF;
			for (int i = 0; i < lines.size() && i * size < h; i++) {
				params.graphics.drawString(font, lines.get(i), 0, i * font.lineHeight, color, shadow);
			}
		} finally {
			params.graphics.disableScissor();
		}
	}
}
