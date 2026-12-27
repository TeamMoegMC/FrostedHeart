package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskContainer;
import com.teammoeg.frostedresearch.gui.drawdesk.game.ResearchGame;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.experiment.DeskAssignments;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.game.NestingGame;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

import static com.teammoeg.frostedresearch.knowledge.StageResearchGameTests.*;
import static com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action.*;

/** Exercise the actual menu offers and board handover independently of institute scheduling. */
@GameTestHolder("frostedresearch_desk")
@PrefixGameTestTemplate(false)
public final class DeskCommissionGameTests {
    private record Session(ServerPlayer player, KnowledgeService service, UUID run) {
        DrawDeskContainer menu(GameTestHelper h, int x) {
            var pos = new BlockPos(x, 1, 1);
            h.setBlock(pos, FRContents.Blocks.DRAWING_DESK.get());
            var desk = (DrawingDeskTileEntity) h.getBlockEntity(pos);
            IOwnerTile.setOwner(desk, service.teamId());
            return new DrawDeskContainer(x, player.getInventory(), desk);
        }

        CompoundTag send(DrawDeskContainer menu, String task, Action action) {
            var reply = new CompoundTag();
            menu.townWork(player, service, run, task, action, Integer.toString(menu.getBlock().calculationRound()), reply);
            return reply.getCompound("town");
        }
    }

