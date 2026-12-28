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

package com.teammoeg.frostedresearch.mixin.minecraft.research;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Names the crafting player while a grid looks up its recipe, so {@link RecipeManagerMixin_Research} skips locked ones.
 * A recipe lent for a trial may share its grid with the one the same study unlocks at the end. The first match alone
 * would leave the output empty whenever that happens to be the locked one.
 */
@Mixin(CraftingMenu.class)
public abstract class CraftingMenuMixin_Research {
    @Inject(method = "slotChangedCraftingGrid", at = @At("HEAD"))
    private static void fr$lookUpForPlayer(AbstractContainerMenu menu, Level level, Player player, CraftingContainer grid,
                                           ResultContainer result, CallbackInfo ci) {
        ForgeHooks.setCraftingPlayer(player);
    }

    @Inject(method = "slotChangedCraftingGrid", at = @At("RETURN"))
    private static void fr$lookedUp(AbstractContainerMenu menu, Level level, Player player, CraftingContainer grid,
                                    ResultContainer result, CallbackInfo ci) {
        ForgeHooks.setCraftingPlayer(null);
    }
}
