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
 * Stateless two-phase wind-drift and cohesion rules for surface snow accumulation and thawing.
 *
 * <p>Each pick slides up to {@link #WALK_STEPS} steps along the 8-neighborhood using a wind-aligned
 * phase field (seeded 2D fractal noise plus solid-obstacle lee and windward banking), then runs a
 * cohesive polish over the connected radius-{@link #POLISH_RADIUS} surface disk. All cross-chunk
 * reads use {@code getChunkNow} so unloaded chunks are never forced, and reusable scratch buffers
 * keep warm picks allocation-free.</p>
 */
public final class SnowAccumulationRules {
    /** Maximum layer depth produced by weather snow accumulation. */
    public static final int MAX_EXTRA_SNOW_LAYERS = 5;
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
    /** Inverse probability per chunk tick of probing a column for ambient warm thaw. */
    public static final int AMBIENT_THAW_CHECK_INTERVAL = 4;
    /** Minimum acceptance probability at the melting threshold (combined with probe interval = 1/16 per tick). */
    public static final double AMBIENT_THAW_MIN_CHANCE = 0.25;
    /** Degrees Celsius above the melting point where scheduled ambient thaw reaches its full probe rate. */
    public static final double AMBIENT_THAW_FULL_RATE_DELTA_C = 15.0;

    private static final double SCORE_EPSILON = 1.0e-6;
    private static final long PHASE_NOISE_SEED_SALT = 0x5C0197L;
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

    private static final ThreadLocal<Workspace> WORKSPACE = ThreadLocal.withInitial(Workspace::new);

    private SnowAccumulationRules() {
    }

    /**
     * Checks whether the given block is an open-sky surface snow layer sitting at {@code MOTION_BLOCKING}.
     */
    public static boolean isOpenSkySurfaceSnow(LevelChunk chunk, BlockPos position, BlockState state) {
        if (!state.is(Blocks.SNOW)) {
            return false;
        }
        int motionTopY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,
                position.getX() & 15, position.getZ() & 15) + 1;
        return position.getY() == motionTopY;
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
        int startY = centerChunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1;
        workspace.begin(level, centerChunk, x, z, startY, windX, windZ);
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
        int startY = startChunk.getHeight(Heightmap.Types.MOTION_BLOCKING, startX & 15, startZ & 15) + 1;
        if (startY < level.getMinBuildHeight() || startY >= level.getMaxBuildHeight()) {
            return false;
        }
        BlockState startState = getBlockStateInChunk(startChunk, startX & 15, startY, startZ & 15);
        boolean isBare = startState.isAir();
        boolean isSnow = startState.is(Blocks.SNOW);
        if (!isBare && !isSnow) {
            return false;
        }
        if (isSnow && startState.getValue(SnowLayerBlock.LAYERS) >= cap) {
            return false;
        }
        Workspace workspace = WORKSPACE.get();
        double direction = windDirection(level);
        workspace.begin(level, startChunk, startX, startZ, startY - MAX_TOTAL_DELTA_Y,
                Math.cos(direction), Math.sin(direction));
        try {
            int startSlot = workspace.ensureColumn(startX, startZ);
            if (startSlot < 0 || workspace.columnKind[startSlot] == KIND_BLOCKED) {
                return false;
            }
            if (!workspace.isEligible(startX, startZ, startSlot, MODE_BASE_ACCUMULATE)) {
                return false;
            }
            RandomSource random = level.random;
            int endSlot = slideAlongPhase(workspace, startX, startY, startZ, startSlot, false,
                    MODE_BASE_ACCUMULATE, random);
            int endX = workspace.slotToX(endSlot);
            int endZ = workspace.slotToZ(endSlot);
            int endY = workspace.motionTopY[endSlot];
            int cellCount = collectConnectedDisk(workspace, endX, endY, endZ, startY, false, MODE_BASE_ACCUMULATE);
            int chosen = selectBestAccumulateCandidate(workspace, cellCount, endX, endY, endZ, cap,
                    MODE_BASE_ACCUMULATE, random);
            if (chosen < 0) {
                return false;
            }
            return addLayerAt(level, workspace, workspace.cellX[chosen], workspace.cellY[chosen],
                    workspace.cellZ[chosen]);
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
     * and updating the snowy terrain block underneath.
     *
     * @return {@code true} if a snow layer was added
     */
    public static boolean tryAccumulateExtraSnow(ServerLevel level, LevelChunk startChunk, int startX, int startZ) {
        if (!level.isRaining()) {
            return false;
        }
        int localX = startX & 15;
        int localZ = startZ & 15;
        int startY = startChunk.getHeight(Heightmap.Types.MOTION_BLOCKING, localX, localZ) + 1;
        if (startY < level.getMinBuildHeight() || startY >= level.getMaxBuildHeight()) {
            return false;
        }
        BlockState startState = getBlockStateInChunk(startChunk, localX, startY, localZ);
        if (!startState.is(Blocks.SNOW)) {
            return false;
        }
        int startLayers = startState.getValue(SnowLayerBlock.LAYERS);
        if (startLayers >= MAX_EXTRA_SNOW_LAYERS) {
            if (!needsSnowyGroundUpdate(level, startChunk, localX, startY, localZ)) {
                return false;
            }
            Workspace workspace = WORKSPACE.get();
            if (isSingleColumnExtraSnowEligible(level, startChunk, startX, startY, startZ, workspace.queryPos)) {
                updateSnowyGroundInChunk(level, startChunk, startX, startY, startZ);
            }
            return false;
        }
        Workspace workspace = WORKSPACE.get();
        if (!isSingleColumnExtraSnowEligible(level, startChunk, startX, startY, startZ, workspace.queryPos)) {
            return false;
        }
        double direction = windDirection(level);
        workspace.begin(level, startChunk, startX, startZ, startY - MAX_TOTAL_DELTA_Y,
                Math.cos(direction), Math.sin(direction));
        try {
            int startSlot = workspace.ensureColumn(startX, startZ);
            if (startSlot < 0) {
                return false;
            }
            workspace.eligibility[startSlot] = ELIGIBILITY_VALID;
            RandomSource random = level.random;
            int endSlot = slideAlongPhase(workspace, startX, startY, startZ, startSlot, false,
                    MODE_EXTRA_ACCUMULATE, random);
            int endX = workspace.slotToX(endSlot);
            int endZ = workspace.slotToZ(endSlot);
            int endY = workspace.motionTopY[endSlot];
            int cellCount = collectConnectedDisk(workspace, endX, endY, endZ, startY, false, MODE_EXTRA_ACCUMULATE);
            int chosen = selectBestAccumulateCandidate(workspace, cellCount, endX, endY, endZ,
                    MAX_EXTRA_SNOW_LAYERS, MODE_EXTRA_ACCUMULATE, random);
            if (chosen >= 0) {
                int targetX = workspace.cellX[chosen];
                int targetY = workspace.cellY[chosen];
                int targetZ = workspace.cellZ[chosen];
                boolean added = addLayerAt(level, workspace, targetX, targetY, targetZ);
                if (added) {
                    updateSnowyGround(level, workspace, targetX, targetY, targetZ);
                }
                return added;
            }
            updateSnowyGround(level, workspace, startX, startY, startZ);
            return false;
        } finally {
            workspace.releaseChunks();
        }
    }

    /**
     * Runs the reverse phase-wind and cohesion thaw pass for unowned open-sky snow in warm ambient weather.
     *
     * @return {@code true} if a snow layer was removed
     */
    public static boolean tryAmbientThaw(ServerLevel level, LevelChunk startChunk, int startX, int startZ) {
        return tryAmbientThawInternal(level, startChunk, startX, startZ, false);
    }

    /**
     * Runs a temperature-scaled ambient thaw probe for unowned open-sky snow during chunk ticks.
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
        int startY = startChunk.getHeight(Heightmap.Types.MOTION_BLOCKING, localX, localZ) + 1;
        if (startY < level.getMinBuildHeight() || startY >= level.getMaxBuildHeight()) {
            return false;
        }
        BlockState startState = getBlockStateInChunk(startChunk, localX, startY, localZ);
        if (!startState.is(Blocks.SNOW)) {
            return false;
        }
        Workspace workspace = WORKSPACE.get();
        workspace.queryPos.set(startX, startY, startZ);
        double startTemperature = (float) WorldTemperature.getTempAtBlock(level, workspace.queryPos, SURROUNDINGS);
        if (startTemperature < WorldTemperature.WATER_ICE_MELTS) {
            return false;
        }
        if (MinecraftThermalInput.isThermallyManagedSnow(level, startChunk, workspace.queryPos)) {
            return false;
        }
        if (scaleByTemperature) {
            double chance = ambientThawChance(startTemperature);
            if (chance < 1.0 && level.random.nextDouble() >= chance) {
                return false;
            }
        }
        double direction = windDirection(level);
        workspace.begin(level, startChunk, startX, startZ, startY - MAX_TOTAL_DELTA_Y,
                Math.cos(direction), Math.sin(direction));
        try {
            int startSlot = workspace.ensureColumn(startX, startZ);
            if (startSlot < 0) {
                return false;
            }
            workspace.eligibility[startSlot] = ELIGIBILITY_VALID;
            RandomSource random = level.random;
            int endSlot = slideAlongPhase(workspace, startX, startY, startZ, startSlot, true,
                    MODE_AMBIENT_THAW, random);
            int endX = workspace.slotToX(endSlot);
            int endZ = workspace.slotToZ(endSlot);
            int endY = workspace.motionTopY[endSlot];
            int cellCount = collectConnectedDisk(workspace, endX, endY, endZ, startY, true, MODE_AMBIENT_THAW);
            int chosen = selectBestMeltCandidate(workspace, cellCount, endX, endY, endZ, MODE_AMBIENT_THAW, random);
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
     * Open-sky {@code minecraft:snow} slides and polishes within connected lit snow columns; sheltered
     * snow and non-{@code minecraft:snow} {@link SnowLayerBlock} variants melt directly in place.
     *
     * @return {@code true} if a snow layer was removed
     */
    public static boolean tryBlockLightThaw(ServerLevel level, LevelChunk startChunk,
                                            BlockPos position, BlockState state) {
        if (!(state.getBlock() instanceof SnowLayerBlock)
                || level.getBrightness(LightLayer.BLOCK, position) <= BLOCK_LIGHT_MELT_THRESHOLD) {
            return false;
        }
        if (!state.is(Blocks.SNOW) || startChunk == null || !isOpenSkySurfaceSnow(startChunk, position, state)) {
            return removeLayerDirect(level, position, state, true);
        }
        int startX = position.getX();
        int startY = position.getY();
        int startZ = position.getZ();
        Workspace workspace = WORKSPACE.get();
        double direction = windDirection(level);
        workspace.begin(level, startChunk, startX, startZ, startY - MAX_TOTAL_DELTA_Y,
                Math.cos(direction), Math.sin(direction));
        try {
            int startSlot = workspace.ensureColumn(startX, startZ);
            if (startSlot < 0 || !workspace.isEligible(startX, startZ, startSlot, MODE_LIGHT_THAW)) {
                return false;
            }
            RandomSource random = level.random;
            int endSlot = slideAlongPhase(workspace, startX, startY, startZ, startSlot, true,
                    MODE_LIGHT_THAW, random);
            int endX = workspace.slotToX(endSlot);
            int endZ = workspace.slotToZ(endSlot);
            int endY = workspace.motionTopY[endSlot];
            int cellCount = collectConnectedDisk(workspace, endX, endY, endZ, startY, true, MODE_LIGHT_THAW);
            int chosen = selectBestMeltCandidate(workspace, cellCount, endX, endY, endZ, MODE_LIGHT_THAW, random);
            if (chosen < 0) {
                return false;
            }
            return removeLayerAt(level, workspace, workspace.cellX[chosen], workspace.cellY[chosen],
                    workspace.cellZ[chosen], true);
        } finally {
            workspace.releaseChunks();
        }
    }

    private static int slideAlongPhase(Workspace workspace, int startX, int startY, int startZ, int startSlot,
                                       boolean meltMode, int mode, RandomSource random) {
        int currentX = startX;
        int currentY = startY;
        int currentZ = startZ;
        int currentSlot = startSlot;
        double currentScore = slideColumnScore(workspace, currentX, currentY, currentZ, currentSlot, startY);
        for (int step = 0; step < WALK_STEPS; step++) {
            int bestNextSlot = -1;
            int bestNextX = 0;
            int bestNextY = 0;
            int bestNextZ = 0;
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
                byte kind = workspace.columnKind[neighborSlot];
                if (meltMode) {
                    if (kind != KIND_SNOW) {
                        continue;
                    }
                } else {
                    if (kind == KIND_BLOCKED) {
                        continue;
                    }
                }
                int neighborY = workspace.motionTopY[neighborSlot];
                if (Math.abs(neighborY - currentY) > MAX_STEP_DELTA_Y
                        || Math.abs(neighborY - startY) > MAX_TOTAL_DELTA_Y) {
                    continue;
                }
                int neighborLayers = workspace.columnLayers[neighborSlot];
                double elevationBias = ELEVATION_WEIGHT * (neighborY - startY);
                if (meltMode) {
                    if ((neighborLayers + elevationBias) <= bestNextScore + SCORE_EPSILON) {
                        continue;
                    }
                } else {
                    if ((neighborLayers + elevationBias - MAX_PHASE_LEAD) >= bestNextScore - SCORE_EPSILON) {
                        continue;
                    }
                }
                double neighborScore = neighborLayers + elevationBias
                        - workspace.ensurePhaseWind(neighborX, neighborZ, neighborSlot);
                boolean better = meltMode
                        ? (neighborScore > bestNextScore + SCORE_EPSILON)
                        : (neighborScore < bestNextScore - SCORE_EPSILON);
                if (!better) {
                    continue;
                }
                if (!workspace.isEligible(neighborX, neighborZ, neighborSlot, mode)) {
                    continue;
                }
                bestNextScore = neighborScore;
                bestNextSlot = neighborSlot;
                bestNextX = neighborX;
                bestNextY = neighborY;
                bestNextZ = neighborZ;
            }
            if (bestNextSlot < 0) {
                break;
            }
            currentX = bestNextX;
            currentY = bestNextY;
            currentZ = bestNextZ;
            currentSlot = bestNextSlot;
            currentScore = bestNextScore;
        }
        return currentSlot;
    }

    private static double slideColumnScore(Workspace workspace, int x, int y, int z, int slot, int startY) {
        int layers = workspace.columnLayers[slot];
        double elevationBias = ELEVATION_WEIGHT * (y - startY);
        double phase = workspace.ensurePhaseWind(x, z, slot);
        return layers + elevationBias - phase;
    }

    private static int collectConnectedDisk(Workspace workspace, int centerX, int centerY, int centerZ,
                                            int startY, boolean meltMode, int mode) {
        int centerSlot = workspace.ensureColumn(centerX, centerZ);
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
                byte kind = workspace.columnKind[neighborSlot];
                if (meltMode) {
                    if (kind != KIND_SNOW) {
                        continue;
                    }
                } else {
                    if (kind == KIND_BLOCKED) {
                        continue;
                    }
                }
                int neighborY = workspace.motionTopY[neighborSlot];
                if (Math.abs(neighborY - currentY) > MAX_STEP_DELTA_Y
                        || Math.abs(neighborY - startY) > MAX_TOTAL_DELTA_Y) {
                    continue;
                }
                if (!workspace.isEligible(neighborX, neighborZ, neighborSlot, mode)) {
                    continue;
                }
                workspace.diskStamp[neighborSlot] = stamp;
                if (tail < DISK_CAPACITY) {
                    workspace.cellX[tail] = neighborX;
                    workspace.cellY[tail] = neighborY;
                    workspace.cellZ[tail] = neighborZ;
                    workspace.cellSlot[tail] = neighborSlot;
                    tail++;
                }
            }
        }
        return tail;
    }

    private static int selectBestAccumulateCandidate(Workspace workspace, int cellCount,
                                                     int centerX, int centerY, int centerZ,
                                                     int cap, int mode, RandomSource random) {
        int bestStrict = -1;
        double bestStrictScore = Double.POSITIVE_INFINITY;
        int bestStrictDistance = Integer.MAX_VALUE;
        int strictTieCount = 0;

        int bestFallback = -1;
        double bestFallbackScore = Double.POSITIVE_INFINITY;

        for (int index = 0; index < cellCount; index++) {
            int slot = workspace.cellSlot[index];
            byte kind = workspace.columnKind[slot];
            int layers = workspace.columnLayers[slot];
            if (kind == KIND_BARE_SNOWABLE) {
                if (cap < 1) {
                    continue;
                }
            } else if (kind == KIND_SNOW) {
                if (layers >= cap) {
                    continue;
                }
            } else {
                continue;
            }
            int x = workspace.cellX[index];
            int y = workspace.cellY[index];
            int z = workspace.cellZ[index];
            if (!workspace.isEligible(x, z, slot, mode)) {
                continue;
            }
            boolean smoothOk = !hasLowerSameYNeighbor(workspace, x, y, z, layers, mode);
            if (!smoothOk && bestStrict >= 0) {
                continue;
            }
            double elevationBias = ELEVATION_WEIGHT * (y - centerY);
            double phase = workspace.ensurePhaseWind(x, z, slot);
            double cohesion = cohesionScore(workspace, x, y, z, layers);
            double score = layers + elevationBias - phase - (COHESION_WEIGHT * cohesion);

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

        for (int index = 0; index < cellCount; index++) {
            int slot = workspace.cellSlot[index];
            if (workspace.columnKind[slot] != KIND_SNOW) {
                continue;
            }
            int x = workspace.cellX[index];
            int y = workspace.cellY[index];
            int z = workspace.cellZ[index];
            if (!workspace.isEligible(x, z, slot, mode)) {
                continue;
            }
            int layers = workspace.columnLayers[slot];
            boolean smoothOk = !hasHigherSameYNeighbor(workspace, x, y, z, layers);
            if (!smoothOk && bestStrict >= 0) {
                continue;
            }
            double elevationBias = ELEVATION_WEIGHT * (y - centerY);
            double phase = workspace.ensurePhaseWind(x, z, slot);
            double exposure = exposureScore(workspace, x, y, z, layers);
            double score = layers + elevationBias - phase + (COHESION_WEIGHT * exposure);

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

    private static boolean hasLowerSameYNeighbor(Workspace workspace, int x, int y, int z, int layers, int mode) {
        for (int direction = 0; direction < 4; direction++) {
            int neighborX = x + CARDINAL_X[direction];
            int neighborZ = z + CARDINAL_Z[direction];
            int neighborSlot = workspace.ensureColumn(neighborX, neighborZ);
            if (neighborSlot < 0 || workspace.columnKind[neighborSlot] == KIND_BLOCKED) {
                continue;
            }
            if (workspace.motionTopY[neighborSlot] != y) {
                continue;
            }
            if (workspace.columnLayers[neighborSlot] < layers
                    && workspace.isEligible(neighborX, neighborZ, neighborSlot, mode)) {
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
            if (neighborSlot < 0 || workspace.columnKind[neighborSlot] != KIND_SNOW) {
                continue;
            }
            if (workspace.motionTopY[neighborSlot] == y && workspace.columnLayers[neighborSlot] > layers) {
                return true;
            }
        }
        return false;
    }

    private static double cohesionScore(Workspace workspace, int x, int y, int z, int layers) {
        double score = 0.0;
        for (int index = 0; index < 8; index++) {
            int neighborX = x + NEIGHBOR_8_X[index];
            int neighborZ = z + NEIGHBOR_8_Z[index];
            int neighborSlot = workspace.ensureColumn(neighborX, neighborZ);
            if (neighborSlot < 0) {
                continue;
            }
            int neighborY = workspace.motionTopY[neighborSlot];
            if (neighborY == y) {
                if (workspace.columnKind[neighborSlot] == KIND_SNOW
                        && workspace.columnLayers[neighborSlot] > layers) {
                    score += NEIGHBOR_8_WEIGHT[index];
                }
            } else if (neighborY > y && workspace.isOpaqueSolidAt(neighborX, y, neighborZ)) {
                score += NEIGHBOR_8_WALL_WEIGHT[index];
            }
        }
        return score;
    }

    private static double exposureScore(Workspace workspace, int x, int y, int z, int layers) {
        double score = 0.0;
        for (int index = 0; index < 8; index++) {
            int neighborX = x + NEIGHBOR_8_X[index];
            int neighborZ = z + NEIGHBOR_8_Z[index];
            int neighborSlot = workspace.ensureColumn(neighborX, neighborZ);
            if (neighborSlot < 0) {
                continue;
            }
            int neighborY = workspace.motionTopY[neighborSlot];
            if (neighborY == y) {
                if (workspace.columnKind[neighborSlot] != KIND_BLOCKED
                        && workspace.columnLayers[neighborSlot] < layers) {
                    score += NEIGHBOR_8_WEIGHT[index];
                }
            } else if (neighborY < y) {
                score += NEIGHBOR_8_WALL_WEIGHT[index];
            } else if (workspace.isOpaqueSolidAt(neighborX, y, neighborZ)) {
                score -= NEIGHBOR_8_WALL_WEIGHT[index];
            }
        }
        return score;
    }

    private static boolean addLayerAt(ServerLevel level, Workspace workspace, int x, int y, int z) {
        LevelChunk chunk = workspace.getLoadedChunk(x >> 4, z >> 4);
        if (chunk == null) {
            return false;
        }
        BlockState current = getBlockStateInChunk(chunk, x & 15, y, z & 15);
        BlockPos pos = new BlockPos(x, y, z);
        if (current.is(Blocks.SNOW)) {
            int layers = current.getValue(SnowLayerBlock.LAYERS);
            if (layers >= 8) {
                return false;
            }
            BlockState updated = current.setValue(SnowLayerBlock.LAYERS, layers + 1);
            Block.pushEntitiesUp(current, updated, level, pos);
            level.setBlockAndUpdate(pos, updated);
            return true;
        }
        if (current.isAir()) {
            BlockState snow = Blocks.SNOW.defaultBlockState();
            if (snow.canSurvive(level, pos)) {
                level.setBlockAndUpdate(pos, snow);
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
        BlockState current = getBlockStateInChunk(chunk, x & 15, y, z & 15);
        if (!current.is(Blocks.SNOW)) {
            return false;
        }
        return removeLayerDirect(level, new BlockPos(x, y, z), current, dropResourcesOnEmpty);
    }

    private static boolean removeLayerDirect(ServerLevel level, BlockPos pos, BlockState current,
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

    private static boolean isSingleColumnExtraSnowEligible(ServerLevel level, LevelChunk chunk,
                                                           int x, int y, int z, BlockPos.MutableBlockPos scratchPos) {
        scratchPos.set(x, y, z);
        return level.getBrightness(LightLayer.BLOCK, scratchPos) < EXTRA_SNOW_MAX_BLOCK_LIGHT
                && CUtils.fastGetBiome(chunk, scratchPos).value().coldEnoughToSnow(scratchPos)
                && (float) WorldTemperature.getTempAtBlock(level, scratchPos, SURROUNDINGS)
                        <= WorldTemperature.SNOW_REACHES_GROUND;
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

    private static void updateSnowyGround(ServerLevel level, Workspace workspace, int x, int y, int z) {
        LevelChunk chunk = workspace.getLoadedChunk(x >> 4, z >> 4);
        if (chunk == null) {
            return;
        }
        updateSnowyGroundInChunk(level, chunk, x, y, z);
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
        final byte[] eligibility = new byte[SNOW_CACHE_SIZE];

        final int[] phaseStamp = new int[SNOW_CACHE_SIZE];
        final double[] phaseValue = new double[SNOW_CACHE_SIZE];

        final int[] shelterStamp = new int[SHELTER_CACHE_SIZE];
        final int[] shelterTopY = new int[SHELTER_CACHE_SIZE];

        final int[] diskStamp = new int[SNOW_CACHE_SIZE];
        final int[] cellX = new int[DISK_CAPACITY];
        final int[] cellY = new int[DISK_CAPACITY];
        final int[] cellZ = new int[DISK_CAPACITY];
        final int[] cellSlot = new int[DISK_CAPACITY];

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

        ServerLevel level;
        WorldClimate worldClimate;
        float dimensionTemp;
        float absoluteZeroTemp;
        int coverLimit;
        boolean noUnderground;
        int originX;
        int originZ;
        int originChunkX;
        int originChunkZ;
        int minPossibleSurfaceY;
        double windX;
        double windZ;
        double cachedWindX = Double.NaN;
        double cachedWindZ = Double.NaN;
        long noiseSeed;
        WeakReference<ServerLevel> cachedSeedLevel;
        long cachedNoiseSeed;

        int stamp = 0;
        int diskVisitStamp = 0;

        void begin(ServerLevel level, LevelChunk centerChunk, int originX, int originZ,
                   int minPossibleSurfaceY, double windX, double windZ) {
            this.level = level;
            this.worldClimate = WorldClimate.getCapability(level).orElse(null);
            this.dimensionTemp = WorldTemperature.dimension(level);
            this.absoluteZeroTemp = FHConfig.SERVER.CLIMATE.absoluteZeroCelsius.get().floatValue();
            this.coverLimit = ClimateCover.limit();
            this.noUnderground = WorldTemperature.hasNoUnderground(level);
            this.originX = originX;
            this.originZ = originZ;
            this.originChunkX = originX >> 4;
            this.originChunkZ = originZ >> 4;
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
                this.cachedNoiseSeed = level.getSeed() ^ PHASE_NOISE_SEED_SALT;
            }
            this.noiseSeed = this.cachedNoiseSeed;
            this.stamp++;
            if (this.stamp == Integer.MAX_VALUE) {
                Arrays.fill(this.chunkStamp, 0);
                Arrays.fill(this.columnStamp, 0);
                Arrays.fill(this.phaseStamp, 0);
                Arrays.fill(this.shelterStamp, 0);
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

        int slotToX(int slot) {
            return this.originX + (slot % SNOW_CACHE_SIDE) - SNOW_CACHE_RADIUS;
        }

        int slotToZ(int slot) {
            return this.originZ + (slot / SNOW_CACHE_SIDE) - SNOW_CACHE_RADIUS;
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
            LevelChunk chunk = getLoadedChunk(x >> 4, z >> 4);
            if (chunk == null) {
                this.motionTopY[slot] = Integer.MIN_VALUE;
                this.columnKind[slot] = KIND_BLOCKED;
                this.columnLayers[slot] = 0;
                return -1;
            }
            int localX = x & 15;
            int localZ = z & 15;
            int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, localX, localZ) + 1;
            if (y < this.level.getMinBuildHeight() || y >= this.level.getMaxBuildHeight()) {
                this.motionTopY[slot] = Integer.MIN_VALUE;
                this.columnKind[slot] = KIND_BLOCKED;
                this.columnLayers[slot] = 0;
                return -1;
            }
            this.motionTopY[slot] = y;
            BlockState state = getBlockStateInChunk(chunk, localX, y, localZ);
            if (state.is(Blocks.SNOW)) {
                this.columnKind[slot] = KIND_SNOW;
                this.columnLayers[slot] = (byte) state.getValue(SnowLayerBlock.LAYERS).intValue();
            } else if (state.isAir() && canSnowSurviveInChunk(chunk, x, y, z)) {
                this.columnKind[slot] = KIND_BARE_SNOWABLE;
                this.columnLayers[slot] = 0;
            } else {
                this.columnKind[slot] = KIND_BLOCKED;
                this.columnLayers[slot] = 0;
            }
            return slot;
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

        boolean isEligible(int x, int z, int slot, int mode) {
            byte cached = this.eligibility[slot];
            if (cached != ELIGIBILITY_UNKNOWN) {
                return cached == ELIGIBILITY_VALID;
            }
            int y = this.motionTopY[slot];
            if (y == Integer.MIN_VALUE) {
                this.eligibility[slot] = ELIGIBILITY_INVALID;
                return false;
            }
            LevelChunk chunk = getLoadedChunk(x >> 4, z >> 4);
            if (chunk == null) {
                this.eligibility[slot] = ELIGIBILITY_INVALID;
                return false;
            }
            this.queryPos.set(x, y, z);
            boolean valid;
            if (mode == MODE_BASE_ACCUMULATE) {
                valid = sampleSurroundingsTemp(chunk, x, y, z) < WorldTemperature.SNOW_REACHES_GROUND;
            } else if (mode == MODE_EXTRA_ACCUMULATE) {
                valid = this.level.getBrightness(LightLayer.BLOCK, this.queryPos) < EXTRA_SNOW_MAX_BLOCK_LIGHT
                        && CUtils.fastGetBiome(chunk, this.queryPos).value().coldEnoughToSnow(this.queryPos)
                        && sampleSurroundingsTemp(chunk, x, y, z) <= WorldTemperature.SNOW_REACHES_GROUND;
            } else if (mode == MODE_AMBIENT_THAW) {
                valid = !MinecraftThermalInput.isThermallyManagedSnow(this.level, chunk, this.queryPos)
                        && sampleSurroundingsTemp(chunk, x, y, z) >= WorldTemperature.WATER_ICE_MELTS;
            } else {
                valid = !MinecraftThermalInput.isThermallyManagedSnow(this.level, chunk, this.queryPos)
                        && this.level.getBrightness(LightLayer.BLOCK, this.queryPos) > BLOCK_LIGHT_MELT_THRESHOLD;
            }
            this.eligibility[slot] = valid ? ELIGIBILITY_VALID : ELIGIBILITY_INVALID;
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
            if (top > this.minPossibleSurfaceY && top > minBuildY) {
                BlockState topBlock = getBlockStateInChunk(chunk, localX, top - 1, localZ);
                if (topBlock.is(Blocks.SNOW)) {
                    top--;
                }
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
