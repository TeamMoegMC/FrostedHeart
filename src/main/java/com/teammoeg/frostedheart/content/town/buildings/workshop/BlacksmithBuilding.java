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

/** One furnace or blast furnace seats one resident; all cooking types share the qualified workforce. */
public class BlacksmithBuilding extends AbstractTownResidentWorkBuilding {
    public static final MapCodec<BlacksmithBuilding> MAP_CODEC = AbstractTownBuilding.named(RecordCodecBuilder.mapCodec(t -> t.group(
        strict(BlockPos.CODEC).optionalFieldOf("pos", BlockPos.ZERO).forGetter(BlacksmithBuilding::getPos),
        strict(Codec.BOOL).optionalFieldOf("initialized", false).forGetter(BlacksmithBuilding::isInitialized),
        strict(Codec.BOOL).optionalFieldOf("isStructureValid", false).forGetter(BlacksmithBuilding::isStructureValid),
        strict(OccupiedZoneInfo.CODEC).optionalFieldOf("occupiedVolume", OccupiedZoneInfo.EMPTY).forGetter(BlacksmithBuilding::getOccupiedVolume),
        strict(UUIDUtil.CODEC.listOf()).optionalFieldOf("residentsID", List.of()).forGetter(b -> b.getResidentsID().stream().sorted().toList()),
        strict(Codec.INT).optionalFieldOf("furnaces", 0).forGetter(BlacksmithBuilding::getFurnaces),
        strict(Codec.INT).optionalFieldOf("blastFurnaces", 0).forGetter(BlacksmithBuilding::getBlastFurnaces)
    ).apply(t, BlacksmithBuilding::new)));
    public static final Codec<BlacksmithBuilding> CODEC = MAP_CODEC.codec();
    private int furnaces;
    private int blastFurnaces;
    public BlacksmithBuilding(BlockPos pos) { super(pos); }
    public BlacksmithBuilding(BlockPos pos, boolean initialized, boolean valid, OccupiedZoneInfo occupied,
                                    List<UUID> residents, int furnaces, int blastFurnaces) {
        this(pos); setInitialized(initialized); setIsStructureValid(valid); internalSetOccupiedVolume(occupied);
        residentsID = new HashSet<>(residents); setFurnaces(furnaces, blastFurnaces);
    }
    public int getFurnaces() { return furnaces; }
    public int getBlastFurnaces() { return blastFurnaces; }
    /** Scanned machine totals define seats, clamping the workforce immediately after machines are removed. */
    public void setFurnaces(int furnaceCount, int blastCount) {
        int normal = Math.max(0, furnaceCount), blast = Math.max(0, blastCount);
        if (furnaces == normal && blastFurnaces == blast) return;
        updateBatch(() -> {
            furnaces = normal; blastFurnaces = blast;
            setMaxResidents((int)Math.min(Integer.MAX_VALUE,(long)normal+blast)); fireAvailabilityChange();
        });
    }
    @Override public boolean isBuildingWorkable() { return super.isBuildingWorkable() && getMaxResidents() > 0; }
    public int availableWorkers(TeamTown town) {
        if (!isBuildingWorkable()) return 0;
        long eligible = getResidents(town).stream().filter(this::canResidentWork).count();
        return (int) Math.min(getMaxResidents(), eligible);
    }
    @Override public double getResidentScore(Resident resident) { return resident == null ? 0 : 1; }
    /** Actual cooking is tick-driven by the block entity, never repeated by daily settlement. */
    @Override public boolean work(ITownWithBuildings town, ServerLevel level) { return false; }
}
