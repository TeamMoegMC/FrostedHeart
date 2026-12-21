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

package com.teammoeg.frostedheart.content.climate;

import static com.teammoeg.frostedheart.content.climate.WorldTemperature.BlockTemperatureUse.SURROUNDINGS;

import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.content.climate.render.fog.ClientMockWeather;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Stateless two-phase wind-drift, structure-drift, and cohesion rules for surface snow accumulation and thawing.
 *
 * <p>Each pick slides up to {@link #WALK_STEPS} steps along the 8-neighborhood using a wind-aligned
 * phase field (seeded 2D fractal noise plus solid-obstacle lee and windward banking) and fill-ratio
 * structure-drift ceilings against tall walls and cliffs, then runs a cohesive polish over the connected
 * radius-{@link #POLISH_RADIUS} surface disk (including 1-block leeward eave spill under high overhangs).
 * All cross-chunk reads use {@code getChunkNow} so unloaded chunks are never forced, and reusable scratch
 * buffers keep warm picks allocation-free.</p>
 */
public final class SnowAccumulationRules {
    /** Maximum layer depth produced by open-field weather snow accumulation. */
    public static final int MAX_EXTRA_SNOW_LAYERS = 5;
    /** Maximum total stacked snow layer depth against tall structure walls and cliffs (two snow blocks). */
    public static final int MAX_STRUCTURE_SNOW_LAYERS = 16;
    /** Maximum extra drift depth (in layers) emitted by a straight tall wall before concave corner boosts. */
    public static final int STRUCTURE_MAX_EXTRA = 10;
    /** Horizontal taper slope (layers per block) for leeward structure drifts. */
    public static final double STRUCTURE_SLOPE = 2.0;
    /** Maximum horizontal search radius in blocks for structure wall emitters. */
    public static final int STRUCTURE_SEARCH_RADIUS = 6;
    /** Fixed prevailing wind angle in radians (~SSE) anchoring structure drift ceilings. */
    public static final double PREVAILING_WIND_RADIANS = 1.3;
    /** Maximum single-column slide steps in Phase 1. */
    public static final int WALK_STEPS = 8;
    /** Connected disk radius in blocks for Phase 2 cohesive polish. */
    public static final int POLISH_RADIUS = 2;
    /** Maximum vertical step between adjacent connected snow columns. */
    public static final int MAX_STEP_DELTA_Y = 1;
    /** Maximum vertical difference from the picked column's surface elevation. */
    public static final int MAX_TOTAL_DELTA_Y = 2;
    /** Maximum upwind obstacle lookback distance in blocks for lee snowdrifts. */
    public static final int LEE_MAX_DISTANCE = 12;
    /** Maximum downwind obstacle lookahead distance in blocks for windward banking. */
    public static final int BANK_MAX_DISTANCE = 2;
    /** Upper bound of the phase-wind lead in snow layers. */
    public static final double MAX_PHASE_LEAD = 2.2;
    /** Elevation penalty weight per vertical block difference. */
    public static final double ELEVATION_WEIGHT = 1.0;
    /** Weight of the 8-neighbor cohesion/exposure term in Phase 2 scoring. */
    public static final double COHESION_WEIGHT = 0.14;
    /** Upper block-light bound (exclusive) for extra snow accumulation. */
    public static final int EXTRA_SNOW_MAX_BLOCK_LIGHT = 10;
    /** Lower block-light bound (exclusive) for light-driven snow melting. */
    public static final int BLOCK_LIGHT_MELT_THRESHOLD = 11;
    /** Substrate temperature at or above which falling snow crystals melt on contact. */
    public static final double SNOW_SUBSTRATE_MELT_TEMP_C = 0.0;
    /** Top-face air conductance of a 1-layer snow sheet (matches snow_layer_1.json). */
    private static final double SNOW_SKIN_AIR_CONDUCTANCE_W_PER_K = 1.5;
    /** Bottom-face substrate conductance of a 1-layer snow sheet (matches snow_layer_1.json). */
    private static final double SNOW_SKIN_SUBSTRATE_CONDUCTANCE_W_PER_K = 0.15;
    /** Inverse probability per chunk tick of probing a column for ambient warm thaw. */
    public static final int AMBIENT_THAW_CHECK_INTERVAL = 4;
    /** Minimum acceptance probability at the melting threshold (combined with probe interval = 1/16 per tick). */
    public static final double AMBIENT_THAW_MIN_CHANCE = 0.25;
    /** Degrees Celsius above the melting point where scheduled ambient thaw reaches its full probe rate. */
    public static final double AMBIENT_THAW_FULL_RATE_DELTA_C = 15.0;

    private static final double SCORE_EPSILON = 1.0e-6;
    private static final long PHASE_NOISE_SEED_SALT = 0x5C0197L;
    private static final long STRUCTURE_NOISE_SEED_SALT = 0x7A11D8L;
    private static final double PREVAILING_WIND_X = Math.cos(PREVAILING_WIND_RADIANS);
    private static final double PREVAILING_WIND_Z = Math.sin(PREVAILING_WIND_RADIANS);
    private static final double EAVE_MIN_DRIFT_EXTRA = 0.75;
    private static final double EAVE_PHASE_LEAD = 1.8;
    private static final int POLISH_RADIUS_SQUARED = POLISH_RADIUS * POLISH_RADIUS;

    private static final int CHUNK_CACHE_RADIUS = 2;
    private static final int CHUNK_CACHE_SIDE = (CHUNK_CACHE_RADIUS * 2) + 1;
    private static final int CHUNK_CACHE_SIZE = CHUNK_CACHE_SIDE * CHUNK_CACHE_SIDE;

    private static final int SNOW_CACHE_RADIUS = WALK_STEPS + POLISH_RADIUS + 2;
    private static final int SNOW_CACHE_SIDE = (SNOW_CACHE_RADIUS * 2) + 1;
    private static final int SNOW_CACHE_SIZE = SNOW_CACHE_SIDE * SNOW_CACHE_SIDE;

    private static final int SHELTER_CACHE_RADIUS = SNOW_CACHE_RADIUS + LEE_MAX_DISTANCE + 2;
    private static final int SHELTER_CACHE_SIDE = (SHELTER_CACHE_RADIUS * 2) + 1;
    private static final int SHELTER_CACHE_SIZE = SHELTER_CACHE_SIDE * SHELTER_CACHE_SIDE;

    private static final int DISK_CAPACITY = 32;
    private static final int BIOME_BRICK_CACHE_SIZE = 8;
    private static final int BIOME_BRICK_CACHE_MASK = BIOME_BRICK_CACHE_SIZE - 1;

    private static final byte KIND_BLOCKED = 0;
    private static final byte KIND_BARE_SNOWABLE = 1;
    private static final byte KIND_SNOW = 2;

    private static final byte ELIGIBILITY_UNKNOWN = 0;
    private static final byte ELIGIBILITY_VALID = 1;
    private static final byte ELIGIBILITY_INVALID = -1;

    private static final int MODE_BASE_ACCUMULATE = 0;
    private static final int MODE_EXTRA_ACCUMULATE = 1;
    private static final int MODE_AMBIENT_THAW = 2;
    private static final int MODE_LIGHT_THAW = 3;

    private static final int[] CARDINAL_X = {1, 0, -1, 0};
    private static final int[] CARDINAL_Z = {0, 1, 0, -1};
    private static final int[] NEIGHBOR_8_X = {1, 0, -1, 0, 1, 1, -1, -1};
    private static final int[] NEIGHBOR_8_Z = {0, 1, 0, -1, 1, -1, 1, -1};
    private static final double[] NEIGHBOR_8_WEIGHT = {1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0};
    private static final double[] NEIGHBOR_8_WALL_WEIGHT = {0.6, 0.6, 0.6, 0.6, 0.35, 0.35, 0.35, 0.35};

    private static final int[] DRIFT_PROBE_OFFSET_X;
    private static final int[] DRIFT_PROBE_OFFSET_Z;
    private static final int[] STRUCTURE_EMITTER_DX;
    private static final int[] STRUCTURE_EMITTER_DZ;
    private static final boolean[] STRUCTURE_EMITTER_LEEWARD;
    private static final double[] STRUCTURE_EMITTER_RAY_FACTOR;
    private static final double[] STRUCTURE_EMITTER_OFFSET;

    static {
        int[] rawX = new int[16];
        int[] rawZ = new int[16];
        int count = 0;
        for (int distance = 1; distance <= STRUCTURE_SEARCH_RADIUS; distance++) {
            count = appendUniqueProbe(rawX, rawZ, count,
                    (int) Math.round(-(PREVAILING_WIND_X * distance)),
                    (int) Math.round(-(PREVAILING_WIND_Z * distance)));
        }
        int[] wingDistances = {2, 4};
        int[] wingOffsets = {-2, 2};
        for (int distance : wingDistances) {
            for (int offset : wingOffsets) {
                count = appendUniqueProbe(rawX, rawZ, count,
                        (int) Math.round(-(PREVAILING_WIND_X * distance) - (PREVAILING_WIND_Z * offset)),
                        (int) Math.round(-(PREVAILING_WIND_Z * distance) + (PREVAILING_WIND_X * offset)));
            }
        }
        for (int distance = 1; distance <= 2; distance++) {
            count = appendUniqueProbe(rawX, rawZ, count,
                    (int) Math.round(PREVAILING_WIND_X * distance),
                    (int) Math.round(PREVAILING_WIND_Z * distance));
        }
        int[] nearCrossOffsets = {-2, -1, 1, 2};
        for (int offset : nearCrossOffsets) {
            count = appendUniqueProbe(rawX, rawZ, count,
                    (int) Math.round(-(PREVAILING_WIND_Z * offset)),
                    (int) Math.round(PREVAILING_WIND_X * offset));
        }
        DRIFT_PROBE_OFFSET_X = Arrays.copyOf(rawX, count);
        DRIFT_PROBE_OFFSET_Z = Arrays.copyOf(rawZ, count);

        int maxEmitters = ((STRUCTURE_SEARCH_RADIUS * 2) + 1) * ((STRUCTURE_SEARCH_RADIUS * 2) + 1);
        int[] emitterDx = new int[maxEmitters];
        int[] emitterDz = new int[maxEmitters];
        boolean[] emitterLeeward = new boolean[maxEmitters];
        double[] emitterRayFactor = new double[maxEmitters];
        double[] emitterOffset = new double[maxEmitters];
        int emitterCount = 0;
        double maxLeeReach = STRUCTURE_MAX_EXTRA / STRUCTURE_SLOPE;
        double maxWindwardReach = (STRUCTURE_MAX_EXTRA * 0.28) / (STRUCTURE_SLOPE * 1.55);
        for (int deltaZ = -STRUCTURE_SEARCH_RADIUS; deltaZ <= STRUCTURE_SEARCH_RADIUS; deltaZ++) {
            for (int deltaX = -STRUCTURE_SEARCH_RADIUS; deltaX <= STRUCTURE_SEARCH_RADIUS; deltaX++) {
                if (deltaX == 0 && deltaZ == 0) {
                    continue;
                }
                double fromWallX = -deltaX;
                double fromWallZ = -deltaZ;
                double distance = Math.sqrt((fromWallX * fromWallX) + (fromWallZ * fromWallZ));
                double windAlign = ((fromWallX / distance) * PREVAILING_WIND_X)
                        + ((fromWallZ / distance) * PREVAILING_WIND_Z);
                double along = (fromWallX * PREVAILING_WIND_X) + (fromWallZ * PREVAILING_WIND_Z);
                double across = Math.abs((-fromWallX * PREVAILING_WIND_Z) + (fromWallZ * PREVAILING_WIND_X));
                if (windAlign > 0.25 && along > 0.0) {
                    double effectiveDistance = Math.sqrt((along * along) + (1.30 * 1.30 * across * across));
                    double offset = Math.max(0.0, effectiveDistance - 1.0);
                    if (offset < maxLeeReach) {
                        emitterDx[emitterCount] = deltaX;
                        emitterDz[emitterCount] = deltaZ;
                        emitterLeeward[emitterCount] = true;
                        emitterRayFactor[emitterCount] = smoothstep(0.25, 0.78, windAlign);
                        emitterOffset[emitterCount] = offset;
                        emitterCount++;
                    }
                } else if (windAlign < -0.45 && along < 0.0) {
                    double effectiveDistance = Math.sqrt((along * along) + (1.65 * 1.65 * across * across));
                    double offset = Math.max(0.0, effectiveDistance - 1.0);
                    if (offset < maxWindwardReach) {
                        emitterDx[emitterCount] = deltaX;
                        emitterDz[emitterCount] = deltaZ;
                        emitterLeeward[emitterCount] = false;
                        emitterRayFactor[emitterCount] = smoothstep(0.45, 0.88, -windAlign);
                        emitterOffset[emitterCount] = offset;
                        emitterCount++;
                    }
                }
            }
        }
        STRUCTURE_EMITTER_DX = Arrays.copyOf(emitterDx, emitterCount);
        STRUCTURE_EMITTER_DZ = Arrays.copyOf(emitterDz, emitterCount);
        STRUCTURE_EMITTER_LEEWARD = Arrays.copyOf(emitterLeeward, emitterCount);
        STRUCTURE_EMITTER_RAY_FACTOR = Arrays.copyOf(emitterRayFactor, emitterCount);
        STRUCTURE_EMITTER_OFFSET = Arrays.copyOf(emitterOffset, emitterCount);
    }

    private static final ThreadLocal<Workspace> WORKSPACE = ThreadLocal.withInitial(Workspace::new);

    private SnowAccumulationRules() {
    }

    private static int appendUniqueProbe(int[] xs, int[] zs, int count, int dx, int dz) {
        if (dx == 0 && dz == 0) {
            return count;
        }
        for (int index = 0; index < count; index++) {
            if (xs[index] == dx && zs[index] == dz) {
                return count;
            }
        }
        xs[count] = dx;
        zs[count] = dz;
        return count + 1;
    }

    /**
     * Checks whether the given block is open-sky surface snow (either the base snow block or the upper block
     * of a two-block snow stack sitting on {@code layers = 8}).
     */
    public static boolean isOpenSkySurfaceSnow(LevelChunk chunk, BlockPos position, BlockState state) {
        if (!state.is(Blocks.SNOW) || chunk == null) {
            return false;
        }
        int localX = position.getX() & 15;
        int localZ = position.getZ() & 15;
        int baseY = resolveOpenSkySnowBase(chunk, chunk.getMinBuildHeight(), localX, localZ);
        int y = position.getY();
        if (y == baseY) {
            return true;
        }
        if (y == baseY + 1) {
            return isFullSnowBlockInChunk(chunk, localX, baseY, localZ);
        }
        return false;
    }

    /**
     * Checks whether the given block is managed surface snow for ambient thaw and random-tick thermal boundaries:
     * either open-sky surface snow (including the upper block of a two-block stack) or, when structure drifts are
     * enabled, a qualifying 1-block leeward eave-spill snow stack. Never force-loads chunks.
     */
    public static boolean isManagedSurfaceSnow(ServerLevel level, LevelChunk chunk,
                                               BlockPos position, BlockState state) {
        if (!state.is(Blocks.SNOW) || chunk == null) {
            return false;
        }
        int localX = position.getX() & 15;
        int localZ = position.getZ() & 15;
        int minBuildY = level.getMinBuildHeight();
        int baseY = resolveOpenSkySnowBase(chunk, minBuildY, localX, localZ);
        int y = position.getY();
        if (y == baseY) {
            return true;
        }
        if (y == baseY + 1 && isFullSnowBlockInChunk(chunk, localX, baseY, localZ)) {
            return true;
        }
        if (y >= baseY || !FHConfig.SERVER.WORLDGEN.enableSnowStructureDrifts.get()) {
            return false;
        }
        int eaveY = (y > minBuildY && isFullSnowBlockInChunk(chunk, localX, y - 1, localZ)) ? (y - 1) : y;
        if (eaveY + 2 > baseY) {
            return false;
        }
        int x = position.getX();
        int z = position.getZ();
        if (!hasCardinalOpenSkyAtY(level, chunk, minBuildY, x, eaveY, z)) {
            return false;
        }
        Workspace workspace = WORKSPACE.get();
        workspace.begin(level, chunk, x, z, eaveY, eaveY - MAX_TOTAL_DELTA_Y,
                PREVAILING_WIND_X, PREVAILING_WIND_Z, true);
        try {
            return workspace.isQualifiedEaveAt(x, eaveY, z);
        } finally {
            workspace.releaseChunks();
        }
    }

    /**
     * Evaluates the wind direction in radians for a level's current day time, matching the client snowfall model.
     */
    public static double windDirection(ServerLevel level) {
        return ClientMockWeather.windDirectionAt(level.getDayTime());
    }

    /**
     * Evaluates the phase-wind lead at a world column using the level's current wind direction and loaded chunks.
     * Exposed for verification tests; runtime ticks share the workspace-cached path.
     */
    public static double samplePhaseWind(ServerLevel level, LevelChunk centerChunk, int x, int z) {
        Workspace workspace = WORKSPACE.get();
        double direction = windDirection(level);
        double windX = Math.cos(direction);
        double windZ = Math.sin(direction);
        int startY = resolveOpenSkySnowBase(centerChunk, level.getMinBuildHeight(), x & 15, z & 15);
        workspace.begin(level, centerChunk, x, z, startY, startY, windX, windZ, false);
        try {
            int slot = workspace.ensureColumn(x, z);
            if (slot < 0) {
                return 0.0;
            }
            return workspace.ensurePhaseWind(x, z, slot);
        } finally {
            workspace.releaseChunks();
        }
    }

    /**
     * Evaluates the structure-drift snow layer ceiling at an open-sky column using loaded chunks.
     * Returns {@link #MAX_EXTRA_SNOW_LAYERS} when structure drifts are disabled.
     */
    public static int sampleStructureDriftCap(ServerLevel level, LevelChunk centerChunk, int x, int z) {
        if (!FHConfig.SERVER.WORLDGEN.enableSnowStructureDrifts.get()) {
            return MAX_EXTRA_SNOW_LAYERS;
        }
        Workspace workspace = WORKSPACE.get();
        int startY = resolveOpenSkySnowBase(centerChunk, level.getMinBuildHeight(), x & 15, z & 15);
        workspace.begin(level, centerChunk, x, z, startY, startY - MAX_TOTAL_DELTA_Y,
                PREVAILING_WIND_X, PREVAILING_WIND_Z, true);
        try {
            int slot = workspace.ensureColumn(x, z);
            if (slot < 0) {
                return MAX_EXTRA_SNOW_LAYERS;
            }
            return workspace.ensureStructureCap(x, workspace.motionTopY[slot], z, slot);
        } finally {
            workspace.releaseChunks();
        }
    }

    /**
     * Runs the base weather snowfall pass around a sampled column, placing or deepening snow up to {@code maxLayers}.
     *
     * @return {@code true} if a snow block was placed or grown
     */
    public static boolean tryAccumulateBaseSnow(ServerLevel level, LevelChunk startChunk,
                                                int startX, int startZ, int maxLayers) {
        int cap = Math.min(maxLayers, 8);
        if (cap <= 0) {
            return false;
        }
        int localX = startX & 15;
        int localZ = startZ & 15;
        int startY = resolveOpenSkySnowBase(startChunk, level.getMinBuildHeight(), localX, localZ);
        if (startY < level.getMinBuildHeight() || startY >= level.getMaxBuildHeight()) {
            return false;
        }
        BlockState startState = getBlockStateInChunk(startChunk, localX, startY, localZ);
        boolean isBare = startState.isAir();
        boolean isSnow = startState.is(Blocks.SNOW);
        if (!isBare && !isSnow) {
            return false;
        }
        if (isSnow && startState.getValue(SnowLayerBlock.LAYERS) >= cap) {
            return false;
        }
        boolean structureDrifts = FHConfig.SERVER.WORLDGEN.enableSnowStructureDrifts.get();
        Workspace workspace = WORKSPACE.get();
        double direction = windDirection(level);
        workspace.begin(level, startChunk, startX, startZ, startY, startY - MAX_TOTAL_DELTA_Y,
                Math.cos(direction), Math.sin(direction), structureDrifts);
        try {
            int startSlot = workspace.ensureColumn(startX, startZ);
            if (startSlot < 0 || workspace.columnKind[startSlot] == KIND_BLOCKED) {
                return false;
            }
            if (!workspace.isEligible(startX, startZ, startSlot, false, MODE_BASE_ACCUMULATE)) {
                return false;
            }
            RandomSource random = level.random;
            slideAlongPhase(workspace, startX, startY, startZ, startSlot, false, false,
                    MODE_BASE_ACCUMULATE, random);
            int cellCount = collectConnectedDisk(workspace, workspace.slideEndX, workspace.slideEndY,
                    workspace.slideEndZ, workspace.slideEndSlot, workspace.slideEndIsEave, startY,
                    false, MODE_BASE_ACCUMULATE);
            int chosen = selectBestAccumulateCandidate(workspace, cellCount, workspace.slideEndX, workspace.slideEndY,
                    workspace.slideEndZ, cap, MODE_BASE_ACCUMULATE, random);
            if (chosen < 0) {
                return false;
            }
            return addLayerAt(level, workspace, workspace.cellX[chosen], workspace.cellY[chosen],
                    workspace.cellZ[chosen], false);
        } finally {
            workspace.releaseChunks();
        }
    }

    /**
     * Evaluates the scheduled ambient thaw acceptance probability at a given air temperature in Celsius.
     */
    public static double ambientThawChance(double temperatureC) {
        if (temperatureC < WorldTemperature.WATER_ICE_MELTS) {
            return 0.0;
        }
        double excess = temperatureC - WorldTemperature.WATER_ICE_MELTS;
        double fraction = clampUnit(excess / AMBIENT_THAW_FULL_RATE_DELTA_C);
        return AMBIENT_THAW_MIN_CHANCE + ((1.0 - AMBIENT_THAW_MIN_CHANCE) * fraction);
    }

    /**
     * Runs the extra weather snow pass around a sampled column, deepening snow up to {@link #MAX_EXTRA_SNOW_LAYERS}
     * on open terrain (or up to {@link #MAX_STRUCTURE_SNOW_LAYERS} in directional drifts against tall walls and
     * cliffs) and updating the snowy terrain block underneath.
     *
     * @return {@code true} if a snow layer was added
     */
    public static boolean tryAccumulateExtraSnow(ServerLevel level, LevelChunk startChunk, int startX, int startZ) {
        if (!level.isRaining()) {
            return false;
        }
        int localX = startX & 15;
        int localZ = startZ & 15;
        int minBuildY = level.getMinBuildHeight();
        int maxBuildY = level.getMaxBuildHeight();
        int startY = resolveOpenSkySnowBase(startChunk, minBuildY, localX, localZ);
        if (startY < minBuildY || startY >= maxBuildY) {
            return false;
        }
        BlockState startState = getBlockStateInChunk(startChunk, localX, startY, localZ);
        if (!startState.is(Blocks.SNOW)) {
            return false;
        }
        boolean structureDrifts = FHConfig.SERVER.WORLDGEN.enableSnowStructureDrifts.get();
        int lowerLayers = startState.getValue(SnowLayerBlock.LAYERS);
        int startLayers = lowerLayers;
        if (structureDrifts && lowerLayers == 8 && startY + 1 < maxBuildY) {
            BlockState aboveState = getBlockStateInChunk(startChunk, localX, startY + 1, localZ);
            if (aboveState.is(Blocks.SNOW)) {
                startLayers = 8 + aboveState.getValue(SnowLayerBlock.LAYERS);
            }
        }
        int eligibilityY = (startLayers >= 8 && startY + 1 < maxBuildY) ? (startY + 1) : startY;
        if (startLayers >= MAX_EXTRA_SNOW_LAYERS) {
            if (!structureDrifts || !hasNearbyTallObstacle(level, startChunk, startX, startY, startZ)) {
                if (!needsSnowyGroundUpdate(level, startChunk, localX, startY, localZ)) {
                    return false;
                }
                Workspace workspace = WORKSPACE.get();
                if (isSingleColumnExtraSnowEligible(level, startChunk, startX, startY, startLayers, eligibilityY, startZ,
                        workspace.queryPos, workspace.substrateSample)) {
                    updateSnowyGroundInChunk(level, startChunk, startX, startY, startZ);
                }
                return false;
            }
        }
        Workspace workspace = WORKSPACE.get();
        if (!isSingleColumnExtraSnowEligible(level, startChunk, startX, startY, startLayers, eligibilityY, startZ,
                workspace.queryPos, workspace.substrateSample)) {
            return false;
        }
        double direction = windDirection(level);
        workspace.begin(level, startChunk, startX, startZ, startY, startY - MAX_TOTAL_DELTA_Y,
                Math.cos(direction), Math.sin(direction), structureDrifts);
        try {
            int startSlot = workspace.ensureColumn(startX, startZ);
            if (startSlot < 0) {
                return false;
            }
            workspace.eligibility[startSlot] = ELIGIBILITY_VALID;
            RandomSource random = level.random;
            slideAlongPhase(workspace, startX, startY, startZ, startSlot, false, false,
                    MODE_EXTRA_ACCUMULATE, random);
            int cellCount = collectConnectedDisk(workspace, workspace.slideEndX, workspace.slideEndY,
                    workspace.slideEndZ, workspace.slideEndSlot, workspace.slideEndIsEave, startY,
                    false, MODE_EXTRA_ACCUMULATE);
            int chosen = selectBestAccumulateCandidate(workspace, cellCount, workspace.slideEndX, workspace.slideEndY,
                    workspace.slideEndZ, MAX_EXTRA_SNOW_LAYERS, MODE_EXTRA_ACCUMULATE, random);
            if (chosen >= 0) {
                int targetX = workspace.cellX[chosen];
                int targetY = workspace.cellY[chosen];
                int targetZ = workspace.cellZ[chosen];
                return addLayerAt(level, workspace, targetX, targetY, targetZ, true);
            }
            if (needsSnowyGroundUpdate(level, startChunk, localX, startY, localZ)) {
                updateSnowyGroundInChunk(level, startChunk, startX, startY, startZ);
            }
            return false;
        } finally {
            workspace.releaseChunks();
        }
    }

    /**
     * Runs the reverse phase-wind and cohesion thaw pass for unowned surface snow in warm ambient weather.
     *
     * @return {@code true} if a snow layer was removed
     */
    public static boolean tryAmbientThaw(ServerLevel level, LevelChunk startChunk, int startX, int startZ) {
        return tryAmbientThawInternal(level, startChunk, startX, startZ, false);
    }

    /**
     * Runs a temperature-scaled ambient thaw probe for unowned surface snow during chunk ticks.
     *
     * @return {@code true} if a snow layer was removed
     */
    public static boolean tryScheduledAmbientThaw(ServerLevel level, LevelChunk startChunk, int startX, int startZ) {
        return tryAmbientThawInternal(level, startChunk, startX, startZ, true);
    }

    private static boolean tryAmbientThawInternal(ServerLevel level, LevelChunk startChunk,
                                                  int startX, int startZ, boolean scaleByTemperature) {
        int localX = startX & 15;
        int localZ = startZ & 15;
        int minBuildY = level.getMinBuildHeight();
        int maxBuildY = level.getMaxBuildHeight();
        int openBaseY = resolveOpenSkySnowBase(startChunk, minBuildY, localX, localZ);
        boolean structureDrifts = FHConfig.SERVER.WORLDGEN.enableSnowStructureDrifts.get();
        int startY = openBaseY;
        boolean startIsEave = false;
        boolean foundSnow = false;
        if (openBaseY >= minBuildY && openBaseY < maxBuildY) {
            BlockState openState = getBlockStateInChunk(startChunk, localX, openBaseY, localZ);
            if (openState.is(Blocks.SNOW)) {
                foundSnow = true;
            }
        }
        if (!foundSnow) {
            if (!structureDrifts) {
                return false;
            }
            int eaveProbeY = findCardinalEaveSnowY(level, startChunk, minBuildY, maxBuildY,
                    startX, openBaseY, startZ);
            if (eaveProbeY == Integer.MIN_VALUE) {
                return false;
            }
            startY = eaveProbeY;
            startIsEave = true;
        }
        boolean hasUpperSnow = startY + 1 < maxBuildY
                && getBlockStateInChunk(startChunk, localX, startY + 1, localZ).is(Blocks.SNOW);
        int tempSampleY = hasUpperSnow ? (startY + 1) : startY;
        Workspace workspace = WORKSPACE.get();
        workspace.queryPos.set(startX, tempSampleY, startZ);
        double startTemperature = (float) WorldTemperature.getTempAtBlock(level, workspace.queryPos, SURROUNDINGS);
        if (startTemperature < WorldTemperature.WATER_ICE_MELTS) {
            return false;
        }
        workspace.queryPos.set(startX, startY, startZ);
        if (MinecraftThermalInput.isThermallyManagedSnow(level, startChunk, workspace.queryPos)) {
            return false;
        }
        if (hasUpperSnow) {
            workspace.queryPos.set(startX, startY + 1, startZ);
            if (MinecraftThermalInput.isThermallyManagedSnow(level, startChunk, workspace.queryPos)) {
                return false;
            }
        }
        if (scaleByTemperature) {
            double chance = ambientThawChance(startTemperature);
            if (chance < 1.0 && level.random.nextDouble() >= chance) {
                return false;
            }
        }
        double direction = windDirection(level);
        workspace.begin(level, startChunk, startX, startZ, startY, startY - MAX_TOTAL_DELTA_Y,
                Math.cos(direction), Math.sin(direction), structureDrifts);
        try {
            int startSlot;
            if (startIsEave) {
                startSlot = workspace.snowSlot(startX, startZ);
                if (startSlot < 0 || !workspace.ensureEave(startX, startZ)
                        || workspace.eaveBaseY[startSlot] != startY
                        || workspace.eaveKind[startSlot] != KIND_SNOW) {
                    return false;
                }
                workspace.eaveEligibility[startSlot] = ELIGIBILITY_VALID;
            } else {
                startSlot = workspace.ensureColumn(startX, startZ);
                if (startSlot < 0 || workspace.columnKind[startSlot] != KIND_SNOW) {
                    return false;
                }
                workspace.eligibility[startSlot] = ELIGIBILITY_VALID;
            }
            RandomSource random = level.random;
            slideAlongPhase(workspace, startX, startY, startZ, startSlot, startIsEave, true,
                    MODE_AMBIENT_THAW, random);
            int cellCount = collectConnectedDisk(workspace, workspace.slideEndX, workspace.slideEndY,
                    workspace.slideEndZ, workspace.slideEndSlot, workspace.slideEndIsEave, startY,
                    true, MODE_AMBIENT_THAW);
            int chosen = selectBestMeltCandidate(workspace, cellCount, workspace.slideEndX, workspace.slideEndY,
                    workspace.slideEndZ, MODE_AMBIENT_THAW, random);
            if (chosen < 0) {
                return false;
            }
            return removeLayerAt(level, workspace, workspace.cellX[chosen], workspace.cellY[chosen],
                    workspace.cellZ[chosen], false);
        } finally {
            workspace.releaseChunks();
        }
    }

    /**
     * Runs single-layer melting for block-lit snow layers ({@code blockLight > 11}).
     * Open-sky {@code minecraft:snow} and 1-block eave-spill snow slide and polish within connected lit snow
     * columns (peeling two-block stacks top-down); sheltered snow and non-{@code minecraft:snow}
     * {@link SnowLayerBlock} variants melt directly in place.
     *
     * @return {@code true} if a snow layer was removed
     */
    public static boolean tryBlockLightThaw(ServerLevel level, LevelChunk startChunk,
                                            BlockPos position, BlockState state) {
        if (!(state.getBlock() instanceof SnowLayerBlock)) {
            return false;
        }
        Workspace workspace = WORKSPACE.get();
        int blockLight = level.getBrightness(LightLayer.BLOCK, position);
        if (blockLight <= BLOCK_LIGHT_MELT_THRESHOLD) {
            if (state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) == 8
                    && position.getY() + 1 < level.getMaxBuildHeight()) {
                workspace.queryPos.set(position.getX(), position.getY() + 1, position.getZ());
                blockLight = level.getBrightness(LightLayer.BLOCK, workspace.queryPos);
            }
            if (blockLight <= BLOCK_LIGHT_MELT_THRESHOLD) {
                return false;
            }
        }
        if (!state.is(Blocks.SNOW) || startChunk == null) {
            return removeLayerDirect(level, position, state, true);
        }
        if (MinecraftThermalInput.isThermallyManagedSnow(level, startChunk, position)) {
            return false;
        }
        int startX = position.getX();
        int posY = position.getY();
        int startZ = position.getZ();
        int localX = startX & 15;
        int localZ = startZ & 15;
        int minBuildY = level.getMinBuildHeight();
        int openBaseY = resolveOpenSkySnowBase(startChunk, minBuildY, localX, localZ);
        boolean structureDrifts = FHConfig.SERVER.WORLDGEN.enableSnowStructureDrifts.get();
        int startY;
        boolean startIsEave = false;
        if (posY == openBaseY) {
            startY = openBaseY;
        } else if (posY == openBaseY + 1 && isFullSnowBlockInChunk(startChunk, localX, openBaseY, localZ)) {
            startY = openBaseY;
        } else if (structureDrifts && posY < openBaseY) {
            int candidateEaveY = (posY > minBuildY && isFullSnowBlockInChunk(startChunk, localX, posY - 1, localZ))
                    ? (posY - 1) : posY;
            if (candidateEaveY + 2 > openBaseY
                    || !hasCardinalOpenSkyAtY(level, startChunk, minBuildY, startX, candidateEaveY, startZ)) {
                return removeLayerDirect(level, position, state, true);
            }
            startY = candidateEaveY;
            startIsEave = true;
        } else {
            return removeLayerDirect(level, position, state, true);
        }
        double direction = windDirection(level);
        workspace.begin(level, startChunk, startX, startZ, startY, startY - MAX_TOTAL_DELTA_Y,
                Math.cos(direction), Math.sin(direction), structureDrifts);
        try {
            int startSlot;
            if (startIsEave) {
                startSlot = workspace.snowSlot(startX, startZ);
                if (startSlot < 0 || !workspace.ensureEave(startX, startZ)
                        || workspace.eaveBaseY[startSlot] != startY
                        || workspace.eaveKind[startSlot] != KIND_SNOW) {
                    return removeLayerDirect(level, position, state, true);
                }
            } else {
                startSlot = workspace.ensureColumn(startX, startZ);
                if (startSlot < 0 || workspace.columnKind[startSlot] != KIND_SNOW) {
                    return false;
                }
            }
            if (!workspace.isEligible(startX, startZ, startSlot, startIsEave, MODE_LIGHT_THAW)) {
                return false;
            }
            RandomSource random = level.random;
            slideAlongPhase(workspace, startX, startY, startZ, startSlot, startIsEave, true,
                    MODE_LIGHT_THAW, random);
            int cellCount = collectConnectedDisk(workspace, workspace.slideEndX, workspace.slideEndY,
                    workspace.slideEndZ, workspace.slideEndSlot, workspace.slideEndIsEave, startY,
                    true, MODE_LIGHT_THAW);
            int chosen = selectBestMeltCandidate(workspace, cellCount, workspace.slideEndX, workspace.slideEndY,
                    workspace.slideEndZ, MODE_LIGHT_THAW, random);
            if (chosen < 0) {
                return false;
            }
            return removeLayerAt(level, workspace, workspace.cellX[chosen], workspace.cellY[chosen],
                    workspace.cellZ[chosen], true);
        } finally {
            workspace.releaseChunks();
        }
    }

    private static void slideAlongPhase(Workspace workspace, int startX, int startY, int startZ, int startSlot,
                                        boolean startIsEave, boolean meltMode, int mode, RandomSource random) {
        boolean useFillRatio = workspace.structureDrifts && mode != MODE_BASE_ACCUMULATE;
        int currentX = startX;
        int currentY = startY;
        int currentZ = startZ;
        int currentSlot = startSlot;
        boolean currentIsEave = startIsEave;
        double currentScore = slideColumnScore(workspace, currentX, currentY, currentZ, currentSlot,
                currentIsEave, startY, useFillRatio);
        for (int step = 0; step < WALK_STEPS; step++) {
            int bestNextSlot = -1;
            int bestNextX = 0;
            int bestNextY = 0;
            int bestNextZ = 0;
            boolean bestNextIsEave = false;
            double bestNextScore = currentScore;
            int startDirection = random.nextInt(8);
            for (int turn = 0; turn < 8; turn++) {
                int direction = (startDirection + turn) & 7;
                int neighborX = currentX + NEIGHBOR_8_X[direction];
                int neighborZ = currentZ + NEIGHBOR_8_Z[direction];
                int neighborSlot = workspace.ensureColumn(neighborX, neighborZ);
                if (neighborSlot < 0) {
                    continue;
                }
                int neighborY = workspace.motionTopY[neighborSlot];
                boolean neighborIsEave = false;
                if (workspace.structureDrifts && Math.abs(neighborY - currentY) > MAX_STEP_DELTA_Y) {
                    if (workspace.ensureEave(neighborX, neighborZ)) {
                        int eaveY = workspace.eaveBaseY[neighborSlot];
                        if (Math.abs(eaveY - currentY) <= MAX_STEP_DELTA_Y) {
                            neighborY = eaveY;
                            neighborIsEave = true;
                        }
                    }
                }
                if (Math.abs(neighborY - currentY) > MAX_STEP_DELTA_Y
                        || Math.abs(neighborY - startY) > MAX_TOTAL_DELTA_Y) {
                    continue;
                }
                byte kind = neighborIsEave ? workspace.eaveKind[neighborSlot] : workspace.columnKind[neighborSlot];
                if (meltMode) {
                    if (kind != KIND_SNOW) {
                        continue;
                    }
                } else {
                    if (kind == KIND_BLOCKED) {
                        continue;
                    }
                }
                int neighborLayers = neighborIsEave
                        ? workspace.eaveLayers[neighborSlot]
                        : workspace.columnLayers[neighborSlot];
                double elevationBias = ELEVATION_WEIGHT * (neighborY - startY);
                if (meltMode) {
                    if ((neighborLayers + elevationBias) <= bestNextScore + SCORE_EPSILON) {
                        continue;
                    }
                } else {
                    double minFillHeight = (useFillRatio && neighborLayers > 0)
                            ? ((neighborLayers * (double) MAX_EXTRA_SNOW_LAYERS) / MAX_STRUCTURE_SNOW_LAYERS)
                            : neighborLayers;
                    if ((minFillHeight + elevationBias - MAX_PHASE_LEAD) >= bestNextScore - SCORE_EPSILON) {
                        continue;
                    }
                }
                double fillHeight;
                if (useFillRatio && neighborLayers > 0) {
                    int columnCap = neighborIsEave
                            ? workspace.eaveCap[neighborSlot]
                            : workspace.ensureStructureCap(neighborX, neighborY, neighborZ, neighborSlot);
                    fillHeight = fillNormalizedLayers(neighborLayers, columnCap);
                } else {
                    fillHeight = neighborLayers;
                }
                if (meltMode) {
                    if ((fillHeight + elevationBias) <= bestNextScore + SCORE_EPSILON) {
                        continue;
                    }
                } else {
                    if ((fillHeight + elevationBias - MAX_PHASE_LEAD) >= bestNextScore - SCORE_EPSILON) {
                        continue;
                    }
                }
                double phase = neighborIsEave
                        ? EAVE_PHASE_LEAD
                        : workspace.ensurePhaseWind(neighborX, neighborZ, neighborSlot);
                double neighborScore = fillHeight + elevationBias - phase;
                boolean better = meltMode
                        ? (neighborScore > bestNextScore + SCORE_EPSILON)
                        : (neighborScore < bestNextScore - SCORE_EPSILON);
                if (!better) {
                    continue;
                }
                if (!workspace.isEligible(neighborX, neighborZ, neighborSlot, neighborIsEave, mode)) {
                    continue;
                }
                bestNextScore = neighborScore;
                bestNextSlot = neighborSlot;
                bestNextX = neighborX;
                bestNextY = neighborY;
                bestNextZ = neighborZ;
                bestNextIsEave = neighborIsEave;
            }
            if (bestNextSlot < 0) {
                break;
            }
            currentX = bestNextX;
            currentY = bestNextY;
            currentZ = bestNextZ;
            currentSlot = bestNextSlot;
            currentIsEave = bestNextIsEave;
            currentScore = bestNextScore;
        }
        workspace.slideEndX = currentX;
        workspace.slideEndY = currentY;
        workspace.slideEndZ = currentZ;
        workspace.slideEndSlot = currentSlot;
        workspace.slideEndIsEave = currentIsEave;
    }

    private static double fillNormalizedLayers(int layers, int columnCap) {
        if (columnCap > MAX_EXTRA_SNOW_LAYERS) {
            return (layers * (double) MAX_EXTRA_SNOW_LAYERS) / columnCap;
        }
        return layers;
    }

    private static double slideColumnScore(Workspace workspace, int x, int y, int z, int slot,
                                           boolean isEave, int startY, boolean useFillRatio) {
        int layers = isEave ? workspace.eaveLayers[slot] : workspace.columnLayers[slot];
        double fillHeight;
        if (useFillRatio && layers > 0) {
            int columnCap = isEave
                    ? workspace.eaveCap[slot]
                    : workspace.ensureStructureCap(x, y, z, slot);
            fillHeight = fillNormalizedLayers(layers, columnCap);
        } else {
            fillHeight = layers;
        }
        double elevationBias = ELEVATION_WEIGHT * (y - startY);
        double phase = isEave ? EAVE_PHASE_LEAD : workspace.ensurePhaseWind(x, z, slot);
        return fillHeight + elevationBias - phase;
    }

    private static int collectConnectedDisk(Workspace workspace, int centerX, int centerY, int centerZ,
                                            int centerSlot, boolean centerIsEave, int startY,
                                            boolean meltMode, int mode) {
        if (centerSlot < 0) {
            return 0;
        }
        workspace.beginDisk();
        int stamp = workspace.diskVisitStamp;
        int head = 0;
        int tail = 0;
        workspace.diskStamp[centerSlot] = stamp;
        workspace.cellX[tail] = centerX;
        workspace.cellY[tail] = centerY;
        workspace.cellZ[tail] = centerZ;
        workspace.cellSlot[tail] = centerSlot;
        workspace.cellIsEave[tail] = centerIsEave;
        tail++;
        while (head < tail) {
            int currentX = workspace.cellX[head];
            int currentY = workspace.cellY[head];
            int currentZ = workspace.cellZ[head];
            head++;
            for (int direction = 0; direction < 4; direction++) {
                int neighborX = currentX + CARDINAL_X[direction];
                int neighborZ = currentZ + CARDINAL_Z[direction];
                int deltaX = neighborX - centerX;
                int deltaZ = neighborZ - centerZ;
                if ((deltaX * deltaX) + (deltaZ * deltaZ) > POLISH_RADIUS_SQUARED) {
                    continue;
                }
                int neighborSlot = workspace.ensureColumn(neighborX, neighborZ);
                if (neighborSlot < 0 || workspace.diskStamp[neighborSlot] == stamp) {
                    continue;
                }
                int neighborY = workspace.motionTopY[neighborSlot];
                boolean neighborIsEave = false;
                if (workspace.structureDrifts && Math.abs(neighborY - currentY) > MAX_STEP_DELTA_Y) {
                    if (workspace.ensureEave(neighborX, neighborZ)) {
                        int eaveY = workspace.eaveBaseY[neighborSlot];
                        if (Math.abs(eaveY - currentY) <= MAX_STEP_DELTA_Y) {
                            neighborY = eaveY;
                            neighborIsEave = true;
                        }
                    }
                }
                if (Math.abs(neighborY - currentY) > MAX_STEP_DELTA_Y
                        || Math.abs(neighborY - startY) > MAX_TOTAL_DELTA_Y) {
                    continue;
                }
                byte kind = neighborIsEave ? workspace.eaveKind[neighborSlot] : workspace.columnKind[neighborSlot];
                if (meltMode) {
                    if (kind != KIND_SNOW) {
                        continue;
                    }
                } else {
                    if (kind == KIND_BLOCKED) {
                        continue;
                    }
                }
                if (!workspace.isEligible(neighborX, neighborZ, neighborSlot, neighborIsEave, mode)) {
                    continue;
                }
                workspace.diskStamp[neighborSlot] = stamp;
                if (tail < DISK_CAPACITY) {
                    workspace.cellX[tail] = neighborX;
                    workspace.cellY[tail] = neighborY;
                    workspace.cellZ[tail] = neighborZ;
                    workspace.cellSlot[tail] = neighborSlot;
                    workspace.cellIsEave[tail] = neighborIsEave;
                    tail++;
                }
            }
        }
        return tail;
    }

    private static boolean canAcceptLayers(byte kind, int layers, boolean upperBlocked, int columnCap) {
        if (kind == KIND_BARE_SNOWABLE) {
            return columnCap >= 1;
        }
        if (kind != KIND_SNOW) {
            return false;
        }
        if (layers < 8) {
            return layers < columnCap;
        }
        if (upperBlocked || columnCap <= 8) {
            return false;
        }
        return layers < Math.min(columnCap, MAX_STRUCTURE_SNOW_LAYERS);
    }

    private static int selectBestAccumulateCandidate(Workspace workspace, int cellCount,
                                                     int centerX, int centerY, int centerZ,
                                                     int baseCap, int mode, RandomSource random) {
        int bestStrict = -1;
        double bestStrictScore = Double.POSITIVE_INFINITY;
        int bestStrictDistance = Integer.MAX_VALUE;
        int strictTieCount = 0;

        int bestFallback = -1;
        double bestFallbackScore = Double.POSITIVE_INFINITY;

        boolean useStructureCap = workspace.structureDrifts && mode == MODE_EXTRA_ACCUMULATE;
        for (int index = 0; index < cellCount; index++) {
            int slot = workspace.cellSlot[index];
            boolean isEave = workspace.cellIsEave[index];
            byte kind = isEave ? workspace.eaveKind[slot] : workspace.columnKind[slot];
            int layers = isEave ? workspace.eaveLayers[slot] : workspace.columnLayers[slot];
            boolean upperBlocked = isEave ? workspace.eaveUpperBlocked[slot] : workspace.columnUpperBlocked[slot];
            int x = workspace.cellX[index];
            int y = workspace.cellY[index];
            int z = workspace.cellZ[index];
            int columnCap;
            if (useStructureCap) {
                columnCap = isEave
                        ? workspace.eaveCap[slot]
                        : workspace.ensureStructureCap(x, y, z, slot);
            } else {
                columnCap = baseCap;
            }
            if (!canAcceptLayers(kind, layers, upperBlocked, columnCap)) {
                continue;
            }
            if (!workspace.isEligible(x, z, slot, isEave, mode)) {
                continue;
            }
            boolean smoothOk = !hasLowerSameYNeighbor(workspace, x, y, z, layers, baseCap, mode);
            if (!smoothOk && bestStrict >= 0) {
                continue;
            }
            double fillHeight = useStructureCap ? fillNormalizedLayers(layers, columnCap) : layers;
            double elevationBias = ELEVATION_WEIGHT * (y - centerY);
            double phase = isEave ? EAVE_PHASE_LEAD : workspace.ensurePhaseWind(x, z, slot);
            double cohesion = cohesionScore(workspace, x, y, z, layers);
            double score = fillHeight + elevationBias - phase - (COHESION_WEIGHT * cohesion);

            if (score < bestFallbackScore) {
                bestFallbackScore = score;
                bestFallback = index;
            }
            if (!smoothOk) {
                continue;
            }
            int deltaX = x - centerX;
            int deltaZ = z - centerZ;
            int distanceSquared = (deltaX * deltaX) + (deltaZ * deltaZ);
            if (score < bestStrictScore - SCORE_EPSILON) {
                bestStrictScore = score;
                bestStrictDistance = distanceSquared;
                bestStrict = index;
                strictTieCount = 1;
            } else if (Math.abs(score - bestStrictScore) <= SCORE_EPSILON) {
                if (distanceSquared < bestStrictDistance) {
                    bestStrictDistance = distanceSquared;
                    bestStrict = index;
                    strictTieCount = 1;
                } else if (distanceSquared == bestStrictDistance) {
                    strictTieCount++;
                    if (random.nextInt(strictTieCount) == 0) {
                        bestStrict = index;
                    }
                }
            }
        }
        return bestStrict >= 0 ? bestStrict : bestFallback;
    }

    private static int selectBestMeltCandidate(Workspace workspace, int cellCount,
                                               int centerX, int centerY, int centerZ,
                                               int mode, RandomSource random) {
        int bestStrict = -1;
        double bestStrictScore = Double.NEGATIVE_INFINITY;
        int bestStrictDistance = Integer.MAX_VALUE;
        int strictTieCount = 0;

        int bestFallback = -1;
        double bestFallbackScore = Double.NEGATIVE_INFINITY;

        boolean useFillRatio = workspace.structureDrifts;
        for (int index = 0; index < cellCount; index++) {
            int slot = workspace.cellSlot[index];
            boolean isEave = workspace.cellIsEave[index];
            byte kind = isEave ? workspace.eaveKind[slot] : workspace.columnKind[slot];
            if (kind != KIND_SNOW) {
                continue;
            }
            int x = workspace.cellX[index];
            int y = workspace.cellY[index];
            int z = workspace.cellZ[index];
            if (!workspace.isEligible(x, z, slot, isEave, mode)) {
                continue;
            }
            int layers = isEave ? workspace.eaveLayers[slot] : workspace.columnLayers[slot];
            boolean smoothOk = !hasHigherSameYNeighbor(workspace, x, y, z, layers);
            if (!smoothOk && bestStrict >= 0) {
                continue;
            }
            double fillHeight;
            if (useFillRatio) {
                int columnCap = isEave
                        ? workspace.eaveCap[slot]
                        : workspace.ensureStructureCap(x, y, z, slot);
                fillHeight = fillNormalizedLayers(layers, columnCap);
            } else {
                fillHeight = layers;
            }
            double elevationBias = ELEVATION_WEIGHT * (y - centerY);
            double phase = isEave ? EAVE_PHASE_LEAD : workspace.ensurePhaseWind(x, z, slot);
            double exposure = exposureScore(workspace, x, y, z, layers);
            double score = fillHeight + elevationBias - phase + (COHESION_WEIGHT * exposure);

            if (score > bestFallbackScore) {
                bestFallbackScore = score;
                bestFallback = index;
            }
            if (!smoothOk) {
                continue;
            }
            int deltaX = x - centerX;
            int deltaZ = z - centerZ;
            int distanceSquared = (deltaX * deltaX) + (deltaZ * deltaZ);
            if (score > bestStrictScore + SCORE_EPSILON) {
                bestStrictScore = score;
                bestStrictDistance = distanceSquared;
                bestStrict = index;
                strictTieCount = 1;
            } else if (Math.abs(score - bestStrictScore) <= SCORE_EPSILON) {
                if (distanceSquared < bestStrictDistance) {
                    bestStrictDistance = distanceSquared;
                    bestStrict = index;
                    strictTieCount = 1;
                } else if (distanceSquared == bestStrictDistance) {
                    strictTieCount++;
                    if (random.nextInt(strictTieCount) == 0) {
                        bestStrict = index;
                    }
                }
            }
        }
        return bestStrict >= 0 ? bestStrict : bestFallback;
    }

    private static boolean hasLowerSameYNeighbor(Workspace workspace, int x, int y, int z,
                                                 int layers, int fallbackCap, int mode) {
        boolean useStructureCap = workspace.structureDrifts && mode == MODE_EXTRA_ACCUMULATE;
        for (int direction = 0; direction < 4; direction++) {
            int neighborX = x + CARDINAL_X[direction];
            int neighborZ = z + CARDINAL_Z[direction];
            int neighborSlot = workspace.ensureColumn(neighborX, neighborZ);
            if (neighborSlot < 0) {
                continue;
            }
            int neighborY = workspace.motionTopY[neighborSlot];
            boolean neighborIsEave = false;
            if (neighborY != y && workspace.structureDrifts
                    && workspace.ensureEave(neighborX, neighborZ)
                    && workspace.eaveBaseY[neighborSlot] == y) {
                neighborY = y;
                neighborIsEave = true;
            }
            if (neighborY != y) {
                continue;
            }
            byte neighborKind = neighborIsEave
                    ? workspace.eaveKind[neighborSlot]
                    : workspace.columnKind[neighborSlot];
            if (neighborKind == KIND_BLOCKED) {
                continue;
            }
            int neighborLayers = neighborIsEave
                    ? workspace.eaveLayers[neighborSlot]
                    : workspace.columnLayers[neighborSlot];
            if (neighborLayers >= layers) {
                continue;
            }
            if (useStructureCap) {
                int neighborCap = neighborIsEave
                        ? workspace.eaveCap[neighborSlot]
                        : workspace.ensureStructureCap(neighborX, neighborY, neighborZ, neighborSlot);
                boolean neighborUpperBlocked = neighborIsEave
                        ? workspace.eaveUpperBlocked[neighborSlot]
                        : workspace.columnUpperBlocked[neighborSlot];
                if (!canAcceptLayers(neighborKind, neighborLayers, neighborUpperBlocked, neighborCap)) {
                    continue;
                }
            } else if (neighborLayers >= fallbackCap) {
                continue;
            }
            if (workspace.isEligible(neighborX, neighborZ, neighborSlot, neighborIsEave, mode)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasHigherSameYNeighbor(Workspace workspace, int x, int y, int z, int layers) {
        for (int direction = 0; direction < 4; direction++) {
            int neighborX = x + CARDINAL_X[direction];
            int neighborZ = z + CARDINAL_Z[direction];
            int neighborSlot = workspace.ensureColumn(neighborX, neighborZ);
            if (neighborSlot < 0) {
                continue;
            }
            int neighborY = workspace.motionTopY[neighborSlot];
            boolean neighborIsEave = false;
            if (neighborY != y && workspace.structureDrifts
                    && workspace.ensureEave(neighborX, neighborZ)
                    && workspace.eaveBaseY[neighborSlot] == y) {
                neighborY = y;
                neighborIsEave = true;
            }
            if (neighborY != y) {
                continue;
            }
            byte neighborKind = neighborIsEave
                    ? workspace.eaveKind[neighborSlot]
                    : workspace.columnKind[neighborSlot];
            int neighborLayers = neighborIsEave
                    ? workspace.eaveLayers[neighborSlot]
                    : workspace.columnLayers[neighborSlot];
            if (neighborKind == KIND_SNOW && neighborLayers > layers) {
                return true;
            }
        }
        return false;
    }

    private static double cohesionScore(Workspace workspace, int x, int y, int z, int layers) {
        double score = 0.0;
        int wallSampleY = (workspace.structureDrifts && layers >= 8 && y + 1 < workspace.level.getMaxBuildHeight())
                ? (y + 1) : y;
        for (int index = 0; index < 8; index++) {
            int neighborX = x + NEIGHBOR_8_X[index];
            int neighborZ = z + NEIGHBOR_8_Z[index];
            int neighborSlot = workspace.ensureColumn(neighborX, neighborZ);
            if (neighborSlot < 0) {
                continue;
            }
            int neighborY = workspace.motionTopY[neighborSlot];
            boolean neighborIsEave = false;
            if (neighborY != y && workspace.structureDrifts
                    && workspace.ensureEave(neighborX, neighborZ)
                    && workspace.eaveBaseY[neighborSlot] == y) {
                neighborY = y;
                neighborIsEave = true;
            }
            if (neighborY == y) {
                byte neighborKind = neighborIsEave
                        ? workspace.eaveKind[neighborSlot]
                        : workspace.columnKind[neighborSlot];
                int neighborLayers = neighborIsEave
                        ? workspace.eaveLayers[neighborSlot]
                        : workspace.columnLayers[neighborSlot];
                if (neighborKind == KIND_SNOW && neighborLayers > layers) {
                    score += NEIGHBOR_8_WEIGHT[index];
                }
            } else if (neighborY > y && workspace.isOpaqueSolidAt(neighborX, wallSampleY, neighborZ)) {
                score += NEIGHBOR_8_WALL_WEIGHT[index];
            }
        }
        return score;
    }

    private static double exposureScore(Workspace workspace, int x, int y, int z, int layers) {
        double score = 0.0;
        int wallSampleY = (workspace.structureDrifts && layers >= 8 && y + 1 < workspace.level.getMaxBuildHeight())
                ? (y + 1) : y;
        for (int index = 0; index < 8; index++) {
            int neighborX = x + NEIGHBOR_8_X[index];
            int neighborZ = z + NEIGHBOR_8_Z[index];
            int neighborSlot = workspace.ensureColumn(neighborX, neighborZ);
            if (neighborSlot < 0) {
                continue;
            }
            int neighborY = workspace.motionTopY[neighborSlot];
            boolean neighborIsEave = false;
            if (neighborY != y && workspace.structureDrifts
                    && workspace.ensureEave(neighborX, neighborZ)
                    && workspace.eaveBaseY[neighborSlot] == y) {
                neighborY = y;
                neighborIsEave = true;
            }
            if (neighborY == y) {
                byte neighborKind = neighborIsEave
                        ? workspace.eaveKind[neighborSlot]
                        : workspace.columnKind[neighborSlot];
                int neighborLayers = neighborIsEave
                        ? workspace.eaveLayers[neighborSlot]
                        : workspace.columnLayers[neighborSlot];
                if (neighborKind != KIND_BLOCKED && neighborLayers < layers) {
                    score += NEIGHBOR_8_WEIGHT[index];
                }
            } else if (neighborY < y) {
                score += NEIGHBOR_8_WALL_WEIGHT[index];
            } else if (workspace.isOpaqueSolidAt(neighborX, wallSampleY, neighborZ)) {
                score -= NEIGHBOR_8_WALL_WEIGHT[index];
            }
        }
        return score;
    }

    private static boolean addLayerAt(ServerLevel level, Workspace workspace, int x, int y, int z,
                                      boolean updateTerrain) {
        LevelChunk chunk = workspace.getLoadedChunk(x >> 4, z >> 4);
        if (chunk == null) {
            return false;
        }
        int localX = x & 15;
        int localZ = z & 15;
        BlockState current = getBlockStateInChunk(chunk, localX, y, localZ);
        if (current.is(Blocks.SNOW)) {
            int layers = current.getValue(SnowLayerBlock.LAYERS);
            if (layers < 8) {
                BlockPos pos = new BlockPos(x, y, z);
                BlockState updated = current.setValue(SnowLayerBlock.LAYERS, layers + 1);
                Block.pushEntitiesUp(current, updated, level, pos);
                level.setBlockAndUpdate(pos, updated);
                if (updateTerrain) {
                    updateSnowyGroundInChunk(level, chunk, x, y, z);
                }
                return true;
            }
            int aboveY = y + 1;
            if (aboveY >= level.getMaxBuildHeight()) {
                return false;
            }
            BlockState above = getBlockStateInChunk(chunk, localX, aboveY, localZ);
            BlockPos abovePos = new BlockPos(x, aboveY, z);
            if (above.is(Blocks.SNOW)) {
                int aboveLayers = above.getValue(SnowLayerBlock.LAYERS);
                if (aboveLayers >= 8) {
                    return false;
                }
                BlockState updated = above.setValue(SnowLayerBlock.LAYERS, aboveLayers + 1);
                Block.pushEntitiesUp(above, updated, level, abovePos);
                level.setBlockAndUpdate(abovePos, updated);
                return true;
            }
            if (above.isAir()) {
                BlockState snow = Blocks.SNOW.defaultBlockState();
                if (snow.canSurvive(level, abovePos)) {
                    Block.pushEntitiesUp(above, snow, level, abovePos);
                    level.setBlockAndUpdate(abovePos, snow);
                    return true;
                }
            }
            return false;
        }
        if (current.isAir()) {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState snow = Blocks.SNOW.defaultBlockState();
            if (snow.canSurvive(level, pos)) {
                level.setBlockAndUpdate(pos, snow);
                if (updateTerrain) {
                    updateSnowyGroundInChunk(level, chunk, x, y, z);
                }
                return true;
            }
        }
        return false;
    }

    private static boolean removeLayerAt(ServerLevel level, Workspace workspace, int x, int y, int z,
                                         boolean dropResourcesOnEmpty) {
        LevelChunk chunk = workspace.getLoadedChunk(x >> 4, z >> 4);
        if (chunk == null) {
            return false;
        }
        int localX = x & 15;
        int localZ = z & 15;
        if (y + 1 < level.getMaxBuildHeight()) {
            BlockState above = getBlockStateInChunk(chunk, localX, y + 1, localZ);
            if (above.is(Blocks.SNOW)) {
                return removeLayerDirectSingle(level, new BlockPos(x, y + 1, z), above, dropResourcesOnEmpty);
            }
        }
        BlockState current = getBlockStateInChunk(chunk, localX, y, localZ);
        if (!current.is(Blocks.SNOW)) {
            return false;
        }
        return removeLayerDirectSingle(level, new BlockPos(x, y, z), current, dropResourcesOnEmpty);
    }

    private static boolean removeLayerDirect(ServerLevel level, BlockPos pos, BlockState current,
                                             boolean dropResourcesOnEmpty) {
        if (current.is(Blocks.SNOW) && pos.getY() + 1 < level.getMaxBuildHeight()) {
            BlockPos abovePos = pos.above();
            BlockState above = level.getBlockState(abovePos);
            if (above.is(Blocks.SNOW)) {
                return removeLayerDirectSingle(level, abovePos, above, dropResourcesOnEmpty);
            }
        }
        return removeLayerDirectSingle(level, pos, current, dropResourcesOnEmpty);
    }

    private static boolean removeLayerDirectSingle(ServerLevel level, BlockPos pos, BlockState current,
                                                   boolean dropResourcesOnEmpty) {
        int layers = current.getValue(SnowLayerBlock.LAYERS);
        if (layers > 1) {
            BlockState reduced = current.setValue(SnowLayerBlock.LAYERS, layers - 1);
            if (dropResourcesOnEmpty) {
                level.setBlock(pos, reduced, 2);
            } else {
                level.setBlockAndUpdate(pos, reduced);
            }
            return true;
        }
        if (dropResourcesOnEmpty) {
            Block.dropResources(current, level, pos);
        }
        level.removeBlock(pos, false);
        return true;
    }

    private static boolean hasNearbyTallObstacle(ServerLevel level, LevelChunk startChunk,
                                                 int startX, int startY, int startZ) {
        int startChunkX = startX >> 4;
        int startChunkZ = startZ >> 4;
        int minTop = startY + 2;
        for (int index = 0; index < DRIFT_PROBE_OFFSET_X.length; index++) {
            int probeX = startX + DRIFT_PROBE_OFFSET_X[index];
            int probeZ = startZ + DRIFT_PROBE_OFFSET_Z[index];
            int chunkX = probeX >> 4;
            int chunkZ = probeZ >> 4;
            LevelChunk chunk = (chunkX == startChunkX && chunkZ == startChunkZ)
                    ? startChunk
                    : level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk == null) {
                continue;
            }
            int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probeX & 15, probeZ & 15) + 1;
            if (top >= minTop) {
                return true;
            }
        }
        return false;
    }

    private static int resolveOpenSkySnowBase(LevelChunk chunk, int minBuildY, int localX, int localZ) {
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, localX, localZ) + 1;
        BlockState topState = getBlockStateInChunk(chunk, localX, y, localZ);
        if (!topState.isAir() && !topState.is(Blocks.SNOW)) {
            return y;
        }
        for (int step = 0; step < 2 && y > minBuildY; step++) {
            BlockState below = getBlockStateInChunk(chunk, localX, y - 1, localZ);
            if (!below.is(Blocks.SNOW)) {
                break;
            }
            y--;
        }
        return y;
    }

    private static boolean isFullSnowBlockInChunk(LevelChunk chunk, int localX, int y, int localZ) {
        BlockState state = getBlockStateInChunk(chunk, localX, y, localZ);
        return state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) == 8;
    }

    private static boolean hasCardinalOpenSkyAtY(ServerLevel level, LevelChunk centerChunk, int minBuildY,
                                                 int x, int targetY, int z) {
        int centerChunkX = x >> 4;
        int centerChunkZ = z >> 4;
        for (int direction = 0; direction < 4; direction++) {
            int neighborX = x + CARDINAL_X[direction];
            int neighborZ = z + CARDINAL_Z[direction];
            int chunkX = neighborX >> 4;
            int chunkZ = neighborZ >> 4;
            LevelChunk neighborChunk = (chunkX == centerChunkX && chunkZ == centerChunkZ)
                    ? centerChunk
                    : level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (neighborChunk == null) {
                continue;
            }
            int neighborOpenY = resolveOpenSkySnowBase(neighborChunk, minBuildY, neighborX & 15, neighborZ & 15);
            if (neighborOpenY == targetY) {
                return true;
            }
        }
        return false;
    }

    private static int findCardinalEaveSnowY(ServerLevel level, LevelChunk centerChunk, int minBuildY, int maxBuildY,
                                             int x, int openBaseY, int z) {
        int centerChunkX = x >> 4;
        int centerChunkZ = z >> 4;
        int localX = x & 15;
        int localZ = z & 15;
        for (int direction = 0; direction < 4; direction++) {
            int neighborX = x + CARDINAL_X[direction];
            int neighborZ = z + CARDINAL_Z[direction];
            int chunkX = neighborX >> 4;
            int chunkZ = neighborZ >> 4;
            LevelChunk neighborChunk = (chunkX == centerChunkX && chunkZ == centerChunkZ)
                    ? centerChunk
                    : level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (neighborChunk == null) {
                continue;
            }
            int neighborOpenY = resolveOpenSkySnowBase(neighborChunk, minBuildY, neighborX & 15, neighborZ & 15);
            if (neighborOpenY <= minBuildY || neighborOpenY + 2 > openBaseY || neighborOpenY + 1 >= maxBuildY) {
                continue;
            }
            if (getBlockStateInChunk(centerChunk, localX, neighborOpenY, localZ).is(Blocks.SNOW)) {
                return neighborOpenY;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static boolean isSingleColumnExtraSnowEligible(ServerLevel level, LevelChunk chunk,
                                                           int x, int baseY, int layers, int topSampleY, int z,
                                                           BlockPos.MutableBlockPos scratchPos,
                                                           MaterialSample materialScratch) {
        scratchPos.set(x, topSampleY, z);
        if (!CUtils.fastGetBiome(chunk, scratchPos).value().coldEnoughToSnow(scratchPos)) {
            return false;
        }
        float airTemp = (float) WorldTemperature.getTempAtBlock(level, scratchPos, SURROUNDINGS);
        if (airTemp > WorldTemperature.SNOW_REACHES_GROUND) {
            return false;
        }
        return canSnowDepositOnSurface(level, chunk, x, baseY, layers, topSampleY, z,
                airTemp, scratchPos, materialScratch);
    }

    private static boolean canSnowDepositOnSurface(ServerLevel level, LevelChunk chunk,
                                                   int x, int baseY, int layers, int topSampleY, int z,
                                                   double airTempC, BlockPos.MutableBlockPos scratchPos,
                                                   MaterialSample materialScratch) {
        scratchPos.set(x, topSampleY, z);
        if (level.getBrightness(LightLayer.BLOCK, scratchPos) >= EXTRA_SNOW_MAX_BLOCK_LIGHT
                && !MinecraftThermalInput.isThermallyManagedSnow(level, chunk, scratchPos)) {
            return false;
        }
        int substrateY = layers == 0 ? baseY - 1 : (layers <= 8 ? baseY : topSampleY);
        double substrateTempC = airTempC;
        if (substrateY >= level.getMinBuildHeight()) {
            scratchPos.set(x, substrateY, z);
            double sampled = MinecraftThermalInput.materialTemperature(level, chunk, scratchPos, materialScratch);
            if (Double.isFinite(sampled)) {
                if (sampled >= SNOW_SUBSTRATE_MELT_TEMP_C) {
                    return false;
                }
                substrateTempC = sampled;
            }
        }
        double radiantW = MinecraftThermalInput.sampleSurfaceRadiantPowerW(level, x, substrateY, topSampleY, z);
        if (radiantW > 0.0D) {
            double airCoolingW = SNOW_SKIN_AIR_CONDUCTANCE_W_PER_K
                    * Math.max(0.0D, SNOW_SUBSTRATE_MELT_TEMP_C - airTempC);
            double substrateCoolingW = SNOW_SKIN_SUBSTRATE_CONDUCTANCE_W_PER_K
                    * Math.max(0.0D, SNOW_SUBSTRATE_MELT_TEMP_C - substrateTempC);
            if (radiantW >= airCoolingW + substrateCoolingW) {
                return false;
            }
        }
        return true;
    }

    private static boolean needsSnowyGroundUpdate(ServerLevel level, LevelChunk chunk,
                                                  int localX, int snowY, int localZ) {
        int belowY = snowY - 1;
        if (belowY < level.getMinBuildHeight()) {
            return false;
        }
        BlockState ground = getBlockStateInChunk(chunk, localX, belowY, localZ);
        if (FHBlocks.SNOWY_TERRAIN_BLOCKS.containsKey(ground.getBlock())) {
            return true;
        }
        return ground.hasProperty(BlockStateProperties.SNOWY) && !ground.getValue(BlockStateProperties.SNOWY);
    }

    private static void updateSnowyGroundInChunk(ServerLevel level, LevelChunk chunk, int x, int y, int z) {
        int belowY = y - 1;
        if (belowY < level.getMinBuildHeight()) {
            return;
        }
        BlockState ground = getBlockStateInChunk(chunk, x & 15, belowY, z & 15);
        var replacement = FHBlocks.SNOWY_TERRAIN_BLOCKS.get(ground.getBlock());
        if (replacement != null) {
            BlockState snowy = replacement.get().defaultBlockState();
            if (snowy.hasProperty(BlockStateProperties.SNOWY)) {
                snowy = snowy.setValue(BlockStateProperties.SNOWY, true);
            }
            level.setBlockAndUpdate(new BlockPos(x, belowY, z), snowy);
        } else if (ground.hasProperty(BlockStateProperties.SNOWY)
                && !ground.getValue(BlockStateProperties.SNOWY)) {
            level.setBlockAndUpdate(new BlockPos(x, belowY, z), ground.setValue(BlockStateProperties.SNOWY, true));
        }
    }

    private static BlockState getBlockStateInChunk(LevelChunk chunk, int localX, int y, int localZ) {
        LevelChunkSection[] sections = chunk.getSections();
        int sectionIndex = chunk.getSectionIndex(y);
        if (sectionIndex < 0 || sectionIndex >= sections.length) {
            return Blocks.AIR.defaultBlockState();
        }
        LevelChunkSection section = sections[sectionIndex];
        if (section.hasOnlyAir()) {
            return Blocks.AIR.defaultBlockState();
        }
        return section.getBlockState(localX, y & 15, localZ);
    }

    private static double fractalNoise(long seed, double x, double z, int octaves) {
        double sum = 0.0;
        double amplitude = 1.0;
        double total = 0.0;
        double frequency = 1.0;
        for (int octave = 0; octave < octaves; octave++) {
            sum += amplitude * valueNoise(seed, (x * frequency) + (octave * 17.31),
                    (z * frequency) - (octave * 9.77));
            total += amplitude;
            amplitude *= 0.5;
            frequency *= 2.0;
        }
        return sum / total;
    }

    private static double valueNoise(long seed, double x, double z) {
        int cellX = (int) Math.floor(x);
        int cellZ = (int) Math.floor(z);
        double fractionX = smooth(x - cellX);
        double fractionZ = smooth(z - cellZ);
        double north = lerp(lattice(seed, cellX, cellZ), lattice(seed, cellX + 1, cellZ), fractionX);
        double south = lerp(lattice(seed, cellX, cellZ + 1), lattice(seed, cellX + 1, cellZ + 1), fractionX);
        return lerp(north, south, fractionZ);
    }

    private static double lattice(long seed, int x, int z) {
        long hash = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        hash = (hash ^ (hash >>> 30)) * 0xBF58476D1CE4E5B9L;
        hash = (hash ^ (hash >>> 27)) * 0x94D049BB133111EBL;
        hash = hash ^ (hash >>> 31);
        return (hash >>> 11) * 0x1.0p-53;
    }

    private static double smooth(double value) {
        return value * value * (3.0 - (2.0 * value));
    }

    private static double lerp(double start, double end, double fraction) {
        return start + ((end - start) * fraction);
    }

    private static double clampUnit(double value) {
        if (value <= 0.0) {
            return 0.0;
        }
        if (value >= 1.0) {
            return 1.0;
        }
        return value;
    }

    private static double smoothstep(double edge0, double edge1, double value) {
        double fraction = clampUnit((value - edge0) / (edge1 - edge0));
        return fraction * fraction * (3.0 - (2.0 * fraction));
    }

    private static final class Workspace {
        final LevelChunk[] chunkCache = new LevelChunk[CHUNK_CACHE_SIZE];
        final int[] chunkStamp = new int[CHUNK_CACHE_SIZE];

        final int[] columnStamp = new int[SNOW_CACHE_SIZE];
        final int[] motionTopY = new int[SNOW_CACHE_SIZE];
        final byte[] columnKind = new byte[SNOW_CACHE_SIZE];
        final byte[] columnLayers = new byte[SNOW_CACHE_SIZE];
        final boolean[] columnUpperBlocked = new boolean[SNOW_CACHE_SIZE];
        final byte[] eligibility = new byte[SNOW_CACHE_SIZE];

        final int[] structureCapStamp = new int[SNOW_CACHE_SIZE];
        final byte[] structureCap = new byte[SNOW_CACHE_SIZE];

        final int[] eaveStamp = new int[SNOW_CACHE_SIZE];
        final int[] eaveBaseY = new int[SNOW_CACHE_SIZE];
        final byte[] eaveKind = new byte[SNOW_CACHE_SIZE];
        final byte[] eaveLayers = new byte[SNOW_CACHE_SIZE];
        final boolean[] eaveUpperBlocked = new boolean[SNOW_CACHE_SIZE];
        final byte[] eaveCap = new byte[SNOW_CACHE_SIZE];
        final byte[] eaveEligibility = new byte[SNOW_CACHE_SIZE];

        final int[] phaseStamp = new int[SNOW_CACHE_SIZE];
        final double[] phaseValue = new double[SNOW_CACHE_SIZE];

        final int[] shelterStamp = new int[SHELTER_CACHE_SIZE];
        final int[] shelterTopY = new int[SHELTER_CACHE_SIZE];
        final int[] wallHeightStamp = new int[SHELTER_CACHE_SIZE];
        final int[] wallHeightRefY = new int[SHELTER_CACHE_SIZE];
        final byte[] wallHeightValue = new byte[SHELTER_CACHE_SIZE];

        final int[] diskStamp = new int[SNOW_CACHE_SIZE];
        final int[] cellX = new int[DISK_CAPACITY];
        final int[] cellY = new int[DISK_CAPACITY];
        final int[] cellZ = new int[DISK_CAPACITY];
        final int[] cellSlot = new int[DISK_CAPACITY];
        final boolean[] cellIsEave = new boolean[DISK_CAPACITY];

        final int[] biomeBrickStamp = new int[BIOME_BRICK_CACHE_SIZE];
        final int[] biomeBrickX = new int[BIOME_BRICK_CACHE_SIZE];
        final int[] biomeBrickY = new int[BIOME_BRICK_CACHE_SIZE];
        final int[] biomeBrickZ = new int[BIOME_BRICK_CACHE_SIZE];
        final float[] biomeBrickTemp = new float[BIOME_BRICK_CACHE_SIZE];

        final int[] leeOffsetX = new int[LEE_MAX_DISTANCE * 3];
        final int[] leeOffsetZ = new int[LEE_MAX_DISTANCE * 3];
        final double[] leeSideWeight = new double[LEE_MAX_DISTANCE];
        final double[] leeInvWeightSum = new double[LEE_MAX_DISTANCE];
        final int[] bankOffsetX = new int[BANK_MAX_DISTANCE * 3];
        final int[] bankOffsetZ = new int[BANK_MAX_DISTANCE * 3];

        final BlockPos.MutableBlockPos queryPos = new BlockPos.MutableBlockPos();
        final BlockPos.MutableBlockPos belowPos = new BlockPos.MutableBlockPos();
        final BlockPos.MutableBlockPos wallPos = new BlockPos.MutableBlockPos();
        final MaterialSample substrateSample = new MaterialSample();

        ServerLevel level;
        WorldClimate worldClimate;
        float dimensionTemp;
        float absoluteZeroTemp;
        int coverLimit;
        boolean noUnderground;
        boolean structureDrifts;
        int originX;
        int originZ;
        int originChunkX;
        int originChunkZ;
        int startSurfaceY;
        int minPossibleSurfaceY;
        double windX;
        double windZ;
        double cachedWindX = Double.NaN;
        double cachedWindZ = Double.NaN;
        long noiseSeed;
        long structureSeed;
        WeakReference<ServerLevel> cachedSeedLevel;
        long cachedNoiseSeed;
        long cachedStructureSeed;

        int slideEndX;
        int slideEndY;
        int slideEndZ;
        int slideEndSlot;
        boolean slideEndIsEave;

        int stamp = 0;
        int diskVisitStamp = 0;

        void begin(ServerLevel level, LevelChunk centerChunk, int originX, int originZ,
                   int startSurfaceY, int minPossibleSurfaceY, double windX, double windZ,
                   boolean structureDrifts) {
            this.level = level;
            this.worldClimate = WorldClimate.getCapability(level).orElse(null);
            this.dimensionTemp = WorldTemperature.dimension(level);
            this.absoluteZeroTemp = FHConfig.SERVER.CLIMATE.absoluteZeroCelsius.get().floatValue();
            this.coverLimit = ClimateCover.limit();
            this.noUnderground = WorldTemperature.hasNoUnderground(level);
            this.structureDrifts = structureDrifts;
            this.originX = originX;
            this.originZ = originZ;
            this.originChunkX = originX >> 4;
            this.originChunkZ = originZ >> 4;
            this.startSurfaceY = startSurfaceY;
            this.minPossibleSurfaceY = minPossibleSurfaceY;
            this.windX = windX;
            this.windZ = windZ;
            if (windX != this.cachedWindX || windZ != this.cachedWindZ) {
                this.cachedWindX = windX;
                this.cachedWindZ = windZ;
                for (int distance = 1; distance <= LEE_MAX_DISTANCE; distance++) {
                    double sideWeight = Math.max(0.25, 0.85 - (0.04 * distance));
                    this.leeSideWeight[distance - 1] = sideWeight;
                    this.leeInvWeightSum[distance - 1] = 1.0 / (1.0 + (2.0 * sideWeight));
                    int baseIndex = (distance - 1) * 3;
                    for (int offset = -1; offset <= 1; offset++) {
                        int index = baseIndex + (offset + 1);
                        this.leeOffsetX[index] = (int) Math.round(-(windX * distance) - (windZ * offset));
                        this.leeOffsetZ[index] = (int) Math.round(-(windZ * distance) + (windX * offset));
                    }
                }
                for (int distance = 1; distance <= BANK_MAX_DISTANCE; distance++) {
                    int baseIndex = (distance - 1) * 3;
                    for (int offset = -1; offset <= 1; offset++) {
                        int index = baseIndex + (offset + 1);
                        this.bankOffsetX[index] = (int) Math.round((windX * distance) - (windZ * offset));
                        this.bankOffsetZ[index] = (int) Math.round((windZ * distance) + (windX * offset));
                    }
                }
            }
            if (this.cachedSeedLevel == null || this.cachedSeedLevel.get() != level) {
                this.cachedSeedLevel = new WeakReference<>(level);
                long levelSeed = level.getSeed();
                this.cachedNoiseSeed = levelSeed ^ PHASE_NOISE_SEED_SALT;
                this.cachedStructureSeed = levelSeed ^ STRUCTURE_NOISE_SEED_SALT;
            }
            this.noiseSeed = this.cachedNoiseSeed;
            this.structureSeed = this.cachedStructureSeed;
            this.stamp++;
            if (this.stamp == Integer.MAX_VALUE) {
                Arrays.fill(this.chunkStamp, 0);
                Arrays.fill(this.columnStamp, 0);
                Arrays.fill(this.structureCapStamp, 0);
                Arrays.fill(this.eaveStamp, 0);
                Arrays.fill(this.phaseStamp, 0);
                Arrays.fill(this.shelterStamp, 0);
                Arrays.fill(this.wallHeightStamp, 0);
                Arrays.fill(this.biomeBrickStamp, 0);
                this.stamp = 1;
            }
            int centerSlot = (CHUNK_CACHE_RADIUS * CHUNK_CACHE_SIDE) + CHUNK_CACHE_RADIUS;
            this.chunkCache[centerSlot] = centerChunk;
            this.chunkStamp[centerSlot] = this.stamp;
        }

        void beginDisk() {
            this.diskVisitStamp++;
            if (this.diskVisitStamp == Integer.MAX_VALUE) {
                Arrays.fill(this.diskStamp, 0);
                this.diskVisitStamp = 1;
            }
        }

        void releaseChunks() {
            Arrays.fill(this.chunkCache, null);
            this.worldClimate = null;
            this.level = null;
        }

        LevelChunk getLoadedChunk(int chunkX, int chunkZ) {
            int dx = chunkX - this.originChunkX;
            int dz = chunkZ - this.originChunkZ;
            if (dx < -CHUNK_CACHE_RADIUS || dx > CHUNK_CACHE_RADIUS
                    || dz < -CHUNK_CACHE_RADIUS || dz > CHUNK_CACHE_RADIUS) {
                return null;
            }
            int slot = ((dz + CHUNK_CACHE_RADIUS) * CHUNK_CACHE_SIDE) + (dx + CHUNK_CACHE_RADIUS);
            if (this.chunkStamp[slot] == this.stamp) {
                return this.chunkCache[slot];
            }
            LevelChunk loaded = this.level.getChunkSource().getChunkNow(chunkX, chunkZ);
            this.chunkCache[slot] = loaded;
            this.chunkStamp[slot] = this.stamp;
            return loaded;
        }

        int snowSlot(int x, int z) {
            int dx = x - this.originX;
            int dz = z - this.originZ;
            if (dx < -SNOW_CACHE_RADIUS || dx > SNOW_CACHE_RADIUS
                    || dz < -SNOW_CACHE_RADIUS || dz > SNOW_CACHE_RADIUS) {
                return -1;
            }
            return ((dz + SNOW_CACHE_RADIUS) * SNOW_CACHE_SIDE) + (dx + SNOW_CACHE_RADIUS);
        }

        int ensureColumn(int x, int z) {
            int slot = snowSlot(x, z);
            if (slot < 0) {
                return -1;
            }
            if (this.columnStamp[slot] == this.stamp) {
                return this.motionTopY[slot] == Integer.MIN_VALUE ? -1 : slot;
            }
            this.columnStamp[slot] = this.stamp;
            this.eligibility[slot] = ELIGIBILITY_UNKNOWN;
            this.columnUpperBlocked[slot] = false;
            LevelChunk chunk = getLoadedChunk(x >> 4, z >> 4);
            if (chunk == null) {
                this.motionTopY[slot] = Integer.MIN_VALUE;
                this.columnKind[slot] = KIND_BLOCKED;
                this.columnLayers[slot] = 0;
                return -1;
            }
            int localX = x & 15;
            int localZ = z & 15;
            int minBuildY = this.level.getMinBuildHeight();
            int maxBuildY = this.level.getMaxBuildHeight();
            int y = resolveOpenSkySnowBase(chunk, minBuildY, localX, localZ);
            if (y < minBuildY || y >= maxBuildY) {
                this.motionTopY[slot] = Integer.MIN_VALUE;
                this.columnKind[slot] = KIND_BLOCKED;
                this.columnLayers[slot] = 0;
                return -1;
            }
            this.motionTopY[slot] = y;
            BlockState state = getBlockStateInChunk(chunk, localX, y, localZ);
            if (state.is(Blocks.SNOW)) {
                this.columnKind[slot] = KIND_SNOW;
                int lower = state.getValue(SnowLayerBlock.LAYERS);
                if (lower == 8) {
                    if (y + 1 < maxBuildY) {
                        BlockState above = getBlockStateInChunk(chunk, localX, y + 1, localZ);
                        if (above.is(Blocks.SNOW)) {
                            this.columnLayers[slot] = (byte) (8 + above.getValue(SnowLayerBlock.LAYERS));
                        } else if (above.isAir()) {
                            this.columnLayers[slot] = 8;
                        } else {
                            this.columnLayers[slot] = 8;
                            this.columnUpperBlocked[slot] = true;
                        }
                    } else {
                        this.columnLayers[slot] = 8;
                        this.columnUpperBlocked[slot] = true;
                    }
                } else {
                    this.columnLayers[slot] = (byte) lower;
                }
            } else if (state.isAir() && canSnowSurviveInChunk(chunk, x, y, z)) {
                this.columnKind[slot] = KIND_BARE_SNOWABLE;
                this.columnLayers[slot] = 0;
            } else {
                this.columnKind[slot] = KIND_BLOCKED;
                this.columnLayers[slot] = 0;
            }
            return slot;
        }

        int openSkyBaseY(int x, int z) {
            int slot = snowSlot(x, z);
            if (slot >= 0) {
                int resolved = ensureColumn(x, z);
                return resolved < 0 ? Integer.MIN_VALUE : this.motionTopY[resolved];
            }
            LevelChunk chunk = getLoadedChunk(x >> 4, z >> 4);
            if (chunk == null) {
                return Integer.MIN_VALUE;
            }
            int minBuildY = this.level.getMinBuildHeight();
            int y = resolveOpenSkySnowBase(chunk, minBuildY, x & 15, z & 15);
            if (y < minBuildY || y >= this.level.getMaxBuildHeight()) {
                return Integer.MIN_VALUE;
            }
            return y;
        }

        boolean ensureEave(int x, int z) {
            int slot = snowSlot(x, z);
            if (slot < 0) {
                return false;
            }
            if (this.eaveStamp[slot] == this.stamp) {
                return this.eaveBaseY[slot] != Integer.MIN_VALUE;
            }
            this.eaveStamp[slot] = this.stamp;
            this.eaveBaseY[slot] = Integer.MIN_VALUE;
            this.eaveKind[slot] = KIND_BLOCKED;
            this.eaveLayers[slot] = 0;
            this.eaveUpperBlocked[slot] = false;
            this.eaveCap[slot] = (byte) MAX_EXTRA_SNOW_LAYERS;
            this.eaveEligibility[slot] = ELIGIBILITY_UNKNOWN;
            if (!this.structureDrifts) {
                return false;
            }
            int openSlot = ensureColumn(x, z);
            if (openSlot < 0) {
                return false;
            }
            int topY = this.motionTopY[openSlot];
            LevelChunk chunk = getLoadedChunk(x >> 4, z >> 4);
            if (chunk == null) {
                return false;
            }
            int lastTestedY = Integer.MIN_VALUE;
            for (int direction = 0; direction < 4; direction++) {
                int neighborX = x + CARDINAL_X[direction];
                int neighborZ = z + CARDINAL_Z[direction];
                int openY = openSkyBaseY(neighborX, neighborZ);
                if (openY == Integer.MIN_VALUE || openY == lastTestedY || openY + 2 > topY) {
                    continue;
                }
                if (Math.abs(openY - this.startSurfaceY) > MAX_TOTAL_DELTA_Y) {
                    continue;
                }
                lastTestedY = openY;
                if (!isGeometricEaveBody(chunk, x, openY, z)) {
                    continue;
                }
                double extra = computeStructureDriftExtra(x, z, openY);
                if (extra < EAVE_MIN_DRIFT_EXTRA) {
                    continue;
                }
                this.eaveBaseY[slot] = openY;
                this.eaveCap[slot] = (byte) clampStructureCap(extra);
                int localX = x & 15;
                int localZ = z & 15;
                BlockState atGround = getBlockStateInChunk(chunk, localX, openY, localZ);
                if (atGround.is(Blocks.SNOW)) {
                    this.eaveKind[slot] = KIND_SNOW;
                    int lower = atGround.getValue(SnowLayerBlock.LAYERS);
                    if (lower == 8) {
                        BlockState above = getBlockStateInChunk(chunk, localX, openY + 1, localZ);
                        if (above.is(Blocks.SNOW)) {
                            this.eaveLayers[slot] = (byte) (8 + above.getValue(SnowLayerBlock.LAYERS));
                        } else {
                            this.eaveLayers[slot] = 8;
                        }
                    } else {
                        this.eaveLayers[slot] = (byte) lower;
                    }
                } else {
                    this.eaveKind[slot] = KIND_BARE_SNOWABLE;
                    this.eaveLayers[slot] = 0;
                }
                return true;
            }
            return false;
        }

        boolean isQualifiedEaveAt(int x, int surface, int z) {
            if (!isGeometricEaveAt(x, z, surface)) {
                return false;
            }
            return computeStructureDriftExtra(x, z, surface) >= EAVE_MIN_DRIFT_EXTRA;
        }

        private boolean isGeometricEaveAt(int x, int z, int surface) {
            int topY = openSkyBaseY(x, z);
            if (topY == Integer.MIN_VALUE || surface + 2 > topY) {
                return false;
            }
            LevelChunk chunk = getLoadedChunk(x >> 4, z >> 4);
            if (chunk == null) {
                return false;
            }
            boolean hasOpenNeighbor = false;
            for (int direction = 0; direction < 4; direction++) {
                int neighborX = x + CARDINAL_X[direction];
                int neighborZ = z + CARDINAL_Z[direction];
                if (openSkyBaseY(neighborX, neighborZ) == surface) {
                    hasOpenNeighbor = true;
                    break;
                }
            }
            if (!hasOpenNeighbor) {
                return false;
            }
            return isGeometricEaveBody(chunk, x, surface, z);
        }

        private boolean isGeometricEaveBody(LevelChunk chunk, int x, int surface, int z) {
            int minBuildY = this.level.getMinBuildHeight();
            int maxBuildY = this.level.getMaxBuildHeight();
            if (surface <= minBuildY || surface + 1 >= maxBuildY) {
                return false;
            }
            int localX = x & 15;
            int localZ = z & 15;
            BlockState atGround = getBlockStateInChunk(chunk, localX, surface, localZ);
            if (!atGround.isAir() && !atGround.is(Blocks.SNOW)) {
                return false;
            }
            BlockState aboveGround = getBlockStateInChunk(chunk, localX, surface + 1, localZ);
            if (!aboveGround.isAir() && !aboveGround.is(Blocks.SNOW)) {
                return false;
            }
            if (!canSnowSurviveInChunk(chunk, x, surface, z)) {
                return false;
            }
            if (isDoorwayOpening(x, z, surface)) {
                return false;
            }
            for (int direction = 0; direction < 4; direction++) {
                int wallX = x + CARDINAL_X[direction];
                int wallZ = z + CARDINAL_Z[direction];
                if (structureWallHeight(wallX, wallZ, surface) >= 2
                        && countCardinalStructureWalls(wallX, wallZ, surface) > 0) {
                    return true;
                }
            }
            return false;
        }

        int ensureStructureCap(int x, int surface, int z, int slot) {
            if (!this.structureDrifts) {
                return MAX_EXTRA_SNOW_LAYERS;
            }
            if (this.structureCapStamp[slot] == this.stamp) {
                return this.structureCap[slot];
            }
            this.structureCapStamp[slot] = this.stamp;
            double extra = computeStructureDriftExtra(x, z, surface);
            int cap = clampStructureCap(extra);
            this.structureCap[slot] = (byte) cap;
            return cap;
        }

        private static int clampStructureCap(double extra) {
            int cap = MAX_EXTRA_SNOW_LAYERS + (int) Math.round(extra);
            if (cap < MAX_EXTRA_SNOW_LAYERS) {
                return MAX_EXTRA_SNOW_LAYERS;
            }
            if (cap > MAX_STRUCTURE_SNOW_LAYERS) {
                return MAX_STRUCTURE_SNOW_LAYERS;
            }
            return cap;
        }

        private double computeStructureDriftExtra(int x, int z, int surface) {
            if (surface < this.level.getMinBuildHeight() || surface >= this.level.getMaxBuildHeight()) {
                return 0.0;
            }
            double best = 0.0;
            for (int index = 0; index < STRUCTURE_EMITTER_DX.length; index++) {
                int wallX = x + STRUCTURE_EMITTER_DX[index];
                int wallZ = z + STRUCTURE_EMITTER_DZ[index];
                int wallHeight = structureWallHeight(wallX, wallZ, surface);
                if (wallHeight < 2) {
                    continue;
                }
                boolean hasWest = structureWallHeight(wallX - 1, wallZ, surface) >= 2;
                boolean hasEast = structureWallHeight(wallX + 1, wallZ, surface) >= 2;
                boolean hasNorth = structureWallHeight(wallX, wallZ - 1, surface) >= 2;
                boolean hasSouth = structureWallHeight(wallX, wallZ + 1, surface) >= 2;
                if (!hasWest && !hasEast && !hasNorth && !hasSouth) {
                    continue;
                }
                double normalX = 0.0;
                double normalZ = 0.0;
                if (z > wallZ && !hasSouth) {
                    normalZ += 1.0;
                } else if (z < wallZ && !hasNorth) {
                    normalZ -= 1.0;
                }
                if (x > wallX && !hasEast) {
                    normalX += 1.0;
                } else if (x < wallX && !hasWest) {
                    normalX -= 1.0;
                }
                double normalLength = Math.sqrt((normalX * normalX) + (normalZ * normalZ));
                if (normalLength <= 1.0e-6) {
                    continue;
                }
                double wallWindDot = ((normalX / normalLength) * PREVAILING_WIND_X)
                        + ((normalZ / normalLength) * PREVAILING_WIND_Z);
                boolean isLeeward = STRUCTURE_EMITTER_LEEWARD[index];
                if (isLeeward) {
                    if (wallWindDot <= 0.35) {
                        continue;
                    }
                } else if (wallWindDot >= -0.50) {
                    continue;
                }
                double heightFactor;
                if (wallHeight == 2) {
                    heightFactor = 0.65;
                } else if (wallHeight == 3) {
                    heightFactor = 0.90;
                } else {
                    heightFactor = 1.0;
                }
                boolean outsideCorner = (hasWest || hasEast) && (hasNorth || hasSouth)
                        && !(hasWest && hasEast) && !(hasNorth && hasSouth);
                double spanFactor = outsideCorner ? 0.68 : 1.0;
                double rawNoise = fractalNoise(this.structureSeed, (wallX / 7.5) + 2.3,
                        (wallZ / 7.5) - 4.1, 2);
                double wave = 0.12 + (0.88 * smoothstep(0.18, 0.82, rawNoise));
                double rayFactor = STRUCTURE_EMITTER_RAY_FACTOR[index];
                double offset = STRUCTURE_EMITTER_OFFSET[index];
                double contribution = 0.0;
                if (isLeeward) {
                    double faceFactor = smoothstep(0.35, 0.80, wallWindDot);
                    double peak = STRUCTURE_MAX_EXTRA * heightFactor * spanFactor * wave * faceFactor * rayFactor;
                    double reach = peak / STRUCTURE_SLOPE;
                    if (reach > 0.05 && offset < reach) {
                        double t = 1.0 - (offset / reach);
                        contribution = peak * Math.pow(t, 1.25);
                    }
                } else {
                    double faceFactor = smoothstep(0.50, 0.90, -wallWindDot);
                    double peak = (STRUCTURE_MAX_EXTRA * 0.28) * heightFactor * spanFactor * wave
                            * faceFactor * rayFactor;
                    double reach = peak / (STRUCTURE_SLOPE * 1.55);
                    if (reach > 0.05 && offset < reach) {
                        double t = 1.0 - (offset / reach);
                        contribution = peak * Math.pow(t, 1.30);
                    }
                }
                if (contribution > best && hasOpenDriftPath(wallX, wallZ, x, z, surface)) {
                    best = contribution;
                }
            }
            if (best > 0.35) {
                double windAlong = (x * PREVAILING_WIND_X) + (z * PREVAILING_WIND_Z);
                double windAcross = (-x * PREVAILING_WIND_Z) + (z * PREVAILING_WIND_X);
                double tailNoise = fractalNoise(this.structureSeed, (windAlong / 10.0) + 7.1,
                        (windAcross / 4.8) - 2.3, 2);
                double tailScale = 0.82 + (0.36 * smoothstep(0.20, 0.80, tailNoise));
                best *= tailScale;
            }
            if (best > 0.35) {
                double cornerPocket = concaveCornerPocket(x, z, surface);
                if (cornerPocket > 0.0) {
                    best = Math.min(STRUCTURE_MAX_EXTRA + 1.0, best + (4.0 * cornerPocket));
                }
            }
            if (best > 0.0) {
                best *= doorwayClearanceFactor(x, z, surface);
            }
            return best;
        }

        private boolean isStructureWallBlockAt(int x, int y, int z) {
            if (y < this.level.getMinBuildHeight() || y >= this.level.getMaxBuildHeight()) {
                return false;
            }
            LevelChunk chunk = getLoadedChunk(x >> 4, z >> 4);
            if (chunk == null) {
                return false;
            }
            return isStructureWallBlockInChunk(chunk, x, y, z);
        }

        private boolean isStructureWallBlockInChunk(LevelChunk chunk, int x, int y, int z) {
            BlockState state = getBlockStateInChunk(chunk, x & 15, y, z & 15);
            if (state.isAir() || state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK)
                    || state.is(Blocks.POWDER_SNOW)) {
                return false;
            }
            this.wallPos.set(x, y, z);
            return state.isSolidRender(this.level, this.wallPos);
        }

        private int structureWallHeight(int x, int z, int surface) {
            int dx = x - this.originX;
            int dz = z - this.originZ;
            int slot = -1;
            if (dx >= -SHELTER_CACHE_RADIUS && dx <= SHELTER_CACHE_RADIUS
                    && dz >= -SHELTER_CACHE_RADIUS && dz <= SHELTER_CACHE_RADIUS) {
                slot = ((dz + SHELTER_CACHE_RADIUS) * SHELTER_CACHE_SIDE) + (dx + SHELTER_CACHE_RADIUS);
                if (this.wallHeightStamp[slot] == this.stamp && this.wallHeightRefY[slot] == surface) {
                    return this.wallHeightValue[slot];
                }
            }
            int top = ensureShelterTop(x, z);
            int height = 0;
            if (top >= surface + 2) {
                LevelChunk chunk = getLoadedChunk(x >> 4, z >> 4);
                if (chunk != null) {
                    int maxBuildY = this.level.getMaxBuildHeight();
                    for (int deltaY = 0; deltaY < 4; deltaY++) {
                        int y = surface + deltaY;
                        if (y >= maxBuildY) {
                            break;
                        }
                        if (!isStructureWallBlockInChunk(chunk, x, y, z)) {
                            break;
                        }
                        height++;
                    }
                }
            }
            if (slot >= 0) {
                this.wallHeightStamp[slot] = this.stamp;
                this.wallHeightRefY[slot] = surface;
                this.wallHeightValue[slot] = (byte) height;
            }
            return height;
        }

        private int countCardinalStructureWalls(int x, int z, int surface) {
            int count = 0;
            for (int direction = 0; direction < 4; direction++) {
                if (structureWallHeight(x + CARDINAL_X[direction], z + CARDINAL_Z[direction], surface) >= 2) {
                    count++;
                }
            }
            return count;
        }

        private boolean hasOpenDriftPath(int wallX, int wallZ, int targetX, int targetZ, int surface) {
            int steps = Math.max(Math.abs(targetX - wallX), Math.abs(targetZ - wallZ));
            for (int step = 1; step < steps; step++) {
                double fraction = step / (double) steps;
                int sampleX = (int) Math.round(wallX + ((targetX - wallX) * fraction));
                int sampleZ = (int) Math.round(wallZ + ((targetZ - wallZ) * fraction));
                if ((sampleX == wallX && sampleZ == wallZ) || (sampleX == targetX && sampleZ == targetZ)) {
                    continue;
                }
                if (isStructureWallBlockAt(sampleX, surface, sampleZ)) {
                    return false;
                }
                int sampleTop = openSkyBaseY(sampleX, sampleZ);
                if (sampleTop == Integer.MIN_VALUE) {
                    return false;
                }
                if (sampleTop > surface + 1 && !isGeometricEaveAt(sampleX, sampleZ, surface)) {
                    return false;
                }
            }
            return true;
        }

        private double concaveCornerPocket(int x, int z, int surface) {
            double wallX = 0.0;
            if (structureWallHeight(x - 1, z, surface) >= 2 || structureWallHeight(x + 1, z, surface) >= 2) {
                wallX = 1.0;
            } else if ((structureWallHeight(x - 2, z, surface) >= 2 && !isStructureWallBlockAt(x - 1, surface, z))
                    || (structureWallHeight(x + 2, z, surface) >= 2 && !isStructureWallBlockAt(x + 1, surface, z))) {
                wallX = 0.55;
            }
            if (wallX <= 0.0) {
                return 0.0;
            }
            double wallZ = 0.0;
            if (structureWallHeight(x, z - 1, surface) >= 2 || structureWallHeight(x, z + 1, surface) >= 2) {
                wallZ = 1.0;
            } else if ((structureWallHeight(x, z - 2, surface) >= 2 && !isStructureWallBlockAt(x, surface, z - 1))
                    || (structureWallHeight(x, z + 2, surface) >= 2 && !isStructureWallBlockAt(x, surface, z + 1))) {
                wallZ = 0.65;
            } else if ((structureWallHeight(x, z - 3, surface) >= 2
                    && !isStructureWallBlockAt(x, surface, z - 1)
                    && !isStructureWallBlockAt(x, surface, z - 2))
                    || (structureWallHeight(x, z + 3, surface) >= 2
                    && !isStructureWallBlockAt(x, surface, z + 1)
                    && !isStructureWallBlockAt(x, surface, z + 2))) {
                wallZ = 0.35;
            }
            return wallX * wallZ;
        }

        private boolean isDoorwayOpening(int x, int z, int surface) {
            if (surface + 2 >= this.level.getMaxBuildHeight()) {
                return false;
            }
            if (isStructureWallBlockAt(x, surface, z) || isStructureWallBlockAt(x, surface + 1, z)) {
                return false;
            }
            if (!isStructureWallBlockAt(x, surface + 2, z)) {
                return false;
            }
            boolean ewFlanked = structureWallHeight(x - 1, z, surface) >= 2
                    && structureWallHeight(x + 1, z, surface) >= 2;
            boolean nsFlanked = structureWallHeight(x, z - 1, surface) >= 2
                    && structureWallHeight(x, z + 1, surface) >= 2;
            return ewFlanked || nsFlanked;
        }

        private double doorwayClearanceFactor(int x, int z, int surface) {
            if (surface + 2 >= this.level.getMaxBuildHeight()) {
                return 1.0;
            }
            double factor = 1.0;
            for (int direction = 0; direction < 4; direction++) {
                int stepX = CARDINAL_X[direction];
                int stepZ = CARDINAL_Z[direction];
                for (int distance = 1; distance <= 2; distance++) {
                    if (distance == 2 && isStructureWallBlockAt(x + stepX, surface, z + stepZ)) {
                        continue;
                    }
                    int doorX = x + (stepX * distance);
                    int doorZ = z + (stepZ * distance);
                    if (isStructureWallBlockAt(doorX, surface, doorZ)
                            || isStructureWallBlockAt(doorX, surface + 1, doorZ)) {
                        continue;
                    }
                    if (!isStructureWallBlockAt(doorX, surface + 2, doorZ)) {
                        continue;
                    }
                    int sideX = stepZ;
                    int sideZ = stepX;
                    boolean sideA = structureWallHeight(doorX + sideX, doorZ + sideZ, surface) >= 2;
                    boolean sideB = structureWallHeight(doorX - sideX, doorZ - sideZ, surface) >= 2;
                    if (sideA && sideB) {
                        factor = Math.min(factor, distance == 1 ? 0.12 : 0.45);
                    }
                }
            }
            return factor;
        }

        boolean canSnowSurviveInChunk(LevelChunk chunk, int x, int y, int z) {
            int belowY = y - 1;
            if (belowY < this.level.getMinBuildHeight()) {
                return false;
            }
            BlockState below = getBlockStateInChunk(chunk, x & 15, belowY, z & 15);
            if (below.is(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON)) {
                return false;
            }
            if (below.is(BlockTags.SNOW_LAYER_CAN_SURVIVE_ON)) {
                return true;
            }
            if (below.is(Blocks.SNOW) && below.getValue(SnowLayerBlock.LAYERS) == 8) {
                return true;
            }
            this.belowPos.set(x, belowY, z);
            if (below.isCollisionShapeFullBlock(this.level, this.belowPos)) {
                return true;
            }
            return Block.isFaceFull(below.getCollisionShape(this.level, this.belowPos), Direction.UP);
        }

        float sampleSurroundingsTemp(LevelChunk chunk, int x, int y, int z) {
            int brickX = x >> 2;
            int brickY = y >> 2;
            int brickZ = z >> 2;
            int brickSlot = (brickX + (brickZ * 3) + (brickY * 5)) & BIOME_BRICK_CACHE_MASK;
            float biomeTemp;
            if (this.biomeBrickStamp[brickSlot] == this.stamp
                    && this.biomeBrickX[brickSlot] == brickX
                    && this.biomeBrickY[brickSlot] == brickY
                    && this.biomeBrickZ[brickSlot] == brickZ) {
                biomeTemp = this.biomeBrickTemp[brickSlot];
            } else {
                biomeTemp = WorldTemperature.naturalBiome(this.level, this.queryPos);
                this.biomeBrickStamp[brickSlot] = this.stamp;
                this.biomeBrickX[brickSlot] = brickX;
                this.biomeBrickY[brickSlot] = brickY;
                this.biomeBrickZ[brickSlot] = brickZ;
                this.biomeBrickTemp[brickSlot] = biomeTemp;
            }
            float climateTemp;
            if (this.worldClimate == null) {
                climateTemp = 0.0F;
            } else {
                int cover = ((ClimateCoverChunk) chunk).frostedheart$getClimateCover()
                        .coverAbove(chunk, x, y, z, this.coverLimit);
                climateTemp = cover == 0
                        ? this.worldClimate.getTemp(this.queryPos)
                        : this.worldClimate.getCoveredTemp(this.queryPos, cover);
            }
            float natural = Math.max(this.absoluteZeroTemp,
                    this.dimensionTemp + biomeTemp + WorldTemperature.altitude(y, this.noUnderground) + climateTemp);
            return (float) MinecraftThermalInput.sampleAirTemperature(this.level, this.queryPos, natural);
        }

        boolean isEligible(int x, int z, int slot, boolean isEave, int mode) {
            byte[] eligibilityArray = isEave ? this.eaveEligibility : this.eligibility;
            byte cached = eligibilityArray[slot];
            if (cached != ELIGIBILITY_UNKNOWN) {
                return cached == ELIGIBILITY_VALID;
            }
            int y = isEave ? this.eaveBaseY[slot] : this.motionTopY[slot];
            if (y == Integer.MIN_VALUE) {
                eligibilityArray[slot] = ELIGIBILITY_INVALID;
                return false;
            }
            LevelChunk chunk = getLoadedChunk(x >> 4, z >> 4);
            if (chunk == null) {
                eligibilityArray[slot] = ELIGIBILITY_INVALID;
                return false;
            }
            int layers = isEave ? this.eaveLayers[slot] : this.columnLayers[slot];
            int maxBuildY = this.level.getMaxBuildHeight();
            int topSampleY = (layers >= 8 && y + 1 < maxBuildY) ? (y + 1) : y;
            boolean valid;
            if (mode == MODE_BASE_ACCUMULATE) {
                this.queryPos.set(x, topSampleY, z);
                float airTemp = sampleSurroundingsTemp(chunk, x, topSampleY, z);
                valid = airTemp < WorldTemperature.SNOW_REACHES_GROUND
                        && canSnowDepositOnSurface(this.level, chunk, x, y, layers, topSampleY, z,
                                airTemp, this.queryPos, this.substrateSample);
            } else if (mode == MODE_EXTRA_ACCUMULATE) {
                this.queryPos.set(x, topSampleY, z);
                if (!CUtils.fastGetBiome(chunk, this.queryPos).value().coldEnoughToSnow(this.queryPos)) {
                    valid = false;
                } else {
                    float airTemp = sampleSurroundingsTemp(chunk, x, topSampleY, z);
                    valid = airTemp <= WorldTemperature.SNOW_REACHES_GROUND
                            && canSnowDepositOnSurface(this.level, chunk, x, y, layers, topSampleY, z,
                                    airTemp, this.queryPos, this.substrateSample);
                }
            } else if (mode == MODE_AMBIENT_THAW) {
                this.queryPos.set(x, y, z);
                boolean managed = MinecraftThermalInput.isThermallyManagedSnow(this.level, chunk, this.queryPos);
                if (!managed && layers > 8 && y + 1 < maxBuildY) {
                    this.queryPos.set(x, y + 1, z);
                    managed = MinecraftThermalInput.isThermallyManagedSnow(this.level, chunk, this.queryPos);
                }
                int ambientTempY = (layers > 8 && y + 1 < maxBuildY) ? (y + 1) : y;
                this.queryPos.set(x, ambientTempY, z);
                valid = !managed && sampleSurroundingsTemp(chunk, x, ambientTempY, z)
                        >= WorldTemperature.WATER_ICE_MELTS;
            } else {
                this.queryPos.set(x, y, z);
                boolean managed = MinecraftThermalInput.isThermallyManagedSnow(this.level, chunk, this.queryPos);
                int light = this.level.getBrightness(LightLayer.BLOCK, this.queryPos);
                if (layers >= 8 && y + 1 < maxBuildY) {
                    this.queryPos.set(x, y + 1, z);
                    if (!managed && layers > 8) {
                        managed = MinecraftThermalInput.isThermallyManagedSnow(this.level, chunk, this.queryPos);
                    }
                    light = Math.max(light, this.level.getBrightness(LightLayer.BLOCK, this.queryPos));
                }
                valid = !managed && light > BLOCK_LIGHT_MELT_THRESHOLD;
            }
            eligibilityArray[slot] = valid ? ELIGIBILITY_VALID : ELIGIBILITY_INVALID;
            return valid;
        }

        boolean isOpaqueSolidAt(int x, int y, int z) {
            if (y < this.level.getMinBuildHeight() || y >= this.level.getMaxBuildHeight()) {
                return false;
            }
            LevelChunk chunk = getLoadedChunk(x >> 4, z >> 4);
            if (chunk == null) {
                return false;
            }
            BlockState state = getBlockStateInChunk(chunk, x & 15, y, z & 15);
            if (state.isAir() || state.is(Blocks.SNOW)) {
                return false;
            }
            this.wallPos.set(x, y, z);
            return state.isSolidRender(this.level, this.wallPos);
        }

        int ensureShelterTop(int x, int z) {
            int dx = x - this.originX;
            int dz = z - this.originZ;
            if (dx < -SHELTER_CACHE_RADIUS || dx > SHELTER_CACHE_RADIUS
                    || dz < -SHELTER_CACHE_RADIUS || dz > SHELTER_CACHE_RADIUS) {
                return Integer.MIN_VALUE;
            }
            int slot = ((dz + SHELTER_CACHE_RADIUS) * SHELTER_CACHE_SIDE) + (dx + SHELTER_CACHE_RADIUS);
            if (this.shelterStamp[slot] == this.stamp) {
                return this.shelterTopY[slot];
            }
            this.shelterStamp[slot] = this.stamp;
            LevelChunk chunk = getLoadedChunk(x >> 4, z >> 4);
            if (chunk == null) {
                this.shelterTopY[slot] = Integer.MIN_VALUE;
                return Integer.MIN_VALUE;
            }
            int localX = x & 15;
            int localZ = z & 15;
            int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, localX, localZ) + 1;
            int minBuildY = this.level.getMinBuildHeight();
            for (int step = 0; step < 2 && top > this.minPossibleSurfaceY && top > minBuildY; step++) {
                BlockState topBlock = getBlockStateInChunk(chunk, localX, top - 1, localZ);
                if (!topBlock.is(Blocks.SNOW)) {
                    break;
                }
                top--;
            }
            this.shelterTopY[slot] = top;
            return top;
        }

        double ensurePhaseWind(int x, int z, int slot) {
            if (this.phaseStamp[slot] == this.stamp) {
                return this.phaseValue[slot];
            }
            this.phaseStamp[slot] = this.stamp;
            int surface = this.motionTopY[slot];
            double along = (x * this.windX) + (z * this.windZ);
            double across = (-x * this.windZ) + (z * this.windX);
            double warp = (fractalNoise(this.noiseSeed, (x / 14.0) + 11.3, (z / 14.0) - 4.7, 2) - 0.5) * 3.5;
            double wave = fractalNoise(this.noiseSeed, (along + warp) / 22.0, (across + (warp * 0.5)) / 10.0, 2);
            double base = 1.3 * smoothstep(0.2, 0.8, wave);

            double lee = 0.0;
            for (int distance = 1; distance <= LEE_MAX_DISTANCE; distance++) {
                if ((3.5 - (distance * 0.30)) <= lee) {
                    break;
                }
                double obstacle = taperedObstacleHeight(x, z, surface, distance);
                lee = Math.max(lee, clampUnit(obstacle - (distance * 0.30)));
                if (lee >= 1.0) {
                    break;
                }
            }
            double bank = 0.0;
            if ((base + (1.1 * lee)) < MAX_PHASE_LEAD) {
                for (int distance = 1; distance <= BANK_MAX_DISTANCE; distance++) {
                    double obstacle = obstacleHeight(x, z, surface, distance);
                    bank = Math.max(bank, clampUnit(obstacle - (distance - 1)));
                    if (bank >= 1.0) {
                        break;
                    }
                }
            }
            double phase = base + (1.1 * lee) + (0.5 * bank);
            if (phase < 0.0) {
                phase = 0.0;
            } else if (phase > MAX_PHASE_LEAD) {
                phase = MAX_PHASE_LEAD;
            }
            this.phaseValue[slot] = phase;
            return phase;
        }

        private double taperedObstacleHeight(int originX, int originZ, int surface, int distance) {
            double sideWeight = this.leeSideWeight[distance - 1];
            int baseIndex = (distance - 1) * 3;
            double sum = 0.0;
            for (int lane = 0; lane < 3; lane++) {
                int index = baseIndex + lane;
                int top = ensureShelterTop(originX + this.leeOffsetX[index], originZ + this.leeOffsetZ[index]);
                if (top == Integer.MIN_VALUE) {
                    continue;
                }
                int height = top - surface;
                if (height > 0) {
                    double weight = lane == 1 ? 1.0 : sideWeight;
                    sum += weight * Math.min(3.5, height);
                }
            }
            return sum * this.leeInvWeightSum[distance - 1];
        }

        private double obstacleHeight(int originX, int originZ, int surface, int distance) {
            int baseIndex = (distance - 1) * 3;
            double sum = 0.0;
            for (int lane = 0; lane < 3; lane++) {
                int index = baseIndex + lane;
                int top = ensureShelterTop(originX + this.bankOffsetX[index], originZ + this.bankOffsetZ[index]);
                if (top == Integer.MIN_VALUE) {
                    continue;
                }
                int height = top - surface;
                if (height > 0) {
                    sum += Math.min(3, height);
                }
            }
            return sum / 3.0;
        }
    }
}
