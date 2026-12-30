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

package com.teammoeg.frostedheart.content.climate.thermal.radiation.minecraft;

import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftStateThermalTable;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Main-thread short-range normalized hemisphere radiant surface cache (r <= 5 AABB). */
public final class RadiantSurfaceCache {
    public static final int HORIZONTAL_RADIUS = 5;
    public static final int VERTICAL_MIN = -2;
    public static final int VERTICAL_MAX = 4;
    public static final int RADIUS_SQUARED = 25;
    public static final int MAX_TARGETS_PER_SOURCE = 64;
    public static final int MAX_REBUILDS_PER_CUT = 16;
    public static final float MIN_TARGET_WEIGHT = 0.002f;
    public static final double SEED_BRICK_POWER_THRESHOLD_W = 25.0D;
    public static final double RADIANT_TEMPERATURE_CEILING_C = 300.0D;

    private static final double TWO_PI = 2.0D * Math.PI;
    private static final double DISTANCE_SQUARED_OFFSET = 0.25D;
    private static final double TIE_EPSILON = 1.0e-9D;
    private static final int MAX_SCAN_CELLS = 512;
    private static final int MAX_DDA_STEPS = 24;
    private static final long[] EMPTY_LONGS = new long[0];
    private static final float[] EMPTY_FLOATS = new float[0];

    /** Pure voxel surface and occlusion sampler used by both live levels and headless tests. */
    public interface VoxelSampler {
        boolean isMaterial(int x, int y, int z);

        byte occlusionMode(int x, int y, int z);

        double bottomHeight(int x, int y, int z);

        double topHeight(int x, int y, int z);

        default boolean shieldsLowerSurface(int x, int y, int z) {
            return isMaterial(x, y, z)
                    && bottomHeight(x, y, z) <= 1.0e-6D
                    && topHeight(x, y, z) < 1.0D - 1.0e-6D;
        }
    }

    /** Immutable normalized target weights and brick summaries for one radiative emitter. */
    public static final class SurfaceEntry {
        public final long sourceKey;
        public final int sourceX;
        public final int sourceY;
        public final int sourceZ;
        public final double originX;
        public final double originY;
        public final double originZ;
        public long[] targetPositions = EMPTY_LONGS;
        public float[] targetWeights = EMPTY_FLOATS;
        public long[] seedBrickCoords = EMPTY_LONGS;
        public float[] seedBrickWeights = EMPTY_FLOATS;
        long[] watchedBricks = EMPTY_LONGS;
        long[] watchedChunks = EMPTY_LONGS;
        boolean built;

        public boolean isBuilt() {
            return built;
        }

        SurfaceEntry(long sourceKey, int sourceX, int sourceY, int sourceZ,
                double originX, double originY, double originZ) {
            this.sourceKey = sourceKey;
            this.sourceX = sourceX;
            this.sourceY = sourceY;
            this.sourceZ = sourceZ;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
        }
    }

    private final ServerLevel level;
    private final MinecraftThermalProfiles.Snapshot profiles;
    private final Long2ObjectOpenHashMap<SurfaceEntry> entries = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<LongOpenHashSet> sourcesByBrick = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<LongOpenHashSet> sourcesByChunk = new Long2ObjectOpenHashMap<>();
    private final LongLinkedOpenHashSet dirtySources = new LongLinkedOpenHashSet();

    private final long[] scanPositionsScratch = new long[MAX_SCAN_CELLS];
    private final double[] scanWeightsScratch = new double[MAX_SCAN_CELLS];
    private final int[] scanOrderScratch = new int[MAX_SCAN_CELLS];
    private final Long2FloatOpenHashMap brickWeightsScratch = new Long2FloatOpenHashMap();
    private final long[] cachedSectionKeys = new long[16];
    private final LevelChunkSection[] cachedSections = new LevelChunkSection[16];
    private int cachedSectionCount;
    private final LevelVoxelSampler levelSampler;
    private boolean closed;

