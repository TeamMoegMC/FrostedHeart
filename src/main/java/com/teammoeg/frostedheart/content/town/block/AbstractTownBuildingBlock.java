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

package com.teammoeg.frostedheart.content.town.block;

import javax.annotation.Nullable;

import org.jetbrains.annotations.NotNull;

import com.teammoeg.chorda.block.CBlock;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.text.Components;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.building.AbstractTownBuilding;
import com.teammoeg.frostedheart.content.town.provider.TeamTownProvider;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;

import blusunrize.immersiveengineering.common.util.Utils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.server.level.ServerLevel;

public abstract class AbstractTownBuildingBlock extends CBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /**
     * 建筑看板页首的状态章，由服务端定期刷新；方块模型据此切换信号灯与陈设。
     * <p>
     * The stamp of the building board's header, refreshed by the server; the model switches its beacon and props on it.
     */
    public static final EnumProperty<TownCoreStatus> STATUS = EnumProperty.create("status", TownCoreStatus.class);
    public static final Properties TOWN_BUILDING_CORE_BLOCK_BASE_PROPERTY = Block.Properties
            .of()
            .sound(SoundType.WOOD)
            .requiresCorrectToolForDrops()
            .strength(2, 6)
            .noOcclusion();

    public AbstractTownBuildingBlock(Properties blockProps) {
        super(blockProps);
        this.registerDefaultState(this.stateDefinition.any().setValue(LIT, Boolean.FALSE).setValue(BlockStateProperties.FACING, Direction.SOUTH)
                .setValue(STATUS, TownCoreStatus.STOPPED));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.@NotNull Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LIT, BlockStateProperties.FACING, STATUS);
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity entity, ItemStack stack) {
        super.setPlacedBy(world, pos, state, entity, stack);
        if (Utils.getExistingTileEntity(world, pos) instanceof TownBlockEntity<?> townBlockEntity) {
            // register the house to the town
            if (entity instanceof ServerPlayer placer) {
                TeamDataHolder teamDataHolder = CTeamDataManager.get(placer);
                //if (ITown.DEBUG_MODE) {
                    if(townBlockEntity instanceof AbstractTownBuildingBlockEntity<?> abstractTownBuildingBlockEntity){

                        if(teamDataHolder != null){
                            abstractTownBuildingBlockEntity.townProvider = new TeamTownProvider(teamDataHolder.getId());
                            abstractTownBuildingBlockEntity.setChanged();
                        }
                    }
                //}
                if (world instanceof ServerLevel serverLevel) {
                    TeamTown.from(placer).onCorePlaced(serverLevel, pos, townBlockEntity);
                }
                if(teamDataHolder != null){
                    IOwnerTile.trySetOwner((BlockEntity) townBlockEntity, teamDataHolder.getId());
                }
            }
        }
    }

    /**
     * 核心方块是放在房间地面上的家具，正面转向放置它的玩家。朝向属性仍允许上下两值，以便读取旧存档。
     * <p>
     * A building core is a piece of furniture on the room's floor; its front turns to the player who sets it down. The
     * facing property still allows up and down so that cores saved before this read back.
     */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(BlockStateProperties.FACING, context.getHorizontalDirection().getOpposite());
    }

    @SuppressWarnings("deprecation")
    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(BlockStateProperties.FACING, rotation.rotate(state.getValue(BlockStateProperties.FACING)));
    }

    @SuppressWarnings("deprecation")
    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(BlockStateProperties.FACING)));
    }

    public static void displayBasicInfo(Player player, AbstractTownBuilding building) {
        if(building != null){
            player.displayClientMessage(Components.str(building.isBuildingWorkable() ? "Workable" : "Unworkable"), false);
            player.displayClientMessage(Components.str(building.isInitialized() ? "Initialized" : "Not Initialized"), false);
            player.displayClientMessage(Components.str(building.isStructureValid() ? "Structure Valid" : "Structure Invalid"), false);
            player.displayClientMessage(Components.str(building.isOccupiedAreaOverlapped() ? "Occupied Area Overlapped" : "Occupied Area didn't Overlap"), false);
        }
    }
}

