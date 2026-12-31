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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.teammoeg.frostedheart.content.scenario.client.ClientScene;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.gl.GLEntityContent;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.gl.GLLayerContent;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.gl.GLShapeContent;

/** Named edits become a stable draw list on showLayer. Only a transition needs two lists. */
public class LayerManager extends GLLayerContent {
	private final Map<String, GLLayerContent> names = new LinkedHashMap<>();
	private final FadeBuffer fadeBuffer = new FadeBuffer();
	private final FadeBuffer entityBuffer = new FadeBuffer();
	private List<GLLayerContent> current = List.of();
	private List<GLLayerContent> previous = List.of();
	private TransitionFunction transition;
	private int elapsed, duration;
	private float x, y, width = 1, height = 1;

	public LayerManager() {
		super(0);
	}

	/** Set the viewport in fractions of the parent, independently of script drawing units. */
	public void setViewport(float x, float y, float width, float height) {
		this.x = x;
		this.y = y;
		this.width = width < 0 ? 1 : width;
		this.height = height < 0 ? 1 : height;
	}

	public void addLayer(String name, GLLayerContent layer) {
		names.put(name, layer);
	}

	public void freeLayer(String name) {
		names.remove(name);
	}

	public LayerManager getLayer(String name) {
		return names.get(name) instanceof LayerManager layer ? layer : new LayerManager();
	}

	/** Keep shared elements alive when a name is unchanged between consecutive snapshots. */
	private void retirePrevious() {
		for (var layer : previous) {
			if (!current.contains(layer)) layer.close();
		}
		if (!previous.isEmpty() && current.stream().noneMatch(GLEntityContent.class::isInstance)) entityBuffer.close();
		previous = List.of();
		transition = null;
	}

	@Override
	public void tick() {
		if (transition != null && ++elapsed >= duration) {
			retirePrevious();
			ClientScene.INSTANCE.onTransitionComplete.setFinished();
		}
		for (var layer : current) layer.tick();
	}

	@Override
	public void close() {
		boolean transitioning = transition != null;
		retirePrevious();
		for (var layer : current) layer.close();
		current = List.of();
		names.clear();
		fadeBuffer.close();
		entityBuffer.close();
		if (transitioning) ClientScene.INSTANCE.onTransitionComplete.setFinished();
	}

	/** Publish edits synchronously on the client thread. A later commit supersedes a running transition. */
	public void commitChanges(TransitionFunction function, int ticks) {
		var scene = ClientScene.INSTANCE;
		scene.onRenderComplete.resetFinished();
		scene.onTransitionComplete.resetFinished();
		retirePrevious();
		previous = current;
		current = new ArrayList<>(names.values());
		current.sort(Comparator.comparingInt(GLLayerContent::getZ));
		transition = function;
		duration = ticks;
		elapsed = 0;
		if (function == null || ticks <= 0) {
			retirePrevious();
			scene.onTransitionComplete.setFinished();
		}
		scene.onRenderComplete.setFinished();
	}

	@Override
	public void render(RenderParams parent) {
		if (current.isEmpty() && previous.isEmpty() || width <= 0 || height <= 0) return;
		var viewport = parent.child(x, y, width, height);
		viewport.entityBuffer = entityBuffer;
		viewport.clip(0, 0, RenderParams.WIDTH, RenderParams.HEIGHT);
		try {
			renderContents(viewport);
		} finally {
			parent.graphics.disableScissor();
		}
	}

	@Override
	protected void renderContents(RenderParams viewport) {
		if (transition == null) {
			for (var layer : current) layer.render(viewport);
			return;
		}
		drawTransition(previous, current, transition, viewport, Math.min(1, (elapsed + viewport.partialTicks) / duration), fadeBuffer);
	}

	/** Composite two z-ordered snapshots at the supplied transition progress. */
	static void drawTransition(List<GLLayerContent> previous, List<GLLayerContent> current,
			TransitionFunction transition, RenderParams viewport, float progress, FadeBuffer buffer) {
		if (transition instanceof Transition type && type.isFade()) {
			if (progress <= 0 || previous.equals(current)) {
				draw(previous, viewport);
			} else if (progress >= 1) {
				draw(current, viewport);
			} else if (!drawSingleMask(previous, current, viewport, progress)) {
				// Both endpoints must see the same backdrop, including through translucent pixels.
				buffer.capture(viewport, previous);
				draw(current, viewport);
				buffer.overlay(viewport, 1 - progress);
			}
			return;
		}
		var old = viewport.child(0, 0, 1, 1);
		transition.compute(old, viewport, progress);
		draw(previous, old);
		draw(current, viewport);
	}

	/**
	 * A single added or removed quad has linear coverage. Scaling its alpha in place
	 * gives the same result as mixing the two snapshots, without an offscreen pass.
	 */
	private static boolean drawSingleMask(List<GLLayerContent> previous, List<GLLayerContent> current,
			RenderParams viewport, float progress) {
		if (Math.abs(previous.size() - current.size()) != 1) return false;
		boolean adding = current.size() > previous.size();
		var layers = adding ? current : previous;
		var retained = adding ? previous : current;
		int mask = 0;
		while (mask < retained.size() && layers.get(mask) == retained.get(mask)) mask++;
		if (!(layers.get(mask) instanceof GLShapeContent)) return false;
		for (int i = mask; i < retained.size(); i++) {
			if (layers.get(i + 1) != retained.get(i)) return false;
		}
		var fading = viewport.child(0, 0, 1, 1);
		fading.opacity *= adding ? progress : 1 - progress;
		for (int i = 0; i < layers.size(); i++) {
			layers.get(i).render(i == mask ? fading : viewport);
		}
		return true;
	}

	static void draw(List<GLLayerContent> layers, RenderParams params) {
		if (layers.isEmpty() || params.opacity <= 0) return;
		params.clip(params.clipLeft, params.clipTop, params.clipRight, params.clipBottom);
		try {
			for (var layer : layers) layer.render(params);
		} finally {
			params.graphics.disableScissor();
		}
	}
}