    public RadiantSurfaceCache(ServerLevel level, MinecraftThermalProfiles.Snapshot profiles) {
        this.level = level;
        this.profiles = profiles;
        this.levelSampler = new LevelVoxelSampler(profiles.states());
        this.brickWeightsScratch.defaultReturnValue(0.0f);
    }

    public SurfaceEntry entry(long sourceKey) {
        return closed ? null : entries.get(sourceKey);
    }

    /** Geometry consumers must not use an old visibility result while its rebuild is queued. */
    public SurfaceEntry readyEntry(long sourceKey) {
        SurfaceEntry result = entry(sourceKey);
        return result != null && result.built && !dirtySources.contains(sourceKey) ? result : null;
    }

    public int trackedSourceCount() {
        return entries.size();
    }

    public int dirtySourceCount() {
        return dirtySources.size();
    }

    public int watchedBrickCount() {
        return sourcesByBrick.size();
    }

    public void syncSource(long sourceKey, int sourceX, int sourceY, int sourceZ,
            double originX, double originY, double originZ) {
        if (closed) {
            return;
        }
        SurfaceEntry existing = entries.get(sourceKey);
        if (existing != null
                && existing.sourceX == sourceX
                && existing.sourceY == sourceY
                && existing.sourceZ == sourceZ
                && Double.compare(existing.originX, originX) == 0
                && Double.compare(existing.originY, originY) == 0
                && Double.compare(existing.originZ, originZ) == 0) {
            return;
        }
        if (existing != null) {
            unregisterWatches(existing);
        }
        SurfaceEntry created = new SurfaceEntry(
                sourceKey, sourceX, sourceY, sourceZ, originX, originY, originZ);
        registerWatches(created);
        entries.put(sourceKey, created);
        dirtySources.add(sourceKey);
    }

    public void removeSource(long sourceKey) {
        SurfaceEntry removed = entries.remove(sourceKey);
        dirtySources.remove(sourceKey);
        if (removed != null) {
            unregisterWatches(removed);
        }
    }

    public void onBlockChanged(int worldX, int worldY, int worldZ) {
        if (closed || sourcesByBrick.isEmpty()) {
            return;
        }
        long brickKey = packBrick(worldX >> 2, worldY >> 2, worldZ >> 2);
        LongOpenHashSet affected = sourcesByBrick.get(brickKey);
        if (affected == null || affected.isEmpty()) {
            return;
        }
        var iterator = affected.iterator();
        while (iterator.hasNext()) {
            dirtySources.add(iterator.nextLong());
        }
    }

    public void onSectionChanged(int sectionX, int sectionY, int sectionZ) {
        if (closed || sourcesByBrick.isEmpty()) {
            return;
        }
        int baseBx = sectionX << 2;
        int baseBy = sectionY << 2;
        int baseBz = sectionZ << 2;
        for (int dy = 0; dy < 4; dy++) {
            for (int dz = 0; dz < 4; dz++) {
                for (int dx = 0; dx < 4; dx++) {
                    LongOpenHashSet affected = sourcesByBrick.get(
                            packBrick(baseBx + dx, baseBy + dy, baseBz + dz));
                    if (affected == null || affected.isEmpty()) {
                        continue;
                    }
                    var iterator = affected.iterator();
                    while (iterator.hasNext()) {
                        dirtySources.add(iterator.nextLong());
                    }
                }
            }
        }
    }

    public void onChunkLoaded(int chunkX, int chunkZ) {
        markChunkSourcesDirty(chunkX, chunkZ);
    }

    public void onChunkUnloaded(int chunkX, int chunkZ) {
        markChunkSourcesDirty(chunkX, chunkZ);
    }

    public void markAllDirty() {
        if (closed || entries.isEmpty()) {
            return;
        }
        var iterator = entries.keySet().iterator();
        while (iterator.hasNext()) {
            dirtySources.add(iterator.nextLong());
        }
    }

