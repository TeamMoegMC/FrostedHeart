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

package com.teammoeg.frostedheart.content.research.observation;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.block.AbstractTownBuildingBlockEntity;
import com.teammoeg.frostedheart.content.town.building.AbstractTownBuilding;
import com.teammoeg.frostedheart.content.town.building.AbstractTownResidentWorkBuilding;
import com.teammoeg.frostedheart.content.town.building.ITownTemperatureBuilding;
import com.teammoeg.frostedheart.content.town.building.TownBuildingTypes;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseBuilding;
import com.teammoeg.frostedheart.content.town.provider.TeamTownProvider;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedheart.content.town.resident.ResidentNutrition;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationContributors;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 观察城镇建筑核心方块的扩展字段：建筑类型、归属、能否运转、有效室温与人数；住宅另记营养状况。只认核心方块，房间里的其他方块不算。
 * 核心方块本身已记录 {@code block_state.status}（停工/受限/运转）与 {@code block_state.lit}（有蒸汽供暖）。
 * <p>
 * Extension fields for observing a town building's core block: building type, ownership, whether it can run, effective
 * temperature and head count; houses also record their residents' nutrition. Only the core block counts. The core already
 * records {@code block_state.status} (stopped/limited/running) and {@code block_state.lit} (steam heated).
 *
 * <ul>
 *   <li>{@code context.town_building}: type id such as {@code house} or {@code researchInstitute}.</li>
 *   <li>{@code context.town_owner}: {@code own}, {@code other} or {@code none}; {@code context.town_workable}: true/false.</li>
 *   <li>{@code field.town_temperature}: effective indoor temperature for houses, institutes and hunting bases.</li>
 *   <li>{@code field.town_residents}, {@code field.town_capacity}: residents or workers and the building's slots.</li>
 *   <li>Houses: {@code field.town_malnourished} (residents with a severe nutrient reserve) and
 *   {@code field.town_lowest_nutrition} (lowest reserve among them; unknown without residents).</li>
 * </ul>
 */
public final class TownBuildingObservationFields {
    public static final ResourceLocation ID = FHMain.rl("town_building");

    private TownBuildingObservationFields() {
    }

    public static void register() {
        ObservationContributors.registerBlock(ID, TownBuildingObservationFields::contribute);
    }

    static void contribute(ServerPlayer observer, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity,
                           ObservationContributors.FieldSink fields) {
        if (!(blockEntity instanceof AbstractTownBuildingBlockEntity<?> core)) return;
        UUID owner = core.townProvider instanceof TeamTownProvider provider ? provider.ownerUUID : null;
        fields.text("town_owner", MultiblockObservationFields.relation(observer, owner));
        AbstractTownBuilding building = core.getBuilding().orElse(null);
        if (building == null) return;
        String type = typeId(building);
        if (type != null) fields.text("town_building", type);
        fields.text("town_workable", Boolean.toString(building.isBuildingWorkable()));
        if (building instanceof ITownTemperatureBuilding heated) fields.number("town_temperature", heated.getEffectiveTemperature());
        if (building instanceof HouseBuilding house) {
            fields.number("town_residents", house.getResidentsID().size());
            fields.number("town_capacity", house.getMaxResidents());
            if (core.getTown() instanceof TeamTown town) houseNutrition(house, town, fields);
        } else if (building instanceof AbstractTownResidentWorkBuilding work) {
            fields.number("town_residents", work.getResidentsID().size());
            fields.number("town_capacity", work.getMaxResidents());
        }
    }

    private static void houseNutrition(HouseBuilding house, TeamTown town, ObservationContributors.FieldSink fields) {
        double severe = FHConfig.SERVER.TOWN.HOUSING.residentNutritionSevereReserve.get();
        int malnourished = 0;
        double lowest = Double.NaN;
        for (UUID id : house.getResidentsID()) {
            Resident resident = town.getResident(id).orElse(null);
            if (resident == null) continue;
            ResidentNutrition nutrition = resident.getNutrition();
            if (nutrition.severeChannelCount(severe) > 0) malnourished++;
            lowest = Double.isNaN(lowest) ? nutrition.minimum() : Math.min(lowest, nutrition.minimum());
        }
        fields.number("town_malnourished", malnourished);
        fields.number("town_lowest_nutrition", lowest);
    }

    @Nullable
    private static String typeId(AbstractTownBuilding building) {
        try {
            return TownBuildingTypes.of(building).id();
        } catch (IllegalArgumentException unregistered) {
            return null;
        }
    }
}
