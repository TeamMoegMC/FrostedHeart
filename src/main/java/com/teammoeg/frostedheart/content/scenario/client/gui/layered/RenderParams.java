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

package com.teammoeg.frostedheart.content.scenario.client.gui.layered;

import net.minecraft.client.gui.GuiGraphics;

/**
 * A layer's full viewport in GUI units. Script geometry uses a fixed canvas,
 * while GuiGraphics scissors always need absolute, untransformed GUI coordinates.
 */
public final class RenderParams {
	public static final int WIDTH = 2048;
	public static final int HEIGHT = 1152;

	public final GuiGraphics graphics;
	public final float partialTicks;
	FadeBuffer entityBuffer;
	public final float width, height;
	public float x, y;
	public float opacity;
	float clipLeft, clipTop, clipRight = WIDTH, clipBottom = HEIGHT;

	public RenderParams(GuiGraphics graphics, float partialTicks) {
		this(graphics, partialTicks, 0, 0, graphics.guiWidth(), graphics.guiHeight(), 1);
	}

	private RenderParams(GuiGraphics graphics, float partialTicks, float x, float y, float width, float height, float opacity) {
		this.graphics = graphics;
		this.partialTicks = partialTicks;
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		this.opacity = opacity;
	}

	/** Resolve showLayer fractions once, relative to the enclosing viewport. */
	RenderParams child(float left, float top, float w, float h) {
		var child = new RenderParams(graphics, partialTicks, x + left * width, y + top * height, w * width, h * height, opacity);
		child.entityBuffer = entityBuffer;
		return child;
	}

	/** Composite the complete model once, without writing its depth into other layers. */
	public void drawEntity(float alpha, Runnable paint) {
		entityBuffer.capture(this, true, paint);
		entityBuffer.overlay(this, alpha * opacity);
	}

	/** Push a logical canvas rectangle onto Minecraft's intersecting scissor stack. */
	public void clip(float left, float top, float right, float bottom) {
		graphics.enableScissor(Math.round(x + left * width / WIDTH), Math.round(y + top * height / HEIGHT),
				Math.round(x + right * width / WIDTH), Math.round(y + bottom * height / HEIGHT));
	}

	/** Multiply the script's ARGB alpha by the current transition opacity. */
	public int tint(int argb) {
		return (argb & 0xFFFFFF) | (Math.round((argb >>> 24) * opacity) << 24);
	}
}
