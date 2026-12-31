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

package com.teammoeg.chorda.compat.jei;

import com.teammoeg.chorda.CompatModule;

import net.minecraft.resources.ResourceLocation;

public class JEICompat {

	public JEICompat() {
	}

    public static void showJEICategory(ResourceLocation rl) {
    	if(CompatModule.isJeiLoaded())
    		JEIPlugin.showJEICategory(rl);
    }

    /**
     * 打开 JEI 里做出它的配方。
     * <p>
     * Opens the recipes that make it.
     *
     * @param ingredient 物品或流体 / an {@code ItemStack} or a {@code FluidStack}
     */
    public static void showJEIFor(Object ingredient) {
    	if(CompatModule.isJeiLoaded())
    		JEIPlugin.showJEIFor(ingredient);
    }

    /**
     * 打开 JEI 里用到它的配方；它是机器时，还有在它里面做的配方。
     * <p>
     * Opens the recipes that use it and, for a machine, those made in it.
     *
     * @param ingredient 物品或流体 / an {@code ItemStack} or a {@code FluidStack}
     */
    public static void showJEIUsageFor(Object ingredient) {
    	if(CompatModule.isJeiLoaded())
    		JEIPlugin.showJEIUsageFor(ingredient);
    }

}
