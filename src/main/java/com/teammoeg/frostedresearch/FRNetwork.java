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

package com.teammoeg.frostedresearch;

import com.teammoeg.chorda.network.CBaseNetwork;
import com.teammoeg.frostedresearch.network.FHChangeActiveResearchPacket;
import com.teammoeg.frostedresearch.network.FHDrawingDeskOperationPacket;
import com.teammoeg.frostedresearch.network.FHEffectProgressSyncPacket;
import com.teammoeg.frostedresearch.network.FHEffectTriggerPacket;
import com.teammoeg.frostedresearch.network.FHInsightSyncPacket;
import com.teammoeg.frostedresearch.network.FHResearchAttributeSyncPacket;
import com.teammoeg.frostedresearch.network.FHResearchControlPacket;
import com.teammoeg.frostedresearch.network.FHResearchDataSyncPacket;
import com.teammoeg.frostedresearch.network.FHResearchDataUpdatePacket;
import com.teammoeg.frostedresearch.network.FHResearchRegistrtySyncPacket;
import com.teammoeg.frostedresearch.network.FHResearchSyncEndPacket;
import com.teammoeg.frostedresearch.network.FHResearchSyncPacket;
import com.teammoeg.frostedresearch.network.FHS2CClueProgressSyncPacket;

public class FRNetwork extends CBaseNetwork {
	public static final FRNetwork INSTANCE=new FRNetwork();
	private FRNetwork() {
		super(FRMain.MODID);
	}

    @Override
    protected String protocolVersion(String modVersion) {
        return modVersion + ":experiment-bench-1:locked-access-tip-1:experiment-site-tip-1:inspiration-links-1:staffed-run-2:knowledge-views-1:field-trial-1:team-improvements-1";
    }

	@Override
	public void registerMessages() {

        registerMessage("knowledge_snapshot", com.teammoeg.frostedresearch.knowledge.network.KnowledgeSnapshotPacket.class);
        registerMessage("knowledge_observe", com.teammoeg.frostedresearch.knowledge.observation.ObservationActionPacket.class);
        registerMessage("knowledge_observation_state", com.teammoeg.frostedresearch.knowledge.observation.ObservationStatePacket.class);
        registerMessage("knowledge_workbench_action", com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.class);
        registerMessage("knowledge_workbench_reply", com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchReplyPacket.class);
        registerMessage("knowledge_experiment_table", com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableActionPacket.class);
        registerMessage("knowledge_experiment_site", com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSitePacket.class);
        registerMessage("controlled_furnace_start", com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceStartPacket.class);
        registerMessage("knowledge_locked_access_tip", com.teammoeg.frostedresearch.knowledge.network.LockedAccessTipPacket.class);
        registerMessage("knowledge_experiment_site_tip", com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSiteTipPacket.class);
        registerMessage("field_action", com.teammoeg.frostedresearch.knowledge.network.FieldActionPacket.class);
        registerMessage("field_update", com.teammoeg.frostedresearch.knowledge.network.FieldUpdatePacket.class);
        //Research Messages
        registerMessage("research_registry", FHResearchRegistrtySyncPacket.class);
        registerMessage("research_sync", FHResearchSyncPacket.class);
        registerMessage("research_sync_end", FHResearchSyncEndPacket.class);
        registerMessage("research_data", FHResearchDataSyncPacket.class);
        registerMessage("research_data_update", FHResearchDataUpdatePacket.class);
        registerMessage("research_clue", FHS2CClueProgressSyncPacket.class);
        registerMessage("research_attribute", FHResearchAttributeSyncPacket.class);
        registerMessage("effect_trigger", FHEffectTriggerPacket.class);
        registerMessage("research_control", FHResearchControlPacket.class);
        registerMessage("research_select", FHChangeActiveResearchPacket.class);
        registerMessage("research_drawdesk", FHDrawingDeskOperationPacket.class);
        registerMessage("research_effect", FHEffectProgressSyncPacket.class);
       // registerMessage("research_energy_data", FHEnergyDataSyncPacket.class);
        registerMessage("research_insight", FHInsightSyncPacket.class);
	}

}
