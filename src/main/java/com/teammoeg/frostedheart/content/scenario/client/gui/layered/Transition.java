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

/** Slide the viewport or reveal a portion of it without stretching its contents. */
public enum Transition implements TransitionFunction {
	crossfade, fadein, fadeout,
	up((o, n, t) -> {
		o.y -= t * o.height;
		n.y += (1 - t) * n.height;
	}),
	down((o, n, t) -> {
		o.y += t * o.height;
		n.y -= (1 - t) * n.height;
	}),
	right((o, n, t) -> {
		o.x -= t * o.width;
		n.x += (1 - t) * n.width;
	}),
	left((o, n, t) -> {
		o.x += t * o.width;
		n.x -= (1 - t) * n.width;
	}),
	nup((o, n, t) -> n.y += (1 - t) * n.height),
	ndown((o, n, t) -> n.y -= (1 - t) * n.height),
	nright((o, n, t) -> n.x += (1 - t) * n.width),
	nleft((o, n, t) -> n.x -= (1 - t) * n.width),
	overup((o, n, t) -> n.clipTop = (1 - t) * RenderParams.HEIGHT),
	overdown((o, n, t) -> n.clipBottom = t * RenderParams.HEIGHT),
	overright((o, n, t) -> n.clipRight = t * RenderParams.WIDTH),
	overleft((o, n, t) -> n.clipLeft = (1 - t) * RenderParams.WIDTH);

	private final TransitionFunction func;

	/** Fade names describe the script intent. All interpolate the two finished pictures. */
	Transition() {
		this.func = null;
	}

	boolean isFade() {
		return func == null;
	}

	Transition(TransitionFunction func) {
		this.func = func;
	}

	@Override
	public void compute(RenderParams old, RenderParams next, float time) {
		if (isFade()) {
			old.opacity *= 1 - time;
			next.opacity *= time;
		} else {
			func.compute(old, next, time);
		}
	}
}
