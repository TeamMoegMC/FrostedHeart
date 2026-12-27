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

package com.teammoeg.frostedheart.content.water.item;

import com.teammoeg.frostedheart.bootstrap.common.FHItems;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandlerItem;

public class FluidBottleItem extends SingleUseSwapDrinkContainerItem{
    public FluidBottleItem(Properties properties) {
        super(properties, 250);
    }

    @Override
    public Component getName(ItemStack stack) {
        IFluidHandlerItem fluidHandlerItem =  stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
        FluidStack fluidStack = fluidHandlerItem.getFluidInTank(0);
        if (fluidStack.isEmpty()) return super.getName(stack);

        Component component = fluidStack.getDisplayName();
        return component.copy().append(Component.translatable("item.frostedheart.fluid_bottle"));
    }

    @Override
    public ItemStack getContainerItem() {
        return new ItemStack(Items.GLASS_BOTTLE);
    }

	@Override
	public ItemStack getDrinkItem() {
		return new ItemStack(FHItems.fluid_bottle.get());
	}

    /**
     * 用原版玻璃瓶舀雪，得到装雪的流体瓶。
     * <p>
     * Scoops the targeted snow with vanilla glass bottles, producing a snow-filled fluid bottle.
     *
     * @return 手中应留下的物品，没有装入时为空 / the stack to leave in hand, or empty if nothing was scooped
     */
    public static ItemStack scoopSnowWithGlassBottle(ItemStack bottles, Player player, Level level) {
        BlockHitResult ray = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (ray.getType() != HitResult.Type.BLOCK) return ItemStack.EMPTY;
        return scoopSnow(bottles, new ItemStack(FHItems.fluid_bottle.get()), player, level, ray.getBlockPos(), ray.getDirection());
    }


}
