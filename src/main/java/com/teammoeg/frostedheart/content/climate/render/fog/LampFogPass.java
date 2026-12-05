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
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.teammoeg.frostedheart.bootstrap.client.FHShaders;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyDrawTimer;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyFrame;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyGlPass;
import com.teammoeg.frostedheart.content.climate.render.sky.SkySetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GLCapabilities;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * The lamp march of the weather fog, weather_fog_lamp.fsh, which draws the lamp light that the fog scatters toward the
 * eye into a target of RGBA16F at a share of the frame's resolution, set by fogLampDivisor. Each texel holds that light
 * and the distance its ray ended at, which weather_fog_composite.fsh reads around each frame pixel and adds to the fog
 * color. The pass draws between the integrate and the composite of WeatherFogRenderer, which binds the scene depth on
 * unit 0 and the froxel excesses on unit 7 for it, and reads the cascades of the lamp light field on units 9 to 13. It
 * is skipped while the field is not tracked, not faded in, or holds no lit cell, while the fog color does not come
 * from the lightmap, and while fogLampLight is 0. A target or program that cannot be made turns the pass off for the
 * session and leaves the fog as it was. The draw allocates nothing. Render thread only.
 * <p>
 * In frames it draws with snowfall on, the pass also builds the lamp froxels: an array texture of R11F_G11F_B10F with
 * a texel per froxel column and a layer per slice boundary, holding the lamp light that the fog scatters toward the
 * eye along the column's center ray up to the boundary. The snowflakes, which draw after the fog, read it to add the
 * light of the fog in front of them. weather_fog_lamp_froxels.comp builds it in one dispatch on OpenGL 4.3, and
 * weather_fog_lamp_froxels.fsh builds it in draws of seven boundaries each on OpenGL 4.1. A build that fails turns
 * itself off for the session, the compute build falling back to the draws.
 */
@OnlyIn(Dist.CLIENT)
public final class LampFogPass {
    private static final Logger LOGGER = LogUtils.getLogger();
    /**
     * The unit the composite reads the target on, and the units the march reads its inputs on.
     */
    static final int TARGET_UNIT = 6;
    private static final int SCENE_DEPTH_UNIT = 0;
    private static final int TRANSLUCENT_DEPTH_UNIT = 1;
    private static final int EXCESS_UNIT = 7;
    private static final int FIRST_CASCADE_UNIT = 9;
    private static final int CASCADES = LampLightField.CASCADE_COUNT;
    private static final int LEVELS = LampFogMarch.LIFT_LEVELS;
    /**
     * The lightmap rows of sky light 14 and 15, whose mean is the light of full sky light.
     */
    private static final int LIGHTMAP_SKY_FOURTEEN = 14;
    private static final int LIGHTMAP_SKY_FIFTEEN = 15;
    /**
     * The rays of the self test, the analytic fog it marches through, the share of its rays' lengths past the lit
     * point they aim at, its seed, and the tolerance of a channel as a share of the twin's brightest channel plus an
     * absolute part.
     */
    private static final int SELF_TEST_RAYS = 64;
    private static final float SELF_TEST_EXTINCTION = 0.02F;
    private static final float SELF_TEST_HEIGHT_SCALE = 64.0F;
    private static final double SELF_TEST_OVERSHOOT = 1.25;
    private static final long SELF_TEST_SEED = 0x1a3bL;
    private static final double SELF_TEST_RELATIVE_TOLERANCE = 0.03;
    private static final double SELF_TEST_ABSOLUTE_TOLERANCE = 2.0e-3;
    /**
     * The units the lamp froxel builds read the opaque depth tiles and the carry of the draw before on, and the image
     * unit the compute build writes the froxels through.
     */
    private static final int DEPTH_TILES_UNIT = 1;
    private static final int CARRY_UNIT = 2;
    private static final int FROXEL_IMAGE_UNIT = 0;
    /**
     * The boundaries of a draw of the OpenGL 4.1 build, its outputs with the carry, and the most draws a grid needs.
     */
    private static final int FALLBACK_SLICES = LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS;
    private static final int FALLBACK_OUTPUTS = FALLBACK_SLICES + 1;
    private static final int MAXIMUM_FALLBACK_PASSES = (FogFroxelGrid.MAXIMUM_SLICES + FALLBACK_SLICES - 1)
            / FALLBACK_SLICES;
    private static final String[] FALLBACK_OUTPUT_NAMES = {"froxelLamp0", "froxelLamp1", "froxelLamp2", "froxelLamp3",
            "froxelLamp4", "froxelLamp5", "froxelLamp6", "carryOut"};
    /**
     * The side of a work group of the compute build, and what the driver must offer it: texture units and work
     * groups along each side of a dispatch.
     */
    private static final int GROUP_SIZE = LampFogMarch.FROXEL_COMPUTE_GROUP_SIZE;
    private static final int COMPUTE_TEXTURE_UNITS = 16;
    private static final int COMPUTE_GROUPS_PER_SIDE = 256;

    private static final LampLightBinding lamps = new LampLightBinding(FIRST_CASCADE_UNIT);
    private static final int[] skyFourteenPixels = new int[LEVELS];
    private static final int[] skyFifteenPixels = new int[LEVELS];
    private static final float[] lifts = new float[3 * LEVELS];
    private static final float[] shownLifts = new float[3 * LEVELS];
    private static final float[] litLows = new float[3 * CASCADES];
    private static final float[] litHighs = new float[3 * CASCADES];
    private static final float[] litScreenNdcBounds = new float[4];
    private static final int[] litTexelBounds = new int[4];
    private static final int[] litFroxelBounds = new int[4];
    private static final int[] coarseMasks = new int[CASCADES * LampLightField.COARSE_WORDS_PER_CASCADE];
    private static final FloatBuffer matrixBuffer = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer liftBuffer = BufferUtils.createFloatBuffer(3 * LEVELS);
    private static final FloatBuffer boxBuffer = BufferUtils.createFloatBuffer(3 * CASCADES);
    private static final IntBuffer coarseMaskBuffer = BufferUtils.createIntBuffer(
            CASCADES * LampLightField.COARSE_WORDS_PER_CASCADE);
    private static final FloatBuffer selfTestOffsetBuffer = BufferUtils.createFloatBuffer(3 * SELF_TEST_RAYS);
    private static final IntBuffer viewportBuffer = BufferUtils.createIntBuffer(16);
    private static final IntBuffer scissorBoxBuffer = BufferUtils.createIntBuffer(4);
    private static final IntBuffer drawBuffers = BufferUtils.createIntBuffer(2);
    private static final IntBuffer intQueryBuffer = BufferUtils.createIntBuffer(1);
    private static final float[] liftMaxima = new float[3];
    private static final FroxelUniforms computeUniforms = new FroxelUniforms();
    private static final FroxelUniforms fallbackUniforms = new FroxelUniforms();
    private static final FroxelTargets frameFroxels = new FroxelTargets("lamp froxels");
    private static final FroxelTargets selfTestFroxels = new FroxelTargets("lamp froxel self test");
    private static final int[] fallbackOutputLocations = new int[FALLBACK_OUTPUTS];
    private static final IntBuffer fallbackDrawBuffers = BufferUtils.createIntBuffer(FALLBACK_OUTPUTS);
    private static final SkyDrawTimer froxelsTimer = new SkyDrawTimer();

    @Nullable
    private static ShaderProgram program;
    @Nullable
    private static Shader fragment;
    private static int opaqueOutput;
    private static int translucentOutput;
    private static int hasTranslucentUniform;
    private static int screenSizeUniform;
    private static int inverseViewProjectionUniform;
    private static int eyeExtinctionUniform;
    private static int heightScaleUniform;
    private static int columnCountUniform;
    private static int rowCountUniform;
    private static int sliceCountUniform;
    private static int rangeDistanceUniform;
    private static int divisorUniform;
    private static int lampDivisorUniform;
    private static int lampStepCellsUniform;
    private static int liftUniform;
    private static int litLowUniform;
    private static int litHighUniform;
    private static int coarseBitsUniform;
    private static int selfTestUniform;
    private static int selfTestOffsetsUniform;
    private static int targetTexture;
    private static int translucentTargetTexture;
    private static int targetFramebuffer;
    private static int targetWidth;
    private static int targetHeight;
    private static int selfTestTexture;
    private static int selfTestFramebuffer;
    /**
     * Whether the lightmap gave the lamp colors of this frame, the divisor of the last draw, and whether the pass
     * failed, after which it stays off for the session.
     */
    private static boolean liftsRead;
    private static int frameDivisor = 1;
    private static boolean failed;
    /**
     * The programs of the two lamp froxel builds and the shaders they were made from, the build the command picked,
     * whether a build failed, after which it stays off for the session, whether the driver offers the compute build,
     * and the frame the froxels were last built in.
     */
    private static int froxelComputeProgram;
    @Nullable
    private static FHShaders.ComputeShader froxelComputeShader;
    @Nullable
    private static ShaderProgram froxelFallbackProgram;
    @Nullable
    private static Shader froxelFallbackFragment;
    private static FroxelMode froxelMode = FroxelMode.AUTO;
    private static boolean froxelsFailed;
    private static boolean froxelsComputeFailed;
    private static boolean froxelComputeChecked;
    private static boolean froxelComputeSupported;
    private static long froxelsFrameNumber = -1L;
    private static int activeFroxelSlices;

