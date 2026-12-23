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

import com.teammoeg.frostedheart.content.scenario.client.gui.layered.RenderParams;

/** A drawable in the layer's 2048 by 1152 coordinate system. */
public abstract class GLLayerContent {
	private final int z;
	protected static int resourceVersion;

	protected GLLayerContent(int z) {
		this.z = z;
	}

	/** Invalidate texture dimensions and wrapped lines on the next draw after resource reload. */
	public static void invalidateResources() {
		resourceVersion++;
	}

	public final int getZ() {
		return z;
	}

	protected static float width(float value) {
		return value < 0 ? RenderParams.WIDTH : value;
	}

	protected static float height(float value) {
		return value < 0 ? RenderParams.HEIGHT : value;
	}

	public void tick() {
	}

	/** Release resources when the last visible snapshot using this element retires. */
	public void close() {
	}

	/** Draw in logical units, restoring the parent pose even when a resource fails to draw. */
	public void render(RenderParams params) {
		var pose = params.graphics.pose();
		pose.pushPose();
		try {
			pose.translate(params.x, params.y, 0);
			pose.scale(params.width / RenderParams.WIDTH, params.height / RenderParams.HEIGHT, 1);
			renderContents(params);
		} finally {
			pose.popPose();
		}
	}

	protected abstract void renderContents(RenderParams params);
}
