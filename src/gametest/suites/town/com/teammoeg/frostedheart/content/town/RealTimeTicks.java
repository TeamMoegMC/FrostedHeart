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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.town;

import com.teammoeg.frostedheart.FHMain;
import java.util.concurrent.locks.LockSupport;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 远处实验室的测试按游戏的真实速度走刻。测试服平时全速运行，而区块、光照和城镇扫描都在别的线程上，几百刻过去也可能没做完。
 * <p>
 * Keeps the test server at the game's real speed while a remote-lab {@link ExperimentOfflineRunGameTests.Fixture} is
 * open. The server otherwise does not sleep between ticks, so chunks, light and town scans, which work on other
 * threads, can fall hundreds of ticks behind where a live server would have them.
 */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class RealTimeTicks {
    /** Slightly less than a tick's 50 ms: a server that falls behind its own clock stops unloading chunks. */
    private static final long TICK_NANOS = 45_000_000L;
    private static int fixtures;
    private static long tickStarted;

    private RealTimeTicks() {
    }

    static void hold() {
        fixtures++;
    }

    static void release() {
        fixtures--;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            tickStarted = System.nanoTime();
            return;
        }
        long remaining;
        while (fixtures > 0 && (remaining = tickStarted + TICK_NANOS - System.nanoTime()) > 0) LockSupport.parkNanos(remaining);
    }
}
