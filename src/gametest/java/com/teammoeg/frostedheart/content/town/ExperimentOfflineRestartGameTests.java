package com.teammoeg.frostedheart.content.town;

import com.mojang.authlib.GameProfile;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRun;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * 运行记录跨重启：第一个进程（{@code -PteamTownPersistencePhase=seed}）在卸载的区块里留下一项还在运行的实验和一项离开期间已完成、
 * 等实验台落地的实验；第二个进程用同一个世界（{@code -x cleanResearchGameTestWorld}），核对两条记录随队伍数据恢复、
 * 索引在实验台加载前就有它们、运行中的继续计时，以及加载后落地已完成的那一项。项目定义来自测试数据包，两个进程启动时都有。
 * <p>
 * Run records across a restart. The seeding process leaves, in unloaded chunks, one run still going and one that
 * finished while unloaded and waits for its table. The reading process, on the same world, checks that both records
 * come back with the team's data, that the index has them before any table loads, that the running one keeps time,
 * and that the finished one settles once its table loads. The study comes from the test data pack, so both processes
 * know it from the start.
 */
@GameTestHolder("frostedresearch_offline_restart")
@PrefixGameTestTemplate(false)
public final class ExperimentOfflineRestartGameTests {
    static final ResourceLocation PROJECT = new ResourceLocation("frostedresearch_offline", "restart_study");
    static final String TEAM = "offline-restart";
    static final BlockPos LONG = ExperimentOfflineRunGameTests.remote(20), SHORT = ExperimentOfflineRunGameTests.remote(21);

    private ExperimentOfflineRestartGameTests() {
    }

    private static boolean unloaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null;
    }

    private static void force(ServerLevel level, BlockPos pos, boolean on) {
        level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, on);
        if (on) level.getChunkAt(pos);
    }

    @GameTest(template = "empty", batch = "offline_restart", timeoutTicks = 1600)
    public static void runsGoOnAcrossARestart(GameTestHelper h) {
        if (System.getProperty("frostedheart.persistenceTestPhase", "read").equals("seed")) seed(h);
        else read(h);
    }

    private static void seed(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        h.assertTrue(KnowledgeDefinitions.current().projects().containsKey(PROJECT), "the restart study comes with the test data pack");
        var team = TownBuildingGameTests.newTeam(h, TEAM);
        var run = KnowledgeService.forTeam(team, level.getGameTime()).creativeResearchRun(PROJECT).orElseThrow();
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), TEAM));
        for (var start : List.of(java.util.Map.entry(LONG, "long_run"), java.util.Map.entry(SHORT, "short_run"))) {
            BlockPos at = start.getKey();
            force(level, at, true);
            var table = ExperimentOfflineRunGameTests.site(level, team, at);
            ExperimentOfflineRunGameTests.placeBench(level, at.offset(0, 0, 2), new ItemStack(Items.CLAY_BALL));
            h.assertTrue(table.select(player, run, start.getValue()) && table.start(player), "the " + start.getValue() + " starts: " + table.reason());
            force(level, at, false);
        }
        var shortKey = new ExperimentTableIndex.Key(level.dimension(), SHORT);
        var longKey = new ExperimentTableIndex.Key(level.dimension(), LONG);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(unloaded(level, LONG) && unloaded(level, SHORT), "both sites unload"))
                .thenWaitUntil(() -> h.assertTrue(ExperimentRunClock.find(team, shortKey).map(record -> record.outcome() == ExperimentRun.Outcome.SETTLE)
                        .orElse(false), "the short run finishes while unloaded"))
                .thenExecute(() -> h.assertTrue(unloaded(level, SHORT) && ExperimentRunClock.find(team, longKey)
                        .map(record -> record.status() == ExperimentTableBlockEntity.Status.RUNNING && record.progress() > 0).orElse(false),
                        "the long run keeps going unloaded, and the short one waits for its table"))
                .thenSucceed();
    }

    private static void read(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var team = CTeamDataManager.INSTANCE.getAllData().stream().filter(holder -> holder.getOptional(FHSpecialDataTypes.TOWN_DATA)
                .map(data -> data.createTeamTown().getName().equals(TEAM)).orElse(false)).findFirst().orElseThrow();
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), TEAM));
        var longKey = new ExperimentTableIndex.Key(level.dimension(), LONG);
        var shortKey = new ExperimentTableIndex.Key(level.dimension(), SHORT);
        var saved = ExperimentRunClock.find(team, longKey).orElseThrow(() -> new IllegalStateException("the long run's record was saved"));
        h.assertTrue(ExperimentTableIndex.table(team.getId(), longKey).isPresent() && unloaded(level, LONG),
                "the index has the saved run before its table loads");
        h.assertTrue(ExperimentRunClock.find(team, shortKey).map(record -> record.outcome() == ExperimentRun.Outcome.SETTLE).orElse(false),
                "the finished run still waits for its table");
        int before = saved.progress();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(ExperimentRunClock.find(team, longKey).orElseThrow().progress() > before && unloaded(level, LONG),
                        "the long run keeps time after the restart with its chunk unloaded"))
                .thenExecute(() -> force(level, SHORT, true))
                .thenWaitUntil(() -> h.assertTrue(ExperimentRunClock.find(team, shortKey).isEmpty(), "the loaded table settles the saved run"))
                .thenExecute(() -> {
                    var bench = (ExperimentBenchBlockEntity) level.getBlockEntity(SHORT.offset(0, 0, 2));
                    h.assertTrue(bench.stack().is(Items.BRICK) && bench.lockKind() == null, "the clay became a brick and the bench is free: " + bench.stack());
                    force(level, SHORT, false);
                    force(level, LONG, true);
                })
                .thenWaitUntil(() -> h.assertTrue(level.getBlockEntity(LONG) instanceof ExperimentTableBlockEntity table && table.started(),
                        "the long run's table loads"))
                .thenExecute(() -> {
                    ((ExperimentTableBlockEntity) level.getBlockEntity(LONG)).stop(player);
                    h.assertTrue(ExperimentRunClock.find(team, longKey).isEmpty(), "stopping ends the long run");
                    force(level, LONG, false);
                })
                .thenSucceed();
    }
}
