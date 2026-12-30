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

import com.teammoeg.caupona.fluid.SoupFluid;
import com.teammoeg.caupona.util.StewInfo;
import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedheart.bootstrap.common.FHFluids;
import com.teammoeg.frostedheart.bootstrap.reference.FHTags;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.fluids.FluidActionResult;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.fluids.capability.IFluidHandlerItem;
import net.minecraftforge.fluids.capability.ItemFluidContainer;
import net.minecraftforge.fluids.capability.templates.FluidHandlerItemStack;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;

import static net.minecraftforge.fluids.capability.templates.FluidHandlerItemStack.FLUID_NBT_KEY;

public class DrinkContainerItem extends ItemFluidContainer {
    /** 每层雪可装入的量（mB），雪块和细雪按八层计 / Volume per snow layer in mB; full snow blocks count as eight layers. */
    private static final int SNOW_PER_LAYER = 250;

    public DrinkContainerItem(Properties properties, int capacity) {
        super(properties, capacity);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
    	BlockHitResult ray = Item.getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
		ItemStack cur=player.getItemInHand(hand);
		if (ray.getType() == Type.BLOCK) {
			BlockPos blockpos = ray.getBlockPos();
			FluidActionResult res=CUtils.pickupFluidFromWorld(cur, player, level, blockpos,ray.getDirection(),true);
			if(res.isSuccess()) {
				ItemStack result=res.getResult();
				//player.setItemInHand(hand, result);
				return InteractionResultHolder.sidedSuccess(result,level.isClientSide);
			}
			ItemStack scooped = scoopSnow(cur, cur.copyWithCount(1), player, level, blockpos, ray.getDirection());
			if (!scooped.isEmpty())
				return InteractionResultHolder.sidedSuccess(scooped, level.isClientSide);

            // if failed at picking up, empty the fluid inside if shift
            if (player.isShiftKeyDown()) {
            	IFluidHandlerItem handler=cur.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
            	if(handler!=null && !handler.getFluidInTank(0).isEmpty()) {
                    handler.drain(capacity, FluidAction.EXECUTE);
                    player.playSound(SoundEvents.BUCKET_EMPTY);
                    return InteractionResultHolder.sidedSuccess(handler.getContainer(), level.isClientSide);
                }
            }
        }
		
        if (isDrinkable( cur)) return ItemUtils.startUsingInstantly(level, player, hand);
        return InteractionResultHolder.pass(cur);

    }