    /** Rebuilds up to {@code maxRebuilds} dirty sources and returns true if any seed brick list changed. */
    public boolean rebuildDirty(int maxRebuilds) {
        if (closed || dirtySources.isEmpty() || maxRebuilds <= 0) {
            return false;
        }
        boolean seedsChanged = false;
        int rebuilt = 0;
        while (rebuilt < maxRebuilds && !dirtySources.isEmpty()) {
            long sourceKey = dirtySources.removeFirstLong();
            SurfaceEntry entry = entries.get(sourceKey);
            if (entry == null) {
                continue;
            }
            if (rebuildEntry(entry)) {
                seedsChanged = true;
            }
            rebuilt++;
        }
        return seedsChanged;
    }

    public void close() {
        closed = true;
        entries.clear();
        sourcesByBrick.clear();
        sourcesByChunk.clear();
        dirtySources.clear();
        brickWeightsScratch.clear();
        Arrays.fill(cachedSections, null);
        cachedSectionCount = 0;
    }

    private void markChunkSourcesDirty(int chunkX, int chunkZ) {
        if (closed || sourcesByChunk.isEmpty()) {
            return;
        }
        LongOpenHashSet affected = sourcesByChunk.get(ChunkPos.asLong(chunkX, chunkZ));
        if (affected == null || affected.isEmpty()) {
            return;
        }
        var iterator = affected.iterator();
        while (iterator.hasNext()) {
            dirtySources.add(iterator.nextLong());
        }
    }

    public static long[] watchedBricksForSource(int sourceX, int sourceY, int sourceZ) {
        int minX = sourceX - HORIZONTAL_RADIUS;
        int maxX = sourceX + HORIZONTAL_RADIUS;
        int minY = sourceY + VERTICAL_MIN - 1;
        int maxY = sourceY + VERTICAL_MAX + 1;
        int minZ = sourceZ - HORIZONTAL_RADIUS;
        int maxZ = sourceZ + HORIZONTAL_RADIUS;

        int minBx = minX >> 2;
        int maxBx = maxX >> 2;
        int minBy = minY >> 2;
        int maxBy = maxY >> 2;
        int minBz = minZ >> 2;
        int maxBz = maxZ >> 2;
        int brickCount = (maxBx - minBx + 1) * (maxBy - minBy + 1) * (maxBz - minBz + 1);
        long[] bricks = new long[brickCount];
        int bi = 0;
        for (int by = minBy; by <= maxBy; by++) {
            for (int bz = minBz; bz <= maxBz; bz++) {
                for (int bx = minBx; bx <= maxBx; bx++) {
                    bricks[bi++] = packBrick(bx, by, bz);
                }
            }
        }
        return bricks;
    }

    private void registerWatches(SurfaceEntry entry) {
        long[] bricks = watchedBricksForSource(entry.sourceX, entry.sourceY, entry.sourceZ);
        for (int i = 0; i < bricks.length; i++) {
            sourcesByBrick.computeIfAbsent(bricks[i], ignored -> new LongOpenHashSet(2))
                    .add(entry.sourceKey);
        }
        entry.watchedBricks = bricks;

        int minX = entry.sourceX - HORIZONTAL_RADIUS;
        int maxX = entry.sourceX + HORIZONTAL_RADIUS;
        int minZ = entry.sourceZ - HORIZONTAL_RADIUS;
        int maxZ = entry.sourceZ + HORIZONTAL_RADIUS;
        int minCx = minX >> 4;
        int maxCx = maxX >> 4;
        int minCz = minZ >> 4;
        int maxCz = maxZ >> 4;
        int chunkCount = (maxCx - minCx + 1) * (maxCz - minCz + 1);
        long[] chunks = new long[chunkCount];
        int ci = 0;
        for (int cz = minCz; cz <= maxCz; cz++) {
            for (int cx = minCx; cx <= maxCx; cx++) {
                long chunkKey = ChunkPos.asLong(cx, cz);
                chunks[ci++] = chunkKey;
                sourcesByChunk.computeIfAbsent(chunkKey, ignored -> new LongOpenHashSet(2))
                        .add(entry.sourceKey);
            }
        }
        entry.watchedChunks = chunks;
    }