    @GameTest(template = "trial_kiln_empty", batch = "desk_menu")
    public static void commissionAndTakeoverUseTheCurrentPaperAndPaidRound(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
            install(ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                    {"results":["stage_test:result"],"stages":[{"id":"desk","tasks":[
                    {"requirement":{"id":"puzzle","type":"minigame","game":"frostedresearch:nesting_pack"}},
                    {"requirement":{"id":"mirror","type":"minigame","game":"frostedresearch:foldline","level":1}},
                    {"requirement":{"id":"cards","type":"calculation","level":5,"count":2}}
                    ]}]}
                    """)).result().orElseThrow());
            var player = actor.player;
            var service = KnowledgeService.forPlayer(player);
            service.learn(KnowledgeElement.idea(id("idea")), SOURCE, KnowledgeService.Grant.NORMAL);
            var run = service.startResearch(id("project")).orElseThrow();
            var session = new Session(player, service, run);
            var menu = session.menu(h, 1);
            var other = session.menu(h, 5);
            var desk = menu.getBlock();
            var energy = FHCapabilities.PLAYER_ENERGY.getCapability(player).orElseThrow(AssertionError::new);
            var zero = new CompoundTag();
            zero.putInt("energy", 0);
            energy.deserializeNBT(zero);
            h.assertTrue(!session.send(menu, "mirror", AUTO_TOWN_START).getBoolean("available"),
                    "cannot delegate an unopened paper");
            desk.foldlineAction(player, run, "mirror", START_FOLDLINE, "", "");
            var view = session.send(menu, "mirror", AUTO_TOWN_START);
            h.assertTrue(view.getBoolean("active") && view.getBoolean("local") && view.getInt("ticks") == 3600
                    && view.getInt("assigned") == 0 && view.getDouble("progress") == 0, "queue a real offer at zero energy");
            desk.nestingAction(player, run, "puzzle", START_NESTING, "", "");
            h.assertTrue(session.send(menu, "puzzle", AUTO_TOWN_START).getBoolean("busy"), "one post per desk");
            var another = other.getBlock().foldlineAction(player, run, "mirror", START_FOLDLINE, "", "");
            var duplicate = session.send(other, "mirror", AUTO_TOWN_START);
            h.assertTrue(duplicate.getBoolean("active") && !duplicate.getBoolean("local"), "other desk sees the original order");
            var game = new FoldlineGame(1, another.getLong("seed"));
            other.getBlock().foldlineAction(player, run, "mirror", EDIT_FOLDLINE, game.seed + "/" + game.draft, game.solution);
            other.getBlock().foldlineAction(player, run, "mirror", STAMP_FOLDLINE, game.seed + "/" + game.solution, "");
            var paper = desk.foldlineAction(player, run, "mirror", START_FOLDLINE, "", "");
            h.assertTrue(DeskAssignments.find(CTeamDataManager.get(player), run, "mirror").isEmpty()
                    && paper.getBoolean("done") && new FoldlineGame(1, paper.getLong("seed")).solved(paper.getString("mirrors")),
                    "a manual win releases the post and the original desk reopens solved");
            checkRound(h, session, menu, other);
            h.assertTrue(energy.points() == 0, "town operations never charge energy");
            h.assertTrue(session.send(menu, "puzzle", AUTO_TOWN_START).getBoolean("active"), "desk becomes available");
            h.setBlock(new BlockPos(1, 1, 1), net.minecraft.world.level.block.Blocks.AIR);
            h.assertTrue(DeskAssignments.find(CTeamDataManager.get(player), run, "puzzle").isEmpty(), "removing desk releases its post");
            h.assertTrue(service.recordMinigameWin(run, "puzzle", NestingGame.PACK).succeeded(), "another desk finishes later");
            var solved = other.getBlock().nestingAction(player, run, "puzzle", START_NESTING, "", "");
            h.assertTrue(new NestingGame(false, solved.getLong("seed")).solved(solved.getString("pieces")),
                    "a completed puzzle reopens with a valid layout");
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    private static void checkRound(GameTestHelper h, Session s, DrawDeskContainer menu, DrawDeskContainer other) {
        var desk = menu.getBlock();
        desk.setCalculation(s.run, "cards", 5);
        h.assertTrue(!s.send(menu, "cards", AUTO_TOWN_START).getBoolean("active"), "no unpaid round");
        var inventory = desk.getInventory();
        inventory.setStackInSlot(DrawingDeskTileEntity.PAPER_SLOT, new ItemStack(Items.PAPER, 2));
        inventory.setStackInSlot(DrawingDeskTileEntity.INK_SLOT, new ItemStack(FRContents.Items.quill_and_ink.get()));
        h.assertTrue(desk.initGame(s.player), "start a five-numeral board");
        var saved = desk.getGame().serialize();
        var reply = new CompoundTag();
        menu.townWork(s.player, s.service, s.run, "cards", AUTO_TOWN_START, "0", reply);
        h.assertTrue(!reply.getCompound("town").getBoolean("active"), "stale round ignored");
        var posted = s.send(menu, "cards", AUTO_TOWN_START);
        h.assertTrue(posted.getBoolean("active") && posted.getInt("workers") == 2 && posted.getInt("education") == 1
                && posted.getInt("ticks") == 12_000 && desk.isTownCalculating(), "five-numeral terms and handover");
        h.assertTrue(!desk.initGame(s.player) && !desk.tryCombine(s.player, ResearchGame.FINAL_CARD, null)
                && !desk.finishCalculation(s.service), "cannot reroll or submit the same round twice");
        var waiting = new CompoundTag();
        desk.writeCustomNBT(waiting, false);
        s.send(other, "cards", AUTO_TOWN_CANCEL);
        h.assertTrue(!desk.isTownCalculating() && desk.getGame().serialize().equals(saved)
                && inventory.getStackInSlot(DrawingDeskTileEntity.PAPER_SLOT).getCount() == 1, "withdrawal preserves the paid round");
        h.assertTrue(s.service.recordCalculation(s.run, "cards", 5).succeeded(), "team settlement while the saved board is absent");
        var restored = new DrawingDeskTileEntity(desk.getBlockPos(), desk.getBlockState());
        restored.setLevel(h.getLevel());
        IOwnerTile.setOwner(restored, s.service.teamId());
        restored.readCustomNBT(waiting, false);
        restored.onLoad();
        h.assertTrue(!restored.isTownCalculating() && restored.hasCalculation() && restored.getGame().isEmpty(),
                "do not replay an offline win, keep the second round available");
    }
}
