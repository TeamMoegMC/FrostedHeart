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

package com.teammoeg.frostedheart.content.climate.sound;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.render.fog.ClimateWeather;
import com.teammoeg.frostedheart.content.climate.render.fog.WeatherLaw;
import com.teammoeg.frostedheart.content.climate.render.sky.LightPillarSources;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * Main-thread orchestrator for procedural spatial winter storm audio.
 * Updates ClimateWeather, probes surrounding voxel acoustics with zero allocations, publishes
 * AcousticFrame snapshots to StormOpenAlOutput, and handles nearby block changes, tag reloads,
 * and world unload cleanup.
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientWeatherSound {
    private static final double BLOCK_CHANGE_RADIUS_SQ = 36.0;
    private static final long STATS_WINDOW_NANOS = 1_000_000_000L;

    private static final StormSynthesizer SYNTHESIZER = new StormSynthesizer();
    private static final AcousticProbe PROBE = new AcousticProbe();
    private static final ClientAcousticBlockReader READER = new ClientAcousticBlockReader();
    private static final AcousticFrame LAST_PUBLISHED_FRAME = new AcousticFrame();

    private static boolean producerRegistered;
    @Nullable
    private static ClientLevel activeLevel;
    private static boolean streamWasActive;
    private static boolean hasPublishedFrame;
    private static int tickCount;
    private static int snapGeneration;
    private static boolean pendingBlockChange;
    private static boolean hasLastEye;
    private static double lastEyeX;
    private static double lastEyeY;
    private static double lastEyeZ;
    private static boolean hasLastUnderwater;
    private static boolean lastUnderwater;

    // Main-thread per-second probe telemetry
    private static long currentWindowStartNs;
    private static long currentWindowTicks;
    private static long currentWindowTotalNs;
    private static long currentWindowMaxNs;
    private static long currentWindowAllocatedBytes;
    private static long lastSecondProbeTicks;
    private static long lastSecondProbeTotalNs;
    private static long lastSecondProbeMaxNs;
    private static long lastSecondProbeAllocatedBytes;

    private ClientWeatherSound() {
    }

    /**
     * Returns whether procedural spatial winter storm audio currently owns wind playback for the given level.
     * Used to suppress legacy wind.ogg playback paths in LevelRendererMixin and FHClientEvents.
     */
    public static boolean ownsWindSound(@Nullable Level level) {
        if (level == null || level.dimension() != Level.OVERWORLD) {
            return false;
        }
        StormOpenAlOutput output = StormOpenAlOutput.INSTANCE;
        return output.isFeatureEnabled() && !output.isQuarantined();
    }

    /**
     * Notes a client-side block state change and schedules an immediate acoustic re-probe if it happened
     * near the listener. Called from LightPillarWorldChanges.onBlockChanged.
     */
    public static void onBlockChanged(ClientLevel level, BlockPos pos) {
        if (!streamWasActive || level != activeLevel || !hasLastEye) {
            return;
        }
        double dx = (pos.getX() + 0.5) - lastEyeX;
        double dy = (pos.getY() + 0.5) - lastEyeY;
        double dz = (pos.getZ() + 0.5) - lastEyeZ;
        if (dx * dx + dy * dy + dz * dz <= BLOCK_CHANGE_RADIUS_SQ) {
            pendingBlockChange = true;
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (!ownsWindSound(level)) {
            if (streamWasActive) {
                StormOpenAlOutput.INSTANCE.setStreamActive(false);
                streamWasActive = false;
            }
            if (level == null || level != activeLevel) {
                resetSessionState();
            }
            return;
        }

        if (level != activeLevel) {
            resetSessionState();
            activeLevel = level;
            snapGeneration++;
        }

        if (minecraft.isPaused()) {
            return;
        }

        Camera camera = minecraft.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) {
            return;
        }

        ensureProducerRegistered();

        if (!streamWasActive) {
            StormOpenAlOutput.INSTANCE.setStreamActive(true);
            streamWasActive = true;
        }

        // Calibration tone mode publishes its own camera/spot snapshot in StormOpenAlOutput.ClientLifecycleEvents.
        if (StormOpenAlOutput.INSTANCE.toneMode() != StormAudioProducer.CalibrationToneMode.OFF) {
            return;
        }

        ClimateWeather.update(level, 1.0F);
        WeatherLaw law = ClimateWeather.law();

        Vec3 position = camera.getPosition();
        Vector3f look = camera.getLookVector();
        Vector3f left = camera.getLeftVector();
        boolean underwater = camera.getFluidInCamera() != FogType.NONE;

        boolean underwaterChanged = hasLastUnderwater && (underwater != lastUnderwater);
        boolean forceImmediate = pendingBlockChange || underwaterChanged || !hasPublishedFrame;
        if (pendingBlockChange || underwaterChanged) {
            snapGeneration++;
        }
        pendingBlockChange = false;
        lastUnderwater = underwater;
        hasLastUnderwater = true;
        lastEyeX = position.x;
        lastEyeY = position.y;
        lastEyeZ = position.z;
        hasLastEye = true;

        double windLevel = law.windLevel();
        float windNorm = Double.isFinite(windLevel)
                ? clamp01((float) (windLevel / WeatherLaw.HIGHEST_PINNED_WIND_LEVEL))
                : 0.0F;
        double windDirection = law.windDirection();
        float windDirX = Double.isFinite(windDirection) ? (float) Math.cos(windDirection) : 1.0F;
        float windDirZ = Double.isFinite(windDirection) ? (float) Math.sin(windDirection) : 0.0F;
        float snowfallIntensity = finiteClamp01(law.snowfallIntensity());
        float stormIntensity = finiteClamp01(law.stormIntensity());
        float blowingAmount = finiteClamp01(law.blowingAmount());
        boolean coldEnoughToSnow = law.isColdEnoughToSnow();

        long allocBefore = LightPillarSources.allocatedBytes();
        long startNs = System.nanoTime();

        AcousticFrame frame = StormOpenAlOutput.INSTANCE.frameBuffer().beginWrite();
        frame.windNorm = windNorm;
        frame.windDirX = windDirX;
        frame.windDirZ = windDirZ;
        frame.snowfallIntensity = snowfallIntensity;
        frame.stormIntensity = stormIntensity;
        frame.blowingAmount = blowingAmount;
        frame.coldEnoughToSnow = coldEnoughToSnow;

        frame.eyeX = position.x;
        frame.eyeY = position.y;
        frame.eyeZ = position.z;
        frame.lookX = look.x();
        frame.lookY = look.y();
        frame.lookZ = look.z();
        frame.rightX = -left.x();
        frame.rightY = -left.y();
        frame.rightZ = -left.z();
        frame.underwater = underwater;
        frame.snapGeneration = snapGeneration;

        int eyeBlockX = Mth.floor(position.x);
        int eyeBlockZ = Mth.floor(position.z);
        READER.beginProbe(level, eyeBlockX, eyeBlockZ);
        try {
            PROBE.probe(READER, position.x, position.y, position.z,
                    windDirX, windDirZ, tickCount, forceImmediate, frame);
        } finally {
            READER.endProbe();
        }

        frame.sanitize();
        LAST_PUBLISHED_FRAME.copyFrom(frame);
        StormOpenAlOutput.INSTANCE.frameBuffer().publish();

        long elapsedNs = System.nanoTime() - startNs;
        long allocDelta = LightPillarSources.allocatedBytes() - allocBefore;
        recordProbeSample(elapsedNs, Math.max(0L, allocDelta));

        tickCount++;
        hasPublishedFrame = true;
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) {
            READER.clearStateCaches();
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            resetSessionState();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        resetSessionState();
    }

    private static void ensureProducerRegistered() {
        if (!producerRegistered) {
            StormOpenAlOutput.INSTANCE.setMainProducer(SYNTHESIZER);
            producerRegistered = true;
        }
    }

    private static void resetSessionState() {
        if (streamWasActive) {
            StormOpenAlOutput.INSTANCE.setStreamActive(false);
            streamWasActive = false;
        }
        PROBE.reset();
        LAST_PUBLISHED_FRAME.reset();
        activeLevel = null;
        hasPublishedFrame = false;
        tickCount = 0;
        pendingBlockChange = false;
        hasLastEye = false;
        hasLastUnderwater = false;
        currentWindowStartNs = 0L;
        currentWindowTicks = 0L;
        currentWindowTotalNs = 0L;
        currentWindowMaxNs = 0L;
        currentWindowAllocatedBytes = 0L;
        lastSecondProbeTicks = 0L;
        lastSecondProbeTotalNs = 0L;
        lastSecondProbeMaxNs = 0L;
        lastSecondProbeAllocatedBytes = 0L;
    }

    private static void recordProbeSample(long elapsedNs, long allocBytes) {
        long now = System.nanoTime();
        if (currentWindowStartNs == 0L) {
            currentWindowStartNs = now;
        }
        currentWindowTicks++;
        currentWindowTotalNs += elapsedNs;
        if (elapsedNs > currentWindowMaxNs) {
            currentWindowMaxNs = elapsedNs;
        }
        currentWindowAllocatedBytes += allocBytes;

        if (now - currentWindowStartNs >= STATS_WINDOW_NANOS) {
            lastSecondProbeTicks = currentWindowTicks;
            lastSecondProbeTotalNs = currentWindowTotalNs;
            lastSecondProbeMaxNs = currentWindowMaxNs;
            lastSecondProbeAllocatedBytes = currentWindowAllocatedBytes;
            currentWindowStartNs = now;
            currentWindowTicks = 0L;
            currentWindowTotalNs = 0L;
            currentWindowMaxNs = 0L;
            currentWindowAllocatedBytes = 0L;
        }
    }

    private static float finiteClamp01(double value) {
        if (!Double.isFinite(value)) {
            return 0.0F;
        }
        return clamp01((float) value);
    }

    private static float clamp01(float value) {
        if (value < 0.0F) {
            return 0.0F;
        }
        if (value > 1.0F) {
            return 1.0F;
        }
        return value;
    }

    // Main-thread telemetry getters for /weatherSound status

    public static boolean isStreamActive() {
        return streamWasActive;
    }

    public static boolean hasPublishedFrame() {
        return hasPublishedFrame;
    }

    public static AcousticFrame lastFrame() {
        return LAST_PUBLISHED_FRAME;
    }

    public static AcousticProbe probe() {
        return PROBE;
    }

    public static long lastSecondProbeTicks() {
        return lastSecondProbeTicks;
    }

    public static double lastSecondProbeAvgMicros() {
        long ticks = lastSecondProbeTicks;
        if (ticks <= 0L) {
            return 0.0;
        }
        return (lastSecondProbeTotalNs / (double) ticks) * 1.0E-3;
    }

    public static double lastSecondProbeMaxMicros() {
        return lastSecondProbeMaxNs * 1.0E-3;
    }

    public static long lastSecondProbeAllocatedBytes() {
        return lastSecondProbeAllocatedBytes;
    }
}
