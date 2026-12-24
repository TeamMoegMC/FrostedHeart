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

import com.teammoeg.frostedheart.content.climate.thermal.query.ThermalEnvironmentSample;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalLoadTelemetry;
import com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalDiagnostics;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.ChunkAccess;

final class MinecraftThermalLoadTelemetryBridge {
    private MinecraftThermalLoadTelemetryBridge() {
    }

    static void register() {
        ThermalLoadTelemetry.registerBackend(new DirectProbeProvider(), MinecraftThermalLoadTelemetryBridge::attachObserver);
    }

    private static void attachObserver(ThermalLoadTelemetry.Listener listener) {
        if (listener == null) {
            ThermalDiagnostics.observer = null;
            return;
        }
        ThermalDiagnostics.observer = new ThermalDiagnostics.Observer() {
            @Override
            public void roundFinished() {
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
            public void geometryPublished(int sectionCount, boolean coefficientOnly, long sequence, long targetTick) {
                listener.geometryPublished(sectionCount, coefficientOnly, sequence, targetTick);
            }

            @Override
            public void mixingUpdated(int bricks) {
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

    private static final class DirectProbeProvider implements ThermalLoadTelemetry.ProbeProvider {
        @Override
        public ThermalLoadTelemetry.AirReadProbe airReadProbe(ServerLevel level) {
            TiledThermalField field = MinecraftThermalInput.liveFieldForObservation(level);
            if (field == null) {
                return null;
            }
            return new DirectAirReadProbe(field);
        }

        @Override
        public ThermalLoadTelemetry.MemoryCounters memoryCounters(ServerLevel level) {
            return new ThermalLoadTelemetry.MemoryCounters(
                    MinecraftThermalInput.thermalBudgetUsedBytes(),
                    MinecraftThermalInput.thermalBudgetPeakBytes(),
                    MinecraftThermalInput.thermalBudgetLimitBytes(),
                    MinecraftThermalInput.thermalBudgetRefusals(),
                    MinecraftThermalInput.enabledPhysicalSourceCount(level),
                    MinecraftThermalInput.describeWorkerProgress(level));
        }
    }

    private static final class DirectAirReadProbe implements ThermalLoadTelemetry.AirReadProbe {
        private final TiledThermalField field;
        private final TiledThermalField.Sample sample = new TiledThermalField.Sample();

        DirectAirReadProbe(TiledThermalField field) {
            this.field = field;
        }

        @Override
        public boolean tryReadAir(double x, double y, double z, ThermalLoadTelemetry.AirSample out) {
            if (!field.sampleAir(x, y, z, sample)) {
                return false;
            }
            out.set(sample.temperatureC(), sample.sampleTick(), false);
            return true;
        }

        @Override
        public String describeAirRead(double x, double y, double z) {
            if (!field.sampleAir(x, y, z, sample)) {
                return "direct=missing";
            }
            return "direct=hit(t=" + sample.temperatureC() + ",tick=" + sample.sampleTick() + ")";
        }

        @Override
        public boolean hasSection(long sectionKey) {
            return field.hasSection(sectionKey);
        }

        @Override
        public long sectionSampleTick(long sectionKey) {
            return field.sectionSampleTick(sectionKey);
        }

        @Override
        public boolean frozen(long sectionKey) {
            return field.frozen(sectionKey);
        }

        @Override
        public boolean canAdvance(long sectionKey) {
            return field.canAdvance(sectionKey);
        }

        @Override
        public long pendingActivationTick(long sectionKey) {
            return field.pendingActivationTick(sectionKey);
        }

        @Override
        public boolean isLiveFieldPresent() {
            return true;
        }
    }
}
