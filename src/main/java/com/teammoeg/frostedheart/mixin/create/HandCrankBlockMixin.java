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

package com.teammoeg.frostedheart.mixin.create;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.crank.HandCrankBlock;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.teammoeg.frostedresearch.knowledge.IdeaAcquisitionService;
import com.teammoeg.frostedresearch.knowledge.KnowledgeBehaviorBridge;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Unique;
import com.teammoeg.frostedheart.util.Lang;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.FakePlayer;

@Mixin(HandCrankBlock.class)
public class HandCrankBlockMixin {
    @Unique
    private static final ResourceLocation frost$crankTurned = new ResourceLocation("frostedresearch", "hand_crank_turned");

    /** The successful block use has already applied the crank's pulse. */
    @Inject(method = "use", at = @At("RETURN"))
    private void frost$researchCranking(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
            BlockHitResult hit, CallbackInfoReturnable<InteractionResult> callback) {
        if (player instanceof ServerPlayer serverPlayer && !(player instanceof FakePlayer)
                && callback.getReturnValue().consumesAction() && state.is(AllBlocks.HAND_CRANK.get())
                && level.getBlockEntity(pos) instanceof HandCrankBlockEntity
                && KnowledgeBehaviorBridge.interested(frost$crankTurned)) {
            IdeaAcquisitionService.emit(serverPlayer, frost$crankTurned, Optional.empty());
        }
    }

    /**
     * @author khjxiaogu
     * @reason Disable fake player from making energy
     */
    @Inject(at = @At("INVOKE"), method = "use", cancellable = true)
    public void use(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn,
		BlockHitResult hit,CallbackInfoReturnable<InteractionResult> ci) {
        if (player instanceof FakePlayer) {
            worldIn.destroyBlock(pos, true);
            ci.setReturnValue(InteractionResult.FAIL);
        } else if (player.getFoodData().getFoodLevel() < 4) {
            if (player.getCommandSenderWorld().isClientSide)
                player.displayClientMessage(Lang.translateMessage("crank.feel_hunger"), true);
            ci.setReturnValue(InteractionResult.FAIL);
        }
    }
}
