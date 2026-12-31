package com.teammoeg.frostedheart.content.scenario.client.gui.layered;

import java.util.List;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.gl.GLLayerContent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.lwjgl.opengl.GL30;

/**
 * A reusable scratch target for a compound fade or an isolated 3D drawing pass.
 * Copying the parent backdrop before drawing the old picture also handles partial
 * viewports and nested fades without sampling the framebuffer being written.
 */
class FadeBuffer implements AutoCloseable {
	private static final float[] OPAQUE = {0, 0, 0, 1};
	private TextureTarget target;

	/** Render the old endpoint at normal opacity, leaving the parent's color untouched. */
	void capture(RenderParams params, List<GLLayerContent> previous) {
		capture(params, false, () -> LayerManager.draw(previous, params));
	}

	/** A model needs private depth even when the parent is itself a depthless fade target. */
	void capture(RenderParams params, boolean depth, Runnable paint) {
		params.graphics.flush();
		int draw = GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		int read = GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		var main = Minecraft.getInstance().getMainRenderTarget();
		int width = main.width, height = main.height;
		try {
			if (target == null) target = new TextureTarget(width, height, depth, Minecraft.ON_OSX);
			else if (target.width != width || target.height != height) target.resize(width, height, Minecraft.ON_OSX);
			target.bindWrite(false);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, draw);
			GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL30.GL_COLOR_BUFFER_BIT, GL30.GL_NEAREST);
			if (depth) {
				RenderSystem.depthMask(true);
				GL30.glClear(GL30.GL_DEPTH_BUFFER_BIT);
			}
			paint.run();
			params.graphics.flush();
			// The RGB already includes the backdrop. Only the fade weight should affect the mix.
			RenderSystem.colorMask(false, false, false, true);
			GL30.glClearBufferfv(GL30.GL_COLOR, 0, OPAQUE);
		} finally {
			RenderSystem.colorMask(true, true, true, true);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
		}
	}

	/** Mix the captured picture over the new endpoint within the manager's existing scissor. */
	void overlay(RenderParams params, float weight) {
		var graphics = params.graphics;
		graphics.flush();
		var color = RenderSystem.getShaderColor();
		float r = color[0], g = color[1], b = color[2], a = color[3];
		int texture = RenderSystem.getShaderTexture(0);
		var shader = RenderSystem.getShader();
		boolean blend = GL30.glIsEnabled(GL30.GL_BLEND);
		try {
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.disableDepthTest();
			RenderSystem.colorMask(true, true, true, false);
			RenderSystem.setShader(GameRenderer::getPositionTexShader);
			RenderSystem.setShaderTexture(0, target.getColorTextureId());
			RenderSystem.setShaderColor(1, 1, 1, weight);
			var matrix = graphics.pose().last().pose();
			// Match the GUI projection exactly. Rounded GUI sizes shift pixels on odd-sized windows.
			var window = Minecraft.getInstance().getWindow();
			float w = (float) (window.getWidth() / window.getGuiScale());
			float h = (float) (window.getHeight() / window.getGuiScale());
			var vertices = Tesselator.getInstance().getBuilder();
			vertices.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
			vertices.vertex(matrix, 0, h, 0).uv(0, 0).endVertex();
			vertices.vertex(matrix, w, h, 0).uv(1, 0).endVertex();
			vertices.vertex(matrix, w, 0, 0).uv(1, 1).endVertex();
			vertices.vertex(matrix, 0, 0, 0).uv(0, 1).endVertex();
			BufferUploader.drawWithShader(vertices.end());
		} finally {
			RenderSystem.setShaderColor(r, g, b, a);
			RenderSystem.setShaderTexture(0, texture);
			RenderSystem.setShader(() -> shader);
			RenderSystem.colorMask(true, true, true, true);
			RenderSystem.enableDepthTest();
			if (!blend) RenderSystem.disableBlend();
		}
	}

	@Override
	public void close() {
		if (target == null) return;
		// TextureTarget.destroyBuffers unbinds both targets, including a surrounding layer.
		int draw = GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		int read = GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		target.destroyBuffers();
		target = null;
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
	}
}