    private void unregisterWatches(SurfaceEntry entry) {
        long[] bricks = entry.watchedBricks;
        for (int i = 0; i < bricks.length; i++) {
            long brickKey = bricks[i];
            LongOpenHashSet set = sourcesByBrick.get(brickKey);
            if (set != null) {
                set.remove(entry.sourceKey);
                if (set.isEmpty()) {
                    sourcesByBrick.remove(brickKey);
                }
            }
        }
        entry.watchedBricks = EMPTY_LONGS;
        long[] chunks = entry.watchedChunks;
        for (int i = 0; i < chunks.length; i++) {
            long chunkKey = chunks[i];
            LongOpenHashSet set = sourcesByChunk.get(chunkKey);
            if (set != null) {
                set.remove(entry.sourceKey);
                if (set.isEmpty()) {
                    sourcesByChunk.remove(chunkKey);
                }
            }
        }
        entry.watchedChunks = EMPTY_LONGS;
    }

    private boolean rebuildEntry(SurfaceEntry entry) {
        cachedSectionCount = 0;
        try {
            return populateEntry(
                    entry,
                    levelSampler,
                    scanPositionsScratch,
                    scanWeightsScratch,
                    scanOrderScratch,
                    brickWeightsScratch);
        } finally {
            Arrays.fill(cachedSections, 0, cachedSectionCount, null);
            cachedSectionCount = 0;
        }
    }

    /** Pure geometry scan and normalized hemisphere weight builder usable in headless tests. */
    public static SurfaceEntry buildStandalone(
            int sourceX,
            int sourceY,
            int sourceZ,
            double originX,
            double originY,
            double originZ,
            VoxelSampler sampler) {
        SurfaceEntry entry = new SurfaceEntry(
                BlockPos.asLong(sourceX, sourceY, sourceZ),
                sourceX, sourceY, sourceZ, originX, originY, originZ);
        rebuildStandalone(entry, sampler);
        return entry;
    }

    /** Rebuilds a standalone entry in place and returns true when seed brick coords or weights changed. */
    public static boolean rebuildStandalone(SurfaceEntry entry, VoxelSampler sampler) {
        Long2FloatOpenHashMap brickWeights = new Long2FloatOpenHashMap();
        brickWeights.defaultReturnValue(0.0f);
        return populateEntry(
                entry,
                sampler,
                new long[MAX_SCAN_CELLS],
                new double[MAX_SCAN_CELLS],
                new int[MAX_SCAN_CELLS],
                brickWeights);
    }

