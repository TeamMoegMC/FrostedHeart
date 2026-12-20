package com.teammoeg.frostedresearch.knowledge;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedresearch.*;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.gametest.*;
import java.nio.file.*;
import java.util.*;

/** Run in two separate Forge JVMs; only the read phase keeps the previous test world. */
@GameTestHolder("frostedresearch_m4_restart")
@PrefixGameTestTemplate(false)
public final class ResearchRestartGameTests {
    @GameTest(batch="m4_process_restart",template="empty",timeoutTicks=80)
    public static void completedAirflowPersistsAcrossRestart(GameTestHelper h) throws Exception {
        var server=h.getLevel().getServer();Path marker=server.getWorldPath(LevelResource.ROOT).resolve("m4-restart.nbt");
        var previous=KnowledgeDefinitions.current();TuyereResearchGameTests.install();
        try {
            if(System.getProperty("frostedresearch.m4RestartPhase","write").equals("write")) {
                try(var actor=new TuyereResearchGameTests.Actor(h)) {
                    UUID run=TuyereResearchGameTests.begin(actor);
                    h.setBlock(new BlockPos(1,1,1),FRContents.Blocks.DRAWING_DESK.get());
                    TuyereResearchGameTests.solve((com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity)h.getBlockEntity(new BlockPos(1,1,1)),actor,run);
                    h.assertTrue(actor.service().requirementsMet(run), "The physical drawing is ready to finalize");
                    var tag = new CompoundTag();
                    tag.putUUID("team", actor.team.getId());
                    tag.putUUID("run", run);
                    NbtIo.writeCompressed(tag,marker.toFile());
                }
            } else {
                h.assertTrue(Files.isRegularFile(marker),"read process requires the prior write process marker");
                var tag=NbtIo.readCompressed(marker.toFile());var team=CTeamDataManager.INSTANCE.get(tag.getUUID("team"));
                h.assertTrue(team!=null,"actual Chorda team was restored by the new server process");
                var service=KnowledgeService.forTeam(team,server.overworld().getGameTime());service.initialize();var run=service.state().research().get(tag.getUUID("run"));
                h.assertTrue(run != null && run.stageState().current().equals("airflow")
                        && run.stageState().visits().get("airflow").ready(), "The solved drawing survives process restart");
                h.assertTrue(service.finishResearch(run.id()).get(0).succeeded(), "The restored run can finalize");
                var access = TechnologyAccessResolver.project(team);
                h.assertTrue(access.recipe(TuyereResearchGameTests.NORMAL).allowed()
                        && access.recipe(TuyereResearchGameTests.BLOOMERY).allowed(), "Finalizing unlocks both production recipes");
            }
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous);LegacyResearchBridge.refreshDefinitions();TemporaryResearchRecipes.refresh(); }
    }
}
