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

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * The snow-covered form of one leaves block, registered by Frosted Heart next to it. Snow tiers 1 to 3 live here and
 * tier 0 is the plain leaves block itself, so vanilla and other mods' leaves keep their own block states and vanilla
 * block state IDs stay as vanilla servers number them.
 * <p>
 * Everything a player can observe beyond the snow follows the plain block: drops (its loot table), pick block, name,
 * flammability and ambient particles. Waterlogging turns the block back into its plain form, which never holds snow.
 */
public class SnowyLeavesBlock extends LeavesBlock {
    public static final IntegerProperty SNOW = IntegerProperty.create("snow", 1, SnowyLeaves.MAX_TIER);

    private final Supplier<? extends Block> base;

    /**
     * @param properties properties copied from the plain leaves, with the loot table taken from them
     * @param base       the plain leaves block, read only after registration
     */
    public SnowyLeavesBlock(Properties properties, Supplier<? extends Block> base) {
        super(properties);
        this.base = base;
    }

    /**
     * The plain leaves block that this block is the snowy form of.
     */
    public LeavesBlock getBase() {
        return (LeavesBlock) base.get();
    }

    /**
     * The plain leaves state with the same distance, persistence and waterlogging.
     */
    public BlockState toBaseState(BlockState state) {
        return copyLeafProperties(state, getBase().defaultBlockState());
    }

    /**
     * This block's state for a plain leaves state at a snow tier from 1 to 3.
     */
    public BlockState fromBaseState(BlockState baseState, int tier) {
        return copyLeafProperties(baseState, defaultBlockState()).setValue(SNOW, tier);
    }

    private static BlockState copyLeafProperties(BlockState from, BlockState to) {
        return to.setValue(DISTANCE, from.getValue(DISTANCE))
                .setValue(PERSISTENT, from.getValue(PERSISTENT))
                .setValue(WATERLOGGED, from.getValue(WATERLOGGED));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SNOW);
    }

    @Override
    public String getDescriptionId() {
        return getBase().getDescriptionId();
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        return getBase().getCloneItemStack(level, pos, toBaseState(state));
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        getBase().animateTick(toBaseState(state), level, pos, random);
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluidState) {
        if (state.getValue(WATERLOGGED) || fluidState.getType() != Fluids.WATER) {
            return false;
        }
        if (!level.isClientSide()) {
            level.setBlock(pos, toBaseState(state).setValue(WATERLOGGED, Boolean.TRUE), Block.UPDATE_ALL);
            level.scheduleTick(pos, fluidState.getType(), fluidState.getType().getTickDelay(level));
        }
        return true;
    }

    @Override
    public int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return toBaseState(state).getFlammability(level, pos, direction);
    }

    @Override
    public int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return toBaseState(state).getFireSpreadSpeed(level, pos, direction);
    }
}
