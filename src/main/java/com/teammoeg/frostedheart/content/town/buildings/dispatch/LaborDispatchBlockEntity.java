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

package com.teammoeg.frostedheart.content.town.buildings.dispatch;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.content.town.block.AbstractTownBuildingBlockEntity;
import com.teammoeg.frostedheart.content.town.block.blockscanner.BlockScanner;
import com.teammoeg.frostedheart.content.town.block.blockscanner.BlockScanner.RoomData;
import com.teammoeg.frostedheart.content.town.building.AbstractTownBuilding;

import com.teammoeg.frostedheart.content.climate.block.wardrobe.WardrobeBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.ui.view.BoardView;

/** Scans and exposes the logical building owned by a labor-dispatch core. */
public class LaborDispatchBlockEntity
        extends AbstractTownBuildingBlockEntity<LaborDispatchBuilding>
        implements MenuProvider {
    public LaborDispatchBlockEntity(BlockPos pos, BlockState state) {
        super(FHBlockEntityTypes.LABOR_DISPATCH.get(), pos, state);
    }

    @Override
    public StructureScanResult scanStructure(LaborDispatchBuilding building) {
        RoomData room = BlockScanner.scanRoomDataFromBlock(level, worldPosition);
        if (room == null) {
            return StructureScanResult.DATA_UNAVAILABLE;
        }
        building.setRoadEntrances(room.doors);
        if (room.doors.isEmpty()) {
            room = room.withValidity(false);
        }
        building.setOccupiedVolume(room.occupiedCells);
        building.setArea(room.area);
        building.setVolume(room.volume);
        int wardrobes = 0;
        if (room.isValid()) {
            for (var entry : room.insideBlockIndex.entrySet()) {
                BlockState lower = entry.getValue();
                if (!(lower.getBlock() instanceof WardrobeBlock)
                        || lower.getValue(WardrobeBlock.HALF) != DoubleBlockHalf.LOWER) continue;
                BlockState upper = room.insideBlockIndex.get(entry.getKey().above());
                if (upper != null && upper.is(lower.getBlock())
                        && upper.getValue(WardrobeBlock.HALF) == DoubleBlockHalf.UPPER) wardrobes++;
            }
        }
        building.setWardrobes(wardrobes);
        return room.isValid() && wardrobes > 0 ? StructureScanResult.VALID : StructureScanResult.INVALID;
    }

    @Override
    public @Nullable LaborDispatchBuilding getBuilding(AbstractTownBuilding building) {
        return building instanceof LaborDispatchBuilding transportStation
                ? transportStation
                : null;
    }

    @Override
    public @NotNull LaborDispatchBuilding createBuilding() {
        return new LaborDispatchBuilding(getBlockPos());
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(
            int id,
            @NotNull Inventory inventory,
            @NotNull Player player
    ) {
        return new LaborDispatchMenu(id, inventory, this);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.frostedheart.labor_dispatch");
    }

    /**
     * 劳务派遣所没有看板，按它的界面所示判断：房间不合格或没有能上工的人为停止，有空岗或有人不能上工为受限，否则为运转。
     * <p>
     * The dispatch agency has no board, so this follows what its screen shows: stopped while its room does not count or
     * nobody on its roster can work, limited while slots are empty or someone on the roster cannot work, running
     * otherwise.
     */
    @Override
    protected BoardView.Status boardStatus(LaborDispatchBuilding building, TeamTown town) {
        int able = building.availableWorkers(town);
        if (!building.isBuildingWorkable() || able == 0) return BoardView.Status.STOPPED;
        int roster = building.getResidentsID().size();
        return roster < building.getMaxResidents() || able < roster ? BoardView.Status.LIMITED : BoardView.Status.RUNNING;
    }
}
