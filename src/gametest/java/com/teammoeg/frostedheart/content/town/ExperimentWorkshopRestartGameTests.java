package com.teammoeg.frostedheart.content.town;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.experiment.PrototypePumpBlockEntity;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Run after the workshop suite, in a new JVM with the same world. */
@GameTestHolder("frostedresearch_pump_restart")
@PrefixGameTestTemplate(false)
public final class ExperimentWorkshopRestartGameTests {
    @GameTest(template = "phase0a_empty")
    public static void completedOfflineOrderAndWorldReceiptSurviveRestart(GameTestHelper helper) {
        var teams = CTeamDataManager.INSTANCE;
        var owner = teams.getAllData().stream().filter(holder -> holder.getOptional(FHSpecialDataTypes.TOWN_DATA)
                .map(data -> data.createTeamTown().getName().equals("pump-live")).orElse(false)).findFirst().orElseThrow();
        var order = owner.getData(FHSpecialDataTypes.TOWN_DATA).experimentWorkshop().currentOrder();
        helper.assertTrue(order != null && order.complete && order.supply == 0 && order.receiver == 1000,
                "the saved workshop has one completed report and one filled receiver");
        var level = helper.getLevel();
        var history = KnowledgeService.forTeam(owner, level.getGameTime()).state().research().get(order.run);
        var report = history == null ? null : history.pumpReports().get("deliver_pumped_water");
        helper.assertTrue(history != null && history.completed() && report != null && report.batch().equals(order.batch)
                && !report.field() && report.deliveredMb() == 1000, "the actual team knowledge matches the restored batch");
        var chunk = level.getChunkAt(order.pumpPos());
        helper.assertTrue(ExperimentConstructionReceipts.has(chunk, order.batch, order.pumpIndex())
                && level.getBlockEntity(order.pumpPos()) instanceof PrototypePumpBlockEntity,
                "the installed pump and its chunk receipt survived together");
        helper.succeed();
    }
}
