package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.gametest.*;

import java.util.Optional;

@GameTestHolder("frostedresearch_foldline")
@PrefixGameTestTemplate(false)
public final class FoldlineGameTests {
    @GameTest(template="empty")
    public static void transformedDrawingsKeepTheirSolution(GameTestHelper h) {
        for (int level=0;level<3;level++) for (int seed=0;seed<1024;seed++) {
            var g=new FoldlineGame(level, seed * 2654435761L);
            var draft = g.evaluate(g.draft);
            h.assertTrue(g.canReroll() && g.pipe == null && draft.routes()[0].end() == g.exits[0] && !draft.solved(),
                    "Only the first route starts connected");
            h.assertTrue(g.solved(g.solution),"Transformed reference solution must fit budget and all outlets");
        }
        h.succeed();
    }

    @GameTest(template="empty")
    public static void heatDrawingRequiresAllSectionsAndTheTopOutlet(GameTestHelper h) {
        var g = new FoldlineGame(FoldlineGame.HEAT, 1);
        h.assertTrue(!g.canReroll() && g.sources.length == 1
                && g.sources[0].equals(new FoldlineGame.Source(45, 0, false))
                && g.exits.length == 1 && g.exits[0] == 3 && g.budget == 10,
                "one upward ray from bottom center to top center");
        h.assertTrue(java.util.Arrays.equals(g.pads, new int[]{8,10,12,15,17,19,22,24,26,29,31,33})
                && g.draft.equals("000000000011") && !g.solved(g.draft), "U-shaped pipe starting drawing");
        int[] sections = {16, 23, 30, 18, 25, 32};
        for (int i = 0; i < sections.length; i++)
            h.assertTrue(g.pipe.cell(i / 3, i % 3) == sections[i] && g.pipe.section(sections[i]) == (1 << i),
                    "centered pipe sections");
        var partial = g.evaluate("000112000201");
        h.assertTrue(partial.routes()[0].end() == 3 && Integer.bitCount(partial.heated()) == 4 && !partial.solved(),
                "the four-section prototype route no longer qualifies");
        var miss = g.evaluate("012001102211");
        h.assertTrue(miss.heated() == 63 && miss.routes()[0].end() != 3 && !miss.solved(),
                "a fully heated pipe with the wrong exit cannot be filed");
        h.assertTrue(!g.solved("00021000") && g.solved(g.solution), "only a current valid solution can be filed");
        int wins = 0;
        final int combinations = 531441; // 3^12
        for (int i = 0; i < combinations; i++) {
            String layout = Integer.toString(i + combinations, 3).substring(1);
            var drawing = g.evaluate(layout);
            int expected = 0;
            int[] stroke = drawing.routes()[0].cells();
            for (int cell : stroke)
                for (int bit = 0; bit < sections.length; bit++)
                    if (cell == sections[bit]) expected |= 1 << bit;
            h.assertTrue(drawing.heated() == expected, "only visited sections count and each counts once");
            h.assertTrue(drawing.solved() == (expected == 63 && stroke[stroke.length - 1] == 3 && drawing.used() <= 10),
                    "all six sections, the correct outlet and the mirror budget");
            if (drawing.solved()) wins++;
        }
        h.assertTrue(wins == 16, "all sixteen ten-mirror solutions remain playable");
        h.succeed();
    }

    private static String version(CompoundTag paper) { return paper.getLong("seed")+"/"+paper.getString("mirrors"); }

    // The live debug definition must not be replaced by another test's temporary catalogue.
    @GameTest(template="trial_kiln_empty", batch="foldline_research")
    public static void stampAndResumeActualResearch(GameTestHelper h) {
        var id=new ResourceLocation("frostedresearch:foldline_debug");
        try(var actor=new TrialKilnGameTests.PlayerFixture(h)) {
            var player=actor.player;
            var service=KnowledgeService.forPlayer(player);
            service.learn(KnowledgeElement.idea(id),new AcquisitionSource("test",Optional.empty(),1),KnowledgeService.Grant.NORMAL);
            var run=service.startResearch(id).orElseThrow();
            var pos=new BlockPos(1,1,1);
            h.setBlock(pos,FRContents.Blocks.DRAWING_DESK.get());
            var desk=(DrawingDeskTileEntity)h.getBlockEntity(pos);
            for(int level=0;level<3;level++) {
                String task="foldline_"+level;
                h.assertTrue(!desk.startAirflow(player,run,task),"Airflow cannot replace a foldline task");
                var paper=desk.foldlineAction(player,run,task,Action.START_FOLDLINE,"","");
                h.assertTrue(paper.getInt("level")==level && !paper.getBoolean("done"),"Open configured difficulty");
                h.assertTrue(!desk.foldlineAction(player,run,task,Action.STAMP_FOLDLINE,version(paper),"").getBoolean("done"),"Cannot stamp the draft");
                var fresh=desk.foldlineAction(player,run,task,Action.REROLL_FOLDLINE,version(paper),"");
                var g=new FoldlineGame(level,fresh.getLong("seed"));
                var edited=desk.foldlineAction(player,run,task,Action.EDIT_FOLDLINE,version(fresh),g.solution);
                h.assertTrue(!edited.getBoolean("done") && edited.getString("mirrors").equals(g.solution),"Editing alone never credits");
                var saved=desk.saveWithFullMetadata();
                desk=(DrawingDeskTileEntity)BlockEntity.loadStatic(desk.getBlockPos(),desk.getBlockState(),saved);
                h.getLevel().setBlockEntity(desk);
                h.assertTrue(desk.foldlineAction(player,run,task,Action.START_FOLDLINE,"","").equals(edited),"Reopening resumes the saved draft");
                h.assertTrue(!desk.foldlineAction(player,run,task,Action.STAMP_FOLDLINE,version(fresh),"").getBoolean("done"),"Old draft cannot stamp another version");
                var stamped=desk.foldlineAction(player,run,task,Action.STAMP_FOLDLINE,version(edited),"");
                h.assertTrue(stamped.getBoolean("done") && service.state().research().get(run).stageState().completedTasks().contains(task),"Stamp credits the selected research task");
                h.assertTrue(desk.foldlineAction(player,run,task,Action.REROLL_FOLDLINE,version(stamped),"").equals(stamped),"Sealed task stays closed");
            }
            h.assertTrue(service.finishResearch(run).get(0).succeeded(),"All three tasks complete the real project");
            h.succeed();
        }
    }
}