    /**
     * 从雪、雪块或细雪中舀雪，只消耗装入所需的层数。
     * <p>
     * Scoops snow from a snow layer, snow block or powder snow, consuming only the layers needed.
     *
     * @param stack 手持的容器 / the held containers
     * @param container 实际装雪的单个容器 / the single container that receives the snow
     * @return 手中应留下的物品，没有装入时为空 / the stack to leave in hand, or empty if nothing was scooped
     */
    protected static ItemStack scoopSnow(ItemStack stack, ItemStack container, Player player, Level level, BlockPos pos, Direction side) {
        BlockState state = level.getBlockState(pos);
        int layers;
        if (state.is(Blocks.SNOW)) layers = state.getValue(SnowLayerBlock.LAYERS);
        else if (state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW)) layers = SnowLayerBlock.MAX_HEIGHT;
        else return ItemStack.EMPTY;
        if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, side, stack)) return ItemStack.EMPTY;

        IFluidHandlerItem handler = container.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
        int filled = handler.fill(new FluidStack(FHFluids.SNOW.get(), layers * SNOW_PER_LAYER), FluidAction.EXECUTE);
        if (filled <= 0) return ItemStack.EMPTY;

        int left = layers - Mth.positiveCeilDiv(filled, SNOW_PER_LAYER);
        BlockState remaining = Blocks.AIR.defaultBlockState();
        if (left > 0) {
            BlockState snow = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, left);
            if (snow.canSurvive(level, pos)) remaining = snow;
        }
        level.setBlockAndUpdate(pos, remaining);
        level.playSound(player, pos, SoundEvents.BUCKET_FILL_POWDER_SNOW, SoundSource.BLOCKS, 1.0F, 1.0F);

        if (stack.getCount() == 1) return handler.getContainer();
        CUtils.giveItem(player, handler.getContainer());
        return stack.copyWithCount(stack.getCount() - 1);
    }



	@Override
    public ItemStack finishUsingItem(ItemStack itemStack, Level level, LivingEntity livingEntity) {
        
        if (livingEntity instanceof Player player&&isDrinkable(itemStack)) {
            if (itemStack.getCount() == 1){
            	IFluidHandlerItem handler = itemStack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
                handler.drain(250, IFluidHandler.FluidAction.EXECUTE);
                return handler.getContainer();
            }
			ItemStack using=itemStack.split(1);
			IFluidHandlerItem handler = using.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
			handler.drain(250, IFluidHandler.FluidAction.EXECUTE);
			CUtils.giveItem(player, using);
			
			return itemStack;
        }
        return itemStack;
    }

    @Override
	public ItemStack getCraftingRemainingItem(ItemStack itemStack) {
    	if(!itemStack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).isPresent())return ItemStack.EMPTY;
    	IFluidHandlerItem handler = itemStack.copy().getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
    	if(handler==null)return ItemStack.EMPTY;
        if(handler.drain(250, IFluidHandler.FluidAction.EXECUTE).isEmpty())
        	return ItemStack.EMPTY;
		return handler.getContainer();
	}

	public int getUseDuration(ItemStack stack) {
        return isDrinkable(stack)?32:0;
    }

    public UseAnim getUseAnimation(ItemStack itemStack) {
        return isDrinkable(itemStack)?UseAnim.DRINK:UseAnim.NONE;
    }


    @Override
	public boolean isEdible() {
		return true;
	}
    private static final FoodProperties EMPTY=new FoodProperties.Builder().build();
	@Override
	public @org.jetbrains.annotations.Nullable FoodProperties getFoodProperties(ItemStack stack, @org.jetbrains.annotations.Nullable LivingEntity entity) {
		return stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).resolve().flatMap(s->Optional.ofNullable(SoupFluid.getInfoOrNull(s.getFluidInTank(0)))).map(StewInfo::getFood).orElse(EMPTY);
	}
	/**
     * Check if the item has at least 250mB of fluid other than unmelted snow
     * @param stack
     * @return
     */
    public static boolean isDrinkable(ItemStack stack) {
        IFluidHandlerItem fluidHandlerItem = stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
        FluidStack content = fluidHandlerItem.getFluidInTank(0);
        return content.getAmount() >= 250 && content.getFluid() != FHFluids.SNOW.get();
    }

    @Override
    public ICapabilityProvider initCapabilities(@Nonnull ItemStack stack, @Nullable CompoundTag nbt) {
        return new FluidHandlerItemStack(stack, this.capacity) {
			@Override
            public boolean isFluidValid(int tank, @Nonnull FluidStack stack) {
                return isValidFluid(stack);
            }
        };
    }
    public boolean isValidFluid(FluidStack stack) {
    	return stack.getFluid().is(FHTags.Fluids.DRINK.tag);
    }
    @Override
    public void appendHoverText(ItemStack itemStack, @Nullable Level level, List<Component> components, TooltipFlag tooltipFlag) {
        super.appendHoverText(itemStack, level, components, tooltipFlag);
        MutableComponent textComponent = Component.literal(Component.translatable("tooltip.frostedheart.empty").getString());
        int amount = 0;
        if (itemStack.getTagElement(FLUID_NBT_KEY) != null) {
            IFluidHandlerItem fluidHandlerItem = FluidUtil.getFluidHandler(itemStack).orElse(null);
            textComponent = Component.literal(fluidHandlerItem.getFluidInTank(0).getDisplayName().getString());
            amount = fluidHandlerItem.getFluidInTank(0).getAmount();
        }
        components.add(textComponent.copy().append(String.format(": %d / %dmB", amount, capacity)).setStyle(Style.EMPTY.applyFormat(ChatFormatting.GRAY)));
        components.add(Component.translatable("tooltip.frostedheart.drink_unit").append(" : 250mB").setStyle(Style.EMPTY.applyFormat(ChatFormatting.GRAY)));
    }

}
