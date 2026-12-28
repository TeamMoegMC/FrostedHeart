package com.teammoeg.frostedresearch.knowledge;

import net.minecraft.core.BlockPos;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskContainer;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.FRContents;
import com.mojang.serialization.JsonOps;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.bootstrap.common.FHMobEffects;
import com.teammoeg.frostedheart.content.health.energy.PlayerEnergy;
import com.teammoeg.frostedheart.content.health.nutrition.PlayerNutritionState;
import com.teammoeg.frostedresearch.knowledge.definition.*;
import com.teammoeg.frostedresearch.knowledge.game.*;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@GameTestHolder("frostedresearch_energy")
@PrefixGameTestTemplate(false)
public final class ResearchEnergyGameTests {
    @GameTest(template = "empty")
    public static void recoveryRewardsDeathAndActorChance(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var player = new ServerPlayer(server, helper.getLevel(), new GameProfile(UUID.randomUUID(), "energy-player"));
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        connection.setProtocol(ConnectionProtocol.PLAY);
        var previous = KnowledgeDefinitions.current();
        try {
            server.getPlayerList().placeNewPlayer(connection, player);
            var energy = FHCapabilities.PLAYER_ENERGY.getCapability(player).orElseThrow(AssertionError::new);
            var nutrition = FHCapabilities.PLAYER_NUTRITION.getCapability(player).orElseThrow(AssertionError::new);
            helper.assertTrue(energy.points() == 25_000, "new player starts neutral");
            nutrition.set(PlayerNutritionState.uniform(0));
            set(energy, 2_000);
            energy.tickSecond(player);
            helper.assertTrue(energy.points() < 2_000, "poor diet can drain below both former protection thresholds");
            set(energy, 0);
            energy.tickSecond(player);
            helper.assertTrue(energy.points() == 0, "natural floor");
            nutrition.set(PlayerNutritionState.uniform(100));
            energy.tickSecond(player);
            helper.assertTrue(energy.points() > 0, "normal formula recovers from zero");
            for (var effect : List.of(FHMobEffects.HYPOTHERMIA.get(), FHMobEffects.HYPERTHERMIA.get())) {
                player.addEffect(new MobEffectInstance(effect, 80));
                var balance = energy.points();
                energy.tickSecond(player);
                helper.assertTrue(energy.points() == balance, "abnormal temperature suspends natural energy");
                player.removeEffect(effect);
            }
            set(energy, 25_001);
            energy.recordSleep(player);
            var sleep = energy.serializeNBT();
            energy.tickSecond(player);
            energy.recordSleep(player);
            helper.assertTrue(sleep.getDouble("sleepQuality") > 0 && energy.serializeNBT().getLong("awakeSeconds") == 1,
                    "sleep records once per day and changes no points immediately");
            var copy = new PlayerEnergy();
            copy.deserializeNBT(energy.serializeNBT());
            helper.assertTrue(copy.serializeNBT().equals(energy.serializeNBT()), "full save/load round trip");
            copy.copyFrom(energy, false);
            helper.assertTrue(copy.serializeNBT().equals(energy.serializeNBT()), "non-death clone preserves sleep and balance");
            var afterDeath = new PlayerEnergy();
            afterDeath.copyFrom(energy, true);
            helper.assertTrue(afterDeath.points() == energy.points() / 2 && afterDeath.serializeNBT().getDouble("sleepQuality") == 0,
                    "death halves balance and forgets sleep");
            set(energy, 5_000);
            PlayerEnergy.rewardWantedFood(player, 40);
            helper.assertTrue(energy.points() == 7_000, "forty foods award 20% of 5000 plus balance");
            set(energy, 89_600);
            PlayerEnergy.reward(player, 1_000);
            helper.assertTrue(energy.points() == 90_000, "cap direct award at 90000");
            set(energy, 95_000);
            PlayerEnergy.reward(player, 9);
            helper.assertTrue(energy.points() == 95_000, "award cannot reduce a pre-existing balance");
            set(energy, 0);
            energy.startSauna(player);
            energy.startSauna(player);
            for (int second = 0; second < 1155; second++) energy.tickSaunaSecond(player);
            helper.assertTrue(energy.points() == 3_070, "one sauna entry grants 1000 and exactly 230 five-second rewards");

            var eventIdea = new ResourceLocation("energy_test", "random");
            var guaranteed = new ResourceLocation("energy_test", "guaranteed");
            KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, Map.of(eventIdea, idea(0.15), guaranteed, idea(1)),
                    Map.of(), Map.of(), Map.of(), Map.of(), List.of()));
            var service = KnowledgeService.forPlayer(player);
            for (int points : new int[] {0, 12_500, 25_000, 50_000, 90_000}) {
                set(energy, points);
                helper.assertTrue(Math.abs(IdeaAcquisitionService.chance(service, eventIdea) - 0.15 * points / 25_000) < 1e-9,
                        "event chance follows acting player at " + points);
                helper.assertTrue(IdeaAcquisitionService.chance(service, guaranteed) == 1, "explicitly guaranteed route");
            }
            helper.succeed();
        } finally {
            if (server.getPlayerList().getPlayers().contains(player)) server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
            KnowledgeDefinitions.install(previous);
        }
    }

    @GameTest(template = "empty", batch = "energy_desk", timeoutTicks = 680)
    public static void sameTaskOnTwoMenusChargesOnlyTheWinner(GameTestHelper h) {
        var server = h.getLevel().getServer();
        var player = new ServerPlayer(server, h.getLevel(), new GameProfile(UUID.randomUUID(), "energy-desk"));
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        connection.setProtocol(ConnectionProtocol.PLAY);
        var previous = KnowledgeDefinitions.current();
        Runnable cleanup = () -> {
            if (server.getPlayerList().getPlayers().contains(player)) server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
            KnowledgeDefinitions.install(previous);
        };
        try {
            var project = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"results":["stage_test:result"],"stages":[{"id":"paper","tasks":[
                {"requirement":{"id":"puzzle","type":"minigame","game":"frostedresearch:nesting_fill","level":0}},
                {"requirement":{"id":"mirror","type":"minigame","game":"frostedresearch:foldline","level":0}},
                {"requirement":{"id":"ordinary","type":"minigame","game":"frostedresearch:foldline","level":1}},
                {"requirement":{"id":"pipe","type":"minigame","game":"frostedresearch:foldline","level":3}},
                {"requirement":{"id":"air","type":"minigame","game":"frostedresearch:airflow"}},
                {"requirement":{"id":"steam","type":"minigame","game":"frostedresearch:steam_cylinder"}},
                {"requirement":{"id":"cards","type":"calculation","level":5,"count":2,
                    "labor":{"required":true,"workers":2,"days":2,"education":1,"items":[]}}}
                ]}]}
                """)).getOrThrow(false, message -> {});
            StageResearchGameTests.install(project);
            server.getPlayerList().placeNewPlayer(connection, player);
            player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            var service = KnowledgeService.forPlayer(player);
            service.learn(KnowledgeElement.idea(StageResearchGameTests.id("idea")), StageResearchGameTests.SOURCE,
                    KnowledgeService.Grant.NORMAL);
            var run = service.startResearch(StageResearchGameTests.id("project")).orElseThrow();
            var pos = new BlockPos(1, 1, 1);
            h.setBlock(pos, FRContents.Blocks.DRAWING_DESK.get());
            var desk = (DrawingDeskTileEntity) h.getBlockEntity(pos);
            desk.nestingAction(player, run, "puzzle", Action.START_NESTING, "", "");
            desk.foldlineAction(player, run, "mirror", Action.START_FOLDLINE, "", "");
            var energy = FHCapabilities.PLAYER_ENERGY.getCapability(player).orElseThrow(AssertionError::new);
            var first = new DrawDeskContainer(1, player.getInventory(), desk);
            var second = new DrawDeskContainer(2, player.getInventory(), desk);
            var mirror = new DrawDeskContainer(3, player.getInventory(), desk);
            var timed = java.util.Map.of("ordinary", new DrawDeskContainer(4, player.getInventory(), desk),
                    "pipe", new DrawDeskContainer(5, player.getInventory(), desk));
            set(energy, 25_000);
            var checkBoards = startOtherBoards(h, player, desk, service, run, energy);
            timed.forEach((task, menu) -> {
                desk.foldlineAction(player, run, task, Action.START_FOLDLINE, "", "");
                menu.autoComplete(player, service, run, task, Action.AUTO_START, new CompoundTag());
            });
            var reply = new CompoundTag();
            set(energy, 0);
            first.autoComplete(player, service, run, "puzzle", Action.AUTO_START, reply);
            h.assertTrue(reply.getInt("shortfall") == 5_000, "insufficient energy reports the exact missing amount");
            set(energy, 5_000);
            first.autoComplete(player, service, run, "puzzle", Action.AUTO_START, new CompoundTag());
            second.autoComplete(player, service, run, "puzzle", Action.AUTO_START, new CompoundTag());
            mirror.autoComplete(player, service, run, "mirror", Action.AUTO_START, new CompoundTag());
            first.autoComplete(player, service, run, "puzzle", Action.AUTO_FINISH, reply);
            h.assertTrue(reply.getInt("remaining") == 200 && energy.points() == 5_000, "early finish is free and deferred");
            h.runAfterDelay(605, () -> {
                try {
                    // Retried start does not extend the original wait.
                    first.autoComplete(player, service, run, "puzzle", Action.AUTO_START, new CompoundTag());
                    first.autoComplete(player, service, run, "puzzle", Action.AUTO_FINISH, new CompoundTag());
                    h.assertTrue(energy.points() == 0 && service.state().research().get(run).stageState().completedTasks()
                            .contains("puzzle"), "winner pays exactly one puzzle price");
                    set(energy, 3_000);
                    var shortage = new CompoundTag();
                    mirror.autoComplete(player, service, run, "mirror", Action.AUTO_FINISH, shortage);
                    h.assertTrue(shortage.getInt("shortfall") == 2_000 && energy.points() == 3_000,
                            "balance change during the wait preserves progress and remaining points");
                    set(energy, 10_000);
                    second.autoComplete(player, service, run, "puzzle", Action.AUTO_FINISH, new CompoundTag());
                    first.autoComplete(player, service, run, "puzzle", Action.AUTO_FINISH, new CompoundTag());
                    h.assertTrue(energy.points() == 10_000, "concurrent menu and repeated result cost zero");
                    set(energy, 0);
                    var view = desk.foldlineAction(player, run, "mirror", Action.START_FOLDLINE, "", "");
                    var board = new FoldlineGame(0, view.getLong("seed"));
                    desk.foldlineAction(player, run, "mirror", Action.EDIT_FOLDLINE, board.seed + "/" + board.draft, board.solution);
                    var won = desk.foldlineAction(player, run, "mirror", Action.STAMP_FOLDLINE, board.seed + "/" + board.solution, "");
                    h.assertTrue(won.getBoolean("done") && energy.points() == 0, "manual victory at zero energy");
                    set(energy, 18_000);
                    timed.forEach((task, menu) -> {
                        menu.autoComplete(player, service, run, task, Action.AUTO_FINISH, new CompoundTag());
                        var paper = desk.foldlineAction(player, run, task, Action.START_FOLDLINE, "", "");
                        var game = new FoldlineGame(paper.getInt("level"), paper.getLong("seed"));
                        h.assertTrue(paper.getBoolean("done") && game.solved(paper.getString("mirrors")),
                                "automatic completion saves a valid " + task + " layout");
                    });
                    h.assertTrue(energy.points() == 0, "both mirror prices charged once");
                    checkBoards.run();
                    h.succeed();
                } finally { cleanup.run(); }
            });
        } catch (RuntimeException | Error error) {
            cleanup.run();
            throw error;
        }
    }

    /** Start alongside the mirror waits, then verify the saved boards and one-round settlement at the deadline. */
    private static Runnable startOtherBoards(GameTestHelper h, ServerPlayer player, DrawingDeskTileEntity desk,
                                            KnowledgeService service, UUID run, PlayerEnergy energy) {
        var air = new DrawDeskContainer(6, player.getInventory(), desk);
        var steam = new DrawDeskContainer(7, player.getInventory(), desk);
        var cards = new DrawDeskContainer(8, player.getInventory(), desk);
        var stale = new DrawDeskContainer(9, player.getInventory(), desk);
        var cancelled = new DrawDeskContainer(10, player.getInventory(), desk);
        h.assertTrue(desk.startAirflow(player, run, "air"), "open air duct");
        desk.editAirflow(player, run, "air", List.of(AirflowExcavationGameTests.stroke(3, 20, 3, 27)), false);
        h.assertTrue(desk.airflowView().getBoolean("failed"), "start with a leaking duct");
        cancelled.autoComplete(player, service, run, "air", Action.AUTO_START, new CompoundTag());
        cancelled.autoComplete(player, service, run, "air", Action.AUTO_CANCEL, new CompoundTag());
        air.autoComplete(player, service, run, "air", Action.AUTO_START, new CompoundTag());
        desk.cylinderAction(player, run, "steam", "", "");
        steam.autoComplete(player, service, run, "steam", Action.AUTO_START, new CompoundTag());
        desk.setCalculation(run, "cards", 5);
        var reply = new CompoundTag();
        cards.autoComplete(player, service, run, "cards", Action.AUTO_START, reply);
        h.assertTrue(reply.getInt("remaining") == -1, "no free start without a paper and pen");
        var inventory = desk.getInventory();
        inventory.setStackInSlot(DrawingDeskTileEntity.PAPER_SLOT, new ItemStack(Items.PAPER, 3));
        inventory.setStackInSlot(DrawingDeskTileEntity.INK_SLOT, new ItemStack(FRContents.Items.quill_and_ink.get()));
        h.assertTrue(desk.initGame(player), "paid five-number board");
        stale.autoComplete(player, service, run, "cards", Action.AUTO_START, reply);
        h.assertTrue(reply.getInt("remaining") == 600, "five numerals wait as long as drafting");
        h.assertTrue(desk.initGame(player), "reroll during wait");
        cards.autoComplete(player, service, run, "cards", Action.AUTO_START, new CompoundTag());
        return () -> {
            set(energy, 15_000);
            cancelled.autoComplete(player, service, run, "air", Action.AUTO_FINISH, new CompoundTag());
            h.assertTrue(desk.airflowView().getBoolean("failed") && energy.points() == 15_000, "cancel preserves draft");
            air.autoComplete(player, service, run, "air", Action.AUTO_FINISH, new CompoundTag());
            h.assertTrue(energy.points() == 10_000 && desk.airflowView().getBoolean("won"), "airflow price");
            steam.autoComplete(player, service, run, "steam", Action.AUTO_FINISH, new CompoundTag());
            var saved = new CompoundTag();
            desk.writeCustomNBT(saved, false);
            var restored = new DrawingDeskTileEntity(desk.getBlockPos(), desk.getBlockState());
            restored.setLevel(h.getLevel());
            restored.readCustomNBT(saved, false);
            h.assertTrue(java.util.Arrays.stream(restored.airflowView().getIntArray("path"))
                    .anyMatch(cell -> AirflowGame.terrain(cell) == AirflowGame.BED), "saved duct crosses charcoal");
            var board = CylinderGame.load(saved.getCompound("foldline_drafts").getCompound(run.toString())
                    .getCompound("steam").getCompound("cylinder"));
            h.assertTrue(energy.points() == 0 && board.phase() == CylinderGame.Phase.DONE && board.open()
                    && board.travel() == 0 && board.piston() >= 0, "saved cylinder completed a real cycle");
            set(energy, 25_000);
            stale.autoComplete(player, service, run, "cards", Action.AUTO_FINISH, new CompoundTag());
            h.assertTrue(energy.points() == 25_000 && !desk.getGame().isEmpty(), "old timer cannot buy the new board");
            cards.autoComplete(player, service, run, "cards", Action.AUTO_FINISH, new CompoundTag());
            h.assertTrue(energy.points() == 0 && desk.getGame().isEmpty() && desk.hasCalculation()
                    && inventory.getStackInSlot(DrawingDeskTileEntity.PAPER_SLOT).getCount() == 1, "one paid board only: energy "
                    + energy.points() + ", board open " + !desk.getGame().isEmpty() + ", " + desk.calculationRun() + ", "
                    + inventory.getStackInSlot(DrawingDeskTileEntity.PAPER_SLOT));
            set(energy, 25_000);
            cards.autoComplete(player, service, run, "cards", Action.AUTO_FINISH, new CompoundTag());
            var history = service.state().research().get(run);
            h.assertTrue(energy.points() == 25_000 && history.calculations().get("cards").equals(List.of(5))
                    && history.labor().isEmpty() && service.calculationLevel(run, "cards").isPresent(),
                    "retry adds no credit or labor and the next round is still required");
        };
    }

    private static void set(PlayerEnergy energy, int points) {
        var tag = new CompoundTag();
        tag.putInt("energy", points);
        energy.deserializeNBT(tag);
    }

    private static IdeaDefinition idea(double chance) {
        return new IdeaDefinition("Idea", "", List.of(), List.of(), true,
                new IdeaAcquisition(List.of(), List.of(), List.of(), Optional.of(chance)));
    }

    @GameTest(template = "empty")
    public static void supportedPricesAndWaits(GameTestHelper h) {
        check(h, NestingGame.FILL, 0, 10, 5_000);
        check(h, NestingGame.PACK, 0, 10, 5_000);
        check(h, FoldlineGame.ID, 0, 10, 5_000);
        check(h, FoldlineGame.ID, 1, 15, 8_000);
        check(h, FoldlineGame.ID, 2, 20, 10_000);
        check(h, FoldlineGame.ID, FoldlineGame.HEAT, 20, 10_000);
        check(h, new ResourceLocation("frostedresearch:drafting/four_blade_pump"), 0, 30, 25_000);
        check(h, AirflowGame.ID, 0, 10, 5_000);
        check(h, CylinderGame.ID, 0, 20, 10_000);
        for (int numbers = 0; numbers <= 7; numbers++) {
            var price = DeskCompletion.forCalculation(numbers);
            h.assertTrue(price.seconds == 5 * (numbers + 1) && price.cost == Math.max(2_500, 5_000 * numbers),
                    "one calculation board with " + numbers + " numerals");
        }
        h.assertTrue(DeskCompletion.forGame(new ResourceLocation("frostedresearch:unknown"), 0) == null,
                "unpriced game stays manual");
        h.succeed();
    }

    private static void check(GameTestHelper h, ResourceLocation game, int level, int seconds, int cost) {
        var price = DeskCompletion.forGame(game, level);
        h.assertTrue(price != null && price.seconds == seconds && price.cost == cost, game + " level " + level);
    }

    @GameTest(template = "empty", batch = "desk_work_data")
    public static void townOffersFollowTheLoadedDatapack(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            for (var tier : DeskCompletion.values())
                h.assertTrue(DeskWork.forPrice(tier).isPresent(), "missing built-in town offer for " + tier);
            var draft = DeskWork.forPrice(DeskCompletion.DRAFT).orElseThrow();
            h.assertTrue(draft.equals(DeskWork.forPrice(DeskCompletion.CARDS_5).orElseThrow()),
                    "five numerals and drafting take the same town effort");
            var path = KnowledgeDefinitions.ROOT + "desk_work/defaults.json";
            var initial = Map.of(path, """
                    {"airflow":{"duration":20,"researchers":{}}}
                    """);
            h.assertTrue(KnowledgeDefinitions.reload(KnowledgeElementsTagsGameTests.resources(initial)).applied()
                    && DeskWork.forPrice(DeskCompletion.AIRFLOW).orElseThrow()
                    .equals(new DeskWork(20, new ProjectRequirement.Researchers(1, 0))),
                    "an empty crew object uses the laboratory defaults");
            var override = """
                    {"cards_5":{"duration":100,"researchers":{"count":3,"education":2}}}
                    """;
            var reload = KnowledgeDefinitions.reload(KnowledgeElementsTagsGameTests.resources(initial, Map.of(path, override)));
            h.assertTrue(reload.applied(), "override loads: " + reload.diagnostics());
            var offer = DeskWork.forPrice(DeskCompletion.CARDS_5).orElseThrow();
            h.assertTrue(offer.equals(new DeskWork(100, new ProjectRequirement.Researchers(3, 2)))
                    && DeskWork.forPrice(DeskCompletion.AIRFLOW).isEmpty()
                    && DeskCompletion.forGame(AirflowGame.ID, 0) == DeskCompletion.AIRFLOW,
                    "replacing the table changes only town offers");
            var saved = DeskWork.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, offer).result().orElseThrow();
            h.assertTrue(DeskWork.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).result().orElseThrow().equals(offer),
                    "saved commissions retain their original duration and crew");
            var active = KnowledgeDefinitions.current();
            var duplicate = Map.of(path, override, KnowledgeDefinitions.ROOT + "desk_work/other.json", override);
            h.assertTrue(!KnowledgeDefinitions.reload(KnowledgeElementsTagsGameTests.resources(duplicate)).applied()
                    && KnowledgeDefinitions.current() == active, "two active files cannot define the same tier");
            for (var invalid : List.of(override.replace("cards_5", "cards_8"), override.replace("100", "19"),
                    override.replace("100", "72001"), override.replace(":3", ":0"), override.replace(":3", ":9"),
                    override.replace(":2", ":-1"), override.replace(":2", ":6"))) {
                var result = KnowledgeDefinitions.reload(KnowledgeElementsTagsGameTests.resources(Map.of(path, invalid)));
                h.assertTrue(!result.applied() && KnowledgeDefinitions.current() == active,
                        "invalid table keeps the last successful snapshot: " + invalid);
            }
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }
}
