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
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.client.FHShaders;
import com.teammoeg.frostedheart.content.climate.render.sky.LightPillarSources;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyDrawTimer;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyFrame;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyGlPass;
import com.teammoeg.frostedheart.content.climate.render.sky.SkySetting;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.mixin.client.LightTextureAccessor_WeatherFog;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL40;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GLCapabilities;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.Locale;

/**
 * Draws the falling snow near the eye after the weather, in frames where the weather fog was drawn, in place of
 * vanilla's snow, as SnowFlakes describes it.
 * The flakes live on the GPU in ping-pong state (RGBA32F), splat (RGBA32F) and velocity/category (RGBA16F) textures.
 * Each frame splits the update into a motion pass (position, velocity, crystal category, collision and splats; skipped
 * while paused) and a look pass (shelter, lee, cavity, lamp lighting, froxel fog transmittance and streak from stored
 * velocity into four shared draw textures), followed by transform-feedback compaction and two projection passes.
 * Everything the passes change is set back after them.
 * Render thread only.
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SnowfallRenderer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int STATE_UNIT = 0;
    private static final int DRAW_FLAKE_POS_UNIT = 0;
    private static final int FAR_HEIGHTS_UNIT = 0;
    /**
     * Unit 1 holds the previous 2D velocity target in motion, the fog's 2D array excess texture in look, and 2D flake
     * draw color in draw.
     */
    private static final int VELOCITY_UNIT = 1;
    private static final int EXCESS_UNIT = 1;
    private static final int DRAW_FLAKE_COLOR_UNIT = 1;
    /**
     * Unit 2 holds the 3D turbulence texture in motion, 2D shareVolume in look, and 2D flake draw streak in draw.
     */
    private static final int TURBULENCE_UNIT = 2;
    private static final int SHARE_VOLUME_UNIT = 2;
    private static final int DRAW_FLAKE_STREAK_UNIT = 2;
    private static final int SPLAT_UNIT = 3;
    private static final int FAR_LIGHTMAP_UNIT = 3;
    /**
     * Unit 4 holds the 3D shape ids in motion, the current 2D velocity target in look, 2D Hi-Z depth tiles in far
     * generate, and 2D splat draw color in draw.
     */
    private static final int SHAPE_VOLUME_UNIT = 4;
    private static final int LOOK_VELOCITY_UNIT = 4;
    private static final int FAR_DEPTH_TILES_UNIT = 4;
    private static final int DRAW_SPLAT_COLOR_UNIT = 4;
    /**
     * The unit of the shape rows (2D) in motion, reused as 2D Hi-Z depth tiles in look and 2D translucent depth in
     * draw.
     */
    private static final int SHAPE_ROWS_UNIT = 5;
    private static final int LOOK_DEPTH_TILES_UNIT = 5;
    private static final int TRANSLUCENT_DEPTH_UNIT = 5;
    static final int LEE_MAP_UNIT = 6;
    /**
     * The unit of the flake shapes (2D array) in draw, sharing index 6 on a separate target from LEE_MAP_UNIT.
     */
    private static final int FLAKE_SHAPES_UNIT = 6;
    static final int NO_LEAVES_HEIGHT_UNIT = 7;
    static final int SMOOTH_HEIGHT_UNIT = 8;
    static final int CAVITY_MAP_UNIT = 9;
    /**
     * The unit of vanilla's lightmap in look, and the 3D snow-share field in motion on a separate texture target.
     */
    private static final int LIGHTMAP_UNIT = 10;
    private static final int SNOW_FIELD_UNIT = 10;
    /**
     * The unit of the 2D fog share volume in motion, kept off SHARE_VOLUME_UNIT (2) because motion binds the 3D
     * turbulence texture there, and occupying the last slot (11) of GlStateManager's 12-unit 2D cache.
     */
    private static final int MOTION_SHARE_VOLUME_UNIT = 11;
    private static final int DRAW_2D_TEXTURE_UNITS = 6;
    private static final int UPDATE_2D_TEXTURE_UNITS = 12;
    /**
     * The first of the units of the lamp light field's cascades in look (3D target, sharing unit 11 with the 2D motion
     * share volume).
     */
    private static final int FIRST_LAMP_UNIT = 11;
    /**
     * The units of the lamp froxels (2D array): in look after the cascades it reads, and in far generate the one unit
     * its other textures leave free.
     */
    private static final int LOOK_LAMP_FROXELS_UNIT = FIRST_LAMP_UNIT + SnowFlakes.LOOK_LAMP_CASCADES;
    private static final int FAR_LAMP_FROXELS_UNIT = 5;
    private static final int MOTION_OUTPUT_COUNT = 3;
    private static final int LOOK_OUTPUT_COUNT = 4;
    private static final int FAR_GENERATE_OUTPUT_COUNT = 3;
    private static final int COMPUTE_SSBO_SLOTS = 6;
    private static final int DRAW_SSBO_SLOTS = 2;
    private static final FlakeShapeSet.ShapeCategory[] SHAPE_CATEGORIES = FlakeShapeSet.ShapeCategory.values();
    private static final int CHUNK_WIDTH = 16;
    /**
     * Distance in blocks along any axis beyond which the fixed splat origin resets with a state refill to keep float
     * precision on splat coordinates.
     */
    private static final int SPLAT_ORIGIN_LIMIT = 4096;
    /**
     * The blocks before the faces of the box over which the flakes fade out.
     */
    private static final float BOX_FADE_WIDTH = 4.0F;
    private static final FloatBuffer matrixBuffer = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer crystalWeightsBuffer = BufferUtils.createFloatBuffer(SnowFlakes.CATEGORY_COUNT);
    private static final IntBuffer viewportBuffer = BufferUtils.createIntBuffer(16);
    private static final IntBuffer intQueryBuffer = BufferUtils.createIntBuffer(1);
    private static final LongBuffer longQueryBuffer = BufferUtils.createLongBuffer(1);
    private static final ByteBuffer booleanQueryBuffer = BufferUtils.createByteBuffer(1);
    private static final IntBuffer farControlResetBuffer = createFarControlResetBuffer();
    private static final IntBuffer nearControlResetBuffer = createNearControlResetBuffer();
    private static final Matrix4f viewProjection = new Matrix4f();
    private static final float[] frustumPlaneScales = new float[4];
    private static final int[] previousTextures = new int[UPDATE_2D_TEXTURE_UNITS];
    private static final int[] previousSsboBuffers = new int[COMPUTE_SSBO_SLOTS];
    private static final long[] previousSsboStarts = new long[COMPUTE_SSBO_SLOTS];
    private static final long[] previousSsboSizes = new long[COMPUTE_SSBO_SLOTS];
    private static final int[] stateTextures = new int[2];
    private static final int[] splatTextures = new int[2];
    private static final int[] velocityTextures = new int[2];
    private static int flakeDrawColorTexture;
    private static int flakeDrawPosTexture;
    private static int flakeDrawStreakTexture;
    private static int splatDrawColorTexture;
    private static int farDrawGeom0Texture;
    private static int farDrawGeom1Texture;
    private static int farDrawColorWeightTexture;
    private static int depthTileQuarterTexture;
    private static int depthTileTexture;
    private static int depthTileCoarseTexture;
    /**
     * Ping-pong framebuffers for the motion pass (state, splat, velocity), shared look framebuffer, far-field
     * generation MRT framebuffer, and three-step Hi-Z depth tile framebuffers (1/4, 1/16, 1/64).
     */
    private static final int[] motionFramebuffers = new int[2];
    private static int lookFramebuffer;
    private static int farGenerateFramebuffer;
    private static int depthTileQuarterFramebuffer;
    private static int depthTileFramebuffer;
    private static int depthTileCoarseFramebuffer;
    private static int depthTileSourceWidth;
    private static int depthTileSourceHeight;
    private static int depthTileQuarterWidth;
    private static int depthTileQuarterHeight;
    private static int depthTileWidth;
    private static int depthTileHeight;
    private static int depthTileCoarseWidth;
    private static int depthTileCoarseHeight;
    private static boolean depthTilesReady;
    private static boolean depthTilesFailed;
    private static long opaqueDepthTilesFrameNumber = -1L;
    private static final IntBuffer motionDrawBuffers = BufferUtils.createIntBuffer(MOTION_OUTPUT_COUNT);
    private static final IntBuffer lookDrawBuffers = BufferUtils.createIntBuffer(LOOK_OUTPUT_COUNT);
    private static final IntBuffer farGenerateDrawBuffers = BufferUtils.createIntBuffer(FAR_GENERATE_OUTPUT_COUNT);
    private static final SkyDrawTimer updateTimer = new SkyDrawTimer();
    private static final SkyDrawTimer motionTimer = new SkyDrawTimer();
    private static final SkyDrawTimer lookTimer = new SkyDrawTimer();
    private static final SkyDrawTimer depthTilesTimer = new SkyDrawTimer();
    private static final SkyDrawTimer farUpdateTimer = new SkyDrawTimer();
    private static final SkyDrawTimer drawTimer = new SkyDrawTimer();
    private static final SkyDrawTimer farDrawTimer = new SkyDrawTimer();
    private static final SkyDrawTimer behindDrawTimer = new SkyDrawTimer();
    private static final SkyDrawTimer farBehindDrawTimer = new SkyDrawTimer();
    private static final MotionProgram motionProgram = new MotionProgram();
    private static final LookProgram lookProgram = new LookProgram();
    private static final CompactProgram compactProgram = new CompactProgram();
    private static final DepthTilesProgram depthTilesProgram = new DepthTilesProgram();
    private static final DrawProgram drawProgram = new DrawProgram();
    private static final FarCullProgram farCullProgram = new FarCullProgram();
    private static final FarGenerateProgram farGenerateProgram = new FarGenerateProgram();
    private static final FarCompactProgram farCompactProgram = new FarCompactProgram();
    private static final FarDrawProgram farDrawProgram = new FarDrawProgram();
    private static final FarComputeCullProgram farComputeCullProgram = new FarComputeCullProgram();
    private static final FarComputeGenerateProgram farComputeGenerateProgram = new FarComputeGenerateProgram();
    private static final NearComputeUpdateProgram nearComputeUpdateProgram = new NearComputeUpdateProgram();
    private static final NearComputeLookProgram nearComputeLookProgram = new NearComputeLookProgram();
    /**
     * Saves and restores the 3D bindings of all the lamp cascade units that the update programs bind.
     */
    private static final LampLightBinding lampUnits = new LampLightBinding(FIRST_LAMP_UNIT);
    private static final FarIndirectDrawProgram farDrawDotForegroundProgram = new FarIndirectDrawProgram(false, false);
    private static final FarIndirectDrawProgram farDrawDotBehindProgram = new FarIndirectDrawProgram(false, true);
    private static final FarIndirectDrawProgram farDrawShapeForegroundProgram = new FarIndirectDrawProgram(true, false);
    private static final FarIndirectDrawProgram farDrawShapeBehindProgram = new FarIndirectDrawProgram(true, true);
    private static final NearIndirectDrawProgram nearDrawDotForegroundProgram =
            new NearIndirectDrawProgram(NearIndirectDrawProgram.KIND_DOT, false);
    private static final NearIndirectDrawProgram nearDrawDotBehindProgram =
            new NearIndirectDrawProgram(NearIndirectDrawProgram.KIND_DOT, true);
    private static final NearIndirectDrawProgram nearDrawShapeForegroundProgram =
            new NearIndirectDrawProgram(NearIndirectDrawProgram.KIND_SHAPE, false);
    private static final NearIndirectDrawProgram nearDrawShapeBehindProgram =
            new NearIndirectDrawProgram(NearIndirectDrawProgram.KIND_SHAPE, true);
    private static final NearIndirectDrawProgram nearDrawSplatForegroundProgram =
            new NearIndirectDrawProgram(NearIndirectDrawProgram.KIND_SPLAT, false);
    private static final NearIndirectDrawProgram nearDrawSplatBehindProgram =
            new NearIndirectDrawProgram(NearIndirectDrawProgram.KIND_SPLAT, true);
    private static final SnowTurbulence.DriftTracker turbulenceDrift = new SnowTurbulence.DriftTracker();
    private static final SnowFarField.DriftTracker farDrift = new SnowFarField.DriftTracker();
    private static final SnowFarField.DriftTracker farVerticalDrift = new SnowFarField.DriftTracker();
    private static final SnowFarField.ShellLod[] farShellLods = {
            new SnowFarField.ShellLod(), new SnowFarField.ShellLod(), new SnowFarField.ShellLod()
    };
    private static final SnowFlakes.FrameSizing frameSizing = new SnowFlakes.FrameSizing();
    private static final SnowFlakes.FrameSizing froxelReachSizing = new SnowFlakes.FrameSizing();
    private static final boolean[] farShellActive = new boolean[SnowFarField.SHELL_COUNT];
    private static final int[] farShellGridHalf = new int[SnowFarField.SHELL_COUNT];
    private static final int[] farShellVerticalGridHalf = new int[SnowFarField.SHELL_COUNT];
    private static final double[] farShellInner = new double[SnowFarField.SHELL_COUNT];
    private static final double[] farShellOuter = new double[SnowFarField.SHELL_COUNT];
    private static final double[] farShellTurbMaxPad = new double[SnowFarField.SHELL_COUNT];
    private static final int[] farTempBaseCellId = new int[3];
    private static final float[] farTempGridOrigin = new float[3];
    private static final IntBuffer farBaseCellIdBuffer = BufferUtils.createIntBuffer(SnowFarField.SHELL_COUNT * 3);
    private static final FloatBuffer farGridOriginBuffer = BufferUtils.createFloatBuffer(SnowFarField.SHELL_COUNT * 3);
    private static final IntBuffer farVerticalBaseCellIdBuffer =
            BufferUtils.createIntBuffer(SnowFarField.SHELL_COUNT * 3);
    private static final FloatBuffer farVerticalGridOriginBuffer =
            BufferUtils.createFloatBuffer(SnowFarField.SHELL_COUNT * 3);
    private static final FloatBuffer farShellFloatBuffer = BufferUtils.createFloatBuffer(SnowFarField.SHELL_COUNT);
    private static final float[] turbEyeUv1 = new float[3];
    private static final float[] turbEyeUv2 = new float[3];

    /**
     * The state texture that holds the flakes of the last update.
     */
    private static int currentState;
    private static boolean stateFilled;
    /**
     * The side of the box the state was filled for, since positions of another side mean other places.
     */
    private static double filledBoxSide;
    private static int filledCapacity;
    /**
     * The active adaptive box tier index and the unshrunk box side it belongs to, reset when the level or setting
     * changes.
     */
    private static int activeBoxTier;
    private static double lastBaseBoxSide;
    private static double lastBoxSide;
    private static int lastEffectiveCapacity = SnowQuality.Preset.HIGH.maxFlakes();
    private static long lastRenderFrame = -1L;
    private static long lastUpdateFrame = -1L;
    private static long lastBehindFrame = -1L;
    private static long lastDrawFrame = -1L;
    private static boolean timerSettingsKnown;
    private static int timerMaxFlakes;
    private static double timerNearRadius;
    private static boolean timerFarField;
    private static int timerFarShells;
    private static double timerFarBudgetScale;
    private static boolean timerCollision;
    private static double timerSplatSeconds;
    private static boolean timerLee;
    private static boolean timerBlowingGrains;
    private static boolean timerNearCompute;
    private static boolean timerFarCompute;
    /**
     * The client level the state and splats belong to, so a level or dimension change refills state and clears splats.
     */
    @Nullable
    private static ClientLevel filledLevel;
    /**
     * The fixed world origin block that stored splat coordinates are relative to, reset on each fill.
     */
    private static int splatOriginX;
    private static int splatOriginY;
    private static int splatOriginZ;
    /**
     * The camera's position at the last update, which tells the update how far the camera moved since.
     */
    private static double lastUpdateCameraX;
    private static double lastUpdateCameraY;
    private static double lastUpdateCameraZ;
    private static boolean lastCollided;
    /**
     * Incremented on every non-paused flake update to reseed flux-weighted box-face re-entry.
     */
    private static int updateFrameCounter;
    /**
     * An empty vertex array for the compaction draw, and a vertex array, transform feedback object and buffer holding
     * the compacted visible splat and flake entries for the current frame.
     */
    private static int emptyVertexArray;
    private static int visibleVertexArray;
    private static int visibleBuffer;
    private static int visibleTransformFeedback;
    private static int farCellVertexArray;
    private static int farCellBuffer;
    private static int farCellTransformFeedback;
    private static int farVisibleVertexArray;
    private static int farVisibleBuffer;
    private static int farVisibleTransformFeedback;
    private static int farControlBuffer;
    private static int farComputeCellBuffer;
    private static int farDotsBuffer;
    private static int farShapesBuffer;
    private static int farBehindDotIndicesBuffer;
    private static int farBehindShapeIndicesBuffer;
    private static int nearControlBuffer;
    private static int nearStateSoaBuffer;
    private static int nearDotsBuffer;
    private static int nearShapesBuffer;
    private static int nearSplatsBuffer;
    private static int nearBehindIndicesBuffer;
    private static FarComputeMode farComputeMode = FarComputeMode.AUTO;
    private static boolean farComputeChecked;
    private static boolean farComputeSupported;
    private static boolean farComputeFailed;
    private static boolean farLastUsedCompute;
    private static boolean nearComputeFailed;
    private static boolean nearLastUsedCompute;
    private static boolean farHasVisible;
    private static int lastFarActiveShells;
    private static double lastFarMaxRange;
    private static boolean failed;
    private static int lastInstances;
    private static double lastAskedCount;
    private static int lastBlowingInstances;
    private static double lastBlowingAskedCount;
    private static long updatedFrameNumber = -1L;
    private static double lastDebugWindDirection;
    private static double lastDebugFlakeWindSpeed;
    private static double lastDebugBaseFallSpeed;
    private static int lastDebugNoLeavesTexture;
    private static boolean lastDebugHasHeights;
    private static boolean lastDebugLeeActive;
    private static boolean lastDebugCavityActive;
    private static long frameAllocatedBytes;
    private static long lastFrameAllocatedBytes;

    /**
     * Runtime selector for the OpenGL 4.3+ far-snow compute fast-path used by /calculatedSky snow compute.
     */
    public enum FarComputeMode {
        AUTO,
        ON,
        OFF
    }

    private SnowfallRenderer() {
    }

    private static IntBuffer createFarControlResetBuffer() {
        IntBuffer buffer = BufferUtils.createIntBuffer(SnowFarField.COMPUTE_CONTROL_INTS);
        buffer.put(0).put(1).put(1).put(0);
        buffer.put(0).put(1).put(0).put(0);
        buffer.put(0).put(1).put(0).put(0);
        buffer.put(0).put(1).put(0).put(0);
        buffer.put(0).put(1).put(0).put(0);
        buffer.put(0).put(0).put(0).put(0);
        buffer.flip();
        return buffer;
    }

    private static IntBuffer createNearControlResetBuffer() {
        IntBuffer buffer = BufferUtils.createIntBuffer(SnowFlakes.COMPUTE_CONTROL_INTS);
        for (int command = 0; command < 6; command++) {
            buffer.put(0).put(1).put(0).put(0);
        }
        for (int counter = 0; counter < 8; counter++) {
            buffer.put(0);
        }
        buffer.flip();
        return buffer;
    }

    private static boolean isFarComputeSupported() {
        if (!farComputeChecked) {
            farComputeChecked = true;
            farComputeSupported = detectFarComputeSupport();
        }
        return farComputeSupported;
    }

    private static boolean detectFarComputeSupport() {
        GLCapabilities capabilities = GL.getCapabilities();
        if (!capabilities.OpenGL43) {
            return false;
        }
        int maxComputeTextures = getInteger(GL43.GL_MAX_COMPUTE_TEXTURE_IMAGE_UNITS);
        int maxComputeSsbos = getInteger(GL43.GL_MAX_COMPUTE_SHADER_STORAGE_BLOCKS);
        int maxVertexSsbos = getInteger(GL43.GL_MAX_VERTEX_SHADER_STORAGE_BLOCKS);
        int maxInvocations = getInteger(GL43.GL_MAX_COMPUTE_WORK_GROUP_INVOCATIONS);
        int maxSharedBytes = getInteger(GL43.GL_MAX_COMPUTE_SHARED_MEMORY_SIZE);
        int maxWorkGroupsX = getIndexedInteger(GL43.GL_MAX_COMPUTE_WORK_GROUP_COUNT, 0);
        int requiredGroupsX = Math.max(SnowFarField.computeGenerateGroupCount(SnowFarField.CELL_TF_CAPACITY),
                SnowFlakes.COMPUTE_DISPATCH_GROUPS);
        int requiredInvocations = Math.max(SnowFarField.COMPUTE_GENERATE_GROUP_SIZE, SnowFlakes.COMPUTE_GROUP_SIZE);
        return maxComputeTextures >= 16
                && maxComputeSsbos >= COMPUTE_SSBO_SLOTS
                && maxVertexSsbos >= DRAW_SSBO_SLOTS
                && maxInvocations >= requiredInvocations
                && maxSharedBytes >= 1024
                && maxWorkGroupsX >= requiredGroupsX;
    }

    private static boolean useFarCompute() {
        return farComputeMode != FarComputeMode.OFF && !farComputeFailed && isFarComputeSupported();
    }

    private static boolean useNearCompute() {
        return farComputeMode != FarComputeMode.OFF && !nearComputeFailed && isFarComputeSupported();
    }

    /**
     * Sets the runtime snowfall compute mode for A/B comparison between the OpenGL 4.3+ compute fast path and the
     * OpenGL 4.0/4.1 macOS fallback path for both near and far snow.
     */
    public static String setFarComputeMode(FarComputeMode mode) {
        if (mode != farComputeMode || (mode != FarComputeMode.OFF && nearComputeFailed)) {
            stateFilled = false;
            resetTimers();
        }
        farComputeMode = mode;
        if (mode != FarComputeMode.OFF) {
            farComputeFailed = false;
            nearComputeFailed = false;
        }
        return describeFarComputeMode();
    }

    /**
     * Reports the configured snowfall compute mode and which backend is active on this GPU for near and far snow.
     */
    public static String describeFarComputeMode() {
        boolean supported = RenderSystem.isOnRenderThread() ? isFarComputeSupported() : farComputeSupported;
        boolean nearActive = farComputeMode != FarComputeMode.OFF && !nearComputeFailed && supported;
        boolean farActive = farComputeMode != FarComputeMode.OFF && !farComputeFailed && supported;
        String modeName = farComputeMode.name().toLowerCase(Locale.ROOT);
        if (farComputeMode == FarComputeMode.ON && !supported) {
            return "Snow compute mode: on, but OpenGL 4.3 compute is unavailable on this GPU; using fallback "
                    + "(OpenGL 4.0/4.1)";
        }
        boolean nearWarn = nearComputeFailed && farComputeMode != FarComputeMode.OFF;
        boolean farWarn = farComputeFailed && farComputeMode != FarComputeMode.OFF;
        if (nearActive == farActive && !nearWarn && !farWarn) {
            String activeLabel = nearActive ? "compute (OpenGL 4.3+)" : "fallback (OpenGL 4.0/4.1)";
            return "Snow compute mode: " + modeName + "; active: " + activeLabel + " [near + far]";
        }
        String nearLabel = nearActive ? "compute" : (nearWarn ? "fallback (failed, see log)" : "fallback");
        String farLabel = farActive ? "compute" : (farWarn ? "fallback (failed, see log)" : "fallback");
        return "Snow compute mode: " + modeName + "; active: near " + nearLabel + ", far " + farLabel;
    }

    /**
     * Whether our snowfall owns precipitation for the level, suppressing vanilla and spatial snow curtains, legacy
     * ground snow particles, and vanilla rain sounds. Ownership follows WeatherFogRenderer.isActive(level) rather than
     * whether fog drew this frame, so vanilla snow never flashes on join, underwater, under Blindness or Darkness,
     * when the cold gate closes, or when clear weather is pinned.
     */
    public static boolean ownsPrecipitation(@Nullable ClientLevel level) {
        return level != null && !failed && SkySetting.SNOW_ENABLED.isOn() && WeatherFogRenderer.isActive(level);
    }

    /**
     * Whether GPU snowfall passes may draw in this frame, which requires this frame's fog textures.
     */
    private static boolean canDrawThisFrame() {
        return !failed && SkySetting.SNOW_ENABLED.isOn() && WeatherFogRenderer.isDrawnThisFrame();
    }

    static double activeFroxelSnowReach(@Nullable ClientLevel level, double extinction, double blowingExtinction,
            double blowingHeightScale, double froxelRange, boolean eyeSheltered) {
        if (failed || !SkySetting.SNOW_ENABLED.isOn() || level == null) {
            return 0.0;
        }
        double baseBoxSide = 2.0 * SnowQuality.clampNearRadius(SkySetting.SNOW_NEAR_RADIUS.get());
        int effectiveCapacity = SnowQuality.clampMaxFlakes(SkySetting.SNOW_MAX_FLAKES.get());
        int maxFarShells = SnowQuality.clampFarShells(SkySetting.SNOW_FAR_SHELLS.get());
        boolean levelOrRadiusChanged = level != filledLevel || baseBoxSide != lastBaseBoxSide
                || effectiveCapacity != lastEffectiveCapacity;
        WeatherLaw law = ClimateWeather.law();
        double baseFlakeSize = SkySetting.SNOW_FLAKE_SIZE.get();
        double flakeSize = baseFlakeSize * law.flakeSizeShare();
        double flakeShare = SkySetting.SNOW_FLAKE_SHARE.get();
        FarHeights farHeights = ClientSnowField.farHeights();
        boolean hasFarHeights = farHeights != null && farHeights.isPlaced();
        return SnowFlakes.froxelSnowReach(activeBoxTier, levelOrRadiusChanged, SkySetting.SNOW_ADAPTIVE_BOX.isOn(),
                baseBoxSide, extinction, flakeShare, baseFlakeSize, flakeSize, SkySetting.WEATHER_BLOWING_GRAINS.isOn(),
                blowingExtinction, blowingHeightScale, hasFarHeights, SkySetting.SNOW_FAR_FIELD.isOn(), froxelRange,
                eyeSheltered, SkySetting.SNOW_FLUTTER.get(), SkySetting.SNOW_CAVITY_SWIRL.get(), effectiveCapacity,
                maxFarShells, froxelReachSizing);
    }

    static void warmupMotionProgram() {
        if (useNearCompute()) {
            try {
                nearComputeUpdateProgram.use();
                return;
            } catch (RuntimeException exception) {
                nearComputeFailed = true;
                LOGGER.warn("Near-field compute motion shader failed during warmup; falling back to OpenGL 4.0/4.1.",
                        exception);
            }
        }
        motionProgram.use();
    }

    static void warmupLookProgram() {
        if (useNearCompute()) {
            try {
                nearComputeLookProgram.use();
                return;
            } catch (RuntimeException exception) {
                nearComputeFailed = true;
                LOGGER.warn("Near-field compute look shader failed during warmup; falling back to OpenGL 4.0/4.1.",
                        exception);
            }
        }
        lookProgram.use();
    }

    static void warmupCompactProgram() {
        if (useNearCompute()) {
            try {
                nearDrawSplatForegroundProgram.use();
                nearDrawSplatBehindProgram.use();
                nearDrawShapeForegroundProgram.use();
                nearDrawShapeBehindProgram.use();
                return;
            } catch (RuntimeException exception) {
                nearComputeFailed = true;
                LOGGER.warn("Near-field indirect shape and splat draw shaders failed during warmup; falling back to "
                        + "OpenGL 4.0/4.1.", exception);
            }
        }
        compactProgram.use();
    }

    static void warmupDrawProgram() {
        if (useNearCompute()) {
            try {
                nearDrawDotForegroundProgram.use();
                nearDrawDotBehindProgram.use();
                return;
            } catch (RuntimeException exception) {
                nearComputeFailed = true;
                LOGGER.warn("Near-field indirect dot draw shaders failed during warmup; falling back to "
                        + "OpenGL 4.0/4.1.", exception);
            }
        }
        drawProgram.use();
    }

    static void warmupFarCullProgram() {
        if (useFarCompute()) {
            try {
                farComputeCullProgram.use();
                return;
            } catch (RuntimeException exception) {
                farComputeFailed = true;
                LOGGER.warn("Far-field compute cull shader failed during warmup; falling back to OpenGL 4.0/4.1.",
                        exception);
            }
        }
        farCullProgram.use();
    }

    static void warmupFarGenerateProgram() {
        if (useFarCompute()) {
            try {
                farComputeGenerateProgram.use();
                return;
            } catch (RuntimeException exception) {
                farComputeFailed = true;
                LOGGER.warn("Far-field compute generate shader failed during warmup; falling back to OpenGL 4.0/4.1.",
                        exception);
            }
        }
        farGenerateProgram.use();
    }

    static void warmupFarCompactProgram() {
        if (useFarCompute()) {
            try {
                farDrawShapeForegroundProgram.use();
                farDrawShapeBehindProgram.use();
                return;
            } catch (RuntimeException exception) {
                farComputeFailed = true;
                LOGGER.warn("Far-field indirect shape draw shaders failed during warmup; falling back to OpenGL 4.0/4.1.",
                        exception);
            }
        }
        farCompactProgram.use();
    }

    static void warmupFarDrawProgram() {
        if (useFarCompute()) {
            try {
                farDrawDotForegroundProgram.use();
                farDrawDotBehindProgram.use();
                return;
            } catch (RuntimeException exception) {
                farComputeFailed = true;
                LOGGER.warn("Far-field indirect dot draw shaders failed during warmup; falling back to OpenGL 4.0/4.1.",
                        exception);
            }
        }
        farDrawProgram.use();
    }

    static void warmupDepthTilesProgram() {
        depthTilesProgram.use();
    }

    /**
     * Draws flakes and splats that sit behind visible translucent terrain (and in front of opaque terrain) onto
     * mainTarget before translucent terrain is composited over it. Updates the flake simulation once for this frame so
     * the AFTER_WEATHER foreground pass reuses the updated state.
     */
    static void renderBehindTranslucent(ClientLevel level, PoseStack poseStack, Matrix4f projectionMatrix,
            Camera camera, int translucentDepthTexture) {
        if (translucentDepthTexture == 0) {
            return;
        }
        if (level != filledLevel) {
            filledLevel = null;
            stateFilled = false;
            filledCapacity = 0;
            activeBoxTier = 0;
            turbulenceDrift.reset();
            farDrift.reset();
            farVerticalDrift.reset();
            farHasVisible = false;
            depthTilesReady = false;
            opaqueDepthTilesFrameNumber = -1L;
            lastFarActiveShells = 0;
            lastFarMaxRange = 0.0;
            SnowLeeMap.onLevelChanged(level);
            SnowDebugView.reset();
        }
        if (!canDrawThisFrame()) {
            return;
        }
        long allocatedBefore = LightPillarSources.allocatedBytes();
        try {
            boolean runUpdate = updatedFrameNumber != SkyFrame.frameNumber();
            renderPass(level, poseStack, projectionMatrix, camera, translucentDepthTexture, runUpdate, behindDrawTimer,
                    farBehindDrawTimer);
        } catch (RuntimeException exception) {
            failed = true;
            LOGGER.error("The snowfall is not drawn after an error, so vanilla's snow draws again. It is drawn again "
                    + "once the calculated sky is turned on again.", exception);
        } finally {
            frameAllocatedBytes += LightPillarSources.allocatedBytes() - allocatedBefore;
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return;
        }
        lastRenderFrame = SkyFrame.frameNumber();
        lastInstances = 0;
        lastBlowingInstances = 0;
        lastBlowingAskedCount = 0.0;
        ClientLevel level = Minecraft.getInstance().level;
        if (level != filledLevel) {
            filledLevel = null;
            stateFilled = false;
            filledCapacity = 0;
            activeBoxTier = 0;
            turbulenceDrift.reset();
            farDrift.reset();
            farVerticalDrift.reset();
            farHasVisible = false;
            depthTilesReady = false;
            opaqueDepthTilesFrameNumber = -1L;
            lastFarActiveShells = 0;
            lastFarMaxRange = 0.0;
            SnowLeeMap.onLevelChanged(level);
            SnowDebugView.reset();
        }
        if (level != null && ownsPrecipitation(level)) {
            FlakeShapeTexture.prepare();
            if (SkySetting.SNOW_TURBULENCE.get() > 0.0) {
                SnowTurbulenceTexture.prepare();
            }
        }
        if (level == null || !canDrawThisFrame()) {
            lastFrameAllocatedBytes = frameAllocatedBytes;
            frameAllocatedBytes = 0L;
            return;
        }
        long allocatedBefore = LightPillarSources.allocatedBytes();
        try {
            boolean runUpdate = updatedFrameNumber != SkyFrame.frameNumber();
            renderPass(level, event.getPoseStack(), event.getProjectionMatrix(), event.getCamera(), 0, runUpdate,
                    drawTimer, farDrawTimer);
        } catch (RuntimeException exception) {
            failed = true;
            LOGGER.error("The snowfall is not drawn after an error, so vanilla's snow draws again. It is drawn again "
                    + "once the calculated sky is turned on again.", exception);
        } finally {
            frameAllocatedBytes += LightPillarSources.allocatedBytes() - allocatedBefore;
            lastFrameAllocatedBytes = frameAllocatedBytes;
            frameAllocatedBytes = 0L;
        }
    }

    private static void renderPass(ClientLevel level, PoseStack poseStack, Matrix4f projectionMatrix, Camera camera,
            int translucentDepthTexture, boolean runUpdate, SkyDrawTimer activeDrawTimer,
            SkyDrawTimer activeFarDrawTimer) {
        double baseBoxSide = 2.0 * SnowQuality.clampNearRadius(SkySetting.SNOW_NEAR_RADIUS.get());
        int effectiveCapacity = SnowQuality.clampMaxFlakes(SkySetting.SNOW_MAX_FLAKES.get());
        boolean sizingChanged = baseBoxSide != lastBaseBoxSide || effectiveCapacity != lastEffectiveCapacity;
        if (baseBoxSide != lastBaseBoxSide) {
            lastBaseBoxSide = baseBoxSide;
        }
        if (effectiveCapacity != lastEffectiveCapacity) {
            lastEffectiveCapacity = effectiveCapacity;
        }
        WeatherLaw law = ClimateWeather.law();
        double baseFlakeSize = SkySetting.SNOW_FLAKE_SIZE.get();
        double flakeSize = baseFlakeSize * law.flakeSizeShare();
        double flakeShare = SkySetting.SNOW_FLAKE_SHARE.get();
        double extinction = WeatherFogRenderer.eyeExtinction();
        FarHeights farHeights = ClientSnowField.farHeights();
        double blowingExtinction = WeatherFogRenderer.blowingExtinction();
        double blowingHeightScale = WeatherFogRenderer.blowingHeightScale();
        SnowFlakes.computeFrameSizing(activeBoxTier, sizingChanged, SkySetting.SNOW_ADAPTIVE_BOX.isOn(), runUpdate,
                baseBoxSide, extinction, flakeShare, baseFlakeSize, flakeSize, SkySetting.WEATHER_BLOWING_GRAINS.isOn(),
                blowingExtinction, blowingHeightScale, farHeights != null && farHeights.isPlaced(), effectiveCapacity,
                frameSizing);
        activeBoxTier = frameSizing.boxTier;
        double boxSide = frameSizing.boxSide;
        lastBoxSide = boxSide;
        lastAskedCount = frameSizing.askedCount;
        double drawnCount = frameSizing.drawnCount;
        int fallingInstances = frameSizing.fallingInstances;
        double blowingGrainSize = frameSizing.blowingGrainSize;
        boolean blowingGrainsActive = frameSizing.blowingGrainsActive;
        double blowingAskedCount = frameSizing.blowingAskedCount;
        double blowingDrawnCount = frameSizing.blowingDrawnCount;
        int blowingGrainStart = frameSizing.blowingGrainStart;
        int blowingInstances = frameSizing.blowingInstances;
        if (fallingInstances + blowingInstances <= 0 || !prepareState()) {
            return;
        }
        RenderTarget mainTarget = Minecraft.getInstance().getMainRenderTarget();
        viewProjection.set(projectionMatrix).mul(poseStack.last().pose());
        float pixelsPerBlock = projectionMatrix.m11() * mainTarget.height * 0.5F;
        Vec3 cameraPosition = camera.getPosition();
        int previousProgram = getInteger(GL20.GL_CURRENT_PROGRAM);
        int previousFramebuffer = getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousVertexArray = getInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        boolean blending = GL11.glIsEnabled(GL11.GL_BLEND);
        int sourceColor = getInteger(GL14.GL_BLEND_SRC_RGB);
        int destinationColor = getInteger(GL14.GL_BLEND_DST_RGB);
        int sourceAlpha = getInteger(GL14.GL_BLEND_SRC_ALPHA);
        int destinationAlpha = getInteger(GL14.GL_BLEND_DST_ALPHA);
        int colorEquation = getInteger(GL20.GL_BLEND_EQUATION_RGB);
        int alphaEquation = getInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        int depthFunction = getInteger(GL11.GL_DEPTH_FUNC);
        boolean depthWrites = getBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean culling = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        viewportBuffer.clear();
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewportBuffer);
        int viewportX = viewportBuffer.get(0);
        int viewportY = viewportBuffer.get(1);
        int viewportWidth = viewportBuffer.get(2);
        int viewportHeight = viewportBuffer.get(3);
        int activeTexture = GlStateManager._getActiveTexture();
        int saved2DUnits = runUpdate ? UPDATE_2D_TEXTURE_UNITS : DRAW_2D_TEXTURE_UNITS;
        for (int unit = 0; unit < saved2DUnits; unit++) {
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + unit);
            previousTextures[unit] = getInteger(GL11.GL_TEXTURE_BINDING_2D);
        }
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + FLAKE_SHAPES_UNIT);
        int previousFlakeShapesTexture = getInteger(GL30.GL_TEXTURE_BINDING_2D_ARRAY);
        int previousExcessTexture = 0;
        int previousTurbulenceTexture = 0;
        int previousShapeVolumeTexture = 0;
        int previousSnowFieldTexture = 0;
        int previousLookFroxels = 0;
        int previousFarFroxels = 0;
        int previousTransformFeedback = 0;
        boolean rasterizerDiscard = false;
        boolean saveComputeState = isFarComputeSupported()
                && (useFarCompute() || farLastUsedCompute || useNearCompute() || nearLastUsedCompute);
        int savedSsboSlots = runUpdate ? COMPUTE_SSBO_SLOTS : DRAW_SSBO_SLOTS;
        int previousSsboGeneric = 0;
        int previousDrawIndirectBuffer = 0;
        int previousDispatchIndirectBuffer = 0;
        if (saveComputeState) {
            previousSsboGeneric = getInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING);
            previousDrawIndirectBuffer = getInteger(GL40.GL_DRAW_INDIRECT_BUFFER_BINDING);
            if (runUpdate) {
                previousDispatchIndirectBuffer = getInteger(GL43.GL_DISPATCH_INDIRECT_BUFFER_BINDING);
            }
            for (int slot = 0; slot < savedSsboSlots; slot++) {
                previousSsboBuffers[slot] = getIndexedInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING, slot);
                previousSsboStarts[slot] = getIndexedLong(GL43.GL_SHADER_STORAGE_BUFFER_START, slot);
                previousSsboSizes[slot] = getIndexedLong(GL43.GL_SHADER_STORAGE_BUFFER_SIZE, slot);
            }
        }
        if (runUpdate) {
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + EXCESS_UNIT);
            previousExcessTexture = getInteger(GL30.GL_TEXTURE_BINDING_2D_ARRAY);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + TURBULENCE_UNIT);
            previousTurbulenceTexture = getInteger(GL12.GL_TEXTURE_BINDING_3D);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SHAPE_VOLUME_UNIT);
            previousShapeVolumeTexture = getInteger(GL12.GL_TEXTURE_BINDING_3D);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SNOW_FIELD_UNIT);
            previousSnowFieldTexture = getInteger(GL12.GL_TEXTURE_BINDING_3D);
            previousTransformFeedback = getInteger(GL40.GL_TRANSFORM_FEEDBACK_BINDING);
            rasterizerDiscard = GL11.glIsEnabled(GL30.GL_RASTERIZER_DISCARD);
            previousLookFroxels = arrayTextureOn(LOOK_LAMP_FROXELS_UNIT);
            previousFarFroxels = arrayTextureOn(FAR_LAMP_FROXELS_UNIT);
            lampUnits.save();
        }
        try {
            RenderSystem.disableScissor();
            RenderSystem.disableCull();
            if (runUpdate) {
                FlakeShapeTexture.prepare();
                if (SkySetting.SNOW_TURBULENCE.get() > 0.0) {
                    SnowTurbulenceTexture.prepare();
                }
                WeatherWind wind = WeatherFogRenderer.wind();
                double baseFallSpeed = SnowFlakes.fallSpeed(SkySetting.SNOW_FALL_SPEED.get(),
                        SkySetting.SNOW_BLIZZARD_FALL_SPEED.get(), law.stormIntensity());
                double flakeFallSpeed = baseFallSpeed * law.flakeFallShare();
                double maxDrift = SnowFlakes.maxDrift(SkySetting.SNOW_MAX_DRIFT.get(),
                        SkySetting.SNOW_BLIZZARD_MAX_DRIFT.get(), law.stormIntensity());
                double flakeWindSpeed = SnowFlakes.driftSpeed(
                        SnowFlakes.windSpeed(wind.speed(), SkySetting.SNOW_WIND_SHARE.get()), baseFallSpeed,
                        maxDrift);
                double windDirection = wind.direction();
                boolean wantsNoLeaves = SkySetting.SNOW_LEE.isOn() || FogCavityMap.isActive() || blowingGrainsActive
                        || SkySetting.SNOW_COLLISION.isOn() || SkySetting.SNOW_FAR_FIELD.isOn();
                int noLeavesTexture = wantsNoLeaves ? ClientSnowField.prepareNoLeavesHeights() : 0;
                SnowLeeMap.step(level, farHeights, noLeavesTexture, windDirection, flakeWindSpeed, flakeFallSpeed);
                boolean hasHeights = noLeavesTexture != 0 && farHeights != null && farHeights.isPlaced();
                if (!hasHeights) {
                    blowingDrawnCount = 0.0;
                    blowingGrainStart = effectiveCapacity;
                    blowingInstances = 0;
                    blowingGrainsActive = false;
                }
                boolean leeActive = SnowLeeMap.isActive() && hasHeights;
                boolean cavityActive = FogCavityMap.isActive() && hasHeights;
                lastDebugWindDirection = windDirection;
                lastDebugFlakeWindSpeed = flakeWindSpeed;
                lastDebugBaseFallSpeed = baseFallSpeed;
                lastDebugNoLeavesTexture = noLeavesTexture;
                lastDebugHasHeights = hasHeights;
                lastDebugLeeActive = leeActive;
                lastDebugCavityActive = cavityActive;
                LampLightField lampField = WeatherFogRenderer.isSnowColorFromLightmap() ? ClientLampLight.field(level)
                        : null;
                double splatSeconds = SkySetting.SNOW_SPLAT_SECONDS.get();
                resetTimersIfSettingsChanged(effectiveCapacity, 0.5 * baseBoxSide, splatSeconds, useNearCompute(),
                        useFarCompute());
                updateTimer.begin();
                try {
                    boolean hasTranslucent = translucentDepthTexture != 0;
                    updateDepthTiles(mainTarget, translucentDepthTexture);
                    update(level, mainTarget, law, cameraPosition, boxSide, effectiveCapacity, baseFlakeSize, flakeSize,
                            drawnCount, fallingInstances, blowingGrainStart, blowingDrawnCount, blowingGrainSize,
                            blowingHeightScale, splatSeconds, pixelsPerBlock, farHeights, noLeavesTexture, hasHeights,
                            leeActive, cavityActive, blowingGrainsActive, windDirection, flakeWindSpeed, baseFallSpeed,
                            lampField, hasTranslucent);
                    updateFarField(level, mainTarget, law, cameraPosition, boxSide, baseFlakeSize, flakeSize,
                            drawnCount, extinction, pixelsPerBlock, farHeights, hasHeights, leeActive, cavityActive,
                            windDirection, flakeWindSpeed, baseFallSpeed, flakeFallSpeed, lampField, hasTranslucent);
                    long currentFrame = SkyFrame.frameNumber();
                    updatedFrameNumber = currentFrame;
                    lastUpdateFrame = currentFrame;
                } finally {
                    updateTimer.end();
                }
            }
            if (translucentDepthTexture == 0 && SnowDebugView.isSurfaceMode()) {
                SnowDebugView.renderSurface(level, mainTarget, viewProjection, cameraPosition,
                        lastDebugWindDirection, lastDebugFlakeWindSpeed, lastDebugBaseFallSpeed, farHeights,
                        lastDebugNoLeavesTexture, lastDebugHasHeights, lastDebugLeeActive, lastDebugCavityActive);
            }
            if (SnowDebugView.isFlakesMode()) {
                if (translucentDepthTexture == 0 && stateFilled) {
                    SnowDebugView.renderFlakes(mainTarget, viewProjection, cameraPosition, pixelsPerBlock, boxSide,
                            effectiveCapacity, blowingGrainStart, drawnCount, blowingDrawnCount, nearLastUsedCompute,
                            nearStateSoaBuffer, stateTextures[currentState], farHeights, lastDebugNoLeavesTexture,
                            lastDebugHasHeights, lastDebugLeeActive, lastDebugCavityActive);
                }
            } else {
                activeDrawTimer.begin();
                try {
                    draw(mainTarget, cameraPosition, flakeSize, blowingGrainStart, blowingGrainSize, pixelsPerBlock,
                            translucentDepthTexture, activeFarDrawTimer);
                    long currentFrame = SkyFrame.frameNumber();
                    if (translucentDepthTexture != 0) {
                        lastBehindFrame = currentFrame;
                    } else {
                        lastDrawFrame = currentFrame;
                    }
                } finally {
                    activeDrawTimer.end();
                }
            }
        } finally {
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
            RenderSystem.depthFunc(depthFunction);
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
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + FLAKE_SHAPES_UNIT);
            GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, previousFlakeShapesTexture);
            if (runUpdate) {
                if (rasterizerDiscard) {
                    GL11.glEnable(GL30.GL_RASTERIZER_DISCARD);
                } else {
                    GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
                }
                GL40.glBindTransformFeedback(GL40.GL_TRANSFORM_FEEDBACK, previousTransformFeedback);
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + EXCESS_UNIT);
                GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, previousExcessTexture);
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + TURBULENCE_UNIT);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousTurbulenceTexture);
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SHAPE_VOLUME_UNIT);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousShapeVolumeTexture);
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SNOW_FIELD_UNIT);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousSnowFieldTexture);
                bindArrayTexture(LOOK_LAMP_FROXELS_UNIT, previousLookFroxels);
                bindArrayTexture(FAR_LAMP_FROXELS_UNIT, previousFarFroxels);
                lampUnits.restore();
            }
            if (saveComputeState) {
                for (int slot = 0; slot < savedSsboSlots; slot++) {
                    int buffer = previousSsboBuffers[slot];
                    long size = previousSsboSizes[slot];
                    if (buffer == 0 || size <= 0L) {
                        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, slot, buffer);
                    } else {
                        GL30.glBindBufferRange(GL43.GL_SHADER_STORAGE_BUFFER, slot, buffer,
                                previousSsboStarts[slot], size);
                    }
                }
                GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, previousSsboGeneric);
                GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, previousDrawIndirectBuffer);
                if (runUpdate) {
                    GL15.glBindBuffer(GL43.GL_DISPATCH_INDIRECT_BUFFER, previousDispatchIndirectBuffer);
                }
            }
            for (int unit = 0; unit < saved2DUnits; unit++) {
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + unit);
                RenderSystem.bindTexture(previousTextures[unit]);
            }
            RenderSystem.activeTexture(activeTexture);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousFramebuffer);
        }
        lastInstances = fallingInstances;
        lastBlowingInstances = blowingInstances;
        lastBlowingAskedCount = blowingAskedCount;
    }

    /**
     * Runs the near-field motion and look passes on the OpenGL 4.3+ compute fast path when active, or on the OpenGL
     * 4.0/4.1 MRT plus transform-feedback fallback path. While paused, motion and re-entry are skipped while look
     * refreshes visibility for camera movement. On a mid-update compute failure, immediately initializes and runs the
     * fallback path with fill = true on the same frame so no garbage frame is drawn.
     */
    private static void update(ClientLevel level, RenderTarget mainTarget, WeatherLaw law, Vec3 camera, double boxSide,
            int effectiveCapacity, double baseFlakeSize, double splatFlakeSize, double drawnCount, int fallingInstances,
            int blowingGrainStart, double blowingDrawnCount, double blowingGrainSize, double blowingHeightScale,
            double splatSeconds, float pixelsPerBlock, @Nullable FarHeights farHeights, int noLeavesTexture,
            boolean hasHeights, boolean leeActive, boolean cavityActive, boolean blowingGrainsActive,
            double windDirection, double flakeWindSpeed, double baseFallSpeed, @Nullable LampLightField lampField,
            boolean hasTranslucent) {
        double stepSeconds = WeatherFogRenderer.frameStepSeconds();
        int blockX = Mth.floor(camera.x);
        int blockY = Mth.floor(camera.y);
        int blockZ = Mth.floor(camera.z);
        boolean originTooFar = stateFilled && (Math.abs((long) blockX - splatOriginX) > SPLAT_ORIGIN_LIMIT
                || Math.abs((long) blockY - splatOriginY) > SPLAT_ORIGIN_LIMIT
                || Math.abs((long) blockZ - splatOriginZ) > SPLAT_ORIGIN_LIMIT);
        boolean fill = !stateFilled || boxSide != filledBoxSide || effectiveCapacity != filledCapacity
                || level != filledLevel || originTooFar;
        boolean advance = fill || stepSeconds > 0.0;
        if (fill) {
            lastUpdateCameraX = camera.x;
            lastUpdateCameraY = camera.y;
            lastUpdateCameraZ = camera.z;
            filledBoxSide = boxSide;
            filledCapacity = effectiveCapacity;
            filledLevel = level;
            splatOriginX = blockX;
            splatOriginY = blockY;
            splatOriginZ = blockZ;
        }
        boolean bindNoLeaves = hasHeights && (leeActive || cavityActive || blowingGrainsActive
                || SkySetting.SNOW_COLLISION.isOn() || SkySetting.SNOW_FAR_FIELD.isOn());
        bindTexture(LEE_MAP_UNIT, leeActive ? SnowLeeMap.texture() : 0);
        bindTexture(NO_LEAVES_HEIGHT_UNIT, bindNoLeaves ? noLeavesTexture : 0);
        bindTexture(SMOOTH_HEIGHT_UNIT, leeActive ? SnowLeeMap.smoothTexture() : 0);
        bindTexture(CAVITY_MAP_UNIT, cavityActive ? FogCavityMap.texture() : 0);

        SnowFlakes.frustumPlaneScales(viewProjection.m00(), viewProjection.m10(), viewProjection.m20(),
                viewProjection.m01(), viewProjection.m11(), viewProjection.m21(), viewProjection.m03(),
                viewProjection.m13(), viewProjection.m23(), frustumPlaneScales);
        boolean useDepthTiles = depthTilesReady && depthTileSourceWidth == mainTarget.width
                && depthTileSourceHeight == mainTarget.height;

        SnowShapeVolume volume = SkySetting.SNOW_COLLISION.isOn() ? ClientSnowField.shapeVolume() : null;
        if (volume != null && !volume.hasPosition()) {
            volume = null;
        }
        double turbulenceScale = 1.0;
        int turbulenceTexture = 0;
        double turbulenceStrength = 0.0;
        SnowField snowField = null;
        int snowFieldTexture = 0;
        boolean hasSnowField = false;
        float highestSurface = level.getMaxBuildHeight();
        boolean motionPrepared = false;
        if (advance) {
            if (volume != null) {
                SnowShapeTextures.upload(volume);
            }
            lastCollided = volume != null;
            updateFrameCounter++;
            turbulenceScale = SnowTurbulence.clampScale(SkySetting.SNOW_TURBULENCE_SCALE.get());
            turbulenceTexture = SnowTurbulenceTexture.texture();
            turbulenceStrength = turbulenceTexture != 0
                    ? SnowTurbulence.strength(SkySetting.SNOW_TURBULENCE.get(), flakeWindSpeed) : 0.0;
            if (stepSeconds > 0.0 && turbulenceStrength > 0.0) {
                turbulenceDrift.advance(stepSeconds, flakeWindSpeed, windDirection, turbulenceScale);
            }
            turbulenceDrift.primaryEyeUv(camera.x, camera.y, camera.z, turbulenceScale, turbEyeUv1);
            turbulenceDrift.secondaryEyeUv(camera.x, camera.y, camera.z, turbulenceScale, turbEyeUv2);
            snowField = ClientSnowField.field();
            snowFieldTexture = ClientSnowField.fieldTexture();
            hasSnowField = snowField != null && snowFieldTexture != 0 && SnowFieldTextures.hasShownBox();
            int rawHighestSurface = ClientSnowField.highestSurface();
            highestSurface = rawHighestSurface == Integer.MAX_VALUE ? level.getMaxBuildHeight() : rawHighestSurface;
            motionPrepared = true;
        }

        boolean ranCompute = false;
        if (useNearCompute()) {
            try {
                ensureNearComputeResources();
                runNearCompute(mainTarget, law, fill, advance, stepSeconds, windDirection, flakeWindSpeed,
                        baseFallSpeed, turbulenceStrength, turbulenceScale, turbulenceTexture, boxSide,
                        effectiveCapacity, baseFlakeSize, splatFlakeSize, drawnCount, fallingInstances,
                        blowingGrainStart, blowingDrawnCount, blowingGrainSize, blowingHeightScale, pixelsPerBlock,
                        camera, blockX, blockY, blockZ, volume, snowField, snowFieldTexture, hasSnowField,
                        highestSurface, farHeights, bindNoLeaves, leeActive, cavityActive, lampField, useDepthTiles,
                        hasTranslucent);
                ranCompute = true;
            } catch (RuntimeException exception) {
                nearComputeFailed = true;
                nearLastUsedCompute = false;
                stateFilled = false;
                LOGGER.warn("The OpenGL 4.3 near-field snowfall compute path failed; falling back to OpenGL 4.0/4.1.",
                        exception);
            }
        }

        boolean updatedCamera = advance;
        if (!ranCompute) {
            boolean fallbackFill = fill || !stateFilled;
            boolean fallbackAdvance = advance || fallbackFill;
            if (fallbackFill) {
                lastUpdateCameraX = camera.x;
                lastUpdateCameraY = camera.y;
                lastUpdateCameraZ = camera.z;
                filledBoxSide = boxSide;
                filledCapacity = effectiveCapacity;
                filledLevel = level;
                splatOriginX = blockX;
                splatOriginY = blockY;
                splatOriginZ = blockZ;
            }
            if (fallbackAdvance && !motionPrepared) {
                if (volume != null) {
                    SnowShapeTextures.upload(volume);
                }
                lastCollided = volume != null;
                updateFrameCounter++;
                turbulenceScale = SnowTurbulence.clampScale(SkySetting.SNOW_TURBULENCE_SCALE.get());
                turbulenceTexture = SnowTurbulenceTexture.texture();
                turbulenceStrength = turbulenceTexture != 0
                        ? SnowTurbulence.strength(SkySetting.SNOW_TURBULENCE.get(), flakeWindSpeed) : 0.0;
                if (stepSeconds > 0.0 && turbulenceStrength > 0.0) {
                    turbulenceDrift.advance(stepSeconds, flakeWindSpeed, windDirection, turbulenceScale);
                }
                turbulenceDrift.primaryEyeUv(camera.x, camera.y, camera.z, turbulenceScale, turbEyeUv1);
                turbulenceDrift.secondaryEyeUv(camera.x, camera.y, camera.z, turbulenceScale, turbEyeUv2);
                snowField = ClientSnowField.field();
                snowFieldTexture = ClientSnowField.fieldTexture();
                hasSnowField = snowField != null && snowFieldTexture != 0 && SnowFieldTextures.hasShownBox();
                int rawHighestSurface = ClientSnowField.highestSurface();
                highestSurface = rawHighestSurface == Integer.MAX_VALUE ? level.getMaxBuildHeight() : rawHighestSurface;
            }
            ensureNearFallbackResources();
            int activeRows = Math.max(1, effectiveCapacity / SnowFlakes.STATE_WIDTH);
            RenderSystem.viewport(0, 0, SnowFlakes.STATE_WIDTH, activeRows);
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            int shareVolume = WeatherFogRenderer.shareVolumeTexture();
            if (fallbackAdvance) {
                int next = 1 - currentState;
                motionTimer.begin();
                try {
                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, motionFramebuffers[next]);
                    bindTexture(STATE_UNIT, stateTextures[currentState]);
                    bindTexture(VELOCITY_UNIT, velocityTextures[currentState]);
                    RenderSystem.activeTexture(GL13.GL_TEXTURE0 + TURBULENCE_UNIT);
                    GL11.glBindTexture(GL12.GL_TEXTURE_3D, turbulenceTexture);
                    bindTexture(SPLAT_UNIT, splatTextures[currentState]);
                    RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SHAPE_VOLUME_UNIT);
                    GL11.glBindTexture(GL12.GL_TEXTURE_3D, SnowShapeTextures.volumeTexture());
                    bindTexture(SHAPE_ROWS_UNIT, SnowShapeTextures.rowsTexture());
                    RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SNOW_FIELD_UNIT);
                    GL11.glBindTexture(GL12.GL_TEXTURE_3D, hasSnowField ? snowFieldTexture : 0);
                    bindTexture(MOTION_SHARE_VOLUME_UNIT, shareVolume);
                    motionProgram.use();
                    motionProgram.setDrawBuffers();
                    motionProgram.setUniforms(law, fallbackFill, stepSeconds, windDirection, flakeWindSpeed,
                            baseFallSpeed, SkySetting.SNOW_INERTIA.get(), turbulenceStrength, turbulenceScale,
                            turbEyeUv1, turbEyeUv2, blowingGrainStart, blowingHeightScale, bindNoLeaves,
                            shareVolume != 0, boxSide, camera, blockX, blockY, blockZ, volume, snowField, hasSnowField,
                            highestSurface, farHeights, leeActive, cavityActive, updateFrameCounter);
                    SkyGlPass.drawFullScreenQuad();
                } finally {
                    motionTimer.end();
                }
                currentState = next;
                updatedCamera = true;
            }

            lookTimer.begin();
            try {
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, lookFramebuffer);
                bindTexture(STATE_UNIT, stateTextures[currentState]);
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + EXCESS_UNIT);
                GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, WeatherFogRenderer.excessTexture());
                bindTexture(SHARE_VOLUME_UNIT, shareVolume);
                bindTexture(SPLAT_UNIT, splatTextures[currentState]);
                bindTexture(LOOK_VELOCITY_UNIT, velocityTextures[currentState]);
                bindTexture(LOOK_DEPTH_TILES_UNIT, useDepthTiles ? depthTileTexture : 0);
                bindLightmap(LIGHTMAP_UNIT, lampField != null);
                lookProgram.use();
                lookProgram.setDrawBuffers();
                lookProgram.setUniforms(mainTarget, boxSide, effectiveCapacity, baseFlakeSize, splatFlakeSize,
                        drawnCount, blowingGrainStart, blowingDrawnCount, blowingGrainSize, blowingHeightScale,
                        bindNoLeaves, volume != null, pixelsPerBlock, shareVolume != 0, camera, blockX, blockY, blockZ,
                        farHeights, leeActive, cavityActive, useDepthTiles, hasTranslucent);
                lookProgram.lamps.bind(lampField, camera, ClientLampLight.fade());
                bindLampFroxels(LOOK_LAMP_FROXELS_UNIT, lookProgram.hasLampFroxelsUniform,
                        lookProgram.lampLiftMaxUniform, lookProgram.lampFroxelBoundsUniform,
                        lookProgram.lampFroxelActiveSlicesUniform);
                SkyGlPass.drawFullScreenQuad();
            } finally {
                lookTimer.end();
            }
            compact(effectiveCapacity, fallingInstances, blowingGrainStart, splatSeconds);
        }

        nearLastUsedCompute = ranCompute;
        if (updatedCamera) {
            lastUpdateCameraX = camera.x;
            lastUpdateCameraY = camera.y;
            lastUpdateCameraZ = camera.z;
        }
        stateFilled = true;
    }

    /**
     * OpenGL 4.3+ near-field compute fast path: runs single-pass in-place motion update over nearStateSoaBuffer when
     * advancing or filling, then runs fused look and compaction into nearDots, nearShapes, nearSplats,
     * behind-translucent index partitions and DrawArraysIndirectCommands.
     */
    private static void runNearCompute(RenderTarget mainTarget, WeatherLaw law, boolean fill, boolean advance,
            double stepSeconds, double windDirection, double flakeWindSpeed, double baseFallSpeed,
            double turbulenceStrength, double turbulenceScale, int turbulenceTexture, double boxSide,
            int effectiveCapacity, double baseFlakeSize, double splatFlakeSize, double drawnCount, int fallingInstances,
            int blowingGrainStart, double blowingDrawnCount, double blowingGrainSize, double blowingHeightScale,
            float pixelsPerBlock, Vec3 camera, int blockX, int blockY, int blockZ, @Nullable SnowShapeVolume volume,
            @Nullable SnowField snowField, int snowFieldTexture, boolean hasSnowField, float highestSurface,
            @Nullable FarHeights farHeights, boolean bindNoLeaves, boolean leeActive, boolean cavityActive,
            @Nullable LampLightField lampField, boolean useDepthTiles, boolean hasTranslucent) {
        int dispatchGroups = Math.max(1, effectiveCapacity / SnowFlakes.COMPUTE_GROUP_SIZE);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 1, nearStateSoaBuffer);

        int shareVolume = WeatherFogRenderer.shareVolumeTexture();
        if (advance) {
            motionTimer.begin();
            try {
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + TURBULENCE_UNIT);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, turbulenceTexture);
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SHAPE_VOLUME_UNIT);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, SnowShapeTextures.volumeTexture());
                bindTexture(SHAPE_ROWS_UNIT, SnowShapeTextures.rowsTexture());
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SNOW_FIELD_UNIT);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, hasSnowField ? snowFieldTexture : 0);
                bindTexture(MOTION_SHARE_VOLUME_UNIT, shareVolume);
                nearComputeUpdateProgram.use();
                nearComputeUpdateProgram.setUniforms(law, fill, stepSeconds, windDirection, flakeWindSpeed,
                        baseFallSpeed, SkySetting.SNOW_INERTIA.get(), turbulenceStrength, turbulenceScale, turbEyeUv1,
                        turbEyeUv2, effectiveCapacity, blowingGrainStart, blowingHeightScale, bindNoLeaves,
                        shareVolume != 0, boxSide, camera, blockX, blockY, blockZ, volume, snowField, hasSnowField,
                        highestSurface, farHeights, leeActive, cavityActive, updateFrameCounter);
                GL43.glDispatchCompute(dispatchGroups, 1, 1);
                GL42.glMemoryBarrier(GL43.GL_SHADER_STORAGE_BARRIER_BIT);
            } finally {
                motionTimer.end();
            }
        }

        lookTimer.begin();
        try {
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, nearControlBuffer);
            nearControlResetBuffer.rewind();
            GL15.glBufferSubData(GL43.GL_SHADER_STORAGE_BUFFER, 0L, nearControlResetBuffer);
            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, nearControlBuffer);
            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 2, nearDotsBuffer);
            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 3, nearShapesBuffer);
            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 4, nearSplatsBuffer);
            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 5, nearBehindIndicesBuffer);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0 + EXCESS_UNIT);
            GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, WeatherFogRenderer.excessTexture());
            bindTexture(SHARE_VOLUME_UNIT, shareVolume);
            bindTexture(LOOK_DEPTH_TILES_UNIT, useDepthTiles ? depthTileTexture : 0);
            bindLightmap(LIGHTMAP_UNIT, lampField != null);
            nearComputeLookProgram.use();
            nearComputeLookProgram.setUniforms(mainTarget, boxSide, effectiveCapacity, baseFlakeSize, splatFlakeSize,
                    drawnCount, fallingInstances, blowingGrainStart, blowingDrawnCount, blowingGrainSize,
                    blowingHeightScale, bindNoLeaves, volume != null, pixelsPerBlock, shareVolume != 0, camera, blockX,
                    blockY, blockZ, farHeights, leeActive, cavityActive, useDepthTiles, hasTranslucent);
            nearComputeLookProgram.lamps.bind(lampField, camera, ClientLampLight.fade());
            bindLampFroxels(LOOK_LAMP_FROXELS_UNIT, nearComputeLookProgram.hasLampFroxelsUniform,
                    nearComputeLookProgram.lampLiftMaxUniform, nearComputeLookProgram.lampFroxelBoundsUniform,
                    nearComputeLookProgram.lampFroxelActiveSlicesUniform);
            GL43.glDispatchCompute(dispatchGroups, 1, 1);
            GL42.glMemoryBarrier(GL43.GL_SHADER_STORAGE_BARRIER_BIT | GL42.GL_COMMAND_BARRIER_BIT
                    | GL42.GL_BUFFER_UPDATE_BARRIER_BIT);
        } finally {
            lookTimer.end();
        }
    }

    /**
     * Compacts visible splat indices followed by visible flake indices into visibleBuffer via transform feedback,
     * covering disjoint falling ([0, fallingInstances)) and blowing ([blowingGrainStart, effectiveCapacity)) index
     * ranges with all splats ordered ahead of all flakes so both draw passes issue a single glDrawTransformFeedback
     * call.
     */
    private static void compact(int effectiveCapacity, int fallingInstances, int blowingGrainStart,
            double splatSeconds) {
        int fallingGroups = (fallingInstances + SnowFlakes.COMPACT_GROUP_SIZE - 1) / SnowFlakes.COMPACT_GROUP_SIZE;
        int blowingInstances = effectiveCapacity - blowingGrainStart;
        int blowingFirstGroup = blowingGrainStart / SnowFlakes.COMPACT_GROUP_SIZE;
        int blowingGroups = blowingInstances > 0
                ? (effectiveCapacity / SnowFlakes.COMPACT_GROUP_SIZE) - blowingFirstGroup : 0;
        compactProgram.use();
        GL30.glBindVertexArray(emptyVertexArray);
        GL40.glBindTransformFeedback(GL40.GL_TRANSFORM_FEEDBACK, visibleTransformFeedback);
        GL11.glEnable(GL30.GL_RASTERIZER_DISCARD);
        GL30.glBeginTransformFeedback(GL11.GL_POINTS);
        try {
            if (splatSeconds > 0.0) {
                bindTexture(DRAW_FLAKE_COLOR_UNIT, splatDrawColorTexture);
                compactProgram.setSplatPass(true);
                if (fallingGroups > 0) {
                    compactProgram.setRange(0, 0, fallingInstances);
                    GL11.glDrawArrays(GL11.GL_POINTS, 0, fallingGroups);
                }
                if (blowingGroups > 0) {
                    compactProgram.setRange(blowingFirstGroup, blowingGrainStart, effectiveCapacity);
                    GL11.glDrawArrays(GL11.GL_POINTS, 0, blowingGroups);
                }
            }
            bindTexture(DRAW_FLAKE_COLOR_UNIT, flakeDrawColorTexture);
            compactProgram.setSplatPass(false);
            if (fallingGroups > 0) {
                compactProgram.setRange(0, 0, fallingInstances);
                GL11.glDrawArrays(GL11.GL_POINTS, 0, fallingGroups);
            }
            if (blowingGroups > 0) {
                compactProgram.setRange(blowingFirstGroup, blowingGrainStart, effectiveCapacity);
                GL11.glDrawArrays(GL11.GL_POINTS, 0, blowingGroups);
            }
        } finally {
            GL30.glEndTransformFeedback();
            GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
        }
    }

    /**
     * Builds the opaque-only 1/4, 1/16, and 1/64 Hi-Z depth tile textures ahead of weather fog injection so froxel
     * slices strictly behind opaque geometry can early-out and SnowfallRenderer can reuse the opaque pyramid on the
     * same frame. Saves and restores all GL bindings it touches. Allocates nothing.
     * @return the 16x16 Hi-Z depth tile texture id, or 0 if unavailable
     */
    static int updateOpaqueDepthTiles(RenderTarget mainTarget) {
        int mainDepthTexture = mainTarget.getDepthTextureId();
        if (depthTilesFailed || mainDepthTexture <= 0 || mainTarget.width <= 0 || mainTarget.height <= 0) {
            return 0;
        }
        long frame = SkyFrame.frameNumber();
        if (depthTilesReady && opaqueDepthTilesFrameNumber == frame && depthTileSourceWidth == mainTarget.width
                && depthTileSourceHeight == mainTarget.height) {
            return depthTileTexture;
        }
        if (!ensureDepthTileTargets(mainTarget.width, mainTarget.height)) {
            return 0;
        }
        int previousFramebuffer = getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousProgram = getInteger(GL20.GL_CURRENT_PROGRAM);
        int previousActiveTexture = getInteger(GL13.GL_ACTIVE_TEXTURE);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int previousTex0 = getInteger(GL11.GL_TEXTURE_BINDING_2D);
        RenderSystem.activeTexture(GL13.GL_TEXTURE1);
        int previousTex1 = getInteger(GL11.GL_TEXTURE_BINDING_2D);
        viewportBuffer.clear();
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewportBuffer);
        int viewportX = viewportBuffer.get(0);
        int viewportY = viewportBuffer.get(1);
        int viewportWidth = viewportBuffer.get(2);
        int viewportHeight = viewportBuffer.get(3);
        try {
            depthTilesProgram.use();
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthTileQuarterFramebuffer);
            RenderSystem.viewport(0, 0, depthTileQuarterWidth, depthTileQuarterHeight);
            bindTexture(0, mainDepthTexture);
            bindTexture(1, 0);
            depthTilesProgram.setUniforms(mainTarget.width, mainTarget.height, 0, false);
            SkyGlPass.drawFullScreenQuad();

            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthTileFramebuffer);
            RenderSystem.viewport(0, 0, depthTileWidth, depthTileHeight);
            bindTexture(0, depthTileQuarterTexture);
            bindTexture(1, 0);
            depthTilesProgram.setUniforms(depthTileQuarterWidth, depthTileQuarterHeight, 2, false);
            SkyGlPass.drawFullScreenQuad();

            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthTileCoarseFramebuffer);
            RenderSystem.viewport(0, 0, depthTileCoarseWidth, depthTileCoarseHeight);
            bindTexture(0, depthTileTexture);
            bindTexture(1, 0);
            depthTilesProgram.setUniforms(depthTileWidth, depthTileHeight, 2, false);
            SkyGlPass.drawFullScreenQuad();

            opaqueDepthTilesFrameNumber = frame;
            depthTilesReady = true;
            return depthTileTexture;
        } catch (RuntimeException exception) {
            depthTilesFailed = true;
            depthTilesReady = false;
            opaqueDepthTilesFrameNumber = -1L;
            LOGGER.warn("The snowfall Hi-Z opaque depth tile pass failed; continuing without tile culling.", exception);
            return 0;
        } finally {
            bindTexture(0, previousTex0);
            bindTexture(1, previousTex1);
            RenderSystem.activeTexture(previousActiveTexture);
            GL20.glUseProgram(previousProgram);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousFramebuffer);
            RenderSystem.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
        }
    }

    /**
     * The 16x16 Hi-Z tiles of the opaque depth that updateOpaqueDepthTiles built this frame, or 0 when it built none.
     */
    static int opaqueDepthTileTexture() {
        return depthTilesReady && opaqueDepthTilesFrameNumber == SkyFrame.frameNumber() ? depthTileTexture : 0;
    }

    static int depthTileWidth() {
        return depthTileWidth;
    }

    static int depthTileHeight() {
        return depthTileHeight;
    }

    /**
     * Builds the three-step Hi-Z depth tile pyramid (RG32F) for this frame: .r holds the conservative maximum opaque
     * depth and .g holds the conservative minimum effective translucent depth (tDepth where tDepth < opaque, else 1.0).
     * Reuses the opaque-only pyramid already built for weather fog injection on the same frame when no translucent
     * depth is present, and skips rebuilding the 1/64 coarse opaque level when already current. Allocates nothing.
     */
    private static void updateDepthTiles(RenderTarget mainTarget, int translucentDepthTexture) {
        int mainDepthTexture = mainTarget.getDepthTextureId();
        if (depthTilesFailed || mainDepthTexture <= 0 || mainTarget.width <= 0 || mainTarget.height <= 0) {
            depthTilesReady = false;
            return;
        }
        long frame = SkyFrame.frameNumber();
        boolean opaqueCurrent = depthTilesReady && opaqueDepthTilesFrameNumber == frame
                && depthTileSourceWidth == mainTarget.width && depthTileSourceHeight == mainTarget.height;
        if (translucentDepthTexture == 0 && opaqueCurrent) {
            return;
        }
        depthTilesReady = false;
        if (!ensureDepthTileTargets(mainTarget.width, mainTarget.height)) {
            return;
        }
        depthTilesTimer.begin();
        try {
            depthTilesProgram.use();
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthTileQuarterFramebuffer);
            RenderSystem.viewport(0, 0, depthTileQuarterWidth, depthTileQuarterHeight);
            bindTexture(0, mainDepthTexture);
            bindTexture(1, translucentDepthTexture);
            depthTilesProgram.setUniforms(mainTarget.width, mainTarget.height, 0, translucentDepthTexture != 0);
            SkyGlPass.drawFullScreenQuad();

            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthTileFramebuffer);
            RenderSystem.viewport(0, 0, depthTileWidth, depthTileHeight);
            bindTexture(0, depthTileQuarterTexture);
            bindTexture(1, 0);
            depthTilesProgram.setUniforms(depthTileQuarterWidth, depthTileQuarterHeight,
                    translucentDepthTexture != 0 ? 1 : 2, false);
            SkyGlPass.drawFullScreenQuad();

            if (!opaqueCurrent) {
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthTileCoarseFramebuffer);
                RenderSystem.viewport(0, 0, depthTileCoarseWidth, depthTileCoarseHeight);
                bindTexture(0, depthTileTexture);
                bindTexture(1, 0);
                depthTilesProgram.setUniforms(depthTileWidth, depthTileHeight, 2, false);
                SkyGlPass.drawFullScreenQuad();
                opaqueDepthTilesFrameNumber = frame;
            }

            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, mainTarget.frameBufferId);
            depthTilesReady = true;
        } finally {
            depthTilesTimer.end();
        }
    }

    /**
     * Allocates or resizes the 1/4, 1/16, and 1/64 Hi-Z depth tile targets to match mainTarget. Restores all
     * modified framebuffer and 2D texture bindings before returning.
     */
    private static boolean ensureDepthTileTargets(int sourceWidth, int sourceHeight) {
        if (depthTileTexture != 0 && sourceWidth == depthTileSourceWidth && sourceHeight == depthTileSourceHeight) {
            return true;
        }
        int targetQuarterWidth = SnowFarField.depthQuarterDimension(sourceWidth);
        int targetQuarterHeight = SnowFarField.depthQuarterDimension(sourceHeight);
        int targetTileWidth = SnowFarField.depthTileDimension(sourceWidth);
        int targetTileHeight = SnowFarField.depthTileDimension(sourceHeight);
        int targetCoarseWidth = SnowFarField.depthCoarseDimension(sourceWidth);
        int targetCoarseHeight = SnowFarField.depthCoarseDimension(sourceHeight);
        boolean allocate = depthTileTexture == 0;
        int createdQuarterTexture = allocate ? 0 : depthTileQuarterTexture;
        int createdTileTexture = allocate ? 0 : depthTileTexture;
        int createdCoarseTexture = allocate ? 0 : depthTileCoarseTexture;
        int createdQuarterFramebuffer = allocate ? 0 : depthTileQuarterFramebuffer;
        int createdTileFramebuffer = allocate ? 0 : depthTileFramebuffer;
        int createdCoarseFramebuffer = allocate ? 0 : depthTileCoarseFramebuffer;
        int previousTexture = getInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousDrawFramebuffer = getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousReadFramebuffer = getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        try {
            if (allocate) {
                createdQuarterTexture = GL11.glGenTextures();
                createdTileTexture = GL11.glGenTextures();
                createdCoarseTexture = GL11.glGenTextures();
                createdQuarterFramebuffer = GL30.glGenFramebuffers();
                createdTileFramebuffer = GL30.glGenFramebuffers();
                createdCoarseFramebuffer = GL30.glGenFramebuffers();
            }
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, createdQuarterTexture);
            if (allocate) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            }
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RG32F, targetQuarterWidth, targetQuarterHeight, 0,
                    GL30.GL_RG, GL11.GL_FLOAT, (FloatBuffer) null);

            GL11.glBindTexture(GL11.GL_TEXTURE_2D, createdTileTexture);
            if (allocate) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            }
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RG32F, targetTileWidth, targetTileHeight, 0,
                    GL30.GL_RG, GL11.GL_FLOAT, (FloatBuffer) null);

            GL11.glBindTexture(GL11.GL_TEXTURE_2D, createdCoarseTexture);
            if (allocate) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            }
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RG32F, targetCoarseWidth, targetCoarseHeight, 0,
                    GL30.GL_RG, GL11.GL_FLOAT, (FloatBuffer) null);

            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, createdQuarterFramebuffer);
            if (allocate) {
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                        createdQuarterTexture, 0);
                GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
            }
            int quarterStatus = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (quarterStatus != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("The snowfall quarter depth tile framebuffer is incomplete with status "
                        + quarterStatus);
            }

            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, createdTileFramebuffer);
            if (allocate) {
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                        createdTileTexture, 0);
                GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
            }
            int tileStatus = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (tileStatus != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("The snowfall depth tile framebuffer is incomplete with status "
                        + tileStatus);
            }

            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, createdCoarseFramebuffer);
            if (allocate) {
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                        createdCoarseTexture, 0);
                GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
            }
            int coarseStatus = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (coarseStatus != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("The snowfall coarse depth tile framebuffer is incomplete with status "
                        + coarseStatus);
            }
        } catch (RuntimeException exception) {
            if (allocate) {
                if (createdQuarterTexture != 0) {
                    GL11.glDeleteTextures(createdQuarterTexture);
                }
                if (createdTileTexture != 0) {
                    GL11.glDeleteTextures(createdTileTexture);
                }
                if (createdCoarseTexture != 0) {
                    GL11.glDeleteTextures(createdCoarseTexture);
                }
                if (createdQuarterFramebuffer != 0) {
                    GL30.glDeleteFramebuffers(createdQuarterFramebuffer);
                }
                if (createdTileFramebuffer != 0) {
                    GL30.glDeleteFramebuffers(createdTileFramebuffer);
                }
                if (createdCoarseFramebuffer != 0) {
                    GL30.glDeleteFramebuffers(createdCoarseFramebuffer);
                }
            }
            depthTilesFailed = true;
            LOGGER.warn("The snowfall Hi-Z depth tile targets could not be prepared; continuing without tile culling.",
                    exception);
            return false;
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDrawFramebuffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFramebuffer);
        }
        depthTileQuarterTexture = createdQuarterTexture;
        depthTileTexture = createdTileTexture;
        depthTileCoarseTexture = createdCoarseTexture;
        depthTileQuarterFramebuffer = createdQuarterFramebuffer;
        depthTileFramebuffer = createdTileFramebuffer;
        depthTileCoarseFramebuffer = createdCoarseFramebuffer;
        depthTileSourceWidth = sourceWidth;
        depthTileSourceHeight = sourceHeight;
        depthTileQuarterWidth = targetQuarterWidth;
        depthTileQuarterHeight = targetQuarterHeight;
        depthTileWidth = targetTileWidth;
        depthTileHeight = targetTileHeight;
        depthTileCoarseWidth = targetCoarseWidth;
        depthTileCoarseHeight = targetCoarseHeight;
        return true;
    }

    /**
     * Runs Pass 1 (per-shell cell frustum & annulus cull into farCellTransformFeedback) and Pass 2 (deterministic
     * world-anchored flake expansion, shelter/lee/cavity masking, lamp light and froxel fog shading into
     * farVisibleTransformFeedback) once per frame while snowFarField is on. Allocates nothing.
     */
    private static void updateFarField(ClientLevel level, RenderTarget mainTarget, WeatherLaw law, Vec3 camera,
            double boxSide, double baseFlakeSize, double flakeSize, double drawnCount, double extinction,
            float pixelsPerBlock, @Nullable FarHeights farHeights, boolean hasNoLeavesHeights, boolean leeActive,
            boolean cavityActive, double windDirection, double flakeWindSpeed, double baseFallSpeed,
            double flakeFallSpeed, @Nullable LampLightField lampField, boolean hasTranslucent) {
        farHasVisible = false;
        lastFarActiveShells = 0;
        lastFarMaxRange = 0.0;
        if (!SkySetting.SNOW_FAR_FIELD.isOn() || !(drawnCount > 0.0) || !(boxSide > 0.0)) {
            return;
        }
        double halfSide = 0.5 * boxSide;
        double edgeFade = SnowFlakes.boxFadeWidth(boxSide, BOX_FADE_WIDTH);
        double froxelRange = WeatherFogRenderer.froxelRangeDistance();
        boolean eyeSheltered = WeatherFogRenderer.isEyeSheltered();
        int maxFarShells = SnowQuality.clampFarShells(SkySetting.SNOW_FAR_SHELLS.get());
        double farBudgetScale = SnowQuality.clampFarBudgetScale(SkySetting.SNOW_FAR_BUDGET_SCALE.get());
        double maxRange = SnowFarField.maxRange(boxSide, froxelRange, extinction, eyeSheltered, maxFarShells);
        if (!(maxRange > halfSide)) {
            return;
        }
        double nearDensity = drawnCount / (boxSide * boxSide * boxSide);
        double stepSeconds = WeatherFogRenderer.frameStepSeconds();
        double windVelX = flakeWindSpeed * Math.cos(windDirection);
        double windVelZ = flakeWindSpeed * Math.sin(windDirection);
        if (stepSeconds > 0.0) {
            farDrift.advance(stepSeconds, windVelX, flakeFallSpeed, windVelZ);
            double verticalFallSpeed = SnowFarField.cavityVerticalFallSpeed(flakeFallSpeed, flakeWindSpeed,
                    SkySetting.SNOW_CAVITY_DOWNDRAFT.get());
            farVerticalDrift.advance(stepSeconds, 0.0, verticalFallSpeed, 0.0);
        }
        double flutterRadius = SkySetting.SNOW_FLUTTER.get();
        double cavitySwirl = SkySetting.SNOW_CAVITY_SWIRL.get();
        double shutterSeconds = SkySetting.SNOW_STREAK_SECONDS.get();
        double turbulenceScale = SnowTurbulence.clampScale(SkySetting.SNOW_TURBULENCE_SCALE.get());
        int turbulenceTexture = SnowTurbulenceTexture.texture();
        double turbulenceStrength = turbulenceTexture != 0
                ? SnowTurbulence.strength(SkySetting.SNOW_TURBULENCE.get(), flakeWindSpeed) : 0.0;
        if (turbulenceStrength > 0.0) {
            turbulenceDrift.primaryEyeUv(camera.x, camera.y, camera.z, turbulenceScale, turbEyeUv1);
        }

        int activeShellCount = 0;
        double cellFlutterPad = SnowFarField.cellFlutterPad(flutterRadius, cavitySwirl);
        double verticalOuterPad = Math.max(SnowFarField.CELL_BASE_PAD, cellFlutterPad);
        farBaseCellIdBuffer.clear();
        farGridOriginBuffer.clear();
        farVerticalBaseCellIdBuffer.clear();
        farVerticalGridOriginBuffer.clear();
        for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
            SnowFarField.ShellLod lod = farShellLods[shell];
            SnowFarField.computeShellLod(shell, nearDensity, flakeSize, halfSide, edgeFade, maxRange, maxFarShells,
                    farBudgetScale, lod);
            boolean active = lod.batchCount > 0 && lod.flakesPerCell > 0.0;
            farShellActive[shell] = active;
            farShellInner[shell] = SnowFarField.shellInnerBound(shell, halfSide, edgeFade);
            farShellOuter[shell] = SnowFarField.shellOuterBound(shell, halfSide, maxRange);
            farShellTurbMaxPad[shell] = SnowFarField.cellTurbulenceMaxPad(shell, SnowFarField.DRIFT_STREAM_WIND,
                    turbulenceStrength);
            double windOuterPad = SnowFarField.cellPadAtDistance(shell, SnowFarField.DRIFT_STREAM_WIND,
                    farShellOuter[shell], halfSide, flutterRadius, cavitySwirl, turbulenceStrength);
            farShellGridHalf[shell] = active
                    ? SnowFarField.gridHalf(farShellOuter[shell], lod.cellSize, windOuterPad)
                    : 0;
            farShellVerticalGridHalf[shell] = active
                    ? SnowFarField.gridHalf(farShellOuter[shell], lod.cellSize, verticalOuterPad)
                    : 0;
            farDrift.gridFrame(lod.cellSize, camera.x, camera.y, camera.z, farTempBaseCellId, farTempGridOrigin);
            int offset = shell * 3;
            farBaseCellIdBuffer.put(offset, farTempBaseCellId[0]);
            farBaseCellIdBuffer.put(offset + 1, farTempBaseCellId[1]);
            farBaseCellIdBuffer.put(offset + 2, farTempBaseCellId[2]);
            farGridOriginBuffer.put(offset, farTempGridOrigin[0]);
            farGridOriginBuffer.put(offset + 1, farTempGridOrigin[1]);
            farGridOriginBuffer.put(offset + 2, farTempGridOrigin[2]);
            farVerticalDrift.gridFrame(lod.cellSize, camera.x, camera.y, camera.z, farTempBaseCellId,
                    farTempGridOrigin);
            farVerticalBaseCellIdBuffer.put(offset, farTempBaseCellId[0]);
            farVerticalBaseCellIdBuffer.put(offset + 1, farTempBaseCellId[1]);
            farVerticalBaseCellIdBuffer.put(offset + 2, farTempBaseCellId[2]);
            farVerticalGridOriginBuffer.put(offset, farTempGridOrigin[0]);
            farVerticalGridOriginBuffer.put(offset + 1, farTempGridOrigin[1]);
            farVerticalGridOriginBuffer.put(offset + 2, farTempGridOrigin[2]);
            if (active) {
                activeShellCount++;
            }
        }
        if (activeShellCount == 0) {
            return;
        }
        double leeFallSpeed = SnowLee.leeFallSpeed(SnowLeeMap.publishedSlope(), flakeWindSpeed);
        double maxHalfStreak = 0.5 * Math.max(0.0, shutterSeconds)
                * (2.0 * flakeWindSpeed + Math.max(4.0 * baseFallSpeed, leeFallSpeed)
                        + SnowFarField.TURBULENCE_PEAK_FACTOR * turbulenceStrength
                        + (flutterRadius + Math.max(0.0, cavitySwirl)) * SnowFlakes.LARGEST_FLUTTER_RADIUS_SHARE
                                * (4.0 * 2.0 * Math.PI / SnowFarField.FLUTTER_CYCLE_SECONDS));
        double maxRadiusScale = 1.0;
        for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
            if (farShellActive[shell] && farShellLods[shell].radiusScale > maxRadiusScale) {
                maxRadiusScale = farShellLods[shell].radiusScale;
            }
        }
        double maxReachFactor = Math.max(SnowFarField.SPRITE_REACH,
                SnowFlakes.SHAPE_REACH * FlakeShapeTexture.maxTileScale());
        double maxQuadReach = 2.0 * 1.42 * maxReachFactor
                * (0.5 * baseFlakeSize * 2.5 * SnowFlakes.LARGEST_SIZE_SHARE * maxRadiusScale);

        int blockX = Mth.floor(camera.x);
        int blockY = Mth.floor(camera.y);
        int blockZ = Mth.floor(camera.z);
        SnowField snowField = ClientSnowField.field();
        int snowFieldTexture = ClientSnowField.fieldTexture();
        boolean hasSnowField = snowField != null && snowFieldTexture != 0 && SnowFieldTextures.hasShownBox();
        int farHeightsTexture = ClientSnowField.heightTexture();
        boolean hasFarHeights = farHeightsTexture != 0 && farHeights != null && farHeights.isPlaced();
        boolean useDepthTiles = depthTilesReady && depthTileSourceWidth == mainTarget.width
                && depthTileSourceHeight == mainTarget.height;

        farUpdateTimer.begin();
        try {
            boolean ranCompute = false;
            if (useFarCompute()) {
                try {
                    ensureFarComputeResources();
                    runFarFieldCompute(mainTarget, law, camera, halfSide, edgeFade, maxRange, maxFarShells,
                            flutterRadius, cellFlutterPad, maxHalfStreak, maxQuadReach, windVelX, windVelZ,
                            baseFallSpeed, baseFlakeSize, shutterSeconds, pixelsPerBlock, blockX, blockY, blockZ,
                            level.getMinBuildHeight(), turbulenceTexture, turbulenceStrength, turbulenceScale,
                            snowField, snowFieldTexture, hasSnowField, farHeights, farHeightsTexture, hasFarHeights,
                            hasNoLeavesHeights, leeActive, cavityActive, flakeWindSpeed, lampField, useDepthTiles,
                            hasTranslucent);
                    ranCompute = true;
                } catch (RuntimeException exception) {
                    farComputeFailed = true;
                    LOGGER.warn("The OpenGL 4.3 far-field snowfall compute path failed; falling back to OpenGL 4.0/4.1.",
                            exception);
                }
            }
            if (!ranCompute) {
                ensureFarFallbackResources();
                runFarFieldFallback(mainTarget, law, camera, halfSide, edgeFade, maxRange, maxFarShells, flutterRadius,
                        cellFlutterPad, maxHalfStreak, maxQuadReach, windVelX, windVelZ, baseFallSpeed, baseFlakeSize,
                        shutterSeconds, pixelsPerBlock, blockX, blockY, blockZ, level.getMinBuildHeight(),
                        turbulenceTexture, turbulenceStrength, turbulenceScale, snowField, snowFieldTexture,
                        hasSnowField, farHeights, farHeightsTexture, hasFarHeights, hasNoLeavesHeights, leeActive,
                        cavityActive, flakeWindSpeed, lampField, useDepthTiles, hasTranslucent);
            }
            farLastUsedCompute = ranCompute;
        } finally {
            farUpdateTimer.end();
        }
        farHasVisible = true;
        lastFarActiveShells = activeShellCount;
        lastFarMaxRange = maxRange;
    }

    /**
     * OpenGL 4.3+ far-field compute fast path: Pass 1 (snow_far_cull.comp) culls shell cells into farComputeCellBuffer
     * and updates dispatchGroupsX; Pass 2 (snow_far_generate.comp via glDispatchComputeIndirect) expands, shades and
     * compacts surviving flakes directly into farDotsBuffer, farShapesBuffer, behind-translucent index buffers and
     * DrawArraysIndirectCommands without any 2D MRT atlas or Pass 2B compaction.
     */
    private static void runFarFieldCompute(RenderTarget mainTarget, WeatherLaw law, Vec3 camera, double halfSide,
            double edgeFade, double maxRange, int maxFarShells, double flutterRadius, double cellFlutterPad,
            double maxHalfStreak, double maxQuadReach, double windVelX, double windVelZ, double baseFallSpeed,
            double baseFlakeSize, double shutterSeconds, float pixelsPerBlock, int blockX, int blockY, int blockZ,
            int minBuildHeight, int turbulenceTexture, double turbulenceStrength, double turbulenceScale,
            @Nullable SnowField snowField, int snowFieldTexture, boolean hasSnowField, @Nullable FarHeights farHeights,
            int farHeightsTexture, boolean hasFarHeights, boolean hasNoLeavesHeights, boolean leeActive,
            boolean cavityActive, double flakeWindSpeed, @Nullable LampLightField lampField, boolean useDepthTiles,
            boolean hasTranslucent) {
        GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, farControlBuffer);
        farControlResetBuffer.rewind();
        GL15.glBufferSubData(GL43.GL_SHADER_STORAGE_BUFFER, 0L, farControlResetBuffer);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, farControlBuffer);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 1, farComputeCellBuffer);

        bindTexture(FAR_DEPTH_TILES_UNIT, useDepthTiles ? depthTileCoarseTexture : 0);
        farComputeCullProgram.use();
        farComputeCullProgram.setFrameUniforms(mainTarget, halfSide, cellFlutterPad, maxHalfStreak, maxQuadReach,
                camera, blockX, blockY, blockZ, minBuildHeight, cavityActive, farHeights, useDepthTiles);
        for (int shell = 0; shell < maxFarShells; shell++) {
            if (!farShellActive[shell]) {
                continue;
            }
            int originOffset = shell * 3;
            int windGridHalf = farShellGridHalf[shell];
            int windSpan = 2 * windGridHalf + 1;
            int windCellCount = windSpan * windSpan * windSpan;
            farComputeCullProgram.setShellUniforms(shell, SnowFarField.DRIFT_STREAM_WIND,
                    farShellLods[shell].cellSize, windGridHalf, farShellLods[shell].batchCount,
                    farGridOriginBuffer.get(originOffset), farGridOriginBuffer.get(originOffset + 1),
                    farGridOriginBuffer.get(originOffset + 2), farShellInner[shell], farShellOuter[shell],
                    farShellTurbMaxPad[shell]);
            GL43.glDispatchCompute(SnowFarField.computeCullGroupCount(windCellCount), 1, 1);
            if (cavityActive) {
                int vertGridHalf = farShellVerticalGridHalf[shell];
                int vertSpan = 2 * vertGridHalf + 1;
                int vertCellCount = vertSpan * vertSpan * vertSpan;
                farComputeCullProgram.setShellUniforms(shell, SnowFarField.DRIFT_STREAM_VERTICAL,
                        farShellLods[shell].cellSize, vertGridHalf, farShellLods[shell].batchCount,
                        farVerticalGridOriginBuffer.get(originOffset),
                        farVerticalGridOriginBuffer.get(originOffset + 1),
                        farVerticalGridOriginBuffer.get(originOffset + 2), farShellInner[shell],
                        farShellOuter[shell], 0.0);
                GL43.glDispatchCompute(SnowFarField.computeCullGroupCount(vertCellCount), 1, 1);
            }
        }
        GL42.glMemoryBarrier(GL43.GL_SHADER_STORAGE_BARRIER_BIT | GL42.GL_COMMAND_BARRIER_BIT);

        bindTexture(FAR_HEIGHTS_UNIT, hasFarHeights ? farHeightsTexture : 0);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + TURBULENCE_UNIT);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, turbulenceTexture);
        bindLightmap(FAR_LIGHTMAP_UNIT, lampField != null);
        bindTexture(FAR_DEPTH_TILES_UNIT, useDepthTiles ? depthTileTexture : 0);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SNOW_FIELD_UNIT);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, hasSnowField ? snowFieldTexture : 0);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 2, farDotsBuffer);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 3, farShapesBuffer);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 4, farBehindDotIndicesBuffer);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 5, farBehindShapeIndicesBuffer);
        farComputeGenerateProgram.use();
        farComputeGenerateProgram.setUniforms(mainTarget, law, halfSide, edgeFade, maxRange, maxFarShells,
                flutterRadius, farDrift.flutterTime(), windVelX, windVelZ, baseFallSpeed, baseFlakeSize,
                shutterSeconds, pixelsPerBlock, camera, blockX, blockY, blockZ, turbulenceStrength, turbulenceScale,
                turbEyeUv1, snowField, hasSnowField, farHeights, hasFarHeights, hasNoLeavesHeights, leeActive,
                cavityActive, flakeWindSpeed, useDepthTiles, hasTranslucent);
        farComputeGenerateProgram.lamps.bind(lampField, camera, ClientLampLight.fade());
        bindLampFroxels(FAR_LAMP_FROXELS_UNIT, farComputeGenerateProgram.hasLampFroxelsUniform,
                farComputeGenerateProgram.lampLiftMaxUniform, farComputeGenerateProgram.lampFroxelBoundsUniform,
                farComputeGenerateProgram.lampFroxelActiveSlicesUniform);
        GL15.glBindBuffer(GL43.GL_DISPATCH_INDIRECT_BUFFER, farControlBuffer);
        GL43.glDispatchComputeIndirect(SnowFarField.COMPUTE_DISPATCH_INDIRECT_OFFSET);
        GL42.glMemoryBarrier(GL43.GL_SHADER_STORAGE_BARRIER_BIT | GL42.GL_COMMAND_BARRIER_BIT
                | GL42.GL_BUFFER_UPDATE_BARRIER_BIT);
    }

    /**
     * OpenGL 4.0/4.1 macOS fallback far-field path: Pass 1 TF cell cull, Pass 2A 8x4 fragment-tile generation across
     * three MRTs, and Pass 2B 1-uint TF compaction.
     */
    private static void runFarFieldFallback(RenderTarget mainTarget, WeatherLaw law, Vec3 camera, double halfSide,
            double edgeFade, double maxRange, int maxFarShells, double flutterRadius, double cellFlutterPad,
            double maxHalfStreak, double maxQuadReach, double windVelX, double windVelZ, double baseFallSpeed,
            double baseFlakeSize, double shutterSeconds, float pixelsPerBlock, int blockX, int blockY, int blockZ,
            int minBuildHeight, int turbulenceTexture, double turbulenceStrength, double turbulenceScale,
            @Nullable SnowField snowField, int snowFieldTexture, boolean hasSnowField, @Nullable FarHeights farHeights,
            int farHeightsTexture, boolean hasFarHeights, boolean hasNoLeavesHeights, boolean leeActive,
            boolean cavityActive, double flakeWindSpeed, @Nullable LampLightField lampField, boolean useDepthTiles,
            boolean hasTranslucent) {
        // Pass 1: cull grid cells of each active shell into farCellTransformFeedback (near shells first, wind +
        // vertical cavity per shell):
        bindTexture(FAR_DEPTH_TILES_UNIT, useDepthTiles ? depthTileCoarseTexture : 0);
        GL11.glEnable(GL30.GL_RASTERIZER_DISCARD);
        try {
            farCullProgram.use();
            farCullProgram.setFrameUniforms(mainTarget, halfSide, cellFlutterPad, maxHalfStreak, maxQuadReach,
                    camera, blockX, blockY, blockZ, minBuildHeight, cavityActive, farHeights, useDepthTiles);
            GL30.glBindVertexArray(emptyVertexArray);
            GL40.glBindTransformFeedback(GL40.GL_TRANSFORM_FEEDBACK, farCellTransformFeedback);
            GL30.glBeginTransformFeedback(GL11.GL_POINTS);
            try {
                for (int shell = 0; shell < maxFarShells; shell++) {
                    if (!farShellActive[shell]) {
                        continue;
                    }
                    int originOffset = shell * 3;
                    int windGridHalf = farShellGridHalf[shell];
                    int windSpan = 2 * windGridHalf + 1;
                    int windCellCount = windSpan * windSpan * windSpan;
                    farCullProgram.setShellUniforms(shell, SnowFarField.DRIFT_STREAM_WIND,
                            farShellLods[shell].cellSize, windGridHalf, farShellLods[shell].batchCount,
                            farGridOriginBuffer.get(originOffset), farGridOriginBuffer.get(originOffset + 1),
                            farGridOriginBuffer.get(originOffset + 2), farShellInner[shell], farShellOuter[shell],
                            farShellTurbMaxPad[shell]);
                    GL11.glDrawArrays(GL11.GL_POINTS, 0, windCellCount);
                    if (cavityActive) {
                        int vertGridHalf = farShellVerticalGridHalf[shell];
                        int vertSpan = 2 * vertGridHalf + 1;
                        int vertCellCount = vertSpan * vertSpan * vertSpan;
                        farCullProgram.setShellUniforms(shell, SnowFarField.DRIFT_STREAM_VERTICAL,
                                farShellLods[shell].cellSize, vertGridHalf, farShellLods[shell].batchCount,
                                farVerticalGridOriginBuffer.get(originOffset),
                                farVerticalGridOriginBuffer.get(originOffset + 1),
                                farVerticalGridOriginBuffer.get(originOffset + 2), farShellInner[shell],
                                farShellOuter[shell], 0.0);
                        GL11.glDrawArrays(GL11.GL_POINTS, 0, vertCellCount);
                    }
                }
            } finally {
                GL30.glEndTransformFeedback();
            }
        } finally {
            GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
        }

        // Pass 2A: rasterize each surviving cell batch into an 8x4 fragment tile across farGenerateFramebuffer:
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, farGenerateFramebuffer);
        RenderSystem.viewport(0, 0, SnowFarField.STRIP_ATLAS_WIDTH, SnowFarField.STRIP_ATLAS_HEIGHT);
        bindTexture(FAR_HEIGHTS_UNIT, hasFarHeights ? farHeightsTexture : 0);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + TURBULENCE_UNIT);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, turbulenceTexture);
        bindLightmap(FAR_LIGHTMAP_UNIT, lampField != null);
        bindTexture(FAR_DEPTH_TILES_UNIT, useDepthTiles ? depthTileTexture : 0);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + SNOW_FIELD_UNIT);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, hasSnowField ? snowFieldTexture : 0);
        farGenerateProgram.use();
        farGenerateProgram.setDrawBuffers();
        farGenerateProgram.setUniforms(mainTarget, law, halfSide, edgeFade, maxRange, maxFarShells, flutterRadius,
                farDrift.flutterTime(), windVelX, windVelZ, baseFallSpeed, baseFlakeSize, shutterSeconds,
                pixelsPerBlock, camera, blockX, blockY, blockZ, turbulenceStrength, turbulenceScale, turbEyeUv1,
                snowField, hasSnowField, farHeights, hasFarHeights, hasNoLeavesHeights, leeActive, cavityActive,
                flakeWindSpeed, useDepthTiles, hasTranslucent);
        farGenerateProgram.lamps.bind(lampField, camera, ClientLampLight.fade());
        bindLampFroxels(FAR_LAMP_FROXELS_UNIT, farGenerateProgram.hasLampFroxelsUniform,
                farGenerateProgram.lampLiftMaxUniform, farGenerateProgram.lampFroxelBoundsUniform,
                farGenerateProgram.lampFroxelActiveSlicesUniform);
        GL30.glBindVertexArray(farCellVertexArray);
        GL40.glDrawTransformFeedback(GL11.GL_POINTS, farCellTransformFeedback);

        // Pass 2B: unbind farGenerateFramebuffer and compact surviving 8x4 tile texels into 1-uint entries:
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, mainTarget.frameBufferId);
        bindTexture(DRAW_FLAKE_COLOR_UNIT, farDrawColorWeightTexture);
        farCompactProgram.use();
        GL30.glBindVertexArray(emptyVertexArray);
        GL40.glBindTransformFeedback(GL40.GL_TRANSFORM_FEEDBACK, farVisibleTransformFeedback);
        GL11.glEnable(GL30.GL_RASTERIZER_DISCARD);
        GL30.glBeginTransformFeedback(GL11.GL_POINTS);
        try {
            GL40.glDrawTransformFeedback(GL11.GL_POINTS, farCellTransformFeedback);
        } finally {
            GL30.glEndTransformFeedback();
            GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
        }
    }

    /**
     * Projects the compacted visible far flakes and near splats/flakes into the main target, binding its framebuffer
     * for drawing, with the depth test of the scene and no depth writes. Face culling is off, since the quads' winding
     * is not kept.
     */
    private static void draw(RenderTarget mainTarget, Vec3 camera, double flakeSize, int blowingGrainStart,
            double blowingGrainSize, float pixelsPerBlock, int translucentDepthTexture,
            SkyDrawTimer activeFarDrawTimer) {
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, mainTarget.frameBufferId);
        RenderSystem.viewport(0, 0, mainTarget.width, mainTarget.height);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
        RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
        boolean behindPass = translucentDepthTexture != 0;
        bindTexture(TRANSLUCENT_DEPTH_UNIT, translucentDepthTexture);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + FLAKE_SHAPES_UNIT);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, FlakeShapeTexture.texture());
        if (farHasVisible && SkySetting.SNOW_FAR_FIELD.isOn()) {
            activeFarDrawTimer.begin();
            try {
                if (farLastUsedCompute) {
                    try {
                        GL30.glBindVertexArray(emptyVertexArray);
                        GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, farControlBuffer);
                        if (behindPass) {
                            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, farDotsBuffer);
                            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 1, farBehindDotIndicesBuffer);
                            farDrawDotBehindProgram.use();
                            farDrawDotBehindProgram.setUniforms(mainTarget);
                            GL40.glDrawArraysIndirect(GL11.GL_TRIANGLES, SnowFarField.COMPUTE_BEHIND_DOT_DRAW_OFFSET);

                            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, farShapesBuffer);
                            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 1, farBehindShapeIndicesBuffer);
                            farDrawShapeBehindProgram.use();
                            farDrawShapeBehindProgram.setUniforms(mainTarget);
                            GL40.glDrawArraysIndirect(GL11.GL_TRIANGLES, SnowFarField.COMPUTE_BEHIND_SHAPE_DRAW_OFFSET);
                        } else {
                            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, farDotsBuffer);
                            farDrawDotForegroundProgram.use();
                            farDrawDotForegroundProgram.setUniforms(mainTarget);
                            GL40.glDrawArraysIndirect(GL11.GL_TRIANGLES, SnowFarField.COMPUTE_DOT_DRAW_OFFSET);

                            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, farShapesBuffer);
                            farDrawShapeForegroundProgram.use();
                            farDrawShapeForegroundProgram.setUniforms(mainTarget);
                            GL40.glDrawArraysIndirect(GL11.GL_TRIANGLES, SnowFarField.COMPUTE_SHAPE_DRAW_OFFSET);
                        }
                    } catch (RuntimeException exception) {
                        farComputeFailed = true;
                        farLastUsedCompute = false;
                        LOGGER.warn("The OpenGL 4.3 far-field snowfall indirect draw failed; falling back to "
                                + "OpenGL 4.0/4.1.", exception);
                    }
                } else {
                    bindTexture(DRAW_FLAKE_POS_UNIT, farDrawGeom0Texture);
                    bindTexture(DRAW_FLAKE_COLOR_UNIT, farDrawGeom1Texture);
                    bindTexture(DRAW_FLAKE_STREAK_UNIT, farDrawColorWeightTexture);
                    farDrawProgram.use();
                    farDrawProgram.setUniforms(mainTarget);
                    farDrawProgram.setClipAgainstTranslucent(behindPass);
                    GL30.glBindVertexArray(farVisibleVertexArray);
                    GL40.glDrawTransformFeedback(GL11.GL_POINTS, farVisibleTransformFeedback);
                }
            } finally {
                activeFarDrawTimer.end();
            }
        }
        if (nearLastUsedCompute) {
            try {
                GL30.glBindVertexArray(emptyVertexArray);
                GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, nearControlBuffer);
                if (behindPass) {
                    GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 1, nearBehindIndicesBuffer);

                    GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, nearSplatsBuffer);
                    nearDrawSplatBehindProgram.use();
                    nearDrawSplatBehindProgram.setUniforms(mainTarget);
                    GL40.glDrawArraysIndirect(GL11.GL_TRIANGLES, SnowFlakes.COMPUTE_BEHIND_SPLAT_DRAW_OFFSET);

                    GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, nearDotsBuffer);
                    nearDrawDotBehindProgram.use();
                    nearDrawDotBehindProgram.setUniforms(mainTarget);
                    GL40.glDrawArraysIndirect(GL11.GL_TRIANGLES, SnowFlakes.COMPUTE_BEHIND_DOT_DRAW_OFFSET);

                    GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, nearShapesBuffer);
                    nearDrawShapeBehindProgram.use();
                    nearDrawShapeBehindProgram.setUniforms(mainTarget);
                    GL40.glDrawArraysIndirect(GL11.GL_TRIANGLES, SnowFlakes.COMPUTE_BEHIND_SHAPE_DRAW_OFFSET);
                } else {
                    GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, nearSplatsBuffer);
                    nearDrawSplatForegroundProgram.use();
                    nearDrawSplatForegroundProgram.setUniforms(mainTarget);
                    GL40.glDrawArraysIndirect(GL11.GL_TRIANGLES, SnowFlakes.COMPUTE_SPLAT_DRAW_OFFSET);

                    GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, nearDotsBuffer);
                    nearDrawDotForegroundProgram.use();
                    nearDrawDotForegroundProgram.setUniforms(mainTarget);
                    GL40.glDrawArraysIndirect(GL11.GL_TRIANGLES, SnowFlakes.COMPUTE_DOT_DRAW_OFFSET);

                    GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, nearShapesBuffer);
                    nearDrawShapeForegroundProgram.use();
                    nearDrawShapeForegroundProgram.setUniforms(mainTarget);
                    GL40.glDrawArraysIndirect(GL11.GL_TRIANGLES, SnowFlakes.COMPUTE_SHAPE_DRAW_OFFSET);
                }
            } catch (RuntimeException exception) {
                nearComputeFailed = true;
                nearLastUsedCompute = false;
                stateFilled = false;
                LOGGER.warn("The OpenGL 4.3 near-field snowfall indirect draw failed; falling back to "
                        + "OpenGL 4.0/4.1.", exception);
            }
            return;
        }
        bindTexture(DRAW_FLAKE_POS_UNIT, flakeDrawPosTexture);
        bindTexture(DRAW_FLAKE_COLOR_UNIT, flakeDrawColorTexture);
        bindTexture(DRAW_FLAKE_STREAK_UNIT, flakeDrawStreakTexture);
        bindTexture(SPLAT_UNIT, splatTextures[currentState]);
        bindTexture(DRAW_SPLAT_COLOR_UNIT, splatDrawColorTexture);
        drawProgram.use();
        drawProgram.setUniforms(mainTarget, camera, flakeSize, blowingGrainStart, blowingGrainSize, pixelsPerBlock);
        drawProgram.setClipAgainstTranslucent(behindPass);
        GL30.glBindVertexArray(visibleVertexArray);
        GL40.glDrawTransformFeedback(GL11.GL_POINTS, visibleTransformFeedback);
    }

    private static int getInteger(int parameter) {
        GL11.glGetIntegerv(parameter, intQueryBuffer);
        return intQueryBuffer.get(0);
    }

    private static int getIndexedInteger(int parameter, int index) {
        GL30.glGetIntegeri_v(parameter, index, intQueryBuffer);
        return intQueryBuffer.get(0);
    }

    private static long getIndexedLong(int parameter, int index) {
        GL32.glGetInteger64i_v(parameter, index, longQueryBuffer);
        return longQueryBuffer.get(0);
    }

    private static boolean getBoolean(int parameter) {
        GL11.glGetBooleanv(parameter, booleanQueryBuffer);
        return booleanQueryBuffer.get(0) != 0;
    }

    private static void bindTexture(int unit, int texture) {
        RenderSystem.activeTexture(GL13.GL_TEXTURE0 + unit);
        RenderSystem.bindTexture(texture);
    }

    /**
     * The 2D array texture bound on a unit, read straight through GL since GlStateManager tracks only the 2D textures
     * of its first units. The active unit is set back after it.
     */
    private static int arrayTextureOn(int unit) {
        int previousActive = getInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        int texture = getInteger(GL30.GL_TEXTURE_BINDING_2D_ARRAY);
        GL13.glActiveTexture(previousActive);
        return texture;
    }

    /**
     * Binds a 2D array texture on a unit straight through GL, setting the active unit back after it.
     */
    private static void bindArrayTexture(int unit, int texture) {
        int previousActive = getInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, texture);
        GL13.glActiveTexture(previousActive);
    }

    /**
     * Binds the lamp froxels of this frame on a unit for the program in use and tells the program whether the frame
     * built them, with the brightest lamp color that bounds the light they add.
     */
    private static void bindLampFroxels(int unit, int hasLampFroxelsUniform, int lampLiftMaxUniform,
            int lampFroxelBoundsUniform, int lampFroxelActiveSlicesUniform) {
        int froxels = LampFogPass.activeFroxelTexture();
        bindArrayTexture(unit, froxels);
        GL20.glUniform1i(hasLampFroxelsUniform, froxels != 0 ? 1 : 0);
        GL20.glUniform3f(lampLiftMaxUniform, LampFogPass.shownMaxLift(0), LampFogPass.shownMaxLift(1),
                LampFogPass.shownMaxLift(2));
        if (froxels != 0) {
            GL20.glUniform4i(lampFroxelBoundsUniform, LampFogPass.litFroxelMinX(), LampFogPass.litFroxelMinY(),
                    LampFogPass.litFroxelMaxX(), LampFogPass.litFroxelMaxY());
            GL20.glUniform1i(lampFroxelActiveSlicesUniform, LampFogPass.activeFroxelSlices());
        } else {
            GL20.glUniform4i(lampFroxelBoundsUniform, 0, 0, -1, -1);
            GL20.glUniform1i(lampFroxelActiveSlicesUniform, 0);
        }
    }

    /**
     * Binds vanilla's lightmap for the lamp light, filtered linearly as LightTexture.turnOnLightLayer filters it for
     * terrain, since each upload of the lightmap sets it back to nearest. Without lamp light no texture is bound.
     */
    private static void bindLightmap(int unit, boolean lampLight) {
        if (!lampLight) {
            bindTexture(unit, 0);
            return;
        }
        LightTextureAccessor_WeatherFog accessor =
                (LightTextureAccessor_WeatherFog) Minecraft.getInstance().gameRenderer.lightTexture();
        bindTexture(unit, accessor.frostedheart$getLightTexture().getId());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    /**
     * Makes the shared empty vertex array needed by both the OpenGL 4.3+ compute indirect draw path and the OpenGL
     * 4.0/4.1 compaction fallback. Backend-specific VRAM buffers and textures are allocated lazily on first use.
     * @return whether snowfall rendering can run on this context
     */
    private static boolean prepareState() {
        if (emptyVertexArray != 0) {
            return true;
        }
        int createdEmptyVao = 0;
        try {
            if (!isFarComputeSupported()) {
                GLCapabilities capabilities = GL.getCapabilities();
                if (!capabilities.OpenGL40 && !capabilities.GL_ARB_transform_feedback2) {
                    throw new IllegalStateException("Transform feedback objects (OpenGL 4.0) are not supported");
                }
            }
            createdEmptyVao = GL30.glGenVertexArrays();
        } catch (RuntimeException exception) {
            if (createdEmptyVao != 0) {
                GL30.glDeleteVertexArrays(createdEmptyVao);
            }
            failed = true;
            LOGGER.error("The snowflake state cannot be made, so vanilla's snow draws instead.", exception);
            return false;
        }
        emptyVertexArray = createdEmptyVao;
        stateFilled = false;
        return true;
    }

    /**
     * Lazily allocates the six SSBOs used by the OpenGL 4.3+ near-field compute fast path so Windows/Linux never
     * allocate the 20 MB fallback 2D textures and transform-feedback objects unless the fallback path runs.
     */
    private static void ensureNearComputeResources() {
        if (nearControlBuffer != 0) {
            return;
        }
        int createdControl = 0;
        int createdStateSoa = 0;
        int createdDots = 0;
        int createdShapes = 0;
        int createdSplats = 0;
        int createdBehindIndices = 0;
        int previousSsbo = getInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING);
        try {
            createdControl = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdControl);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFlakes.COMPUTE_CONTROL_INTS * Integer.BYTES, GL15.GL_DYNAMIC_COPY);

            createdStateSoa = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdStateSoa);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFlakes.COMPUTE_STATE_VEC4S * SnowFlakes.COMPUTE_STATE_VEC4_BYTES, GL15.GL_DYNAMIC_COPY);

            createdDots = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdDots);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFlakes.COMPUTE_DOT_CAPACITY * SnowFlakes.COMPUTE_DOT_RECORD_BYTES, GL15.GL_DYNAMIC_COPY);

            createdShapes = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdShapes);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFlakes.COMPUTE_SHAPE_CAPACITY * SnowFlakes.COMPUTE_SHAPE_RECORD_BYTES,
                    GL15.GL_DYNAMIC_COPY);

            createdSplats = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdSplats);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFlakes.COMPUTE_SPLAT_CAPACITY * SnowFlakes.COMPUTE_SPLAT_RECORD_BYTES,
                    GL15.GL_DYNAMIC_COPY);

            createdBehindIndices = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdBehindIndices);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFlakes.COMPUTE_BEHIND_INDEX_ENTRIES * Integer.BYTES, GL15.GL_DYNAMIC_COPY);
        } catch (RuntimeException exception) {
            if (createdControl != 0) {
                GL15.glDeleteBuffers(createdControl);
            }
            if (createdStateSoa != 0) {
                GL15.glDeleteBuffers(createdStateSoa);
            }
            if (createdDots != 0) {
                GL15.glDeleteBuffers(createdDots);
            }
            if (createdShapes != 0) {
                GL15.glDeleteBuffers(createdShapes);
            }
            if (createdSplats != 0) {
                GL15.glDeleteBuffers(createdSplats);
            }
            if (createdBehindIndices != 0) {
                GL15.glDeleteBuffers(createdBehindIndices);
            }
            throw exception;
        } finally {
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, previousSsbo);
        }
        nearControlBuffer = createdControl;
        nearStateSoaBuffer = createdStateSoa;
        nearDotsBuffer = createdDots;
        nearShapesBuffer = createdShapes;
        nearSplatsBuffer = createdSplats;
        nearBehindIndicesBuffer = createdBehindIndices;
    }

    /**
     * Lazily allocates the OpenGL 4.0/4.1 macOS fallback near-field resources (ping-pong state, splat and velocity
     * textures, four shared draw textures, framebuffers and transform-feedback compaction objects) only when the
     * fallback path actually runs.
     */
    private static void ensureNearFallbackResources() {
        if (stateTextures[0] != 0) {
            return;
        }
        // 0..1 state (RGBA32F), 2..3 splat (RGBA32F), 4..5 velocity (RGBA16F),
        // 6 flakeDrawColor (RGBA16F), 7 flakeDrawPos (RGBA32F), 8 flakeDrawStreak (RGBA16F), 9 splatDrawColor (RGBA16F):
        int[] textures = new int[10];
        int[] createdMotionFramebuffers = new int[2];
        int createdLookFramebuffer = 0;
        int createdVisibleVao = 0;
        int createdVisibleBuffer = 0;
        int createdTransformFeedback = 0;
        int previousTexture = getInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousDrawFramebuffer = getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousReadFramebuffer = getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousVertexArray = getInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousArrayBuffer = getInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int previousTransformFeedback = getInteger(GL40.GL_TRANSFORM_FEEDBACK_BINDING);
        int previousTransformFeedbackBuffer = getInteger(GL30.GL_TRANSFORM_FEEDBACK_BUFFER_BINDING);
        try {
            GLCapabilities capabilities = GL.getCapabilities();
            if (!capabilities.OpenGL40 && !capabilities.GL_ARB_transform_feedback2) {
                throw new IllegalStateException("Transform feedback objects (OpenGL 4.0) are not supported");
            }
            for (int texture = 0; texture < textures.length; texture++) {
                boolean fullPrecision = texture < 4 || texture == 7;
                textures[texture] = GL11.glGenTextures();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[texture]);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, fullPrecision ? GL30.GL_RGBA32F : GL30.GL_RGBA16F,
                        SnowFlakes.STATE_WIDTH, SnowFlakes.STATE_HEIGHT, 0, GL11.GL_RGBA,
                        fullPrecision ? GL11.GL_FLOAT : GL30.GL_HALF_FLOAT, (FloatBuffer) null);
            }
            for (int state = 0; state < 2; state++) {
                createdMotionFramebuffers[state] = GL30.glGenFramebuffers();
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, createdMotionFramebuffers[state]);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                        textures[state], 0);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT1, GL11.GL_TEXTURE_2D,
                        textures[2 + state], 0);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT2, GL11.GL_TEXTURE_2D,
                        textures[4 + state], 0);
                int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
                if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                    throw new IllegalStateException("The snowflake motion framebuffer is incomplete with status "
                            + status);
                }
            }
            createdLookFramebuffer = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, createdLookFramebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                    textures[6], 0);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT1, GL11.GL_TEXTURE_2D,
                    textures[7], 0);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT2, GL11.GL_TEXTURE_2D,
                    textures[8], 0);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT3, GL11.GL_TEXTURE_2D,
                    textures[9], 0);
            int lookStatus = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (lookStatus != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("The snowflake look framebuffer is incomplete with status "
                        + lookStatus);
            }

            createdVisibleBuffer = GL15.glGenBuffers();
            GL15.glBindBuffer(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, createdVisibleBuffer);
            GL15.glBufferData(GL30.GL_TRANSFORM_FEEDBACK_BUFFER,
                    (long) 2 * SnowFlakes.CAPACITY * Integer.BYTES, GL15.GL_DYNAMIC_COPY);
            createdTransformFeedback = GL40.glGenTransformFeedbacks();
            GL40.glBindTransformFeedback(GL40.GL_TRANSFORM_FEEDBACK, createdTransformFeedback);
            GL30.glBindBufferBase(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, createdVisibleBuffer);
            createdVisibleVao = GL30.glGenVertexArrays();
            GL30.glBindVertexArray(createdVisibleVao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, createdVisibleBuffer);
            GL20.glEnableVertexAttribArray(0);
            GL30.glVertexAttribIPointer(0, 1, GL11.GL_UNSIGNED_INT, Integer.BYTES, 0L);
        } catch (RuntimeException exception) {
            for (int texture = 0; texture < textures.length; texture++) {
                if (textures[texture] != 0) {
                    GL11.glDeleteTextures(textures[texture]);
                }
            }
            for (int state = 0; state < 2; state++) {
                if (createdMotionFramebuffers[state] != 0) {
                    GL30.glDeleteFramebuffers(createdMotionFramebuffers[state]);
                }
            }
            if (createdLookFramebuffer != 0) {
                GL30.glDeleteFramebuffers(createdLookFramebuffer);
            }
            if (createdTransformFeedback != 0) {
                GL40.glDeleteTransformFeedbacks(createdTransformFeedback);
            }
            if (createdVisibleBuffer != 0) {
                GL15.glDeleteBuffers(createdVisibleBuffer);
            }
            if (createdVisibleVao != 0) {
                GL30.glDeleteVertexArrays(createdVisibleVao);
            }
            throw exception;
        } finally {
            GL30.glBindVertexArray(previousVertexArray);
            BufferUploader.invalidate();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousArrayBuffer);
            GL40.glBindTransformFeedback(GL40.GL_TRANSFORM_FEEDBACK, previousTransformFeedback);
            GL15.glBindBuffer(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, previousTransformFeedbackBuffer);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDrawFramebuffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFramebuffer);
        }
        stateTextures[0] = textures[0];
        stateTextures[1] = textures[1];
        splatTextures[0] = textures[2];
        splatTextures[1] = textures[3];
        velocityTextures[0] = textures[4];
        velocityTextures[1] = textures[5];
        flakeDrawColorTexture = textures[6];
        flakeDrawPosTexture = textures[7];
        flakeDrawStreakTexture = textures[8];
        splatDrawColorTexture = textures[9];
        motionFramebuffers[0] = createdMotionFramebuffers[0];
        motionFramebuffers[1] = createdMotionFramebuffers[1];
        lookFramebuffer = createdLookFramebuffer;
        visibleVertexArray = createdVisibleVao;
        visibleBuffer = createdVisibleBuffer;
        visibleTransformFeedback = createdTransformFeedback;
        currentState = 0;
    }

    /**
     * Lazily allocates the six SSBOs used by the OpenGL 4.3+ far-field compute fast path so Windows/Linux never
     * allocate the 32 MB fallback 2D MRT atlas unless the fallback path is activated.
     */
    private static void ensureFarComputeResources() {
        if (farControlBuffer != 0) {
            return;
        }
        int createdControl = 0;
        int createdCells = 0;
        int createdDots = 0;
        int createdShapes = 0;
        int createdBehindDots = 0;
        int createdBehindShapes = 0;
        int previousSsbo = getInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING);
        try {
            createdControl = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdControl);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFarField.COMPUTE_CONTROL_INTS * Integer.BYTES, GL15.GL_DYNAMIC_COPY);

            createdCells = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdCells);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFarField.CELL_TF_CAPACITY * Integer.BYTES, GL15.GL_DYNAMIC_COPY);

            createdDots = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdDots);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFarField.VISIBLE_TF_CAPACITY * SnowFarField.COMPUTE_FLAKE_RECORD_BYTES,
                    GL15.GL_DYNAMIC_COPY);

            createdShapes = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdShapes);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFarField.COMPUTE_SHAPE_CAPACITY * SnowFarField.COMPUTE_FLAKE_RECORD_BYTES,
                    GL15.GL_DYNAMIC_COPY);

            createdBehindDots = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdBehindDots);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFarField.VISIBLE_TF_CAPACITY * Integer.BYTES, GL15.GL_DYNAMIC_COPY);

            createdBehindShapes = GL15.glGenBuffers();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, createdBehindShapes);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                    (long) SnowFarField.COMPUTE_SHAPE_CAPACITY * Integer.BYTES, GL15.GL_DYNAMIC_COPY);
        } catch (RuntimeException exception) {
            if (createdControl != 0) {
                GL15.glDeleteBuffers(createdControl);
            }
            if (createdCells != 0) {
                GL15.glDeleteBuffers(createdCells);
            }
            if (createdDots != 0) {
                GL15.glDeleteBuffers(createdDots);
            }
            if (createdShapes != 0) {
                GL15.glDeleteBuffers(createdShapes);
            }
            if (createdBehindDots != 0) {
                GL15.glDeleteBuffers(createdBehindDots);
            }
            if (createdBehindShapes != 0) {
                GL15.glDeleteBuffers(createdBehindShapes);
            }
            throw exception;
        } finally {
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, previousSsbo);
        }
        farControlBuffer = createdControl;
        farComputeCellBuffer = createdCells;
        farDotsBuffer = createdDots;
        farShapesBuffer = createdShapes;
        farBehindDotIndicesBuffer = createdBehindDots;
        farBehindShapeIndicesBuffer = createdBehindShapes;
    }

    /**
     * Lazily allocates the OpenGL 4.0/4.1 macOS fallback far-field resources (1024x2048 three-MRT batch-tile atlas
     * and Pass 1/Pass 2B transform-feedback objects) only when the fallback path runs.
     */
    private static void ensureFarFallbackResources() {
        if (farGenerateFramebuffer != 0) {
            return;
        }
        int[] farDrawTextures = new int[FAR_GENERATE_OUTPUT_COUNT];
        int createdFarGenerateFramebuffer = 0;
        int createdFarCellVao = 0;
        int createdFarCellBuffer = 0;
        int createdFarCellTransformFeedback = 0;
        int createdFarVisibleVao = 0;
        int createdFarVisibleBuffer = 0;
        int createdFarVisibleTransformFeedback = 0;
        int previousTexture = getInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousDrawFramebuffer = getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousReadFramebuffer = getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousVertexArray = getInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousArrayBuffer = getInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int previousTransformFeedback = getInteger(GL40.GL_TRANSFORM_FEEDBACK_BINDING);
        int previousTransformFeedbackBuffer = getInteger(GL30.GL_TRANSFORM_FEEDBACK_BUFFER_BINDING);
        try {
            for (int attachment = 0; attachment < FAR_GENERATE_OUTPUT_COUNT; attachment++) {
                boolean fullPrecision = attachment == 0;
                farDrawTextures[attachment] = GL11.glGenTextures();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, farDrawTextures[attachment]);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, fullPrecision ? GL30.GL_RGBA32F : GL30.GL_RGBA16F,
                        SnowFarField.STRIP_ATLAS_WIDTH, SnowFarField.STRIP_ATLAS_HEIGHT, 0, GL11.GL_RGBA,
                        fullPrecision ? GL11.GL_FLOAT : GL30.GL_HALF_FLOAT, (FloatBuffer) null);
            }
            createdFarGenerateFramebuffer = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, createdFarGenerateFramebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                    farDrawTextures[0], 0);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT1, GL11.GL_TEXTURE_2D,
                    farDrawTextures[1], 0);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT2, GL11.GL_TEXTURE_2D,
                    farDrawTextures[2], 0);
            int farGenStatus = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (farGenStatus != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("The far-field snowflake generate framebuffer is incomplete with status "
                        + farGenStatus);
            }

            createdFarCellBuffer = GL15.glGenBuffers();
            GL15.glBindBuffer(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, createdFarCellBuffer);
            GL15.glBufferData(GL30.GL_TRANSFORM_FEEDBACK_BUFFER,
                    (long) SnowFarField.CELL_TF_CAPACITY * Integer.BYTES, GL15.GL_DYNAMIC_COPY);
            createdFarCellTransformFeedback = GL40.glGenTransformFeedbacks();
            GL40.glBindTransformFeedback(GL40.GL_TRANSFORM_FEEDBACK, createdFarCellTransformFeedback);
            GL30.glBindBufferBase(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, createdFarCellBuffer);
            createdFarCellVao = GL30.glGenVertexArrays();
            GL30.glBindVertexArray(createdFarCellVao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, createdFarCellBuffer);
            GL20.glEnableVertexAttribArray(0);
            GL30.glVertexAttribIPointer(0, 1, GL11.GL_UNSIGNED_INT, Integer.BYTES, 0L);

            createdFarVisibleBuffer = GL15.glGenBuffers();
            GL15.glBindBuffer(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, createdFarVisibleBuffer);
            GL15.glBufferData(GL30.GL_TRANSFORM_FEEDBACK_BUFFER,
                    (long) SnowFarField.VISIBLE_TF_CAPACITY * Integer.BYTES, GL15.GL_DYNAMIC_COPY);
            createdFarVisibleTransformFeedback = GL40.glGenTransformFeedbacks();
            GL40.glBindTransformFeedback(GL40.GL_TRANSFORM_FEEDBACK, createdFarVisibleTransformFeedback);
            GL30.glBindBufferBase(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, createdFarVisibleBuffer);
            createdFarVisibleVao = GL30.glGenVertexArrays();
            GL30.glBindVertexArray(createdFarVisibleVao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, createdFarVisibleBuffer);
            GL20.glEnableVertexAttribArray(0);
            GL30.glVertexAttribIPointer(0, 1, GL11.GL_UNSIGNED_INT, Integer.BYTES, 0L);
        } catch (RuntimeException exception) {
            for (int attachment = 0; attachment < farDrawTextures.length; attachment++) {
                if (farDrawTextures[attachment] != 0) {
                    GL11.glDeleteTextures(farDrawTextures[attachment]);
                }
            }
            if (createdFarGenerateFramebuffer != 0) {
                GL30.glDeleteFramebuffers(createdFarGenerateFramebuffer);
            }
            if (createdFarCellTransformFeedback != 0) {
                GL40.glDeleteTransformFeedbacks(createdFarCellTransformFeedback);
            }
            if (createdFarCellBuffer != 0) {
                GL15.glDeleteBuffers(createdFarCellBuffer);
            }
            if (createdFarCellVao != 0) {
                GL30.glDeleteVertexArrays(createdFarCellVao);
            }
            if (createdFarVisibleTransformFeedback != 0) {
                GL40.glDeleteTransformFeedbacks(createdFarVisibleTransformFeedback);
            }
            if (createdFarVisibleBuffer != 0) {
                GL15.glDeleteBuffers(createdFarVisibleBuffer);
            }
            if (createdFarVisibleVao != 0) {
                GL30.glDeleteVertexArrays(createdFarVisibleVao);
            }
            throw exception;
        } finally {
            GL30.glBindVertexArray(previousVertexArray);
            BufferUploader.invalidate();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousArrayBuffer);
            GL40.glBindTransformFeedback(GL40.GL_TRANSFORM_FEEDBACK, previousTransformFeedback);
            GL15.glBindBuffer(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, previousTransformFeedbackBuffer);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDrawFramebuffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFramebuffer);
        }
        farDrawGeom0Texture = farDrawTextures[0];
        farDrawGeom1Texture = farDrawTextures[1];
        farDrawColorWeightTexture = farDrawTextures[2];
        farGenerateFramebuffer = createdFarGenerateFramebuffer;
        farCellVertexArray = createdFarCellVao;
        farCellBuffer = createdFarCellBuffer;
        farCellTransformFeedback = createdFarCellTransformFeedback;
        farVisibleVertexArray = createdFarVisibleVao;
        farVisibleBuffer = createdFarVisibleBuffer;
        farVisibleTransformFeedback = createdFarVisibleTransformFeedback;
    }

    public static void clearFailure() {
        failed = false;
        depthTilesFailed = false;
        farComputeFailed = false;
        nearComputeFailed = false;
        stateFilled = false;
        opaqueDepthTilesFrameNumber = -1L;
        SnowLeeMap.clearFailure();
    }

    /**
     * Applies a named snowfall quality preset to the client config, saves it, and resets all snowfall draw timers.
     */
    public static void applyQualityPreset(SnowQuality.Preset preset) {
        SkySetting.SNOW_MAX_FLAKES.set(preset.maxFlakes());
        SkySetting.SNOW_NEAR_RADIUS.set(preset.nearRadius());
        SkySetting.SNOW_FAR_SHELLS.set(preset.farShells());
        SkySetting.SNOW_FAR_BUDGET_SCALE.set(preset.farBudgetScale());
        SkySetting.SNOW_MAX_FLAKES.save();
        resetTimers();
    }

    /**
     * Name of the snowfall quality preset matching the current config values, or "custom".
     */
    public static String describeQualityPreset() {
        int maxFlakes = SnowQuality.clampMaxFlakes(SkySetting.SNOW_MAX_FLAKES.get());
        double nearRadius = SnowQuality.clampNearRadius(SkySetting.SNOW_NEAR_RADIUS.get());
        int farShells = SnowQuality.clampFarShells(SkySetting.SNOW_FAR_SHELLS.get());
        double farBudgetScale = SnowQuality.clampFarBudgetScale(SkySetting.SNOW_FAR_BUDGET_SCALE.get());
        return SnowQuality.describePreset(maxFlakes, nearRadius, farShells, farBudgetScale);
    }

    /**
     * Resets all snowfall CPU and GPU draw timers so rolling averages start clean after a setting or backend change.
     */
    public static void resetTimers() {
        updateTimer.reset();
        motionTimer.reset();
        lookTimer.reset();
        depthTilesTimer.reset();
        farUpdateTimer.reset();
        drawTimer.reset();
        farDrawTimer.reset();
        behindDrawTimer.reset();
        farBehindDrawTimer.reset();
    }

    /**
     * Resets snowfall timers whenever quality settings, active features, or the compute backend change so rolling
     * averages never mix old and new settings. Allocates nothing.
     */
    private static void resetTimersIfSettingsChanged(int maxFlakes, double nearRadius, double splatSeconds,
            boolean nearCompute, boolean farCompute) {
        boolean farField = SkySetting.SNOW_FAR_FIELD.isOn();
        int farShells = SnowQuality.clampFarShells(SkySetting.SNOW_FAR_SHELLS.get());
        double farBudgetScale = SnowQuality.clampFarBudgetScale(SkySetting.SNOW_FAR_BUDGET_SCALE.get());
        boolean collision = SkySetting.SNOW_COLLISION.isOn();
        boolean lee = SkySetting.SNOW_LEE.isOn();
        boolean blowingGrains = SkySetting.WEATHER_BLOWING_GRAINS.isOn();
        if (timerSettingsKnown && (maxFlakes != timerMaxFlakes || nearRadius != timerNearRadius
                || farField != timerFarField || farShells != timerFarShells || farBudgetScale != timerFarBudgetScale
                || collision != timerCollision || splatSeconds != timerSplatSeconds || lee != timerLee
                || blowingGrains != timerBlowingGrains || nearCompute != timerNearCompute
                || farCompute != timerFarCompute)) {
            resetTimers();
        }
        timerSettingsKnown = true;
        timerMaxFlakes = maxFlakes;
        timerNearRadius = nearRadius;
        timerFarField = farField;
        timerFarShells = farShells;
        timerFarBudgetScale = farBudgetScale;
        timerCollision = collision;
        timerSplatSeconds = splatSeconds;
        timerLee = lee;
        timerBlowingGrains = blowingGrains;
        timerNearCompute = nearCompute;
        timerFarCompute = farCompute;
    }

    private static boolean ranOnLastFrame(long passFrame) {
        return lastRenderFrame >= 0L && passFrame == lastRenderFrame;
    }

    /**
     * Whether any snowfall pass ran on the last rendered frame.
     */
    public static boolean wasDrawnLastFrame() {
        return ranOnLastFrame(lastUpdateFrame) || ranOnLastFrame(lastBehindFrame) || ranOnLastFrame(lastDrawFrame);
    }

    /**
     * Compact state tag for /calculatedSky timings: empty when snow ran on the last frame, "off" when disabled or
     * errored, or "idle" when weather produced zero flakes.
     */
    public static String timingStateTag(@Nullable ClientLevel level) {
        if (failed || !SkySetting.SNOW_ENABLED.isOn() || !FHConfig.CLIENT.calculatedSky.get() || level == null) {
            return "off";
        }
        if (!wasDrawnLastFrame()) {
            return "idle";
        }
        return "";
    }

    /**
     * Mean GPU time of the snow update pass (near motion/look + depth tiles + far update) in milliseconds, or 0 when
     * snow did not update on the last frame.
     */
    public static double timingUpdateGpuMillis() {
        return ranOnLastFrame(lastUpdateFrame) ? updateTimer.meanGpuMillis() : 0.0;
    }

    /**
     * Mean GPU time of the behind-translucent snow draw pass in milliseconds, or 0 when that pass was skipped on the
     * last frame so stale averages never inflate the total.
     */
    public static double timingBehindGpuMillis() {
        return ranOnLastFrame(lastBehindFrame) ? behindDrawTimer.meanGpuMillis() : 0.0;
    }

    /**
     * Mean GPU time of the foreground snow draw pass in milliseconds, or 0 when snow did not draw on the last frame.
     */
    public static double timingDrawGpuMillis() {
        return ranOnLastFrame(lastDrawFrame) ? drawTimer.meanGpuMillis() : 0.0;
    }

    /**
     * Mean total GPU time of all active snow passes on the last rendered frame, in milliseconds.
     */
    public static double timingTotalGpuMillis() {
        return timingUpdateGpuMillis() + timingBehindGpuMillis() + timingDrawGpuMillis();
    }

    /**
     * Mean total CPU time of all active snow passes on the last rendered frame, in milliseconds.
     */
    public static double timingTotalCpuMillis() {
        double updateCpu = ranOnLastFrame(lastUpdateFrame) ? updateTimer.meanCpuMillis() : 0.0;
        double behindCpu = ranOnLastFrame(lastBehindFrame) ? behindDrawTimer.meanCpuMillis() : 0.0;
        double drawCpu = ranOnLastFrame(lastDrawFrame) ? drawTimer.meanCpuMillis() : 0.0;
        return updateCpu + behindCpu + drawCpu;
    }

    /**
     * A line about the flakes drawn in the last frame, the time their passes take, and what the frame allocated, for the
     * client command.
     */
    public static String describe() {
        if (failed) {
            return "Snowfall stopped after an error, see the log";
        }
        if (!SkySetting.SNOW_ENABLED.isOn()) {
            return "Snowfall off, vanilla's snow draws";
        }
        String allocated = LightPillarSources.countsAllocations()
                ? String.format(Locale.ROOT, "%d bytes allocated in the last frame", lastFrameAllocatedBytes)
                : "allocations not counted by this JVM";
        int activeCapacity = SnowQuality.clampMaxFlakes(SkySetting.SNOW_MAX_FLAKES.get());
        String nearBackend = nearLastUsedCompute ? "compute" : "fallback";
        String farBackend = farLastUsedCompute ? "compute" : "fallback";
        String farSummary = !SkySetting.SNOW_FAR_FIELD.isOn() ? "far off"
                : String.format(Locale.ROOT, "far %d shells to %.0f blocks [%s] (update %s; behind %s; draw %s)",
                        lastFarActiveShells, lastFarMaxRange, farBackend, farUpdateTimer.describe(),
                        farBehindDrawTimer.describe(), farDrawTimer.describe());
        return String.format(Locale.ROOT, "Snowfall [%s] (quality %s): %d falling + %d blowing flakes drawn in the "
                        + "last frame (%.0f falling + %.0f blowing asked of %d at most%s, box %.0f blocks, tier %d); "
                        + "update %s (motion %s; look %s; depth %s); behind %s; draw %s; %s; %s; %s; %s; %s; %s",
                nearBackend, describeQualityPreset(), lastInstances, lastBlowingInstances, lastAskedCount,
                lastBlowingAskedCount, activeCapacity,
                (lastAskedCount + lastBlowingAskedCount) > activeCapacity ? " (capped)" : "", lastBoxSide,
                activeBoxTier, updateTimer.describe(), motionTimer.describe(), lookTimer.describe(),
                depthTilesTimer.describe(), behindDrawTimer.describe(), drawTimer.describe(), farSummary, allocated,
                FlakeShapeTexture.describe(), SnowTurbulenceTexture.describe(), describeCollision(),
                SnowLeeMap.describe());
    }

    /**
     * Whether the last update collided, and the state of the shape volume.
     */
    private static String describeCollision() {
        if (!SkySetting.SNOW_COLLISION.isOn()) {
            return "collision off";
        }
        SnowShapeVolume volume = ClientSnowField.shapeVolume();
        if (volume == null || !volume.hasPosition()) {
            return "collision waits for the shape volume";
        }
        return String.format(Locale.ROOT, "collision %s with %d shapes, %d cells read in all, %d fills, %d box "
                        + "overflows, %s, %d bricks uploaded since the last report",
                lastCollided ? "on" : "not run yet", volume.shapes().shapeCount(), volume.cellsRead(),
                volume.fillCount(), volume.boxOverflowCount(),
                volume.isIdle() ? "every cell read" : volume.queuedBoxCount() + " boxes waiting",
                SnowShapeTextures.takeBrickUploads());
    }

    /**
     * Resolves GLSL 1.50 linker-assigned fragment output locations into their target color attachments.
     */
    private static int[] resolveOutputAttachments(int programId, String passName, String[] outputNames,
            int[] outputAttachments) {
        int count = outputNames.length;
        int[] resolved = new int[count];
        int seenMask = 0;
        for (int index = 0; index < count; index++) {
            int location = GL30.glGetFragDataLocation(programId, outputNames[index]);
            if (location < 0 || location >= count) {
                throw new IllegalStateException("The snowflake " + passName + " writes " + outputNames[index]
                        + " to location " + location + " instead of 0.." + (count - 1));
            }
            int bit = 1 << location;
            if ((seenMask & bit) != 0) {
                throw new IllegalStateException("The snowflake " + passName + " writes two outputs to location "
                        + location);
            }
            seenMask |= bit;
            resolved[location] = outputAttachments[index];
        }
        return resolved;
    }

    /**
     * The program of the motion pass, IMAGE_V and snow_flake_update.fsh, writing state, splat and velocity targets.
     */
    private static final class MotionProgram {
        private static final String[] OUTPUT_NAMES = {"nextState", "nextSplat", "nextVelocity"};
        private static final int[] OUTPUT_ATTACHMENTS = {GL30.GL_COLOR_ATTACHMENT0, GL30.GL_COLOR_ATTACHMENT1,
                GL30.GL_COLOR_ATTACHMENT2};

        private final int[] drawAttachments = new int[MOTION_OUTPUT_COUNT];
        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader fragment;
        private int fillStateUniform;
        private int stepSecondsUniform;
        private int windVelocityUniform;
        private int baseFallSpeedUniform;
        private int inertiaScaleUniform;
        private int turbulenceStrengthUniform;
        private int turbulenceScaleUniform;
        private int turbEyeUv1Uniform;
        private int turbEyeUv2Uniform;
        private int boxSideUniform;
        private int flutterRadiusUniform;
        private int previousCameraInBoxUniform;
        private int cameraInBoxUniform;
        private int cameraStepUniform;
        private int cameraFromSplatOriginUniform;
        private int collidesUniform;
        private int cameraBlockUniform;
        private int cameraFractionUniform;
        private int volumeCornerUniform;
        private int leafPorosityUniform;
        private int splatSecondsUniform;
        private int frameCounterUniform;
        private int crystalWeightsUniform;
        private int blowingGrainStartUniform;
        private int blowingHeightScaleUniform;
        private int hasNoLeavesHeightsUniform;
        private int hasLeeMapUniform;
        private int hasCavityMapUniform;
        private int cavityMinUniform;
        private int cavityBrakeLengthUniform;
        private int cavitySwirlUniform;
        private int cavityDowndraftUniform;
        private int cameraFromLeeAnchorUniform;
        private int cameraFromSmoothMinUniform;
        private int leeWindDirectionUniform;
        private int leeFallSpeedUniform;
        private int leeBandUniform;
        private int farHeightsMinUniform;
        private int hasSnowFieldUniform;
        private int fieldMaskUniform;
        private int shownMinUniform;
        private int shownMaxUniform;
        private int highestSurfaceUniform;
        private int fogEyeUniform;
        private int fogEyeFractionUniform;
        private int hasShareVolumeUniform;

        private void use() {
            Shader newFragment = FHShaders.getSnowFlakeUpdate();
            if (program == null || fragment != newFragment) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                int[] createdAttachments;
                try {
                    created.attach(FHShaders.IMAGE_V).attach(newFragment);
                    created.linkProgram();
                    createdAttachments = resolveOutputAttachments(created.programId, "motion pass", OUTPUT_NAMES,
                            OUTPUT_ATTACHMENTS);
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                fragment = newFragment;
                System.arraycopy(createdAttachments, 0, drawAttachments, 0, MOTION_OUTPUT_COUNT);
                program.use();
                int programId = program.programId;
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "previousState"), STATE_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "previousVelocity"), VELOCITY_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "turbulenceField"), TURBULENCE_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "previousSplats"), SPLAT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shapeVolume"), SHAPE_VOLUME_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shapeRows"), SHAPE_ROWS_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "leeMap"), LEE_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "noLeavesHeights"), NO_LEAVES_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "smoothHeights"), SMOOTH_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cavityMap"), CAVITY_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "snowField"), SNOW_FIELD_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shareVolume"), MOTION_SHARE_VOLUME_UNIT);
                GL20.glUniform3i(GL20.glGetUniformLocation(programId, "shareLayout"), FogShareVolume.SIDE,
                        FogShareVolume.ORIGIN, FogShareVolume.TILES_ACROSS);
                crystalWeightsBuffer.clear();
                for (int category = 0; category < SnowFlakes.CATEGORY_COUNT; category++) {
                    crystalWeightsBuffer.put(category, (float) SnowCrystalMix.typeFallShare(category));
                }
                crystalWeightsBuffer.rewind();
                GL20.glUniform1fv(GL20.glGetUniformLocation(programId, "typeFallShares"), crystalWeightsBuffer);
                crystalWeightsBuffer.clear();
                for (int category = 0; category < SnowFlakes.CATEGORY_COUNT; category++) {
                    crystalWeightsBuffer.put(category, (float) SnowCrystalMix.typeResponseSeconds(category));
                }
                crystalWeightsBuffer.rewind();
                GL20.glUniform1fv(GL20.glGetUniformLocation(programId, "typeResponseSeconds"), crystalWeightsBuffer);
                fillStateUniform = GL20.glGetUniformLocation(programId, "fillState");
                stepSecondsUniform = GL20.glGetUniformLocation(programId, "stepSeconds");
                windVelocityUniform = GL20.glGetUniformLocation(programId, "windVelocity");
                baseFallSpeedUniform = GL20.glGetUniformLocation(programId, "baseFallSpeed");
                inertiaScaleUniform = GL20.glGetUniformLocation(programId, "inertiaScale");
                turbulenceStrengthUniform = GL20.glGetUniformLocation(programId, "turbulenceStrength");
                turbulenceScaleUniform = GL20.glGetUniformLocation(programId, "turbulenceScale");
                turbEyeUv1Uniform = GL20.glGetUniformLocation(programId, "turbEyeUv1");
                turbEyeUv2Uniform = GL20.glGetUniformLocation(programId, "turbEyeUv2");
                boxSideUniform = GL20.glGetUniformLocation(programId, "boxSide");
                flutterRadiusUniform = GL20.glGetUniformLocation(programId, "flutterRadius");
                previousCameraInBoxUniform = GL20.glGetUniformLocation(programId, "previousCameraInBox");
                cameraInBoxUniform = GL20.glGetUniformLocation(programId, "cameraInBox");
                cameraStepUniform = GL20.glGetUniformLocation(programId, "cameraStep");
                cameraFromSplatOriginUniform = GL20.glGetUniformLocation(programId, "cameraFromSplatOrigin");
                collidesUniform = GL20.glGetUniformLocation(programId, "collides");
                cameraBlockUniform = GL20.glGetUniformLocation(programId, "cameraBlock");
                cameraFractionUniform = GL20.glGetUniformLocation(programId, "cameraFraction");
                volumeCornerUniform = GL20.glGetUniformLocation(programId, "volumeCorner");
                leafPorosityUniform = GL20.glGetUniformLocation(programId, "leafPorosity");
                splatSecondsUniform = GL20.glGetUniformLocation(programId, "splatSeconds");
                frameCounterUniform = GL20.glGetUniformLocation(programId, "frameCounter");
                crystalWeightsUniform = GL20.glGetUniformLocation(programId, "crystalWeights");
                blowingGrainStartUniform = GL20.glGetUniformLocation(programId, "blowingGrainStart");
                blowingHeightScaleUniform = GL20.glGetUniformLocation(programId, "blowingHeightScale");
                hasNoLeavesHeightsUniform = GL20.glGetUniformLocation(programId, "hasNoLeavesHeights");
                hasLeeMapUniform = GL20.glGetUniformLocation(programId, "hasLeeMap");
                hasCavityMapUniform = GL20.glGetUniformLocation(programId, "hasCavityMap");
                cavityMinUniform = GL20.glGetUniformLocation(programId, "cavityMin");
                cavityBrakeLengthUniform = GL20.glGetUniformLocation(programId, "cavityBrakeLength");
                cavitySwirlUniform = GL20.glGetUniformLocation(programId, "cavitySwirl");
                cavityDowndraftUniform = GL20.glGetUniformLocation(programId, "cavityDowndraft");
                cameraFromLeeAnchorUniform = GL20.glGetUniformLocation(programId, "cameraFromLeeAnchor");
                cameraFromSmoothMinUniform = GL20.glGetUniformLocation(programId, "cameraFromSmoothMin");
                leeWindDirectionUniform = GL20.glGetUniformLocation(programId, "leeWindDirection");
                leeFallSpeedUniform = GL20.glGetUniformLocation(programId, "leeFallSpeed");
                leeBandUniform = GL20.glGetUniformLocation(programId, "leeBand");
                farHeightsMinUniform = GL20.glGetUniformLocation(programId, "farHeightsMin");
                hasSnowFieldUniform = GL20.glGetUniformLocation(programId, "hasSnowField");
                fieldMaskUniform = GL20.glGetUniformLocation(programId, "fieldMask");
                shownMinUniform = GL20.glGetUniformLocation(programId, "shownMin");
                shownMaxUniform = GL20.glGetUniformLocation(programId, "shownMax");
                highestSurfaceUniform = GL20.glGetUniformLocation(programId, "highestSurface");
                fogEyeUniform = GL20.glGetUniformLocation(programId, "fogEye");
                fogEyeFractionUniform = GL20.glGetUniformLocation(programId, "fogEyeFraction");
                hasShareVolumeUniform = GL20.glGetUniformLocation(programId, "hasShareVolume");
                return;
            }
            GL20.glUseProgram(program.programId);
        }

        private void setDrawBuffers() {
            motionDrawBuffers.clear();
            for (int location = 0; location < MOTION_OUTPUT_COUNT; location++) {
                motionDrawBuffers.put(location, drawAttachments[location]);
            }
            GL20.glDrawBuffers(motionDrawBuffers);
        }

        private void setUniforms(WeatherLaw law, boolean fill, double stepSeconds, double windDirection,
                double flakeWindSpeed, double baseFallSpeed, double inertiaScale, double turbulenceStrength,
                double turbulenceScale, float[] eyeUv1, float[] eyeUv2, int blowingGrainStart,
                double blowingHeightScale, boolean hasNoLeavesHeights, boolean hasShareVolume, double boxSide,
                Vec3 camera, int blockX, int blockY, int blockZ, @Nullable SnowShapeVolume volume,
                @Nullable SnowField snowField, boolean hasSnowField, float highestSurface,
                @Nullable FarHeights farHeights, boolean leeActive, boolean cavityActive, int frameCounter) {
            GL20.glUniform1i(fillStateUniform, fill ? 1 : 0);
            GL20.glUniform1f(stepSecondsUniform, (float) stepSeconds);
            GL20.glUniform2f(windVelocityUniform, (float) (flakeWindSpeed * Math.cos(windDirection)),
                    (float) (flakeWindSpeed * Math.sin(windDirection)));
            GL20.glUniform1f(baseFallSpeedUniform, (float) baseFallSpeed);
            GL20.glUniform1f(inertiaScaleUniform, (float) inertiaScale);
            GL20.glUniform1f(turbulenceStrengthUniform, (float) turbulenceStrength);
            GL20.glUniform1f(turbulenceScaleUniform, (float) turbulenceScale);
            GL20.glUniform3f(turbEyeUv1Uniform, eyeUv1[0], eyeUv1[1], eyeUv1[2]);
            GL20.glUniform3f(turbEyeUv2Uniform, eyeUv2[0], eyeUv2[1], eyeUv2[2]);
            GL20.glUniform1i(blowingGrainStartUniform, blowingGrainStart);
            GL20.glUniform1f(blowingHeightScaleUniform, (float) blowingHeightScale);
            GL20.glUniform1i(hasNoLeavesHeightsUniform, hasNoLeavesHeights ? 1 : 0);
            GL20.glUniform1f(boxSideUniform, (float) boxSide);
            GL20.glUniform1f(flutterRadiusUniform, (float) SkySetting.SNOW_FLUTTER.get());
            GL20.glUniform3f(previousCameraInBoxUniform, (float) SnowFlakes.wrap(lastUpdateCameraX, boxSide),
                    (float) SnowFlakes.wrap(lastUpdateCameraY, boxSide),
                    (float) SnowFlakes.wrap(lastUpdateCameraZ, boxSide));
            GL20.glUniform3f(cameraInBoxUniform, (float) SnowFlakes.wrap(camera.x, boxSide),
                    (float) SnowFlakes.wrap(camera.y, boxSide), (float) SnowFlakes.wrap(camera.z, boxSide));
            GL20.glUniform3f(cameraStepUniform, (float) (camera.x - lastUpdateCameraX),
                    (float) (camera.y - lastUpdateCameraY), (float) (camera.z - lastUpdateCameraZ));
            GL20.glUniform3f(cameraFromSplatOriginUniform, (float) (camera.x - splatOriginX),
                    (float) (camera.y - splatOriginY), (float) (camera.z - splatOriginZ));
            GL20.glUniform1i(collidesUniform, volume != null ? 1 : 0);
            GL20.glUniform3i(cameraBlockUniform, blockX, blockY, blockZ);
            GL20.glUniform3f(cameraFractionUniform, (float) (camera.x - blockX), (float) (camera.y - blockY),
                    (float) (camera.z - blockZ));
            if (volume != null) {
                GL20.glUniform3i(volumeCornerUniform, volume.originX() - blockX, volume.originY() - blockY,
                        volume.originZ() - blockZ);
            }
            GL20.glUniform1i(hasSnowFieldUniform, hasSnowField ? 1 : 0);
            GL20.glUniform1i(fieldMaskUniform, hasSnowField && snowField != null ? snowField.size() - 1 : 0);
            if (hasSnowField) {
                GL20.glUniform3i(shownMinUniform, SnowFieldTextures.shownMinX(), SnowFieldTextures.shownMinY(),
                        SnowFieldTextures.shownMinZ());
                GL20.glUniform3i(shownMaxUniform, SnowFieldTextures.shownMaxX(), SnowFieldTextures.shownMaxY(),
                        SnowFieldTextures.shownMaxZ());
            }
            GL20.glUniform1f(highestSurfaceUniform, highestSurface);
            GL20.glUniform3f(fogEyeUniform, WeatherFogRenderer.eyeOffset(0), WeatherFogRenderer.eyeOffset(1),
                    WeatherFogRenderer.eyeOffset(2));
            GL20.glUniform3f(fogEyeFractionUniform, (float) WeatherFogRenderer.eyeFractionX(),
                    (float) WeatherFogRenderer.eyeFractionY(), (float) WeatherFogRenderer.eyeFractionZ());
            GL20.glUniform1i(hasShareVolumeUniform, hasShareVolume ? 1 : 0);
            GL20.glUniform1f(leafPorosityUniform, (float) SkySetting.FOG_LEAF_POROSITY.get());
            GL20.glUniform1f(splatSecondsUniform, (float) SkySetting.SNOW_SPLAT_SECONDS.get());
            GL20.glUniform1i(frameCounterUniform, frameCounter);
            crystalWeightsBuffer.clear();
            for (int category = 0; category < SHAPE_CATEGORIES.length; category++) {
                crystalWeightsBuffer.put(category, (float) law.crystalWeight(SHAPE_CATEGORIES[category]));
            }
            crystalWeightsBuffer.rewind();
            GL20.glUniform1fv(crystalWeightsUniform, crystalWeightsBuffer);
            GL20.glUniform1i(hasLeeMapUniform, leeActive ? 1 : 0);
            GL20.glUniform1i(hasCavityMapUniform, cavityActive ? 1 : 0);
            GL20.glUniform1f(cavityBrakeLengthUniform, (float) SkySetting.SNOW_CAVITY_BRAKE_LENGTH.get());
            GL20.glUniform1f(cavitySwirlUniform, (float) SkySetting.SNOW_CAVITY_SWIRL.get());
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
                GL20.glUniform1f(leeFallSpeedUniform,
                        (float) SnowLee.leeFallSpeed(SnowLeeMap.publishedSlope(), flakeWindSpeed));
                GL20.glUniform1f(leeBandUniform, (float) SkySetting.SNOW_LEE_BAND.get());
            }
        }
    }

    /**
     * The program of the look pass, IMAGE_V and snow_flake_look.fsh, writing the four precomputed draw targets from
     * the current state, velocity and splat targets.
     */
    private static final class LookProgram {
        private static final String[] OUTPUT_NAMES = {"flakeDrawColor", "flakeDrawPos", "flakeDrawStreak",
                "splatDrawColor"};
        private static final int[] OUTPUT_ATTACHMENTS = {GL30.GL_COLOR_ATTACHMENT0, GL30.GL_COLOR_ATTACHMENT1,
                GL30.GL_COLOR_ATTACHMENT2, GL30.GL_COLOR_ATTACHMENT3};

        private final LampLightBinding lamps = new LampLightBinding(FIRST_LAMP_UNIT, SnowFlakes.LOOK_LAMP_CASCADES);
        private final int[] drawAttachments = new int[LOOK_OUTPUT_COUNT];
        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader fragment;
        private int hasLampFroxelsUniform;
        private int lampLiftMaxUniform;
        private int lampFroxelBoundsUniform;
        private int lampFroxelActiveSlicesUniform;
        private int boxSideUniform;
        private int boxFadeWidthUniform;
        private int flutterRadiusUniform;
        private int cameraInBoxUniform;
        private int cameraFromSplatOriginUniform;
        private int cameraBlockUniform;
        private int cameraFractionUniform;
        private int splatSecondsUniform;
        private int viewProjectionUniform;
        private int screenSizeUniform;
        private int pixelsPerBlockUniform;
        private int frustumPlaneScalesUniform;
        private int maxShapeReachUniform;
        private int shapeTileScalesUniform;
        private int depthTileSizeUniform;
        private int hasDepthTilesUniform;
        private int hasTranslucentDepthUniform;
        private int activeCapacityUniform;
        private int drawnCountUniform;
        private int blowingGrainStartUniform;
        private int blowingDrawnCountUniform;
        private int blowingGrainSizeUniform;
        private int blowingHeightScaleUniform;
        private int hasNoLeavesHeightsUniform;
        private int collidesUniform;
        private int baseFlakeSizeUniform;
        private int splatFlakeSizeUniform;
        private int shutterSecondsUniform;
        private int flakeBrightnessUniform;
        private int snowColorUniform;
        private int eyeExtinctionUniform;
        private int heightScaleUniform;
        private int fogEyeUniform;
        private int fogEyeFractionUniform;
        private int hasShareVolumeUniform;
        private int columnCountUniform;
        private int rowCountUniform;
        private int sliceCountUniform;
        private int rangeDistanceUniform;
        private int divisorUniform;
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

        private void use() {
            Shader newFragment = FHShaders.getSnowFlakeLook();
            if (program == null || fragment != newFragment) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                int[] createdAttachments;
                try {
                    created.attach(FHShaders.IMAGE_V).attach(newFragment);
                    created.linkProgram();
                    createdAttachments = resolveOutputAttachments(created.programId, "look pass", OUTPUT_NAMES,
                            OUTPUT_ATTACHMENTS);
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                fragment = newFragment;
                System.arraycopy(createdAttachments, 0, drawAttachments, 0, LOOK_OUTPUT_COUNT);
                program.use();
                int programId = program.programId;
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "flakeState"), STATE_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "excesses"), EXCESS_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shareVolume"), SHARE_VOLUME_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "splatState"), SPLAT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "flakeVelocity"), LOOK_VELOCITY_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "depthTiles"), LOOK_DEPTH_TILES_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "leeMap"), LEE_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "noLeavesHeights"), NO_LEAVES_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "smoothHeights"), SMOOTH_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cavityMap"), CAVITY_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "lampLightmap"), LIGHTMAP_UNIT);
                lamps.locate(programId);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "lampFroxels"), LOOK_LAMP_FROXELS_UNIT);
                hasLampFroxelsUniform = GL20.glGetUniformLocation(programId, "hasLampFroxels");
                lampLiftMaxUniform = GL20.glGetUniformLocation(programId, "lampLiftMax");
                lampFroxelBoundsUniform = GL20.glGetUniformLocation(programId, "lampFroxelBounds");
                lampFroxelActiveSlicesUniform = GL20.glGetUniformLocation(programId, "lampFroxelActiveSlices");
                GL20.glUniform3i(GL20.glGetUniformLocation(programId, "shareLayout"), FogShareVolume.SIDE,
                        FogShareVolume.ORIGIN, FogShareVolume.TILES_ACROSS);
                crystalWeightsBuffer.clear();
                for (int category = 0; category < SnowFlakes.CATEGORY_COUNT; category++) {
                    crystalWeightsBuffer.put(category, (float) SnowCrystalMix.typeSizeShare(category));
                }
                crystalWeightsBuffer.rewind();
                GL20.glUniform1fv(GL20.glGetUniformLocation(programId, "typeSizeShares"), crystalWeightsBuffer);
                boxSideUniform = GL20.glGetUniformLocation(programId, "boxSide");
                boxFadeWidthUniform = GL20.glGetUniformLocation(programId, "boxFadeWidth");
                flutterRadiusUniform = GL20.glGetUniformLocation(programId, "flutterRadius");
                cameraInBoxUniform = GL20.glGetUniformLocation(programId, "cameraInBox");
                cameraFromSplatOriginUniform = GL20.glGetUniformLocation(programId, "cameraFromSplatOrigin");
                cameraBlockUniform = GL20.glGetUniformLocation(programId, "cameraBlock");
                cameraFractionUniform = GL20.glGetUniformLocation(programId, "cameraFraction");
                splatSecondsUniform = GL20.glGetUniformLocation(programId, "splatSeconds");
                viewProjectionUniform = GL20.glGetUniformLocation(programId, "viewProjection");
                screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
                pixelsPerBlockUniform = GL20.glGetUniformLocation(programId, "pixelsPerBlock");
                frustumPlaneScalesUniform = GL20.glGetUniformLocation(programId, "frustumPlaneScales");
                maxShapeReachUniform = GL20.glGetUniformLocation(programId, "maxShapeReach");
                shapeTileScalesUniform = GL20.glGetUniformLocation(programId, "shapeTileScales");
                depthTileSizeUniform = GL20.glGetUniformLocation(programId, "depthTileSize");
                hasDepthTilesUniform = GL20.glGetUniformLocation(programId, "hasDepthTiles");
                hasTranslucentDepthUniform = GL20.glGetUniformLocation(programId, "hasTranslucentDepth");
                activeCapacityUniform = GL20.glGetUniformLocation(programId, "activeCapacity");
                drawnCountUniform = GL20.glGetUniformLocation(programId, "drawnCount");
                blowingGrainStartUniform = GL20.glGetUniformLocation(programId, "blowingGrainStart");
                blowingDrawnCountUniform = GL20.glGetUniformLocation(programId, "blowingDrawnCount");
                blowingGrainSizeUniform = GL20.glGetUniformLocation(programId, "blowingGrainSize");
                blowingHeightScaleUniform = GL20.glGetUniformLocation(programId, "blowingHeightScale");
                hasNoLeavesHeightsUniform = GL20.glGetUniformLocation(programId, "hasNoLeavesHeights");
                collidesUniform = GL20.glGetUniformLocation(programId, "collides");
                baseFlakeSizeUniform = GL20.glGetUniformLocation(programId, "baseFlakeSize");
                splatFlakeSizeUniform = GL20.glGetUniformLocation(programId, "splatFlakeSize");
                shutterSecondsUniform = GL20.glGetUniformLocation(programId, "shutterSeconds");
                flakeBrightnessUniform = GL20.glGetUniformLocation(programId, "flakeBrightness");
                snowColorUniform = GL20.glGetUniformLocation(programId, "snowColor");
                eyeExtinctionUniform = GL20.glGetUniformLocation(programId, "eyeExtinction");
                heightScaleUniform = GL20.glGetUniformLocation(programId, "heightScale");
                fogEyeUniform = GL20.glGetUniformLocation(programId, "fogEye");
                fogEyeFractionUniform = GL20.glGetUniformLocation(programId, "fogEyeFraction");
                hasShareVolumeUniform = GL20.glGetUniformLocation(programId, "hasShareVolume");
                columnCountUniform = GL20.glGetUniformLocation(programId, "columnCount");
                rowCountUniform = GL20.glGetUniformLocation(programId, "rowCount");
                sliceCountUniform = GL20.glGetUniformLocation(programId, "sliceCount");
                rangeDistanceUniform = GL20.glGetUniformLocation(programId, "rangeDistance");
                divisorUniform = GL20.glGetUniformLocation(programId, "divisor");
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
                return;
            }
            GL20.glUseProgram(program.programId);
        }

        private void setDrawBuffers() {
            lookDrawBuffers.clear();
            for (int location = 0; location < LOOK_OUTPUT_COUNT; location++) {
                lookDrawBuffers.put(location, drawAttachments[location]);
            }
            GL20.glDrawBuffers(lookDrawBuffers);
        }

        private void setUniforms(RenderTarget mainTarget, double boxSide, int activeCapacity, double baseFlakeSize,
                double splatFlakeSize, double drawnCount, int blowingGrainStart, double blowingDrawnCount,
                double blowingGrainSize, double blowingHeightScale, boolean hasNoLeavesHeights, boolean collides,
                float pixelsPerBlock, boolean hasShareVolume, Vec3 camera, int blockX, int blockY, int blockZ,
                @Nullable FarHeights farHeights, boolean leeActive, boolean cavityActive, boolean useDepthTiles,
                boolean hasTranslucentDepth) {
            GL20.glUniform1f(boxSideUniform, (float) boxSide);
            GL20.glUniform1f(boxFadeWidthUniform, (float) SnowFlakes.boxFadeWidth(boxSide, BOX_FADE_WIDTH));
            GL20.glUniform1f(flutterRadiusUniform, (float) SkySetting.SNOW_FLUTTER.get());
            GL20.glUniform3f(cameraInBoxUniform, (float) SnowFlakes.wrap(camera.x, boxSide),
                    (float) SnowFlakes.wrap(camera.y, boxSide), (float) SnowFlakes.wrap(camera.z, boxSide));
            GL20.glUniform3f(cameraFromSplatOriginUniform, (float) (camera.x - splatOriginX),
                    (float) (camera.y - splatOriginY), (float) (camera.z - splatOriginZ));
            GL20.glUniform3i(cameraBlockUniform, blockX, blockY, blockZ);
            GL20.glUniform3f(cameraFractionUniform, (float) (camera.x - blockX), (float) (camera.y - blockY),
                    (float) (camera.z - blockZ));
            GL20.glUniform1f(splatSecondsUniform, (float) SkySetting.SNOW_SPLAT_SECONDS.get());
            viewProjection.get(matrixBuffer);
            GL20.glUniformMatrix4fv(viewProjectionUniform, false, matrixBuffer);
            GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            GL20.glUniform1f(pixelsPerBlockUniform, pixelsPerBlock);
            GL20.glUniform4f(frustumPlaneScalesUniform, frustumPlaneScales[0], frustumPlaneScales[1],
                    frustumPlaneScales[2], frustumPlaneScales[3]);
            GL20.glUniform1f(maxShapeReachUniform, FlakeShapeTexture.maxTileScale());
            GL20.glUniform1fv(shapeTileScalesUniform, FlakeShapeTexture.tileScales());
            GL20.glUniform2i(depthTileSizeUniform, depthTileWidth, depthTileHeight);
            GL20.glUniform1i(hasDepthTilesUniform, useDepthTiles ? 1 : 0);
            GL20.glUniform1i(hasTranslucentDepthUniform, hasTranslucentDepth ? 1 : 0);
            GL20.glUniform1i(activeCapacityUniform, activeCapacity);
            GL20.glUniform1f(drawnCountUniform, (float) drawnCount);
            GL20.glUniform1i(blowingGrainStartUniform, blowingGrainStart);
            GL20.glUniform1f(blowingDrawnCountUniform, (float) blowingDrawnCount);
            GL20.glUniform1f(blowingGrainSizeUniform, (float) blowingGrainSize);
            GL20.glUniform1f(blowingHeightScaleUniform, (float) blowingHeightScale);
            GL20.glUniform1i(hasNoLeavesHeightsUniform, hasNoLeavesHeights ? 1 : 0);
            GL20.glUniform1i(collidesUniform, collides ? 1 : 0);
            GL20.glUniform1f(baseFlakeSizeUniform, (float) baseFlakeSize);
            GL20.glUniform1f(splatFlakeSizeUniform, (float) splatFlakeSize);
            GL20.glUniform1f(shutterSecondsUniform, (float) SkySetting.SNOW_STREAK_SECONDS.get());
            GL20.glUniform1f(flakeBrightnessUniform, (float) SkySetting.SNOW_FLAKE_BRIGHTNESS.get());
            GL20.glUniform3f(snowColorUniform, WeatherFogRenderer.snowColor(0), WeatherFogRenderer.snowColor(1),
                    WeatherFogRenderer.snowColor(2));
            GL20.glUniform1f(eyeExtinctionUniform, (float) WeatherFogRenderer.eyeExtinction());
            GL20.glUniform1f(heightScaleUniform, (float) WeatherFogRenderer.heightScale());
            GL20.glUniform3f(fogEyeUniform, WeatherFogRenderer.eyeOffset(0), WeatherFogRenderer.eyeOffset(1),
                    WeatherFogRenderer.eyeOffset(2));
            GL20.glUniform3f(fogEyeFractionUniform, (float) WeatherFogRenderer.eyeFractionX(),
                    (float) WeatherFogRenderer.eyeFractionY(), (float) WeatherFogRenderer.eyeFractionZ());
            GL20.glUniform1i(hasShareVolumeUniform, hasShareVolume ? 1 : 0);
            GL20.glUniform1i(columnCountUniform, WeatherFogRenderer.froxelColumnCount());
            GL20.glUniform1i(rowCountUniform, WeatherFogRenderer.froxelRowCount());
            GL20.glUniform1i(sliceCountUniform, WeatherFogRenderer.froxelSliceCount());
            GL20.glUniform1f(rangeDistanceUniform, (float) WeatherFogRenderer.froxelRangeDistance());
            GL20.glUniform1i(divisorUniform, WeatherFogRenderer.froxelDivisor());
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

    /**
     * The program of snow_flakes_compact.glsl, compacting visible splat and flake entries into transform feedback.
     */
    private static final class CompactProgram {
        private static final CharSequence[] FEEDBACK_VARYINGS = {"visibleEntry"};

        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader vertex;
        private int geometry;
        private int splatPassUniform;
        private int groupStartUniform;
        private int startIndexUniform;
        private int endIndexUniform;

        private void use() {
            Shader newVertex = FHShaders.getSnowFlakesCompactVertex();
            int newGeometry = FHShaders.getSnowFlakesCompactGeometry();
            if (program == null || vertex != newVertex || geometry != newGeometry) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                try {
                    created.attach(newVertex);
                    GL20.glAttachShader(created.programId, newGeometry);
                    GL30.glTransformFeedbackVaryings(created.programId, FEEDBACK_VARYINGS,
                            GL30.GL_INTERLEAVED_ATTRIBS);
                    created.linkProgram();
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                vertex = newVertex;
                geometry = newGeometry;
                program.use();
                int programId = program.programId;
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "drawColor"), DRAW_FLAKE_COLOR_UNIT);
                splatPassUniform = GL20.glGetUniformLocation(programId, "splatPass");
                groupStartUniform = GL20.glGetUniformLocation(programId, "groupStart");
                startIndexUniform = GL20.glGetUniformLocation(programId, "startIndex");
                endIndexUniform = GL20.glGetUniformLocation(programId, "endIndex");
                return;
            }
            GL20.glUseProgram(program.programId);
        }

        private void setSplatPass(boolean splats) {
            GL20.glUniform1i(splatPassUniform, splats ? 1 : 0);
        }

        private void setRange(int groupStart, int startIndex, int endIndex) {
            GL20.glUniform1i(groupStartUniform, groupStart);
            GL20.glUniform1i(startIndexUniform, startIndex);
            GL20.glUniform1i(endIndexUniform, endIndex);
        }
    }

    /**
     * The program of snow_depth_tiles.fsh, reducing opaque and translucent depth buffers into a 16x16 Hi-Z RG32F
     * tile pyramid in two 4x4 passes.
     */
    private static final class DepthTilesProgram {
        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader fragment;
        private int sourceSizeUniform;
        private int reductionPassUniform;
        private int hasTranslucentDepthUniform;

        private void use() {
            Shader newFragment = FHShaders.getSnowDepthTiles();
            if (program == null || fragment != newFragment) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                try {
                    created.attach(FHShaders.IMAGE_V).attach(newFragment);
                    created.linkProgram();
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                fragment = newFragment;
                program.use();
                int programId = program.programId;
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "sourceA"), 0);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "sourceB"), 1);
                sourceSizeUniform = GL20.glGetUniformLocation(programId, "sourceSize");
                reductionPassUniform = GL20.glGetUniformLocation(programId, "reductionPass");
                hasTranslucentDepthUniform = GL20.glGetUniformLocation(programId, "hasTranslucentDepth");
                return;
            }
            GL20.glUseProgram(program.programId);
        }

        private void setUniforms(int sourceWidth, int sourceHeight, int reductionPass, boolean hasTranslucentDepth) {
            GL20.glUniform2i(sourceSizeUniform, sourceWidth, sourceHeight);
            GL20.glUniform1i(reductionPassUniform, reductionPass);
            GL20.glUniform1i(hasTranslucentDepthUniform, hasTranslucentDepth ? 1 : 0);
        }
    }

    /**
     * The program of the three stages of snow_flakes_draw.glsl and the locations of the projection uniforms that draw
     * sets every frame. It is made again when a resource reload replaced its stages.
     */
    private static final class DrawProgram {
        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader vertex;
        private int geometry;
        @Nullable
        private Shader fragment;
        private int viewProjectionUniform;
        private int screenSizeUniform;
        private int pixelsPerBlockUniform;
        private int cameraFromSplatOriginUniform;
        private int flakeSizeUniform;
        private int blowingGrainStartUniform;
        private int blowingGrainSizeUniform;
        private int shapeTileScalesUniform;
        private int clipAgainstTranslucentUniform;

        private void use() {
            Shader newVertex = FHShaders.getSnowFlakesVertex();
            int newGeometry = FHShaders.getSnowFlakesGeometry();
            Shader newFragment = FHShaders.getSnowFlakesFragment();
            if (program == null || vertex != newVertex || geometry != newGeometry || fragment != newFragment) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                try {
                    created.attach(newVertex).attach(newFragment);
                    GL20.glAttachShader(created.programId, newGeometry);
                    GL20.glBindAttribLocation(created.programId, 0, "visibleEntry");
                    created.linkProgram();
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                vertex = newVertex;
                geometry = newGeometry;
                fragment = newFragment;
                program.use();
                int programId = program.programId;
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "flakeDrawPos"), DRAW_FLAKE_POS_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "flakeDrawColor"), DRAW_FLAKE_COLOR_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "flakeDrawStreak"), DRAW_FLAKE_STREAK_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "splatState"), SPLAT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "splatDrawColor"), DRAW_SPLAT_COLOR_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "translucentDepth"), TRANSLUCENT_DEPTH_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "flakeShapes"), FLAKE_SHAPES_UNIT);
                viewProjectionUniform = GL20.glGetUniformLocation(programId, "viewProjection");
                screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
                pixelsPerBlockUniform = GL20.glGetUniformLocation(programId, "pixelsPerBlock");
                cameraFromSplatOriginUniform = GL20.glGetUniformLocation(programId, "cameraFromSplatOrigin");
                flakeSizeUniform = GL20.glGetUniformLocation(programId, "flakeSize");
                blowingGrainStartUniform = GL20.glGetUniformLocation(programId, "blowingGrainStart");
                blowingGrainSizeUniform = GL20.glGetUniformLocation(programId, "blowingGrainSize");
                shapeTileScalesUniform = GL20.glGetUniformLocation(programId, "shapeTileScales");
                clipAgainstTranslucentUniform = GL20.glGetUniformLocation(programId, "clipAgainstTranslucent");
                return;
            }
            GL20.glUseProgram(program.programId);
        }

        /**
         * Makes the next draw keep only fragments behind translucentDepth, or draw all fragments in front of main
         * target depth.
         */
        private void setClipAgainstTranslucent(boolean clip) {
            GL20.glUniform1i(clipAgainstTranslucentUniform, clip ? 1 : 0);
        }

        /**
         * Sets the projection uniforms of this frame on the program in use.
         */
        private void setUniforms(RenderTarget mainTarget, Vec3 camera, double flakeSize, int blowingGrainStart,
                double blowingGrainSize, float pixelsPerBlock) {
            viewProjection.get(matrixBuffer);
            GL20.glUniformMatrix4fv(viewProjectionUniform, false, matrixBuffer);
            GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            GL20.glUniform1f(pixelsPerBlockUniform, pixelsPerBlock);
            GL20.glUniform3f(cameraFromSplatOriginUniform, (float) (camera.x - splatOriginX),
                    (float) (camera.y - splatOriginY), (float) (camera.z - splatOriginZ));
            GL20.glUniform1f(flakeSizeUniform, (float) flakeSize);
            GL20.glUniform1i(blowingGrainStartUniform, blowingGrainStart);
            GL20.glUniform1f(blowingGrainSizeUniform, (float) blowingGrainSize);
            GL20.glUniform1fv(shapeTileScalesUniform, FlakeShapeTexture.tileScales());
        }
    }

    /**
     * Pass 1 program (snow_far_cull.glsl): frustum and annulus culls cubic cells for each active far shell and emits
     * packed uint cell-batch keys into farCellTransformFeedback.
     */
    private static final class FarCullProgram {
        private static final CharSequence[] FEEDBACK_VARYINGS = {"farCellBatch"};

        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader vertex;
        private int geometry;
        private int shellIndexUniform;
        private int driftStreamUniform;
        private int cellSizeUniform;
        private int gridHalfUniform;
        private int batchCountUniform;
        private int gridOriginOffsetUniform;
        private int halfSideUniform;
        private int shellInnerBoundUniform;
        private int shellOuterBoundUniform;
        private int cellFlutterPadUniform;
        private int cellTurbMaxPadUniform;
        private int maxHalfStreakUniform;
        private int maxQuadReachUniform;
        private int viewProjectionUniform;
        private int screenSizeUniform;
        private int frustumPlaneScalesUniform;
        private int cameraWorldYUniform;
        private int minBuildHeightUniform;
        private int cameraBlockUniform;
        private int cameraFractionUniform;
        private int hasCavityMapUniform;
        private int cavityMinUniform;
        private int farHeightsMinUniform;
        private int depthTileSizeUniform;
        private int hasDepthTilesUniform;

        private void use() {
            Shader newVertex = FHShaders.getSnowFarCullVertex();
            int newGeometry = FHShaders.getSnowFarCullGeometry();
            if (program == null || vertex != newVertex || geometry != newGeometry) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                try {
                    created.attach(newVertex);
                    GL20.glAttachShader(created.programId, newGeometry);
                    GL30.glTransformFeedbackVaryings(created.programId, FEEDBACK_VARYINGS,
                            GL30.GL_INTERLEAVED_ATTRIBS);
                    created.linkProgram();
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                vertex = newVertex;
                geometry = newGeometry;
                program.use();
                int programId = program.programId;
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cavityMap"), CAVITY_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "noLeavesHeights"), NO_LEAVES_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "depthTiles"), FAR_DEPTH_TILES_UNIT);
                shellIndexUniform = GL20.glGetUniformLocation(programId, "shellIndex");
                driftStreamUniform = GL20.glGetUniformLocation(programId, "driftStream");
                cellSizeUniform = GL20.glGetUniformLocation(programId, "cellSize");
                gridHalfUniform = GL20.glGetUniformLocation(programId, "gridHalf");
                batchCountUniform = GL20.glGetUniformLocation(programId, "batchCount");
                gridOriginOffsetUniform = GL20.glGetUniformLocation(programId, "gridOriginOffset");
                halfSideUniform = GL20.glGetUniformLocation(programId, "halfSide");
                shellInnerBoundUniform = GL20.glGetUniformLocation(programId, "shellInnerBound");
                shellOuterBoundUniform = GL20.glGetUniformLocation(programId, "shellOuterBound");
                cellFlutterPadUniform = GL20.glGetUniformLocation(programId, "cellFlutterPad");
                cellTurbMaxPadUniform = GL20.glGetUniformLocation(programId, "cellTurbMaxPad");
                maxHalfStreakUniform = GL20.glGetUniformLocation(programId, "maxHalfStreak");
                maxQuadReachUniform = GL20.glGetUniformLocation(programId, "maxQuadReach");
                viewProjectionUniform = GL20.glGetUniformLocation(programId, "viewProjection");
                screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
                frustumPlaneScalesUniform = GL20.glGetUniformLocation(programId, "frustumPlaneScales");
                cameraWorldYUniform = GL20.glGetUniformLocation(programId, "cameraWorldY");
                minBuildHeightUniform = GL20.glGetUniformLocation(programId, "minBuildHeight");
                cameraBlockUniform = GL20.glGetUniformLocation(programId, "cameraBlock");
                cameraFractionUniform = GL20.glGetUniformLocation(programId, "cameraFraction");
                hasCavityMapUniform = GL20.glGetUniformLocation(programId, "hasCavityMap");
                cavityMinUniform = GL20.glGetUniformLocation(programId, "cavityMin");
                farHeightsMinUniform = GL20.glGetUniformLocation(programId, "farHeightsMin");
                depthTileSizeUniform = GL20.glGetUniformLocation(programId, "depthTileSize");
                hasDepthTilesUniform = GL20.glGetUniformLocation(programId, "hasDepthTiles");
                return;
            }
            GL20.glUseProgram(program.programId);
        }

        private void setFrameUniforms(RenderTarget mainTarget, double halfSide, double cellFlutterPad,
                double maxHalfStreak, double maxQuadReach, Vec3 camera, int blockX, int blockY, int blockZ,
                int minBuildHeight, boolean cavityActive, @Nullable FarHeights farHeights, boolean useDepthTiles) {
            viewProjection.get(matrixBuffer);
            GL20.glUniformMatrix4fv(viewProjectionUniform, false, matrixBuffer);
            GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            GL20.glUniform4f(frustumPlaneScalesUniform, frustumPlaneScales[0], frustumPlaneScales[1],
                    frustumPlaneScales[2], frustumPlaneScales[3]);
            GL20.glUniform1f(halfSideUniform, (float) halfSide);
            GL20.glUniform1f(cellFlutterPadUniform, (float) cellFlutterPad);
            GL20.glUniform1f(maxHalfStreakUniform, (float) maxHalfStreak);
            GL20.glUniform1f(maxQuadReachUniform, (float) maxQuadReach);
            GL20.glUniform1f(cameraWorldYUniform, (float) camera.y);
            GL20.glUniform1f(minBuildHeightUniform, (float) minBuildHeight);
            GL20.glUniform3i(cameraBlockUniform, blockX, blockY, blockZ);
            GL20.glUniform3f(cameraFractionUniform, (float) (camera.x - blockX), (float) (camera.y - blockY),
                    (float) (camera.z - blockZ));
            GL20.glUniform1i(hasCavityMapUniform, cavityActive ? 1 : 0);
            if (cavityActive && farHeights != null) {
                GL20.glUniform2i(cavityMinUniform, FogCavityMap.publishedMinX(), FogCavityMap.publishedMinZ());
                GL20.glUniform2i(farHeightsMinUniform, farHeights.originChunkX() * CHUNK_WIDTH,
                        farHeights.originChunkZ() * CHUNK_WIDTH);
            }
            GL20.glUniform2i(depthTileSizeUniform, depthTileCoarseWidth, depthTileCoarseHeight);
            GL20.glUniform1i(hasDepthTilesUniform, useDepthTiles ? 1 : 0);
        }

        private void setShellUniforms(int shell, int driftStream, int cellSize, int gridHalf, int batchCount,
                float originX, float originY, float originZ, double shellInner, double shellOuter,
                double cellTurbMaxPad) {
            GL20.glUniform1i(shellIndexUniform, shell);
            GL20.glUniform1i(driftStreamUniform, driftStream);
            GL20.glUniform1f(cellSizeUniform, (float) cellSize);
            GL20.glUniform1i(gridHalfUniform, gridHalf);
            GL20.glUniform1i(batchCountUniform, batchCount);
            GL20.glUniform3f(gridOriginOffsetUniform, originX, originY, originZ);
            GL20.glUniform1f(shellInnerBoundUniform, (float) shellInner);
            GL20.glUniform1f(shellOuterBoundUniform, (float) shellOuter);
            GL20.glUniform1f(cellTurbMaxPadUniform, (float) cellTurbMaxPad);
        }
    }

    /**
     * Pass 2A program (snow_far_generate.glsl): expands each surviving cell-batch key into an 8x4 fragment tile in
     * farGenerateFramebuffer, pre-projecting and shading visible far flakes across three MRT targets using 15 distinct
     * texture units (within OpenGL 4.1's 16-sampler limit).
     */
    private static final class FarGenerateProgram {
        private static final String[] OUTPUT_NAMES = {
                "farDrawGeom0", "farDrawGeom1", "farDrawColorWeight"
        };
        private static final int[] OUTPUT_ATTACHMENTS = {
                GL30.GL_COLOR_ATTACHMENT0, GL30.GL_COLOR_ATTACHMENT1, GL30.GL_COLOR_ATTACHMENT2
        };

        private final int[] drawAttachments = new int[FAR_GENERATE_OUTPUT_COUNT];
        private final LampLightBinding lamps = new LampLightBinding(FIRST_LAMP_UNIT);
        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader vertex;
        private int geometry;
        @Nullable
        private Shader fragment;
        private int hasLampFroxelsUniform;
        private int lampLiftMaxUniform;
        private int lampFroxelBoundsUniform;
        private int lampFroxelActiveSlicesUniform;
        private int shellCellSizesUniform;
        private int shellBaseCellIdsUniform;
        private int shellGridOriginOffsetsUniform;
        private int shellVerticalBaseCellIdsUniform;
        private int shellVerticalGridOriginOffsetsUniform;
        private int shellFlakesPerCellUniform;
        private int shellRadiusScalesUniform;
        private int shellClusterEnergiesUniform;
        private int halfSideUniform;
        private int edgeFadeUniform;
        private int maxRangeUniform;
        private int activeShellCountUniform;
        private int flutterRadiusUniform;
        private int flutterTimeUniform;
        private int windVelocityUniform;
        private int baseFallSpeedUniform;
        private int crystalWeightsUniform;
        private int baseFlakeSizeUniform;
        private int shutterSecondsUniform;
        private int flakeBrightnessUniform;
        private int snowColorUniform;
        private int eyeExtinctionUniform;
        private int heightScaleUniform;
        private int fogEyeUniform;
        private int cameraBlockUniform;
        private int cameraFractionUniform;
        private int viewProjectionUniform;
        private int screenSizeUniform;
        private int pixelsPerBlockUniform;
        private int frustumPlaneScalesUniform;
        private int maxShapeTileScaleUniform;
        private int shapeTileScalesUniform;
        private int depthTileSizeUniform;
        private int hasDepthTilesUniform;
        private int hasTranslucentDepthUniform;
        private int turbulenceStrengthUniform;
        private int invTurbPrimaryTileUniform;
        private int turbEyeUv1Uniform;
        private int hasSnowFieldUniform;
        private int fieldMaskUniform;
        private int shownMinUniform;
        private int shownMaxUniform;
        private int fieldFadeUniform;
        private int invBytesPerBlockUniform;
        private int hasFarHeightsUniform;
        private int hasNoLeavesHeightsUniform;
        private int columnCountUniform;
        private int rowCountUniform;
        private int sliceCountUniform;
        private int rangeDistanceUniform;
        private int divisorUniform;
        private int hasLeeMapUniform;
        private int hasCavityMapUniform;
        private int cavityMinUniform;
        private int cavityBrakeLengthUniform;
        private int cavitySwirlUniform;
        private int cavityDowndraftUniform;
        private int cameraFromLeeAnchorUniform;
        private int cameraFromSmoothMinUniform;
        private int leeWindDirectionUniform;
        private int leeFallSpeedUniform;
        private int leeBandUniform;
        private int farHeightsMinUniform;

        private void use() {
            Shader newVertex = FHShaders.getSnowFarGenerateVertex();
            int newGeometry = FHShaders.getSnowFarGenerateGeometry();
            Shader newFragment = FHShaders.getSnowFarGenerateFragment();
            if (program == null || vertex != newVertex || geometry != newGeometry || fragment != newFragment) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                int[] createdAttachments;
                try {
                    created.attach(newVertex).attach(newFragment);
                    GL20.glAttachShader(created.programId, newGeometry);
                    GL20.glBindAttribLocation(created.programId, 0, "farCellBatch");
                    created.linkProgram();
                    createdAttachments = resolveOutputAttachments(created.programId, "far generate pass", OUTPUT_NAMES,
                            OUTPUT_ATTACHMENTS);
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                vertex = newVertex;
                geometry = newGeometry;
                fragment = newFragment;
                System.arraycopy(createdAttachments, 0, drawAttachments, 0, FAR_GENERATE_OUTPUT_COUNT);
                program.use();
                int programId = program.programId;
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "farHeights"), FAR_HEIGHTS_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "excesses"), EXCESS_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "turbulenceField"), TURBULENCE_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "lampLightmap"), FAR_LIGHTMAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "depthTiles"), FAR_DEPTH_TILES_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "leeMap"), LEE_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "noLeavesHeights"), NO_LEAVES_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "smoothHeights"), SMOOTH_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cavityMap"), CAVITY_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "snowField"), SNOW_FIELD_UNIT);
                lamps.locate(programId);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "lampFroxels"), FAR_LAMP_FROXELS_UNIT);
                hasLampFroxelsUniform = GL20.glGetUniformLocation(programId, "hasLampFroxels");
                lampLiftMaxUniform = GL20.glGetUniformLocation(programId, "lampLiftMax");
                lampFroxelBoundsUniform = GL20.glGetUniformLocation(programId, "lampFroxelBounds");
                lampFroxelActiveSlicesUniform = GL20.glGetUniformLocation(programId, "lampFroxelActiveSlices");
                shellCellSizesUniform = GL20.glGetUniformLocation(programId, "shellCellSizes");

                crystalWeightsBuffer.clear();
                for (int category = 0; category < SnowFlakes.CATEGORY_COUNT; category++) {
                    crystalWeightsBuffer.put(category, (float) SnowCrystalMix.typeSizeShare(category));
                }
                crystalWeightsBuffer.rewind();
                GL20.glUniform1fv(GL20.glGetUniformLocation(programId, "typeSizeShares"), crystalWeightsBuffer);

                crystalWeightsBuffer.clear();
                for (int category = 0; category < SnowFlakes.CATEGORY_COUNT; category++) {
                    crystalWeightsBuffer.put(category, (float) SnowCrystalMix.typeFallShare(category));
                }
                crystalWeightsBuffer.rewind();
                GL20.glUniform1fv(GL20.glGetUniformLocation(programId, "typeFallShares"), crystalWeightsBuffer);

                shellBaseCellIdsUniform = GL20.glGetUniformLocation(programId, "shellBaseCellIds");
                shellGridOriginOffsetsUniform = GL20.glGetUniformLocation(programId, "shellGridOriginOffsets");
                shellVerticalBaseCellIdsUniform = GL20.glGetUniformLocation(programId, "shellVerticalBaseCellIds");
                shellVerticalGridOriginOffsetsUniform =
                        GL20.glGetUniformLocation(programId, "shellVerticalGridOriginOffsets");
                shellFlakesPerCellUniform = GL20.glGetUniformLocation(programId, "shellFlakesPerCell");
                shellRadiusScalesUniform = GL20.glGetUniformLocation(programId, "shellRadiusScales");
                shellClusterEnergiesUniform = GL20.glGetUniformLocation(programId, "shellClusterEnergies");
                halfSideUniform = GL20.glGetUniformLocation(programId, "halfSide");
                edgeFadeUniform = GL20.glGetUniformLocation(programId, "edgeFade");
                maxRangeUniform = GL20.glGetUniformLocation(programId, "maxRange");
                activeShellCountUniform = GL20.glGetUniformLocation(programId, "activeShellCount");
                flutterRadiusUniform = GL20.glGetUniformLocation(programId, "flutterRadius");
                flutterTimeUniform = GL20.glGetUniformLocation(programId, "flutterTime");
                windVelocityUniform = GL20.glGetUniformLocation(programId, "windVelocity");
                baseFallSpeedUniform = GL20.glGetUniformLocation(programId, "baseFallSpeed");
                crystalWeightsUniform = GL20.glGetUniformLocation(programId, "crystalWeights");
                baseFlakeSizeUniform = GL20.glGetUniformLocation(programId, "baseFlakeSize");
                shutterSecondsUniform = GL20.glGetUniformLocation(programId, "shutterSeconds");
                flakeBrightnessUniform = GL20.glGetUniformLocation(programId, "flakeBrightness");
                snowColorUniform = GL20.glGetUniformLocation(programId, "snowColor");
                eyeExtinctionUniform = GL20.glGetUniformLocation(programId, "eyeExtinction");
                heightScaleUniform = GL20.glGetUniformLocation(programId, "heightScale");
                fogEyeUniform = GL20.glGetUniformLocation(programId, "fogEye");
                cameraBlockUniform = GL20.glGetUniformLocation(programId, "cameraBlock");
                cameraFractionUniform = GL20.glGetUniformLocation(programId, "cameraFraction");
                viewProjectionUniform = GL20.glGetUniformLocation(programId, "viewProjection");
                screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
                pixelsPerBlockUniform = GL20.glGetUniformLocation(programId, "pixelsPerBlock");
                frustumPlaneScalesUniform = GL20.glGetUniformLocation(programId, "frustumPlaneScales");
                maxShapeTileScaleUniform = GL20.glGetUniformLocation(programId, "maxShapeTileScale");
                shapeTileScalesUniform = GL20.glGetUniformLocation(programId, "shapeTileScales");
                depthTileSizeUniform = GL20.glGetUniformLocation(programId, "depthTileSize");
                hasDepthTilesUniform = GL20.glGetUniformLocation(programId, "hasDepthTiles");
                hasTranslucentDepthUniform = GL20.glGetUniformLocation(programId, "hasTranslucentDepth");
                turbulenceStrengthUniform = GL20.glGetUniformLocation(programId, "turbulenceStrength");
                invTurbPrimaryTileUniform = GL20.glGetUniformLocation(programId, "invTurbPrimaryTile");
                turbEyeUv1Uniform = GL20.glGetUniformLocation(programId, "turbEyeUv1");
                hasSnowFieldUniform = GL20.glGetUniformLocation(programId, "hasSnowField");
                fieldMaskUniform = GL20.glGetUniformLocation(programId, "fieldMask");
                shownMinUniform = GL20.glGetUniformLocation(programId, "shownMin");
                shownMaxUniform = GL20.glGetUniformLocation(programId, "shownMax");
                fieldFadeUniform = GL20.glGetUniformLocation(programId, "fieldFade");
                invBytesPerBlockUniform = GL20.glGetUniformLocation(programId, "invBytesPerBlock");
                hasFarHeightsUniform = GL20.glGetUniformLocation(programId, "hasFarHeights");
                hasNoLeavesHeightsUniform = GL20.glGetUniformLocation(programId, "hasNoLeavesHeights");
                columnCountUniform = GL20.glGetUniformLocation(programId, "columnCount");
                rowCountUniform = GL20.glGetUniformLocation(programId, "rowCount");
                sliceCountUniform = GL20.glGetUniformLocation(programId, "sliceCount");
                rangeDistanceUniform = GL20.glGetUniformLocation(programId, "rangeDistance");
                divisorUniform = GL20.glGetUniformLocation(programId, "divisor");
                hasLeeMapUniform = GL20.glGetUniformLocation(programId, "hasLeeMap");
                hasCavityMapUniform = GL20.glGetUniformLocation(programId, "hasCavityMap");
                cavityMinUniform = GL20.glGetUniformLocation(programId, "cavityMin");
                cavityBrakeLengthUniform = GL20.glGetUniformLocation(programId, "cavityBrakeLength");
                cavitySwirlUniform = GL20.glGetUniformLocation(programId, "cavitySwirl");
                cavityDowndraftUniform = GL20.glGetUniformLocation(programId, "cavityDowndraft");
                cameraFromLeeAnchorUniform = GL20.glGetUniformLocation(programId, "cameraFromLeeAnchor");
                cameraFromSmoothMinUniform = GL20.glGetUniformLocation(programId, "cameraFromSmoothMin");
                leeWindDirectionUniform = GL20.glGetUniformLocation(programId, "leeWindDirection");
                leeFallSpeedUniform = GL20.glGetUniformLocation(programId, "leeFallSpeed");
                leeBandUniform = GL20.glGetUniformLocation(programId, "leeBand");
                farHeightsMinUniform = GL20.glGetUniformLocation(programId, "farHeightsMin");
                return;
            }
            GL20.glUseProgram(program.programId);
        }

        private void setDrawBuffers() {
            farGenerateDrawBuffers.clear();
            for (int location = 0; location < FAR_GENERATE_OUTPUT_COUNT; location++) {
                farGenerateDrawBuffers.put(location, drawAttachments[location]);
            }
            GL20.glDrawBuffers(farGenerateDrawBuffers);
        }

        private void setUniforms(RenderTarget mainTarget, WeatherLaw law, double halfSide, double edgeFade,
                double maxRange, int activeShellCount, double flutterRadius, double flutterTime, double windVelX,
                double windVelZ, double baseFallSpeed, double baseFlakeSize, double shutterSeconds,
                float pixelsPerBlock, Vec3 camera, int blockX, int blockY, int blockZ, double turbulenceStrength,
                double turbulenceScale, float[] eyeUv1, @Nullable SnowField snowField, boolean hasSnowField,
                @Nullable FarHeights farHeights, boolean hasFarHeights, boolean hasNoLeavesHeights, boolean leeActive,
                boolean cavityActive, double flakeWindSpeed, boolean useDepthTiles, boolean hasTranslucentDepth) {
            farShellFloatBuffer.clear();
            for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                farShellFloatBuffer.put(shell, (float) farShellLods[shell].cellSize);
            }
            farShellFloatBuffer.rewind();
            GL20.glUniform1fv(shellCellSizesUniform, farShellFloatBuffer);

            farBaseCellIdBuffer.rewind();
            GL20.glUniform3iv(shellBaseCellIdsUniform, farBaseCellIdBuffer);
            farGridOriginBuffer.rewind();
            GL20.glUniform3fv(shellGridOriginOffsetsUniform, farGridOriginBuffer);
            farVerticalBaseCellIdBuffer.rewind();
            GL20.glUniform3iv(shellVerticalBaseCellIdsUniform, farVerticalBaseCellIdBuffer);
            farVerticalGridOriginBuffer.rewind();
            GL20.glUniform3fv(shellVerticalGridOriginOffsetsUniform, farVerticalGridOriginBuffer);

            farShellFloatBuffer.clear();
            for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                farShellFloatBuffer.put(shell, (float) farShellLods[shell].flakesPerCell);
            }
            farShellFloatBuffer.rewind();
            GL20.glUniform1fv(shellFlakesPerCellUniform, farShellFloatBuffer);

            farShellFloatBuffer.clear();
            for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                farShellFloatBuffer.put(shell, (float) farShellLods[shell].radiusScale);
            }
            farShellFloatBuffer.rewind();
            GL20.glUniform1fv(shellRadiusScalesUniform, farShellFloatBuffer);

            farShellFloatBuffer.clear();
            for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                farShellFloatBuffer.put(shell, (float) farShellLods[shell].clusterEnergy);
            }
            farShellFloatBuffer.rewind();
            GL20.glUniform1fv(shellClusterEnergiesUniform, farShellFloatBuffer);

            GL20.glUniform1f(halfSideUniform, (float) halfSide);
            GL20.glUniform1f(edgeFadeUniform, (float) edgeFade);
            GL20.glUniform1f(maxRangeUniform, (float) maxRange);
            GL20.glUniform1i(activeShellCountUniform, activeShellCount);
            GL20.glUniform1f(flutterRadiusUniform, (float) flutterRadius);
            GL20.glUniform1f(flutterTimeUniform, (float) flutterTime);
            GL20.glUniform2f(windVelocityUniform, (float) windVelX, (float) windVelZ);
            GL20.glUniform1f(baseFallSpeedUniform, (float) baseFallSpeed);

            crystalWeightsBuffer.clear();
            for (int category = 0; category < SHAPE_CATEGORIES.length; category++) {
                crystalWeightsBuffer.put(category, (float) law.crystalWeight(SHAPE_CATEGORIES[category]));
            }
            crystalWeightsBuffer.rewind();
            GL20.glUniform1fv(crystalWeightsUniform, crystalWeightsBuffer);

            GL20.glUniform1f(baseFlakeSizeUniform, (float) baseFlakeSize);
            GL20.glUniform1f(shutterSecondsUniform, (float) shutterSeconds);
            GL20.glUniform1f(flakeBrightnessUniform, (float) SkySetting.SNOW_FLAKE_BRIGHTNESS.get());
            GL20.glUniform3f(snowColorUniform, WeatherFogRenderer.snowColor(0), WeatherFogRenderer.snowColor(1),
                    WeatherFogRenderer.snowColor(2));
            GL20.glUniform1f(eyeExtinctionUniform, (float) WeatherFogRenderer.eyeExtinction());
            GL20.glUniform1f(heightScaleUniform, (float) WeatherFogRenderer.heightScale());
            GL20.glUniform3f(fogEyeUniform, WeatherFogRenderer.eyeOffset(0), WeatherFogRenderer.eyeOffset(1),
                    WeatherFogRenderer.eyeOffset(2));
            GL20.glUniform3i(cameraBlockUniform, blockX, blockY, blockZ);
            GL20.glUniform3f(cameraFractionUniform, (float) (camera.x - blockX), (float) (camera.y - blockY),
                    (float) (camera.z - blockZ));
            viewProjection.get(matrixBuffer);
            GL20.glUniformMatrix4fv(viewProjectionUniform, false, matrixBuffer);
            GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            GL20.glUniform1f(pixelsPerBlockUniform, pixelsPerBlock);
            GL20.glUniform4f(frustumPlaneScalesUniform, frustumPlaneScales[0], frustumPlaneScales[1],
                    frustumPlaneScales[2], frustumPlaneScales[3]);
            GL20.glUniform1f(maxShapeTileScaleUniform, FlakeShapeTexture.maxTileScale());
            GL20.glUniform1fv(shapeTileScalesUniform, FlakeShapeTexture.tileScales());
            GL20.glUniform2i(depthTileSizeUniform, depthTileWidth, depthTileHeight);
            GL20.glUniform1i(hasDepthTilesUniform, useDepthTiles ? 1 : 0);
            GL20.glUniform1i(hasTranslucentDepthUniform, hasTranslucentDepth ? 1 : 0);

            GL20.glUniform1f(turbulenceStrengthUniform, (float) turbulenceStrength);
            GL20.glUniform1f(invTurbPrimaryTileUniform,
                    (float) (1.0 / (SnowTurbulence.PRIMARY_TILE_BLOCKS * turbulenceScale)));
            GL20.glUniform3f(turbEyeUv1Uniform, eyeUv1[0], eyeUv1[1], eyeUv1[2]);

            GL20.glUniform1i(hasSnowFieldUniform, hasSnowField ? 1 : 0);
            GL20.glUniform1i(fieldMaskUniform, hasSnowField && snowField != null ? snowField.size() - 1 : 0);
            if (hasSnowField) {
                GL20.glUniform3i(shownMinUniform, SnowFieldTextures.shownMinX(), SnowFieldTextures.shownMinY(),
                        SnowFieldTextures.shownMinZ());
                GL20.glUniform3i(shownMaxUniform, SnowFieldTextures.shownMaxX(), SnowFieldTextures.shownMaxY(),
                        SnowFieldTextures.shownMaxZ());
            }
            GL20.glUniform1f(fieldFadeUniform, (float) WeatherFogRenderer.fieldFade());
            double clampedDecay = SnowFarField.clampDecayLength(WeatherFogRenderer.decayLength());
            GL20.glUniform1f(invBytesPerBlockUniform, (float) (1.0 / (8.0 * clampedDecay)));
            GL20.glUniform1i(hasFarHeightsUniform, hasFarHeights ? 1 : 0);
            GL20.glUniform1i(hasNoLeavesHeightsUniform, hasNoLeavesHeights ? 1 : 0);

            GL20.glUniform1i(columnCountUniform, WeatherFogRenderer.froxelColumnCount());
            GL20.glUniform1i(rowCountUniform, WeatherFogRenderer.froxelRowCount());
            GL20.glUniform1i(sliceCountUniform, WeatherFogRenderer.froxelSliceCount());
            GL20.glUniform1f(rangeDistanceUniform, (float) WeatherFogRenderer.froxelRangeDistance());
            GL20.glUniform1i(divisorUniform, WeatherFogRenderer.froxelDivisor());

            GL20.glUniform1i(hasLeeMapUniform, leeActive ? 1 : 0);
            GL20.glUniform1i(hasCavityMapUniform, cavityActive ? 1 : 0);
            GL20.glUniform1f(cavityBrakeLengthUniform, (float) SkySetting.SNOW_CAVITY_BRAKE_LENGTH.get());
            GL20.glUniform1f(cavitySwirlUniform, (float) SkySetting.SNOW_CAVITY_SWIRL.get());
            GL20.glUniform1f(cavityDowndraftUniform, (float) SkySetting.SNOW_CAVITY_DOWNDRAFT.get());
            if (cavityActive) {
                GL20.glUniform2i(cavityMinUniform, FogCavityMap.publishedMinX(), FogCavityMap.publishedMinZ());
            }
            if ((leeActive || cavityActive || hasNoLeavesHeights || hasFarHeights) && farHeights != null) {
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
                GL20.glUniform1f(leeFallSpeedUniform,
                        (float) SnowLee.leeFallSpeed(SnowLeeMap.publishedSlope(), flakeWindSpeed));
                GL20.glUniform1f(leeBandUniform, (float) SkySetting.SNOW_LEE_BAND.get());
            }
        }
    }

    /**
     * Pass 2B program (snow_far_compact.glsl): scans each active 8x4 tile rasterized by Pass 2A and compacts surviving
     * far-flake texel coordinates into 1-uint entries in farVisibleTransformFeedback.
     */
    private static final class FarCompactProgram {
        private static final CharSequence[] FEEDBACK_VARYINGS = {"farVisibleTexel"};

        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader vertex;
        private int geometry;

        private void use() {
            Shader newVertex = FHShaders.getSnowFarCompactVertex();
            int newGeometry = FHShaders.getSnowFarCompactGeometry();
            if (program == null || vertex != newVertex || geometry != newGeometry) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                try {
                    created.attach(newVertex);
                    GL20.glAttachShader(created.programId, newGeometry);
                    GL30.glTransformFeedbackVaryings(created.programId, FEEDBACK_VARYINGS,
                            GL30.GL_INTERLEAVED_ATTRIBS);
                    created.linkProgram();
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                vertex = newVertex;
                geometry = newGeometry;
                program.use();
                int programId = program.programId;
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "farDrawColorWeight"), DRAW_FLAKE_COLOR_UNIT);
                return;
            }
            GL20.glUseProgram(program.programId);
        }
    }

    /**
     * Pass 3 program (snow_far_draw.glsl): projects compacted 1-uint visible far-flake texels from
     * farVisibleTransformFeedback using pre-projected MRT attributes from farGenerateFramebuffer and expands surviving
     * flakes into 4-vertex quads.
     */
    private static final class FarDrawProgram {
        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader vertex;
        private int geometry;
        @Nullable
        private Shader fragment;
        private int screenSizeUniform;
        private int shapeTileScalesUniform;
        private int clipAgainstTranslucentUniform;

        private void use() {
            Shader newVertex = FHShaders.getSnowFarDrawVertex();
            int newGeometry = FHShaders.getSnowFarDrawGeometry();
            Shader newFragment = FHShaders.getSnowFarDrawFragment();
            if (program == null || vertex != newVertex || geometry != newGeometry || fragment != newFragment) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                try {
                    created.attach(newVertex).attach(newFragment);
                    GL20.glAttachShader(created.programId, newGeometry);
                    GL20.glBindAttribLocation(created.programId, 0, "farVisibleTexel");
                    created.linkProgram();
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                vertex = newVertex;
                geometry = newGeometry;
                fragment = newFragment;
                program.use();
                int programId = program.programId;
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "farDrawGeom0"), DRAW_FLAKE_POS_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "farDrawGeom1"), DRAW_FLAKE_COLOR_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "farDrawColorWeight"), DRAW_FLAKE_STREAK_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "translucentDepth"), TRANSLUCENT_DEPTH_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "flakeShapes"), FLAKE_SHAPES_UNIT);
                screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
                shapeTileScalesUniform = GL20.glGetUniformLocation(programId, "shapeTileScales");
                clipAgainstTranslucentUniform = GL20.glGetUniformLocation(programId, "clipAgainstTranslucent");
                return;
            }
            GL20.glUseProgram(program.programId);
        }

        private void setClipAgainstTranslucent(boolean clip) {
            GL20.glUniform1i(clipAgainstTranslucentUniform, clip ? 1 : 0);
        }

        private void setUniforms(RenderTarget mainTarget) {
            GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            GL20.glUniform1fv(shapeTileScalesUniform, FlakeShapeTexture.tileScales());
        }
    }

    static int linkComputeProgram(int computeShaderId) {
        int programId = GL20.glCreateProgram();
        if (programId == 0) {
            throw new IllegalStateException("Unable to create compute shader program");
        }
        GL20.glAttachShader(programId, computeShaderId);
        GL20.glLinkProgram(programId);
        if (GL20.glGetProgrami(programId, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetProgramInfoLog(programId, GL20.glGetProgrami(programId, GL20.GL_INFO_LOG_LENGTH));
            GL20.glDeleteProgram(programId);
            throw new IllegalStateException("Unable to link compute shader program:\n" + log);
        }
        GL20.glDetachShader(programId, computeShaderId);
        return programId;
    }

    /**
     * OpenGL 4.3+ compute Pass 1 program (snow_far_cull.comp): culls cubic shell cells into farComputeCellBuffer and
     * updates Pass 2's dispatchGroupsX inside farControlBuffer.
     */
    private static final class FarComputeCullProgram {
        private int programId;
        @Nullable
        private FHShaders.ComputeShader computeShader;
        private int shellIndexUniform;
        private int driftStreamUniform;
        private int cellSizeUniform;
        private int gridHalfUniform;
        private int batchCountUniform;
        private int gridOriginOffsetUniform;
        private int halfSideUniform;
        private int shellInnerBoundUniform;
        private int shellOuterBoundUniform;
        private int cellFlutterPadUniform;
        private int cellTurbMaxPadUniform;
        private int maxHalfStreakUniform;
        private int maxQuadReachUniform;
        private int viewProjectionUniform;
        private int screenSizeUniform;
        private int frustumPlaneScalesUniform;
        private int cameraWorldYUniform;
        private int minBuildHeightUniform;
        private int cameraBlockUniform;
        private int cameraFractionUniform;
        private int hasCavityMapUniform;
        private int cavityMinUniform;
        private int farHeightsMinUniform;
        private int depthTileSizeUniform;
        private int hasDepthTilesUniform;

        private void use() {
            FHShaders.ComputeShader newShader = FHShaders.getSnowFarComputeCull();
            if (programId == 0 || computeShader != newShader) {
                if (programId != 0) {
                    GL20.glDeleteProgram(programId);
                    programId = 0;
                }
                int created = linkComputeProgram(newShader.shaderId());
                programId = created;
                computeShader = newShader;
                GL20.glUseProgram(programId);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cavityMap"), CAVITY_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "noLeavesHeights"), NO_LEAVES_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "depthTiles"), FAR_DEPTH_TILES_UNIT);
                shellIndexUniform = GL20.glGetUniformLocation(programId, "shellIndex");
                driftStreamUniform = GL20.glGetUniformLocation(programId, "driftStream");
                cellSizeUniform = GL20.glGetUniformLocation(programId, "cellSize");
                gridHalfUniform = GL20.glGetUniformLocation(programId, "gridHalf");
                batchCountUniform = GL20.glGetUniformLocation(programId, "batchCount");
                gridOriginOffsetUniform = GL20.glGetUniformLocation(programId, "gridOriginOffset");
                halfSideUniform = GL20.glGetUniformLocation(programId, "halfSide");
                shellInnerBoundUniform = GL20.glGetUniformLocation(programId, "shellInnerBound");
                shellOuterBoundUniform = GL20.glGetUniformLocation(programId, "shellOuterBound");
                cellFlutterPadUniform = GL20.glGetUniformLocation(programId, "cellFlutterPad");
                cellTurbMaxPadUniform = GL20.glGetUniformLocation(programId, "cellTurbMaxPad");
                maxHalfStreakUniform = GL20.glGetUniformLocation(programId, "maxHalfStreak");
                maxQuadReachUniform = GL20.glGetUniformLocation(programId, "maxQuadReach");
                viewProjectionUniform = GL20.glGetUniformLocation(programId, "viewProjection");
                screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
                frustumPlaneScalesUniform = GL20.glGetUniformLocation(programId, "frustumPlaneScales");
                cameraWorldYUniform = GL20.glGetUniformLocation(programId, "cameraWorldY");
                minBuildHeightUniform = GL20.glGetUniformLocation(programId, "minBuildHeight");
                cameraBlockUniform = GL20.glGetUniformLocation(programId, "cameraBlock");
                cameraFractionUniform = GL20.glGetUniformLocation(programId, "cameraFraction");
                hasCavityMapUniform = GL20.glGetUniformLocation(programId, "hasCavityMap");
                cavityMinUniform = GL20.glGetUniformLocation(programId, "cavityMin");
                farHeightsMinUniform = GL20.glGetUniformLocation(programId, "farHeightsMin");
                depthTileSizeUniform = GL20.glGetUniformLocation(programId, "depthTileSize");
                hasDepthTilesUniform = GL20.glGetUniformLocation(programId, "hasDepthTiles");
                return;
            }
            GL20.glUseProgram(programId);
        }

        private void setFrameUniforms(RenderTarget mainTarget, double halfSide, double cellFlutterPad,
                double maxHalfStreak, double maxQuadReach, Vec3 camera, int blockX, int blockY, int blockZ,
                int minBuildHeight, boolean cavityActive, @Nullable FarHeights farHeights, boolean useDepthTiles) {
            viewProjection.get(matrixBuffer);
            GL20.glUniformMatrix4fv(viewProjectionUniform, false, matrixBuffer);
            GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            GL20.glUniform4f(frustumPlaneScalesUniform, frustumPlaneScales[0], frustumPlaneScales[1],
                    frustumPlaneScales[2], frustumPlaneScales[3]);
            GL20.glUniform1f(halfSideUniform, (float) halfSide);
            GL20.glUniform1f(cellFlutterPadUniform, (float) cellFlutterPad);
            GL20.glUniform1f(maxHalfStreakUniform, (float) maxHalfStreak);
            GL20.glUniform1f(maxQuadReachUniform, (float) maxQuadReach);
            GL20.glUniform1f(cameraWorldYUniform, (float) camera.y);
            GL20.glUniform1f(minBuildHeightUniform, (float) minBuildHeight);
            GL20.glUniform3i(cameraBlockUniform, blockX, blockY, blockZ);
            GL20.glUniform3f(cameraFractionUniform, (float) (camera.x - blockX), (float) (camera.y - blockY),
                    (float) (camera.z - blockZ));
            GL20.glUniform1i(hasCavityMapUniform, cavityActive ? 1 : 0);
            if (cavityActive && farHeights != null) {
                GL20.glUniform2i(cavityMinUniform, FogCavityMap.publishedMinX(), FogCavityMap.publishedMinZ());
                GL20.glUniform2i(farHeightsMinUniform, farHeights.originChunkX() * CHUNK_WIDTH,
                        farHeights.originChunkZ() * CHUNK_WIDTH);
            }
            GL20.glUniform2i(depthTileSizeUniform, depthTileCoarseWidth, depthTileCoarseHeight);
            GL20.glUniform1i(hasDepthTilesUniform, useDepthTiles ? 1 : 0);
        }

        private void setShellUniforms(int shell, int driftStream, int cellSize, int gridHalf, int batchCount,
                float originX, float originY, float originZ, double shellInner, double shellOuter,
                double cellTurbMaxPad) {
            GL20.glUniform1i(shellIndexUniform, shell);
            GL20.glUniform1i(driftStreamUniform, driftStream);
            GL20.glUniform1f(cellSizeUniform, (float) cellSize);
            GL20.glUniform1i(gridHalfUniform, gridHalf);
            GL20.glUniform1i(batchCountUniform, batchCount);
            GL20.glUniform3f(gridOriginOffsetUniform, originX, originY, originZ);
            GL20.glUniform1f(shellInnerBoundUniform, (float) shellInner);
            GL20.glUniform1f(shellOuterBoundUniform, (float) shellOuter);
            GL20.glUniform1f(cellTurbMaxPadUniform, (float) cellTurbMaxPad);
        }
    }

    /**
     * OpenGL 4.3+ compute Pass 2 program (snow_far_generate.comp): expands surviving cell batches via indirect
     * dispatch and compacts visible far flakes into farDotsBuffer, farShapesBuffer, behind-translucent index buffers
     * and DrawArraysIndirectCommands.
     */
    private static final class FarComputeGenerateProgram {
        private final LampLightBinding lamps = new LampLightBinding(FIRST_LAMP_UNIT);
        private int programId;
        @Nullable
        private FHShaders.ComputeShader computeShader;
        private int hasLampFroxelsUniform;
        private int lampLiftMaxUniform;
        private int lampFroxelBoundsUniform;
        private int lampFroxelActiveSlicesUniform;
        private int shellCellSizesUniform;
        private int shellBaseCellIdsUniform;
        private int shellGridOriginOffsetsUniform;
        private int shellVerticalBaseCellIdsUniform;
        private int shellVerticalGridOriginOffsetsUniform;
        private int shellFlakesPerCellUniform;
        private int shellRadiusScalesUniform;
        private int shellClusterEnergiesUniform;
        private int halfSideUniform;
        private int edgeFadeUniform;
        private int maxRangeUniform;
        private int activeShellCountUniform;
        private int flutterRadiusUniform;
        private int flutterTimeUniform;
        private int windVelocityUniform;
        private int baseFallSpeedUniform;
        private int crystalWeightsUniform;
        private int baseFlakeSizeUniform;
        private int shutterSecondsUniform;
        private int flakeBrightnessUniform;
        private int snowColorUniform;
        private int eyeExtinctionUniform;
        private int heightScaleUniform;
        private int fogEyeUniform;
        private int cameraBlockUniform;
        private int cameraFractionUniform;
        private int viewProjectionUniform;
        private int screenSizeUniform;
        private int pixelsPerBlockUniform;
        private int frustumPlaneScalesUniform;
        private int maxShapeTileScaleUniform;
        private int shapeTileScalesUniform;
        private int depthTileSizeUniform;
        private int hasDepthTilesUniform;
        private int hasTranslucentDepthUniform;
        private int turbulenceStrengthUniform;
        private int invTurbPrimaryTileUniform;
        private int turbEyeUv1Uniform;
        private int hasSnowFieldUniform;
        private int fieldMaskUniform;
        private int shownMinUniform;
        private int shownMaxUniform;
        private int fieldFadeUniform;
        private int invBytesPerBlockUniform;
        private int hasFarHeightsUniform;
        private int hasNoLeavesHeightsUniform;
        private int columnCountUniform;
        private int rowCountUniform;
        private int sliceCountUniform;
        private int rangeDistanceUniform;
        private int divisorUniform;
        private int hasLeeMapUniform;
        private int hasCavityMapUniform;
        private int cavityMinUniform;
        private int cavityBrakeLengthUniform;
        private int cavitySwirlUniform;
        private int cavityDowndraftUniform;
        private int cameraFromLeeAnchorUniform;
        private int cameraFromSmoothMinUniform;
        private int leeWindDirectionUniform;
        private int leeFallSpeedUniform;
        private int leeBandUniform;
        private int farHeightsMinUniform;

        private void use() {
            FHShaders.ComputeShader newShader = FHShaders.getSnowFarComputeGenerate();
            if (programId == 0 || computeShader != newShader) {
                if (programId != 0) {
                    GL20.glDeleteProgram(programId);
                    programId = 0;
                }
                int created = linkComputeProgram(newShader.shaderId());
                programId = created;
                computeShader = newShader;
                GL20.glUseProgram(programId);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "farHeights"), FAR_HEIGHTS_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "excesses"), EXCESS_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "turbulenceField"), TURBULENCE_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "lampLightmap"), FAR_LIGHTMAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "depthTiles"), FAR_DEPTH_TILES_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "leeMap"), LEE_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "noLeavesHeights"), NO_LEAVES_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "smoothHeights"), SMOOTH_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cavityMap"), CAVITY_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "snowField"), SNOW_FIELD_UNIT);
                lamps.locate(programId);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "lampFroxels"), FAR_LAMP_FROXELS_UNIT);
                hasLampFroxelsUniform = GL20.glGetUniformLocation(programId, "hasLampFroxels");
                lampLiftMaxUniform = GL20.glGetUniformLocation(programId, "lampLiftMax");
                lampFroxelBoundsUniform = GL20.glGetUniformLocation(programId, "lampFroxelBounds");
                lampFroxelActiveSlicesUniform = GL20.glGetUniformLocation(programId, "lampFroxelActiveSlices");
                shellCellSizesUniform = GL20.glGetUniformLocation(programId, "shellCellSizes");

                crystalWeightsBuffer.clear();
                for (int category = 0; category < SnowFlakes.CATEGORY_COUNT; category++) {
                    crystalWeightsBuffer.put(category, (float) SnowCrystalMix.typeSizeShare(category));
                }
                crystalWeightsBuffer.rewind();
                GL20.glUniform1fv(GL20.glGetUniformLocation(programId, "typeSizeShares"), crystalWeightsBuffer);

                crystalWeightsBuffer.clear();
                for (int category = 0; category < SnowFlakes.CATEGORY_COUNT; category++) {
                    crystalWeightsBuffer.put(category, (float) SnowCrystalMix.typeFallShare(category));
                }
                crystalWeightsBuffer.rewind();
                GL20.glUniform1fv(GL20.glGetUniformLocation(programId, "typeFallShares"), crystalWeightsBuffer);

                shellBaseCellIdsUniform = GL20.glGetUniformLocation(programId, "shellBaseCellIds");
                shellGridOriginOffsetsUniform = GL20.glGetUniformLocation(programId, "shellGridOriginOffsets");
                shellVerticalBaseCellIdsUniform = GL20.glGetUniformLocation(programId, "shellVerticalBaseCellIds");
                shellVerticalGridOriginOffsetsUniform =
                        GL20.glGetUniformLocation(programId, "shellVerticalGridOriginOffsets");
                shellFlakesPerCellUniform = GL20.glGetUniformLocation(programId, "shellFlakesPerCell");
                shellRadiusScalesUniform = GL20.glGetUniformLocation(programId, "shellRadiusScales");
                shellClusterEnergiesUniform = GL20.glGetUniformLocation(programId, "shellClusterEnergies");
                halfSideUniform = GL20.glGetUniformLocation(programId, "halfSide");
                edgeFadeUniform = GL20.glGetUniformLocation(programId, "edgeFade");
                maxRangeUniform = GL20.glGetUniformLocation(programId, "maxRange");
                activeShellCountUniform = GL20.glGetUniformLocation(programId, "activeShellCount");
                flutterRadiusUniform = GL20.glGetUniformLocation(programId, "flutterRadius");
                flutterTimeUniform = GL20.glGetUniformLocation(programId, "flutterTime");
                windVelocityUniform = GL20.glGetUniformLocation(programId, "windVelocity");
                baseFallSpeedUniform = GL20.glGetUniformLocation(programId, "baseFallSpeed");
                crystalWeightsUniform = GL20.glGetUniformLocation(programId, "crystalWeights");
                baseFlakeSizeUniform = GL20.glGetUniformLocation(programId, "baseFlakeSize");
                shutterSecondsUniform = GL20.glGetUniformLocation(programId, "shutterSeconds");
                flakeBrightnessUniform = GL20.glGetUniformLocation(programId, "flakeBrightness");
                snowColorUniform = GL20.glGetUniformLocation(programId, "snowColor");
                eyeExtinctionUniform = GL20.glGetUniformLocation(programId, "eyeExtinction");
                heightScaleUniform = GL20.glGetUniformLocation(programId, "heightScale");
                fogEyeUniform = GL20.glGetUniformLocation(programId, "fogEye");
                cameraBlockUniform = GL20.glGetUniformLocation(programId, "cameraBlock");
                cameraFractionUniform = GL20.glGetUniformLocation(programId, "cameraFraction");
                viewProjectionUniform = GL20.glGetUniformLocation(programId, "viewProjection");
                screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
                pixelsPerBlockUniform = GL20.glGetUniformLocation(programId, "pixelsPerBlock");
                frustumPlaneScalesUniform = GL20.glGetUniformLocation(programId, "frustumPlaneScales");
                maxShapeTileScaleUniform = GL20.glGetUniformLocation(programId, "maxShapeTileScale");
                shapeTileScalesUniform = GL20.glGetUniformLocation(programId, "shapeTileScales");
                depthTileSizeUniform = GL20.glGetUniformLocation(programId, "depthTileSize");
                hasDepthTilesUniform = GL20.glGetUniformLocation(programId, "hasDepthTiles");
                hasTranslucentDepthUniform = GL20.glGetUniformLocation(programId, "hasTranslucentDepth");
                turbulenceStrengthUniform = GL20.glGetUniformLocation(programId, "turbulenceStrength");
                invTurbPrimaryTileUniform = GL20.glGetUniformLocation(programId, "invTurbPrimaryTile");
                turbEyeUv1Uniform = GL20.glGetUniformLocation(programId, "turbEyeUv1");
                hasSnowFieldUniform = GL20.glGetUniformLocation(programId, "hasSnowField");
                fieldMaskUniform = GL20.glGetUniformLocation(programId, "fieldMask");
                shownMinUniform = GL20.glGetUniformLocation(programId, "shownMin");
                shownMaxUniform = GL20.glGetUniformLocation(programId, "shownMax");
                fieldFadeUniform = GL20.glGetUniformLocation(programId, "fieldFade");
                invBytesPerBlockUniform = GL20.glGetUniformLocation(programId, "invBytesPerBlock");
                hasFarHeightsUniform = GL20.glGetUniformLocation(programId, "hasFarHeights");
                hasNoLeavesHeightsUniform = GL20.glGetUniformLocation(programId, "hasNoLeavesHeights");
                columnCountUniform = GL20.glGetUniformLocation(programId, "columnCount");
                rowCountUniform = GL20.glGetUniformLocation(programId, "rowCount");
                sliceCountUniform = GL20.glGetUniformLocation(programId, "sliceCount");
                rangeDistanceUniform = GL20.glGetUniformLocation(programId, "rangeDistance");
                divisorUniform = GL20.glGetUniformLocation(programId, "divisor");
                hasLeeMapUniform = GL20.glGetUniformLocation(programId, "hasLeeMap");
                hasCavityMapUniform = GL20.glGetUniformLocation(programId, "hasCavityMap");
                cavityMinUniform = GL20.glGetUniformLocation(programId, "cavityMin");
                cavityBrakeLengthUniform = GL20.glGetUniformLocation(programId, "cavityBrakeLength");
                cavitySwirlUniform = GL20.glGetUniformLocation(programId, "cavitySwirl");
                cavityDowndraftUniform = GL20.glGetUniformLocation(programId, "cavityDowndraft");
                cameraFromLeeAnchorUniform = GL20.glGetUniformLocation(programId, "cameraFromLeeAnchor");
                cameraFromSmoothMinUniform = GL20.glGetUniformLocation(programId, "cameraFromSmoothMin");
                leeWindDirectionUniform = GL20.glGetUniformLocation(programId, "leeWindDirection");
                leeFallSpeedUniform = GL20.glGetUniformLocation(programId, "leeFallSpeed");
                leeBandUniform = GL20.glGetUniformLocation(programId, "leeBand");
                farHeightsMinUniform = GL20.glGetUniformLocation(programId, "farHeightsMin");
                return;
            }
            GL20.glUseProgram(programId);
        }

        private void setUniforms(RenderTarget mainTarget, WeatherLaw law, double halfSide, double edgeFade,
                double maxRange, int activeShellCount, double flutterRadius, double flutterTime, double windVelX,
                double windVelZ, double baseFallSpeed, double baseFlakeSize, double shutterSeconds,
                float pixelsPerBlock, Vec3 camera, int blockX, int blockY, int blockZ, double turbulenceStrength,
                double turbulenceScale, float[] eyeUv1, @Nullable SnowField snowField, boolean hasSnowField,
                @Nullable FarHeights farHeights, boolean hasFarHeights, boolean hasNoLeavesHeights, boolean leeActive,
                boolean cavityActive, double flakeWindSpeed, boolean useDepthTiles, boolean hasTranslucentDepth) {
            farShellFloatBuffer.clear();
            for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                farShellFloatBuffer.put(shell, (float) farShellLods[shell].cellSize);
            }
            farShellFloatBuffer.rewind();
            GL20.glUniform1fv(shellCellSizesUniform, farShellFloatBuffer);

            farBaseCellIdBuffer.rewind();
            GL20.glUniform3iv(shellBaseCellIdsUniform, farBaseCellIdBuffer);
            farGridOriginBuffer.rewind();
            GL20.glUniform3fv(shellGridOriginOffsetsUniform, farGridOriginBuffer);
            farVerticalBaseCellIdBuffer.rewind();
            GL20.glUniform3iv(shellVerticalBaseCellIdsUniform, farVerticalBaseCellIdBuffer);
            farVerticalGridOriginBuffer.rewind();
            GL20.glUniform3fv(shellVerticalGridOriginOffsetsUniform, farVerticalGridOriginBuffer);

            farShellFloatBuffer.clear();
            for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                farShellFloatBuffer.put(shell, (float) farShellLods[shell].flakesPerCell);
            }
            farShellFloatBuffer.rewind();
            GL20.glUniform1fv(shellFlakesPerCellUniform, farShellFloatBuffer);

            farShellFloatBuffer.clear();
            for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                farShellFloatBuffer.put(shell, (float) farShellLods[shell].radiusScale);
            }
            farShellFloatBuffer.rewind();
            GL20.glUniform1fv(shellRadiusScalesUniform, farShellFloatBuffer);

            farShellFloatBuffer.clear();
            for (int shell = 0; shell < SnowFarField.SHELL_COUNT; shell++) {
                farShellFloatBuffer.put(shell, (float) farShellLods[shell].clusterEnergy);
            }
            farShellFloatBuffer.rewind();
            GL20.glUniform1fv(shellClusterEnergiesUniform, farShellFloatBuffer);

            GL20.glUniform1f(halfSideUniform, (float) halfSide);
            GL20.glUniform1f(edgeFadeUniform, (float) edgeFade);
            GL20.glUniform1f(maxRangeUniform, (float) maxRange);
            GL20.glUniform1i(activeShellCountUniform, activeShellCount);
            GL20.glUniform1f(flutterRadiusUniform, (float) flutterRadius);
            GL20.glUniform1f(flutterTimeUniform, (float) flutterTime);
            GL20.glUniform2f(windVelocityUniform, (float) windVelX, (float) windVelZ);
            GL20.glUniform1f(baseFallSpeedUniform, (float) baseFallSpeed);

            crystalWeightsBuffer.clear();
            for (int category = 0; category < SHAPE_CATEGORIES.length; category++) {
                crystalWeightsBuffer.put(category, (float) law.crystalWeight(SHAPE_CATEGORIES[category]));
            }
            crystalWeightsBuffer.rewind();
            GL20.glUniform1fv(crystalWeightsUniform, crystalWeightsBuffer);

            GL20.glUniform1f(baseFlakeSizeUniform, (float) baseFlakeSize);
            GL20.glUniform1f(shutterSecondsUniform, (float) shutterSeconds);
            GL20.glUniform1f(flakeBrightnessUniform, (float) SkySetting.SNOW_FLAKE_BRIGHTNESS.get());
            GL20.glUniform3f(snowColorUniform, WeatherFogRenderer.snowColor(0), WeatherFogRenderer.snowColor(1),
                    WeatherFogRenderer.snowColor(2));
            GL20.glUniform1f(eyeExtinctionUniform, (float) WeatherFogRenderer.eyeExtinction());
            GL20.glUniform1f(heightScaleUniform, (float) WeatherFogRenderer.heightScale());
            GL20.glUniform3f(fogEyeUniform, WeatherFogRenderer.eyeOffset(0), WeatherFogRenderer.eyeOffset(1),
                    WeatherFogRenderer.eyeOffset(2));
            GL20.glUniform3i(cameraBlockUniform, blockX, blockY, blockZ);
            GL20.glUniform3f(cameraFractionUniform, (float) (camera.x - blockX), (float) (camera.y - blockY),
                    (float) (camera.z - blockZ));
            viewProjection.get(matrixBuffer);
            GL20.glUniformMatrix4fv(viewProjectionUniform, false, matrixBuffer);
            GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            GL20.glUniform1f(pixelsPerBlockUniform, pixelsPerBlock);
            GL20.glUniform4f(frustumPlaneScalesUniform, frustumPlaneScales[0], frustumPlaneScales[1],
                    frustumPlaneScales[2], frustumPlaneScales[3]);
            GL20.glUniform1f(maxShapeTileScaleUniform, FlakeShapeTexture.maxTileScale());
            GL20.glUniform1fv(shapeTileScalesUniform, FlakeShapeTexture.tileScales());
            GL20.glUniform2i(depthTileSizeUniform, depthTileWidth, depthTileHeight);
            GL20.glUniform1i(hasDepthTilesUniform, useDepthTiles ? 1 : 0);
            GL20.glUniform1i(hasTranslucentDepthUniform, hasTranslucentDepth ? 1 : 0);

            GL20.glUniform1f(turbulenceStrengthUniform, (float) turbulenceStrength);
            GL20.glUniform1f(invTurbPrimaryTileUniform,
                    (float) (1.0 / (SnowTurbulence.PRIMARY_TILE_BLOCKS * turbulenceScale)));
            GL20.glUniform3f(turbEyeUv1Uniform, eyeUv1[0], eyeUv1[1], eyeUv1[2]);

            GL20.glUniform1i(hasSnowFieldUniform, hasSnowField ? 1 : 0);
            GL20.glUniform1i(fieldMaskUniform, hasSnowField && snowField != null ? snowField.size() - 1 : 0);
            if (hasSnowField) {
                GL20.glUniform3i(shownMinUniform, SnowFieldTextures.shownMinX(), SnowFieldTextures.shownMinY(),
                        SnowFieldTextures.shownMinZ());
                GL20.glUniform3i(shownMaxUniform, SnowFieldTextures.shownMaxX(), SnowFieldTextures.shownMaxY(),
                        SnowFieldTextures.shownMaxZ());
            }
            GL20.glUniform1f(fieldFadeUniform, (float) WeatherFogRenderer.fieldFade());
            double clampedDecay = SnowFarField.clampDecayLength(WeatherFogRenderer.decayLength());
            GL20.glUniform1f(invBytesPerBlockUniform, (float) (1.0 / (8.0 * clampedDecay)));
            GL20.glUniform1i(hasFarHeightsUniform, hasFarHeights ? 1 : 0);
            GL20.glUniform1i(hasNoLeavesHeightsUniform, hasNoLeavesHeights ? 1 : 0);

            GL20.glUniform1i(columnCountUniform, WeatherFogRenderer.froxelColumnCount());
            GL20.glUniform1i(rowCountUniform, WeatherFogRenderer.froxelRowCount());
            GL20.glUniform1i(sliceCountUniform, WeatherFogRenderer.froxelSliceCount());
            GL20.glUniform1f(rangeDistanceUniform, (float) WeatherFogRenderer.froxelRangeDistance());
            GL20.glUniform1i(divisorUniform, WeatherFogRenderer.froxelDivisor());

            GL20.glUniform1i(hasLeeMapUniform, leeActive ? 1 : 0);
            GL20.glUniform1i(hasCavityMapUniform, cavityActive ? 1 : 0);
            GL20.glUniform1f(cavityBrakeLengthUniform, (float) SkySetting.SNOW_CAVITY_BRAKE_LENGTH.get());
            GL20.glUniform1f(cavitySwirlUniform, (float) SkySetting.SNOW_CAVITY_SWIRL.get());
            GL20.glUniform1f(cavityDowndraftUniform, (float) SkySetting.SNOW_CAVITY_DOWNDRAFT.get());
            if (cavityActive) {
                GL20.glUniform2i(cavityMinUniform, FogCavityMap.publishedMinX(), FogCavityMap.publishedMinZ());
            }
            if ((leeActive || cavityActive || hasNoLeavesHeights || hasFarHeights) && farHeights != null) {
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
                GL20.glUniform1f(leeFallSpeedUniform,
                        (float) SnowLee.leeFallSpeed(SnowLeeMap.publishedSlope(), flakeWindSpeed));
                GL20.glUniform1f(leeBandUniform, (float) SkySetting.SNOW_LEE_BAND.get());
            }
        }
    }

    /**
     * OpenGL 4.3+ indirect draw program (snow_far_draw_indirect.glsl): vertex + fragment stages only (zero geometry
     * shader), specialized for pure-dot vs shaped-clump flakes and foreground vs behind-translucent passes.
     */
    private static final class FarIndirectDrawProgram {
        private final boolean shaped;
        private final boolean behind;
        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader vertex;
        @Nullable
        private Shader fragment;
        private int screenSizeUniform;
        private int shapeTileScalesUniform;

        private FarIndirectDrawProgram(boolean shaped, boolean behind) {
            this.shaped = shaped;
            this.behind = behind;
        }

        private void use() {
            Shader newVertex;
            Shader newFragment;
            if (shaped) {
                newVertex = behind ? FHShaders.getSnowFarDrawShapeBehindVertex() : FHShaders.getSnowFarDrawShapeVertex();
                newFragment = behind ? FHShaders.getSnowFarDrawShapeBehindFragment()
                        : FHShaders.getSnowFarDrawShapeFragment();
            } else {
                newVertex = behind ? FHShaders.getSnowFarDrawDotBehindVertex() : FHShaders.getSnowFarDrawDotVertex();
                newFragment = behind ? FHShaders.getSnowFarDrawDotBehindFragment()
                        : FHShaders.getSnowFarDrawDotFragment();
            }
            if (program == null || vertex != newVertex || fragment != newFragment) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                try {
                    created.attach(newVertex).attach(newFragment);
                    created.linkProgram();
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                vertex = newVertex;
                fragment = newFragment;
                program.use();
                int programId = program.programId;
                screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
                if (shaped) {
                    GL20.glUniform1i(GL20.glGetUniformLocation(programId, "flakeShapes"), FLAKE_SHAPES_UNIT);
                    shapeTileScalesUniform = GL20.glGetUniformLocation(programId, "shapeTileScales");
                }
                if (behind) {
                    GL20.glUniform1i(GL20.glGetUniformLocation(programId, "translucentDepth"), TRANSLUCENT_DEPTH_UNIT);
                }
                return;
            }
            GL20.glUseProgram(program.programId);
        }

        private void setUniforms(RenderTarget mainTarget) {
            GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            if (shaped) {
                GL20.glUniform1fv(shapeTileScalesUniform, FlakeShapeTexture.tileScales());
            }
        }
    }

    /**
     * OpenGL 4.3+ single-pass motion compute program (snow_flake_update.comp): updates near flake states, velocities
     * and splats in place across nearStateSoaBuffer.
     */
    private static final class NearComputeUpdateProgram {
        private int programId;
        @Nullable
        private FHShaders.ComputeShader computeShader;
        private int fillStateUniform;
        private int stepSecondsUniform;
        private int windVelocityUniform;
        private int baseFallSpeedUniform;
        private int inertiaScaleUniform;
        private int turbulenceStrengthUniform;
        private int turbulenceScaleUniform;
        private int turbEyeUv1Uniform;
        private int turbEyeUv2Uniform;
        private int boxSideUniform;
        private int flutterRadiusUniform;
        private int previousCameraInBoxUniform;
        private int cameraInBoxUniform;
        private int cameraStepUniform;
        private int cameraFromSplatOriginUniform;
        private int collidesUniform;
        private int cameraBlockUniform;
        private int cameraFractionUniform;
        private int volumeCornerUniform;
        private int leafPorosityUniform;
        private int splatSecondsUniform;
        private int frameCounterUniform;
        private int crystalWeightsUniform;
        private int activeCapacityUniform;
        private int blowingGrainStartUniform;
        private int blowingHeightScaleUniform;
        private int hasNoLeavesHeightsUniform;
        private int hasLeeMapUniform;
        private int hasCavityMapUniform;
        private int cavityMinUniform;
        private int cavityBrakeLengthUniform;
        private int cavitySwirlUniform;
        private int cavityDowndraftUniform;
        private int cameraFromLeeAnchorUniform;
        private int cameraFromSmoothMinUniform;
        private int leeWindDirectionUniform;
        private int leeFallSpeedUniform;
        private int leeBandUniform;
        private int farHeightsMinUniform;
        private int hasSnowFieldUniform;
        private int fieldMaskUniform;
        private int shownMinUniform;
        private int shownMaxUniform;
        private int highestSurfaceUniform;
        private int fogEyeUniform;
        private int fogEyeFractionUniform;
        private int hasShareVolumeUniform;

        private void use() {
            FHShaders.ComputeShader newShader = FHShaders.getSnowNearComputeUpdate();
            if (programId == 0 || computeShader != newShader) {
                if (programId != 0) {
                    GL20.glDeleteProgram(programId);
                    programId = 0;
                }
                int created = linkComputeProgram(newShader.shaderId());
                programId = created;
                computeShader = newShader;
                GL20.glUseProgram(programId);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "turbulenceField"), TURBULENCE_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shapeVolume"), SHAPE_VOLUME_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shapeRows"), SHAPE_ROWS_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "leeMap"), LEE_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "noLeavesHeights"), NO_LEAVES_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "smoothHeights"), SMOOTH_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cavityMap"), CAVITY_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "snowField"), SNOW_FIELD_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shareVolume"), MOTION_SHARE_VOLUME_UNIT);
                GL20.glUniform3i(GL20.glGetUniformLocation(programId, "shareLayout"), FogShareVolume.SIDE,
                        FogShareVolume.ORIGIN, FogShareVolume.TILES_ACROSS);
                crystalWeightsBuffer.clear();
                for (int category = 0; category < SnowFlakes.CATEGORY_COUNT; category++) {
                    crystalWeightsBuffer.put(category, (float) SnowCrystalMix.typeFallShare(category));
                }
                crystalWeightsBuffer.rewind();
                GL20.glUniform1fv(GL20.glGetUniformLocation(programId, "typeFallShares"), crystalWeightsBuffer);
                crystalWeightsBuffer.clear();
                for (int category = 0; category < SnowFlakes.CATEGORY_COUNT; category++) {
                    crystalWeightsBuffer.put(category, (float) SnowCrystalMix.typeResponseSeconds(category));
                }
                crystalWeightsBuffer.rewind();
                GL20.glUniform1fv(GL20.glGetUniformLocation(programId, "typeResponseSeconds"), crystalWeightsBuffer);
                fillStateUniform = GL20.glGetUniformLocation(programId, "fillState");
                stepSecondsUniform = GL20.glGetUniformLocation(programId, "stepSeconds");
                windVelocityUniform = GL20.glGetUniformLocation(programId, "windVelocity");
                baseFallSpeedUniform = GL20.glGetUniformLocation(programId, "baseFallSpeed");
                inertiaScaleUniform = GL20.glGetUniformLocation(programId, "inertiaScale");
                turbulenceStrengthUniform = GL20.glGetUniformLocation(programId, "turbulenceStrength");
                turbulenceScaleUniform = GL20.glGetUniformLocation(programId, "turbulenceScale");
                turbEyeUv1Uniform = GL20.glGetUniformLocation(programId, "turbEyeUv1");
                turbEyeUv2Uniform = GL20.glGetUniformLocation(programId, "turbEyeUv2");
                boxSideUniform = GL20.glGetUniformLocation(programId, "boxSide");
                flutterRadiusUniform = GL20.glGetUniformLocation(programId, "flutterRadius");
                previousCameraInBoxUniform = GL20.glGetUniformLocation(programId, "previousCameraInBox");
                cameraInBoxUniform = GL20.glGetUniformLocation(programId, "cameraInBox");
                cameraStepUniform = GL20.glGetUniformLocation(programId, "cameraStep");
                cameraFromSplatOriginUniform = GL20.glGetUniformLocation(programId, "cameraFromSplatOrigin");
                collidesUniform = GL20.glGetUniformLocation(programId, "collides");
                cameraBlockUniform = GL20.glGetUniformLocation(programId, "cameraBlock");
                cameraFractionUniform = GL20.glGetUniformLocation(programId, "cameraFraction");
                volumeCornerUniform = GL20.glGetUniformLocation(programId, "volumeCorner");
                leafPorosityUniform = GL20.glGetUniformLocation(programId, "leafPorosity");
                splatSecondsUniform = GL20.glGetUniformLocation(programId, "splatSeconds");
                frameCounterUniform = GL20.glGetUniformLocation(programId, "frameCounter");
                crystalWeightsUniform = GL20.glGetUniformLocation(programId, "crystalWeights");
                activeCapacityUniform = GL20.glGetUniformLocation(programId, "activeCapacity");
                blowingGrainStartUniform = GL20.glGetUniformLocation(programId, "blowingGrainStart");
                blowingHeightScaleUniform = GL20.glGetUniformLocation(programId, "blowingHeightScale");
                hasNoLeavesHeightsUniform = GL20.glGetUniformLocation(programId, "hasNoLeavesHeights");
                hasLeeMapUniform = GL20.glGetUniformLocation(programId, "hasLeeMap");
                hasCavityMapUniform = GL20.glGetUniformLocation(programId, "hasCavityMap");
                cavityMinUniform = GL20.glGetUniformLocation(programId, "cavityMin");
                cavityBrakeLengthUniform = GL20.glGetUniformLocation(programId, "cavityBrakeLength");
                cavitySwirlUniform = GL20.glGetUniformLocation(programId, "cavitySwirl");
                cavityDowndraftUniform = GL20.glGetUniformLocation(programId, "cavityDowndraft");
                cameraFromLeeAnchorUniform = GL20.glGetUniformLocation(programId, "cameraFromLeeAnchor");
                cameraFromSmoothMinUniform = GL20.glGetUniformLocation(programId, "cameraFromSmoothMin");
                leeWindDirectionUniform = GL20.glGetUniformLocation(programId, "leeWindDirection");
                leeFallSpeedUniform = GL20.glGetUniformLocation(programId, "leeFallSpeed");
                leeBandUniform = GL20.glGetUniformLocation(programId, "leeBand");
                farHeightsMinUniform = GL20.glGetUniformLocation(programId, "farHeightsMin");
                hasSnowFieldUniform = GL20.glGetUniformLocation(programId, "hasSnowField");
                fieldMaskUniform = GL20.glGetUniformLocation(programId, "fieldMask");
                shownMinUniform = GL20.glGetUniformLocation(programId, "shownMin");
                shownMaxUniform = GL20.glGetUniformLocation(programId, "shownMax");
                highestSurfaceUniform = GL20.glGetUniformLocation(programId, "highestSurface");
                fogEyeUniform = GL20.glGetUniformLocation(programId, "fogEye");
                fogEyeFractionUniform = GL20.glGetUniformLocation(programId, "fogEyeFraction");
                hasShareVolumeUniform = GL20.glGetUniformLocation(programId, "hasShareVolume");
                return;
            }
            GL20.glUseProgram(programId);
        }

        private void setUniforms(WeatherLaw law, boolean fill, double stepSeconds, double windDirection,
                double flakeWindSpeed, double baseFallSpeed, double inertiaScale, double turbulenceStrength,
                double turbulenceScale, float[] eyeUv1, float[] eyeUv2, int activeCapacity, int blowingGrainStart,
                double blowingHeightScale, boolean hasNoLeavesHeights, boolean hasShareVolume, double boxSide,
                Vec3 camera, int blockX, int blockY, int blockZ, @Nullable SnowShapeVolume volume,
                @Nullable SnowField snowField, boolean hasSnowField, float highestSurface,
                @Nullable FarHeights farHeights, boolean leeActive, boolean cavityActive, int frameCounter) {
            GL20.glUniform1i(fillStateUniform, fill ? 1 : 0);
            GL20.glUniform1f(stepSecondsUniform, (float) stepSeconds);
            GL20.glUniform2f(windVelocityUniform, (float) (flakeWindSpeed * Math.cos(windDirection)),
                    (float) (flakeWindSpeed * Math.sin(windDirection)));
            GL20.glUniform1f(baseFallSpeedUniform, (float) baseFallSpeed);
            GL20.glUniform1f(inertiaScaleUniform, (float) inertiaScale);
            GL20.glUniform1f(turbulenceStrengthUniform, (float) turbulenceStrength);
            GL20.glUniform1f(turbulenceScaleUniform, (float) turbulenceScale);
            GL20.glUniform3f(turbEyeUv1Uniform, eyeUv1[0], eyeUv1[1], eyeUv1[2]);
            GL20.glUniform3f(turbEyeUv2Uniform, eyeUv2[0], eyeUv2[1], eyeUv2[2]);
            GL20.glUniform1i(activeCapacityUniform, activeCapacity);
            GL20.glUniform1i(blowingGrainStartUniform, blowingGrainStart);
            GL20.glUniform1f(blowingHeightScaleUniform, (float) blowingHeightScale);
            GL20.glUniform1i(hasNoLeavesHeightsUniform, hasNoLeavesHeights ? 1 : 0);
            GL20.glUniform1f(boxSideUniform, (float) boxSide);
            GL20.glUniform1f(flutterRadiusUniform, (float) SkySetting.SNOW_FLUTTER.get());
            GL20.glUniform3f(previousCameraInBoxUniform, (float) SnowFlakes.wrap(lastUpdateCameraX, boxSide),
                    (float) SnowFlakes.wrap(lastUpdateCameraY, boxSide),
                    (float) SnowFlakes.wrap(lastUpdateCameraZ, boxSide));
            GL20.glUniform3f(cameraInBoxUniform, (float) SnowFlakes.wrap(camera.x, boxSide),
                    (float) SnowFlakes.wrap(camera.y, boxSide), (float) SnowFlakes.wrap(camera.z, boxSide));
            GL20.glUniform3f(cameraStepUniform, (float) (camera.x - lastUpdateCameraX),
                    (float) (camera.y - lastUpdateCameraY), (float) (camera.z - lastUpdateCameraZ));
            GL20.glUniform3f(cameraFromSplatOriginUniform, (float) (camera.x - splatOriginX),
                    (float) (camera.y - splatOriginY), (float) (camera.z - splatOriginZ));
            GL20.glUniform1i(collidesUniform, volume != null ? 1 : 0);
            GL20.glUniform3i(cameraBlockUniform, blockX, blockY, blockZ);
            GL20.glUniform3f(cameraFractionUniform, (float) (camera.x - blockX), (float) (camera.y - blockY),
                    (float) (camera.z - blockZ));
            if (volume != null) {
                GL20.glUniform3i(volumeCornerUniform, volume.originX() - blockX, volume.originY() - blockY,
                        volume.originZ() - blockZ);
            }
            GL20.glUniform1i(hasSnowFieldUniform, hasSnowField ? 1 : 0);
            GL20.glUniform1i(fieldMaskUniform, hasSnowField && snowField != null ? snowField.size() - 1 : 0);
            if (hasSnowField) {
                GL20.glUniform3i(shownMinUniform, SnowFieldTextures.shownMinX(), SnowFieldTextures.shownMinY(),
                        SnowFieldTextures.shownMinZ());
                GL20.glUniform3i(shownMaxUniform, SnowFieldTextures.shownMaxX(), SnowFieldTextures.shownMaxY(),
                        SnowFieldTextures.shownMaxZ());
            }
            GL20.glUniform1f(highestSurfaceUniform, highestSurface);
            GL20.glUniform3f(fogEyeUniform, WeatherFogRenderer.eyeOffset(0), WeatherFogRenderer.eyeOffset(1),
                    WeatherFogRenderer.eyeOffset(2));
            GL20.glUniform3f(fogEyeFractionUniform, (float) WeatherFogRenderer.eyeFractionX(),
                    (float) WeatherFogRenderer.eyeFractionY(), (float) WeatherFogRenderer.eyeFractionZ());
            GL20.glUniform1i(hasShareVolumeUniform, hasShareVolume ? 1 : 0);
            GL20.glUniform1f(leafPorosityUniform, (float) SkySetting.FOG_LEAF_POROSITY.get());
            GL20.glUniform1f(splatSecondsUniform, (float) SkySetting.SNOW_SPLAT_SECONDS.get());
            GL20.glUniform1i(frameCounterUniform, frameCounter);
            crystalWeightsBuffer.clear();
            for (int category = 0; category < SHAPE_CATEGORIES.length; category++) {
                crystalWeightsBuffer.put(category, (float) law.crystalWeight(SHAPE_CATEGORIES[category]));
            }
            crystalWeightsBuffer.rewind();
            GL20.glUniform1fv(crystalWeightsUniform, crystalWeightsBuffer);
            GL20.glUniform1i(hasLeeMapUniform, leeActive ? 1 : 0);
            GL20.glUniform1i(hasCavityMapUniform, cavityActive ? 1 : 0);
            GL20.glUniform1f(cavityBrakeLengthUniform, (float) SkySetting.SNOW_CAVITY_BRAKE_LENGTH.get());
            GL20.glUniform1f(cavitySwirlUniform, (float) SkySetting.SNOW_CAVITY_SWIRL.get());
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
                GL20.glUniform1f(leeFallSpeedUniform,
                        (float) SnowLee.leeFallSpeed(SnowLeeMap.publishedSlope(), flakeWindSpeed));
                GL20.glUniform1f(leeBandUniform, (float) SkySetting.SNOW_LEE_BAND.get());
            }
        }
    }

    /**
     * OpenGL 4.3+ fused look and compaction compute program (snow_flake_look.comp): evaluates near flake and splat
     * visibility, shading and projection, then compacts surviving records into nearDots, nearShapes, nearSplats,
     * behind-translucent index partitions and DrawArraysIndirectCommands.
     */
    private static final class NearComputeLookProgram {
        private final LampLightBinding lamps = new LampLightBinding(FIRST_LAMP_UNIT, SnowFlakes.LOOK_LAMP_CASCADES);
        private int programId;
        @Nullable
        private FHShaders.ComputeShader computeShader;
        private int hasLampFroxelsUniform;
        private int lampLiftMaxUniform;
        private int lampFroxelBoundsUniform;
        private int lampFroxelActiveSlicesUniform;
        private int boxSideUniform;
        private int boxFadeWidthUniform;
        private int flutterRadiusUniform;
        private int cameraInBoxUniform;
        private int cameraFromSplatOriginUniform;
        private int cameraBlockUniform;
        private int cameraFractionUniform;
        private int splatSecondsUniform;
        private int viewProjectionUniform;
        private int screenSizeUniform;
        private int pixelsPerBlockUniform;
        private int frustumPlaneScalesUniform;
        private int maxShapeReachUniform;
        private int shapeTileScalesUniform;
        private int depthTileSizeUniform;
        private int hasDepthTilesUniform;
        private int hasTranslucentDepthUniform;
        private int activeCapacityUniform;
        private int fallingInstancesUniform;
        private int drawnCountUniform;
        private int blowingGrainStartUniform;
        private int blowingDrawnCountUniform;
        private int blowingGrainSizeUniform;
        private int blowingHeightScaleUniform;
        private int hasNoLeavesHeightsUniform;
        private int collidesUniform;
        private int baseFlakeSizeUniform;
        private int splatFlakeSizeUniform;
        private int shutterSecondsUniform;
        private int flakeBrightnessUniform;
        private int snowColorUniform;
        private int eyeExtinctionUniform;
        private int heightScaleUniform;
        private int fogEyeUniform;
        private int fogEyeFractionUniform;
        private int hasShareVolumeUniform;
        private int columnCountUniform;
        private int rowCountUniform;
        private int sliceCountUniform;
        private int rangeDistanceUniform;
        private int divisorUniform;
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

        private void use() {
            FHShaders.ComputeShader newShader = FHShaders.getSnowNearComputeLook();
            if (programId == 0 || computeShader != newShader) {
                if (programId != 0) {
                    GL20.glDeleteProgram(programId);
                    programId = 0;
                }
                int created = linkComputeProgram(newShader.shaderId());
                programId = created;
                computeShader = newShader;
                GL20.glUseProgram(programId);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "excesses"), EXCESS_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "shareVolume"), SHARE_VOLUME_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "depthTiles"), LOOK_DEPTH_TILES_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "leeMap"), LEE_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "noLeavesHeights"), NO_LEAVES_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "smoothHeights"), SMOOTH_HEIGHT_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "cavityMap"), CAVITY_MAP_UNIT);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "lampLightmap"), LIGHTMAP_UNIT);
                lamps.locate(programId);
                GL20.glUniform1i(GL20.glGetUniformLocation(programId, "lampFroxels"), LOOK_LAMP_FROXELS_UNIT);
                hasLampFroxelsUniform = GL20.glGetUniformLocation(programId, "hasLampFroxels");
                lampLiftMaxUniform = GL20.glGetUniformLocation(programId, "lampLiftMax");
                lampFroxelBoundsUniform = GL20.glGetUniformLocation(programId, "lampFroxelBounds");
                lampFroxelActiveSlicesUniform = GL20.glGetUniformLocation(programId, "lampFroxelActiveSlices");
                GL20.glUniform3i(GL20.glGetUniformLocation(programId, "shareLayout"), FogShareVolume.SIDE,
                        FogShareVolume.ORIGIN, FogShareVolume.TILES_ACROSS);
                crystalWeightsBuffer.clear();
                for (int category = 0; category < SnowFlakes.CATEGORY_COUNT; category++) {
                    crystalWeightsBuffer.put(category, (float) SnowCrystalMix.typeSizeShare(category));
                }
                crystalWeightsBuffer.rewind();
                GL20.glUniform1fv(GL20.glGetUniformLocation(programId, "typeSizeShares"), crystalWeightsBuffer);
                boxSideUniform = GL20.glGetUniformLocation(programId, "boxSide");
                boxFadeWidthUniform = GL20.glGetUniformLocation(programId, "boxFadeWidth");
                flutterRadiusUniform = GL20.glGetUniformLocation(programId, "flutterRadius");
                cameraInBoxUniform = GL20.glGetUniformLocation(programId, "cameraInBox");
                cameraFromSplatOriginUniform = GL20.glGetUniformLocation(programId, "cameraFromSplatOrigin");
                cameraBlockUniform = GL20.glGetUniformLocation(programId, "cameraBlock");
                cameraFractionUniform = GL20.glGetUniformLocation(programId, "cameraFraction");
                splatSecondsUniform = GL20.glGetUniformLocation(programId, "splatSeconds");
                viewProjectionUniform = GL20.glGetUniformLocation(programId, "viewProjection");
                screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
                pixelsPerBlockUniform = GL20.glGetUniformLocation(programId, "pixelsPerBlock");
                frustumPlaneScalesUniform = GL20.glGetUniformLocation(programId, "frustumPlaneScales");
                maxShapeReachUniform = GL20.glGetUniformLocation(programId, "maxShapeReach");
                shapeTileScalesUniform = GL20.glGetUniformLocation(programId, "shapeTileScales");
                depthTileSizeUniform = GL20.glGetUniformLocation(programId, "depthTileSize");
                hasDepthTilesUniform = GL20.glGetUniformLocation(programId, "hasDepthTiles");
                hasTranslucentDepthUniform = GL20.glGetUniformLocation(programId, "hasTranslucentDepth");
                activeCapacityUniform = GL20.glGetUniformLocation(programId, "activeCapacity");
                fallingInstancesUniform = GL20.glGetUniformLocation(programId, "fallingInstances");
                drawnCountUniform = GL20.glGetUniformLocation(programId, "drawnCount");
                blowingGrainStartUniform = GL20.glGetUniformLocation(programId, "blowingGrainStart");
                blowingDrawnCountUniform = GL20.glGetUniformLocation(programId, "blowingDrawnCount");
                blowingGrainSizeUniform = GL20.glGetUniformLocation(programId, "blowingGrainSize");
                blowingHeightScaleUniform = GL20.glGetUniformLocation(programId, "blowingHeightScale");
                hasNoLeavesHeightsUniform = GL20.glGetUniformLocation(programId, "hasNoLeavesHeights");
                collidesUniform = GL20.glGetUniformLocation(programId, "collides");
                baseFlakeSizeUniform = GL20.glGetUniformLocation(programId, "baseFlakeSize");
                splatFlakeSizeUniform = GL20.glGetUniformLocation(programId, "splatFlakeSize");
                shutterSecondsUniform = GL20.glGetUniformLocation(programId, "shutterSeconds");
                flakeBrightnessUniform = GL20.glGetUniformLocation(programId, "flakeBrightness");
                snowColorUniform = GL20.glGetUniformLocation(programId, "snowColor");
                eyeExtinctionUniform = GL20.glGetUniformLocation(programId, "eyeExtinction");
                heightScaleUniform = GL20.glGetUniformLocation(programId, "heightScale");
                fogEyeUniform = GL20.glGetUniformLocation(programId, "fogEye");
                fogEyeFractionUniform = GL20.glGetUniformLocation(programId, "fogEyeFraction");
                hasShareVolumeUniform = GL20.glGetUniformLocation(programId, "hasShareVolume");
                columnCountUniform = GL20.glGetUniformLocation(programId, "columnCount");
                rowCountUniform = GL20.glGetUniformLocation(programId, "rowCount");
                sliceCountUniform = GL20.glGetUniformLocation(programId, "sliceCount");
                rangeDistanceUniform = GL20.glGetUniformLocation(programId, "rangeDistance");
                divisorUniform = GL20.glGetUniformLocation(programId, "divisor");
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
                return;
            }
            GL20.glUseProgram(programId);
        }

        private void setUniforms(RenderTarget mainTarget, double boxSide, int activeCapacity, double baseFlakeSize,
                double splatFlakeSize, double drawnCount, int fallingInstances, int blowingGrainStart,
                double blowingDrawnCount, double blowingGrainSize, double blowingHeightScale,
                boolean hasNoLeavesHeights, boolean collides, float pixelsPerBlock, boolean hasShareVolume, Vec3 camera,
                int blockX, int blockY, int blockZ, @Nullable FarHeights farHeights, boolean leeActive,
                boolean cavityActive, boolean useDepthTiles, boolean hasTranslucentDepth) {
            GL20.glUniform1f(boxSideUniform, (float) boxSide);
            GL20.glUniform1f(boxFadeWidthUniform, (float) SnowFlakes.boxFadeWidth(boxSide, BOX_FADE_WIDTH));
            GL20.glUniform1f(flutterRadiusUniform, (float) SkySetting.SNOW_FLUTTER.get());
            GL20.glUniform3f(cameraInBoxUniform, (float) SnowFlakes.wrap(camera.x, boxSide),
                    (float) SnowFlakes.wrap(camera.y, boxSide), (float) SnowFlakes.wrap(camera.z, boxSide));
            GL20.glUniform3f(cameraFromSplatOriginUniform, (float) (camera.x - splatOriginX),
                    (float) (camera.y - splatOriginY), (float) (camera.z - splatOriginZ));
            GL20.glUniform3i(cameraBlockUniform, blockX, blockY, blockZ);
            GL20.glUniform3f(cameraFractionUniform, (float) (camera.x - blockX), (float) (camera.y - blockY),
                    (float) (camera.z - blockZ));
            GL20.glUniform1f(splatSecondsUniform, (float) SkySetting.SNOW_SPLAT_SECONDS.get());
            viewProjection.get(matrixBuffer);
            GL20.glUniformMatrix4fv(viewProjectionUniform, false, matrixBuffer);
            GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            GL20.glUniform1f(pixelsPerBlockUniform, pixelsPerBlock);
            GL20.glUniform4f(frustumPlaneScalesUniform, frustumPlaneScales[0], frustumPlaneScales[1],
                    frustumPlaneScales[2], frustumPlaneScales[3]);
            GL20.glUniform1f(maxShapeReachUniform, FlakeShapeTexture.maxTileScale());
            GL20.glUniform1fv(shapeTileScalesUniform, FlakeShapeTexture.tileScales());
            GL20.glUniform2i(depthTileSizeUniform, depthTileWidth, depthTileHeight);
            GL20.glUniform1i(hasDepthTilesUniform, useDepthTiles ? 1 : 0);
            GL20.glUniform1i(hasTranslucentDepthUniform, hasTranslucentDepth ? 1 : 0);
            GL20.glUniform1i(activeCapacityUniform, activeCapacity);
            GL20.glUniform1i(fallingInstancesUniform, fallingInstances);
            GL20.glUniform1f(drawnCountUniform, (float) drawnCount);
            GL20.glUniform1i(blowingGrainStartUniform, blowingGrainStart);
            GL20.glUniform1f(blowingDrawnCountUniform, (float) blowingDrawnCount);
            GL20.glUniform1f(blowingGrainSizeUniform, (float) blowingGrainSize);
            GL20.glUniform1f(blowingHeightScaleUniform, (float) blowingHeightScale);
            GL20.glUniform1i(hasNoLeavesHeightsUniform, hasNoLeavesHeights ? 1 : 0);
            GL20.glUniform1i(collidesUniform, collides ? 1 : 0);
            GL20.glUniform1f(baseFlakeSizeUniform, (float) baseFlakeSize);
            GL20.glUniform1f(splatFlakeSizeUniform, (float) splatFlakeSize);
            GL20.glUniform1f(shutterSecondsUniform, (float) SkySetting.SNOW_STREAK_SECONDS.get());
            GL20.glUniform1f(flakeBrightnessUniform, (float) SkySetting.SNOW_FLAKE_BRIGHTNESS.get());
            GL20.glUniform3f(snowColorUniform, WeatherFogRenderer.snowColor(0), WeatherFogRenderer.snowColor(1),
                    WeatherFogRenderer.snowColor(2));
            GL20.glUniform1f(eyeExtinctionUniform, (float) WeatherFogRenderer.eyeExtinction());
            GL20.glUniform1f(heightScaleUniform, (float) WeatherFogRenderer.heightScale());
            GL20.glUniform3f(fogEyeUniform, WeatherFogRenderer.eyeOffset(0), WeatherFogRenderer.eyeOffset(1),
                    WeatherFogRenderer.eyeOffset(2));
            GL20.glUniform3f(fogEyeFractionUniform, (float) WeatherFogRenderer.eyeFractionX(),
                    (float) WeatherFogRenderer.eyeFractionY(), (float) WeatherFogRenderer.eyeFractionZ());
            GL20.glUniform1i(hasShareVolumeUniform, hasShareVolume ? 1 : 0);
            GL20.glUniform1i(columnCountUniform, WeatherFogRenderer.froxelColumnCount());
            GL20.glUniform1i(rowCountUniform, WeatherFogRenderer.froxelRowCount());
            GL20.glUniform1i(sliceCountUniform, WeatherFogRenderer.froxelSliceCount());
            GL20.glUniform1f(rangeDistanceUniform, (float) WeatherFogRenderer.froxelRangeDistance());
            GL20.glUniform1i(divisorUniform, WeatherFogRenderer.froxelDivisor());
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

    /**
     * OpenGL 4.3+ indirect draw program (snow_flakes_draw_indirect.glsl): vertex + fragment stages only (zero geometry
     * shader), specialized for pure-dot flakes, shaped flakes or face-aligned splats and foreground vs
     * behind-translucent passes.
     */
    private static final class NearIndirectDrawProgram {
        private static final int KIND_DOT = 0;
        private static final int KIND_SHAPE = 1;
        private static final int KIND_SPLAT = 2;

        private final int kind;
        private final boolean behind;
        @Nullable
        private ShaderProgram program;
        @Nullable
        private Shader vertex;
        @Nullable
        private Shader fragment;
        private int screenSizeUniform;
        private int shapeTileScalesUniform;

        private NearIndirectDrawProgram(int kind, boolean behind) {
            this.kind = kind;
            this.behind = behind;
        }

        private void use() {
            Shader newVertex;
            Shader newFragment;
            if (kind == KIND_DOT) {
                newVertex = behind ? FHShaders.getSnowNearDrawDotBehindVertex() : FHShaders.getSnowNearDrawDotVertex();
                newFragment = behind ? FHShaders.getSnowNearDrawDotBehindFragment()
                        : FHShaders.getSnowNearDrawDotFragment();
            } else if (kind == KIND_SHAPE) {
                newVertex = behind ? FHShaders.getSnowNearDrawShapeBehindVertex()
                        : FHShaders.getSnowNearDrawShapeVertex();
                newFragment = behind ? FHShaders.getSnowNearDrawShapeBehindFragment()
                        : FHShaders.getSnowNearDrawShapeFragment();
            } else {
                newVertex = behind ? FHShaders.getSnowNearDrawSplatBehindVertex()
                        : FHShaders.getSnowNearDrawSplatVertex();
                newFragment = behind ? FHShaders.getSnowNearDrawSplatBehindFragment()
                        : FHShaders.getSnowNearDrawSplatFragment();
            }
            if (program == null || vertex != newVertex || fragment != newFragment) {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                ShaderProgram created = new ShaderProgram();
                try {
                    created.attach(newVertex).attach(newFragment);
                    created.linkProgram();
                } catch (RuntimeException exception) {
                    created.delete();
                    throw exception;
                }
                program = created;
                vertex = newVertex;
                fragment = newFragment;
                program.use();
                int programId = program.programId;
                if (kind == KIND_DOT || kind == KIND_SHAPE) {
                    screenSizeUniform = GL20.glGetUniformLocation(programId, "screenSize");
                }
                if (kind == KIND_SHAPE || kind == KIND_SPLAT) {
                    GL20.glUniform1i(GL20.glGetUniformLocation(programId, "flakeShapes"), FLAKE_SHAPES_UNIT);
                }
                if (kind == KIND_SPLAT) {
                    shapeTileScalesUniform = GL20.glGetUniformLocation(programId, "shapeTileScales");
                }
                if (behind) {
                    GL20.glUniform1i(GL20.glGetUniformLocation(programId, "translucentDepth"), TRANSLUCENT_DEPTH_UNIT);
                }
                return;
            }
            GL20.glUseProgram(program.programId);
        }

        private void setUniforms(RenderTarget mainTarget) {
            if (kind == KIND_DOT || kind == KIND_SHAPE) {
                GL20.glUniform2f(screenSizeUniform, (float) mainTarget.width, (float) mainTarget.height);
            }
            if (kind == KIND_SPLAT) {
                GL20.glUniform1fv(shapeTileScalesUniform, FlakeShapeTexture.tileScales());
            }
        }
    }
}
