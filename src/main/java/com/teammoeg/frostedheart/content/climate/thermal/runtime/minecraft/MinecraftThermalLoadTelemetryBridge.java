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

import com.teammoeg.frostedheart.content.climate.thermal.query.QueryPublication;
import com.teammoeg.frostedheart.content.climate.thermal.query.ThermalEnvironmentSample;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalLoadTelemetry;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.engine.ThermalDimensionEngine;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.message.ThermalInputBatch;
import com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalDiagnostics;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.topology.RegionalContinuationBoundary;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.ChunkAccess;

final class MinecraftThermalLoadTelemetryBridge {
    private MinecraftThermalLoadTelemetryBridge() {
    }

    static void register() {
        ThermalLoadTelemetry.registerBackend(new LegacyProbeProvider(), MinecraftThermalLoadTelemetryBridge::attachObserver);
    }

    private static void attachObserver(ThermalLoadTelemetry.Listener listener) {
        if (listener == null) {
            ThermalDiagnostics.observer = null;
            return;
        }
        ThermalDiagnostics.observer = new ThermalDiagnostics.Observer() {
            @Override
            public void fixedRoundFinished(ThermalDimensionEngine engine) {
                listener.roundFinished();
            }

            @Override
            public void stage(String stage, boolean entering) {
                listener.stage(stage, entering);
            }

            @Override
            public void playerAirSampled(ServerPlayer player, ThermalEnvironmentSample sample, String source) {
                listener.playerAirSampled(
                        player,
                        sample.airTemperatureC(),
                        sample.airSampleTick(),
                        sample.airMinimumQuality(),
                        source);
            }

            @Override
            public void geometry(
                    Object task,
                    ThermalInputBatch input,
                    RegionalContinuationBoundary boundary,
                    String stage,
                    boolean completed) {
                if (!"PUBLISHED".equals(stage)) {
                    return;
                }
                boolean coefficientOnly = !RegionalContinuationBoundary.hasStructuralInput(input)
                        && input.environmentUpdates().length == 0;
                listener.geometryPublished(
                        boundary.sectionCount(),
                        coefficientOnly,
                        input.sequence(),
                        input.targetTick());
            }

            @Override
            public void mixingUpdated(ThermalInputBatch input, int bricks) {
                listener.mixingUpdated(bricks);
            }

            @Override
            public void valueSectionsPublished(int published, int allocated) {
                listener.valueSectionsPublished(published, allocated);
            }

            @Override
            public void bodyTemperaturePacketEncoded(int bytes) {
                listener.bodyTemperaturePacketEncoded(bytes);
            }

            @Override
            public void nativeUnload(ServerLevel level, ChunkAccess chunk) {
                listener.nativeUnload(level, chunk);
            }
        };
    }

    private static final class LegacyProbeProvider implements ThermalLoadTelemetry.ProbeProvider {
        @Override
        public ThermalLoadTelemetry.AirReadProbe airReadProbe(ServerLevel level) {
            QueryPublication publication = MinecraftThermalInput.queryPublicationForObservation(level);
            if (publication == null) {
                return null;
            }
            return new LegacyAirReadProbe(publication);
        }

        @Override
        public ThermalLoadTelemetry.MemoryCounters memoryCounters(ServerLevel level) {
            return new ThermalLoadTelemetry.MemoryCounters(
                    MinecraftThermalInput.thermalBudgetUsedBytes(),
                    MinecraftThermalInput.thermalBudgetPeakBytes(),
                    MinecraftThermalInput.thermalBudgetLimitBytes(),
                    MinecraftThermalInput.thermalBudgetRefusals(),
                    MinecraftThermalInput.enabledPhysicalSourceCount(level),
                    MinecraftThermalInput.observedMainWaits(level));
        }
    }

    private static final class LegacyAirReadProbe implements ThermalLoadTelemetry.AirReadProbe {
        private final QueryPublication publication;
        private final QueryPublication.MutableSample scratch = new QueryPublication.MutableSample();

        private LegacyAirReadProbe(QueryPublication publication) {
            this.publication = publication;
        }

        @Override
        public boolean tryReadAir(double x, double y, double z, ThermalLoadTelemetry.AirSample out) {
            if (!publication.tryReadAir(x, y, z, scratch)) {
                return false;
            }
            out.set(scratch.temperatureC(), scratch.sampleTick(), scratch.minimumQuality());
            return true;
        }

        @Override
        public String describeAirRead(double x, double y, double z) {
            return publication.describeAirRead(x, y, z);
        }

        @Override
        public boolean hasSection(long sectionKey) {
            return publication.hasFixedSection(sectionKey);
        }

        @Override
        public long sectionSampleTick(long sectionKey) {
            TiledThermalField field = publication.fixedState();
            if (field == null) {
                return -1L;
            }
            synchronized (field) {
                return field.sectionSampleTick(sectionKey);
            }
        }

        @Override
        public boolean frozen(long sectionKey) {
            TiledThermalField field = publication.fixedState();
            if (field == null) {
                return false;
            }
            synchronized (field) {
                return field.frozen(sectionKey);
            }
        }

        @Override
        public boolean canAdvance(long sectionKey) {
            TiledThermalField field = publication.fixedState();
            if (field == null) {
                return false;
            }
            synchronized (field) {
                return field.canAdvance(sectionKey);
            }
        }

        @Override
        public long pendingActivationTick(long sectionKey) {
            TiledThermalField field = publication.fixedState();
            if (field == null) {
                return -1L;
            }
            synchronized (field) {
                return field.pendingActivationTick(sectionKey);
            }
        }

        @Override
        public boolean isLiveFieldPresent() {
            return publication.fixedState() != null;
        }
    }
}