    private static boolean populateEntry(
            SurfaceEntry entry,
            VoxelSampler sampler,
            long[] posScratch,
            double[] weightScratch,
            int[] orderScratch,
            Long2FloatOpenHashMap brickWeightsScratch) {
        int sx = entry.sourceX;
        int sy = entry.sourceY;
        int sz = entry.sourceZ;
        double ox = entry.originX;
        double oy = entry.originY;
        double oz = entry.originZ;

        int hitCount = 0;
        double rawTotalWeight = 0.0D;

        for (int dy = VERTICAL_MIN; dy <= VERTICAL_MAX; dy++) {
            int dy2 = dy * dy;
            int ty = sy + dy;
            for (int dz = -HORIZONTAL_RADIUS; dz <= HORIZONTAL_RADIUS; dz++) {
                int dyz2 = dy2 + dz * dz;
                if (dyz2 > RADIUS_SQUARED) {
                    continue;
                }
                int tz = sz + dz;
                for (int dx = -HORIZONTAL_RADIUS; dx <= HORIZONTAL_RADIUS; dx++) {
                    int distSq = dyz2 + dx * dx;
                    if (distSq == 0 || distSq > RADIUS_SQUARED) {
                        continue;
                    }
                    // The block directly beneath the emitter supports its base and is heated by body conduction.
                    if (dx == 0 && dz == 0 && dy == -1) {
                        continue;
                    }
                    int tx = sx + dx;
                    if (!sampler.isMaterial(tx, ty, tz)) {
                        continue;
                    }
                    double weight = visibleCellWeight(sx, sy, sz, ox, oy, oz, tx, ty, tz, sampler);
                    if (weight <= 0.0D) {
                        continue;
                    }
                    if (hitCount < posScratch.length) {
                        posScratch[hitCount] = BlockPos.asLong(tx, ty, tz);
                        weightScratch[hitCount] = weight;
                        hitCount++;
                    }
                    rawTotalWeight += weight;
                }
            }
        }

        long[] previousSeeds = entry.seedBrickCoords;
        float[] previousSeedWeights = entry.seedBrickWeights;
        if (hitCount == 0 || rawTotalWeight <= 0.0D) {
            entry.targetPositions = EMPTY_LONGS;
            entry.targetWeights = EMPTY_FLOATS;
            entry.seedBrickCoords = EMPTY_LONGS;
            entry.seedBrickWeights = EMPTY_FLOATS;
            entry.built = true;
            return previousSeeds.length != 0 || previousSeedWeights.length != 0;
        }

        double targetTotalWeight = Math.min(rawTotalWeight, 1.0D);
        double filterScale = targetTotalWeight / rawTotalWeight;
        int kept = 0;
        for (int i = 0; i < hitCount; i++) {
            if (weightScratch[i] * filterScale >= MIN_TARGET_WEIGHT) {
                orderScratch[kept++] = i;
            }
        }
        if (kept == 0) {
            entry.targetPositions = EMPTY_LONGS;
            entry.targetWeights = EMPTY_FLOATS;
            entry.seedBrickCoords = EMPTY_LONGS;
            entry.seedBrickWeights = EMPTY_FLOATS;
            entry.built = true;
            return previousSeeds.length != 0 || previousSeedWeights.length != 0;
        }

        sortDescendingByWeight(orderScratch, kept, weightScratch);
        int finalCount = Math.min(kept, MAX_TARGETS_PER_SOURCE);
        double keptRawSum = 0.0D;
        for (int i = 0; i < finalCount; i++) {
            keptRawSum += weightScratch[orderScratch[i]];
        }
        double finalScale = keptRawSum > 0.0D ? (targetTotalWeight / keptRawSum) : 0.0D;
        long[] targetPositions = new long[finalCount];
        float[] targetWeights = new float[finalCount];
        brickWeightsScratch.clear();
        for (int i = 0; i < finalCount; i++) {
            int idx = orderScratch[i];
            long pos = posScratch[idx];
            float weight = (float) (weightScratch[idx] * finalScale);
            targetPositions[i] = pos;
            targetWeights[i] = weight;
            long brickOrigin = BlockPos.asLong(
                    BlockPos.getX(pos) & ~3,
                    BlockPos.getY(pos) & ~3,
                    BlockPos.getZ(pos) & ~3);
            brickWeightsScratch.addTo(brickOrigin, weight);
        }

        int brickCount = brickWeightsScratch.size();
        long[] seedBricks = new long[brickCount];
        float[] seedWeights = new float[brickCount];
        int bi = 0;
        var iterator = brickWeightsScratch.long2FloatEntrySet().fastIterator();
        while (iterator.hasNext()) {
            var mapEntry = iterator.next();
            seedBricks[bi] = mapEntry.getLongKey();
            seedWeights[bi] = mapEntry.getFloatValue();
            bi++;
        }
        // Sort deterministically so hash iteration order never triggers spurious seedRevision bumps.
        for (int i = 1; i < brickCount; i++) {
            long key = seedBricks[i];
            float weight = seedWeights[i];
            int j = i - 1;
            while (j >= 0 && seedBricks[j] > key) {
                seedBricks[j + 1] = seedBricks[j];
                seedWeights[j + 1] = seedWeights[j];
                j--;
            }
            seedBricks[j + 1] = key;
            seedWeights[j + 1] = weight;
        }
        entry.targetPositions = targetPositions;
        entry.targetWeights = targetWeights;
        entry.seedBrickCoords = seedBricks;
        entry.seedBrickWeights = seedWeights;
        entry.built = true;
        return !Arrays.equals(previousSeeds, seedBricks)
                || !Arrays.equals(previousSeedWeights, seedWeights);
    }

