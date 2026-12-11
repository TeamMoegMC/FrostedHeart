package com.teammoeg.frostedheart.content.town;

import com.mojang.authlib.GameProfile;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparation;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparations;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSitePlan;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRun;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 布置记录跨重启：第一个进程（{@code -PteamTownPersistencePhase=seed}）请研究员布置一间缺东西的房间，然后让场地卸载，
 * 留下已领未放的物料；第二个进程用同一个世界（{@code -x cleanResearchGameTestWorld}），核对布置记录随队伍数据恢复、
 * 索引在实验台加载前就有它、场地加载后把已领的放下。研究定义来自测试数据包，两个进程启动时都有。
 * <p>
 * A site preparation across a restart. The seeding process asks researchers to prepare a room with things missing and
 * lets the site unload, leaving stock taken and not put down. The reading process, on the same world, checks that the
 * preparation comes back with the team's data, that the index has it before the table loads, and that the stock goes
 * down once the site loads. The study comes from the test data pack, so both processes know it from the start.
 */
@GameTestHolder("frostedresearch_offline_restart")
@PrefixGameTestTemplate(false)
public final class ExperimentPreparationRestartGameTests {
    static final ResourceLocation PROJECT = new ResourceLocation("frostedresearch_offline", "restart_prepare");
    static final String TEAM = "prepare-restart";
    static final BlockPos AT = ExperimentSitePreparationGameTests.high(22);
    static final int HOLES = 12;

    private ExperimentPreparationRestartGameTests() {
    }

