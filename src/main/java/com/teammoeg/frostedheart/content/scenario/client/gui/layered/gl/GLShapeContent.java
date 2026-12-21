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

import com.mojang.math.Axis;
import com.teammoeg.chorda.math.Point;
import com.teammoeg.chorda.math.Rect;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.RenderParams;

/** A filled quad, optionally rotated for a square-capped line of arbitrary thickness. */
public final class GLShapeContent extends GLLayerContent {
	private final int color;
	private final float x, y, w, h, angle, cap;

	public GLShapeContent(Rect rect, int color, int z) {
		super(z);
		this.color = color;
		x = rect.getX();
		y = rect.getY();
		w = width(rect.getW());
		h = height(rect.getH());
		angle = cap = 0;
	}

	public GLShapeContent(Point start, Point end, int thickness, int color, int z) {
		super(z);
		this.color = color;
		x = start.getX();
		y = start.getY();
		float dx = end.getX() - x;
		float dy = end.getY() - y;
		h = Math.max(1, thickness);
		w = (float) Math.hypot(dx, dy) + h;
		cap = h / 2;
		angle = (float) Math.atan2(dy, dx);
	}

	@Override
	protected void renderContents(RenderParams params) {
		var pose = params.graphics.pose();
		pose.translate(x, y, 0);
		if (angle != 0) pose.mulPose(Axis.ZP.rotation(angle));
		pose.translate(-cap, -cap, 0);
		pose.scale(w, h, 1);
		params.graphics.fill(0, 0, 1, 1, params.tint(color));
	}
}
