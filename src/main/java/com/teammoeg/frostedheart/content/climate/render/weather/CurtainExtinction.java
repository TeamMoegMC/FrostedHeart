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

package com.teammoeg.frostedheart.content.climate.render.weather;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHShaders;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WhiteCurtainFieldModel.VisualKernel;
import com.teammoeg.frostedheart.content.climate.render.FogModification;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import static org.lwjgl.opengl.GL33C.*;

/** Composites extinction along the eye-to-opaque-surface ray directly into the world colour attachment. */
public final class CurtainExtinction {
    static final CurtainExtinction INSTANCE = new CurtainExtinction();
    private static final ResourceLocation SNOW_FRONT = FHMain.rl("textures/environment/snow_front.png");
    private static final boolean HAS_OCULUS = ModList.get().isLoaded("oculus");
    // The tallest windward crown is 47 + 8 blocks above local relief.
    private static final float MAX_CREST = 55.0F;
    private final CurtainVolume.Surface[] surfaces = new CurtainVolume.Surface[WeatherQualityProfile.FANCY.wallSlices()];
    private final CurtainVolume volume = new CurtainVolume();
    private final Matrix4f clip = new Matrix4f(), inverse = new Matrix4f();
    private final Vector4f corner = new Vector4f();
    private float left, right, bottom, top;
    private int framebuffer;
    private final int[] viewport = new int[4];

    private CurtainExtinction() {
        for (int index = 0; index < surfaces.length; index++) surfaces[index] = new CurtainVolume.Surface();
    }

    /** Whether an Oculus shader pack draws the world this frame. */
    public static boolean packActive() {
        return HAS_OCULUS && net.irisshaders.iris.api.v0.IrisApi.getInstance().isShaderPackInUse();
    }

    /** Chooses one fog owner before vanilla computes terrain fog for this frame. */
    static boolean available() {
        Minecraft mc = Minecraft.getInstance();
        return FHShaders.getCurtainExtinction() != null && mc.getMainRenderTarget().getDepthTextureId() > 0
                && mc.gameRenderer.getMainCamera().getFluidInCamera() == FogType.NONE;
    }

