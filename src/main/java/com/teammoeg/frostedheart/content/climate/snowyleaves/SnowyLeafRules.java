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

import static com.teammoeg.frostedheart.content.climate.WorldTemperature.BlockTemperatureUse.SURROUNDINGS;

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Shared canopy pass-through predicate and runtime snowfall/thawing rules for snowy leaves.
 */
public final class SnowyLeafRules {
    private SnowyLeafRules() {
    }

    /**
     * Checks whether vertical snow propagation can pass through a block below the column heightmap.
     */
    public static boolean isCanopyGapPassThrough(BlockState state) {
        return state.isAir() || state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK);
    }

    /**
     * Checks whether the block above a leaf carries snow cover that triggers the hanging side drape.
     */
    public static boolean isSnowCoverForDrape(BlockState state) {
        return state.getBlock() instanceof SnowLayerBlock || state.is(Blocks.SNOW_BLOCK);
    }

    /**
     * Computes the maximum snow tier allowed for a leaf column position using only chunk-local data.
     */
    public static int computeAccumulationCap(LevelChunk chunk, int x, int y, int z) {
        int localX = x & 15;
        int localZ = z & 15;
        int firstAboveBlockingY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, localX, localZ) + 1;
        int maxBuildY = chunk.getMaxBuildHeight();

        if (y + 1 >= firstAboveBlockingY) {
            return SnowyLeaves.MAX_TIER;
        }

        int maxOffset = SnowyLeaves.MAX_AIR_GAP_SCAN + 1;
        for (int offset = 1; offset <= maxOffset; offset++) {
            int checkY = y + offset;
            if (checkY >= maxBuildY) {
                return SnowyLeaves.MAX_TIER;
            }
            BlockState above = getBlockStateInChunk(chunk, localX, checkY, localZ);
            if (isCanopyGapPassThrough(above)) {
                if (checkY + 1 >= firstAboveBlockingY) {
                    return SnowyLeaves.MAX_TIER;
                }
            } else if (SnowyLeaves.isSnowableLeaf(above)) {
                if (above.getValue(LeavesBlock.WATERLOGGED)) {
                    return SnowyLeaves.MIN_TIER;
                }
                return Math.max(SnowyLeaves.MIN_TIER, SnowyLeaves.getTier(above) - SnowyLeaves.CANOPY_DEPTH_STEP);
            } else {
                return SnowyLeaves.MIN_TIER;
            }
        }

        return SnowyLeaves.MIN_TIER;
    }

    /**
     * Computes the next snow tier for a sampled leaf block during a climate random tick.
     */
    public static int computeNextTier(
            ServerLevel level,
            LevelChunk chunk,
            BlockPos pos,
            BlockState state,
            boolean isSnowing
    ) {
        if (state.getValue(LeavesBlock.WATERLOGGED)) {
            return SnowyLeaves.MIN_TIER;
        }

        int currentTier = SnowyLeaves.getTier(state);
        if (currentTier == SnowyLeaves.MIN_TIER) {
            if (!isSnowing) {
                return SnowyLeaves.MIN_TIER;
            }
            int cap = computeAccumulationCap(chunk, pos.getX(), pos.getY(), pos.getZ());
            if (cap <= SnowyLeaves.MIN_TIER) {
                return SnowyLeaves.MIN_TIER;
            }
            double tempC = warmerOfLeafAndAir(level, chunk, pos);
            if (tempC < SnowyLeaves.ACCUMULATE_TEMP_C) {
                return SnowyLeaves.MIN_TIER + 1;
            }
            return SnowyLeaves.MIN_TIER;
        }

        double tempC = warmerOfLeafAndAir(level, chunk, pos);
        if (tempC >= SnowyLeaves.MELT_TEMP_C) {
            return currentTier - 1;
        }

        if (isSnowing && tempC < SnowyLeaves.ACCUMULATE_TEMP_C && currentTier < SnowyLeaves.MAX_TIER) {
            int cap = computeAccumulationCap(chunk, pos.getX(), pos.getY(), pos.getZ());
            if (currentTier < cap) {
                return currentTier + 1;
            }
        }

        return currentTier;
    }

    /**
     * Applies one climate random tick to a snowable leaf block, updating it silently when its tier changes.
     *
     * @return {@code true} if the leaf snow tier changed and the block was updated
     */
    public static boolean randomTickLeaf(
            ServerLevel level,
            LevelChunk chunk,
            BlockPos pos,
            BlockState state,
            boolean isSnowing
    ) {
        int currentTier = SnowyLeaves.getTier(state);
        int nextTier = computeNextTier(level, chunk, pos, state, isSnowing);
        if (nextTier == currentTier) {
            return false;
        }
        level.setBlock(pos, SnowyLeaves.withTier(state, nextTier), SnowyLeaves.SILENT_CLIENT_UPDATE_FLAGS);
        return true;
    }

    /** Radiation can warm a leaf while the air next to it stays cold. */
    private static double warmerOfLeafAndAir(ServerLevel level, LevelChunk chunk, BlockPos pos) {
        double airC = WorldTemperature.getTempAtBlock(level, pos, SURROUNDINGS);
        double leafC = MinecraftThermalInput.materialTemperature(level, chunk, pos, null);
        return Double.isFinite(leafC) ? Math.max(leafC, airC) : airC;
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
}
