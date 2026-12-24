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
package com.teammoeg.frostedheart.content.climate.thermal.runtime;

import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.ChunkAccess;

public final class ThermalLoadTelemetry {
    private ThermalLoadTelemetry() {
    }

    public static volatile Listener listener;
    private static volatile ProbeProvider probeProvider;
    private static volatile Consumer<Listener> listenerBridge;

    public interface Listener {
        default void roundFinished() {
        }

        default void stage(String stage, boolean entering) {
        }

        default void playerAirSampled(
                ServerPlayer player,
                double temperatureC,
                long sampleTick,
                boolean minimumQuality,
                String source) {
        }

        default void geometryPublished(
                int boundarySections,
                boolean coefficientOnly,
                long sequence,
                long targetTick) {
        }

        default void mixingUpdated(int bricks) {
        }

        default void valueSectionsPublished(int published, int allocated) {
        }

        default void bodyTemperaturePacketEncoded(int bytes) {
        }

        default void nativeUnload(ServerLevel level, ChunkAccess chunk) {
        }
    }

    public static final class AirSample {
        private double temperatureC;
        private long sampleTick;
        private boolean minimumQuality;

        public void set(double temperatureC, long sampleTick, boolean minimumQuality) {
            this.temperatureC = temperatureC;
            this.sampleTick = sampleTick;
            this.minimumQuality = minimumQuality;
        }

        public double temperatureC() {
            return temperatureC;
        }

        public long sampleTick() {
            return sampleTick;
        }

        public boolean minimumQuality() {
            return minimumQuality;
        }
    }

    public interface AirReadProbe {
        boolean tryReadAir(double x, double y, double z, AirSample out);

        String describeAirRead(double x, double y, double z);

        boolean hasSection(long sectionKey);

        long sectionSampleTick(long sectionKey);

        boolean frozen(long sectionKey);

        boolean canAdvance(long sectionKey);

        long pendingActivationTick(long sectionKey);

        boolean isLiveFieldPresent();
    }

    public record MemoryCounters(
            long usedBytes,
            long peakBytes,
            long limitBytes,
            long admissionRefusals,
            int enabledPhysicalSources,
            String saveAndUnloadSummary) {
        public static final MemoryCounters EMPTY = new MemoryCounters(0L, 0L, 0L, 0L, 0, "");
    }

    public interface ProbeProvider {
        AirReadProbe airReadProbe(ServerLevel level);

        MemoryCounters memoryCounters(ServerLevel level);
    }

    public static void registerBackend(ProbeProvider provider, Consumer<Listener> bridge) {
        probeProvider = provider;
        listenerBridge = bridge;
        Listener current = listener;
        if (bridge != null && current != null) {
            bridge.accept(current);
        }
    }

    public static void installListener(Listener newListener) {
        listener = newListener;
        Consumer<Listener> bridge = listenerBridge;
        if (bridge != null) {
            bridge.accept(newListener);
        }
    }

    public static AirReadProbe airReadProbe(ServerLevel level) {
        ProbeProvider provider = probeProvider;
        if (provider == null) {
            return null;
        }
        return provider.airReadProbe(level);
    }

    public static MemoryCounters memoryCounters(ServerLevel level) {
        ProbeProvider provider = probeProvider;
        if (provider == null) {
            return MemoryCounters.EMPTY;
        }
        return provider.memoryCounters(level);
    }
}