    private static double visibleCellWeight(
            int sx, int sy, int sz,
            double ox, double oy, double oz,
            int tx, int ty, int tz,
            VoxelSampler sampler) {
        double bottomH = sampler.bottomHeight(tx, ty, tz);
        double topH = sampler.topHeight(tx, ty, tz);
        double sideHeight = Math.max(0.125D, topH - bottomH);
        double sideMidY = ty + 0.5D * (bottomH + topH);
        double weight = 0.0D;

        if (ox < tx) {
            weight += faceWeight(
                    sx, sy, sz, ox, oy, oz, tx, ty, tz,
                    tx, sideMidY, tz + 0.5D,
                    -1.0D, 0.0D, 0.0D, sideHeight,
                    true, tx - 1, ty, tz, sampler);
        } else if (ox > tx + 1.0D) {
            weight += faceWeight(
                    sx, sy, sz, ox, oy, oz, tx, ty, tz,
                    tx + 1.0D, sideMidY, tz + 0.5D,
                    1.0D, 0.0D, 0.0D, sideHeight,
                    true, tx + 1, ty, tz, sampler);
        }

        if (oz < tz) {
            weight += faceWeight(
                    sx, sy, sz, ox, oy, oz, tx, ty, tz,
                    tx + 0.5D, sideMidY, tz,
                    0.0D, 0.0D, -1.0D, sideHeight,
                    true, tx, ty, tz - 1, sampler);
        } else if (oz > tz + 1.0D) {
            weight += faceWeight(
                    sx, sy, sz, ox, oy, oz, tx, ty, tz,
                    tx + 0.5D, sideMidY, tz + 1.0D,
                    0.0D, 0.0D, 1.0D, sideHeight,
                    true, tx, ty, tz + 1, sampler);
        }

        if (oy > ty + topH) {
            boolean boundary = topH >= 1.0D - 1.0e-6D;
            weight += faceWeight(
                    sx, sy, sz, ox, oy, oz, tx, ty, tz,
                    tx + 0.5D, ty + topH, tz + 0.5D,
                    0.0D, 1.0D, 0.0D, 1.0D,
                    boundary, tx, ty + 1, tz, sampler);
        } else if (oy < ty + bottomH) {
            boolean boundary = bottomH <= 1.0e-6D;
            weight += faceWeight(
                    sx, sy, sz, ox, oy, oz, tx, ty, tz,
                    tx + 0.5D, ty + bottomH, tz + 0.5D,
                    0.0D, -1.0D, 0.0D, 1.0D,
                    boundary, tx, ty - 1, tz, sampler);
        }

        return weight;
    }

    private static double faceWeight(
            int sx, int sy, int sz,
            double ox, double oy, double oz,
            int tx, int ty, int tz,
            double fx, double fy, double fz,
            double nx, double ny, double nz,
            double area,
            boolean checkBoundaryNeighbor,
            int neighborX, int neighborY, int neighborZ,
            VoxelSampler sampler) {
        if (checkBoundaryNeighbor && (neighborX != sx || neighborY != sy || neighborZ != sz)) {
            if (sampler.occlusionMode(neighborX, neighborY, neighborZ)
                    == MinecraftRadiationOcclusion.OCCLUSION_FULL_OPAQUE) {
                return 0.0D;
            }
            if (ny > 0.5D && sampler.shieldsLowerSurface(neighborX, neighborY, neighborZ)) {
                return 0.0D;
            }
        }
        double vx = ox - fx;
        double vy = oy - fy;
        double vz = oz - fz;
        double d2 = vx * vx + vy * vy + vz * vz;
        if (d2 <= 1.0e-12D) {
            return 0.0D;
        }
        double cosTheta = (vx * nx + vy * ny + vz * nz) / Math.sqrt(d2);
        if (cosTheta <= 1.0e-6D) {
            return 0.0D;
        }
        if (!isFaceVisible(sx, sy, sz, ox, oy, oz, tx, ty, tz, fx, fy, fz, sampler)) {
            return 0.0D;
        }
        return area * cosTheta / (TWO_PI * (d2 + DISTANCE_SQUARED_OFFSET));
    }

