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

package com.teammoeg.frostedheart.content.utility.vawt;

import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.bootstrap.common.ToolCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;

import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.teammoeg.chorda.text.CFormatHelper;
import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class VAWTBlock extends KineticBlock implements IBE<VAWTBlockEntity> {

    public static final BooleanProperty DAMAGED = BooleanProperty.create("damaged");
    public final VoxelShape shape;
    public final VAWTType type;

    public static final class VAWTType {
        final long durability;
        final float weight;

        private VAWTType(int durability, float weight) {
            this.durability = durability * 60L * 1000L;
            this.weight = weight;
        }

        public long getDurability() {
            // The title screen builds item tooltips too, and the server config is unloaded there.
            var multiplier = FHConfig.SERVER.VAWT.vawtDurability;
            return (long)(durability * (FHConfig.SERVER_CONFIG.isLoaded() ? multiplier.get() : multiplier.getDefault()));
        }
    }

    public static VAWTBlock create(Properties properties, int durability, float weight, VoxelShape shape) {
        return new VAWTBlock(properties, durability, weight, shape);
    }

    private VAWTBlock(Properties properties, int durability, float weight, VoxelShape shape) {
        super(properties);
        this.shape = shape;
        this.type = new VAWTType(durability, weight);
        this.registerDefaultState(defaultBlockState().setValue(DAMAGED, false));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        long durability = Math.max(0L, type.getDurability() - VAWTItem.getWear(stack));

        if (durability <= 0) {
            tooltip.add(Component.translatable("message.frostedheart.vawt.state.damaged").withStyle(ChatFormatting.RED));
            return;
        }
        
        tooltip.add(Component.translatable("gui.frostedheart.durability_left").append(CFormatHelper.msToTime(durability)).withStyle(ChatFormatting.GRAY));
        if (type.weight != 1) {
            tooltip.add(Component.translatable("message.frostedheart.vawt.speed_bonus",
                            Component.literal(String.valueOf(type.weight * 100 - 100)))
                    .withStyle(type.weight < 1 ? ChatFormatting.RED : ChatFormatting.GREEN));
        }
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        BlockEntity be = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (be instanceof VAWTBlockEntity turbine) {
            return List.of(setNBTOnStack(deviceStack(state), turbine, state));
        }
        return super.getDrops(state, params);
    }

    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        var entity = level.getBlockEntity(pos);
        return entity instanceof VAWTBlockEntity turbine
                ? setNBTOnStack(deviceStack(state), turbine, state)
                : super.getCloneItemStack(level, pos, state);
    }

    /** Preserves the placeable prototype item when the shared mechanical block is removed. */
    private ItemStack deviceStack(BlockState state) {
        return VawtTrials.isPrototype(state) ? new ItemStack(FHItems.VAWT_PROTOTYPE_ONE.get()) : new ItemStack(this);
    }

    private static ItemStack setNBTOnStack(ItemStack stack, VAWTBlockEntity turbine, BlockState state) {
        VAWTItem.setWear(stack, turbine.getDamage());
        if (turbine.trial() != null) turbine.trial().write(stack);
        if (turbine.directTrial()) stack.getOrCreateTag().putBoolean(VawtTrials.DIRECT_TRIAL, true);
        if (turbine.repairStrikes() > 0) stack.getOrCreateTag().putInt(VawtTrials.REPAIR_STRIKES, turbine.repairStrikes());
        if (turbine.firstTrialPending()) stack.getOrCreateTag().putBoolean(VawtTrials.FIRST_TRIAL_PENDING, true);
        if (state.getValue(DAMAGED)) {
            var stateTag = new CompoundTag();
            if (VawtTrials.isPrototype(state)) stateTag.putString(DAMAGED.getName(), "true");
            else stateTag.putBoolean(DAMAGED.getName(), true);
            stack.addTagElement("BlockStateTag", stateTag);
        }
        return stack;
    }

	@Override
	public void setPlacedBy(Level worldIn, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(worldIn, pos, state, placer, stack);
		BlockEntity blockEntity = worldIn.getBlockEntity(pos);
        if (blockEntity instanceof VAWTBlockEntity vawt) {
            vawt.setDamage(VAWTItem.getWear(stack));
            if (placer instanceof ServerPlayer player) VawtTrials.placed(vawt, player, stack);
        }

	}

    /** Takes a main-hand hammer strike or an empty-hand choice for a research machine. */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !(level.getBlockEntity(pos) instanceof VAWTBlockEntity turbine)) {
            return super.use(state, level, pos, player, hand, hit);
        }
        var held = player.getItemInHand(hand);
        boolean prototype = VawtTrials.isPrototype(state);
        if (prototype && state.getValue(DAMAGED) && held.canPerformAction(ToolCompat.hammer)) {
            if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
                VawtTrials.strike(server, turbine, actor);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if ((prototype || turbine.directTrial()) && held.isEmpty()) {
            if (player instanceof ServerPlayer actor) {
                VawtTrials.select(turbine, actor);
                if (prototype) VawtTrials.explainStall(turbine, actor);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return super.use(state, level, pos, player, hand, hit);
    }

    @Override
    public int getLightBlock(BlockState pState, BlockGetter pLevel, BlockPos pPos) {
        return 3;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(DAMAGED, Boolean.FALSE);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(DAMAGED);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter worldIn, BlockPos pos, CollisionContext context) {
        return shape;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == Direction.DOWN;
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return Direction.Axis.Y;
    }

    @Override
    public Class<VAWTBlockEntity> getBlockEntityClass() {
        return VAWTBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends VAWTBlockEntity> getBlockEntityType() {
        return FHBlockEntityTypes.VAWT.get();
    }
}
