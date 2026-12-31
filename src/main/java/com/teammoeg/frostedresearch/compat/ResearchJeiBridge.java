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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.compat;

import com.teammoeg.chorda.CompatModule;
import com.teammoeg.frostedresearch.knowledge.client.ui.ResearchDossierPage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Keeps ordinary research classes loadable when JEI is absent. */
public final class ResearchJeiBridge {
    private ResearchJeiBridge() {
    }

    public static void sync() {
        if (CompatModule.isJeiLoaded()) JEICompat.scheduleSyncJEI();
    }

    public static void showRecipes(ItemStack stack) {
        if (CompatModule.isJeiLoaded()) JEICompat.showJEIFor(stack);
    }

    public static void showCategory(ResourceLocation category) {
        if (CompatModule.isJeiLoaded()) JEICompat.showJEICategory(category);
    }

    /**
     * Recipes as journal blocks in JEI's own layout, one block per machine; none without JEI.
     *
     * @param recipes the recipes to draw; the ones JEI has a layout for are taken out of the list
     */
    public static List<ResearchDossierPage.Block> recipeBlocks(List<ResourceLocation> recipes) {
        return CompatModule.isJeiLoaded() ? JeiRecipeBlock.of(recipes) : List.of();
    }
}