    private static boolean unloaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null;
    }

    private static void force(ServerLevel level, BlockPos pos, boolean on) {
        level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, on);
        if (on) level.getChunkAt(pos);
    }

    private static Optional<ExperimentPreparation> preparation(TeamDataHolder team, ServerLevel level) {
        return ExperimentPreparations.find(team, new ExperimentTableIndex.Key(level.dimension(), AT));
    }

    @GameTest(template = "phase0a_empty", batch = "prepare_restart", timeoutTicks = 1600)
    public static void aPreparationGoesOnAcrossARestart(GameTestHelper h) {
        if (System.getProperty("frostedheart.persistenceTestPhase", "read").equals("seed")) seed(h);
        else read(h);
    }

    /** The team archives before shutdown. Only the second process materializes the devices and the measured water. */
    @GameTest(template = "phase0a_empty", batch = "staffed_restart", timeoutTicks = 1600)
    public static void archivedPumpLandsOnceAfterRestart(GameTestHelper h) {
        var level = h.getLevel();
        var pos = ExperimentSitePreparationGameTests.high(60);
        var key = new ExperimentTableIndex.Key(level.dimension(), pos);
        String name = "pump-restart";
        if (System.getProperty("frostedheart.persistenceTestPhase", "read").equals("seed")) {
            var team = TownBuildingGameTests.newTeam(h, name);
            var town = new ExperimentSitePreparationGameTests.Town(h, team, true);
            var run = KnowledgeService.forTeam(team, level.getGameTime()).creativeResearchRun(new ResourceLocation("frostedresearch_offline", "staffed_pump")).orElseThrow();
            var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
            player.setPos(pos.getX()+0.5, pos.getY(), pos.getZ()+2.5);
            level.setDayTime(6000);
            force(level, pos, true);
            var table = ExperimentOfflineRunGameTests.site(level, team, pos);
            town.stock(FRContents.Items.PROTOTYPE_PUMP.get(), 1);
            town.stock(com.simibubi.create.AllBlocks.HAND_CRANK.asItem(), 1);
            town.stock(FRContents.Blocks.EXPERIMENT_TANK.get().asItem(), 2);
            h.assertTrue(table.select(player, run, "trial"), "the pump task is open");
            table.authorize(player, table.selection());
            force(level, pos, false);
            h.startSequence().thenWaitUntil(() -> h.assertTrue(unloaded(level,pos) && ExperimentRunClock.find(team,key)
                            .map(r -> r.reason().equals("rig_water")).orElse(false), "same batch waits for a water bucket while unloaded"))
                    .thenExecute(() -> town.stock(Items.WATER_BUCKET,1))
                    .thenWaitUntil(() -> h.assertTrue(ExperimentRunClock.find(team,key).map(r -> r.outcome() == ExperimentRun.Outcome.SETTLE).orElse(false), "archive before restart"))
                    .thenSucceed();
        } else {
            var team = CTeamDataManager.INSTANCE.getAllData().stream().filter(t -> t.getOptional(FHSpecialDataTypes.TOWN_DATA)
                    .map(data -> data.createTeamTown().getName().equals(name)).orElse(false)).findFirst().orElseThrow();
            var record = ExperimentRunClock.find(team,key).orElseThrow();
            h.assertTrue(unloaded(level,pos) && record.outcome() == ExperimentRun.Outcome.SETTLE, "saved batch awaiting installation");
            var report = KnowledgeService.forTeam(team, level.getGameTime()).state().research().get(record.run()).pumpReports().get("trial");
            h.assertTrue(report.batch().equals(record.session()) && report.deliveredMb()==1000, "one persisted bucket report");
            force(level,pos,true);
            h.startSequence().thenWaitUntil(() -> h.assertTrue(ExperimentRunClock.find(team,key).isEmpty(), "original table accepts the saved session"))
                    .thenExecute(() -> {
                        var receiver = level.getBlockEntity(pos.offset(1,0,-1));
                        var handler = receiver.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER).orElseThrow(IllegalStateException::new);
                        h.assertTrue(handler.drain(1000, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE).getAmount()==1000, "one recovered bucket");
                        force(level,pos,false);
                    }).thenWaitUntil(() -> h.assertTrue(unloaded(level,pos), "chunk unloaded again"))
                    .thenExecute(() -> force(level,pos,true))
                    .thenExecuteAfter(20, () -> {
                        var handler = level.getBlockEntity(pos.offset(1,0,-1)).getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER).orElseThrow(IllegalStateException::new);
                        h.assertTrue(handler.getFluidInTank(0).isEmpty(), "collected water is not replayed");
                        force(level,pos,false);
                    }).thenSucceed();
        }
    }

    private static void seed(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        h.assertTrue(KnowledgeDefinitions.current().projects().containsKey(PROJECT), "the preparation study comes with the test data pack");
        var team = TownBuildingGameTests.newTeam(h, TEAM);
        var run = KnowledgeService.forTeam(team, level.getGameTime()).creativeResearchRun(PROJECT).orElseThrow();
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), TEAM));
        var town = new ExperimentSitePreparationGameTests.Town(h, team, true);
        level.setDayTime(6000);
        ExperimentSitePreparationGameTests.stockRoom(town);
        force(level, AT, true);
        var table = ExperimentOfflineRunGameTests.site(level, team, AT);
        // The room around the box, with a doorway on the south side, holes in the east wall and one in the floor.
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                level.setBlockAndUpdate(AT.offset(x, 5, z), Blocks.STONE.defaultBlockState());
                if (Math.abs(x) == 3 || Math.abs(z) == 3)
                    for (int y = 0; y < 5; y++) level.setBlockAndUpdate(AT.offset(x, y, z), Blocks.STONE.defaultBlockState());
            }
        level.setBlockAndUpdate(AT.offset(0, 0, 3), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(AT.offset(0, 1, 3), Blocks.AIR.defaultBlockState());
        for (int i = 0; i < HOLES; i++) level.setBlockAndUpdate(AT.offset(3, i % 5, i / 5 - 1), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(AT.offset(-1, -1, 1), Blocks.AIR.defaultBlockState());
        player.moveTo(AT.getX() + 0.5, AT.getY(), AT.getZ() + 6.5);
        h.assertTrue(table.select(player, run, "prepare_room"), "the room's experiment is chosen");
        table.prepare(player);
        h.assertTrue(table.preparing(), "researchers set out: " + table.message());
        force(level, AT, false);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(unloaded(level, AT), "the site unloads"))
                .thenWaitUntil(() -> h.assertTrue(preparation(team, level).map(value -> value.pending().size() >= 2).orElse(false),
                        "stock is taken while the site is away"))
                .thenSucceed();
    }

    private static void read(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var team = CTeamDataManager.INSTANCE.getAllData().stream().filter(holder -> holder.getOptional(FHSpecialDataTypes.TOWN_DATA)
                .map(data -> data.createTeamTown().getName().equals(TEAM)).orElse(false)).findFirst().orElseThrow();
        var key = new ExperimentTableIndex.Key(level.dimension(), AT);
        var saved = preparation(team, level).orElseThrow(() -> new IllegalStateException("the preparation was saved"));
        h.assertTrue(!saved.pending().isEmpty() && unloaded(level, AT), "the stock taken while away came back with it: " + saved.pending().size());
        h.assertTrue(ExperimentTableIndex.table(team.getId(), key).map(ExperimentTableIndex.Entry::preparing).orElse(false),
                "the index has the preparation before its table loads");
        List<ExperimentSitePlan.Unit> waiting = new ArrayList<>();
        for (var item : saved.pending()) waiting.add(saved.units().get(item.unit()));
        h.startSequence()
                .thenExecute(() -> force(level, AT, true))
                .thenWaitUntil(() -> h.assertTrue(preparation(team, level).map(value -> value.pending().isEmpty()).orElse(true),
                        "the loaded site gets the stock taken before the restart"))
                .thenExecute(() -> {
                    for (var unit : waiting) {
                        var state = level.getBlockState(unit.pos());
                        boolean down = switch (unit.kind()) {
                            case FLOOR, WALL -> state.is(Blocks.COBBLESTONE);
                            case APPARATUS -> false;
                            case DOOR -> state.is(Blocks.OAK_DOOR);
                            case BENCH -> state.is(FRContents.Blocks.EXPERIMENT_BENCH.get());
                            case BLOCK -> state.is(Blocks.GOLD_BLOCK);
                            case ITEM -> BlockPos.betweenClosedStream(AT.offset(-2, 0, -2), AT.offset(2, 0, 2))
                                    .anyMatch(pos -> level.getBlockEntity(pos) instanceof ExperimentBenchBlockEntity bench && bench.stack().is(Items.CLAY_BALL));
                        };
                        h.assertTrue(down, "the " + unit.kind() + " taken before the restart is down at " + unit.pos() + ": " + state);
                    }
                    ExperimentPreparations.clear(level.getServer(), team, Optional.of(key));
                    h.assertTrue(preparation(team, level).isEmpty(), "the command ends the preparation");
                    force(level, AT, false);
                })
                .thenWaitUntil(() -> h.assertTrue(!(level.getBlockEntity(AT) instanceof ExperimentTableBlockEntity table) || !table.preparing(),
                        "the table knows the preparation is over"))
                .thenSucceed();
    }
}
