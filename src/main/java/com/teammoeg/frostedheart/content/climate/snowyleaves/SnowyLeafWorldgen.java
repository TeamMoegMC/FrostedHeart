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

package com.teammoeg.frostedheart.content.climate.snowyleaves;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.reference.FHTags;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Applies initial winter snow tiers to natural tree canopies when newly generated chunks promote to full.
 * All reads and writes stay strictly within the passed {@link LevelChunk} to avoid chunk-loading deadlocks.
 */
@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SnowyLeafWorldgen {
    private static final int CHUNK_COLUMN_COUNT = 256;
    private static final ThreadLocal<SweepScratch> SCRATCH = ThreadLocal.withInitial(SweepScratch::new);

    private SnowyLeafWorldgen() {
    }

    /**
     * Populates snowy leaf tiers once when a newly generated chunk promotes to a full {@link LevelChunk}.
     */
    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!event.isNewChunk()) {
            return;
        }
        if (event.getLevel() instanceof ServerLevel serverLevel
                && event.getChunk() instanceof LevelChunk levelChunk) {
            applyToNewChunk(serverLevel, levelChunk);
        }
    }

    /**
     * Runs the top-down snowy canopy sweep across all columns of a newly generated chunk.
     *
     * @return {@code true} if any leaf block state in the chunk was modified
     */
    public static boolean applyToNewChunk(ServerLevel level, LevelChunk chunk) {
        if (level.dimensionType().hasFixedTime()) {
            return false;
        }
        boolean modified = applyToChunkBounds(chunk, 0, 15, 0, 15);
        if (modified) {
            chunk.setUnsaved(true);
        }
        return modified;
    }

    /**
     * Checks whether a biome is excluded from initial winter leaf snowing.
     */
    static boolean isExcludedBiome(Holder<Biome> biome) {
        return biome.is(FHTags.Biomes.NOT_IMPROVED_WINTER.tag)
                || biome.is(FHTags.Biomes.IS_CAVE.tag);
    }

    /**
     * Runs the top-down snowy canopy sweep on an inclusive chunk-local column rectangle.
     *
     * @return {@code true} if any leaf block state inside the bounds was modified
     */
    static boolean applyToChunkBounds(
            LevelChunk chunk,
            int minLocalX,
            int maxLocalX,
            int minLocalZ,
            int maxLocalZ
    ) {
        int clampedMinX = Math.max(0, minLocalX);
        int clampedMaxX = Math.min(15, maxLocalX);
        int clampedMinZ = Math.max(0, minLocalZ);
        int clampedMaxZ = Math.min(15, maxLocalZ);
        if (clampedMinX > clampedMaxX || clampedMinZ > clampedMaxZ) {
            return false;
        }

        LevelChunkSection[] sections = chunk.getSections();
        int topLeafSectionIndex = -1;
        int bottomLeafSectionIndex = -1;
        for (int index = sections.length - 1; index >= 0; index--) {
            LevelChunkSection section = sections[index];
            if (!section.hasOnlyAir() && section.getStates().maybeHas(SnowyLeaves.SNOWABLE_LEAF_PREDICATE)) {
                if (topLeafSectionIndex < 0) {
                    topLeafSectionIndex = index;
                }
                bottomLeafSectionIndex = index;
            }
        }
        if (topLeafSectionIndex < 0) {
            return false;
        }

        SweepScratch scratch = SCRATCH.get();
        byte[] canopySnow = scratch.canopySnow;
        byte[] gapCount = scratch.gapCount;
        boolean[] seenLeaf = scratch.seenLeaf;
        int[] topBlockingY = scratch.topBlockingY;

        int maxTopBlockingY = Integer.MIN_VALUE;
        for (int localZ = clampedMinZ; localZ <= clampedMaxZ; localZ++) {
            int rowOffset = localZ << 4;
            for (int localX = clampedMinX; localX <= clampedMaxX; localX++) {
                int columnIndex = localX | rowOffset;
                int columnTopY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, localX, localZ);
                topBlockingY[columnIndex] = columnTopY;
                canopySnow[columnIndex] = (byte) SnowyLeaves.MAX_TIER;
                gapCount[columnIndex] = 0;
                seenLeaf[columnIndex] = false;
                if (columnTopY > maxTopBlockingY) {
                    maxTopBlockingY = columnTopY;
                }
            }
        }

        int startY = Math.min(chunk.getMaxBuildHeight() - 1, maxTopBlockingY);
        int endY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(bottomLeafSectionIndex));
        if (startY < endY) {
            return false;
        }

        boolean modified = false;
        for (int y = startY; y >= endY; y--) {
            LevelChunkSection section = sections[chunk.getSectionIndex(y)];
            int localY = y & 15;
            boolean anyActive = false;

            if (section.hasOnlyAir()) {
                for (int localZ = clampedMinZ; localZ <= clampedMaxZ; localZ++) {
                    int rowOffset = localZ << 4;
                    for (int localX = clampedMinX; localX <= clampedMaxX; localX++) {
                        int columnIndex = localX | rowOffset;
                        if (canopySnow[columnIndex] <= 0) {
                            continue;
                        }
                        if (y > topBlockingY[columnIndex]) {
                            anyActive = true;
                            continue;
                        }
                        if (seenLeaf[columnIndex]) {
                            int nextGap = gapCount[columnIndex] + 1;
                            gapCount[columnIndex] = (byte) nextGap;
                            if (nextGap > SnowyLeaves.MAX_AIR_GAP_SCAN) {
                                canopySnow[columnIndex] = 0;
                            }
                        }
                        if (canopySnow[columnIndex] > 0) {
                            anyActive = true;
                        }
                    }
                }
            } else {
                for (int localZ = clampedMinZ; localZ <= clampedMaxZ; localZ++) {
                    int rowOffset = localZ << 4;
                    for (int localX = clampedMinX; localX <= clampedMaxX; localX++) {
                        int columnIndex = localX | rowOffset;
                        int activeTier = canopySnow[columnIndex];
                        if (activeTier <= 0) {
                            continue;
                        }
                        if (y > topBlockingY[columnIndex]) {
                            anyActive = true;
                            continue;
                        }
                        BlockState state = section.getBlockState(localX, localY, localZ);
                        if (SnowyLeafRules.isCanopyGapPassThrough(state)) {
                            if (seenLeaf[columnIndex]) {
                                int nextGap = gapCount[columnIndex] + 1;
                                gapCount[columnIndex] = (byte) nextGap;
                                if (nextGap > SnowyLeaves.MAX_AIR_GAP_SCAN) {
                                    canopySnow[columnIndex] = 0;
                                }
                            }
                        } else if (SnowyLeaves.isSnowableLeaf(state)) {
                            if (state.getValue(LeavesBlock.WATERLOGGED)) {
                                if (state.getValue(SnowyLeaves.SNOW) != SnowyLeaves.MIN_TIER) {
                                    section.setBlockState(
                                            localX,
                                            localY,
                                            localZ,
                                            state.setValue(SnowyLeaves.SNOW, SnowyLeaves.MIN_TIER),
                                            false
                                    );
                                    modified = true;
                                }
                                canopySnow[columnIndex] = 0;
                            } else {
                                Holder<Biome> biome = section.getNoiseBiome(localX >> 2, localY >> 2, localZ >> 2);
                                if (isExcludedBiome(biome)) {
                                    canopySnow[columnIndex] = 0;
                                } else {
                                    if (state.getValue(SnowyLeaves.SNOW) != activeTier) {
                                        section.setBlockState(
                                                localX,
                                                localY,
                                                localZ,
                                                state.setValue(SnowyLeaves.SNOW, activeTier),
                                                false
                                        );
                                        modified = true;
                                    }
                                    seenLeaf[columnIndex] = true;
                                    gapCount[columnIndex] = 0;
                                    canopySnow[columnIndex] = (byte) Math.max(
                                            SnowyLeaves.MIN_TIER,
                                            activeTier - SnowyLeaves.CANOPY_DEPTH_STEP
                                    );
                                }
                            }
                        } else {
                            canopySnow[columnIndex] = 0;
                        }
                        if (canopySnow[columnIndex] > 0) {
                            anyActive = true;
                        }
                    }
                }
            }

            if (!anyActive) {
                break;
            }
        }

        return modified;
    }

    private static final class SweepScratch {
        private final byte[] canopySnow = new byte[CHUNK_COLUMN_COUNT];
        private final byte[] gapCount = new byte[CHUNK_COLUMN_COUNT];
        private final boolean[] seenLeaf = new boolean[CHUNK_COLUMN_COUNT];
        private final int[] topBlockingY = new int[CHUNK_COLUMN_COUNT];
    }
}