    /**
     * Which build makes the lamp froxels: the compute build where the driver offers it and the OpenGL 4.1 draws
     * otherwise, one of the two, or none, which leaves the snow without the lamp light of the fog.
     */
    public enum FroxelMode {
        AUTO,
        COMPUTE,
        FALLBACK,
        OFF
    }

    private LampFogPass() {
    }

    /**
     * Reads the lamp color of every level from the lightmap pixels at sky light 14 and 15, as FogLight.lampLifts
     * gives them. WeatherFogRenderer calls it each frame it reads the snow fog color from the lightmap. Allocates
     * nothing.
     */
    static void readLifts(NativeImage lightPixels) {
        for (int level = 0; level < LEVELS; level++) {
            skyFourteenPixels[level] = lightPixels.getPixelRGBA(level, LIGHTMAP_SKY_FOURTEEN);
            skyFifteenPixels[level] = lightPixels.getPixelRGBA(level, LIGHTMAP_SKY_FIFTEEN);
        }
        FogLight.lampLifts(skyFourteenPixels, skyFifteenPixels, 1.0F, lifts);
        liftsRead = true;
    }

    /**
     * The textures the opaque and translucent composites read and the frame pixels per side of one of their texels.
     */
    static int targetTexture() {
        return targetTexture;
    }

    static int translucentTargetTexture() {
        return translucentTargetTexture;
    }

    static int divisor() {
        return frameDivisor;
    }

    /**
     * Inclusive coarse lamp texel bounds [minX, minY, maxX, maxY] enclosing every visible lit coarse block in the last
     * draw. The pass renders a 1-texel border around these bounds so depth-aware 2x2 upsampling never reads stale
     * texels.
     */
    static int litTexelMinX() {
        return litTexelBounds[0];
    }

    static int litTexelMinY() {
        return litTexelBounds[1];
    }

    static int litTexelMaxX() {
        return litTexelBounds[2];
    }

    static int litTexelMaxY() {
        return litTexelBounds[3];
    }

    static void clearFailure() {
        failed = false;
        froxelsFailed = false;
        froxelsComputeFailed = false;
    }

    /**
     * The lamp froxels of this frame, or 0 in a frame that did not build them.
     */
    static int activeFroxelTexture() {
        return froxelsFrameNumber == SkyFrame.frameNumber() ? frameFroxels.texture : 0;
    }

    static int litFroxelMinX() {
        return litFroxelBounds[0];
    }

    static int litFroxelMinY() {
        return litFroxelBounds[1];
    }

    static int litFroxelMaxX() {
        return litFroxelBounds[2];
    }

    static int litFroxelMaxY() {
        return litFroxelBounds[3];
    }

    static int activeFroxelSlices() {
        return froxelsFrameNumber == SkyFrame.frameNumber() ? activeFroxelSlices : 0;
    }

    /**
     * The brightest lamp color a level gives the fog in a channel, times fogLampLight, as the last lamp glow drew it.
     * It bounds the lamp light that the fog in front of a point adds.
     */
    static float shownMaxLift(int channel) {
        return liftMaxima[channel];
    }

    /**
     * Picks the build of the lamp froxels for /calculatedSky lamps froxels. A build that failed may run again.
     */
    public static String setFroxelMode(FroxelMode mode) {
        froxelMode = mode;
        if (mode != FroxelMode.OFF) {
            froxelsFailed = false;
            froxelsComputeFailed = false;
        }
        return describeFroxelMode();
    }

    /**
     * Describes the picked build of the lamp froxels and the build that runs on this driver.
     */
    public static String describeFroxelMode() {
        String picked = froxelMode.name().toLowerCase(Locale.ROOT);
        if (froxelMode == FroxelMode.OFF) {
            return "Lamp froxels: off, so the snow shows no lamp light of the fog in front of it";
        }
        if (froxelsFailed) {
            return "Lamp froxels: " + picked + ", off after an error, see the log";
        }
        boolean supported = RenderSystem.isOnRenderThread() ? isFroxelComputeSupported() : froxelComputeSupported;
        boolean compute = (froxelMode == FroxelMode.AUTO || froxelMode == FroxelMode.COMPUTE) && !froxelsComputeFailed
                && supported;
        String active = compute ? "compute (OpenGL 4.3)" : "draws of " + FALLBACK_SLICES + " boundaries (OpenGL 4.1)";
        if (froxelMode == FroxelMode.COMPUTE && !supported) {
            return "Lamp froxels: compute, which this driver does not offer, so the build is " + active;
        }
        if (froxelsComputeFailed && froxelMode != FroxelMode.FALLBACK) {
            return "Lamp froxels: " + picked + ", the compute build failed, see the log, so the build is " + active;
        }
        return "Lamp froxels: " + picked + ", the build is " + active;
    }

    /**
     * The timing of the lamp froxel builds for /calculatedSky lamps.
     */
    public static String describeFroxelTiming() {
        return "Lamp froxel builds: " + froxelsTimer.describe();
    }

    /**
     * Resets the lamp froxel build timer so new quality or froxel settings start from a clean average.
     */
    public static void resetFroxelTimer() {
        froxelsTimer.reset();
    }

    private static boolean isFroxelComputeSupported() {
        if (!froxelComputeChecked) {
            froxelComputeChecked = true;
            froxelComputeSupported = detectFroxelComputeSupport();
        }
        return froxelComputeSupported;
    }

    private static boolean detectFroxelComputeSupport() {
        GLCapabilities capabilities = GL.getCapabilities();
        if (!capabilities.OpenGL43) {
            return false;
        }
        return getInteger(GL43.GL_MAX_COMPUTE_TEXTURE_IMAGE_UNITS) >= COMPUTE_TEXTURE_UNITS
                && getInteger(GL43.GL_MAX_COMPUTE_IMAGE_UNIFORMS) >= 1
                && getInteger(GL43.GL_MAX_COMPUTE_WORK_GROUP_INVOCATIONS) >= GROUP_SIZE * GROUP_SIZE
                && getIndexedInteger(GL43.GL_MAX_COMPUTE_WORK_GROUP_COUNT, 0) >= COMPUTE_GROUPS_PER_SIDE
                && getIndexedInteger(GL43.GL_MAX_COMPUTE_WORK_GROUP_COUNT, 1) >= COMPUTE_GROUPS_PER_SIDE;
    }

    private static boolean useFroxelCompute() {
        return (froxelMode == FroxelMode.AUTO || froxelMode == FroxelMode.COMPUTE) && !froxelsComputeFailed
                && isFroxelComputeSupported();
    }

