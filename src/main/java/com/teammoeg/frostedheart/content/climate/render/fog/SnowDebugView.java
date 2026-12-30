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

package com.teammoeg.frostedheart.content.climate.render.fog;

import com.lowdragmc.lowdraglib.client.shader.management.Shader;
import com.lowdragmc.lowdraglib.client.shader.management.ShaderProgram;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.logging.LogUtils;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.client.FHShaders;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyGlPass;
import com.teammoeg.frostedheart.content.climate.render.sky.SkySetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL43;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Locale;

/**
 * Runtime GPU diagnostic overlays for snowfall, toggled with /calculatedSky snow debug <mode>.
 * Allocates no GL programs, VAOs, or framebuffers while mode is OFF, leaves all production shaders untouched,
 * resets to OFF on level change, and disables only itself on error.
 * Render thread only.
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SnowDebugView {
    public enum Mode {
        OFF("off", 0),
        FLAKES("flakes", 0),
        LEE("lee", 1),
        CAVITY("cavity", 2),
        ENTRY("entry", 3),
        SLOPE("slope", 4);

        private final String key;
        private final int surfaceCode;

        Mode(String key, int surfaceCode) {
            this.key = key;
            this.surfaceCode = surfaceCode;
        }

        public String key() {
            return key;
        }

        int surfaceCode() {
            return surfaceCode;
        }
    }

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int CHUNK_WIDTH = 16;

    // Texture units for flakes mode:
    private static final int FLAKES_STATE_UNIT = 0;
    private static final int FLAKES_SHARE_VOLUME_UNIT = 1;
    private static final int FLAKES_LEE_MAP_UNIT = 2;
    private static final int FLAKES_NO_LEAVES_UNIT = 3;
    private static final int FLAKES_SMOOTH_UNIT = 4;
    private static final int FLAKES_CAVITY_UNIT = 5;
    private static final int FLAKES_SAVED_UNITS = 6;

    // Texture units for surface overlay modes:
    private static final int SURFACE_SCENE_DEPTH_UNIT = 0;
    private static final int SURFACE_LEE_MAP_UNIT = 1;
    private static final int SURFACE_NO_LEAVES_UNIT = 2;
    private static final int SURFACE_SMOOTH_UNIT = 3;
    private static final int SURFACE_CAVITY_UNIT = 4;
    private static final int SURFACE_SHAPE_ROWS_UNIT = 5;
    private static final int SURFACE_SHAPE_VOLUME_UNIT = 6;
    private static final int SURFACE_SNOW_FIELD_UNIT = 7;
    private static final int SURFACE_SAVED_2D_UNITS = 6;

    private static final Matrix4f inverseViewProjection = new Matrix4f();
    private static final FloatBuffer matrixBuffer = BufferUtils.createFloatBuffer(16);
    private static final IntBuffer viewportBuffer = BufferUtils.createIntBuffer(16);
    private static final int[] savedTextures = new int[SURFACE_SAVED_2D_UNITS];

    private static final FlakesProgram flakesFallbackProgram = new FlakesProgram(false);
    private static final FlakesProgram flakesComputeProgram = new FlakesProgram(true);
    private static final SurfaceProgram surfaceProgram = new SurfaceProgram();

    private static Mode activeMode = Mode.OFF;
    private static int vertexArray;
    private static int colorFramebuffer;

    private SnowDebugView() {
    }

    public static Mode mode() {
        return activeMode;
    }

    public static boolean isActive() {
        return activeMode != Mode.OFF;
    }

    public static boolean isFlakesMode() {
        return activeMode == Mode.FLAKES;
    }

    public static boolean isSurfaceMode() {
        return activeMode.surfaceCode() != 0;
    }

    public static void reset() {
        activeMode = Mode.OFF;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            reset();
        }
    }

    public static String setMode(Mode mode) {
        activeMode = mode == null ? Mode.OFF : mode;
        return describeMode(activeMode);
    }

    public static String setMode(@Nullable String name) {
        if (name == null) {
            return setMode(Mode.OFF);
        }
        String lowered = name.toLowerCase(Locale.ROOT);
        for (Mode candidate : Mode.values()) {
            if (candidate.key().equals(lowered)) {
                return setMode(candidate);
            }
        }
        return setMode(Mode.OFF);
    }

    public static String describeMode(Mode mode) {
        if (mode == Mode.FLAKES) {
            return "Snow debug view: flakes (green visible, red stopped, blue cavity-braked, cyan lee-hidden, "
                    + "magenta shelter-hidden, yellow blowing)";
        }
        if (mode == Mode.LEE) {
            return "Snow debug view: lee (neutral open, white leeHeight==Y, yellow-orange-red leeDepth 0..16+, "
                    + "1-block contours, cyan stripes where cavity releases lee)";
        }
        if (mode == Mode.CAVITY) {
            return "Snow debug view: cavity (neutral unbraked, white brakeHeight edge, cyan-blue-purple braking "
                    + "strength, 2-block contours)";
        }
        if (mode == Mode.ENTRY) {
            return "Snow debug view: entry (green clear, yellow inside shapeVolume, red Zone 1 shapeVolume DDA, "
                    + "orange Zone 2 SnowField, magenta Zone 3 noLeavesHeights)";
        }
        if (mode == Mode.SLOPE) {
            return "Snow debug view: slope (blue downhill -1..0, gray 0, red uphill 0..+1, white H==S, 2-block H-S "
                    + "relief contours)";
        }
        return "Snow debug view off";
    }

    static void renderFlakes(RenderTarget mainTarget, Matrix4f viewProjection, Vec3 camera, float pixelsPerBlock,
            double boxSide, int activeCapacity, int blowingGrainStart, double drawnCount, double blowingDrawnCount,
            boolean useComputeState, int nearStateSoaBuffer, int stateTexture, @Nullable FarHeights farHeights,
            int noLeavesTexture, boolean hasNoLeavesHeights, boolean leeActive, boolean cavityActive) {
        if (activeMode != Mode.FLAKES) {
            return;
        }
        if (useComputeState && nearStateSoaBuffer == 0) {
            return;
        }
        if (!useComputeState && stateTexture == 0) {
            return;
        }
        try {
            drawFlakes(mainTarget, viewProjection, camera, pixelsPerBlock, boxSide, activeCapacity, blowingGrainStart,
                    drawnCount, blowingDrawnCount, useComputeState, nearStateSoaBuffer, stateTexture, farHeights,
                    noLeavesTexture, hasNoLeavesHeights, leeActive, cavityActive);
        } catch (RuntimeException exception) {
            activeMode = Mode.OFF;
            LOGGER.error("The snowfall flakes debug view stopped after an error.", exception);
        }
    }

    static void renderSurface(ClientLevel level, RenderTarget mainTarget, Matrix4f viewProjection, Vec3 camera,
            double windDirection, double flakeWindSpeed, double baseFallSpeed, @Nullable FarHeights farHeights,
            int noLeavesTexture, boolean hasNoLeavesHeights, boolean leeActive, boolean cavityActive) {
        if (!isSurfaceMode()) {
            return;
        }
        try {
            drawSurface(level, mainTarget, viewProjection, camera, windDirection, flakeWindSpeed, baseFallSpeed,
                    farHeights, noLeavesTexture, hasNoLeavesHeights, leeActive, cavityActive);
        } catch (RuntimeException exception) {
            activeMode = Mode.OFF;
            LOGGER.error("The snowfall surface debug view stopped after an error.", exception);
        }
    }

    private static void drawFlakes(RenderTarget mainTarget, Matrix4f viewProjection, Vec3 camera, float pixelsPerBlock,
            double boxSide, int activeCapacity, int blowingGrainStart, double drawnCount, double blowingDrawnCount,
            boolean useComputeState, int nearStateSoaBuffer, int stateTexture, @Nullable FarHeights farHeights,
            int noLeavesTexture, boolean hasNoLeavesHeights, boolean leeActive, boolean cavityActive) {
        int activeTexture = GlStateManager._getActiveTexture();
        for (int unit = 0; unit < FLAKES_SAVED_UNITS; unit++) {
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + unit);
            savedTextures[unit] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        }
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousVertexArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousSsboGeneric = useComputeState ? GL11.glGetInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING) : 0;
        int previousSsboSlot1 = useComputeState ? GL30.glGetIntegeri(GL43.GL_SHADER_STORAGE_BUFFER_BINDING, 1) : 0;
        long previousSsboStart1 = useComputeState ? GL32.glGetInteger64i(GL43.GL_SHADER_STORAGE_BUFFER_START, 1) : 0L;
        long previousSsboSize1 = useComputeState ? GL32.glGetInteger64i(GL43.GL_SHADER_STORAGE_BUFFER_SIZE, 1) : 0L;
        boolean blending = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        int depthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        boolean depthWrites = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean programPointSize = GL11.glIsEnabled(GL32.GL_PROGRAM_POINT_SIZE);
        viewportBuffer.clear();
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewportBuffer);
        int viewportX = viewportBuffer.get(0);
        int viewportY = viewportBuffer.get(1);
        int viewportWidth = viewportBuffer.get(2);
        int viewportHeight = viewportBuffer.get(3);
        try {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, mainTarget.frameBufferId);
            RenderSystem.viewport(0, 0, mainTarget.width, mainTarget.height);
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            GL11.glEnable(GL32.GL_PROGRAM_POINT_SIZE);

            SnowShapeVolume volume = SkySetting.SNOW_COLLISION.isOn() ? ClientSnowField.shapeVolume() : null;
            if (volume != null && !volume.hasPosition()) {
                volume = null;
            }
            int shareVolume = WeatherFogRenderer.shareVolumeTexture();
            if (useComputeState) {
                GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 1, nearStateSoaBuffer);
            } else {
                bind2D(FLAKES_STATE_UNIT, stateTexture);
            }
            bind2D(FLAKES_SHARE_VOLUME_UNIT, shareVolume);
            bind2D(FLAKES_LEE_MAP_UNIT, leeActive ? SnowLeeMap.texture() : 0);
            bind2D(FLAKES_NO_LEAVES_UNIT, hasNoLeavesHeights ? noLeavesTexture : 0);
            bind2D(FLAKES_SMOOTH_UNIT, leeActive ? SnowLeeMap.smoothTexture() : 0);
            bind2D(FLAKES_CAVITY_UNIT, cavityActive ? FogCavityMap.texture() : 0);

            FlakesProgram program = useComputeState ? flakesComputeProgram : flakesFallbackProgram;
            program.use();
            program.setUniforms(viewProjection, camera, pixelsPerBlock, boxSide, activeCapacity, blowingGrainStart,
                    drawnCount, blowingDrawnCount, shareVolume != 0, farHeights, hasNoLeavesHeights, volume != null,
                    leeActive, cavityActive);

            if (vertexArray == 0) {
                vertexArray = GL30.glGenVertexArrays();
            }
            GL30.glBindVertexArray(vertexArray);
            GL11.glDrawArrays(GL11.GL_POINTS, 0, Math.min(activeCapacity, SnowFlakes.CAPACITY));
        } finally {
            GL30.glBindVertexArray(previousVertexArray);
            BufferUploader.invalidate();
            GL20.glUseProgram(previousProgram);
            if (useComputeState) {
                if (previousSsboSlot1 == 0 || previousSsboSize1 <= 0L) {
                    GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 1, previousSsboSlot1);
                } else {
                    GL30.glBindBufferRange(GL43.GL_SHADER_STORAGE_BUFFER, 1, previousSsboSlot1,
                            previousSsboStart1, previousSsboSize1);
                }
                GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, previousSsboGeneric);
            }
            if (!programPointSize) {
                GL11.glDisable(GL32.GL_PROGRAM_POINT_SIZE);
            }
            RenderSystem.depthMask(depthWrites);
            RenderSystem.depthFunc(depthFunction);
            if (depthTest) {
                RenderSystem.enableDepthTest();
            } else {
                RenderSystem.disableDepthTest();
            }
            if (blending) {
                RenderSystem.enableBlend();
            } else {
                RenderSystem.disableBlend();
            }
            RenderSystem.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
            for (int unit = 0; unit < FLAKES_SAVED_UNITS; unit++) {
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + unit);
                RenderSystem.bindTexture(savedTextures[unit]);
            }
            RenderSystem.activeTexture(activeTexture);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousFramebuffer);
        }
    }

    private static void drawSurface(ClientLevel level, RenderTarget mainTarget, Matrix4f viewProjection, Vec3 camera,
            double windDirection, double flakeWindSpeed, double baseFallSpeed, @Nullable FarHeights farHeights,
            int noLeavesTexture, boolean hasNoLeavesHeights, boolean leeActive, boolean cavityActive) {
        int activeTexture = GlStateManager._getActiveTexture();
        for (int unit = 0; unit < SURFACE_SAVED_2D_UNITS; unit++) {
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + unit);
            savedTextures[unit] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        }
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SURFACE_SHAPE_VOLUME_UNIT);
        int previousShapeVolume = GL11.glGetInteger(GL12.GL_TEXTURE_BINDING_3D);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SURFACE_SNOW_FIELD_UNIT);
        int previousSnowField = GL11.glGetInteger(GL12.GL_TEXTURE_BINDING_3D);
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousVertexArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        boolean blending = GL11.glIsEnabled(GL11.GL_BLEND);
        int sourceColor = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int destinationColor = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int sourceAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int destinationAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int colorEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        int alphaEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean depthWrites = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean culling = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        viewportBuffer.clear();
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewportBuffer);
        int viewportX = viewportBuffer.get(0);
        int viewportY = viewportBuffer.get(1);
        int viewportWidth = viewportBuffer.get(2);
        int viewportHeight = viewportBuffer.get(3);
        boolean boundColorFramebuffer = false;
        try {
            SnowShapeVolume volume = SkySetting.SNOW_COLLISION.isOn() ? ClientSnowField.shapeVolume() : null;
            if (volume != null && !volume.hasPosition()) {
                volume = null;
            }
            if (volume != null && activeMode == Mode.ENTRY) {
                SnowShapeTextures.upload(volume);
            }
            SnowField snowField = ClientSnowField.field();
            int snowFieldTexture = ClientSnowField.fieldTexture();
            boolean hasSnowField = snowField != null && snowFieldTexture != 0 && SnowFieldTextures.hasShownBox();
            int rawHighestSurface = ClientSnowField.highestSurface();
            float highestSurface = rawHighestSurface == Integer.MAX_VALUE ? level.getMaxBuildHeight()
                    : rawHighestSurface;

            bindColorFramebuffer(mainTarget);
            boundColorFramebuffer = true;
            RenderSystem.viewport(0, 0, mainTarget.width, mainTarget.height);
            RenderSystem.disableScissor();
            RenderSystem.disableCull();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);

            bind2D(SURFACE_SCENE_DEPTH_UNIT, mainTarget.getDepthTextureId());
            bind2D(SURFACE_LEE_MAP_UNIT, leeActive ? SnowLeeMap.texture() : 0);
            bind2D(SURFACE_NO_LEAVES_UNIT, hasNoLeavesHeights ? noLeavesTexture : 0);
            bind2D(SURFACE_SMOOTH_UNIT, leeActive ? SnowLeeMap.smoothTexture() : 0);
            bind2D(SURFACE_CAVITY_UNIT, cavityActive ? FogCavityMap.texture() : 0);
            bind2D(SURFACE_SHAPE_ROWS_UNIT, volume != null ? SnowShapeTextures.rowsTexture() : 0);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SURFACE_SHAPE_VOLUME_UNIT);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, volume != null ? SnowShapeTextures.volumeTexture() : 0);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SURFACE_SNOW_FIELD_UNIT);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, hasSnowField ? snowFieldTexture : 0);

            inverseViewProjection.set(viewProjection).invert();
            surfaceProgram.use();
            surfaceProgram.setUniforms(activeMode.surfaceCode(), mainTarget, inverseViewProjection, camera,
                    windDirection, flakeWindSpeed, baseFallSpeed, volume, snowField, hasSnowField, highestSurface,
                    farHeights, hasNoLeavesHeights, leeActive, cavityActive);
            SkyGlPass.drawFullScreenQuad();
        } finally {
            if (boundColorFramebuffer) {
                GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                        0, 0);
            }
            GL30.glBindVertexArray(previousVertexArray);
            BufferUploader.invalidate();
            GL20.glUseProgram(previousProgram);
            GL20.glBlendEquationSeparate(colorEquation, alphaEquation);
            RenderSystem.blendFuncSeparate(sourceColor, destinationColor, sourceAlpha, destinationAlpha);
            if (blending) {
                RenderSystem.enableBlend();
            } else {
                RenderSystem.disableBlend();
            }
            RenderSystem.depthMask(depthWrites);
            if (depthTest) {
                RenderSystem.enableDepthTest();
            } else {
                RenderSystem.disableDepthTest();
            }
            if (culling) {
                RenderSystem.enableCull();
            } else {
                RenderSystem.disableCull();
            }
            if (scissor) {
                GlStateManager._enableScissorTest();
            } else {
                RenderSystem.disableScissor();
            }
            RenderSystem.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SURFACE_SHAPE_VOLUME_UNIT);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousShapeVolume);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SURFACE_SNOW_FIELD_UNIT);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousSnowField);
            for (int unit = 0; unit < SURFACE_SAVED_2D_UNITS; unit++) {
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + unit);
                RenderSystem.bindTexture(savedTextures[unit]);
            }
            RenderSystem.activeTexture(activeTexture);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousFramebuffer);
        }
    }

    private static void bind2D(int unit, int texture) {
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + unit);
        RenderSystem.bindTexture(texture);
    }

    private static void bindColorFramebuffer(RenderTarget mainTarget) {
        if (colorFramebuffer == 0) {
            colorFramebuffer = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, colorFramebuffer);
            GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
        } else {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, colorFramebuffer);
        }
        GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                mainTarget.getColorTextureId(), 0);
        int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("The snow debug color framebuffer is incomplete with status " + status);
        }
    }

    private static final class FlakesProgram {
        private final boolean computeState;
        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader vertex;
        @Nullable
        private Shader fragment;
        private int viewProjectionUniform;
        private int pixelsPerBlockUniform;
        private int boxSideUniform;
        private int flutterRadiusUniform;
        private int cameraInBoxUniform;
        private int cameraBlockUniform;
        private int cameraFractionUniform;
        private int activeCapacityUniform;
        private int blowingGrainStartUniform;
        private int drawnCountUniform;
        private int blowingDrawnCountUniform;
        private int hasNoLeavesHeightsUniform;
        private int collidesUniform;
        private int hasShareVolumeUniform;
        private int fogEyeUniform;
        private int fogEyeFractionUniform;
        private int hasLeeMapUniform;
        private int hasCavityMapUniform;
        private int cavityMinUniform;
        private int cavityBrakeLengthUniform;
        private int cavitySwirlUniform;
        private int cameraFromLeeAnchorUniform;
        private int cameraFromSmoothMinUniform;
        private int leeWindDirectionUniform;
        private int leeBandUniform;
        private int farHeightsMinUniform;

        private FlakesProgram(boolean computeState) {
            this.computeState = computeState;
        }

        private void use() {
            Shader newVertex = FHShaders.getSnowDebugFlakesVertex(computeState);
            Shader newFragment = FHShaders.getSnowDebugFlakesFragment(computeState);
            if (program == null || vertex != newVertex || fragment != newFragment) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                try {
                    created.attach(newVertex).attach(newFragment);
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                vertex = newVertex;
                fragment = newFragment;
                program.use();
                int programId = program.programId;
                if (!computeState) {
                    GL20.glUniform1i(GL20.glGetUniformLocation(programId, "flakeState"), FLAKES_STATE_UNIT);
                }
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shareVolume"), FLAKES_SHARE_VOLUME_UNIT);
                GL20.glUniform3i(GL20.glGetUniformLocation(programId, "shareLayout"), FogShareVolume.SIDE,
                        FogShareVolume.ORIGIN, FogShareVolume.TILES_ACROSS);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "leeMap"), FLAKES_LEE_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "noLeavesHeights"), FLAKES_NO_LEAVES_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "smoothHeights"), FLAKES_SMOOTH_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cavityMap"), FLAKES_CAVITY_UNIT);
                viewProjectionUniform = GL20.glGetUniformLocation(programId, "viewProjection");
                pixelsPerBlockUniform = GL20.glGetUniformLocation(programId, "pixelsPerBlock");
                boxSideUniform = GL20.glGetUniformLocation(programId, "boxSide");
                flutterRadiusUniform = GL20.glGetUniformLocation(programId, "flutterRadius");
                cameraInBoxUniform = GL20.glGetUniformLocation(programId, "cameraInBox");
                cameraBlockUniform = GL20.glGetUniformLocation(programId, "cameraBlock");
                cameraFractionUniform = GL20.glGetUniformLocation(programId, "cameraFraction");
                activeCapacityUniform = GL20.glGetUniformLocation(programId, "activeCapacity");
                blowingGrainStartUniform = GL20.glGetUniformLocation(programId, "blowingGrainStart");
                drawnCountUniform = GL20.glGetUniformLocation(programId, "drawnCount");
                blowingDrawnCountUniform = GL20.glGetUniformLocation(programId, "blowingDrawnCount");
                hasNoLeavesHeightsUniform = GL20.glGetUniformLocation(programId, "hasNoLeavesHeights");
                collidesUniform = GL20.glGetUniformLocation(programId, "collides");
                hasShareVolumeUniform = GL20.glGetUniformLocation(programId, "hasShareVolume");
                fogEyeUniform = GL20.glGetUniformLocation(programId, "fogEye");
                fogEyeFractionUniform = GL20.glGetUniformLocation(programId, "fogEyeFraction");
                hasLeeMapUniform = GL20.glGetUniformLocation(programId, "hasLeeMap");
                hasCavityMapUniform = GL20.glGetUniformLocation(programId, "hasCavityMap");
                cavityMinUniform = GL20.glGetUniformLocation(programId, "cavityMin");
                cavityBrakeLengthUniform = GL20.glGetUniformLocation(programId, "cavityBrakeLength");
                cavitySwirlUniform = GL20.glGetUniformLocation(programId, "cavitySwirl");
                cameraFromLeeAnchorUniform = GL20.glGetUniformLocation(programId, "cameraFromLeeAnchor");
                cameraFromSmoothMinUniform = GL20.glGetUniformLocation(programId, "cameraFromSmoothMin");
                leeWindDirectionUniform = GL20.glGetUniformLocation(programId, "leeWindDirection");
                leeBandUniform = GL20.glGetUniformLocation(programId, "leeBand");
                farHeightsMinUniform = GL20.glGetUniformLocation(programId, "farHeightsMin");
            }
            program.use();
        }

        private void setUniforms(Matrix4f viewProjection, Vec3 camera, float pixelsPerBlock, double boxSide,
                int activeCapacity, int blowingGrainStart, double drawnCount, double blowingDrawnCount,
                boolean hasShareVolume, @Nullable FarHeights farHeights, boolean hasNoLeavesHeights, boolean collides,
                boolean leeActive, boolean cavityActive) {
            int blockX = Mth.floor(camera.x);
            int blockY = Mth.floor(camera.y);
            int blockZ = Mth.floor(camera.z);
            viewProjection.get(matrixBuffer);
            GL20.glUniformMatrix4fv(viewProjectionUniform, false, matrixBuffer);
            GL20.glUniform1f(pixelsPerBlockUniform, pixelsPerBlock);
            GL20.glUniform1f(boxSideUniform, (float) boxSide);
            GL20.glUniform1f(flutterRadiusUniform, (float) SkySetting.SNOW_FLUTTER.get());
            GL20.glUniform3f(cameraInBoxUniform, (float) SnowFlakes.wrap(camera.x, boxSide),
                    (float) SnowFlakes.wrap(camera.y, boxSide), (float) SnowFlakes.wrap(camera.z, boxSide));
            GL20.glUniform3i(cameraBlockUniform, blockX, blockY, blockZ);
            GL20.glUniform3f(cameraFractionUniform, (float) (camera.x - blockX), (float) (camera.y - blockY),
                    (float) (camera.z - blockZ));
            GL20.glUniform1i(activeCapacityUniform, activeCapacity);
            GL20.glUniform1i(blowingGrainStartUniform, blowingGrainStart);
            GL20.glUniform1f(drawnCountUniform, (float) drawnCount);
            GL20.glUniform1f(blowingDrawnCountUniform, (float) blowingDrawnCount);
            GL20.glUniform1i(hasNoLeavesHeightsUniform, hasNoLeavesHeights ? 1 : 0);
            GL20.glUniform1i(collidesUniform, collides ? 1 : 0);
            GL20.glUniform1i(hasShareVolumeUniform, hasShareVolume ? 1 : 0);
            GL20.glUniform3f(fogEyeUniform, WeatherFogRenderer.eyeOffset(0), WeatherFogRenderer.eyeOffset(1),
                    WeatherFogRenderer.eyeOffset(2));
            GL20.glUniform3f(fogEyeFractionUniform, (float) WeatherFogRenderer.eyeFractionX(),
                    (float) WeatherFogRenderer.eyeFractionY(), (float) WeatherFogRenderer.eyeFractionZ());
            GL20.glUniform1i(hasLeeMapUniform, leeActive ? 1 : 0);
            GL20.glUniform1i(hasCavityMapUniform, cavityActive ? 1 : 0);
            GL20.glUniform1f(cavityBrakeLengthUniform, (float) SkySetting.SNOW_CAVITY_BRAKE_LENGTH.get());
            GL20.glUniform1f(cavitySwirlUniform, (float) SkySetting.SNOW_CAVITY_SWIRL.get());
            if (cavityActive) {
                GL20.glUniform2i(cavityMinUniform, FogCavityMap.publishedMinX(), FogCavityMap.publishedMinZ());
            }
            if ((leeActive || cavityActive || hasNoLeavesHeights) && farHeights != null) {
                GL20.glUniform2i(farHeightsMinUniform, farHeights.originChunkX() * CHUNK_WIDTH,
                        farHeights.originChunkZ() * CHUNK_WIDTH);
            }
            if (leeActive && farHeights != null) {
                GL20.glUniform2f(cameraFromLeeAnchorUniform, (float) (camera.x - SnowLeeMap.publishedAnchorX()),
                        (float) (camera.z - SnowLeeMap.publishedAnchorZ()));
                GL20.glUniform2f(cameraFromSmoothMinUniform, (float) (camera.x - SnowLeeMap.publishedSmoothMinX()),
                        (float) (camera.z - SnowLeeMap.publishedSmoothMinZ()));
                GL20.glUniform2f(leeWindDirectionUniform, (float) SnowLeeMap.publishedDirX(),
                        (float) SnowLeeMap.publishedDirZ());
                GL20.glUniform1f(leeBandUniform, (float) SkySetting.SNOW_LEE_BAND.get());
            }
        }
    }

    private static final class SurfaceProgram {
        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader fragment;
        private int debugModeUniform;
        private int screenSizeUniform;
        private int inverseViewProjectionUniform;
        private int cameraBlockUniform;
        private int cameraFractionUniform;
        private int windVelocityUniform;
        private int baseFallSpeedUniform;
        private int collidesUniform;
        private int volumeCornerUniform;
        private int leafPorosityUniform;
        private int hasNoLeavesHeightsUniform;
        private int hasSnowFieldUniform;
        private int fieldMaskUniform;
        private int shownMinUniform;
        private int shownMaxUniform;
        private int highestSurfaceUniform;
        private int hasLeeMapUniform;
        private int hasCavityMapUniform;
        private int cavityMinUniform;
        private int cavityBrakeLengthUniform;
        private int cavityDowndraftUniform;
        private int cameraFromLeeAnchorUniform;
        private int cameraFromSmoothMinUniform;
        private int leeWindDirectionUniform;
        private int farHeightsMinUniform;

        private void use() {
            Shader newFragment = FHShaders.getSnowDebugSurface();
            if (program == null || fragment != newFragment) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                try {
                    created.attach(FHShaders.IMAGE_V).attach(newFragment);
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                fragment = newFragment;
                program.use();
                int programId = program.programId;
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "sceneDepth"), SURFACE_SCENE_DEPTH_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "leeMap"), SURFACE_LEE_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "noLeavesHeights"), SURFACE_NO_LEAVES_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "smoothHeights"), SURFACE_SMOOTH_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cavityMap"), SURFACE_CAVITY_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shapeRows"), SURFACE_SHAPE_ROWS_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shapeVolume"), SURFACE_SHAPE_VOLUME_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "snowField"), SURFACE_SNOW_FIELD_UNIT);
                debugModeUniform = GL20.glGetUniformLocation(programId, "debugMode");
                screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
                inverseViewProjectionUniform = GL20.glGetUniformLocation(programId, "inverseViewProjection");
                cameraBlockUniform = GL20.glGetUniformLocation(programId, "cameraBlock");
                cameraFractionUniform = GL20.glGetUniformLocation(programId, "cameraFraction");
                windVelocityUniform = GL20.glGetUniformLocation(programId, "windVelocity");
                baseFallSpeedUniform = GL20.glGetUniformLocation(programId, "baseFallSpeed");
                collidesUniform = GL20.glGetUniformLocation(programId, "collides");
                volumeCornerUniform = GL20.glGetUniformLocation(programId, "volumeCorner");
                leafPorosityUniform = GL20.glGetUniformLocation(programId, "leafPorosity");
                hasNoLeavesHeightsUniform = GL20.glGetUniformLocation(programId, "hasNoLeavesHeights");
                hasSnowFieldUniform = GL20.glGetUniformLocation(programId, "hasSnowField");
                fieldMaskUniform = GL20.glGetUniformLocation(programId, "fieldMask");
                shownMinUniform = GL20.glGetUniformLocation(programId, "shownMin");
                shownMaxUniform = GL20.glGetUniformLocation(programId, "shownMax");
                highestSurfaceUniform = GL20.glGetUniformLocation(programId, "highestSurface");
                hasLeeMapUniform = GL20.glGetUniformLocation(programId, "hasLeeMap");
                hasCavityMapUniform = GL20.glGetUniformLocation(programId, "hasCavityMap");
                cavityMinUniform = GL20.glGetUniformLocation(programId, "cavityMin");
                cavityBrakeLengthUniform = GL20.glGetUniformLocation(programId, "cavityBrakeLength");
                cavityDowndraftUniform = GL20.glGetUniformLocation(programId, "cavityDowndraft");
                cameraFromLeeAnchorUniform = GL20.glGetUniformLocation(programId, "cameraFromLeeAnchor");
                cameraFromSmoothMinUniform = GL20.glGetUniformLocation(programId, "cameraFromSmoothMin");
                leeWindDirectionUniform = GL20.glGetUniformLocation(programId, "leeWindDirection");
                farHeightsMinUniform = GL20.glGetUniformLocation(programId, "farHeightsMin");
            }
            program.use();
        }

        private void setUniforms(int debugMode, RenderTarget mainTarget, Matrix4f inverseVp, Vec3 camera,
                double windDirection, double flakeWindSpeed, double baseFallSpeed, @Nullable SnowShapeVolume volume,
                @Nullable SnowField snowField, boolean hasSnowField, float highestSurface,
                @Nullable FarHeights farHeights, boolean hasNoLeavesHeights, boolean leeActive, boolean cavityActive) {
            int blockX = Mth.floor(camera.x);
            int blockY = Mth.floor(camera.y);
            int blockZ = Mth.floor(camera.z);
            GL20.glUniform1i(debugModeUniform, debugMode);
            GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            inverseVp.get(matrixBuffer);
            GL20.glUniformMatrix4fv(inverseViewProjectionUniform, false, matrixBuffer);
            GL20.glUniform3i(cameraBlockUniform, blockX, blockY, blockZ);
            GL20.glUniform3f(cameraFractionUniform, (float) (camera.x - blockX), (float) (camera.y - blockY),
                    (float) (camera.z - blockZ));
            GL20.glUniform2f(windVelocityUniform, (float) (flakeWindSpeed * Math.cos(windDirection)),
                    (float) (flakeWindSpeed * Math.sin(windDirection)));
            GL20.glUniform1f(baseFallSpeedUniform, (float) baseFallSpeed);
            GL20.glUniform1i(collidesUniform, volume != null ? 1 : 0);
            if (volume != null) {
                GL20.glUniform3i(volumeCornerUniform, volume.originX() - blockX, volume.originY() - blockY,
                        volume.originZ() - blockZ);
            }
            GL20.glUniform1f(leafPorosityUniform, (float) SkySetting.FOG_LEAF_POROSITY.get());
            GL20.glUniform1i(hasNoLeavesHeightsUniform, hasNoLeavesHeights ? 1 : 0);
            GL20.glUniform1i(hasSnowFieldUniform, hasSnowField ? 1 : 0);
            GL20.glUniform1i(fieldMaskUniform, hasSnowField && snowField != null ? snowField.size() - 1 : 0);
            if (hasSnowField) {
                GL20.glUniform3i(shownMinUniform, SnowFieldTextures.shownMinX(), SnowFieldTextures.shownMinY(),
                        SnowFieldTextures.shownMinZ());
                GL20.glUniform3i(shownMaxUniform, SnowFieldTextures.shownMaxX(), SnowFieldTextures.shownMaxY(),
                        SnowFieldTextures.shownMaxZ());
            }
            GL20.glUniform1f(highestSurfaceUniform, highestSurface);
            GL20.glUniform1i(hasLeeMapUniform, leeActive ? 1 : 0);
            GL20.glUniform1i(hasCavityMapUniform, cavityActive ? 1 : 0);
            GL20.glUniform1f(cavityBrakeLengthUniform, (float) SkySetting.SNOW_CAVITY_BRAKE_LENGTH.get());
            GL20.glUniform1f(cavityDowndraftUniform, (float) SkySetting.SNOW_CAVITY_DOWNDRAFT.get());
            if (cavityActive) {
                GL20.glUniform2i(cavityMinUniform, FogCavityMap.publishedMinX(), FogCavityMap.publishedMinZ());
            }
            if ((leeActive || cavityActive || hasNoLeavesHeights) && farHeights != null) {
                GL20.glUniform2i(farHeightsMinUniform, farHeights.originChunkX() * CHUNK_WIDTH,
                        farHeights.originChunkZ() * CHUNK_WIDTH);
            }
            if (leeActive && farHeights != null) {
                GL20.glUniform2f(cameraFromLeeAnchorUniform, (float) (camera.x - SnowLeeMap.publishedAnchorX()),
                        (float) (camera.z - SnowLeeMap.publishedAnchorZ()));
                GL20.glUniform2f(cameraFromSmoothMinUniform, (float) (camera.x - SnowLeeMap.publishedSmoothMinX()),
                        (float) (camera.z - SnowLeeMap.publishedSmoothMinZ()));
                GL20.glUniform2f(leeWindDirectionUniform, (float) SnowLeeMap.publishedDirX(),
                        (float) SnowLeeMap.publishedDirZ());
            }
        }
    }
}
