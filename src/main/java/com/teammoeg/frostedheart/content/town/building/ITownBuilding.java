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

package com.teammoeg.frostedheart.content.town.building;

import com.mojang.serialization.Codec;
import com.teammoeg.chorda.io.CodecUtil;
import com.teammoeg.frostedheart.content.town.ITownWithBuildings;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseBuilding;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBuilding;
import com.teammoeg.frostedheart.content.town.buildings.hunting.HuntingBaseBuilding;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBaseBuilding;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBuilding;
import com.teammoeg.frostedheart.content.town.buildings.logistics.TransportStationBuilding;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseBuilding;
import net.minecraft.server.level.ServerLevel;

/**
 * it used to be TownWorker.
 * handle the work logic of town building.
 */
public interface ITownBuilding {
    public static final Codec<ITownBuilding> BASE_CODEC = CodecUtil.dispatch(ITownBuilding.class)
            .typeLazy("house", HouseBuilding.class, () -> HouseBuilding.CODEC)
            .typeLazy("huntingBase", HuntingBaseBuilding.class, () -> HuntingBaseBuilding.CODEC)
            .typeLazy("mine", MineBuilding.class, () -> MineBuilding.CODEC)
            .typeLazy("mineBase", MineBaseBuilding.class, () -> MineBaseBuilding.CODEC)
            .typeLazy("warehouse", WarehouseBuilding.class, () -> WarehouseBuilding.CODEC)
            .typeLazy("transportStation", TransportStationBuilding.class, () -> TransportStationBuilding.CODEC)
            .typeLazy("laborDispatch", com.teammoeg.frostedheart.content.town.buildings.dispatch.LaborDispatchBuilding.class, () -> com.teammoeg.frostedheart.content.town.buildings.dispatch.LaborDispatchBuilding.CODEC)
            .typeLazy("researchInstitute", ResearchInstituteBuilding.class, () -> ResearchInstituteBuilding.CODEC)
            .typeLazy("craftingWorkshop", com.teammoeg.frostedheart.content.town.buildings.workshop.CraftingWorkshopBuilding.class,
                () -> com.teammoeg.frostedheart.content.town.buildings.workshop.CraftingWorkshopBuilding.CODEC)
            .typeLazy("blacksmith", com.teammoeg.frostedheart.content.town.buildings.workshop.BlacksmithBuilding.class,
                () -> com.teammoeg.frostedheart.content.town.buildings.workshop.BlacksmithBuilding.CODEC)
            // 按字符串key分发（写盘存 "house"/"mine" 等名称），解码时兼容旧存档的整数索引。
            // 新增建筑类型时可任意位置插入，不再受注册顺序约束。
            .buildByNameWithLegacyInt();

    /**
     * check if this building is workable.
     * @return true if workable
     */
    Codec<ITownBuilding> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(instance -> instance.group(
            BASE_CODEC.fieldOf("building").forGetter((ITownBuilding value) -> value),
            Codec.BOOL.fieldOf("connectedToTower").forGetter(value ->
                    value instanceof AbstractTownBuilding building && building.isConnectedToTower()),
            Codec.BOOL.fieldOf("connectivityWorkable").forGetter(value ->
                    value instanceof AbstractTownBuilding building && building.isConnectivityWorkable())
    ).apply(instance, (value, connected, working) -> {
        if (value instanceof AbstractTownBuilding building) {
            building.setConnectedToTower(connected);
            building.setConnectivityWorkable(working);
        }
        return value;
    }));

    boolean isBuildingWorkable();

    /**
     * Whether this building should participate in the town's daily settlement.
     * <p>
     * Most buildings only settle while they are workable. Buildings whose
     * daily logic represents an obligation rather than optional production may
     * override this independently from {@link #isBuildingWorkable()}.
     */
    default boolean shouldRunDailySettlement() {
        return isBuildingWorkable();
    }

    /**
     * Work logic of this building
     * @param town town of this building
     * @return true if worked successful
     */
    boolean work(ITownWithBuildings town, ServerLevel world);

    /**
     * 获取城镇工作时该建筑参与工作的优先级。
     * 这个值应该是只和类型相关的常量。
     * <br>
     * 优先级越高，则越先工作。
     * 默认优先级为0。
     * <br>
     * 一般来说，此优先级不会影响工作本身。
     * @return 工作优先级。
     */
    default int getWorkPriority(){
        return DEFAULT_PRIORITY;
    }
    int DEFAULT_PRIORITY=0;

    void onRemoved(ITownWithBuildings town);
}
