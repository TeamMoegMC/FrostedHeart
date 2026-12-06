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
package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.chorda.block.CBlock;
import com.teammoeg.chorda.block.CEntityBlock;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 实验台方块：首次使用时归属当前队伍，之后只对该队伍打开。 / Experiment table, owned by the first team to use it.
 */
public class ExperimentTableBlock extends CBlock implements CEntityBlock<ExperimentTableBlockEntity> {
    /**
     * The side the drawers and the nameplate face; tables saved before it face north.
     */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public ExperimentTableBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    /**
     * The front turns to the player who sets the table down.
     */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @SuppressWarnings("deprecation")
    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @SuppressWarnings("deprecation")
    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public Supplier<BlockEntityType<ExperimentTableBlockEntity>> getBlock() {
        return FRContents.BlockEntityTypes.EXPERIMENT_TABLE;
    }

    /**
     * 右键打开本队的实验台；第一次使用时归属使用者的队伍。空手潜行右键结束自己在这张实验台的场地预览。
     * Opens a table of the player's team, claiming an unowned one; an empty-handed sneak-use ends the player's preview.
     */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide && hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer server
                && CUtils.getExistingTileEntity(level, pos) instanceof ExperimentTableBlockEntity table) {
            TeamDataHolder holder = CTeamDataManager.get(player);
            UUID team = holder == null ? null : holder.getId();
            if (team != null && IOwnerTile.getOwner(table) == null) {
                IOwnerTile.trySetOwner(table, team);
                table.setChanged();
            }
            UUID owner = IOwnerTile.getOwner(table);
            if (team == null || !team.equals(owner)) {
                TeamDataHolder owners = owner == null || CTeamDataManager.INSTANCE == null ? null : CTeamDataManager.INSTANCE.get(owner);
                String name = owners == null ? null : owners.getOwnerName();
                // A team record can lack its owner's name until the team next changes; the team's own name says the same.
                if ((name == null || name.isBlank()) && owners != null && owners.getTeam() != null)
                    name = owners.getTeam().getName();
                // A team that is gone or never had a name is just "another team".
                player.displayClientMessage(name == null || name.isBlank()
                        ? Component.translatable("message.frostedresearch.experiment.not_owned.unknown")
                        : Component.translatable("message.frostedresearch.experiment.not_owned", name), true);
            } else if (player.isShiftKeyDown()) {
                table.handBack(server);
                table.unwatch(server, true);
                FRNetwork.INSTANCE.sendPlayer(server, new ExperimentSitePacket(pos, "", "", ExperimentSite.Scan.NONE));
            } else {
                table.handBack(server);
                com.teammoeg.frostedheart.content.town.ExperimentWorkshop.register(server.serverLevel(), table, holder);
                NetworkHooks.openScreen(server, table, pos);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (level.getBlockEntity(pos) instanceof ExperimentTableBlockEntity table && state.getBlock() != newState.getBlock())
            table.broken();
        super.onRemove(state, level, pos, newState, isMoving);
    }
}
