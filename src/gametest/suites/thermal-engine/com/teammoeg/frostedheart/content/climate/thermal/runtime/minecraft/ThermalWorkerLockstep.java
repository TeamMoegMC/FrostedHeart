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
 */

package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.teammoeg.frostedheart.FHMain;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Lets a running thermal step finish before the next GameTest tick starts.
 *
 * <p>The GameTest server does not sleep between ticks, so a step that fits into one 50 ms tick of a real server
 * would otherwise overlap a varying number of test ticks. Start the server with
 * {@code -Dfrostedheart.gametest.freeRunningWorker=true} to test with overlapping steps.
 */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class ThermalWorkerLockstep {
    private static final boolean FREE_RUNNING_WORKER = Boolean.getBoolean("frostedheart.gametest.freeRunningWorker");
    private static final long MAXIMUM_WAIT_NANOS = TimeUnit.SECONDS.toNanos(10L);
    private static final long PARK_NANOS = TimeUnit.MICROSECONDS.toNanos(20L);

    private ThermalWorkerLockstep() {
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || FREE_RUNNING_WORKER) {
            return;
        }
        long deadline = System.nanoTime() + MAXIMUM_WAIT_NANOS;
        for (ServerLevel level : event.getServer().getAllLevels()) {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            while (input != null && input.workerRunningForTest() && System.nanoTime() < deadline) {
                LockSupport.parkNanos(PARK_NANOS);
            }
        }
    }
}
