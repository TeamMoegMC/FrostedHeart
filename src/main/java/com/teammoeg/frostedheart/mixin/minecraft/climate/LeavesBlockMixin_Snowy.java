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

package com.teammoeg.frostedheart.mixin.minecraft.climate;

import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeaves;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds the {@link SnowyLeaves#SNOW} blockstate property to all {@link LeavesBlock} blocks
 * and preserves the invariant that newly placed or waterlogged leaves have zero snow.
 */
@Mixin(LeavesBlock.class)
public abstract class LeavesBlockMixin_Snowy extends Block implements SimpleWaterloggedBlock {
    protected LeavesBlockMixin_Snowy(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void frostedheart$initDefaultSnowTier(BlockBehaviour.Properties properties, CallbackInfo callback) {
        BlockState currentDefault = this.defaultBlockState();
        if (currentDefault.hasProperty(SnowyLeaves.SNOW)
                && currentDefault.getValue(SnowyLeaves.SNOW) != SnowyLeaves.MIN_TIER) {
            this.registerDefaultState(currentDefault.setValue(SnowyLeaves.SNOW, SnowyLeaves.MIN_TIER));
        }
    }

    @Inject(method = "createBlockStateDefinition", at = @At("TAIL"))
    private void frostedheart$addSnowProperty(
            StateDefinition.Builder<Block, BlockState> builder,
            CallbackInfo callback
    ) {
        builder.add(SnowyLeaves.SNOW);
    }

    @Inject(method = "getStateForPlacement", at = @At("RETURN"), cancellable = true)
    private void frostedheart$clearSnowOnPlacement(
            BlockPlaceContext context,
            CallbackInfoReturnable<BlockState> callback
    ) {
        BlockState state = callback.getReturnValue();
        if (state != null
                && state.hasProperty(SnowyLeaves.SNOW)
                && state.getValue(SnowyLeaves.SNOW) != SnowyLeaves.MIN_TIER) {
            callback.setReturnValue(state.setValue(SnowyLeaves.SNOW, SnowyLeaves.MIN_TIER));
        }
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluidState) {
        if (!state.getValue(LeavesBlock.WATERLOGGED) && fluidState.getType() == Fluids.WATER) {
            if (!level.isClientSide()) {
                BlockState updated = state.setValue(LeavesBlock.WATERLOGGED, Boolean.TRUE);
                if (updated.hasProperty(SnowyLeaves.SNOW)
                        && updated.getValue(SnowyLeaves.SNOW) != SnowyLeaves.MIN_TIER) {
                    updated = updated.setValue(SnowyLeaves.SNOW, SnowyLeaves.MIN_TIER);
                }
                level.setBlock(pos, updated, Block.UPDATE_ALL);
                level.scheduleTick(pos, fluidState.getType(), fluidState.getType().getTickDelay(level));
            }
            return true;
        }
        return false;
    }
}
