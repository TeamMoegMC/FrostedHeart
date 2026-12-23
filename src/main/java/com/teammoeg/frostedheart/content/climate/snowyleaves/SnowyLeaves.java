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
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * Constants and state helpers for climate-reactive snowy leaves. A leaf's snow tier is 0 on the plain leaves block
 * and 1 to 3 on the {@link SnowyLeavesBlock} registered for it, so changing the tier swaps between the two blocks
 * while keeping distance, persistence and waterlogging. Every reader and writer of the tier goes through
 * {@link #isSnowableLeaf}, {@link #getTier} and {@link #withTier}.
 */
public final class SnowyLeaves {
    public static final int MIN_TIER = 0;
    public static final int MAX_TIER = 3;
    public static final int TIER_COUNT = 4;

    public static final float ACCUMULATE_TEMP_C = WorldTemperature.SNOW_REACHES_GROUND;
    public static final float MELT_TEMP_C = WorldTemperature.WATER_ICE_MELTS;

    public static final int MAX_AIR_GAP_SCAN = 6;
    public static final int CANOPY_DEPTH_STEP = 1;

    public static final int SILENT_CLIENT_UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    public static final Predicate<BlockState> SNOWABLE_LEAF_PREDICATE = SnowyLeaves::isSnowableLeaf;

    private SnowyLeaves() {
    }

    /**
     * Checks whether a block state is a plain leaves block with a registered snowy form, or that snowy form.
     */
    public static boolean isSnowableLeaf(BlockState state) {
        Block block = state.getBlock();
        return block instanceof SnowyLeavesBlock || families().containsKey(block);
    }

    /**
     * Reads the snow tier of a block state: 1 to 3 on a snowy leaves block, otherwise {@link #MIN_TIER}.
     */
    public static int getTier(BlockState state) {
        if (state.getBlock() instanceof SnowyLeavesBlock) {
            return state.getValue(SnowyLeavesBlock.SNOW);
        }
        return MIN_TIER;
    }

    /**
     * Returns the state of the same leaf at a snow tier clamped to the valid range, swapping between the plain and
     * snowy block as needed. Returns the state itself for blocks that are not snowable leaves.
     */
    public static BlockState withTier(BlockState state, int tier) {
        Block block = state.getBlock();
        SnowyLeavesBlock snowy = block instanceof SnowyLeavesBlock snowyBlock
                ? snowyBlock
                : families().get(block);
        if (snowy == null) {
            return state;
        }
        int clampedTier = Math.max(MIN_TIER, Math.min(MAX_TIER, tier));
        if (getTier(state) == clampedTier) {
            return state;
        }
        BlockState baseState = block == snowy ? snowy.toBaseState(state) : state;
        return clampedTier == MIN_TIER ? baseState : snowy.fromBaseState(baseState, clampedTier);
    }

    /**
     * The plain leaves state of a snowy leaves state, or the state itself for any other block.
     */
    public static BlockState toBaseState(BlockState state) {
        if (state.getBlock() instanceof SnowyLeavesBlock snowy) {
            return snowy.toBaseState(state);
        }
        return state;
    }

    /**
     * The snowy leaves block registered for a plain leaves block, or null.
     */
    @Nullable
    public static SnowyLeavesBlock snowyFormOf(Block base) {
        return families().get(base);
    }

    /**
     * Every registered snowy leaves block, keyed by its plain leaves block.
     */
    public static Map<Block, SnowyLeavesBlock> snowyByBase() {
        return families();
    }

    @Nullable
    private static volatile Map<Block, SnowyLeavesBlock> snowyByBase;

    /**
     * Built on first use, which comes after block registration (world ticks, worldgen, client model setup), and kept
     * only once it holds the registered snowy blocks, so a call before registration cannot cache an empty table.
     */
    private static Map<Block, SnowyLeavesBlock> families() {
        Map<Block, SnowyLeavesBlock> families = snowyByBase;
        if (families == null) {
            families = buildFamilyTable();
            if (!families.isEmpty()) {
                snowyByBase = families;
            }
        }
        return families;
    }

    private static Map<Block, SnowyLeavesBlock> buildFamilyTable() {
        Map<Block, SnowyLeavesBlock> families = new IdentityHashMap<>();
        for (Block block : ForgeRegistries.BLOCKS) {
            if (block instanceof SnowyLeavesBlock snowy) {
                SnowyLeavesBlock previous = families.put(snowy.getBase(), snowy);
                if (previous != null) {
                    throw new IllegalStateException("Two snowy forms registered for "
                            + ForgeRegistries.BLOCKS.getKey(snowy.getBase()));
                }
            }
        }
        return Collections.unmodifiableMap(families);
    }
}
