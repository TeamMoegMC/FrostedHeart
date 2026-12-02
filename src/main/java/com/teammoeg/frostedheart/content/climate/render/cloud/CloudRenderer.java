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

package com.teammoeg.frostedheart.content.climate.render.cloud;

import com.lowdragmc.lowdraglib.client.shader.management.Shader;
import com.lowdragmc.lowdraglib.client.shader.management.ShaderProgram;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.logging.LogUtils;
import com.teammoeg.frostedheart.bootstrap.client.FHShaders;
import com.teammoeg.frostedheart.content.climate.render.fog.ClimateWeather;
import com.teammoeg.frostedheart.content.climate.render.fog.WeatherFogRenderer;
import com.teammoeg.frostedheart.content.climate.render.sky.CalculatedSkyRenderer;
import com.teammoeg.frostedheart.content.climate.render.sky.CalculatedSkyScreenshots;
import com.teammoeg.frostedheart.content.climate.render.sky.LightPillarSources;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyDrawTimer;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyFrame;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyGlPass;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyLight;
import com.teammoeg.frostedheart.content.climate.render.sky.SkySetting;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyTables;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyViewSet;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.mixin.minecraft.accessors.BiomeManagerAccessor;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.concurrent.CompletableFuture;

/**
 * Renders the volumetric cloud deck into an upper-hemisphere RGBA16F cubemap for linear-HDR integration inside
 * calculated_sky.fsh, and provides cloud-occluded moon and star passes. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class CloudRenderer {
    private static final Logger LOGGER = LogUtils.getLogger();
    /**
     * Raw OpenGL texture unit used for the cloud cubemap, outside GlStateManager's 12-unit 2D texture cache.
     */
    public static final int CLOUD_CUBE_UNIT = 12;
    private static final int STAGE1_FACE_SIZE = 256;
    private static final int[] ACTIVE_FACES = {
            CloudGeometry.FACE_POSITIVE_X,
            CloudGeometry.FACE_NEGATIVE_X,
            CloudGeometry.FACE_POSITIVE_Y,
            CloudGeometry.FACE_POSITIVE_Z,
            CloudGeometry.FACE_NEGATIVE_Z
    };

    private static final SkyDrawTimer timer = new SkyDrawTimer();
    private static final IntBuffer viewportBuffer = BufferUtils.createIntBuffer(16);
    private static final ByteBuffer colorMaskBuffer = BufferUtils.createByteBuffer(4);
    private static final FloatBuffer clearColorBuffer = BufferUtils.createFloatBuffer(4);
    private static final Matrix4f modelViewProjection = new Matrix4f();
    private static final Matrix3f skyToWorld = new Matrix3f();
    private static final FloatBuffer matrix4Buffer = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer matrix3Buffer = BufferUtils.createFloatBuffer(9);

    private static int cloudCubeTexture;
    private static int cloudCubeSize;
    private static int cubeFramebuffer;
    private static int dummyCubeTexture;
    private static int emptyVao;
    private static int shapeNoiseTexture;
    private static int weatherMapTexture;

    private static boolean noiseBuilt;
    private static boolean noiseFailed;
    @Nullable
    private static CompletableFuture<BuiltNoise> noiseGeneration;
    @Nullable
    private static ByteBuffer pendingShapeBuffer;
    @Nullable
    private static ByteBuffer pendingWeatherBuffer;
    private static double noiseBuildMilliseconds;

    private static final CloudMotion motion = new CloudMotion();
    private static final CloudLighting lighting = new CloudLighting();
    private static final float[] aerialParams = new float[4];
    private static WeakReference<ClientLevel> motionLevel = new WeakReference<>(null);
    private static long lastMotionNanos;

    private record BuiltNoise(ByteBuffer shapeBuffer, ByteBuffer weatherBuffer, double buildMilliseconds) {
    }

    @Nullable
    private static ShaderProgram marchProgram;
    @Nullable
    private static Shader marchShader;
    @Nullable
    private static ShaderProgram marchUniformsProgram;
    private static int marchFaceIndexUniform;
    private static int marchFaceSizeUniform;
    private static int marchCameraPositionUniform;
    private static int marchBaseAltitudeUniform;
    private static int marchThicknessUniform;
    private static int marchCurvatureRadiusUniform;
    private static int marchParallaxScaleUniform;
    private static int marchSunDirectionUniform;
    private static int marchCloudScrollUniform;
    private static int marchMorphPhaseUniform;
    private static int marchWindDirectionUniform;
    private static int marchGlobalCoverageUniform;
    private static int marchGlobalCloudTypeUniform;
    private static int marchGlobalDensityScaleUniform;
    private static int marchDirectLightUniform;
    private static int marchSkyTopLightUniform;
    private static int marchSkyHorizonLightUniform;
    private static int marchGroundBounceLightUniform;
    private static int marchPhaseParamsUniform;
    private static int marchScatteringParamsUniform;

    @Nullable
    private static ShaderProgram moonProgram;
    @Nullable
    private static Shader moonVertexShader;
    @Nullable
    private static Shader moonFragmentShader;
    @Nullable
    private static ShaderProgram moonUniformsProgram;
    private static int moonMvpUniform;
    private static int moonSkyToWorldUniform;
    private static int moonUvRectUniform;
    private static int moonColorModulatorUniform;

    @Nullable
    private static ShaderProgram starsProgram;
    @Nullable
    private static Shader starsVertexShader;
    @Nullable
    private static Shader starsFragmentShader;
    @Nullable
    private static ShaderProgram starsUniformsProgram;
    private static int starsMvpUniform;
    private static int starsSkyToWorldUniform;
    private static int starsColorModulatorUniform;

    private static boolean shadersWarmed;
    private static boolean failed;
    private static long drawnFrameNumber = -1L;
    private static long allocationFrameNumber = -1L;
    private static long frameAllocatedBytes;
    private static long lastFrameAllocatedBytes;
    private static boolean savedSeamless;
    private static int savedCubeBinding;

    private CloudRenderer() {
    }

    /**
     * Whether volumetric clouds are enabled by config, video settings, dimension, and shader-pack state.
     */
    private static boolean isEnabled(@Nullable ClientLevel level) {
        return level != null
                && !failed
                && !noiseFailed
                && SkySetting.CLOUDS_ENABLED.isOn()
                && Minecraft.getInstance().options.getCloudsType() != CloudStatus.OFF
                && CalculatedSkyRenderer.isAllowed(level);
    }

    /**
     * Whether volumetric clouds are active for the given level. Respects calculatedSky, cloudsEnabled, vanilla's
     * Clouds video setting, Oculus shader packs, dimension, earlier errors, and async noise readiness.
     */
    public static boolean isActive(@Nullable ClientLevel level) {
        return isEnabled(level) && noiseBuilt;
    }

    /**
     * Whether volumetric clouds were updated and bound for the current frame's sky draw.
     */
    public static boolean isDrawnThisFrame() {
        return drawnFrameNumber == SkyFrame.frameNumber();
    }

    /**
     * Starts async cloud noise generation, compiles cloud shaders, and allocates the dummy cubemap behind
     * ReceivingLevelScreen so entering a world does not stall on first sky render. Never blocks on a cubemap march.
     */
    public static void prepareWorldEntry(ClientLevel level) {
        if (!isEnabled(level)) {
            return;
        }
        try {
            pollNoiseGeneration();
            ensureDummyCubemap();
            ensureCloudCubemap(STAGE1_FACE_SIZE);
            ensureEmptyVao();
            if (noiseBuilt) {
                ensureNoiseTextures();
            }
            if (!shadersWarmed) {
                int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
                try {
                    marchProgram().use();
                    moonProgram().use();
                    starsProgram().use();
                } finally {
                    GL20.glUseProgram(previousProgram);
                }
                shadersWarmed = true;
            }
        } catch (RuntimeException exception) {
            fail("warming up shaders", exception);
        }
    }

    /**
     * Whether the cloud renderer has finished world-entry shader warmup and async noise generation. Never waits for an
     * initial cubemap flush, so joining underground or underwater cannot stall ReceivingLevelScreen.
     */
    public static boolean isReadyForWorldEntry(ClientLevel level, StringJoiner pending) {
        if (!isEnabled(level)) {
            return true;
        }
        boolean ready = true;
        if (!shadersWarmed) {
            pending.add("cloud shaders");
            ready = false;
        }
        if (!noiseBuilt && !noiseFailed) {
            pending.add("cloud noise");
            ready = false;
        }
        return ready;
    }

    /**
     * Updates the cloud cubemap for the current frame when active and returns the cubemap texture handle to bind on
     * CLOUD_CUBE_UNIT (either the active cloud cubemap or the 1x1 transparent dummy cubemap).
     */
    public static int prepareForSky(ClientLevel level, Camera camera, SkyFrame frame, SkyViewSet views,
            SkyTables lowDepthTables, SkyTables highDepthTables, double viewBlend, double depthBlend,
            float partialTick) {
        long currentFrame = SkyFrame.frameNumber();
        if (allocationFrameNumber != currentFrame) {
            lastFrameAllocatedBytes = frameAllocatedBytes;
            frameAllocatedBytes = 0L;
            allocationFrameNumber = currentFrame;
        }
        aerialParams[3] = 0.0F;
        long allocatedBefore = LightPillarSources.allocatedBytes();
        try {
            ensureDummyCubemap();
            if (!isEnabled(level)) {
                return dummyCubeTexture;
            }
            pollNoiseGeneration();
            if (!noiseBuilt) {
                return dummyCubeTexture;
            }
            ensureNoiseTextures();
            if (shapeNoiseTexture == 0 || weatherMapTexture == 0) {
                return dummyCubeTexture;
            }
            updateMotion(level, partialTick);
            ensureCloudCubemap(STAGE1_FACE_SIZE);
            ensureEmptyVao();
            timer.begin();
            try {
                marchCubemap(level, camera, frame, views, lowDepthTables, highDepthTables, viewBlend, depthBlend);
            } finally {
                timer.end();
            }
            drawnFrameNumber = currentFrame;
            return cloudCubeTexture;
        } catch (RuntimeException exception) {
            aerialParams[3] = 0.0F;
            fail("marching clouds", exception);
            return dummyCubeTexture;
        } finally {
            frameAllocatedBytes += LightPillarSources.allocatedBytes() - allocatedBefore;
        }
    }

    /**
     * Curved-shell aerial perspective parameters for calculated_sky.fsh: (observerRadius, deltaMid, deltaEnter,
     * maxHorizonDistance). The fourth component is 0 when clouds were not drawn this frame. The returned array is
     * reused by the next frame.
     */
    public static float[] aerialParams() {
        return aerialParams;
    }

    /**
     * Binds the given cubemap texture on raw GL unit CLOUD_CUBE_UNIT and enables seamless cubemap filtering without
     * touching GlStateManager's 12-unit 2D cache. Pair with unbindCloudCube in a try/finally block.
     */
    public static void bindCloudCube(int cubemapTexture) {
        savedSeamless = GL11.glIsEnabled(GL32.GL_TEXTURE_CUBE_MAP_SEAMLESS);
        int cachedActive = GlStateManager._getActiveTexture();
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + CLOUD_CUBE_UNIT);
        savedCubeBinding = GL11.glGetInteger(GL13.GL_TEXTURE_BINDING_CUBE_MAP);
        GL11.glBindTexture(GL13.GL_TEXTURE_CUBE_MAP, cubemapTexture);
        GL11.glEnable(GL32.GL_TEXTURE_CUBE_MAP_SEAMLESS);
        GL13.glActiveTexture(cachedActive);
    }

    /**
     * Restores raw GL unit CLOUD_CUBE_UNIT and GL_TEXTURE_CUBE_MAP_SEAMLESS saved by bindCloudCube.
     */
    public static void unbindCloudCube() {
        int cachedActive = GlStateManager._getActiveTexture();
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + CLOUD_CUBE_UNIT);
        GL11.glBindTexture(GL13.GL_TEXTURE_CUBE_MAP, savedCubeBinding);
        GL13.glActiveTexture(cachedActive);
        if (!savedSeamless) {
            GL11.glDisable(GL32.GL_TEXTURE_CUBE_MAP_SEAMLESS);
        }
    }

    /**
     * Draws vanilla's moon quad using the active resource pack's MOON_LOCATION texture while occluding it with the
     * cloud cubemap transmittance. Preserves vanilla's active additive blend and depth state.
     */
    public static void drawMoon(ClientLevel level, PoseStack poseStack, Matrix4f projectionMatrix, float partialTick,
            ResourceLocation moonLocation) {
        if (!isDrawnThisFrame() || cloudCubeTexture == 0) {
            return;
        }
        long allocatedBefore = LightPillarSources.allocatedBytes();
        try {
            float[] shaderColor = RenderSystem.getShaderColor();
            if (!(shaderColor[3] > 0.0F)) {
                return;
            }
            AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(moonLocation);
            int moonTextureId = texture.getId();
            int phase = level.getMoonPhase();
            int column = phase % 4;
            int row = (phase / 4) % 2;
            float uMin = column / 4.0F;
            float vMin = row / 2.0F;
            float uMax = (column + 1) / 4.0F;
            float vMax = (row + 1) / 2.0F;

            modelViewProjection.set(projectionMatrix).mul(poseStack.last().pose());
            fillSkyToWorld(level, partialTick);

            ShaderProgram program = moonProgram();
            int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
            int previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
            int previousActiveTexture = GlStateManager._getActiveTexture();
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            int previousUnit0Texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

            bindCloudCube(cloudCubeTexture);
            try {
                RenderSystem.activeTexture(GL13.GL_TEXTURE0);
                RenderSystem.bindTexture(moonTextureId);
                program.use();
                if (moonUniformsProgram != program) {
                    setMoonFixedUniforms(program.programId);
                    moonUniformsProgram = program;
                }
                modelViewProjection.get(matrix4Buffer);
                GL20.glUniformMatrix4fv(moonMvpUniform, false, matrix4Buffer);
                skyToWorld.get(matrix3Buffer);
                GL20.glUniformMatrix3fv(moonSkyToWorldUniform, false, matrix3Buffer);
                GL20.glUniform4f(moonUvRectUniform, uMin, vMin, uMax, vMax);
                GL20.glUniform4f(moonColorModulatorUniform, shaderColor[0], shaderColor[1], shaderColor[2],
                        shaderColor[3]);
                GL30.glBindVertexArray(emptyVao);
                GL11.glDrawArrays(GL11.GL_TRIANGLE_STRIP, 0, 4);
            } finally {
                GL30.glBindVertexArray(previousVao);
                unbindCloudCube();
                RenderSystem.activeTexture(GL13.GL_TEXTURE0);
                RenderSystem.bindTexture(previousUnit0Texture);
                RenderSystem.activeTexture(previousActiveTexture);
                GL20.glUseProgram(previousProgram);
            }
        } catch (RuntimeException exception) {
            fail("drawing cloud-occluded moon", exception);
        } finally {
            frameAllocatedBytes += LightPillarSources.allocatedBytes() - allocatedBefore;
        }
    }

    /**
     * Draws vanilla's already-bound starBuffer while occluding each star with the cloud cubemap transmittance.
     * Preserves vanilla's active additive blend and depth state.
     */
    public static void drawStars(VertexBuffer starBuffer, ClientLevel level, Matrix4f modelViewMatrix,
            Matrix4f projectionMatrix, float partialTick) {
        if (!isDrawnThisFrame() || cloudCubeTexture == 0) {
            return;
        }
        long allocatedBefore = LightPillarSources.allocatedBytes();
        try {
            float[] shaderColor = RenderSystem.getShaderColor();
            if (!(shaderColor[3] > 0.0F)) {
                return;
            }
            modelViewProjection.set(projectionMatrix).mul(modelViewMatrix);
            fillSkyToWorld(level, partialTick);

            ShaderProgram program = starsProgram();
            int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
            bindCloudCube(cloudCubeTexture);
            try {
                program.use();
                if (starsUniformsProgram != program) {
                    setStarsFixedUniforms(program.programId);
                    starsUniformsProgram = program;
                }
                modelViewProjection.get(matrix4Buffer);
                GL20.glUniformMatrix4fv(starsMvpUniform, false, matrix4Buffer);
                skyToWorld.get(matrix3Buffer);
                GL20.glUniformMatrix3fv(starsSkyToWorldUniform, false, matrix3Buffer);
                GL20.glUniform4f(starsColorModulatorUniform, shaderColor[0], shaderColor[1], shaderColor[2],
                        shaderColor[3]);
                starBuffer.draw();
            } finally {
                unbindCloudCube();
                GL20.glUseProgram(previousProgram);
            }
        } catch (RuntimeException exception) {
            fail("drawing cloud-occluded stars", exception);
        } finally {
            frameAllocatedBytes += LightPillarSources.allocatedBytes() - allocatedBefore;
        }
    }

    private static void fillSkyToWorld(ClientLevel level, float partialTick) {
        float timeOfDayAngle = (float) (level.getTimeOfDay(partialTick) * Math.PI * 2.0);
        skyToWorld.identity()
                .rotateY((float) (-Math.PI * 0.5))
                .rotateX(timeOfDayAngle);
    }

    private static void updateMotion(ClientLevel level, float partialTick) {
        if (motionLevel.get() != level) {
            motionLevel = new WeakReference<>(level);
            long worldSeed = ((BiomeManagerAccessor) level.getBiomeManager()).getBiomeZoomSeed();
            motion.reset(worldSeed);
            lastMotionNanos = 0L;
        }
        long now = System.nanoTime();
        double stepSeconds = 0.0;
        if (lastMotionNanos != 0L) {
            stepSeconds = (now - lastMotionNanos) * 1.0e-9;
        }
        lastMotionNanos = now;

        boolean paused = Minecraft.getInstance().isPaused();
        boolean deterministicHold = CalculatedSkyScreenshots.isRunning() || CalculatedSkyScreenshots.isWeatherHeld();
        double dayTicks = level.getDayTime() + partialTick;
        double weatherWindSpeed = ClimateWeather.law().windSpeed();
        double windDirection = ClimateWeather.law().windDirection();
        double windSpeedScale = SkySetting.CLOUD_WIND_SPEED_SCALE.get();
        motion.update(stepSeconds, dayTicks, weatherWindSpeed, windDirection, windSpeedScale, paused,
                deterministicHold);
    }

    private static void pollNoiseGeneration() {
        if (noiseBuilt || noiseFailed) {
            return;
        }
        if (noiseGeneration == null) {
            noiseGeneration = CompletableFuture.supplyAsync(CloudRenderer::buildNoiseAsync, Util.backgroundExecutor());
            return;
        }
        if (!noiseGeneration.isDone()) {
            return;
        }
        BuiltNoise built;
        try {
            built = noiseGeneration.join();
        } catch (RuntimeException exception) {
            noiseFailed = true;
            LOGGER.error("Cloud noise textures could not be built; volumetric clouds will stay off.", exception);
            return;
        } finally {
            noiseGeneration = null;
        }
        pendingShapeBuffer = built.shapeBuffer();
        pendingWeatherBuffer = built.weatherBuffer();
        noiseBuildMilliseconds = built.buildMilliseconds();
        noiseBuilt = true;
    }

    private static BuiltNoise buildNoiseAsync() {
        long startNanos = System.nanoTime();
        CloudNoiseGenerator.NoiseData data = CloudNoiseGenerator.buildDefault();
        ByteBuffer shapeBuffer = BufferUtils.createByteBuffer(data.shapeVolume().length);
        shapeBuffer.put(data.shapeVolume()).flip();
        ByteBuffer weatherBuffer = BufferUtils.createByteBuffer(data.weatherMap().length);
        weatherBuffer.put(data.weatherMap()).flip();
        double elapsedMs = (System.nanoTime() - startNanos) * 1.0e-6;
        return new BuiltNoise(shapeBuffer, weatherBuffer, elapsedMs);
    }

    private static void ensureNoiseTextures() {
        if (shapeNoiseTexture != 0 && weatherMapTexture != 0) {
            return;
        }
        if (pendingShapeBuffer == null || pendingWeatherBuffer == null) {
            return;
        }
        int previousActive = GlStateManager._getActiveTexture();
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int previous3d = GL11.glGetInteger(GL12.GL_TEXTURE_BINDING_3D);
        int previous2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int created3d = 0;
        int created2d = 0;
        try {
            GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GlStateManager._pixelStore(GL12.GL_UNPACK_IMAGE_HEIGHT, 0);
            GlStateManager._pixelStore(GL12.GL_UNPACK_SKIP_IMAGES, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 1);

            pendingShapeBuffer.rewind();
            created3d = GL11.glGenTextures();
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, created3d);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, GL11.GL_REPEAT);
            GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_RG8, CloudNoiseGenerator.VOLUME_SIZE,
                    CloudNoiseGenerator.VOLUME_SIZE, CloudNoiseGenerator.VOLUME_SIZE, 0, GL30.GL_RG,
                    GL11.GL_UNSIGNED_BYTE, pendingShapeBuffer);

            pendingWeatherBuffer.rewind();
            created2d = GL11.glGenTextures();
            RenderSystem.bindTexture(created2d);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RG8, CloudNoiseGenerator.WEATHER_SIZE,
                    CloudNoiseGenerator.WEATHER_SIZE, 0, GL30.GL_RG, GL11.GL_UNSIGNED_BYTE, pendingWeatherBuffer);

            shapeNoiseTexture = created3d;
            weatherMapTexture = created2d;
            created3d = 0;
            created2d = 0;
            pendingShapeBuffer = null;
            pendingWeatherBuffer = null;
        } finally {
            if (created3d != 0) {
                GL11.glDeleteTextures(created3d);
            }
            if (created2d != 0) {
                GL11.glDeleteTextures(created2d);
            }
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, previous3d);
            RenderSystem.bindTexture(previous2d);
            RenderSystem.activeTexture(previousActive);
        }
    }

    private static void marchCubemap(ClientLevel level, Camera camera, SkyFrame frame, SkyViewSet views,
            SkyTables lowDepthTables, SkyTables highDepthTables, double viewBlend, double depthBlend) {
        ShaderProgram program = marchProgram();
        double baseAltitude = CloudGeometry.clampBaseAltitude(SkySetting.CLOUD_BASE_ALTITUDE.get());
        double thickness = CloudGeometry.clampThickness(SkySetting.CLOUD_THICKNESS.get());
        double curvatureRadius = CloudGeometry.clampCurvatureRadius(SkySetting.CLOUD_CURVATURE_RADIUS.get());
        double parallaxScale = SkySetting.CLOUD_PARALLAX_SCALE.get();
        Vec3 cameraPosition = camera.getPosition();
        double observerAboveSea = CloudGeometry.clampObserverAltitude(cameraPosition.y - level.getSeaLevel(),
                baseAltitude);
        SkyLight light = frame.light();
        CloudWeatherLaw cloudWeather = ClimateWeather.clouds();
        double cloudMidAltitudeKm = (baseAltitude + 0.5 * thickness) * 0.001;
        lighting.update(views, lowDepthTables, highDepthTables, viewBlend, depthBlend, light.elevationRadians(),
                cloudMidAltitudeKm, cloudWeather.daylightAttenuation());

        double observerRadius = curvatureRadius + observerAboveSea;
        double deltaEnter = baseAltitude - observerAboveSea;
        double deltaMid = deltaEnter + 0.5 * thickness;
        double deltaExit = deltaEnter + thickness;
        double maxHorizonDistance = Math.sqrt(deltaExit * (2.0 * observerRadius + deltaExit));
        aerialParams[0] = (float) observerRadius;
        aerialParams[1] = (float) deltaMid;
        aerialParams[2] = (float) deltaEnter;
        aerialParams[3] = (float) maxHorizonDistance;

        double[] directLight = lighting.directLight();
        double[] skyTopLight = lighting.skyTopLight();
        double[] skyHorizonLight = lighting.skyHorizonLight();
        double[] groundBounceLight = lighting.groundBounceLight();
        float forwardScatter = (float) SkySetting.CLOUD_FORWARD_SCATTER.get();
        float backScatter = (float) SkySetting.CLOUD_BACK_SCATTER.get();
        float backScatterWeight = (float) SkySetting.CLOUD_BACK_SCATTER_WEIGHT.get();
        float powderStrength = (float) SkySetting.CLOUD_POWDER_STRENGTH.get();
        float groundBounceWeight = (float) SkySetting.CLOUD_GROUND_BOUNCE_WEIGHT.get();

        int previousDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousActiveTexture = GlStateManager._getActiveTexture();
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int previousUnit0Texture3d = GL11.glGetInteger(GL12.GL_TEXTURE_BINDING_3D);
        RenderSystem.activeTexture(GL13.GL_TEXTURE1);
        int previousUnit1Texture2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        viewportBuffer.clear();
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewportBuffer);
        int previousViewportX = viewportBuffer.get(0);
        int previousViewportY = viewportBuffer.get(1);
        int previousViewportWidth = viewportBuffer.get(2);
        int previousViewportHeight = viewportBuffer.get(3);
        boolean previousScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean previousBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean previousDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean previousDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean previousCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        colorMaskBuffer.clear();
        GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMaskBuffer);
        boolean previousMaskR = colorMaskBuffer.get(0) != 0;
        boolean previousMaskG = colorMaskBuffer.get(1) != 0;
        boolean previousMaskB = colorMaskBuffer.get(2) != 0;
        boolean previousMaskA = colorMaskBuffer.get(3) != 0;

        try {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, cubeFramebuffer);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.colorMask(true, true, true, true);

            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, shapeNoiseTexture);
            RenderSystem.activeTexture(GL13.GL_TEXTURE1);
            RenderSystem.bindTexture(weatherMapTexture);

            program.use();
            if (marchUniformsProgram != program) {
                setMarchFixedUniforms(program.programId);
                marchUniformsProgram = program;
            }
            GL20.glUniform1f(marchFaceSizeUniform, (float) cloudCubeSize);
            GL20.glUniform3f(marchCameraPositionUniform, (float) cameraPosition.x, (float) observerAboveSea,
                    (float) cameraPosition.z);
            GL20.glUniform1f(marchBaseAltitudeUniform, (float) baseAltitude);
            GL20.glUniform1f(marchThicknessUniform, (float) thickness);
            GL20.glUniform1f(marchCurvatureRadiusUniform, (float) curvatureRadius);
            GL20.glUniform1f(marchParallaxScaleUniform, (float) parallaxScale);
            GL20.glUniform3f(marchSunDirectionUniform, light.x(), light.y(), 0.0F);
            GL20.glUniform2f(marchCloudScrollUniform, (float) motion.scrollX(), (float) motion.scrollZ());
            GL20.glUniform1f(marchMorphPhaseUniform, (float) motion.morphPhase());
            GL20.glUniform2f(marchWindDirectionUniform, (float) motion.windDirectionX(),
                    (float) motion.windDirectionZ());
            GL20.glUniform1f(marchGlobalCoverageUniform, (float) cloudWeather.coverage());
            GL20.glUniform1f(marchGlobalCloudTypeUniform, (float) cloudWeather.cloudType());
            GL20.glUniform1f(marchGlobalDensityScaleUniform, (float) cloudWeather.densityScale());
            GL20.glUniform3f(marchDirectLightUniform, (float) directLight[0], (float) directLight[1],
                    (float) directLight[2]);
            GL20.glUniform3f(marchSkyTopLightUniform, (float) skyTopLight[0], (float) skyTopLight[1],
                    (float) skyTopLight[2]);
            GL20.glUniform3f(marchSkyHorizonLightUniform, (float) skyHorizonLight[0], (float) skyHorizonLight[1],
                    (float) skyHorizonLight[2]);
            GL20.glUniform3f(marchGroundBounceLightUniform, (float) groundBounceLight[0],
                    (float) groundBounceLight[1], (float) groundBounceLight[2]);
            GL20.glUniform3f(marchPhaseParamsUniform, forwardScatter, backScatter, backScatterWeight);
            GL20.glUniform2f(marchScatteringParamsUniform, powderStrength, groundBounceWeight);

            int sideRows = CloudGeometry.sideFaceActiveRows(cloudCubeSize);
            for (int index = 0; index < ACTIVE_FACES.length; index++) {
                int face = ACTIVE_FACES[index];
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                        GL13.GL_TEXTURE_CUBE_MAP_POSITIVE_X + face, cloudCubeTexture, 0);
                int rows = face == CloudGeometry.FACE_POSITIVE_Y ? cloudCubeSize : sideRows;
                GL11.glViewport(0, 0, cloudCubeSize, rows);
                GL20.glUniform1i(marchFaceIndexUniform, face);
                SkyGlPass.drawFullScreenQuad();
            }
        } finally {
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousUnit0Texture3d);
            RenderSystem.activeTexture(GL13.GL_TEXTURE1);
            RenderSystem.bindTexture(previousUnit1Texture2d);
            RenderSystem.activeTexture(previousActiveTexture);
            GL20.glUseProgram(previousProgram);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDrawFbo);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFbo);
            GL11.glViewport(previousViewportX, previousViewportY, previousViewportWidth, previousViewportHeight);
            if (previousScissor) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            } else {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
            if (previousBlend) {
                RenderSystem.enableBlend();
            } else {
                RenderSystem.disableBlend();
            }
            if (previousDepthTest) {
                RenderSystem.enableDepthTest();
            } else {
                RenderSystem.disableDepthTest();
            }
            RenderSystem.depthMask(previousDepthMask);
            if (previousCull) {
                RenderSystem.enableCull();
            } else {
                RenderSystem.disableCull();
            }
            RenderSystem.colorMask(previousMaskR, previousMaskG, previousMaskB, previousMaskA);
        }
    }

    private static void ensureDummyCubemap() {
        if (dummyCubeTexture != 0) {
            return;
        }
        int cachedActive = GlStateManager._getActiveTexture();
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + CLOUD_CUBE_UNIT);
        int previousCube = GL11.glGetInteger(GL13.GL_TEXTURE_BINDING_CUBE_MAP);
        try {
            int texture = GL11.glGenTextures();
            GL11.glBindTexture(GL13.GL_TEXTURE_CUBE_MAP, texture);
            GL11.glTexParameteri(GL13.GL_TEXTURE_CUBE_MAP, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL13.GL_TEXTURE_CUBE_MAP, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL13.GL_TEXTURE_CUBE_MAP, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL13.GL_TEXTURE_CUBE_MAP, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL13.GL_TEXTURE_CUBE_MAP, GL12.GL_TEXTURE_WRAP_R, GL12.GL_CLAMP_TO_EDGE);
            ByteBuffer clearTexel = BufferUtils.createByteBuffer(4);
            clearTexel.put((byte) 0).put((byte) 0).put((byte) 0).put((byte) 255).flip();
            for (int face = 0; face < CloudGeometry.FACE_COUNT; face++) {
                clearTexel.rewind();
                GL11.glTexImage2D(GL13.GL_TEXTURE_CUBE_MAP_POSITIVE_X + face, 0, GL11.GL_RGBA8, 1, 1, 0,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, clearTexel);
            }
            dummyCubeTexture = texture;
        } finally {
            GL11.glBindTexture(GL13.GL_TEXTURE_CUBE_MAP, previousCube);
            GL13.glActiveTexture(cachedActive);
        }
    }

    private static void ensureCloudCubemap(int faceSize) {
        if (cloudCubeTexture != 0 && cloudCubeSize == faceSize && cubeFramebuffer != 0) {
            return;
        }
        deleteCloudCubemap();
        int cachedActive = GlStateManager._getActiveTexture();
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + CLOUD_CUBE_UNIT);
        int previousCube = GL11.glGetInteger(GL13.GL_TEXTURE_BINDING_CUBE_MAP);
        int previousDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        viewportBuffer.clear();
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewportBuffer);
        int previousViewportX = viewportBuffer.get(0);
        int previousViewportY = viewportBuffer.get(1);
        int previousViewportWidth = viewportBuffer.get(2);
        int previousViewportHeight = viewportBuffer.get(3);
        boolean previousScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        clearColorBuffer.clear();
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clearColorBuffer);
        float previousClearR = clearColorBuffer.get(0);
        float previousClearG = clearColorBuffer.get(1);
        float previousClearB = clearColorBuffer.get(2);
        float previousClearA = clearColorBuffer.get(3);
        colorMaskBuffer.clear();
        GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMaskBuffer);
        boolean previousMaskR = colorMaskBuffer.get(0) != 0;
        boolean previousMaskG = colorMaskBuffer.get(1) != 0;
        boolean previousMaskB = colorMaskBuffer.get(2) != 0;
        boolean previousMaskA = colorMaskBuffer.get(3) != 0;

        int texture = 0;
        int fbo = 0;
        try {
            texture = GL11.glGenTextures();
            GL11.glBindTexture(GL13.GL_TEXTURE_CUBE_MAP, texture);
            GL11.glTexParameteri(GL13.GL_TEXTURE_CUBE_MAP, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL13.GL_TEXTURE_CUBE_MAP, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL13.GL_TEXTURE_CUBE_MAP, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL13.GL_TEXTURE_CUBE_MAP, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL13.GL_TEXTURE_CUBE_MAP, GL12.GL_TEXTURE_WRAP_R, GL12.GL_CLAMP_TO_EDGE);
            for (int face = 0; face < CloudGeometry.FACE_COUNT; face++) {
                GL11.glTexImage2D(GL13.GL_TEXTURE_CUBE_MAP_POSITIVE_X + face, 0, GL30.GL_RGBA16F, faceSize, faceSize,
                        0, GL11.GL_RGBA, GL30.GL_HALF_FLOAT, (ByteBuffer) null);
            }
            fbo = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glViewport(0, 0, faceSize, faceSize);
            RenderSystem.colorMask(true, true, true, true);
            GL11.glClearColor(0.0F, 0.0F, 0.0F, 1.0F);
            for (int face = 0; face < CloudGeometry.FACE_COUNT; face++) {
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                        GL13.GL_TEXTURE_CUBE_MAP_POSITIVE_X + face, texture, 0);
                if (face == 0) {
                    int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
                    if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                        throw new IllegalStateException("Cloud cubemap framebuffer incomplete: status 0x"
                                + Integer.toHexString(status));
                    }
                }
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            }
            cloudCubeTexture = texture;
            cloudCubeSize = faceSize;
            cubeFramebuffer = fbo;
            texture = 0;
            fbo = 0;
        } finally {
            if (fbo != 0) {
                GL30.glDeleteFramebuffers(fbo);
            }
            if (texture != 0) {
                GL11.glDeleteTextures(texture);
            }
            GL11.glClearColor(previousClearR, previousClearG, previousClearB, previousClearA);
            RenderSystem.colorMask(previousMaskR, previousMaskG, previousMaskB, previousMaskA);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDrawFbo);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFbo);
            GL11.glViewport(previousViewportX, previousViewportY, previousViewportWidth, previousViewportHeight);
            if (previousScissor) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            } else {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
            GL11.glBindTexture(GL13.GL_TEXTURE_CUBE_MAP, previousCube);
            GL13.glActiveTexture(cachedActive);
        }
    }

    private static void deleteCloudCubemap() {
        if (cubeFramebuffer != 0) {
            GL30.glDeleteFramebuffers(cubeFramebuffer);
            cubeFramebuffer = 0;
        }
        if (cloudCubeTexture != 0) {
            GL11.glDeleteTextures(cloudCubeTexture);
            cloudCubeTexture = 0;
        }
        cloudCubeSize = 0;
    }

    private static void ensureEmptyVao() {
        if (emptyVao == 0) {
            emptyVao = GL30.glGenVertexArrays();
        }
    }

    private static ShaderProgram marchProgram() {
        Shader fragment = FHShaders.getCloudMarch();
        if (marchProgram == null || marchShader != fragment) {
            if (marchProgram != null) {
                marchProgram.delete();
            }
            marchProgram = new ShaderProgram().attach(FHShaders.IMAGE_V).attach(fragment);
            marchShader = fragment;
            marchUniformsProgram = null;
        }
        return marchProgram;
    }

    private static void setMarchFixedUniforms(int programId) {
        GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shapeNoise"), 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(programId, "weatherMap"), 1);
        marchFaceIndexUniform = GL20.glGetUniformLocation(programId, "faceIndex");
        marchFaceSizeUniform = GL20.glGetUniformLocation(programId, "faceSize");
        marchCameraPositionUniform = GL20.glGetUniformLocation(programId, "cameraPosition");
        marchBaseAltitudeUniform = GL20.glGetUniformLocation(programId, "baseAltitude");
        marchThicknessUniform = GL20.glGetUniformLocation(programId, "thickness");
        marchCurvatureRadiusUniform = GL20.glGetUniformLocation(programId, "curvatureRadius");
        marchParallaxScaleUniform = GL20.glGetUniformLocation(programId, "parallaxScale");
        marchSunDirectionUniform = GL20.glGetUniformLocation(programId, "sunDirection");
        marchCloudScrollUniform = GL20.glGetUniformLocation(programId, "cloudScroll");
        marchMorphPhaseUniform = GL20.glGetUniformLocation(programId, "morphPhase");
        marchWindDirectionUniform = GL20.glGetUniformLocation(programId, "windDirection");
        marchGlobalCoverageUniform = GL20.glGetUniformLocation(programId, "globalCoverage");
        marchGlobalCloudTypeUniform = GL20.glGetUniformLocation(programId, "globalCloudType");
        marchGlobalDensityScaleUniform = GL20.glGetUniformLocation(programId, "globalDensityScale");
        marchDirectLightUniform = GL20.glGetUniformLocation(programId, "directLight");
        marchSkyTopLightUniform = GL20.glGetUniformLocation(programId, "skyTopLight");
        marchSkyHorizonLightUniform = GL20.glGetUniformLocation(programId, "skyHorizonLight");
        marchGroundBounceLightUniform = GL20.glGetUniformLocation(programId, "groundBounceLight");
        marchPhaseParamsUniform = GL20.glGetUniformLocation(programId, "phaseParams");
        marchScatteringParamsUniform = GL20.glGetUniformLocation(programId, "scatteringParams");
    }

    private static ShaderProgram moonProgram() {
        Shader vertex = FHShaders.getCloudMoonVertex();
        Shader fragment = FHShaders.getCloudMoonFragment();
        if (moonProgram == null || moonVertexShader != vertex || moonFragmentShader != fragment) {
            if (moonProgram != null) {
                moonProgram.delete();
            }
            moonProgram = new ShaderProgram().attach(vertex).attach(fragment);
            moonVertexShader = vertex;
            moonFragmentShader = fragment;
            moonUniformsProgram = null;
        }
        return moonProgram;
    }

    private static void setMoonFixedUniforms(int programId) {
        GL20.glUniform1i(GL20.glGetUniformLocation(programId, "moonTexture"), 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cloudCube"), CLOUD_CUBE_UNIT);
        moonMvpUniform = GL20.glGetUniformLocation(programId, "modelViewProjection");
        moonSkyToWorldUniform = GL20.glGetUniformLocation(programId, "skyToWorld");
        moonUvRectUniform = GL20.glGetUniformLocation(programId, "uvRect");
        moonColorModulatorUniform = GL20.glGetUniformLocation(programId, "colorModulator");
    }

    private static ShaderProgram starsProgram() {
        Shader vertex = FHShaders.getCloudStarsVertex();
        Shader fragment = FHShaders.getCloudStarsFragment();
        if (starsProgram == null || starsVertexShader != vertex || starsFragmentShader != fragment) {
            if (starsProgram != null) {
                starsProgram.delete();
            }
            starsProgram = new ShaderProgram().attach(vertex).attach(fragment);
            starsVertexShader = vertex;
            starsFragmentShader = fragment;
            starsUniformsProgram = null;
        }
        return starsProgram;
    }

    private static void setStarsFixedUniforms(int programId) {
        GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cloudCube"), CLOUD_CUBE_UNIT);
        starsMvpUniform = GL20.glGetUniformLocation(programId, "modelViewProjection");
        starsSkyToWorldUniform = GL20.glGetUniformLocation(programId, "skyToWorld");
        starsColorModulatorUniform = GL20.glGetUniformLocation(programId, "colorModulator");
    }

    private static void fail(String stage, Throwable cause) {
        failed = true;
        LOGGER.error("Volumetric clouds stopped after an error while {}. Falling back to vanilla clouds until the "
                + "calculated sky is enabled again.", stage, cause);
    }

    public static void clearFailure() {
        failed = false;
        noiseFailed = false;
        shadersWarmed = false;
    }

    public static void pinCoverage(double coverage) {
        ClimateWeather.clouds().pinCoverage(coverage);
    }

    public static void pinCloudType(double cloudType) {
        ClimateWeather.clouds().pinCloudType(cloudType);
    }

    public static void pinDensityScale(double densityScale) {
        ClimateWeather.clouds().pinDensityScale(densityScale);
    }

    public static void pinOvercast(double overcast) {
        ClimateWeather.clouds().pinOvercast(overcast);
    }

    public static void clearPins() {
        ClimateWeather.clouds().clearPins();
    }

    public static boolean toggleFreeze() {
        return motion.toggleFrozen();
    }

    public static void setFrozen(boolean frozen) {
        motion.setFrozen(frozen);
    }

    public static boolean isFrozen() {
        return motion.isFrozen();
    }

    /**
     * One-line state summary for /calculatedSky clouds.
     */
    public static String describeState(@Nullable ClientLevel level) {
        if (!FHConfig.CLIENT.calculatedSky.get()) {
            return "off (calculatedSky disabled)";
        }
        if (!SkySetting.CLOUDS_ENABLED.isOn()) {
            return "off (cloudsEnabled false)";
        }
        if (Minecraft.getInstance().options.getCloudsType() == CloudStatus.OFF) {
            return "off (Minecraft Clouds video setting is Off)";
        }
        if (failed || noiseFailed) {
            return "stopped after an error, see the log";
        }
        if (level == null || level.dimension() != Level.OVERWORLD) {
            return "only drawn in the overworld";
        }
        if (!CalculatedSkyRenderer.isAllowed(level)) {
            return "off (calculated sky inactive or shader pack in use)";
        }
        if (!noiseBuilt) {
            return "building cloud noise";
        }
        return "on";
    }

    /**
     * Mean CPU and GPU times of the cloud cubemap march pass.
     */
    public static String describeDrawTime() {
        return timer.describe();
    }

    /**
     * Detailed status string for /calculatedSky clouds.
     */
    public static String describe(@Nullable ClientLevel level) {
        double baseAltitude = CloudGeometry.clampBaseAltitude(SkySetting.CLOUD_BASE_ALTITUDE.get());
        double thickness = CloudGeometry.clampThickness(SkySetting.CLOUD_THICKNESS.get());
        double curvatureRadius = CloudGeometry.clampCurvatureRadius(SkySetting.CLOUD_CURVATURE_RADIUS.get());
        boolean weatherFogHandlesSky = level != null && WeatherFogRenderer.willCoverSky(level);
        String allocated = LightPillarSources.countsAllocations()
                ? String.format(Locale.ROOT, "%d B", lastFrameAllocatedBytes)
                : "not measured";
        CloudWeatherLaw cloudWeather = ClimateWeather.clouds();
        String coverageText = Double.isFinite(cloudWeather.pinnedCoverage())
                ? String.format(Locale.ROOT, "%.2f (pinned)", cloudWeather.coverage())
                : String.format(Locale.ROOT, "%.2f->%.2f", cloudWeather.coverage(), cloudWeather.targetCoverage());
        String typeText = Double.isFinite(cloudWeather.pinnedCloudType())
                ? String.format(Locale.ROOT, "%.2f (pinned)", cloudWeather.cloudType())
                : String.format(Locale.ROOT, "%.2f->%.2f", cloudWeather.cloudType(), cloudWeather.targetCloudType());
        String densityText = Double.isFinite(cloudWeather.pinnedDensityScale())
                ? String.format(Locale.ROOT, "%.2f (pinned)", cloudWeather.densityScale())
                : String.format(Locale.ROOT, "%.2f", cloudWeather.densityScale());
        String overcastText = Double.isFinite(cloudWeather.pinnedOvercast())
                ? String.format(Locale.ROOT, "%.2f (pinned)", cloudWeather.overcastFactor())
                : String.format(Locale.ROOT, "%.2f", cloudWeather.overcastFactor());
        return String.format(Locale.ROOT,
                "Clouds: %s (cube %dx%d, base %.0f m, thickness %.0f m, radius %.0f m, coverage %s, type %s, "
                        + "density %s, overcast %s, daylight %.2f, horizon %.2f, drift %.1f m/s%s, noise %.1f ms, "
                        + "weatherFogHandlesSky %s); march %s; allocated %s in the last frame",
                describeState(level), cloudCubeSize > 0 ? cloudCubeSize : STAGE1_FACE_SIZE,
                cloudCubeSize > 0 ? cloudCubeSize : STAGE1_FACE_SIZE, baseAltitude, thickness, curvatureRadius,
                coverageText, typeText, densityText, overcastText, cloudWeather.daylightAttenuation(),
                cloudWeather.horizonOvercast(), motion.currentSpeed(), motion.isFrozen() ? " frozen" : "",
                noiseBuildMilliseconds, weatherFogHandlesSky, timer.describe(), allocated);
    }
}
