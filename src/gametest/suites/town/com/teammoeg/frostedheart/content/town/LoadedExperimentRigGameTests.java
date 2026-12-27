package com.teammoeg.frostedheart.content.town;

import com.mojang.logging.LogUtils;
import com.sun.management.ThreadMXBean;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import static com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.*;

/** Opt-in measurement of fully loaded, seven-device layouts waiting for manual input. */
@GameTestHolder("frostedresearch_rig_load")
@PrefixGameTestTemplate(false)
public final class LoadedExperimentRigGameTests {
    private static final int WINDOW = 200;

    @GameTest(template = "phase0a_empty", timeoutTicks = 6000)
    public static void inspectLoadedDevices(GameTestHelper h) {
        var f = new Fixture(h,"loaded-rigs",80,1,SITE);
        guard(f, () -> {
            var project = ExperimentSitePreparationGameTests.installTwoPumps(f,1200,1200);
            var service = KnowledgeService.forTeam(f.team,f.level.getGameTime());
            var study = service.creativeResearchRun(project).orElseThrow();
            var layout = service.experimentRequirement(study,"trial").orElseThrow().apparatus().orElseThrow();
            var positions = new ArrayList<BlockPos>();
            var chunks = new HashSet<ChunkPos>();
            for (int i = 0; i < 64; i++) {
                var pos = new BlockPos(6756 + i % 8 * 9,180,6756 + i / 8 * 9);
                if (chunks.add(new ChunkPos(pos))) f.force(pos,true);
                var table = f.table(pos);
                f.player.setPos(pos.getX()+0.5,pos.getY(),pos.getZ()+2.5);
                for (var part : layout.placements()) f.level.setBlockAndUpdate(pos.offset(part.offset()),part.state());
                h.assertTrue(table.select(f.player,study,"trial") && table.start(f.player),"prepared physical rig at " + pos);
                positions.add(pos);
            }
            new Samples(f, positions).group(64);
        });
    }

    private static final class Samples {
        private final Fixture f;
        private final List<BlockPos> tables;
        private final long[] nanos = new long[WINDOW];
        private final ThreadMXBean memory = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        private long bytes;
        private int count, repeat, index;

        Samples(Fixture fixture, List<BlockPos> tables) {
            this.f = fixture;
            this.tables = tables;
            memory.setThreadAllocatedMemoryEnabled(true);
        }

        void group(int n) {
            for (int i = n; i < tables.size(); i++) {
                if (f.record(tables.get(i)).isPresent()) f.tableAt(tables.get(i)).stop(f.player);
            }
            count = n;
            repeat = 0;
            warmup();
        }

        void warmup() {
            f.h.runAfterDelay(100, () -> guard(f, () -> {
                f.h.assertTrue(ExperimentRunClock.runs(f.team).size()==count,"active layout count " + count);
                for (int i=0; i<count; i++) f.h.assertTrue(f.record(tables.get(i)).orElseThrow().reason().equals("rig_wait_player"),"intact, waiting batch");
                index = 0;
                bytes = memory.getCurrentThreadAllocatedBytes();
                f.h.runAfterDelay(1,this::sample);
            }));
        }

        void sample() {
            var server = f.level.getServer();
            nanos[index++] = server.tickTimes[Math.floorMod(server.getTickCount()-1,server.tickTimes.length)];
            if (index < WINDOW) { f.h.runAfterDelay(1,this::sample); return; }
            long allocation = memory.getCurrentThreadAllocatedBytes()-bytes;
            Arrays.sort(nanos);
            LogUtils.getLogger().info("LAB_RIG_LOAD batches={} cells={} repeat={} p50_ns={} p95_ns={} bytes_per_tick={}",
                    count,count*7,++repeat,nanos[99],nanos[189],allocation/WINDOW);
            if (repeat < 3) warmup();
            else if (count == 64) group(16);
            else if (count == 16) group(1);
            else if (count == 1) group(0);
            else finish(f);
        }
    }
}
