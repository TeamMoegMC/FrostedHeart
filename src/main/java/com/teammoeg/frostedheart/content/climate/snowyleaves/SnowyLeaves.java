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

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import java.util.function.Predicate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Shared blockstate property, constants, and state helpers for climate-reactive snowy leaves.
 */
public final class SnowyLeaves {
    public static final int MIN_TIER = 0;
    public static final int MAX_TIER = 3;
    public static final int TIER_COUNT = 4;

    public static final IntegerProperty SNOW = IntegerProperty.create("snow", MIN_TIER, MAX_TIER);

    public static final float ACCUMULATE_TEMP_C = WorldTemperature.SNOW_REACHES_GROUND;
    public static final float MELT_TEMP_C = WorldTemperature.WATER_ICE_MELTS;

    public static final int MAX_AIR_GAP_SCAN = 6;
    public static final int CANOPY_DEPTH_STEP = 1;

    public static final int SILENT_CLIENT_UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    public static final Predicate<BlockState> SNOWABLE_LEAF_PREDICATE = SnowyLeaves::isSnowableLeaf;

    private SnowyLeaves() {
    }

    /**
     * Checks whether a block state belongs to a leaves block that carries the snow tier property.
     */
    public static boolean isSnowableLeaf(BlockState state) {
        return state.getBlock() instanceof LeavesBlock && state.hasProperty(SNOW);
    }

    /**
     * Reads the snow tier of a block state, returning {@link #MIN_TIER} for non-snowable states.
     */
    public static int getTier(BlockState state) {
        if (!isSnowableLeaf(state)) {
            return MIN_TIER;
        }
        return state.getValue(SNOW);
    }

    /**
     * Returns a block state with its snow tier clamped to the valid range.
     */
    public static BlockState withTier(BlockState state, int tier) {
        if (!isSnowableLeaf(state)) {
            return state;
        }
        int clampedTier = Math.max(MIN_TIER, Math.min(MAX_TIER, tier));
        if (state.getValue(SNOW) == clampedTier) {
            return state;
        }
        return state.setValue(SNOW, clampedTier);
    }
}
