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

package com.teammoeg.frostedheart;

import java.util.Optional;

import net.minecraftforge.network.NetworkDirection;

import com.teammoeg.chorda.network.CBaseNetwork;
import com.teammoeg.frostedheart.clusterserver.network.S2CRedirectPacket;
import com.teammoeg.frostedheart.clusterserver.network.S2CTokenPacket;
import com.teammoeg.frostedheart.content.climate.network.*;
import com.teammoeg.frostedheart.content.health.network.C2SOpenNutritionScreenMessage;
import com.teammoeg.frostedheart.content.scenario.network.*;
import com.teammoeg.frostedheart.content.steamenergy.EndPointDataPacket;
import com.teammoeg.frostedheart.content.steamenergy.HeatNetworkRequestC2SPacket;
import com.teammoeg.frostedheart.content.steamenergy.HeatNetworkResponseS2CPacket;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponSnapshot;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponPrototypes;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponInput;
import com.teammoeg.frostedheart.content.handheld.stratadrill.StrataDrillMaterials;
import com.teammoeg.frostedheart.content.handheld.stratadrill.StrataDrillWorkPacket;
import com.teammoeg.frostedheart.content.town.citizen.sync.C2SCitizenActionPacket;
import com.teammoeg.frostedheart.content.town.citizen.sync.S2CCitizenBatchPacket;
import com.teammoeg.frostedheart.content.town.citizen.sync.S2CCitizenDespawnPacket;
import com.teammoeg.frostedheart.content.town.citizen.sync.S2CCitizenSpawnPacket;
import com.teammoeg.frostedheart.content.town.network.TeamTownDataS2CPacket;
import com.teammoeg.frostedheart.content.town.network.TownBuildingUpdatePacket;
import com.teammoeg.frostedheart.content.town.network.TownResidentUpdatePacket;
import com.teammoeg.frostedheart.content.town.network.TownResourceUpdatePacket;
import com.teammoeg.frostedheart.content.town.network.TownOperationalStatusRequestPacket;
import com.teammoeg.frostedheart.content.town.network.TownOperationalStatusResponsePacket;
import com.teammoeg.frostedheart.content.town.network.TownSealPacket;
import com.teammoeg.frostedheart.content.town.network.TownSealReviewPacket;
import com.teammoeg.frostedheart.content.town.network.TownHistoryUpdatePacket;
import com.teammoeg.frostedheart.content.town.network.TownNameEditRequestPacket;
import com.teammoeg.frostedheart.content.town.network.TownNameUpdatePacket;
import com.teammoeg.frostedheart.content.town.network.TownResidentNameEditRequestPacket;
import com.teammoeg.frostedheart.content.town.network.TownSignalNotificationPacket;
import com.teammoeg.frostedheart.content.town.network.TownTransportShortageNotificationPacket;
import com.teammoeg.frostedheart.content.town.network.TownStaffingEditRequestPacket;
import com.teammoeg.frostedheart.content.town.network.TownStaffingPlanUpdatePacket;
import com.teammoeg.frostedheart.content.town.network.TownHousingEditRequestPacket;
import com.teammoeg.frostedheart.content.town.network.TownHousingPlanUpdatePacket;
import com.teammoeg.frostedheart.content.town.network.TownPolicyEditRequestPacket;
import com.teammoeg.frostedheart.content.town.network.TownPolicyStateUpdatePacket;
import com.teammoeg.frostedheart.content.town.network.WanderingRefugeeOpenTradeGUIMessage;
import com.teammoeg.frostedheart.content.town.network.WanderingRefugeeRecruitMessage;
import com.teammoeg.frostedheart.content.town.network.WarehouseInteractPacket;
import com.teammoeg.frostedheart.content.town.network.WarehouseUpdatePacket;
import com.teammoeg.frostedheart.content.trade.network.BargainRequestPacket;
import com.teammoeg.frostedheart.content.trade.network.BargainResponse;
import com.teammoeg.frostedheart.content.trade.network.TradeCommitPacket;
import com.teammoeg.frostedheart.content.trade.network.TradeUpdatePacket;
import com.teammoeg.frostedheart.content.ui.tips.network.DisplayCustomTipPacket;
import com.teammoeg.frostedheart.content.ui.tips.network.DisplayCustomTipRequestPacket;
import com.teammoeg.frostedheart.content.ui.tips.network.DisplayTipPacket;
import com.teammoeg.frostedheart.content.ui.waypoint.network.WaypointRemovePacket;
import com.teammoeg.frostedheart.content.ui.waypoint.network.WaypointSyncAllPacket;
import com.teammoeg.frostedheart.content.ui.waypoint.network.WaypointSyncPacket;
import com.teammoeg.frostedheart.content.utility.seld.FHServerBoundUpdateSledState;
import com.teammoeg.frostedheart.content.water.network.PlayerDrinkWaterMessage;
import com.teammoeg.frostedheart.content.water.network.PlayerWaterLevelSyncPacket;
import com.teammoeg.frostedheart.item.snowsack.network.C2SOpenSnowSackScreenMessage;
import com.teammoeg.frostedheart.item.snowsack.network.ToggleAutoPickupMessage;
import com.teammoeg.frostedheart.item.snowsack.network.ToggleDeleteOverflowMessage;

