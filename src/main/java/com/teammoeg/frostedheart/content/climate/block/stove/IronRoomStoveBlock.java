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

package com.teammoeg.frostedheart.content.climate.block.stove;

import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;
import java.util.List;

/** A one-block room heater: use an empty hand to inspect fuel and sneak to toggle the damper. */
public class IronRoomStoveBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final String MESSAGE = "message.frostedheart.iron_room_stove.";

    public IronRoomStoveBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(LIT, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new IronRoomStoveBlockEntity(pos, state);
    }

    @Nullable
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || !state.getValue(LIT) ? null : createTickerHelper(type,
                FHBlockEntityTypes.IRON_ROOM_STOVE.get(), IronRoomStoveBlockEntity::serverTick);
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        int burn = held.isEmpty() ? 0 : IronRoomStoveBlockEntity.solidFuelTicks(held);
        if (!held.isEmpty() && burn <= 0) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof IronRoomStoveBlockEntity stove))
            return InteractionResult.PASS;
        if (!held.isEmpty()) {
            if (!stove.addFuel(burn)) {
                player.displayClientMessage(Component.translatable(MESSAGE + "full"), true);
                return InteractionResult.CONSUME;
            }
            if (!player.getAbilities().instabuild) held.shrink(1);
        } else if (stove.getFuelTicks() == 0) {
            player.displayClientMessage(Component.translatable(MESSAGE + "empty"), true);
            return InteractionResult.CONSUME;
        }
        boolean light = state.getValue(LIT);
        if (burn > 0) light = true;
        else if (player.isShiftKeyDown()) light = !light;
        if (light != state.getValue(LIT)) {
            level.setBlock(pos, state.setValue(LIT, light), Block.UPDATE_ALL);
            if (!light) MinecraftThermalInput.onStoveOutput(server, pos, IronRoomStoveBlockEntity.HEAT_PROFILE, 0.0D);
        }
        player.displayClientMessage(Component.translatable(MESSAGE + (light ? "burning" : "paused"),
                (stove.getFuelTicks() + 19) / 20), true);
        return InteractionResult.CONSUME;
    }

    /** The dropped stove keeps its unburned fuel; placing it restores the fuel with the stove paused. */
    @Override public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof IronRoomStoveBlockEntity stove)
            for (ItemStack drop : drops)
                if (drop.is(asItem())) stove.saveFuelTo(drop);
        return drops;
    }

    @Override public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        int fuel = IronRoomStoveBlockEntity.fuelTicksIn(stack);
        if (fuel > 0) tooltip.add(Component.translatable("tooltip.frostedheart.iron_room_stove.fuel", (fuel + 19) / 20)
                .withStyle(ChatFormatting.GRAY));
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (state.getBlock() != next.getBlock() && level instanceof ServerLevel server)
            MinecraftThermalInput.onStoveOutput(server, pos, IronRoomStoveBlockEntity.HEAT_PROFILE, 0.0D);
        super.onRemove(state, level, pos, next, moving);
    }
}
