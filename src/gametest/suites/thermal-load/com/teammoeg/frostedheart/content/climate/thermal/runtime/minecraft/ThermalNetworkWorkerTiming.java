/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

/** Optional test-only timing of the single-worker TiledThermalField step. */
public final class ThermalNetworkWorkerTiming {
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final Totals MIXED = new Totals();
    private static final Totals RECOVERY = new Totals();

    private static final class Totals {
        final LongAdder tasks = new LongAdder();
        final LongAdder wall = new LongAdder();
        final LongAdder cpu = new LongAdder();
        final LongAdder blocked = new LongAdder();
        final LongAdder waited = new LongAdder();
        final LongAdder observation = new LongAdder();

        Map<String, Object> snapshot() {
            LinkedHashMap<String, Object> out = new LinkedHashMap<>();
            out.put("tasks", tasks.sum());
            out.put("taskWallMs", wall.sum() / 1e6);
            out.put("taskCpuMs", cpu.sum() / 1e6);
            out.put("taskBlockedMs", blocked.sum());
            out.put("taskWaitedMs", waited.sum());
            out.put("engineWallMs", wall.sum() / 1e6);
            out.put("engineCpuMs", cpu.sum() / 1e6);
            out.put("engineBlockedMs", blocked.sum());
            out.put("engineWaitedMs", waited.sum());
            out.put("coordinationWallMs", 0.0D);
            out.put("coordinationBlockedMs", 0L);
            out.put("controlTasks", 0L);
            out.put("controlTaskWallMs", 0.0D);
            out.put("observationWallMs", observation.sum() / 1e6);
            out.put("contentionSupported", THREADS.isThreadContentionMonitoringSupported());
            out.put("contentionEnabled", THREADS.isThreadContentionMonitoringEnabled());
            return out;
        }
    }

    public static void start() {
        if (THREADS.isThreadContentionMonitoringSupported() && !THREADS.isThreadContentionMonitoringEnabled()) {
            THREADS.setThreadContentionMonitoringEnabled(true);
        }
    }

    private static long blocked(ThreadInfo before, ThreadInfo after) {
        return before == null || after == null || before.getBlockedTime() < 0L
                ? 0L
                : Math.max(0L, after.getBlockedTime() - before.getBlockedTime());
    }

    private static long waited(ThreadInfo before, ThreadInfo after) {
        return before == null || after == null || before.getWaitedTime() < 0L
                ? 0L
                : Math.max(0L, after.getWaitedTime() - before.getWaitedTime());
    }

    public static boolean step(TiledThermalField field, long deadline) {
        int phase = ThermalNetworkLoadServer.workerTimingPhase();
        if (phase == 0) {
            return field.advance(deadline);
        }
        Totals total = phase == 1 ? MIXED : RECOVERY;
        long observed = System.nanoTime();
        long id = Thread.currentThread().getId();
        ThreadInfo before = THREADS.getThreadInfo(id, 0);
        long cpu = THREADS.getCurrentThreadCpuTime();
        long started = System.nanoTime();
        try {
            return field.advance(deadline);
        } finally {
            long elapsed = System.nanoTime() - started;
            long usedCpu = THREADS.getCurrentThreadCpuTime() - cpu;
            ThreadInfo after = THREADS.getThreadInfo(id, 0);
            total.tasks.increment();
            total.wall.add(elapsed);
            total.cpu.add(Math.max(0L, usedCpu));
            total.blocked.add(blocked(before, after));
            total.waited.add(waited(before, after));
            total.observation.add(System.nanoTime() - observed - elapsed);
        }
    }

    public static Map<String, Object> mixed() {
        return MIXED.snapshot();
    }

    public static Map<String, Object> recovery() {
        return RECOVERY.snapshot();
    }
}
