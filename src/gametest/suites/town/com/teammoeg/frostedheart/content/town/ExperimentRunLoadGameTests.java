package com.teammoeg.frostedheart.content.town;

import com.mojang.logging.LogUtils;
import com.sun.management.ThreadMXBean;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

import static com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.*;

/** Opt-in steady-state load comparison on the real server. All fixtures, counters and logging live in the test source set. */
@GameTestHolder("frostedresearch_run_load")
@PrefixGameTestTemplate(false)
public final class ExperimentRunLoadGameTests {
    private static final int DURATION = 1_000_000;
    private static final boolean FULL = "1".equals(System.getenv("FH_LAB_BENCH_FULL"));
    private static final int WARMUP = FULL ? 1200 : 100, WINDOW = FULL ? 6000 : 200;

    @GameTest(template = "empty", timeoutTicks = 150000)
    public static void unloadedRuns(GameTestHelper h) {
        var fixture = new Fixture(h, "run-load", DURATION, 100, SITE);
        var tables = new ArrayList<BlockPos>();
        var chunks = new LinkedHashSet<ChunkPos>();
        guard(fixture, () -> {
            for (int i = 0; i < 64; i++) {
                var pos = new BlockPos(6408 + i % 8 * 9, 180, 6408 + i / 8 * 9);
                if (chunks.add(new ChunkPos(pos))) fixture.force(pos, true);
                var table = fixture.table(pos);
                fixture.bench(pos.south(2), new ItemStack(Items.CLAY_BALL));
                fixture.bench(pos.south(2).east(), ItemStack.EMPTY);
                h.assertTrue(table.select(fixture.player, fixture.run, "timed") && table.start(fixture.player), "start " + pos + " " + table.reason());
                tables.add(pos);
            }
            for (var chunk : chunks) fixture.force(chunk.getWorldPosition(), false);
        });
        await(fixture, 1200, () -> tables.stream().allMatch(fixture::unloaded), () -> "all lab chunks unload", () ->
                new Measurement(fixture, tables).next());
    }

    /** Drop runs only between groups. Reinstall the same timed recipe with a crew requirement to exercise the real waiting path. */
    private record Load(int runs, boolean waiting, int extraDefinitions) {}
    private static final List<Load> GROUPS = List.of(new Load(64, false, 0), new Load(64, true, 0),
            new Load(1, false, 0), new Load(1, true, 0), new Load(1, false, 256), new Load(0, false, 0));

    private static final class Measurement {
        final Fixture f;
        final List<BlockPos> tables;
        final ThreadMXBean memory = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        final long[] durations = new long[WINDOW];
        int group, repeat, tick;
        long startingBytes, startingProgress;

        Measurement(Fixture f, List<BlockPos> tables) {
            this.f = f;
            this.tables = tables;
            memory.setThreadAllocatedMemoryEnabled(true);
        }

        void next() {
            if (group == GROUPS.size()) { finish(f); return; }
            var load = GROUPS.get(group);
            for (var run : ExperimentRunClock.runs(f.team)) {
                if (tables.indexOf(run.pos()) >= load.runs) ExperimentRunClock.clear(f.team, Optional.of(run.key()));
            }
            install(DURATION, 100, load.waiting ? "{\"site\":{\"size\":5,\"height\":5},\"researchers\":{\"count\":1}}" : SITE);
            if (load.extraDefinitions > 0) {
                var snapshot = KnowledgeDefinitions.current();
                var projects = new HashMap<>(snapshot.projects());
                for (int i = 0; i < load.extraDefinitions; i++) projects.put(new ResourceLocation("load", "unused_" + i), projects.get(PROJECT));
                KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, snapshot.ideas(), snapshot.results(), snapshot.links(),
                        snapshot.itemRetrievalRules(), projects, snapshot.initialKnowledge()));
            }
            repeat = 0;
            warmUp();
        }

        void warmUp() {
            f.h.runAfterDelay(WARMUP, () -> {
                tick = 0;
                startingProgress = checkedProgress();
                startingBytes = memory.getCurrentThreadAllocatedBytes();
                f.h.runAfterDelay(1, this::sample);
            });
        }

        /** The previous tick is complete even though the GameTest callback runs inside this tick. */
        void sample() {
            var server = f.level.getServer();
            durations[tick++] = server.tickTimes[Math.floorMod(server.getTickCount() - 1, server.tickTimes.length)];
            if (tick < WINDOW) { f.h.runAfterDelay(1, this::sample); return; }
            long bytes = memory.getCurrentThreadAllocatedBytes() - startingBytes;
            var load = GROUPS.get(group);
            long work = checkedProgress() - startingProgress;
            long expected = load.waiting ? 0L : (long) load.runs * WINDOW;
            f.h.assertTrue(work == expected, "actual productive ticks " + work + " expected " + expected);
            Arrays.sort(durations);
            LogUtils.getLogger().info("LAB_LOAD runs={} waiting={} extra={} repeat={} warmup={} ticks={} p50_ns={} p95_ns={} bytes_per_tick={} work={}",
                    load.runs, load.waiting, load.extraDefinitions, ++repeat, WARMUP, WINDOW, durations[(WINDOW - 1) / 2],
                    durations[(WINDOW * 95 - 1) / 100], bytes / WINDOW, work);
            if (repeat == 3) { group++; next(); } else warmUp();
        }

        long checkedProgress() {
            var load = GROUPS.get(group);
            var records = ExperimentRunClock.runs(f.team);
            f.h.assertTrue(records.size() == load.runs && tables.stream().allMatch(f::unloaded), "record count and unloaded chunks");
            long sum = 0;
            for (var run : records) {
                f.h.assertTrue(load.waiting == (run.status() == ExperimentTableBlockEntity.Status.PAUSED), "work state " + run.reason());
                sum += run.progress();
            }
            return sum;
        }
    }
}
