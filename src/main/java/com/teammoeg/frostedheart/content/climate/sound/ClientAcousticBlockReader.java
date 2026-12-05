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

package com.teammoeg.frostedheart.content.climate.sound;

import com.teammoeg.frostedheart.content.climate.render.fog.SnowFaces;
import com.teammoeg.frostedheart.content.climate.render.fog.SnowFieldReader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.Arrays;

/**
 * Fast, zero-allocation {@link Level} chunk-section adapter for {@link AcousticProbe}.
 * Reuses {@link SnowFaces} for face porosity and {@link AcousticMaterial.Cache} for material classification.
 * Intended for main-thread use only: bracket every probe call with {@link #beginProbe(Level, int, int)} and
 * {@link #endProbe()} so chunk references are never retained between ticks.
 */
public final class ClientAcousticBlockReader implements AcousticBlockReader {
    private static final int SECTION_SHIFT = 4;
    private static final int SECTION_MASK = 15;
    private static final int GRID_RADIUS_CHUNKS = 2;
    private static final int GRID_DIAMETER_CHUNKS = GRID_RADIUS_CHUNKS * 2 + 1;
    private static final int HEIGHT_CACHE_RADIUS = 25;
    private static final int HEIGHT_CACHE_DIAMETER = HEIGHT_CACHE_RADIUS * 2 + 1;
    private static final int HEIGHT_CACHE_SIZE = HEIGHT_CACHE_DIAMETER * HEIGHT_CACHE_DIAMETER;
    private static final BlockState AIR_STATE = Blocks.AIR.defaultBlockState();

    private final SnowFaces faces;
    private final AcousticMaterial.Cache materialCache;
    private final SnowFieldReader.LevelChunkLookup defaultLookup = new SnowFieldReader.LevelChunkLookup();
    private final LevelChunk[] chunkGrid = new LevelChunk[GRID_DIAMETER_CHUNKS * GRID_DIAMETER_CHUNKS];
    private final boolean[] chunkFetched = new boolean[GRID_DIAMETER_CHUNKS * GRID_DIAMETER_CHUNKS];
    private final int[] heightCacheStamp = new int[HEIGHT_CACHE_SIZE];
    private final short[] heightCacheValue = new short[HEIGHT_CACHE_SIZE];

    @Nullable
    private SnowFieldReader.ChunkLookup lookup;
    private int minBuildHeight;
    private int maxBuildHeight;
    private int originChunkX;
    private int originChunkZ;
    private int heightOriginX;
    private int heightOriginZ;
    private int currentHeightStamp;

    private boolean lastVoxelValid;
    private int lastX;
    private int lastY;
    private int lastZ;
    @Nullable
    private BlockState lastState;

    public ClientAcousticBlockReader() {
        this(new SnowFaces(SnowFaces.DEFAULT_LEAF_POROSITY), new AcousticMaterial.Cache());
    }

    public ClientAcousticBlockReader(SnowFaces faces, AcousticMaterial.Cache materialCache) {
        this.faces = faces;
        this.materialCache = materialCache;
    }

    /**
     * Prepares the lazy 5x5 chunk cache around the eye block for zero-allocation queries during one probe.
     */
    public void beginProbe(Level level, int eyeBlockX, int eyeBlockZ) {
        defaultLookup.setLevel(level);
        beginProbe(defaultLookup, eyeBlockX, eyeBlockZ);
    }

