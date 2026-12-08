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

package com.teammoeg.frostedheart.content.town.buildings.workshop;

import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.building.AbstractTownBuilding;
import com.teammoeg.frostedheart.content.town.block.blockscanner.BlockScanner;
import com.teammoeg.frostedheart.content.town.pattern.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Town crafting workshop: a real enclosed room, crafting-table seats and crafting patterns only. */
public class CraftingWorkshopBlockEntity extends AbstractWorkshopBlockEntity<CraftingWorkshopBuilding> {
    public CraftingWorkshopBlockEntity(BlockPos pos, BlockState state) {
        super(FHBlockEntityTypes.CRAFTING_WORKSHOP.get(), pos, state, 9);
    }
    @Override public StructureScanResult scanStructure(CraftingWorkshopBuilding building) {
        var room = BlockScanner.scanRoomDataFromBlock(level, worldPosition);
        if (room == null) return StructureScanResult.DATA_UNAVAILABLE;
        building.setRoadEntrances(room.doors);
        if (room.doors.isEmpty()) room = room.withValidity(false);
        building.setOccupiedVolume(room.occupiedCells);
        // Full-cube furniture is classified as bordering the room, just as research desks and warehouse racks are.
        building.setWorkbenches(room.isValid() ? room.countAllBlock(state -> state.is(Blocks.CRAFTING_TABLE)) : 0);
        return room.isValid() && building.getWorkbenches() > 0 ? StructureScanResult.VALID : StructureScanResult.INVALID;
    }
    @Override protected int getWorkThreadCount(CraftingWorkshopBuilding building) {
        return getTown() instanceof TeamTown town ? building.availableWorkers(town) : 0;
    }
    @Override protected boolean acceptsPattern(PatternData.Recorded pattern) { return PatternTypes.CRAFTING.equals(pattern.type()); }
    @Override public CraftingWorkshopBuilding getBuilding(AbstractTownBuilding building) {
        return building instanceof CraftingWorkshopBuilding workshop ? workshop : null;
    }
    @Override public CraftingWorkshopBuilding createBuilding() { return new CraftingWorkshopBuilding(getBlockPos()); }
    @Override public Component getDisplayName() { return Component.translatable("block.frostedheart.crafting_workshop"); }
}