public class FHNetwork extends CBaseNetwork {
    @Override
    protected String protocolVersion(String modVersion) { return modVersion + ":town-view-1:building-data-4:town-ui-7:infrared-stream-1:citizen-road-2:soil-thermometer-4:stratadrill-work-1:stratadrill-materials-1:station-supplies-2:station-plan-2:firearms-9:tower-bonus-1" + (WeaponPrototypes.CHARGE_PROTOTYPE ? ":charge-prototype-1" : ""); }
	private FHNetwork() {
		super(FHMain.MODID);
	}
	public static final FHNetwork INSTANCE=new FHNetwork();
    @Override
    public void sendPlayer(net.minecraft.server.level.ServerPlayer player, com.teammoeg.chorda.network.CMessage message) {
        if (message instanceof com.teammoeg.frostedheart.content.town.network.TownViewPacket) {
            if (!com.teammoeg.frostedheart.content.town.TownSync.allowDelta(player)) return;
            try { super.sendPlayer(player, message); }
            catch (RuntimeException failure) {
                com.teammoeg.frostedheart.content.town.TownSync.sendFailed(player, failure);
            }
        } else super.sendPlayer(player, message);
    }

    @Override
	public void registerMessages() {
        // CHANNEL.registerMessage(id++, ChunkWatchPacket.class,
        // ChunkWatchPacket::encode, ChunkWatchPacket::new, ChunkWatchPacket::handle);
        // CHANNEL.registerMessage(id++, ChunkUnwatchPacket.class,
        // ChunkUnwatchPacket::encode, ChunkUnwatchPacket::new,
        // ChunkUnwatchPacket::handle);
        // CHANNEL.registerMessage(id++, TemperatureChangePacket.class,
        // TemperatureChangePacket::encode, TemperatureChangePacket::new,
        // TemperatureChangePacket::handle);

        //Climate Messages
        registerMessage("body_data", FHBodyDataSyncPacket.class);
        //registerMessage("temperature_data", FHDatapackSyncPacket.class);

        registerMessage("climate_data", FHClimatePacket.class);
        registerMessage("white_curtain_snapshot", FHWhiteCurtainSnapshotPacket.class);
        registerMessage("temperature_display", FHTemperatureDisplayPacket.class);
        registerMessage("open_clothes", C2SOpenClothesScreenMessage.class);


        //Trade Messages
        registerMessage("bargain_request", BargainRequestPacket.class);
        registerMessage("bargain_response", BargainResponse.class);
        registerMessage("trade_commit", TradeCommitPacket.class);
        registerMessage("trade_update", TradeUpdatePacket.class);

        //Scenario Messages
        registerMessage("scenario_dialog_state", C2SDialogState.class);
        registerMessage("objective_snapshot", com.teammoeg.frostedheart.content.scenario.objectives.ObjectivePackets.Snapshot.class);
        registerMessage("objective_action", com.teammoeg.frostedheart.content.scenario.objectives.ObjectivePackets.Action.class);
        registerMessage("scenario_client_op", C2SScenarioResponsePacket.class);
        registerMessage("scenario_server_command", S2CScenarioCommandPacket.class);
        registerMessage("scenario_scene", S2CSenarioScenePacket.class);
        registerMessage("scenario_ready", C2SClientReadyPacket.class);
        registerMessage("scenario_link", C2SLinkClickedPacket.class);
        registerMessage("scenario_act", S2CSenarioActPacket.class);
        registerMessage("scenario_settings", C2SSettingsPacket.class);
        registerMessage("scenario_set_cookie", S2CSetCookiesMessage.class);
        registerMessage("scenario_get_cookie", S2CRequestCookieMessage.class);
        registerMessage("scenario_send_cookie", C2SScenarioCookies.class);
        registerMessage("scenario_render_status",C2SRenderingStatusMessage.class);
        registerMessage("scenario_wait_render",S2CWaitTransMessage.class);
        

        // Heat Messages
        registerMessage("heat_endpoint", EndPointDataPacket.class);
        registerMessage("heat_network_request_c2s", HeatNetworkRequestC2SPacket.class);
        registerMessage("heat_network_response_s2c", HeatNetworkResponseS2CPacket.class);

        // ITown Messages
        var toClient = Optional.of(NetworkDirection.PLAY_TO_CLIENT);
        var toServer = Optional.of(NetworkDirection.PLAY_TO_SERVER);
        registerMessage("team_town_data_s2c", TeamTownDataS2CPacket.class, toClient);
        registerMessage("town_building_update", TownBuildingUpdatePacket.class);
        registerMessage("town_road_view_request", com.teammoeg.frostedheart.content.town.network.TownRoadViewRequestPacket.class);
        registerMessage("town_road_view", com.teammoeg.frostedheart.content.town.network.TownRoadViewPacket.class);
        registerMessage("town_resident_update", TownResidentUpdatePacket.class);
        registerMessage("town_resource_update", TownResourceUpdatePacket.class);
        registerMessage("town_operational_status_request", TownOperationalStatusRequestPacket.class, toServer);
        registerMessage("town_operational_status_response", TownOperationalStatusResponsePacket.class, toClient);
        registerMessage("town_history_update", TownHistoryUpdatePacket.class);
        registerMessage("town_name_edit_request", TownNameEditRequestPacket.class);
        registerMessage("town_name_update", TownNameUpdatePacket.class);
        registerMessage("town_tower_update", com.teammoeg.frostedheart.content.town.network.TownTowerUpdatePacket.class);
        registerMessage("town_ui_mode", com.teammoeg.frostedheart.content.town.ui.TownUiModeS2CPacket.class);
        registerMessage("town_building_rename", com.teammoeg.frostedheart.content.town.network.TownBuildingRenameRequestPacket.class);
        registerMessage("town_institute_post_pause", com.teammoeg.frostedheart.content.town.network.InstitutePostPauseRequestPacket.class);
        registerMessage("town_resident_name_edit_request", TownResidentNameEditRequestPacket.class);
        registerMessage("town_signal_notification", TownSignalNotificationPacket.class);
        registerMessage("town_transport_shortage_notification", TownTransportShortageNotificationPacket.class);
        registerMessage("town_staffing_edit_request", TownStaffingEditRequestPacket.class);
        registerMessage("town_staffing_plan_update", TownStaffingPlanUpdatePacket.class);
        registerMessage("town_housing_edit_request", TownHousingEditRequestPacket.class);
        registerMessage("town_housing_plan_update", TownHousingPlanUpdatePacket.class);
        registerMessage("town_policy_edit_request", TownPolicyEditRequestPacket.class);
        registerMessage("town_policy_state_update", TownPolicyStateUpdatePacket.class);
        registerMessage("wandering_refugee_open_trade_gui", WanderingRefugeeOpenTradeGUIMessage.class);
        registerMessage("wandering_refugee_recruit", WanderingRefugeeRecruitMessage.class);
        registerMessage("wandering_refugee_discuss", com.teammoeg.frostedheart.content.town.network.WanderingRefugeeDiscussMessage.class);
        registerMessage("warehouse_c2s_interact_packet", WarehouseInteractPacket.class);
        registerMessage("warehouse_update_packet", WarehouseUpdatePacket.class);

        // Citizen hybrid simulation messages
        registerMessage("citizen_spawn", S2CCitizenSpawnPacket.class);
        registerMessage("citizen_batch", S2CCitizenBatchPacket.class);
        registerMessage("citizen_despawn", S2CCitizenDespawnPacket.class);
        registerMessage("citizen_action", C2SCitizenActionPacket.class);

        // Generator Messages
        //registerMessage("generator_upgrade", GeneratorModifyPacket.class);

        // Tip Messages
        registerMessage("single_tip", DisplayTipPacket.class);
        registerMessage("custom_tip", DisplayCustomTipPacket.class);
        registerMessage("display_request", DisplayCustomTipRequestPacket.class);

        // Waypoint Messages
        registerMessage("waypoint_remove", WaypointRemovePacket.class);
        registerMessage("waypoint_sync", WaypointSyncPacket.class);
        registerMessage("waypoint_sync_all", WaypointSyncAllPacket.class);

        // Water level
        registerMessage("water_level", PlayerWaterLevelSyncPacket.class);
        registerMessage("player_drink_water", PlayerDrinkWaterMessage.class);

        registerMessage("open_nutrition", C2SOpenNutritionScreenMessage.class);

        // Infrared View
        registerMessage("infrared_view_c2s", FHRequestInfraredViewDataSyncPacket.class);
        registerMessage("infrared_view_s2c", FHResponseInfraredViewDataSyncPacket.class);
        //Sled
        registerMessage("sled", FHServerBoundUpdateSledState.class);
        
        //Server Cluster
        registerMessage("sc_redirect_ip",S2CRedirectPacket.class);
        registerMessage("sc_token",S2CTokenPacket.class);

        // Soil Thermometer
        registerMessage("soil_thermometer_request", SoilThermometerRequestPacket.class);
        registerMessage("soil_thermometer_update", SoilThermometerUpdatePacket.class);

        //Snow Sack
        registerMessage("toggle_auto_pickup", ToggleAutoPickupMessage.class);
        registerMessage("toggle_delete_overflow", ToggleDeleteOverflowMessage.class);
        registerMessage("open_snow_sack", C2SOpenSnowSackScreenMessage.class);
        registerMessage("station_plan_request", com.teammoeg.frostedheart.content.space.station.StationPlanRequestPacket.class);
        registerMessage("station_plan_snapshot", com.teammoeg.frostedheart.content.space.station.StationPlanSnapshotPacket.class);
        registerMessage("station_supply_request", com.teammoeg.frostedheart.content.space.communications.StationSupplyRequestPacket.class);
        registerMessage("station_supply_snapshot", com.teammoeg.frostedheart.content.space.communications.StationSupplySnapshotPacket.class);
        registerMessage("station_credit_request", com.teammoeg.frostedheart.content.space.communications.StationCreditRequestPacket.class);
        registerMessage("station_credit_sync", com.teammoeg.frostedheart.content.space.communications.StationCreditSyncPacket.class);
        registerMessage("plc_apply", com.teammoeg.frostedheart.content.plc.PlcApply.class);
        registerMessage("town_snapshot_request", com.teammoeg.frostedheart.content.town.network.TownSnapshotRequestPacket.class);
        registerMessage("infrared_continue_c2s", FHContinueInfraredViewPacket.class);
        registerMessage("stratadrill_work", StrataDrillWorkPacket.class);
        registerMessage("stratadrill_cutters", StrataDrillMaterials.Sync.class);
        registerMessage("player_energy", com.teammoeg.frostedheart.content.health.energy.PlayerEnergySyncPacket.class);
        registerMessage("firearm_greybox_input", WeaponInput.class);
        registerMessage("pattern_fill", com.teammoeg.frostedheart.content.town.pattern.PatternFillPacket.class);
        registerMessage("workshop_apply", com.teammoeg.frostedheart.content.town.buildings.workshop.WorkshopMenu.Apply.class);
        registerMessage("firearm_greybox_display", WeaponSnapshot.class);
        registerMessage("town_demand", com.teammoeg.frostedheart.content.town.network.TownDemandPacket.class);
        registerMessage("town_item_limit", com.teammoeg.frostedheart.content.town.network.TownItemLimitPacket.class);
        registerMessage("town_seal", TownSealPacket.class, toServer);
        registerMessage("town_seal_review", TownSealReviewPacket.class, toClient);
        registerMessage("town_seal_update", TownSealPacket.Update.class, toClient);
        registerMessage("town_seal_open", TownSealPacket.Open.class, toServer);
        registerMessage("town_seal_editor", TownSealPacket.Editor.class, toClient);
    }
}