    /**
     * Marches the lamp light of the frame into the target, and into the translucent target in the same pass when a
     * translucent depth texture is supplied, then builds the lamp froxels when the snowflakes want them. The caller
     * binds the scene depth and the excesses on their units, and sets the viewport and the program back after it. The
     * framebuffer bound before is bound again, unit 1's and unit 2's 2D bindings and image unit 0 are restored, and
     * the active unit is left at 0.
     * @param snowColorFromLightmap whether the fog color of the frame came from the lightmap
     * @param translucentDepthTexture the depth texture of the translucent target, or 0 when no translucent chunks drew
     * @param opaqueDepthTiles the 16 by 16 tiles of the frame's farthest opaque depth, or 0 when none were made
     * @param snowChebyshevReach conservative Chebyshev reach in blocks of active snowflakes from the fog eye, or 0
     *        when no snowflakes draw this frame
     * @return whether the target holds the frame's lamp light, which the composites then read
     */
    static boolean draw(RenderTarget mainTarget, Matrix4f viewProjection, Matrix4f inverseViewProjection, double eyeX,
            double eyeY, double eyeZ, double eyeExtinction, double heightScale, int columnCount, int rowCount,
            int sliceCount, double rangeDistance, int froxelDivisor, boolean snowColorFromLightmap,
            int translucentDepthTexture, int opaqueDepthTiles, int opaqueDepthTileWidth, int opaqueDepthTileHeight,
            double snowChebyshevReach) {
        if (failed || !snowColorFromLightmap || !liftsRead) {
            return false;
        }
        LampLightField field = ClientLampLight.field(Minecraft.getInstance().level);
        float fade = ClientLampLight.fade();
        float strength = (float) settingValue(SkySetting.FOG_LAMP_LIGHT);
        if (field == null || !(fade > 0.0F) || !(strength > 0.0F) || !field.shaderLitBoxes(litLows, litHighs)) {
            return false;
        }
        if (!LampFogMarch.clipLitBoxesToFrustum(viewProjection, field, eyeX, eyeY, eyeZ, litLows, litHighs,
                litScreenNdcBounds)) {
            return false;
        }
        field.shaderCoarseMasks(coarseMasks);
        int divisor = divisorOf(SkySetting.FOG_LAMP_DIVISOR.get());
        float lampStepCells = stepCellsOf(SkySetting.FOG_LAMP_STEP_CELLS.get());
        int width = (mainTarget.width + divisor - 1) / divisor;
        int height = (mainTarget.height + divisor - 1) / divisor;
        LampFogMarch.litTexelBounds(litScreenNdcBounds, mainTarget.width, mainTarget.height, divisor, litTexelBounds);
        int scissorX = Math.max(0, litTexelBounds[0] - 1);
        int scissorY = Math.max(0, litTexelBounds[1] - 1);
        int scissorRight = Math.min(width - 1, litTexelBounds[2] + 1);
        int scissorTop = Math.min(height - 1, litTexelBounds[3] + 1);
        int scissorWidth = scissorRight - scissorX + 1;
        int scissorHeight = scissorTop - scissorY + 1;
        boolean useScissor = scissorX > 0 || scissorY > 0 || scissorWidth < width || scissorHeight < height;
        int previousFramebuffer = getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + TRANSLUCENT_DEPTH_UNIT);
        int previousTranslucentDepth = getInteger(GL11.GL_TEXTURE_BINDING_2D);
        lamps.save();
        try {
            if (!prepareTarget(width, height)) {
                return false;
            }
            boolean withTranslucent = translucentDepthTexture != 0;
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + TRANSLUCENT_DEPTH_UNIT);
            RenderSystem.bindTexture(withTranslucent ? translucentDepthTexture : 0);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, targetFramebuffer);
            RenderSystem.viewport(0, 0, width, height);
            use();
            setDrawBuffers(withTranslucent);
            inverseViewProjection.get(matrixBuffer);
            GL20.glUniformMatrix4fv(inverseViewProjectionUniform, false, matrixBuffer);
            GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            GL20.glUniform1f(eyeExtinctionUniform, (float) eyeExtinction);
            GL20.glUniform1f(heightScaleUniform, (float) heightScale);
            GL20.glUniform1i(columnCountUniform, columnCount);
            GL20.glUniform1i(rowCountUniform, rowCount);
            GL20.glUniform1i(sliceCountUniform, sliceCount);
            GL20.glUniform1f(rangeDistanceUniform, (float) rangeDistance);
            GL20.glUniform1i(divisorUniform, froxelDivisor);
            GL20.glUniform1i(lampDivisorUniform, divisor);
            GL20.glUniform1f(lampStepCellsUniform, lampStepCells);
            GL20.glUniform1i(hasTranslucentUniform, withTranslucent ? 1 : 0);
            GL20.glUniform1i(selfTestUniform, 0);
            setMarchUniforms(strength);
            lamps.bind(field, eyeX, eyeY, eyeZ, fade);
            if (useScissor) {
                boolean previousScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
                scissorBoxBuffer.clear();
                GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBoxBuffer);
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
                GL11.glScissor(scissorX, scissorY, scissorWidth, scissorHeight);
                try {
                    SkyGlPass.drawFullScreenQuad();
                } finally {
                    GL11.glScissor(scissorBoxBuffer.get(0), scissorBoxBuffer.get(1), scissorBoxBuffer.get(2),
                            scissorBoxBuffer.get(3));
                    if (previousScissor) {
                        GL11.glEnable(GL11.GL_SCISSOR_TEST);
                    } else {
                        GL11.glDisable(GL11.GL_SCISSOR_TEST);
                    }
                }
            } else {
                SkyGlPass.drawFullScreenQuad();
            }
            frameDivisor = divisor;
            if (snowChebyshevReach > 0.0 && froxelMode != FroxelMode.OFF && !froxelsFailed) {
                buildFrameFroxels(mainTarget, inverseViewProjection, eyeX, eyeY, eyeZ, eyeExtinction, heightScale,
                        columnCount, rowCount, sliceCount, rangeDistance, froxelDivisor, lampStepCells,
                        opaqueDepthTiles, opaqueDepthTileWidth, opaqueDepthTileHeight, field, fade,
                        snowChebyshevReach);
            }
            return true;
        } catch (RuntimeException exception) {
            failed = true;
            LOGGER.warn("The lamp glow of the weather fog stopped after an error, so the fog is drawn without it for "
                    + "the rest of the session.", exception);
            return false;
        } finally {
            lamps.restore();
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + TRANSLUCENT_DEPTH_UNIT);
            RenderSystem.bindTexture(previousTranslucentDepth);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousFramebuffer);
        }
    }

    private static int getInteger(int parameter) {
        GL11.glGetIntegerv(parameter, intQueryBuffer);
        return intQueryBuffer.get(0);
    }

    private static int getIndexedInteger(int parameter, int index) {
        GL30.glGetIntegeri_v(parameter, index, intQueryBuffer);
        return intQueryBuffer.get(0);
    }

    /**
     * Sets the lamp colors times a strength, the lit boxes, and the coarse occupancy masks on the program in use.
     */
    private static void setMarchUniforms(float strength) {
        updateShownLifts(strength);
        uploadMarchUniforms(liftUniform, litLowUniform, litHighUniform, coarseBitsUniform);
    }

    /**
     * Sets the lamp colors that the marches draw with, the lightmap's lamp colors times a strength, and the brightest
     * of them in each channel.
     */
    private static void updateShownLifts(float strength) {
        liftMaxima[0] = 0.0F;
        liftMaxima[1] = 0.0F;
        liftMaxima[2] = 0.0F;
        for (int entry = 0; entry < shownLifts.length; entry++) {
            shownLifts[entry] = strength * lifts[entry];
            liftMaxima[entry % 3] = Math.max(liftMaxima[entry % 3], shownLifts[entry]);
        }
    }

    /**
     * Sets the lamp colors of the last setMarchUniforms, the lit boxes, and the coarse occupancy masks on the program
     * in use, at the given uniform locations.
     */
    private static void uploadMarchUniforms(int liftLocation, int litLowLocation, int litHighLocation,
            int coarseBitsLocation) {
        liftBuffer.clear();
        liftBuffer.put(shownLifts);
        liftBuffer.flip();
        GL20.glUniform3fv(liftLocation, liftBuffer);
        boxBuffer.clear();
        boxBuffer.put(litLows);
        boxBuffer.flip();
        GL20.glUniform3fv(litLowLocation, boxBuffer);
        boxBuffer.clear();
        boxBuffer.put(litHighs);
        boxBuffer.flip();
        GL20.glUniform3fv(litHighLocation, boxBuffer);
        coarseMaskBuffer.clear();
        coarseMaskBuffer.put(coarseMasks);
        coarseMaskBuffer.flip();
        GL30.glUniform4uiv(coarseBitsLocation, coarseMaskBuffer);
    }

    /**
     * The pixels per side of a texel of the target for a setting's value, rounded and clamped to its range.
     */
    static int divisorOf(double value) {
        double clamped = Math.max(SkySetting.FOG_LAMP_DIVISOR.minimum(),
                Math.min(SkySetting.FOG_LAMP_DIVISOR.maximum(), value));
        return Double.isNaN(value) ? (int) SkySetting.FOG_LAMP_DIVISOR.defaultValue() : (int) Math.round(clamped);
    }

    /**
     * The cascade cell stride of the lamp fog 3D DDA march, snapped to {1, 2, 4}.
     */
    static float stepCellsOf(double value) {
        return (float) FogQuality.clampLampStepCells(value);
    }

    private static double settingValue(SkySetting setting) {
        double value = setting.get();
        if (!(value >= setting.minimum())) {
            return setting.minimum();
        }
        return Math.min(setting.maximum(), value);
    }

    static void warmupProgram() {
        use();
    }

    /**
     * Uses the program, making it first if needed, and points its samplers at their units once it links.
     */
    private static void use() {
        Shader newFragment = FHShaders.getWeatherFogLamp();
        if (program == null || fragment != newFragment) {
            if (program != null) {
                program.delete();
                program = null;
            }
            ShaderProgram created = new ShaderProgram();
            int createdOpaqueOutput;
            int createdTranslucentOutput;
            try {
                created.attach(FHShaders.IMAGE_V).attach(newFragment);
                created.linkProgram();
                // GLSL 1.50 leaves the locations of multiple fragment outputs to the linker:
                createdOpaqueOutput = GL30.glGetFragDataLocation(created.programId, "fragColor");
                createdTranslucentOutput = GL30.glGetFragDataLocation(created.programId, "translucentFragColor");
                if (createdOpaqueOutput < 0 || createdOpaqueOutput > 1 || createdTranslucentOutput < 0
                        || createdTranslucentOutput > 1 || createdOpaqueOutput == createdTranslucentOutput) {
                    throw new IllegalStateException("The lamp glow writes its outputs to the locations "
                            + createdOpaqueOutput + " and " + createdTranslucentOutput + " instead of 0 and 1");
                }
            } catch (RuntimeException exception) {
                created.delete();
                throw exception;
            }
            program = created;
            fragment = newFragment;
            opaqueOutput = createdOpaqueOutput;
            translucentOutput = createdTranslucentOutput;
            program.use();
            int programId = program.programId;
            GL20.glUniform1i(GL20.glGetUniformLocation(programId, "sceneDepth"), SCENE_DEPTH_UNIT);
            GL20.glUniform1i(GL20.glGetUniformLocation(programId, "translucentDepth"), TRANSLUCENT_DEPTH_UNIT);
            GL20.glUniform1i(GL20.glGetUniformLocation(programId, "excesses"), EXCESS_UNIT);
            lamps.locate(programId);
            hasTranslucentUniform = GL20.glGetUniformLocation(programId, "hasTranslucent");
            screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
            inverseViewProjectionUniform = GL20.glGetUniformLocation(programId, "inverseViewProjection");
            eyeExtinctionUniform = GL20.glGetUniformLocation(programId, "eyeExtinction");
            heightScaleUniform = GL20.glGetUniformLocation(programId, "heightScale");
            columnCountUniform = GL20.glGetUniformLocation(programId, "columnCount");
            rowCountUniform = GL20.glGetUniformLocation(programId, "rowCount");
            sliceCountUniform = GL20.glGetUniformLocation(programId, "sliceCount");
            rangeDistanceUniform = GL20.glGetUniformLocation(programId, "rangeDistance");
            divisorUniform = GL20.glGetUniformLocation(programId, "divisor");
            lampDivisorUniform = GL20.glGetUniformLocation(programId, "lampDivisor");
            lampStepCellsUniform = GL20.glGetUniformLocation(programId, "lampStepCells");
            liftUniform = GL20.glGetUniformLocation(programId, "lampLift");
            litLowUniform = GL20.glGetUniformLocation(programId, "lampLitLow");
            litHighUniform = GL20.glGetUniformLocation(programId, "lampLitHigh");
            coarseBitsUniform = GL20.glGetUniformLocation(programId, "lampCoarseBits");
            selfTestUniform = GL20.glGetUniformLocation(programId, "selfTest");
            selfTestOffsetsUniform = GL20.glGetUniformLocation(programId, "selfTestOffsets");
        }
        GL20.glUseProgram(program.programId);
    }

    /**
     * Makes the program of the lamp froxel build that the mode picks on this driver. A compute program that cannot be
     * made turns the compute build off for the session, and the program of the draws is made instead.
     */
    static void warmupFroxelsProgram() {
        if (froxelMode == FroxelMode.OFF || froxelsFailed) {
            return;
        }
        if (useFroxelCompute()) {
            try {
                useFroxelComputeProgram();
                return;
            } catch (RuntimeException exception) {
                disableFroxelCompute(exception);
            }
        }
        useFroxelFallbackProgram();
    }

    private static void disableFroxelCompute(RuntimeException exception) {
        froxelsComputeFailed = true;
        LOGGER.warn("The compute build of the lamp froxels stopped after an error, so the OpenGL 4.1 draws build them "
                + "for the rest of the session.", exception);
    }

    /**
     * Uses the compute program of the lamp froxels, making it first if needed, and points its samplers at their units
     * once it links.
     */
    private static void useFroxelComputeProgram() {
        FHShaders.ComputeShader newShader = FHShaders.getWeatherFogLampFroxelsCompute();
        if (froxelComputeProgram == 0 || froxelComputeShader != newShader) {
            if (froxelComputeProgram != 0) {
                GL20.glDeleteProgram(froxelComputeProgram);
                froxelComputeProgram = 0;
            }
            froxelComputeProgram = SnowfallRenderer.linkComputeProgram(newShader.shaderId());
            froxelComputeShader = newShader;
            GL20.glUseProgram(froxelComputeProgram);
            computeUniforms.locate(froxelComputeProgram);
        }
        GL20.glUseProgram(froxelComputeProgram);
    }

    /**
     * Uses the program of the OpenGL 4.1 lamp froxel draws, making it first if needed, and points its samplers at
     * their units and finds the locations of its outputs once it links.
     */
    private static void useFroxelFallbackProgram() {
        Shader newFragment = FHShaders.getWeatherFogLampFroxelsFragment();
        if (froxelFallbackProgram == null || froxelFallbackFragment != newFragment) {
            if (froxelFallbackProgram != null) {
                froxelFallbackProgram.delete();
                froxelFallbackProgram = null;
            }
            ShaderProgram created = new ShaderProgram();
            try {
                created.attach(FHShaders.IMAGE_V).attach(newFragment);
                created.linkProgram();
                // GLSL 1.50 leaves the locations of multiple fragment outputs to the linker:
                int seenLocations = 0;
                for (int output = 0; output < FALLBACK_OUTPUTS; output++) {
                    int location = GL30.glGetFragDataLocation(created.programId, FALLBACK_OUTPUT_NAMES[output]);
                    if (location < 0 || location >= FALLBACK_OUTPUTS || (seenLocations & (1 << location)) != 0) {
                        throw new IllegalStateException("The lamp froxels write " + FALLBACK_OUTPUT_NAMES[output]
                                + " to the location " + location + " instead of a free one of 0 to "
                                + (FALLBACK_OUTPUTS - 1));
                    }
                    seenLocations |= 1 << location;
                    fallbackOutputLocations[output] = location;
                }
            } catch (RuntimeException exception) {
                created.delete();
                throw exception;
            }
            froxelFallbackProgram = created;
            froxelFallbackFragment = newFragment;
            GL20.glUseProgram(created.programId);
            fallbackUniforms.locate(created.programId);
        }
        GL20.glUseProgram(froxelFallbackProgram.programId);
    }

    /**
     * Builds the lamp froxels of the frame on the build the mode picks, after the lamp glow drew with the excesses on
     * unit 7 and the cascades on units 9 to 13. A build that fails turns itself off for the session, the compute build
     * falling back to the draws. Unit 1's 2D binding is left for draw to set back. Allocates nothing.
     */
    private static void buildFrameFroxels(RenderTarget mainTarget, Matrix4f inverseViewProjection, double eyeX,
            double eyeY, double eyeZ, double eyeExtinction, double heightScale, int columnCount, int rowCount,
            int sliceCount, double rangeDistance, int froxelDivisor, float lampStepCells, int opaqueDepthTiles,
            int opaqueDepthTileWidth, int opaqueDepthTileHeight, LampLightField field, float fade,
            double snowChebyshevReach) {
        if (columnCount < 1 || rowCount < 1 || sliceCount < 1 || sliceCount > FogFroxelGrid.MAXIMUM_SLICES
                || !(rangeDistance > FogFroxelGrid.NEAR)) {
            return;
        }
        froxelsTimer.begin();
        try {
            frameFroxels.prepareTexture(columnCount, rowCount, sliceCount);
            LampFogMarch.litFroxelBounds(litScreenNdcBounds, mainTarget.width, mainTarget.height, froxelDivisor,
                    columnCount, rowCount, litFroxelBounds);
            int writeMinX = Math.max(0, litFroxelBounds[0] - LampFogMarch.FROXEL_WRITE_BORDER_COLUMNS);
            int writeMinY = Math.max(0, litFroxelBounds[1] - LampFogMarch.FROXEL_WRITE_BORDER_COLUMNS);
            int writeMaxX = Math.min(columnCount - 1, litFroxelBounds[2] + LampFogMarch.FROXEL_WRITE_BORDER_COLUMNS);
            int writeMaxY = Math.min(rowCount - 1, litFroxelBounds[3] + LampFogMarch.FROXEL_WRITE_BORDER_COLUMNS);
            int activeSlices = LampFogMarch.activeFroxelSliceCount(snowChebyshevReach, sliceCount, rangeDistance);
            float stepRatio = (float) LampFogMarch.froxelStepRatio(sliceCount, rangeDistance);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + DEPTH_TILES_UNIT);
            RenderSystem.bindTexture(opaqueDepthTiles);
            boolean computed = false;
            if (useFroxelCompute()) {
                try {
                    useFroxelComputeProgram();
                    computeUniforms.setView(inverseViewProjection, mainTarget.width, mainTarget.height,
                            froxelDivisor, opaqueDepthTiles, opaqueDepthTileWidth, opaqueDepthTileHeight);
                    computeUniforms.setGrid(columnCount, rowCount, sliceCount, rangeDistance, eyeExtinction,
                            heightScale, lampStepCells, false, stepRatio, (float) snowChebyshevReach, activeSlices,
                            writeMinX, writeMinY, writeMaxX, writeMaxY, litFroxelBounds[0], litFroxelBounds[1],
                            litFroxelBounds[2], litFroxelBounds[3]);
                    computeUniforms.lamps.bind(field, eyeX, eyeY, eyeZ, fade);
                    dispatchFroxels(frameFroxels, writeMaxX - writeMinX + 1, writeMaxY - writeMinY + 1);
                    computed = true;
                } catch (RuntimeException exception) {
                    disableFroxelCompute(exception);
                }
            }
            if (!computed) {
                frameFroxels.prepareFallback();
                useFroxelFallbackProgram();
                fallbackUniforms.setView(inverseViewProjection, mainTarget.width, mainTarget.height, froxelDivisor,
                        opaqueDepthTiles, opaqueDepthTileWidth, opaqueDepthTileHeight);
                fallbackUniforms.setGrid(columnCount, rowCount, sliceCount, rangeDistance, eyeExtinction,
                        heightScale, lampStepCells, false, stepRatio, (float) snowChebyshevReach, activeSlices,
                        writeMinX, writeMinY, writeMaxX, writeMaxY, litFroxelBounds[0], litFroxelBounds[1],
                        litFroxelBounds[2], litFroxelBounds[3]);
                fallbackUniforms.lamps.bind(field, eyeX, eyeY, eyeZ, fade);
                drawFroxels(frameFroxels, columnCount, rowCount, activeSlices, writeMinX, writeMinY, writeMaxX,
                        writeMaxY);
            }
            activeFroxelSlices = activeSlices;
            froxelsFrameNumber = SkyFrame.frameNumber();
        } catch (RuntimeException exception) {
            froxelsFailed = true;
            activeFroxelSlices = 0;
            frameFroxels.delete();
            LOGGER.warn("The lamp froxels stopped after an error, so the snow shows no lamp light of the fog for the "
                    + "rest of the session.", exception);
        } finally {
            froxelsTimer.end();
        }
    }

    /**
     * Marches every column in one dispatch of the compute program in use and writes the froxels through image unit 0,
     * whose binding is set back after it.
     */
    private static void dispatchFroxels(FroxelTargets targets, int writeWidth, int writeHeight) {
        int previousName = getIndexedInteger(GL42.GL_IMAGE_BINDING_NAME, FROXEL_IMAGE_UNIT);
        int previousLevel = getIndexedInteger(GL42.GL_IMAGE_BINDING_LEVEL, FROXEL_IMAGE_UNIT);
        int previousLayered = getIndexedInteger(GL42.GL_IMAGE_BINDING_LAYERED, FROXEL_IMAGE_UNIT);
        int previousLayer = getIndexedInteger(GL42.GL_IMAGE_BINDING_LAYER, FROXEL_IMAGE_UNIT);
        int previousAccess = getIndexedInteger(GL42.GL_IMAGE_BINDING_ACCESS, FROXEL_IMAGE_UNIT);
        int previousFormat = getIndexedInteger(GL42.GL_IMAGE_BINDING_FORMAT, FROXEL_IMAGE_UNIT);
        try {
            GL42.glBindImageTexture(FROXEL_IMAGE_UNIT, targets.texture, 0, true, 0, GL15.GL_WRITE_ONLY,
                    GL30.GL_R11F_G11F_B10F);
            GL43.glDispatchCompute((writeWidth + GROUP_SIZE - 1) / GROUP_SIZE,
                    (writeHeight + GROUP_SIZE - 1) / GROUP_SIZE, 1);
            GL42.glMemoryBarrier(GL42.GL_TEXTURE_FETCH_BARRIER_BIT | GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT);
        } finally {
            if (previousName == 0) {
                GL42.glBindImageTexture(FROXEL_IMAGE_UNIT, 0, 0, false, 0, GL15.GL_READ_ONLY, GL11.GL_RGBA8);
            } else {
                GL42.glBindImageTexture(FROXEL_IMAGE_UNIT, previousName, previousLevel, previousLayered != 0,
                        previousLayer, previousAccess, previousFormat);
            }
        }
    }

    /**
     * Marches every column in draws of up to seven boundaries with the program of the draws in use, each draw carrying
     * on from the light and the depth that the draw before it left. The viewport is left at the grid's size, and unit
     * 2's 2D binding is set back after it.
     */
    private static void drawFroxels(FroxelTargets targets, int columnCount, int rowCount, int activeSlices,
            int writeMinX, int writeMinY, int writeMaxX, int writeMaxY) {
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + CARRY_UNIT);
        int previousCarry = getInteger(GL11.GL_TEXTURE_BINDING_2D);
        int writeWidth = writeMaxX - writeMinX + 1;
        int writeHeight = writeMaxY - writeMinY + 1;
        boolean useScissor = writeMinX > 0 || writeMinY > 0 || writeWidth < columnCount || writeHeight < rowCount;
        boolean previousScissor = false;
        int savedScissorX = 0;
        int savedScissorY = 0;
        int savedScissorWidth = 0;
        int savedScissorHeight = 0;
        if (useScissor) {
            previousScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            scissorBoxBuffer.clear();
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBoxBuffer);
            savedScissorX = scissorBoxBuffer.get(0);
            savedScissorY = scissorBoxBuffer.get(1);
            savedScissorWidth = scissorBoxBuffer.get(2);
            savedScissorHeight = scissorBoxBuffer.get(3);
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(writeMinX, writeMinY, writeWidth, writeHeight);
        }
        try {
            RenderSystem.viewport(0, 0, columnCount, rowCount);
            int passes = fallbackPassCount(activeSlices);
            for (int pass = 0; pass < passes; pass++) {
                int firstSlice = FALLBACK_SLICES * pass + 1;
                int lastSlice = Math.min(activeSlices, firstSlice + FALLBACK_SLICES - 1);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, targets.framebuffers[pass]);
                setFallbackDrawBuffers(lastSlice - firstSlice + 1);
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + CARRY_UNIT);
                RenderSystem.bindTexture(targets.carryTextures[1 - (pass & 1)]);
                GL20.glUniform1i(fallbackUniforms.firstSliceUniform, firstSlice);
                GL20.glUniform1i(fallbackUniforms.lastSliceUniform, lastSlice);
                SkyGlPass.drawFullScreenQuad();
            }
        } finally {
            if (useScissor) {
                GL11.glScissor(savedScissorX, savedScissorY, savedScissorWidth, savedScissorHeight);
                if (previousScissor) {
                    GL11.glEnable(GL11.GL_SCISSOR_TEST);
                } else {
                    GL11.glDisable(GL11.GL_SCISSOR_TEST);
                }
            }
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + CARRY_UNIT);
            RenderSystem.bindTexture(previousCarry);
        }
    }

    private static int fallbackPassCount(int sliceCount) {
        return (sliceCount + FALLBACK_SLICES - 1) / FALLBACK_SLICES;
    }

    /**
     * Sends the slice outputs of a draw to the layers attached for it, the outputs past its last boundary nowhere, and
     * the carry to its texture.
     */
    private static void setFallbackDrawBuffers(int passSlices) {
        fallbackDrawBuffers.clear();
        for (int output = 0; output < FALLBACK_SLICES; output++) {
            fallbackDrawBuffers.put(fallbackOutputLocations[output],
                    output < passSlices ? GL30.GL_COLOR_ATTACHMENT0 + output : GL11.GL_NONE);
        }
        fallbackDrawBuffers.put(fallbackOutputLocations[FALLBACK_SLICES], GL30.GL_COLOR_ATTACHMENT0 + FALLBACK_SLICES);
        GL20.glDrawBuffers(fallbackDrawBuffers);
    }

    /**
     * Makes the target and its framebuffer on first use and sizes the target again whenever its size changed. A target
     * that cannot be made is deleted and logged, and the pass stays off for the session.
     * @return whether the target may be drawn
     */
    private static boolean prepareTarget(int width, int height) {
        boolean allocate = targetFramebuffer == 0;
        boolean resize = allocate || width != targetWidth || height != targetHeight;
        if (!resize) {
            return true;
        }
        if (allocate) {
            targetFramebuffer = GL30.glGenFramebuffers();
            targetTexture = GL11.glGenTextures();
            translucentTargetTexture = GL11.glGenTextures();
        }
        try {
            makeTexture(targetTexture, GL30.GL_RGBA16F, width, height, allocate);
            makeTexture(translucentTargetTexture, GL30.GL_RGBA16F, width, height, allocate);
            attachPair(targetFramebuffer, targetTexture, translucentTargetTexture, "lamp glow");
            targetWidth = width;
            targetHeight = height;
            return true;
        } catch (RuntimeException exception) {
            GL11.glDeleteTextures(targetTexture);
            GL11.glDeleteTextures(translucentTargetTexture);
            GL30.glDeleteFramebuffers(targetFramebuffer);
            targetTexture = 0;
            translucentTargetTexture = 0;
            targetFramebuffer = 0;
            failed = true;
            LOGGER.warn("The target of the lamp glow of the weather fog cannot be made, so the fog is drawn without it "
                    + "for the rest of the session.", exception);
            return false;
        }
    }

    private static void setDrawBuffers(boolean withTranslucent) {
        drawBuffers.clear();
        drawBuffers.put(opaqueOutput, GL30.GL_COLOR_ATTACHMENT0);
        drawBuffers.put(translucentOutput, withTranslucent ? GL30.GL_COLOR_ATTACHMENT1 : GL11.GL_NONE);
        GL20.glDrawBuffers(drawBuffers);
    }

    /**
     * Gives a texture of nearest filtering, clamped at its edges, storage of a size, keeping the 2D texture bound
     * before.
     */
    private static void makeTexture(int texture, int internalFormat, int width, int height, boolean setParameters) {
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            if (setParameters) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            }
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internalFormat, width, height, 0, GL11.GL_RGBA, GL11.GL_FLOAT,
                    (FloatBuffer) null);
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
        }
    }

    private static void attachPair(int framebuffer, int opaqueTexture, int translucentTexture, String name) {
        int previousFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        try {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                    opaqueTexture, 0);
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT1, GL11.GL_TEXTURE_2D,
                    translucentTexture, 0);
            int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("The " + name + " framebuffer is incomplete with status " + status);
            }
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousFramebuffer);
        }
    }

    /**
     * Attaches a texture to a framebuffer's first color attachment and checks that it is complete, keeping the draw
     * framebuffer bound before.
     */
    private static void attach(int framebuffer, int texture, String name) {
        int previousFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        try {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                    texture, 0);
            GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
            int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("The " + name + " framebuffer is incomplete with status " + status);
            }
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousFramebuffer);
        }
    }

    /**
     * Marches 64 rays aimed at lit cells of the field through an analytic fog on the GPU and with LampFogMarch, and
     * describes how far they differ. Allocates.
     */
    public static List<String> selfTest() {
        List<String> lines = new ArrayList<>();
        try {
            collectSelfTest(lines);
        } catch (RuntimeException exception) {
            lines.add("The lamp march self test stopped after an error: " + exception.getMessage());
        }
        return lines;
    }

    private static void collectSelfTest(List<String> lines) {
        Minecraft minecraft = Minecraft.getInstance();
        LampLightField field = ClientLampLight.field(minecraft.level);
        if (field == null) {
            lines.add("The lamp light field is not tracked, so the lamp march has nothing to test.");
            return;
        }
        if (failed) {
            lines.add("The lamp march is off for this session after an error.");
            return;
        }
        float fade = ClientLampLight.fade();
        if (!(fade > 0.0F) || !field.isDrained()) {
            lines.add("The lamp march self test waits for the field to read its queue and fade in.");
            return;
        }
        if (!liftsRead) {
            lines.add("The lamp march self test needs the lamp colors from the lightmap, which a frame of the weather "
                    + "fog reads.");
            return;
        }
        Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
        float lampStepCells = stepCellsOf(SkySetting.FOG_LAMP_STEP_CELLS.get());
        LampFogMarch twin = new LampFogMarch();
        twin.setStepCells(lampStepCells);
        if (!twin.prepare(field, eye.x, eye.y, eye.z)) {
            lines.add("No cell of the lamp light field is lit, so the lamp march has nothing to test.");
            return;
        }
        float[] offsets = new float[3 * SELF_TEST_RAYS];
        aimRays(field, eye, offsets);
        float[] gpuLight = new float[4 * SELF_TEST_RAYS];
        drawSelfTest(field, eye, fade, lampStepCells, offsets, gpuLight);
        float[] twinLight = new float[3];
        int matching = 0;
        int lit = 0;
        int worstRay = -1;
        double worstExcess = Double.NEGATIVE_INFINITY;
        float[] worstTwin = new float[3];
        int largestSteps = 0;
        for (int ray = 0; ray < SELF_TEST_RAYS; ray++) {
            double offsetX = offsets[3 * ray];
            double offsetY = offsets[3 * ray + 1];
            double offsetZ = offsets[3 * ray + 2];
            double length = Math.sqrt(offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ);
            if (!(length > 0.0)) {
                twinLight[0] = 0.0F;
                twinLight[1] = 0.0F;
                twinLight[2] = 0.0F;
            } else {
                double directionY = offsetY / length;
                twin.march(offsetX / length, directionY, offsetZ / length, length, fade, lifts,
                        distance -> HeightFog.opticalDepth(SELF_TEST_EXTINCTION, distance, distance * directionY,
                                SELF_TEST_HEIGHT_SCALE), twinLight);
                largestSteps = Math.max(largestSteps, twin.lastSteps());
            }
            double brightest = Math.max(twinLight[0], Math.max(twinLight[1], twinLight[2]));
            if (brightest > SELF_TEST_ABSOLUTE_TOLERANCE) {
                lit++;
            }
            double allowed = SELF_TEST_RELATIVE_TOLERANCE * brightest + SELF_TEST_ABSOLUTE_TOLERANCE;
            double excess = Double.NEGATIVE_INFINITY;
            for (int channel = 0; channel < 3; channel++) {
                excess = Math.max(excess, Math.abs(gpuLight[4 * ray + channel] - twinLight[channel]) - allowed);
            }
            if (excess <= 0.0) {
                matching++;
            }
            if (excess > worstExcess) {
                worstExcess = excess;
                worstRay = ray;
                System.arraycopy(twinLight, 0, worstTwin, 0, 3);
            }
        }
        lines.add(String.format(Locale.ROOT, "Lamp march self test (step %.0f): %d of %d rays match the twin within "
                + "%.0f%% of their brightest channel plus %.4f, %d rays lit, at most %d pieces per ray of the twin.",
                lampStepCells, matching, SELF_TEST_RAYS, SELF_TEST_RELATIVE_TOLERANCE * 100.0,
                SELF_TEST_ABSOLUTE_TOLERANCE, lit, largestSteps));
        lines.add(String.format(Locale.ROOT, "Worst ray %d toward (%.1f, %.1f, %.1f): GPU (%.4f, %.4f, %.4f), twin "
                + "(%.4f, %.4f, %.4f).", worstRay, offsets[3 * worstRay], offsets[3 * worstRay + 1],
                offsets[3 * worstRay + 2], gpuLight[4 * worstRay], gpuLight[4 * worstRay + 1],
                gpuLight[4 * worstRay + 2], worstTwin[0], worstTwin[1], worstTwin[2]));
        collectFroxelSelfTest(lines, field, eye, fade, lampStepCells, twin, offsets);
    }

    /**
     * Aims the rays at random points in the lit boxes of the cascades in turn, each ray reaching past its point by a
     * share of its length. A ray whose cascade has no lit cell takes the next cascade that has one.
     */
    private static void aimRays(LampLightField field, Vec3 eye, float[] offsets) {
        Random random = new Random(SELF_TEST_SEED);
        int[] box = new int[6];
        int count = field.activeCount();
        for (int ray = 0; ray < SELF_TEST_RAYS; ray++) {
            for (int attempt = 0; attempt < count; attempt++) {
                LampLightCascade cascade = field.cascade((ray + attempt) % count);
                if (!cascade.litBox(box)) {
                    continue;
                }
                double cellX = cascade.originX() + box[0] + random.nextDouble() * (box[3] - box[0]);
                double cellY = cascade.originY() + box[1] + random.nextDouble() * (box[4] - box[1]);
                double cellZ = cascade.originZ() + box[2] + random.nextDouble() * (box[5] - box[2]);
                double scale = SELF_TEST_OVERSHOOT;
                offsets[3 * ray] = (float) ((cellX * cascade.cellWidth() - eye.x) * scale);
                offsets[3 * ray + 1] = (float) ((cellY * cascade.cellHeight() - eye.y) * scale);
                offsets[3 * ray + 2] = (float) ((cellZ * cascade.cellWidth() - eye.z) * scale);
                break;
            }
        }
    }

    /**
     * Draws the rays of the self test into its 64 by 1 target of RGBA32F and reads the target back. Every piece of
     * state it changes is set back after it.
     */
    private static void drawSelfTest(LampLightField field, Vec3 eye, float fade, float lampStepCells, float[] offsets,
            float[] light) {
        SkyGlPass selfTestPass = new SkyGlPass(1);
        selfTestPass.begin();
        int previousDrawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousReadFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        viewportBuffer.clear();
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewportBuffer);
        int viewportX = viewportBuffer.get(0);
        int viewportY = viewportBuffer.get(1);
        int viewportWidth = viewportBuffer.get(2);
        int viewportHeight = viewportBuffer.get(3);
        lamps.save();
        try {
            if (selfTestFramebuffer == 0) {
                selfTestFramebuffer = GL30.glGenFramebuffers();
                selfTestTexture = GL11.glGenTextures();
                makeTexture(selfTestTexture, GL30.GL_RGBA32F, SELF_TEST_RAYS, 1, true);
                attach(selfTestFramebuffer, selfTestTexture, "lamp march self test");
            }
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, selfTestFramebuffer);
            RenderSystem.viewport(0, 0, SELF_TEST_RAYS, 1);
            use();
            setDrawBuffers(false);
            GL20.glUniform1f(eyeExtinctionUniform, SELF_TEST_EXTINCTION);
            GL20.glUniform1f(heightScaleUniform, SELF_TEST_HEIGHT_SCALE);
            GL20.glUniform1f(lampStepCellsUniform, lampStepCells);
            GL20.glUniform1i(hasTranslucentUniform, 0);
            GL20.glUniform1i(selfTestUniform, 1);
            selfTestOffsetBuffer.clear();
            selfTestOffsetBuffer.put(offsets);
            selfTestOffsetBuffer.flip();
            GL20.glUniform3fv(selfTestOffsetsUniform, selfTestOffsetBuffer);
            field.shaderLitBoxes(litLows, litHighs);
            field.shaderCoarseMasks(coarseMasks);
            setMarchUniforms(1.0F);
            lamps.bind(field, eye.x, eye.y, eye.z, fade);
            SkyGlPass.drawFullScreenQuad();
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, selfTestFramebuffer);
            FloatBuffer readback = BufferUtils.createFloatBuffer(4 * SELF_TEST_RAYS);
            GL11.glReadPixels(0, 0, SELF_TEST_RAYS, 1, GL11.GL_RGBA, GL11.GL_FLOAT, readback);
            readback.get(light);
        } finally {
            lamps.restore();
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDrawFramebuffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFramebuffer);
            RenderSystem.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
            selfTestPass.end();
        }
    }

    /**
     * Builds the lamp froxels of the self test's rays through its analytic fog on the build the mode picks, and
     * describes how far every boundary of every ray differs from LampFogMarch.marchFroxels. The grid takes the slices
     * and the range of the frame's froxels. Allocates.
     */
    private static void collectFroxelSelfTest(List<String> lines, LampLightField field, Vec3 eye, float fade,
            float lampStepCells, LampFogMarch twin, float[] offsets) {
        if (froxelMode == FroxelMode.OFF) {
            lines.add("The lamp froxels are off, so their self test is skipped.");
            return;
        }
        if (froxelsFailed) {
            lines.add("The lamp froxels are off for this session after an error.");
            return;
        }
        int frameSlices = WeatherFogRenderer.froxelSliceCount();
        int sliceCount = frameSlices >= 1 && frameSlices <= FogFroxelGrid.MAXIMUM_SLICES ? frameSlices
                : FogFroxelGrid.DEFAULT_SLICES;
        double frameRange = WeatherFogRenderer.froxelRangeDistance();
        double rangeDistance = frameRange > FogFroxelGrid.NEAR ? frameRange : FogFroxelGrid.DEFAULT_RANGE;
        float[] gpuSlices = new float[3 * SELF_TEST_RAYS * sliceCount];
        boolean computed = drawFroxelSelfTest(field, eye, fade, lampStepCells, offsets, sliceCount, rangeDistance,
                gpuSlices);
        float[] twinSlices = new float[3 * sliceCount];
        int matching = 0;
        int worstRay = -1;
        int worstSlice = -1;
        double worstExcess = Double.NEGATIVE_INFINITY;
        float[] worstTwin = new float[3];
        float[] worstGpu = new float[3];
        int largestSteps = 0;
        for (int ray = 0; ray < SELF_TEST_RAYS; ray++) {
            double offsetX = offsets[3 * ray];
            double offsetY = offsets[3 * ray + 1];
            double offsetZ = offsets[3 * ray + 2];
            double length = Math.sqrt(offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ);
            if (!(length > 0.0)) {
                Arrays.fill(twinSlices, 0.0F);
            } else {
                double directionY = offsetY / length;
                twin.marchFroxels(offsetX / length, directionY, offsetZ / length, length, sliceCount, rangeDistance,
                        fade, lifts, distance -> HeightFog.opticalDepth(SELF_TEST_EXTINCTION, distance,
                                distance * directionY, SELF_TEST_HEIGHT_SCALE), twinSlices);
                largestSteps = Math.max(largestSteps, twin.lastSteps());
            }
            for (int slice = 0; slice < sliceCount; slice++) {
                int twinBase = 3 * slice;
                int gpuBase = 3 * (slice * SELF_TEST_RAYS + ray);
                double brightest = Math.max(twinSlices[twinBase], Math.max(twinSlices[twinBase + 1],
                        twinSlices[twinBase + 2]));
                double allowed = SELF_TEST_RELATIVE_TOLERANCE * brightest + SELF_TEST_ABSOLUTE_TOLERANCE;
                double excess = Double.NEGATIVE_INFINITY;
                for (int channel = 0; channel < 3; channel++) {
                    excess = Math.max(excess, Math.abs(gpuSlices[gpuBase + channel] - twinSlices[twinBase + channel])
                            - allowed);
                }
                if (excess <= 0.0) {
                    matching++;
                }
                if (excess > worstExcess) {
                    worstExcess = excess;
                    worstRay = ray;
                    worstSlice = slice;
                    System.arraycopy(twinSlices, twinBase, worstTwin, 0, 3);
                    System.arraycopy(gpuSlices, gpuBase, worstGpu, 0, 3);
                }
            }
        }
        lines.add(String.format(Locale.ROOT, "Lamp froxel self test on the %s: %d of %d boundaries of %d rays over "
                + "%d slices to %.0f blocks match the twin within %.0f%% of their brightest channel plus %.4f, at most "
                + "%d pieces per ray of the twin.", computed ? "compute build" : "OpenGL 4.1 draws", matching,
                SELF_TEST_RAYS * sliceCount, SELF_TEST_RAYS, sliceCount, rangeDistance,
                SELF_TEST_RELATIVE_TOLERANCE * 100.0, SELF_TEST_ABSOLUTE_TOLERANCE, largestSteps));
        lines.add(String.format(Locale.ROOT, "Worst boundary %d of ray %d: GPU (%.4f, %.4f, %.4f), twin (%.4f, %.4f, "
                + "%.4f).", worstSlice + 1, worstRay, worstGpu[0], worstGpu[1], worstGpu[2], worstTwin[0],
                worstTwin[1], worstTwin[2]));
    }

    /**
     * Builds the lamp froxels of the self test's rays on a 64 by 1 grid through the analytic fog alone, on the build
     * the mode picks, and reads them back, boundary by boundary and ray by ray. Every piece of state it changes is set
     * back after it.
     * @return whether the compute build made them, false where the draws did
     */
    private static boolean drawFroxelSelfTest(LampLightField field, Vec3 eye, float fade, float lampStepCells,
            float[] offsets, int sliceCount, double rangeDistance, float[] slices) {
        SkyGlPass selfTestPass = new SkyGlPass(CARRY_UNIT + 1);
        selfTestPass.begin();
        int previousDrawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        viewportBuffer.clear();
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewportBuffer);
        int viewportX = viewportBuffer.get(0);
        int viewportY = viewportBuffer.get(1);
        int viewportWidth = viewportBuffer.get(2);
        int viewportHeight = viewportBuffer.get(3);
        lamps.save();
        boolean computed = false;
        try {
            selfTestFroxels.prepareTexture(SELF_TEST_RAYS, 1, sliceCount);
            field.shaderLitBoxes(litLows, litHighs);
            field.shaderCoarseMasks(coarseMasks);
            updateShownLifts(1.0F);
            selfTestOffsetBuffer.clear();
            selfTestOffsetBuffer.put(offsets);
            selfTestOffsetBuffer.flip();
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + DEPTH_TILES_UNIT);
            RenderSystem.bindTexture(0);
            if (useFroxelCompute()) {
                try {
                    useFroxelComputeProgram();
                    computeUniforms.setSelfTest(sliceCount, rangeDistance, lampStepCells);
                    computeUniforms.lamps.bind(field, eye.x, eye.y, eye.z, fade);
                    dispatchFroxels(selfTestFroxels, SELF_TEST_RAYS, 1);
                    GL42.glMemoryBarrier(GL42.GL_TEXTURE_UPDATE_BARRIER_BIT);
                    computed = true;
                } catch (RuntimeException exception) {
                    disableFroxelCompute(exception);
                }
            }
            if (!computed) {
                selfTestFroxels.prepareFallback();
                useFroxelFallbackProgram();
                fallbackUniforms.setSelfTest(sliceCount, rangeDistance, lampStepCells);
                fallbackUniforms.lamps.bind(field, eye.x, eye.y, eye.z, fade);
                drawFroxels(selfTestFroxels, SELF_TEST_RAYS, 1, sliceCount, 0, 0, SELF_TEST_RAYS - 1, 0);
            }
            int previousArray = getInteger(GL30.GL_TEXTURE_BINDING_2D_ARRAY);
            try {
                GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, selfTestFroxels.texture);
                FloatBuffer readback = BufferUtils.createFloatBuffer(slices.length);
                GL11.glGetTexImage(GL30.GL_TEXTURE_2D_ARRAY, 0, GL11.GL_RGB, GL11.GL_FLOAT, readback);
                readback.get(slices);
            } finally {
                GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, previousArray);
            }
        } finally {
            lamps.restore();
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDrawFramebuffer);
            RenderSystem.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
            selfTestPass.end();
        }
        return computed;
    }

    /**
     * The uniforms of the program of one lamp froxel build, found again whenever the program is made again. The
     * compute program has no carry and no slices to march between, whose locations are -1 there.
     */
    private static final class FroxelUniforms {
        private final LampLightBinding lamps = new LampLightBinding(FIRST_CASCADE_UNIT);
        private int screenSizeUniform;
        private int inverseViewProjectionUniform;
        private int eyeExtinctionUniform;
        private int heightScaleUniform;
        private int lampStepCellsUniform;
        private int columnCountUniform;
        private int rowCountUniform;
        private int sliceCountUniform;
        private int rangeDistanceUniform;
        private int divisorUniform;
        private int hasOpaqueDepthTilesUniform;
        private int opaqueDepthTileSizeUniform;
        private int liftUniform;
        private int litLowUniform;
        private int litHighUniform;
        private int coarseBitsUniform;
        private int selfTestUniform;
        private int selfTestOffsetsUniform;
        private int froxelStepRatioUniform;
        private int snowChebyshevReachUniform;
        private int activeSliceCountUniform;
        private int froxelWriteOriginUniform;
        private int froxelWriteLimitUniform;
        private int litFroxelBoundsUniform;
        private int firstSliceUniform;
        private int lastSliceUniform;

        /**
         * Points the samplers of the program in use at their units and finds its uniforms.
         */
        private void locate(int programId) {
            GL20.glUniform1i(GL20.glGetUniformLocation(programId, "excesses"), EXCESS_UNIT);
            GL20.glUniform1i(GL20.glGetUniformLocation(programId, "opaqueDepthTiles"), DEPTH_TILES_UNIT);
            GL20.glUniform1i(GL20.glGetUniformLocation(programId, "carryInput"), CARRY_UNIT);
            lamps.locate(programId);
            screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
            inverseViewProjectionUniform = GL20.glGetUniformLocation(programId, "inverseViewProjection");
            eyeExtinctionUniform = GL20.glGetUniformLocation(programId, "eyeExtinction");
            heightScaleUniform = GL20.glGetUniformLocation(programId, "heightScale");
            lampStepCellsUniform = GL20.glGetUniformLocation(programId, "lampStepCells");
            columnCountUniform = GL20.glGetUniformLocation(programId, "columnCount");
            rowCountUniform = GL20.glGetUniformLocation(programId, "rowCount");
            sliceCountUniform = GL20.glGetUniformLocation(programId, "sliceCount");
            rangeDistanceUniform = GL20.glGetUniformLocation(programId, "rangeDistance");
            divisorUniform = GL20.glGetUniformLocation(programId, "divisor");
            hasOpaqueDepthTilesUniform = GL20.glGetUniformLocation(programId, "hasOpaqueDepthTiles");
            opaqueDepthTileSizeUniform = GL20.glGetUniformLocation(programId, "opaqueDepthTileSize");
            liftUniform = GL20.glGetUniformLocation(programId, "lampLift");
            litLowUniform = GL20.glGetUniformLocation(programId, "lampLitLow");
            litHighUniform = GL20.glGetUniformLocation(programId, "lampLitHigh");
            coarseBitsUniform = GL20.glGetUniformLocation(programId, "lampCoarseBits");
            selfTestUniform = GL20.glGetUniformLocation(programId, "selfTest");
            selfTestOffsetsUniform = GL20.glGetUniformLocation(programId, "selfTestOffsets");
            froxelStepRatioUniform = GL20.glGetUniformLocation(programId, "froxelStepRatio");
            snowChebyshevReachUniform = GL20.glGetUniformLocation(programId, "snowChebyshevReach");
            activeSliceCountUniform = GL20.glGetUniformLocation(programId, "activeSliceCount");
            froxelWriteOriginUniform = GL20.glGetUniformLocation(programId, "froxelWriteOrigin");
            froxelWriteLimitUniform = GL20.glGetUniformLocation(programId, "froxelWriteLimit");
            litFroxelBoundsUniform = GL20.glGetUniformLocation(programId, "litFroxelBounds");
            firstSliceUniform = GL20.glGetUniformLocation(programId, "firstSlice");
            lastSliceUniform = GL20.glGetUniformLocation(programId, "lastSlice");
        }

        /**
         * Sets how the columns' rays leave the eye and where the opaque scene ends them on the program in use.
         * @param opaqueDepthTiles the opaque depth tiles bound on unit 1, or 0 when the frame made none
         */
        private void setView(Matrix4f inverseViewProjection, float screenWidth, float screenHeight, int froxelDivisor,
                int opaqueDepthTiles, int opaqueDepthTileWidth, int opaqueDepthTileHeight) {
            inverseViewProjection.get(matrixBuffer);
            GL20.glUniformMatrix4fv(inverseViewProjectionUniform, false, matrixBuffer);
            GL20.glUniform2f(screenSizeUniform, screenWidth, screenHeight);
            GL20.glUniform1i(divisorUniform, froxelDivisor);
            GL20.glUniform1i(hasOpaqueDepthTilesUniform, opaqueDepthTiles != 0 ? 1 : 0);
            GL20.glUniform2i(opaqueDepthTileSizeUniform, opaqueDepthTileWidth, opaqueDepthTileHeight);
        }

        /**
         * Sets the grid, the fog, the lamp colors of the last updateShownLifts, the lit boxes and the coarse masks on
         * the program in use.
         */
        private void setGrid(int columnCount, int rowCount, int sliceCount, double rangeDistance, double eyeExtinction,
                double heightScale, float lampStepCells, boolean selfTest, float froxelStepRatio,
                float snowChebyshevReach, int activeSliceCount, int writeMinX, int writeMinY, int writeMaxX,
                int writeMaxY, int litMinX, int litMinY, int litMaxX, int litMaxY) {
            GL20.glUniform1i(columnCountUniform, columnCount);
            GL20.glUniform1i(rowCountUniform, rowCount);
            GL20.glUniform1i(sliceCountUniform, sliceCount);
            GL20.glUniform1f(rangeDistanceUniform, (float) rangeDistance);
            GL20.glUniform1f(eyeExtinctionUniform, (float) eyeExtinction);
            GL20.glUniform1f(heightScaleUniform, (float) heightScale);
            GL20.glUniform1f(lampStepCellsUniform, lampStepCells);
            GL20.glUniform1i(selfTestUniform, selfTest ? 1 : 0);
            GL20.glUniform1f(froxelStepRatioUniform, froxelStepRatio);
            GL20.glUniform1f(snowChebyshevReachUniform, snowChebyshevReach);
            GL20.glUniform1i(activeSliceCountUniform, activeSliceCount);
            GL20.glUniform2i(froxelWriteOriginUniform, writeMinX, writeMinY);
            GL20.glUniform2i(froxelWriteLimitUniform, writeMaxX, writeMaxY);
            GL20.glUniform4i(litFroxelBoundsUniform, litMinX, litMinY, litMaxX, litMaxY);
            uploadMarchUniforms(liftUniform, litLowUniform, litHighUniform, coarseBitsUniform);
        }

        /**
         * Sets the self test's 64 by 1 grid, its analytic fog and its rays on the program in use.
         */
        private void setSelfTest(int sliceCount, double rangeDistance, float lampStepCells) {
            float stepRatio = (float) LampFogMarch.froxelStepRatio(sliceCount, rangeDistance);
            GL20.glUniform1i(hasOpaqueDepthTilesUniform, 0);
            GL20.glUniform3fv(selfTestOffsetsUniform, selfTestOffsetBuffer);
            setGrid(SELF_TEST_RAYS, 1, sliceCount, rangeDistance, SELF_TEST_EXTINCTION, SELF_TEST_HEIGHT_SCALE,
                    lampStepCells, true, stepRatio, 0.0F, sliceCount, 0, 0, SELF_TEST_RAYS - 1, 0, 0, 0,
                    SELF_TEST_RAYS - 1, 0);
        }
    }

    /**
     * The lamp froxels of a grid, an array texture of R11F_G11F_B10F with a layer per slice boundary, and for the
     * OpenGL 4.1 draws the two carry textures of RGBA16F they alternate between and a framebuffer per draw. The texture
     * is made on first use and sized again whenever the grid changed. The carries and framebuffers are made when the
     * draws first run and made and attached again whenever the grid changed.
     */
    private static final class FroxelTargets {
        private final String name;
        private final int[] carryTextures = new int[2];
        private final int[] framebuffers = new int[MAXIMUM_FALLBACK_PASSES];
        private int texture;
        private int columnCount;
        private int rowCount;
        private int sliceCount;
        private boolean fallbackReady;

        private FroxelTargets(String name) {
            this.name = name;
        }

        /**
         * Makes the array texture on first use and sizes it again whenever the grid changed, keeping the array texture
         * bound to the active unit before.
         */
        private void prepareTexture(int columns, int rows, int slices) {
            if (texture != 0 && columns == columnCount && rows == rowCount && slices == sliceCount) {
                return;
            }
            if (texture == 0) {
                texture = GL11.glGenTextures();
            }
            int previousTexture = getInteger(GL30.GL_TEXTURE_BINDING_2D_ARRAY);
            try {
                GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, texture);
                GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL12.GL_TEXTURE_MAX_LEVEL, 0);
                GL12.glTexImage3D(GL30.GL_TEXTURE_2D_ARRAY, 0, GL30.GL_R11F_G11F_B10F, columns, rows, slices, 0,
                        GL11.GL_RGB, GL11.GL_FLOAT, (FloatBuffer) null);
            } finally {
                GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, previousTexture);
            }
            columnCount = columns;
            rowCount = rows;
            sliceCount = slices;
            fallbackReady = false;
        }

        /**
         * Makes the carries and the framebuffers of the draws for the grid of the last prepareTexture when they are not
         * ready for it, attaching to each framebuffer the layers of its draw's boundaries and the carry it writes.
         * Keeps the draw framebuffer bound before.
         */
        private void prepareFallback() {
            if (fallbackReady) {
                return;
            }
            if (carryTextures[0] == 0) {
                carryTextures[0] = GL11.glGenTextures();
                carryTextures[1] = GL11.glGenTextures();
                for (int pass = 0; pass < MAXIMUM_FALLBACK_PASSES; pass++) {
                    framebuffers[pass] = GL30.glGenFramebuffers();
                }
            }
            makeTexture(carryTextures[0], GL30.GL_RGBA16F, columnCount, rowCount, true);
            makeTexture(carryTextures[1], GL30.GL_RGBA16F, columnCount, rowCount, true);
            int previousFramebuffer = getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            try {
                int passes = fallbackPassCount(sliceCount);
                for (int pass = 0; pass < passes; pass++) {
                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffers[pass]);
                    int firstSlice = FALLBACK_SLICES * pass + 1;
                    for (int output = 0; output < FALLBACK_SLICES; output++) {
                        int slice = firstSlice + output;
                        boolean attached = slice <= sliceCount;
                        GL30.glFramebufferTextureLayer(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0 + output,
                                attached ? texture : 0, 0, attached ? slice - 1 : 0);
                    }
                    GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0 + FALLBACK_SLICES,
                            GL11.GL_TEXTURE_2D, carryTextures[pass & 1], 0);
                    int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
                    if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                        throw new IllegalStateException("The " + name + " framebuffer of draw " + pass
                                + " is incomplete with status " + status);
                    }
                }
            } finally {
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousFramebuffer);
            }
            fallbackReady = true;
        }

        private void delete() {
            if (texture != 0) {
                GL11.glDeleteTextures(texture);
                texture = 0;
            }
            if (carryTextures[0] != 0) {
                GL11.glDeleteTextures(carryTextures[0]);
                GL11.glDeleteTextures(carryTextures[1]);
                carryTextures[0] = 0;
                carryTextures[1] = 0;
                for (int pass = 0; pass < MAXIMUM_FALLBACK_PASSES; pass++) {
                    GL30.glDeleteFramebuffers(framebuffers[pass]);
                    framebuffers[pass] = 0;
                }
            }
            columnCount = 0;
            rowCount = 0;
            sliceCount = 0;
            fallbackReady = false;
        }
    }
}
