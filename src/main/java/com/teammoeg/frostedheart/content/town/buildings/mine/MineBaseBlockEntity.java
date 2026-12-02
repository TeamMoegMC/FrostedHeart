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

package com.teammoeg.frostedheart.content.town.buildings.mine;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.content.town.TownMathFunctions;
import com.teammoeg.frostedheart.content.town.block.AbstractTownBuildingBlockEntity;
import com.teammoeg.frostedheart.content.town.block.blockscanner.BlockScanner;
import com.teammoeg.frostedheart.content.town.block.blockscanner.BlockScanner.RoomData;
import com.teammoeg.frostedheart.content.town.building.AbstractTownBuilding;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.ui.view.BoardView;
import com.teammoeg.frostedheart.content.town.buildings.mine.view.MineBaseViewPresenter;

public class MineBaseBlockEntity extends AbstractTownBuildingBlockEntity<MineBaseBuilding> implements MenuProvider {

    public MineBaseBlockEntity(BlockPos pos, BlockState state){
        super(FHBlockEntityTypes.MINE_BASE.get(),pos,state);
    }

    public StructureScanResult scanStructure(MineBaseBuilding building) {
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
        FHConfig.Server.Town.BuildingScoring scoring = FHConfig.SERVER.TOWN.BUILDING_SCORING;
        double effectiveFloorBlocks = TownMathFunctions.calculateSpaceRating(
                room.volume, room.area, scoring.spaceAreaCoefficient.get(),
                scoring.spaceHeightLogCoefficient.get(), scoring.spaceHeightLogOffset.get(),
                scoring.spaceResponseScale.get(), scoring.spaceResponseExponent.get()) * room.area;
        int capacity = Math.max(FHConfig.SERVER.TOWN.MINING.minimumWorkerSlots.get(),
                (int) (effectiveFloorBlocks / FHConfig.SERVER.TOWN.MINING.floorBlocksPerWorkerSlot.get()));
        building.setOccupiedVolume(room.occupiedCells);
        building.setArea(room.area);
        building.setVolume(room.volume);
        building.setMaxResidents(capacity);
        return StructureScanResult.VALID;
    }

/*
    @Override
    public CompoundTag getWorkData() {
        CompoundTag nbt = getBasicWorkData();
        if(this.isValid()) {
            ListTag list = new ListTag();
            for (BlockPos pos : this.linkedMines) {
                list.add(LongTag.valueOf(pos.asLong()));
            }
            nbt.put("linkedMines", list);
            nbt.putDouble("rating", this.rating);
        }
        return nbt;
    }

    @Override
    public void setWorkData(CompoundTag data) {
        setBasicWorkData(data);
    }*/


    @Override
    public @Nullable MineBaseBuilding getBuilding(AbstractTownBuilding abstractTownBuilding) {
        if(abstractTownBuilding instanceof MineBaseBuilding){
            return (MineBaseBuilding) abstractTownBuilding;
        }
        return null;
    }

    @Override
    public @NotNull MineBaseBuilding createBuilding() {
        return new MineBaseBuilding(this.getBlockPos());
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(
            int id, @NotNull Inventory inventory, @NotNull Player player) {
        return new MineBaseMenu(id, inventory, this);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.frostedheart.mine_base");
    }

    /**
     * 与看板相同的状态章：复用 {@link MineBaseViewPresenter}，输入与看板界面的相同（服务端不需要的文字留空）。
     * <p>
     * The board's own stamp: reuses {@link MineBaseViewPresenter} with the inputs its screen passes (text the server does not need is
     * left empty).
     */
    @Override
    protected BoardView.Status boardStatus(MineBaseBuilding building, TeamTown town) {
        return MineBaseViewPresenter.present(new MineBaseViewPresenter.Inputs(building, worldPosition, residentsHere(town, false), town,
                "", 0)).header().status();
    }
}
