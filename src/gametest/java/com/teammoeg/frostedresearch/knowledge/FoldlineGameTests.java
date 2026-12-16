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
    public static void centralSourceCrossesSixFixedWindows(GameTestHelper h) {
        var g = new FoldlineGame(FoldlineGame.HEAT, 1);
        var draft = g.evaluate(g.draft);
        h.assertTrue(!g.canReroll() && g.sources.length == 1
                && g.sources[0].equals(new FoldlineGame.Source(24, 1, true)) && g.budget == 4
                && draft.routes().length == 1 && draft.heated() == 18 && !draft.solved(),
                "one bidirectional source heats both middle sections");
        int[] sections = {16, 23, 30, 18, 25, 32};
        for (int i = 0; i < sections.length; i++)
            h.assertTrue(g.pipe.cell(i / 3, i % 3) == sections[i] && g.pipe.section(sections[i]) == (1 << i),
                    "each arm sits in the free column between the mirror and the core");
        h.assertTrue(java.util.Arrays.equals(g.pads, new int[]{15,17,19,22,26,29,31,33})
                && g.draft.equals("00021000"), "retained papers keep their mirror indices");
        var shared = g.evaluate("00012201");
        h.assertTrue(shared.solved() && shared.routes()[0].cells()[0] == 24 && shared.routes()[0].end() == 24
                && shared.heated() == 54,
                "opposite passes along the same path heat four distinct sections and stop at the core");
        int full = 0;
        for (int i=0;i<6561;i++) {
            String layout = Integer.toString(i+6561,3).substring(1);
            var drawing = g.evaluate(layout);
            int hits = Integer.bitCount(drawing.heated());
            int expected = 0;
            int[] stroke = drawing.routes()[0].cells();
            for (int j = 0; j < stroke.length; j++) {
                if (j > 0) {
                    int step = Math.abs(stroke[j] - stroke[j-1]);
                    h.assertTrue(step == 1 || step == FoldlineGame.STRIDE, "continuous path through the core");
                }
                for (int bit = 0; bit < sections.length; bit++)
                    if (stroke[j] == sections[bit]) expected |= 1 << bit;
            }
            h.assertTrue(drawing.heated() == expected, "only visited cells heat up and each counts once");
            h.assertTrue(g.solved(layout) == (hits >= 4 && drawing.used() <= 4), "four windows and budget");
            if (hits == 6 && drawing.solved()) full++;
        }
        h.assertTrue(full == 6 && g.evaluate(g.solution).heated() == 63, "six full solutions");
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
