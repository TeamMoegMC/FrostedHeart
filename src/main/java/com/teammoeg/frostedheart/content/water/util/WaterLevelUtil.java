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

package com.teammoeg.frostedheart.content.water.util;

import java.util.Random;

import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.bootstrap.common.FHMobEffects;
import com.teammoeg.frostedheart.content.water.capability.WaterLevelCapability;
import com.teammoeg.frostedheart.content.water.recipe.WaterLevelAndEffectRecipe;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;


public class WaterLevelUtil {
    public static boolean drink(Player player, ItemStack stack) {
        Level level = player.level();
        Random rand = new Random();

        WaterLevelAndEffectRecipe wRecipe = WaterLevelAndEffectRecipe.getRecipeFromItem(level, stack);

        if (wRecipe != null) {
            WaterLevelCapability.getCapability(player).ifPresent(data -> {
                if (player.getRemainingFireTicks() > 0 && wRecipe.getWaterLevel() >= 4) {//extinguish player
                    if (!level.isClientSide()) {
                        data.addWaterLevel(player, wRecipe.getWaterLevel() - 4);
                        data.addWaterSaturationLevel(player, Math.max(wRecipe.getWaterSaturationLevel() - 4, 0));
                    }
                    player.playSound(SoundEvents.FIRE_EXTINGUISH, 1.0F, 1.0F);
                    player.clearFire();
                } else {//add water level
                    if (!level.isClientSide()) {
                        data.addWaterLevel(player, wRecipe.getWaterLevel());
                        data.addWaterSaturationLevel(player, wRecipe.getWaterSaturationLevel());
                    }
                }
            });
            for (var effect : wRecipe.getMobEffects()) {
                if (rand.nextFloat() < effect.getSecond()) {
                    player.addEffect(new MobEffectInstance(effect.getFirst()));
                }
            }
            if (wRecipe.getProbability() != 0) {
                if (rand.nextDouble() < wRecipe.getProbability()) {
                    player.addEffect(new MobEffectInstance(FHMobEffects.THIRST.get(), wRecipe.getDuration(), wRecipe.getAmplifier()));
                }
            }
            return true;
        }
        return false;
    }

    public static boolean drink(Player player, Fluid fluid) {
        ItemStack stack = new ItemStack(FHItems.fluid_bottle.get());
        IFluidHandler fluidHandler = FluidUtil.getFluidHandler(stack).orElse(null);
        fluidHandler.fill(new FluidStack(fluid, 250), IFluidHandler.FluidAction.EXECUTE);
        return WaterLevelUtil.drink(player, stack);
    }

    public static boolean canPlayerAddWaterExhaustionLevel(Player player) {
        return !(player instanceof FakePlayer) && !player.getAbilities().invulnerable && WaterLevelCapability.getCapability(player) != null&&player.level().getDifficulty()!=Difficulty.PEACEFUL;
    }
}