    private static boolean isFaceVisible(
            int sx, int sy, int sz,
            double ox, double oy, double oz,
            int tx, int ty, int tz,
            double fx, double fy, double fz,
            VoxelSampler sampler) {
        double deltaX = fx - ox;
        double deltaY = fy - oy;
        double deltaZ = fz - oz;
        int blockX = (int) Math.floor(ox);
        int blockY = (int) Math.floor(oy);
        int blockZ = (int) Math.floor(oz);
        int stepX = deltaX > 0.0D ? 1 : (deltaX < 0.0D ? -1 : 0);
        int stepY = deltaY > 0.0D ? 1 : (deltaY < 0.0D ? -1 : 0);
        int stepZ = deltaZ > 0.0D ? 1 : (deltaZ < 0.0D ? -1 : 0);
        double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0D / deltaX);
        double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0D / deltaY);
        double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0D / deltaZ);
        double tMaxX = initialTMax(ox, deltaX, stepX);
        double tMaxY = initialTMax(oy, deltaY, stepY);
        double tMaxZ = initialTMax(oz, deltaZ, stepZ);

        for (int steps = 0; steps < MAX_DDA_STEPS; steps++) {
            double next = Math.min(tMaxX, Math.min(tMaxY, tMaxZ));
            if (!Double.isFinite(next) || next >= 1.0D - TIE_EPSILON) {
                return true;
            }
            if (tMaxX <= next + TIE_EPSILON) {
                blockX += stepX;
                tMaxX += tDeltaX;
            }
            if (tMaxY <= next + TIE_EPSILON) {
                blockY += stepY;
                tMaxY += tDeltaY;
            }
            if (tMaxZ <= next + TIE_EPSILON) {
                blockZ += stepZ;
                tMaxZ += tDeltaZ;
            }
            if (blockX == tx && blockY == ty && blockZ == tz) {
                return true;
            }
            if (blockX == sx && blockY == sy && blockZ == sz) {
                continue;
            }
            byte mode = sampler.occlusionMode(blockX, blockY, blockZ);
            if (mode == MinecraftRadiationOcclusion.OCCLUSION_FULL_OPAQUE) {
                return false;
            }
            boolean shieldsLower = mode == MinecraftRadiationOcclusion.OCCLUSION_TRANSPARENT
                    && sampler.shieldsLowerSurface(blockX, blockY, blockZ);
            if (mode == MinecraftRadiationOcclusion.OCCLUSION_TRANSPARENT && !shieldsLower) {
                continue;
            }
            double cellExitT = Math.min(1.0D, Math.min(tMaxX, Math.min(tMaxY, tMaxZ)));
            double yEnter = oy + deltaY * Math.min(1.0D, next);
            double yExit = oy + deltaY * cellExitT;
            if (shieldsLower || mode == MinecraftRadiationOcclusion.OCCLUSION_BOTTOM_HALF) {
                double splitY = blockY + sampler.topHeight(blockX, blockY, blockZ);
                if (Math.min(yEnter, yExit) < splitY - 1.0e-6D) {
                    return false;
                }
            } else {
                double splitY = blockY + sampler.bottomHeight(blockX, blockY, blockZ);
                if (Math.max(yEnter, yExit) > splitY + 1.0e-6D) {
                    return false;
                }
            }
        }
        return false;
    }

    private static double initialTMax(double coordinate, double delta, int step) {
        if (step == 0) {
            return Double.POSITIVE_INFINITY;
        }
        return step > 0
                ? (Math.floor(coordinate) + 1.0D - coordinate) / delta
                : (coordinate - Math.floor(coordinate)) / -delta;
    }

    private static void sortDescendingByWeight(int[] order, int count, double[] weights) {
        for (int i = 1; i < count; i++) {
            int key = order[i];
            double keyWeight = weights[key];
            int j = i - 1;
            while (j >= 0 && weights[order[j]] < keyWeight) {
                order[j + 1] = order[j];
                j--;
            }
            order[j + 1] = key;
        }
    }

    private static long packBrick(int bx, int by, int bz) {
        return BlockPos.asLong(bx, by, bz);
    }

    private LevelChunkSection sectionFor(int x, int y, int z) {
        if (level.isOutsideBuildHeight(y)) {
            return null;
        }
        int sx = x >> 4;
        int sy = y >> 4;
        int sz = z >> 4;
        long secKey = SectionPos.asLong(sx, sy, sz);
        for (int i = 0; i < cachedSectionCount; i++) {
            if (cachedSectionKeys[i] == secKey) {
                return cachedSections[i];
            }
        }
        LevelChunkSection resolved = null;
        LevelChunk chunk = level.getChunkSource().getChunkNow(sx, sz);
        if (chunk != null) {
            int idx = chunk.getSectionIndexFromSectionY(sy);
            if (idx >= 0 && idx < chunk.getSections().length) {
                resolved = chunk.getSections()[idx];
            }
        }
        if (cachedSectionCount < cachedSectionKeys.length) {
            cachedSectionKeys[cachedSectionCount] = secKey;
            cachedSections[cachedSectionCount] = resolved;
            cachedSectionCount++;
        }
        return resolved;
    }

    private final class LevelVoxelSampler implements VoxelSampler {
        private final MinecraftStateThermalTable states;

        LevelVoxelSampler(MinecraftStateThermalTable states) {
            this.states = states;
        }

        private BlockState blockState(int x, int y, int z) {
            LevelChunkSection section = sectionFor(x, y, z);
            if (section == null || section.hasOnlyAir()) {
                return null;
            }
            return section.getBlockState(x & 15, y & 15, z & 15);
        }

        @Override
        public boolean isMaterial(int x, int y, int z) {
            BlockState state = blockState(x, y, z);
            if (state == null || state.isAir()) {
                return false;
            }
            int sig = states.signatureIdFromCode(states.code(state));
            return profiles.signatures().materialProfileId(sig) != 0;
        }

        @Override
        public byte occlusionMode(int x, int y, int z) {
            BlockState state = blockState(x, y, z);
            if (state == null || state.isAir()) {
                return MinecraftRadiationOcclusion.OCCLUSION_TRANSPARENT;
            }
            return states.occlusionModeFromCode(states.code(state));
        }

        @Override
        public double bottomHeight(int x, int y, int z) {
            byte mode = occlusionMode(x, y, z);
            return mode == MinecraftRadiationOcclusion.OCCLUSION_TOP_HALF ? 0.5D : 0.0D;
        }

        @Override
        public double topHeight(int x, int y, int z) {
            BlockState state = blockState(x, y, z);
            if (state == null) {
                return 1.0D;
            }
            if (state.getBlock() instanceof SnowLayerBlock) {
                return state.getValue(SnowLayerBlock.LAYERS) * 0.125D;
            }
            byte mode = states.occlusionModeFromCode(states.code(state));
            return mode == MinecraftRadiationOcclusion.OCCLUSION_BOTTOM_HALF ? 0.5D : 1.0D;
        }

        @Override
        public boolean shieldsLowerSurface(int x, int y, int z) {
            BlockState state = blockState(x, y, z);
            if (state == null || state.isAir()) {
                return false;
            }
            if (state.getBlock() instanceof SnowLayerBlock) {
                return true;
            }
            int code = states.code(state);
            byte mode = states.occlusionModeFromCode(code);
            if (mode == MinecraftRadiationOcclusion.OCCLUSION_FULL_OPAQUE) {
                return true;
            }
            if (mode == MinecraftRadiationOcclusion.OCCLUSION_BOTTOM_HALF) {
                int sig = states.signatureIdFromCode(code);
                return profiles.signatures().materialProfileId(sig) != 0;
            }
            return false;
        }
    }
}
