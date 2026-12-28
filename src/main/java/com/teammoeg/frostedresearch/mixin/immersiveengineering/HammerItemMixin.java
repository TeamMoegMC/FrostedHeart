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

package com.teammoeg.frostedresearch.mixin.immersiveengineering;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.teammoeg.frostedresearch.knowledge.LockedAccessHints;

import blusunrize.immersiveengineering.common.items.HammerItem;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraftforge.common.util.FakePlayer;

/** Keeps the hammer from turning the parts of a machine that the player may not put together yet. */
@Mixin(HammerItem.class)
public class HammerItemMixin {
    /**
     * By this call the hammer has tried every structure and is about to turn or configure the block it hit. The belt of an
     * assembler would then point the wrong way, and the hammer could not build the machine after the study either.
     */
    @Inject(method = "onItemUseFirst", remap = false, cancellable = true, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/level/Level;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private void fr$leaveRefusedMachine(ItemStack stack, UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        var player = context.getPlayer();
        if (player != null && !(player instanceof FakePlayer)
                && LockedAccessHints.refusesMachine(player, context.getClickedPos(), context.getClickedFace()))
            cir.setReturnValue(InteractionResult.FAIL);
    }
}