    /**
     * Prepares the lazy 5x5 chunk cache backed by a custom {@link SnowFieldReader.ChunkLookup}.
     */
    public void beginProbe(SnowFieldReader.ChunkLookup chunkLookup, int eyeBlockX, int eyeBlockZ) {
        this.lookup = chunkLookup;
        this.minBuildHeight = chunkLookup.minBuildHeight();
        this.maxBuildHeight = chunkLookup.maxBuildHeight();
        this.originChunkX = (eyeBlockX >> SECTION_SHIFT) - GRID_RADIUS_CHUNKS;
        this.originChunkZ = (eyeBlockZ >> SECTION_SHIFT) - GRID_RADIUS_CHUNKS;
        this.heightOriginX = eyeBlockX - HEIGHT_CACHE_RADIUS;
        this.heightOriginZ = eyeBlockZ - HEIGHT_CACHE_RADIUS;
        this.currentHeightStamp++;
        if (this.currentHeightStamp == 0) {
            Arrays.fill(heightCacheStamp, 0);
            this.currentHeightStamp = 1;
        }
        this.lastVoxelValid = false;
        this.lastState = null;
        Arrays.fill(chunkFetched, false);
        Arrays.fill(chunkGrid, null);
    }

    /**
     * Releases all transient level and chunk references at the end of a probe call.
     */
    public void endProbe() {
        this.lookup = null;
        this.defaultLookup.setLevel(null);
        this.lastVoxelValid = false;
        this.lastState = null;
        Arrays.fill(chunkFetched, false);
        Arrays.fill(chunkGrid, null);
    }

    /**
     * Clears cached per-block-state masks and materials. Call on {@code TagsUpdatedEvent}.
     */
    public void clearStateCaches() {
        faces.clearStateCache();
        materialCache.clearStateCache();
    }

    public SnowFaces snowFaces() {
        return faces;
    }

    public AcousticMaterial.Cache materialCache() {
        return materialCache;
    }

    @Override
    public int maskSetAt(int x, int y, int z) {
        if (y >= maxBuildHeight) {
            return SnowFaces.EMPTY_MASK_SET;
        }
        if (y < minBuildHeight) {
            return SnowFaces.FULL_MASK_SET;
        }
        BlockState state = blockStateAt(x, y, z);
        if (state == AIR_STATE || state.isAir()) {
            return SnowFaces.EMPTY_MASK_SET;
        }
        if (materialCache.isPorousGrate(state)) {
            return POROUS_GRATE_MASK_SET;
        }
        return faces.maskSetOf(state);
    }

    @Override
    public int faceMask(int maskSet, int face) {
        if (maskSet == POROUS_GRATE_MASK_SET) {
            return (face == FACE_DOWN || face == FACE_UP) ? 0 : POROUS_GRATE_SIDE_MASK;
        }
        return faces.faceMask(maskSet, face);
    }

    @Override
    public boolean isLeaves(int maskSet) {
        if (maskSet == POROUS_GRATE_MASK_SET) {
            return false;
        }
        return faces.isLeaves(maskSet);
    }

    @Override
    public AcousticMaterial materialAt(int x, int y, int z) {
        if (y >= maxBuildHeight) {
            return AcousticMaterial.AIR_POROUS;
        }
        if (y < minBuildHeight) {
            return AcousticMaterial.STONE_BRICK;
        }
        BlockState state = blockStateAt(x, y, z);
        if (state == AIR_STATE || state.isAir()) {
            return AcousticMaterial.AIR_POROUS;
        }
        return materialCache.materialOf(state);
    }

    @Override
    public int noLeavesHeightAt(int x, int z) {
        int dx = x - heightOriginX;
        int dz = z - heightOriginZ;
        if (dx >= 0 && dx < HEIGHT_CACHE_DIAMETER && dz >= 0 && dz < HEIGHT_CACHE_DIAMETER) {
            int slot = dx * HEIGHT_CACHE_DIAMETER + dz;
            if (heightCacheStamp[slot] == currentHeightStamp) {
                return heightCacheValue[slot];
            }
            int computed = computeNoLeavesHeight(x, z);
            heightCacheStamp[slot] = currentHeightStamp;
            heightCacheValue[slot] = (short) computed;
            return computed;
        }
        return computeNoLeavesHeight(x, z);
    }

