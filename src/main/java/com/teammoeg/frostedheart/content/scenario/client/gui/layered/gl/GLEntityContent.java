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

import org.joml.Matrix4f;
import org.lwjgl.opengl.GL30;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.teammoeg.chorda.math.Rect;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.RenderParams;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

/** A detached model preview. Only the animation clock advances, never world simulation or AI. */
public final class GLEntityContent extends GLLayerContent {
	private final EntityType<?> type;
	private final float x, y, w, h, yaw, pitch, scale, opacity;
	private LivingEntity entity;
	private int failedVersion = -1;

	public GLEntityContent(EntityType<?> type, Rect rect, int z, float yaw, float pitch, float scale, float opacity) {
		super(z);
		this.type = type;
		x = rect.getX();
		y = rect.getY();
		w = width(rect.getW());
		h = height(rect.getH());
		this.yaw = 180 + yaw;
		this.pitch = pitch;
		this.scale = scale;
		this.opacity = Mth.clamp(opacity, 0, 1);
	}

	@Override
	public void tick() {
		if (entity != null) entity.tickCount++;
	}

	@Override
	public void close() {
		entity = null;
	}

	@Override
	public void render(RenderParams params) {
		var level = Minecraft.getInstance().level;
		if (level == null || failedVersion == resourceVersion || w <= 0 || h <= 0 || scale <= 0 || opacity <= 0) return;
		RenderSystem.runAsFancy(() -> {
			try {
				if (entity == null || entity.level() != level) {
					if (!(type.create(level) instanceof LivingEntity living)) {
						failedVersion = resourceVersion;
						FHMain.LOGGER.warn("Scenario entity {} cannot create a living model", EntityType.getKey(type));
						return;
					}
					entity = living;
					entity.setYRot(yaw);
					entity.yRotO = entity.yBodyRot = entity.yBodyRotO = entity.yHeadRot = entity.yHeadRotO = yaw;
					entity.setXRot(pitch);
					entity.xRotO = pitch;
				}
				drawPreview(params);
			} catch (RuntimeException ex) {
				// Do not retry a broken mod renderer every frame. A resource reload can repair it.
				failedVersion = resourceVersion;
				entity = null;
				FHMain.LOGGER.error("Could not draw scenario entity {}", EntityType.getKey(type), ex);
			}
		});
	}

	/** Apply the canvas transform only inside the model pass. The composite uses the parent pose. */
	private void drawPreview(RenderParams params) {
		var shader = RenderSystem.getShader();
		var color = RenderSystem.getShaderColor();
		float r = color[0], g = color[1], b = color[2], a = color[3];
		int texture = RenderSystem.getShaderTexture(0);
		int overlay = RenderSystem.getShaderTexture(1);
		int light = RenderSystem.getShaderTexture(2);
		boolean blend = GL30.glIsEnabled(GL30.GL_BLEND);
		boolean depth = GL30.glIsEnabled(GL30.GL_DEPTH_TEST);
		boolean depthWrite = GL30.glGetBoolean(GL30.GL_DEPTH_WRITEMASK);
		boolean cull = GL30.glIsEnabled(GL30.GL_CULL_FACE);
		params.clip(x, y, x + w, y + h);
		try {
			RenderSystem.setShaderColor(1, 1, 1, 1);
			params.drawEntity(opacity, () -> super.render(params));
		} finally {
			params.graphics.disableScissor();
			RenderSystem.setShaderColor(r, g, b, a);
			RenderSystem.setShaderTexture(0, texture);
			RenderSystem.setShaderTexture(1, overlay);
			RenderSystem.setShaderTexture(2, light);
			RenderSystem.setShader(() -> shader);
			RenderSystem.depthMask(depthWrite);
			if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
			if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
			if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
		}
	}

	@Override
	protected void renderContents(RenderParams params) {
		// Fit in GUI space so a non-16:9 viewport does not stretch the model.
		float sx = params.width / RenderParams.WIDTH, sy = params.height / RenderParams.HEIGHT;
		float size = scale * Math.min(w * sx / entity.getBbWidth(), h * sy / entity.getBbHeight());
		var pose = new PoseStack();
		pose.mulPoseMatrix(params.graphics.pose().last().pose());
		pose.translate(x + w / 2, y + h / 2, 50);
		pose.mulPoseMatrix(new Matrix4f().scaling(size / sx, size / sy, -size));
		pose.mulPose(Axis.ZP.rotationDegrees(180));
		pose.translate(0, -entity.getBbHeight() / 2, 0);

		// Use the registered renderer directly, leaving dispatcher camera, shadows and hitboxes alone.
		var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
		var buffers = params.graphics.bufferSource();
		Lighting.setupForEntityInInventory();
		try {
			renderer.render(entity, yaw, params.partialTicks, pose, buffers, LightTexture.FULL_BRIGHT);
		} finally {
			try {
				buffers.endBatch();
			} finally {
				Lighting.setupFor3DItems();
			}
		}
	}
}