    /** Returns whether opaque scenery was composited in its owning framebuffer. */
    boolean render(RenderLevelStageEvent event, ClientWeatherFrame frame) {
        if (frame.packExtinction()) return true; // The pack owns its opaque attachments.
        RenderTarget target = Minecraft.getInstance().getMainRenderTarget();
        if (glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) != target.frameBufferId) return false;
        composite(frame, event.getProjectionMatrix(), event.getPoseStack().last().pose(),
                target.getColorTextureId(), target.getDepthTextureId(), target.width, target.height);
        return true;
    }

    /** Uses the pack's opaque colour and live depth before they are copied for refractive materials. */
    public static void renderPack(Matrix4f projection, Matrix4f view, int color, int depth, int width, int height) {
        INSTANCE.composite(ClientWeatherFrame.INSTANCE, projection, view, color, depth, width, height);
    }

    private void composite(ClientWeatherFrame frame, Matrix4f projection, Matrix4f view, int colorTexture,
                           int sceneDepth, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        int previousFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        ShaderInstance shader = FHShaders.getCurtainExtinction();
        clip.set(projection).mul(view);
        inverse.set(clip).invert();
        int previousProgram = glGetInteger(GL_CURRENT_PROGRAM);
        boolean depthWrite = glGetBoolean(GL_DEPTH_WRITEMASK);
        int depthFunc = glGetInteger(GL_DEPTH_FUNC);
        boolean depth = glIsEnabled(GL_DEPTH_TEST), blend = glIsEnabled(GL_BLEND);
        int srcRgb = glGetInteger(GL_BLEND_SRC_RGB), dstRgb = glGetInteger(GL_BLEND_DST_RGB);
        int srcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA), dstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
        int equationRgb = glGetInteger(GL_BLEND_EQUATION_RGB), equationAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        glGetIntegerv(GL_VIEWPORT, viewport);
        int activeUnit = glGetInteger(GL_ACTIVE_TEXTURE);
        RenderSystem.activeTexture(GL_TEXTURE0);
        int savedDepth = glGetInteger(GL_TEXTURE_BINDING_2D);
        RenderSystem.activeTexture(GL_TEXTURE1);
        int savedMaterial = glGetInteger(GL_TEXTURE_BINDING_2D);
        RenderSystem.activeTexture(GL_TEXTURE2);
        int savedSurface = glGetInteger(GL_TEXTURE_BINDING_2D);
        try {
            if (framebuffer == 0) framebuffer = glGenFramebuffers();
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colorTexture, 0);
            RenderSystem.viewport(0, 0, width, height);
            attachDepth(0);
            RenderSystem.depthFunc(GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.disableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
            glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
            shader.setSampler("Sampler0", sceneDepth);
            shader.setSampler("Sampler1", mc.getTextureManager().getTexture(SNOW_FRONT).getId());
            shader.safeGetUniform("InverseClip").set(inverse);
            shader.safeGetUniform("Clip").set(clip);
            int color = FogModification.snowColor(mc.level, frame.partialTick());
            shader.safeGetUniform("StormColor").set(((color >> 16) & 255) / 255F, ((color >> 8) & 255) / 255F,
                    (color & 255) / 255F, frame.profile().fieldProfile().minimumVisibilityBlocks());
            shader.safeGetUniform("ShelterDistance").set((1.0F - ClientWeatherState.INSTANCE.cameraExposure()) * 16.0F);
            double seconds = ClientWeatherState.INSTANCE.frameClimateSeconds(frame.partialTick());
            double flow = (mc.level.getGameTime() + (double) frame.partialTick()) / 20.0;
            int count = Math.min(frame.wallCount(), frame.profile().wallSlices());
            for (int i = count - 1; i >= 0; i--) {
                VisualKernel k = frame.wallKernel(i);
                if (!volume.set(k, seconds)) continue;
                float x0 = (float)(volume.minX - frame.cameraX()), x1 = (float)(volume.maxX - frame.cameraX());
                float z0 = (float)(volume.minZ - frame.cameraZ()), z1 = (float)(volume.maxZ - frame.cameraZ());
                CurtainVolume.Surface surface = surfaces[i];
                surface.update(mc.level, volume, frame.cameraX(), frame.cameraZ());
                float y0 = (float) (mc.level.getMinBuildHeight() - 1 - frame.cameraY());
                float y1 = (float) (surface.maximum + MAX_CREST - frame.cameraY());
                if (!projectBounds(x0, x1, y0, y1, z0, z1)) continue;
                shader.setSampler("Sampler2", surface.texture());
                shader.safeGetUniform("TerrainUV").set(surface.u(frame.cameraX()), surface.v(frame.cameraZ()),
                        CurtainVolume.Surface.UV_PER_BLOCK, (float) frame.cameraY());
                shader.safeGetUniform("TerrainRange").set((float) (surface.minimum - frame.cameraY()),
                        (float) (surface.maximum - frame.cameraY()));
                // Cardinal wind makes this an exact rotation of the corridor into (crosswind, height, downwind).
                float cross0 = x0 * k.moveZ + z0 * k.moveX, cross1 = x1 * k.moveZ + z1 * k.moveX;
                float along0 = x0 * k.moveX + z0 * k.moveZ, along1 = x1 * k.moveX + z1 * k.moveZ;
                shader.safeGetUniform("BoxMin").set(Math.min(cross0, cross1), y0, Math.min(along0, along1));
                shader.safeGetUniform("BoxMax").set(Math.max(cross0, cross1), y1, Math.max(along0, along1));
                double cross = frame.cameraX() * k.moveZ + frame.cameraZ() * k.moveX;
                double crossPhase = cross / 192.0 + (k.visualSeed & 65535) / 65536.0;
                double rollPhase = flow / 112.0 + ((k.visualSeed >>> 16) & 65535) / 65536.0;
                shader.safeGetUniform("SurfaceUV").set(k.moveZ, k.moveX, (float)(crossPhase % 1), (float)(rollPhase % 1));
                shader.safeGetUniform("Pass").set(0);
                draw(shader);
                // Record one stratified first-scatter depth; subsequent materials keep their own alpha and order.
                shader.setSampler("Sampler0", 0);
                attachDepth(sceneDepth);
                glDrawBuffer(GL_NONE);
                RenderSystem.enableDepthTest();
                shader.safeGetUniform("Pass").set(1);
                draw(shader);
                RenderSystem.disableDepthTest();
                glDrawBuffer(GL_COLOR_ATTACHMENT0);
                attachDepth(0);
                shader.setSampler("Sampler0", sceneDepth);
            }
        } finally {
            glDrawBuffer(GL_COLOR_ATTACHMENT0);
            attachDepth(0);
            shader.clear();
            GlStateManager._glUseProgram(previousProgram);
            RenderSystem.activeTexture(GL_TEXTURE0);
            RenderSystem.bindTexture(savedDepth);
            RenderSystem.activeTexture(GL_TEXTURE1);
            RenderSystem.bindTexture(savedMaterial);
            RenderSystem.activeTexture(GL_TEXTURE2);
            RenderSystem.bindTexture(savedSurface);
            RenderSystem.activeTexture(activeUnit);
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            glBlendEquationSeparate(equationRgb, equationAlpha);
            if (!blend) RenderSystem.disableBlend();
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            RenderSystem.depthMask(depthWrite);
            RenderSystem.depthFunc(depthFunc);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, previousFbo);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        }
    }

    private static void attachDepth(int texture) {
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, texture, 0);
    }

    private void draw(ShaderInstance shader) {
        shader.apply();
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        buffer.vertex(left, bottom, 0).endVertex();
        buffer.vertex(right, bottom, 0).endVertex();
        buffer.vertex(right, top, 0).endVertex();
        buffer.vertex(left, top, 0).endVertex();
        BufferUploader.draw(buffer.end());
    }

    /** Projects the prism to a conservative screen rectangle, including the eye-inside case. */
    private boolean projectBounds(float x0, float x1, float y0, float y1, float z0, float z1) {
        left = bottom = 1; right = top = -1;
        int behind = 0;
        for (int i = 0; i < 8; i++) {
            float bx = (i & 1) == 0 ? x0 : x1, bz = (i & 4) == 0 ? z0 : z1;
            float by = (i & 2) == 0 ? y0 : y1;
            clip.transform(corner.set(bx, by, bz, 1.0F));
            if (corner.w <= 0.001F) {
                behind++;
                continue;
            }
            float x = Mth.clamp(corner.x / corner.w, -1.0F, 1.0F);
            float y = Mth.clamp(corner.y / corner.w, -1.0F, 1.0F);
            left = Math.min(left, x);
            right = Math.max(right, x);
            bottom = Math.min(bottom, y);
            top = Math.max(top, y);
        }
        if (behind == 8) return false;
        if (behind > 0) {
            left = bottom = -1;
            right = top = 1;
        }
        return left < right && bottom < top;
    }

    /** Drops the borrowed attachment on world unload, leaving the game's colour texture owned by Minecraft. */
    void reset() {
        if (framebuffer != 0) glDeleteFramebuffers(framebuffer);
        framebuffer = 0;
        for (CurtainVolume.Surface surface : surfaces) surface.reset();
    }
}
