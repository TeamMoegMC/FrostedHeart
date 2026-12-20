package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.resources.ResourceLocation;

/** Records the discovery made when hand-operated bellows deliver air through a tuyere. */
public final class TuyereTrials {
    /** Behavior signal for a player's manual stroke that reached a production bloomery. */
    public static final ResourceLocation MANUAL_BLOW = new ResourceLocation("frostedheart", "manual_bellows_blow");
    private static final ResourceLocation EFFECTIVE_AIRFLOW = new ResourceLocation("the_winter_rescue", "effective_airflow");

    private TuyereTrials() {}

    /** Records the shared discovery after a manual air delivery into a working bloomery. */
    public static void recordEffectiveAirflow(KnowledgeService service, String source) {
        var definition = KnowledgeDefinitions.current().results().get(EFFECTIVE_AIRFLOW);
        if (definition == null || !definition.enabled() || !(definition.result() instanceof ResearchResult.Finding)
                || service.isActive(KnowledgeKey.result(EFFECTIVE_AIRFLOW))) return;
        service.produce(KnowledgeElement.result(EFFECTIVE_AIRFLOW), new AcquisitionSource(source, service.actor(), service.time()));
    }
}
