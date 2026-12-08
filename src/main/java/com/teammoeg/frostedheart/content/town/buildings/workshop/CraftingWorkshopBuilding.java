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

import java.util.*;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedheart.content.town.*;
import com.teammoeg.frostedheart.content.town.block.OccupiedZoneInfo;
import com.teammoeg.frostedheart.content.town.building.*;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import static com.teammoeg.frostedheart.content.town.building.BuildingRecordsCodec.strict;

/** One crafting table seats one resident; each qualified occupied seat supplies one logical workshop thread. */
public class CraftingWorkshopBuilding extends AbstractTownResidentWorkBuilding {
    public static final MapCodec<CraftingWorkshopBuilding> MAP_CODEC = AbstractTownBuilding.named(RecordCodecBuilder.mapCodec(t -> t.group(
        strict(BlockPos.CODEC).optionalFieldOf("pos", BlockPos.ZERO).forGetter(CraftingWorkshopBuilding::getPos),
        strict(Codec.BOOL).optionalFieldOf("initialized", false).forGetter(CraftingWorkshopBuilding::isInitialized),
        strict(Codec.BOOL).optionalFieldOf("isStructureValid", false).forGetter(CraftingWorkshopBuilding::isStructureValid),
        strict(OccupiedZoneInfo.CODEC).optionalFieldOf("occupiedVolume", OccupiedZoneInfo.EMPTY).forGetter(CraftingWorkshopBuilding::getOccupiedVolume),
        strict(UUIDUtil.CODEC.listOf()).optionalFieldOf("residentsID", List.of()).forGetter(b -> b.getResidentsID().stream().sorted().toList()),
        strict(Codec.INT).optionalFieldOf("workbenches", 0).forGetter(CraftingWorkshopBuilding::getWorkbenches)
    ).apply(t, CraftingWorkshopBuilding::new)));
    public static final Codec<CraftingWorkshopBuilding> CODEC = MAP_CODEC.codec();
    private int workbenches;
    public CraftingWorkshopBuilding(BlockPos pos) { super(pos); }
    public CraftingWorkshopBuilding(BlockPos pos, boolean initialized, boolean valid, OccupiedZoneInfo occupied,
                                    List<UUID> residents, int workbenches) {
        this(pos); setInitialized(initialized); setIsStructureValid(valid); internalSetOccupiedVolume(occupied);
        residentsID = new HashSet<>(residents); setWorkbenches(workbenches);
    }
    public int getWorkbenches() { return workbenches; }
    /** Room scans are the source of position capacity, including immediately clamping a shrinking workplace. */
    public void setWorkbenches(int value) {
        int count = Math.max(0, value);
        if (workbenches == count) return;
        updateBatch(() -> { workbenches = count; setMaxResidents(count); fireAvailabilityChange(); });
    }
    @Override public boolean isBuildingWorkable() { return super.isBuildingWorkable() && workbenches > 0; }
    public int availableWorkers(TeamTown town) {
        if (!isBuildingWorkable()) return 0;
        long eligible = getResidents(town).stream().filter(this::canResidentWork).count();
        return (int) Math.min(workbenches, eligible);
    }
    @Override public double getResidentScore(Resident resident) { return resident == null ? 0 : 1; }
    /** Actual crafting is tick-driven by the block entity, never repeated by daily settlement. */
    @Override public boolean work(ITownWithBuildings town, ServerLevel level) { return false; }
}
