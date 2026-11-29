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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

import static com.teammoeg.frostedheart.content.climate.block.stove.StoveGeometry.modelBox;

/** A one-block room heater: every face accepts one whole solid fuel or toggles the damper with an empty hand. */
public class IronRoomStoveBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    // Solid surfaces from the south-front model, not its full bounding box; feet leave an actual gap.
    private static final VoxelShape[] SHAPES = new VoxelShape[4];
    static {
        for (Direction front : Direction.Plane.HORIZONTAL) {
            VoxelShape shape = Shapes.or(
                    modelBox(front, 2.4375, 0, 1.9375, 4.875, 2.0625, 4.3125),
                    modelBox(front, 2.4375, 0, 10.8125, 4.875, 2.0625, 13.1875),
                    modelBox(front, 11.125, 0, 1.9375, 13.5625, 2.0625, 4.3125),
                    modelBox(front, 11.125, 0, 10.8125, 13.5625, 2.0625, 13.1875),
                    modelBox(front, 1.5, 2.0625, 0.9375, 14.5, 2.875, 14.125),
                    modelBox(front, 2.25, 2.875, 1.4375, 13.75, 5.5, 13.5),
                    modelBox(front, 1.375, 5.5, 1, 14.625, 6.1875, 14.125),
                    modelBox(front, 2.5, 6.1875, 1.4375, 13.5, 13.75, 13.1875),
                    modelBox(front, 0.6875, 13.75, 0.625, 15.3125, 15, 15.1875),
                    modelBox(front, 0, 15, 0, 16, 15.875, 16), // 16 × 16 top, 0.125 units below the ceiling
                    modelBox(front, 1.625, 6.625, 2.3125, 2.5, 13.375, 3.4375),
                    modelBox(front, 1.625, 6.625, 6.5, 2.5, 13.375, 7.625),
                    modelBox(front, 1.625, 6.625, 10.6875, 2.5, 13.375, 11.8125),
                    modelBox(front, 13.5, 6.625, 2.3125, 14.375, 13.375, 3.4375),
                    modelBox(front, 13.5, 6.625, 6.5, 14.375, 13.375, 7.625),
                    modelBox(front, 13.5, 6.625, 10.6875, 14.375, 13.375, 11.8125),
                    modelBox(front, 3.125, 6.5, 13.1875, 12.875, 12.375, 13.625),
                    modelBox(front, 4.125, 12.375, 13.1875, 11.875, 13.125, 13.625),
                    modelBox(front, 3.5625, 6.875, 13.625, 12.4375, 11.9375, 14.3125),
                    modelBox(front, 4.5625, 11.9375, 13.625, 11.4375, 12.75, 14.3125),
                    modelBox(front, 4.75, 9.9375, 14.3125, 10.9375, 10.5625, 14.6875),
                    modelBox(front, 2.625, 6.6875, 13.1875, 3.9375, 12.1875, 14.625),
                    modelBox(front, 11.0625, 8, 14.3125, 12.4375, 9.75, 15),
                    modelBox(front, 11.2022964, 6.4216648, 14.9375, 13.2304945, 9.7013789, 15.625), // rotated latch envelope
                    modelBox(front, 3.625, 3.25, 13.5, 12.375, 4.875, 14.125));
            SHAPES[front.get2DDataValue()] = shape;
        }
    }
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

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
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
        boolean light = burn > 0 || !state.getValue(LIT);
        if (light != state.getValue(LIT)) {
            level.setBlock(pos, state.setValue(LIT, light), Block.UPDATE_ALL);
            if (!light) MinecraftThermalInput.onStoveOutput(server, pos, IronRoomStoveBlockEntity.HEAT_PROFILE, 0.0D);
        }
        player.displayClientMessage(Component.translatable(MESSAGE + (light ? "burning" : "paused"),
                (stove.getFuelTicks() + 19) / 20), true);
        return InteractionResult.CONSUME;
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (state.getBlock() != next.getBlock() && level instanceof ServerLevel server)
            MinecraftThermalInput.onStoveOutput(server, pos, IronRoomStoveBlockEntity.HEAT_PROFILE, 0.0D);
        super.onRemove(state, level, pos, next, moving);
    }
}
