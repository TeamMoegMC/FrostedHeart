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

package com.teammoeg.frostedheart.content.town.buildings.warehouse;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.content.decoration.WarehouseStorageRackBlock;
import com.teammoeg.frostedheart.content.town.ITownWithBuildings;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.TeamTownData;
import com.teammoeg.frostedheart.content.town.block.AbstractTownBuildingBlockEntity;
import com.teammoeg.frostedheart.content.town.block.blockscanner.BlockScanner;
import com.teammoeg.frostedheart.content.town.block.blockscanner.BlockScanner.RoomData;
import com.teammoeg.frostedheart.content.town.building.AbstractTownBuilding;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import com.teammoeg.frostedheart.content.town.ui.view.BoardView;
import java.util.List;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.view.WarehouseViewPresenter;
import com.teammoeg.frostedheart.content.town.observation.TownOperationalStatus;
import com.teammoeg.frostedheart.content.town.observation.TownOperationalStatusProvider;

public class WarehouseBlockEntity extends AbstractTownBuildingBlockEntity<WarehouseBuilding> implements MenuProvider {
    private static final double REFERENCE_ROOM_HEIGHT = 2.0;
    /** Capacity per floor cell at the reference height, half of the previous formula's value. */
    private static final double BASE_CAPACITY_PER_FLOOR_CELL = 990.0 * Math.pow(0.02 * REFERENCE_ROOM_HEIGHT, 0.9);
    private static final int CAPACITY_PER_STORAGE_RACK = 512;

    public WarehouseBlockEntity(BlockPos pos, BlockState state) {
        super(FHBlockEntityTypes.WAREHOUSE.get(),pos,state);
    }



    public StructureScanResult scanStructure(WarehouseBuilding building) {
        RoomData room = BlockScanner.scanRoomDataFromBlock(level, worldPosition);
        if (room == null) {
            return StructureScanResult.DATA_UNAVAILABLE;
        }
        building.setRoadEntrances(room.doors);
        if (room.doors.isEmpty()) {
            room = room.withValidity(false);
        }
        if (!room.isValid()) {
            building.setOccupiedVolume(room.occupiedCells);
            return StructureScanResult.INVALID;
        }
        // Racks have full collision, so the scanner treats them as walls and they never enter the
        // occupied cells; count those inside or bordering the room instead.
        int storageRacks = room.countAllBlock(state -> state.getBlock() instanceof WarehouseStorageRackBlock);
        double capacity = 0.0;
        if (room.area > 0) {
            double averageHeight = (double) room.volume / room.area;
            double heightMultiplier = Math.sqrt(averageHeight / REFERENCE_ROOM_HEIGHT);
            capacity = room.area * BASE_CAPACITY_PER_FLOOR_CELL * heightMultiplier
                    + storageRacks * CAPACITY_PER_STORAGE_RACK;
        }
        building.setOccupiedVolume(room.occupiedCells);
        building.setArea(room.area);
        building.setVolume(room.volume);
        building.setDecorationAmount(storageRacks);
        building.setCapacity(capacity);
        return StructureScanResult.VALID;
    }


    @Override
    public @Nullable WarehouseBuilding getBuilding(AbstractTownBuilding abstractTownBuilding) {
        if(abstractTownBuilding instanceof WarehouseBuilding){
            return (WarehouseBuilding) abstractTownBuilding;
        }
        return null;
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, @NotNull Inventory playerInventory, @NotNull Player player) {
        return new WarehouseMenu(id, playerInventory, this);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.frostedheart.warehouse");
    }

    @Override
    public @NotNull WarehouseBuilding createBuilding() {
        return new WarehouseBuilding(this.getBlockPos());
    }

    /**
     * 与看板相同的状态章：复用 {@link WarehouseViewPresenter}，输入与看板界面的相同（服务端不需要的文字留空）。
     * <p>
     * The board's own stamp: reuses {@link WarehouseViewPresenter} with the inputs its screen passes (text the server does not need is
     * left empty).
     */
    @Override
    protected BoardView.Status boardStatus(WarehouseBuilding building, TeamTown town) {
        TownOperationalStatus.Metric food = TownOperationalStatusProvider.foodReserveDays(town);
        return WarehouseViewPresenter.present(new WarehouseViewPresenter.Inputs(building, worldPosition, town, "", 0, List.of(),
                food.available() ? food.value() : null, town.getAllResidents().size())).header().status();
    }
}
