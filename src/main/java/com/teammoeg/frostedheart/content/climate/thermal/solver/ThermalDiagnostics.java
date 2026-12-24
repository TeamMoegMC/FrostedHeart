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

package com.teammoeg.frostedheart.content.climate.thermal.solver;

import com.teammoeg.frostedheart.content.climate.thermal.query.ThermalEnvironmentSample;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.ChunkAccess;

/** Optional lifecycle observation. Production has no listener and creates no diagnostic snapshots. */
public final class ThermalDiagnostics {
    private ThermalDiagnostics() {
    }

    public static final boolean TRACE = Boolean.parseBoolean(System.getenv("FH_CONTINUOUS_AIR_REGION_DIAGNOSTICS"));
    public static volatile Observer observer;

    public interface Observer {
        default void roundFinished() {
        }

        default void stage(String stage, boolean entering) {
        }

        default void playerAirSampled(ServerPlayer player, ThermalEnvironmentSample sample, String source) {
        }

        default void geometryPublished(int sectionCount, boolean coefficientOnly, long sequence, long targetTick) {
        }

        default void mixingUpdated(int bricks) {
        }

        default void valueSectionsPublished(int published, int allocated) {
        }

        default void bodyTemperaturePacketEncoded(int bytes) {
        }

        default void mainTick(ServerLevel level) {
        }

        default void mainIdle(boolean idle) {
        }

        default void nativeUnload(ServerLevel level, ChunkAccess chunk) {
        }
    }
}
