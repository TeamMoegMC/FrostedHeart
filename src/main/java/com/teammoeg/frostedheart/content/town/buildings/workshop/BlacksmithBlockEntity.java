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

/** Town blacksmith: furnace seats, shared workers and independent smelting/blasting machine capacities. */
public class BlacksmithBlockEntity extends AbstractWorkshopBlockEntity<BlacksmithBuilding> {
    public BlacksmithBlockEntity(BlockPos pos, BlockState state) {
        super(FHBlockEntityTypes.BLACKSMITH.get(), pos, state, 9);
        workshop().requireCoal();
    }
    @Override public StructureScanResult scanStructure(BlacksmithBuilding building) {
        var room = BlockScanner.scanRoomDataFromBlock(level, worldPosition);
        if (room == null) return StructureScanResult.DATA_UNAVAILABLE;
        building.setRoadEntrances(room.doors);
        if (room.doors.isEmpty()) room = room.withValidity(false);
        building.setOccupiedVolume(room.occupiedCells);
        // Full-cube furniture is classified as bordering the room, just as research desks and warehouse racks are.
        building.setFurnaces(room.isValid() ? room.countAllBlock(state -> state.is(Blocks.FURNACE)) : 0,
            room.isValid() ? room.countAllBlock(state -> state.is(Blocks.BLAST_FURNACE)) : 0);
        return room.isValid() && building.getMaxResidents() > 0 ? StructureScanResult.VALID : StructureScanResult.INVALID;
    }
    @Override protected int getWorkThreadCount(BlacksmithBuilding building) {
        return getTown() instanceof TeamTown town ? building.availableWorkers(town) : 0;
    }
    private static final net.minecraft.resources.ResourceLocation SMELTING = new net.minecraft.resources.ResourceLocation("minecraft", "smelting");
    private static final net.minecraft.resources.ResourceLocation BLASTING = new net.minecraft.resources.ResourceLocation("minecraft", "blasting");
    @Override protected boolean acceptsPattern(PatternData.Recorded pattern) {
        return SMELTING.equals(pattern.type()) || BLASTING.equals(pattern.type());
    }
    @Override protected int getRecipeTypeThreadLimit(BlacksmithBuilding building, PatternData.Recorded pattern) {
        return SMELTING.equals(pattern.type()) ? building.getFurnaces() : BLASTING.equals(pattern.type()) ? building.getBlastFurnaces() : 0;
    }
    @Override public BlacksmithBuilding getBuilding(AbstractTownBuilding building) {
        return building instanceof BlacksmithBuilding workshop ? workshop : null;
    }
    @Override public BlacksmithBuilding createBuilding() { return new BlacksmithBuilding(getBlockPos()); }
    @Override public Component getDisplayName() { return Component.translatable("block.frostedheart.blacksmith"); }
}