    /**
     * Computes leaf-free sky height directly from {@code MOTION_BLOCKING} by peeling leaf blocks downward.
     * {@link LevelChunk} initializes an empty {@code MOTION_BLOCKING_NO_LEAVES} map on clients that chunk packets
     * never populate, so reading {@code MOTION_BLOCKING_NO_LEAVES} directly would treat every client air voxel as open sky.
     */
    private int computeNoLeavesHeight(int x, int z) {
        LevelChunk chunk = chunkAt(x >> SECTION_SHIFT, z >> SECTION_SHIFT);
        if (chunk == null) {
            return minBuildHeight;
        }
        return noLeavesHeightFromMotionBlocking(chunk, x & SECTION_MASK, z & SECTION_MASK);
    }

    /**
     * Computes {@code MOTION_BLOCKING_NO_LEAVES} height from {@code MOTION_BLOCKING} by peeling leaf blocks downward.
     */
    int noLeavesHeightFromMotionBlocking(LevelChunk chunk, int localX, int localZ) {
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, localX, localZ);
        if (y >= maxBuildHeight) {
            y = maxBuildHeight - 1;
        }
        while (y >= minBuildHeight) {
            int sectionY = y >> SECTION_SHIFT;
            int sectionIndex = chunk.getSectionIndexFromSectionY(sectionY);
            if (sectionIndex < 0 || sectionIndex >= chunk.getSectionsCount()) {
                y = (sectionY << SECTION_SHIFT) - 1;
                continue;
            }
            LevelChunkSection section = chunk.getSection(sectionIndex);
            if (section.hasOnlyAir()) {
                y = (sectionY << SECTION_SHIFT) - 1;
                continue;
            }
            int sectionMinY = Math.max(minBuildHeight, sectionY << SECTION_SHIFT);
            while (y >= sectionMinY) {
                BlockState state = section.getBlockState(localX, y & SECTION_MASK, localZ);
                if (state.blocksMotion() || !state.getFluidState().isEmpty()) {
                    if (!faces.isLeaves(faces.maskSetOf(state))) {
                        return y + 1;
                    }
                }
                y--;
            }
        }
        return minBuildHeight;
    }

    private BlockState blockStateAt(int x, int y, int z) {
        if (lastVoxelValid && x == lastX && y == lastY && z == lastZ && lastState != null) {
            return lastState;
        }
        BlockState state = readBlockState(x, y, z);
        lastX = x;
        lastY = y;
        lastZ = z;
        lastState = state;
        lastVoxelValid = true;
        return state;
    }

    private BlockState readBlockState(int x, int y, int z) {
        LevelChunk chunk = chunkAt(x >> SECTION_SHIFT, z >> SECTION_SHIFT);
        if (chunk == null) {
            return AIR_STATE;
        }
        int sectionIndex = chunk.getSectionIndexFromSectionY(y >> SECTION_SHIFT);
        if (sectionIndex < 0 || sectionIndex >= chunk.getSectionsCount()) {
            return AIR_STATE;
        }
        LevelChunkSection section = chunk.getSection(sectionIndex);
        if (section.hasOnlyAir()) {
            return AIR_STATE;
        }
        return section.getBlockState(x & SECTION_MASK, y & SECTION_MASK, z & SECTION_MASK);
    }

    @Nullable
    private LevelChunk chunkAt(int chunkX, int chunkZ) {
        SnowFieldReader.ChunkLookup current = lookup;
        if (current == null) {
            return null;
        }
        int dx = chunkX - originChunkX;
        int dz = chunkZ - originChunkZ;
        if (dx >= 0 && dx < GRID_DIAMETER_CHUNKS && dz >= 0 && dz < GRID_DIAMETER_CHUNKS) {
            int slot = dz * GRID_DIAMETER_CHUNKS + dx;
            if (!chunkFetched[slot]) {
                chunkGrid[slot] = current.loadedChunk(chunkX, chunkZ);
                chunkFetched[slot] = true;
            }
            return chunkGrid[slot];
        }
        return current.loadedChunk(chunkX, chunkZ);
    }
}
