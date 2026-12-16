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

import com.mojang.logging.LogUtils;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.render.sky.LightPillarSources;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngineExecutor;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCapabilities;
import org.lwjgl.openal.EXTBFormat;
import org.lwjgl.openal.EXTSourceRadius;
import org.lwjgl.openal.SOFTBformatEx;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;

/**
 * Dedicated OpenAL Soft streaming backend for procedural spatial winter storm audio.
 *
 * Uses one dedicated AL_FORMAT_BFORMAT3D_16 (ACN/SN3D, world-fixed) source plus an auxiliary
 * AL_FORMAT_MONO16 (AL_EXT_SOURCE_RADIUS, AL_ROLLOFF_FACTOR=0) spot source, with automatic
 * AL_FORMAT_STEREO16 fallback when B-Format extensions are unavailable.
 *
 * All OpenAL calls are serialized strictly on Minecraft's SoundEngineExecutor thread.
 * Synthesis runs on a backpressured daemon thread capped at 3 queued OpenAL buffers (60-90 ms).
 */
@OnlyIn(Dist.CLIENT)
public final class StormOpenAlOutput {
    public static final StormOpenAlOutput INSTANCE = new StormOpenAlOutput();

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long ACTIVE_POLL_NANOS = 12_000_000L;
    private static final long IDLE_PARK_NANOS = 50_000_000L;
    private static final long STATS_WINDOW_NANOS = 1_000_000_000L;
    private static final int MAX_CONSECUTIVE_AL_ERRORS = 3;
    private static final float MAX_SOURCE_GAIN = 2.0F;
    private static final float SPOT_POSITION_SMOOTH = 0.18F;
    private static final ByteBuffer SILENT_SPOT_PCM = ByteBuffer
            .allocateDirect(AudioRingBuffer.BLOCK_FRAMES * FoaEncoder.MONO_BYTES_PER_FRAME)
            .order(ByteOrder.LITTLE_ENDIAN);

    private final AcousticFrame.SnapshotBuffer frameBuffer = new AcousticFrame.SnapshotBuffer();
    private final AudioRingBuffer ringBuffer = new AudioRingBuffer();
    private final StormAudioProducer.CalibrationToneProducer toneProducer =
            new StormAudioProducer.CalibrationToneProducer();

    // Pre-allocated synth thread working buffers (never shared across threads)
    private final float[] synthFoaBuffer = new float[AudioRingBuffer.BLOCK_FRAMES * FoaEncoder.FOA_CHANNELS];
    private final float[] synthSpotBuffer = new float[AudioRingBuffer.BLOCK_FRAMES];
    private boolean hasPrevStereoOrientation;
    private float prevStereoLookX;
    private float prevStereoLookY;
    private float prevStereoLookZ;
    private float prevStereoRightX;
    private float prevStereoRightY;
    private float prevStereoRightZ;
    private boolean hasSmoothedSpotPosition;
    private double smoothedSpotX;
    private double smoothedSpotY;
    private double smoothedSpotZ;
    private float smoothedSpotRadius = 1.0F;

    // Pre-allocated executor tasks
    private final Runnable refillRunnable = this::refillOnExecutor;
    private final Runnable stopSourcesRunnable = this::stopSourcesOnExecutor;
    private final AtomicBoolean refillScheduled = new AtomicBoolean(false);

    @Nullable
    private volatile StormAudioProducer mainProducer;
    private volatile boolean streamActive;
    private volatile StormAudioProducer.CalibrationToneMode toneMode = StormAudioProducer.CalibrationToneMode.OFF;
    private volatile double toneSpotX;
    private volatile double toneSpotY;
    private volatile double toneSpotZ;
    private volatile float toneSpotRadius = 1.0F;

    // Lifecycle & engine references
    @Nullable
    private volatile SoundEngineExecutor boundExecutor;
    @Nullable
    private volatile Options boundOptions;
    private volatile boolean engineLoaded;
    private volatile boolean destroying;
    private volatile boolean paused;
    private volatile boolean quarantined;
    @Nullable
    private volatile String lastError;
    private volatile boolean producerResetPending;

    // OpenAL capabilities (written on SoundEngineExecutor thread during init)
    private volatile boolean hasExtBformat;
    private volatile boolean hasSoftBformatEx;
    private volatile boolean hasExtSourceRadius;
    private volatile boolean bformatSupported;
    private volatile boolean usingFoaMode;
    private volatile int alQueuedMainBuffers;
    private volatile int alQueuedSpotBuffers;
    private volatile int underrunCount;
    private volatile int openAlErrorCount;
    private volatile boolean spotCurrentlyActive;

    // OpenAL handles (owned exclusively by SoundEngineExecutor thread)
    private boolean openAlInitialized;
    private int mainSourceId;
    private int spotSourceId;
    private final int[] mainBufferIds = new int[AudioRingBuffer.SLOT_COUNT];
    private final int[] spotBufferIds = new int[AudioRingBuffer.SLOT_COUNT];
    private final int[] freeMainBuffers = new int[AudioRingBuffer.SLOT_COUNT];
    private final int[] freeSpotBuffers = new int[AudioRingBuffer.SLOT_COUNT];
    private int freeMainCount;
    private int freeSpotCount;
    private boolean activeMainSourceIsFoa = true;
    private boolean mainSourceWasPlaying;
    private boolean spotSourceWasPlaying;
    private int spotSilentTailBlocks;
    private int consecutiveAlErrors;

    // Synth daemon thread & per-second telemetry
    @Nullable
    private volatile Thread synthThread;
    private volatile long lastSecondSynthBlocks;
    private volatile long lastSecondSynthTotalNs;
    private volatile long lastSecondSynthMaxNs;
    private volatile long lastSecondSynthAllocatedBytes;
    private long currentWindowStartNs;
    private long currentWindowBlocks;
    private long currentWindowTotalNs;
    private long currentWindowMaxNs;
    private long currentWindowAllocatedBytes;

    private StormOpenAlOutput() {
    }

    /**
     * Returns the snapshot buffer used by the main thread to publish AcousticFrame updates.
     */
    public AcousticFrame.SnapshotBuffer frameBuffer() {
        return frameBuffer;
    }

    /**
     * Registers or clears the procedural storm producer (used by Stage 4 wiring).
     */
    public void setMainProducer(@Nullable StormAudioProducer producer) {
        this.mainProducer = producer;
        this.producerResetPending = true;
        unparkSynthThread();
    }

    /**
     * Enables or disables playback of the main storm producer (independent of calibration tones).
     */
    public void setStreamActive(boolean active) {
        boolean previous = this.streamActive;
        this.streamActive = active;
        if (active && !previous) {
            this.producerResetPending = true;
            unparkSynthThread();
            scheduleRefill();
        } else if (!active && previous && toneMode == StormAudioProducer.CalibrationToneMode.OFF) {
            scheduleRefill();
        }
    }

    /**
     * Sets the active spatial calibration tone mode.
     */
    public void setToneMode(StormAudioProducer.CalibrationToneMode mode) {
        StormAudioProducer.CalibrationToneMode next = mode == null
                ? StormAudioProducer.CalibrationToneMode.OFF : mode;
        this.toneMode = next;
        this.toneProducer.setMode(next);
        this.producerResetPending = true;
        if (next != StormAudioProducer.CalibrationToneMode.OFF) {
            clearQuarantine();
            unparkSynthThread();
        }
        scheduleRefill();
    }

    /**
     * Anchors the world position and source radius used by /weatherSound tone spot.
     */
    public void setToneSpotAnchor(double x, double y, double z, float radius) {
        this.toneSpotX = Double.isFinite(x) ? x : 0.0;
        this.toneSpotY = Double.isFinite(y) ? y : 0.0;
        this.toneSpotZ = Double.isFinite(z) ? z : 0.0;
        float clampedRadius = Float.isFinite(radius) ? radius : 1.0F;
        if (clampedRadius < AcousticFrame.MIN_SPOT_RADIUS) {
            clampedRadius = AcousticFrame.MIN_SPOT_RADIUS;
        } else if (clampedRadius > AcousticFrame.MAX_SPOT_RADIUS) {
            clampedRadius = AcousticFrame.MAX_SPOT_RADIUS;
        }
        this.toneSpotRadius = clampedRadius;
    }

    public StormAudioProducer.CalibrationToneMode toneMode() {
        return toneMode;
    }

    public double toneSpotX() {
        return toneSpotX;
    }

    public double toneSpotY() {
        return toneSpotY;
    }

    public double toneSpotZ() {
        return toneSpotZ;
    }

    public float toneSpotRadius() {
        return toneSpotRadius;
    }

    /**
     * Clears any previous OpenAL error quarantine and re-enables output if the SoundEngine is loaded.
     */
    public void clearQuarantine() {
        this.quarantined = false;
        this.lastError = null;
        this.consecutiveAlErrors = 0;
        if (engineLoaded) {
            unparkSynthThread();
            scheduleRefill();
        }
    }

    /**
     * Returns whether both Weather.windSounds and WeatherSound.enabled are turned on.
     */
    public boolean isFeatureEnabled() {
        if (!WeatherSoundSetting.ENABLED.cachedBoolean()) {
            return false;
        }
        try {
            return FHConfig.CLIENT.windSounds.get();
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    /**
     * Called from SoundEngineMixin_WeatherSound when SoundEngine.loadLibrary finishes with loaded == true.
     */
    public void onSoundEngineLoaded(SoundEngine engine, SoundEngineExecutor executor, Options options) {
        WeatherSoundSetting.refreshAllFromConfig();
        this.boundExecutor = executor;
        this.boundOptions = options;
        this.destroying = false;
        this.paused = false;
        this.quarantined = false;
        this.lastError = null;
        this.consecutiveAlErrors = 0;
        this.refillScheduled.set(false);
        this.ringBuffer.clear();
        this.alQueuedMainBuffers = 0;
        this.alQueuedSpotBuffers = 0;
        this.producerResetPending = true;

        ensureSynthThreadStarted();
        executor.execute(this::initOpenAlOnExecutor);
    }

    /**
     * Called from SoundEngineMixin_WeatherSound at the head of SoundEngine.destroy before library.cleanup runs.
     */
    public void onSoundEngineDestroying() {
        this.destroying = true;
        this.engineLoaded = false;
        this.refillScheduled.set(false);
        SoundEngineExecutor executor = this.boundExecutor;
        if (executor != null) {
            try {
                if (executor.isSameThread()) {
                    destroyOpenAlOnExecutor();
                } else {
                    executor.submit(this::destroyOpenAlOnExecutor).get(1L, TimeUnit.SECONDS);
                }
            } catch (Exception exception) {
                LOGGER.warn("Timed out or failed cleaning up WeatherSound OpenAL resources during destroy", exception);
            }
        }
        this.ringBuffer.clear();
        this.alQueuedMainBuffers = 0;
        this.alQueuedSpotBuffers = 0;
    }

    /**
     * Called from SoundEngineMixin_WeatherSound at the tail of SoundEngine.destroy.
     */
    public void onSoundEngineDestroyed() {
        this.destroying = false;
        this.engineLoaded = false;
        this.refillScheduled.set(false);
    }

    /**
     * Called from SoundEngineMixin_WeatherSound at the tail of SoundEngine.stopAll after executor.flush completes.
     */
    public void onSoundEngineStopAll() {
        // executor.flush() drops all queued tasks, so always clear the coalescing flag here.
        this.refillScheduled.set(false);
        this.ringBuffer.clear();
        this.alQueuedMainBuffers = 0;
        this.alQueuedSpotBuffers = 0;
        this.producerResetPending = true;
        if (!this.destroying && this.engineLoaded) {
            this.toneMode = StormAudioProducer.CalibrationToneMode.OFF;
            this.toneProducer.setMode(StormAudioProducer.CalibrationToneMode.OFF);
            SoundEngineExecutor executor = this.boundExecutor;
            if (executor != null) {
                executor.execute(this.stopSourcesRunnable);
            }
        }
    }

    /**
     * Called from SoundEngineMixin_WeatherSound when SoundEngine pauses or resumes.
     */
    public void onPausedChanged(boolean isPaused) {
        this.paused = isPaused;
        scheduleRefill();
        if (!isPaused) {
            unparkSynthThread();
        }
    }

    /**
     * Called from SoundEngineMixin_WeatherSound when any volume category slider changes.
     */
    public void onCategoryVolumeChanged(SoundSource category, float volume) {
        if (category == SoundSource.WEATHER || category == SoundSource.MASTER) {
            scheduleRefill();
        }
    }

    /**
     * Stops active calibration tones and clears state when leaving a world.
     */
    public void onWorldUnload() {
        this.toneMode = StormAudioProducer.CalibrationToneMode.OFF;
        this.toneProducer.setMode(StormAudioProducer.CalibrationToneMode.OFF);
        this.streamActive = false;
        this.frameBuffer.reset();
        this.ringBuffer.clear();
        this.producerResetPending = true;
        scheduleRefill();
    }

    private boolean isOutputWanted() {
        if (!isFeatureEnabled()) {
            return false;
        }
        if (toneMode != StormAudioProducer.CalibrationToneMode.OFF) {
            return true;
        }
        return mainProducer != null && streamActive;
    }

    private boolean shouldUseFoa() {
        return bformatSupported && !WeatherSoundSetting.FORCE_STEREO_FALLBACK.cachedBoolean();
    }

    private void ensureSynthThreadStarted() {
        if (this.synthThread != null && this.synthThread.isAlive()) {
            return;
        }
        synchronized (this) {
            if (this.synthThread != null && this.synthThread.isAlive()) {
                return;
            }
            Thread thread = new Thread(this::synthLoop, "FrostedHeart-WeatherSound-Synth");
            thread.setDaemon(true);
            thread.start();
            this.synthThread = thread;
        }
    }

    private void unparkSynthThread() {
        Thread thread = this.synthThread;
        if (thread != null) {
            LockSupport.unpark(thread);
        }
    }

    private void scheduleRefill() {
        SoundEngineExecutor executor = this.boundExecutor;
        if (executor != null && this.engineLoaded && !this.quarantined && !this.destroying) {
            if (this.refillScheduled.compareAndSet(false, true)) {
                executor.execute(this.refillRunnable);
            }
        }
    }

    private void synthLoop() {
        currentWindowStartNs = System.nanoTime();
        while (true) {
            if (!engineLoaded || quarantined || destroying || paused || !isOutputWanted()) {
                resetSynthWindowIfStale();
                LockSupport.parkNanos(IDLE_PARK_NANOS);
                continue;
            }

            int queued = alQueuedMainBuffers;
            int readable = ringBuffer.readableCount();
            boolean needBlock = (queued + readable < AudioRingBuffer.TARGET_QUEUED_BUFFERS)
                    && (readable < AudioRingBuffer.SLOT_COUNT - 1);

            if (needBlock) {
                AudioRingBuffer.Slot slot = ringBuffer.claimWriteSlot();
                if (slot != null) {
                    synthesizeOneBlock(slot);
                    ringBuffer.commitWriteSlot();
                    scheduleRefill();
                    // Re-check immediately in case startup still needs buffers queued
                    continue;
                }
            }

            // Poll OpenAL on the SoundEngineExecutor so processed buffers are unqueued independent of main thread
            scheduleRefill();
            LockSupport.parkNanos(ACTIVE_POLL_NANOS);
        }
    }

    private void synthesizeOneBlock(AudioRingBuffer.Slot slot) {
        if (producerResetPending) {
            producerResetPending = false;
            hasPrevStereoOrientation = false;
            hasSmoothedSpotPosition = false;
            toneProducer.reset();
            StormAudioProducer producer = mainProducer;
            if (producer != null) {
                producer.reset();
            }
        }

        AcousticFrame frame = frameBuffer.acquireRead();
        StormAudioProducer.CalibrationToneMode activeTone = toneMode;
        StormAudioProducer activeProducer = activeTone != StormAudioProducer.CalibrationToneMode.OFF
                ? toneProducer : mainProducer;
        boolean useFoa = shouldUseFoa();
        usingFoaMode = useFoa;

        long allocBefore = LightPillarSources.allocatedBytes();
        long startNs = System.nanoTime();

        boolean spotActive = false;
        if (activeProducer != null) {
            spotActive = activeProducer.renderBlock(frame, synthFoaBuffer, synthSpotBuffer,
                    AudioRingBuffer.BLOCK_FRAMES);
        } else {
            int sampleCount = AudioRingBuffer.BLOCK_FRAMES * FoaEncoder.FOA_CHANNELS;
            for (int i = 0; i < sampleCount; i++) {
                synthFoaBuffer[i] = 0.0F;
            }
        }

        slot.foaFormat = useFoa;
        slot.frameCount = AudioRingBuffer.BLOCK_FRAMES;
        if (useFoa) {
            hasPrevStereoOrientation = false;
            slot.mainByteCount = FoaEncoder.writeFoaPcm16(synthFoaBuffer, AudioRingBuffer.BLOCK_FRAMES, slot.mainPcm);
        } else {
            if (!hasPrevStereoOrientation) {
                prevStereoLookX = frame.lookX;
                prevStereoLookY = frame.lookY;
                prevStereoLookZ = frame.lookZ;
                prevStereoRightX = frame.rightX;
                prevStereoRightY = frame.rightY;
                prevStereoRightZ = frame.rightZ;
                hasPrevStereoOrientation = true;
            }
            slot.mainByteCount = FoaEncoder.writeStereoFromFoaPcm16(
                    synthFoaBuffer, AudioRingBuffer.BLOCK_FRAMES,
                    prevStereoLookX, prevStereoLookY, prevStereoLookZ,
                    prevStereoRightX, prevStereoRightY, prevStereoRightZ,
                    frame.lookX, frame.lookY, frame.lookZ,
                    frame.rightX, frame.rightY, frame.rightZ,
                    slot.mainPcm);
            prevStereoLookX = frame.lookX;
            prevStereoLookY = frame.lookY;
            prevStereoLookZ = frame.lookZ;
            prevStereoRightX = frame.rightX;
            prevStereoRightY = frame.rightY;
            prevStereoRightZ = frame.rightZ;
        }

        slot.spotActive = spotActive;
        if (spotActive) {
            slot.spotByteCount = FoaEncoder.writeMonoPcm16(synthSpotBuffer, AudioRingBuffer.BLOCK_FRAMES, slot.spotPcm);
            double targetX;
            double targetY;
            double targetZ;
            float targetRadius;
            boolean snapPosition;
            if (activeTone == StormAudioProducer.CalibrationToneMode.SPOT) {
                targetX = toneSpotX;
                targetY = toneSpotY;
                targetZ = toneSpotZ;
                targetRadius = toneSpotRadius;
                snapPosition = true;
            } else {
                targetX = frame.spotX;
                targetY = frame.spotY;
                targetZ = frame.spotZ;
                targetRadius = frame.spotRadius;
                snapPosition = !hasSmoothedSpotPosition;
            }
            if (snapPosition) {
                smoothedSpotX = targetX;
                smoothedSpotY = targetY;
                smoothedSpotZ = targetZ;
                smoothedSpotRadius = targetRadius;
                hasSmoothedSpotPosition = true;
            } else {
                smoothedSpotX += (targetX - smoothedSpotX) * SPOT_POSITION_SMOOTH;
                smoothedSpotY += (targetY - smoothedSpotY) * SPOT_POSITION_SMOOTH;
                smoothedSpotZ += (targetZ - smoothedSpotZ) * SPOT_POSITION_SMOOTH;
                smoothedSpotRadius += (targetRadius - smoothedSpotRadius) * SPOT_POSITION_SMOOTH;
            }
            slot.spotX = smoothedSpotX;
            slot.spotY = smoothedSpotY;
            slot.spotZ = smoothedSpotZ;
            slot.spotRadius = smoothedSpotRadius;
        } else {
            slot.spotByteCount = 0;
            hasSmoothedSpotPosition = false;
        }

        long elapsedNs = System.nanoTime() - startNs;
        long allocDelta = LightPillarSources.allocatedBytes() - allocBefore;
        recordSynthSample(elapsedNs, Math.max(0L, allocDelta));
    }

    private void recordSynthSample(long elapsedNs, long allocBytes) {
        currentWindowBlocks++;
        currentWindowTotalNs += elapsedNs;
        if (elapsedNs > currentWindowMaxNs) {
            currentWindowMaxNs = elapsedNs;
        }
        currentWindowAllocatedBytes += allocBytes;

        long now = System.nanoTime();
        if (now - currentWindowStartNs >= STATS_WINDOW_NANOS) {
            lastSecondSynthBlocks = currentWindowBlocks;
            lastSecondSynthTotalNs = currentWindowTotalNs;
            lastSecondSynthMaxNs = currentWindowMaxNs;
            lastSecondSynthAllocatedBytes = currentWindowAllocatedBytes;
            currentWindowStartNs = now;
            currentWindowBlocks = 0L;
            currentWindowTotalNs = 0L;
            currentWindowMaxNs = 0L;
            currentWindowAllocatedBytes = 0L;
        }
    }

    private void resetSynthWindowIfStale() {
        long now = System.nanoTime();
        if (now - currentWindowStartNs >= STATS_WINDOW_NANOS) {
            lastSecondSynthBlocks = currentWindowBlocks;
            lastSecondSynthTotalNs = currentWindowTotalNs;
            lastSecondSynthMaxNs = currentWindowMaxNs;
            lastSecondSynthAllocatedBytes = currentWindowAllocatedBytes;
            currentWindowStartNs = now;
            currentWindowBlocks = 0L;
            currentWindowTotalNs = 0L;
            currentWindowMaxNs = 0L;
            currentWindowAllocatedBytes = 0L;
        }
    }

    private void initOpenAlOnExecutor() {
        if (destroying) {
            return;
        }
        if (openAlInitialized) {
            destroyOpenAlOnExecutor();
        }
        try {
            if (ALC10.alcGetCurrentContext() == 0L) {
                quarantine("No current OpenAL context during init");
                return;
            }
            // Clear any stale OpenAL error from unrelated code before probing
            AL10.alGetError();

            ALCapabilities capabilities = AL.getCapabilities();
            hasExtBformat = capabilities != null && capabilities.AL_EXT_BFORMAT;
            hasSoftBformatEx = capabilities != null && AL10.alIsExtensionPresent("AL_SOFT_bformat_ex");
            hasExtSourceRadius = capabilities != null && capabilities.AL_EXT_SOURCE_RADIUS;
            bformatSupported = hasExtBformat && hasSoftBformatEx;
            activeMainSourceIsFoa = shouldUseFoa();
            usingFoaMode = activeMainSourceIsFoa;

            mainSourceId = AL10.alGenSources();
            spotSourceId = AL10.alGenSources();
            AL10.alGenBuffers(mainBufferIds);
            AL10.alGenBuffers(spotBufferIds);

            freeMainCount = AudioRingBuffer.SLOT_COUNT;
            freeSpotCount = AudioRingBuffer.SLOT_COUNT;
            for (int i = 0; i < AudioRingBuffer.SLOT_COUNT; i++) {
                freeMainBuffers[i] = mainBufferIds[i];
                freeSpotBuffers[i] = spotBufferIds[i];
            }

            configureMainSource(activeMainSourceIsFoa);
            configureSpotSource();

            int error = AL10.alGetError();
            if (error != AL10.AL_NO_ERROR) {
                destroyOpenAlOnExecutor();
                quarantine("OpenAL error during WeatherSound init: 0x" + Integer.toHexString(error));
                return;
            }

            openAlInitialized = true;
            mainSourceWasPlaying = false;
            spotSourceWasPlaying = false;
            spotSilentTailBlocks = 0;
            spotCurrentlyActive = false;
            alQueuedMainBuffers = 0;
            alQueuedSpotBuffers = 0;
            engineLoaded = true;
            LOGGER.info("WeatherSound OpenAL initialized (BFORMAT={}, BFORMAT_EX={}, SOURCE_RADIUS={}, mode={})",
                    hasExtBformat, hasSoftBformatEx, hasExtSourceRadius,
                    activeMainSourceIsFoa ? "FOA-ACN-SN3D" : "StereoFallback");
            if (isOutputWanted()) {
                unparkSynthThread();
                scheduleRefill();
            }
        } catch (Throwable throwable) {
            destroyOpenAlOnExecutor();
            quarantine("Exception initializing WeatherSound OpenAL: " + throwable.getMessage());
            LOGGER.error("Failed to initialize WeatherSound OpenAL backend", throwable);
        }
    }

    private void configureMainSource(boolean foaMode) {
        AL10.alSourcei(mainSourceId, AL10.AL_SOURCE_RELATIVE, foaMode ? AL10.AL_FALSE : AL10.AL_TRUE);
        AL10.alSource3f(mainSourceId, AL10.AL_POSITION, 0.0F, 0.0F, 0.0F);
        AL10.alSourcef(mainSourceId, AL10.AL_ROLLOFF_FACTOR, 0.0F);
        AL10.alSourcef(mainSourceId, AL10.AL_MAX_GAIN, MAX_SOURCE_GAIN);
        AL10.alSourcef(mainSourceId, AL10.AL_GAIN, 0.0F);
    }

    private void configureSpotSource() {
        AL10.alSourcei(spotSourceId, AL10.AL_SOURCE_RELATIVE, AL10.AL_FALSE);
        AL10.alSource3f(spotSourceId, AL10.AL_POSITION, 0.0F, 0.0F, 0.0F);
        AL10.alSourcef(spotSourceId, AL10.AL_ROLLOFF_FACTOR, 0.0F);
        AL10.alSourcef(spotSourceId, AL10.AL_REFERENCE_DISTANCE, 1.0F);
        AL10.alSourcef(spotSourceId, AL10.AL_MAX_GAIN, MAX_SOURCE_GAIN);
        AL10.alSourcef(spotSourceId, AL10.AL_GAIN, 0.0F);
        if (hasExtSourceRadius) {
            AL10.alSourcef(spotSourceId, EXTSourceRadius.AL_SOURCE_RADIUS, 1.0F);
        }
    }

    private void destroyOpenAlOnExecutor() {
        if (!openAlInitialized && mainSourceId == 0 && spotSourceId == 0) {
            return;
        }
        try {
            if (ALC10.alcGetCurrentContext() != 0L) {
                if (mainSourceId != 0) {
                    AL10.alSourceStop(mainSourceId);
                    unqueueAllBuffers(mainSourceId, freeMainBuffers, true);
                    AL10.alDeleteSources(mainSourceId);
                }
                if (spotSourceId != 0) {
                    AL10.alSourceStop(spotSourceId);
                    unqueueAllBuffers(spotSourceId, freeSpotBuffers, false);
                    AL10.alDeleteSources(spotSourceId);
                }
                for (int i = 0; i < AudioRingBuffer.SLOT_COUNT; i++) {
                    if (mainBufferIds[i] != 0) {
                        AL10.alDeleteBuffers(mainBufferIds[i]);
                        mainBufferIds[i] = 0;
                    }
                    if (spotBufferIds[i] != 0) {
                        AL10.alDeleteBuffers(spotBufferIds[i]);
                        spotBufferIds[i] = 0;
                    }
                }
                AL10.alGetError();
            }
        } catch (Throwable throwable) {
            LOGGER.warn("Error while destroying WeatherSound OpenAL resources", throwable);
        } finally {
            mainSourceId = 0;
            spotSourceId = 0;
            freeMainCount = 0;
            freeSpotCount = 0;
            openAlInitialized = false;
            mainSourceWasPlaying = false;
            spotSourceWasPlaying = false;
            spotSilentTailBlocks = 0;
            spotCurrentlyActive = false;
            alQueuedMainBuffers = 0;
            alQueuedSpotBuffers = 0;
        }
    }

    private void stopSourcesOnExecutor() {
        if (!openAlInitialized || ALC10.alcGetCurrentContext() == 0L) {
            return;
        }
        AL10.alSourceStop(mainSourceId);
        AL10.alSourcef(mainSourceId, AL10.AL_GAIN, 0.0F);
        unqueueAllBuffers(mainSourceId, freeMainBuffers, true);

        AL10.alSourceStop(spotSourceId);
        AL10.alSourcef(spotSourceId, AL10.AL_GAIN, 0.0F);
        unqueueAllBuffers(spotSourceId, freeSpotBuffers, false);

        mainSourceWasPlaying = false;
        spotSourceWasPlaying = false;
        spotSilentTailBlocks = 0;
        spotCurrentlyActive = false;
        alQueuedMainBuffers = 0;
        alQueuedSpotBuffers = 0;
    }

    private void refillOnExecutor() {
        refillScheduled.set(false);
        if (!engineLoaded || quarantined || destroying || !openAlInitialized) {
            return;
        }
        if (ALC10.alcGetCurrentContext() == 0L) {
            return;
        }

        // Unqueue processed buffers on both sources
        unqueueProcessedBuffers(mainSourceId, freeMainBuffers, true);
        unqueueProcessedBuffers(spotSourceId, freeSpotBuffers, false);

        if (paused) {
            AL10.alSourcef(mainSourceId, AL10.AL_GAIN, 0.0F);
            AL10.alSourcef(spotSourceId, AL10.AL_GAIN, 0.0F);
            if (AL10.alGetSourcei(mainSourceId, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING) {
                AL10.alSourcePause(mainSourceId);
            }
            if (AL10.alGetSourcei(spotSourceId, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING) {
                AL10.alSourcePause(spotSourceId);
            }
            mainSourceWasPlaying = false;
            spotSourceWasPlaying = false;
            alQueuedMainBuffers = AL10.alGetSourcei(mainSourceId, AL10.AL_BUFFERS_QUEUED);
            alQueuedSpotBuffers = AL10.alGetSourcei(spotSourceId, AL10.AL_BUFFERS_QUEUED);
            return;
        }

        if (!isOutputWanted()) {
            ringBuffer.clear();
            stopSourcesOnExecutor();
            return;
        }

        float weatherVolume = readWeatherSliderVolume();
        float mainGain = clampGain(weatherVolume * WeatherSoundSetting.MASTER_GAIN.cachedFloat());
        float spotGain = clampGain(mainGain * WeatherSoundSetting.SPOT_GAIN.cachedFloat());

        while (freeMainCount > 0 && freeSpotCount > 0) {
            AudioRingBuffer.Slot slot = ringBuffer.peekReadSlot();
            if (slot == null) {
                break;
            }

            if (slot.foaFormat != activeMainSourceIsFoa) {
                // OpenAL forbids mixing buffer formats in one source queue; flush both sources together for lockstep
                AL10.alSourceStop(mainSourceId);
                unqueueAllBuffers(mainSourceId, freeMainBuffers, true);
                AL10.alSourceStop(spotSourceId);
                unqueueAllBuffers(spotSourceId, freeSpotBuffers, false);
                activeMainSourceIsFoa = slot.foaFormat;
                configureMainSource(activeMainSourceIsFoa);
                mainSourceWasPlaying = false;
                spotSourceWasPlaying = false;
                spotSilentTailBlocks = 0;
                spotCurrentlyActive = false;
            }

            int mainBufferId = freeMainBuffers[--freeMainCount];
            if (slot.foaFormat) {
                // Mandatory order: configure ACN/SN3D layout & scaling BEFORE alBufferData
                AL11.alBufferi(mainBufferId, SOFTBformatEx.AL_AMBISONIC_LAYOUT_SOFT, SOFTBformatEx.AL_ACN_SOFT);
                AL11.alBufferi(mainBufferId, SOFTBformatEx.AL_AMBISONIC_SCALING_SOFT, SOFTBformatEx.AL_SN3D_SOFT);
                AL10.alBufferData(mainBufferId, EXTBFormat.AL_FORMAT_BFORMAT3D_16, slot.mainPcm,
                        AudioRingBuffer.SAMPLE_RATE);
            } else {
                AL10.alBufferData(mainBufferId, AL10.AL_FORMAT_STEREO16, slot.mainPcm, AudioRingBuffer.SAMPLE_RATE);
            }
            AL10.alSourceQueueBuffers(mainSourceId, mainBufferId);

            // Queue spot buffers in strict lockstep with main buffers so spot never starves at 1 queued buffer
            int spotBufferId = freeSpotBuffers[--freeSpotCount];
            if (slot.spotActive) {
                AL10.alBufferData(spotBufferId, AL10.AL_FORMAT_MONO16, slot.spotPcm, AudioRingBuffer.SAMPLE_RATE);
                AL10.alSource3f(spotSourceId, AL10.AL_POSITION,
                        (float) slot.spotX, (float) slot.spotY, (float) slot.spotZ);
                if (hasExtSourceRadius) {
                    AL10.alSourcef(spotSourceId, EXTSourceRadius.AL_SOURCE_RADIUS, slot.spotRadius);
                }
                spotCurrentlyActive = true;
                spotSilentTailBlocks = 0;
            } else {
                SILENT_SPOT_PCM.clear();
                AL10.alBufferData(spotBufferId, AL10.AL_FORMAT_MONO16, SILENT_SPOT_PCM, AudioRingBuffer.SAMPLE_RATE);
                if (spotCurrentlyActive) {
                    spotSilentTailBlocks++;
                    if (spotSilentTailBlocks >= AudioRingBuffer.TARGET_QUEUED_BUFFERS) {
                        spotCurrentlyActive = false;
                    }
                }
            }
            AL10.alSourceQueueBuffers(spotSourceId, spotBufferId);

            ringBuffer.releaseReadSlot();
        }

        // Apply gains (Weather slider only; Minecraft listener.setGain already applies Master)
        AL10.alSourcef(mainSourceId, AL10.AL_GAIN, mainGain);
        AL10.alSourcef(spotSourceId, AL10.AL_GAIN, spotCurrentlyActive ? spotGain : 0.0F);

        int mainQueued = AL10.alGetSourcei(mainSourceId, AL10.AL_BUFFERS_QUEUED);
        int spotQueued = AL10.alGetSourcei(spotSourceId, AL10.AL_BUFFERS_QUEUED);
        alQueuedMainBuffers = mainQueued;
        alQueuedSpotBuffers = spotQueued;

        // Stall recovery via AL_SOURCE_STATE
        if (mainQueued > 0) {
            int mainState = AL10.alGetSourcei(mainSourceId, AL10.AL_SOURCE_STATE);
            if (mainState != AL10.AL_PLAYING) {
                if (mainSourceWasPlaying && mainState == AL10.AL_STOPPED) {
                    underrunCount++;
                }
                AL10.alSourcePlay(mainSourceId);
            }
            mainSourceWasPlaying = true;
        }

        if (spotQueued > 0) {
            int spotState = AL10.alGetSourcei(spotSourceId, AL10.AL_SOURCE_STATE);
            if (spotState != AL10.AL_PLAYING) {
                if (spotSourceWasPlaying && spotState == AL10.AL_STOPPED) {
                    underrunCount++;
                }
                AL10.alSourcePlay(spotSourceId);
            }
            spotSourceWasPlaying = true;
        }

        int error = AL10.alGetError();
        if (error != AL10.AL_NO_ERROR) {
            openAlErrorCount++;
            consecutiveAlErrors++;
            lastError = "OpenAL error 0x" + Integer.toHexString(error);
            LOGGER.warn("WeatherSound OpenAL error during refill: 0x{}", Integer.toHexString(error));
            if (consecutiveAlErrors >= MAX_CONSECUTIVE_AL_ERRORS) {
                stopSourcesOnExecutor();
                quarantine("Repeated OpenAL errors: 0x" + Integer.toHexString(error));
                return;
            }
        } else {
            consecutiveAlErrors = 0;
        }

        if (mainQueued < AudioRingBuffer.TARGET_QUEUED_BUFFERS) {
            unparkSynthThread();
        }
    }

    private void unqueueProcessedBuffers(int sourceId, int[] freeStack, boolean isMain) {
        int processed = AL10.alGetSourcei(sourceId, AL10.AL_BUFFERS_PROCESSED);
        for (int i = 0; i < processed; i++) {
            int bufferId = AL10.alSourceUnqueueBuffers(sourceId);
            if (bufferId != 0) {
                pushFreeBuffer(freeStack, bufferId, isMain);
            }
        }
    }

    private void unqueueAllBuffers(int sourceId, int[] freeStack, boolean isMain) {
        int queued = AL10.alGetSourcei(sourceId, AL10.AL_BUFFERS_QUEUED);
        for (int i = 0; i < queued; i++) {
            int bufferId = AL10.alSourceUnqueueBuffers(sourceId);
            if (bufferId != 0) {
                pushFreeBuffer(freeStack, bufferId, isMain);
            }
        }
    }

    private void pushFreeBuffer(int[] freeStack, int bufferId, boolean isMain) {
        if (isMain) {
            if (freeMainCount < freeStack.length) {
                freeStack[freeMainCount++] = bufferId;
            }
        } else {
            if (freeSpotCount < freeStack.length) {
                freeStack[freeSpotCount++] = bufferId;
            }
        }
    }

    private float readWeatherSliderVolume() {
        Options options = this.boundOptions;
        if (options == null) {
            return 1.0F;
        }
        return options.getSoundSourceVolume(SoundSource.WEATHER);
    }

    private static float clampGain(float gain) {
        if (!Float.isFinite(gain) || gain < 0.0F) {
            return 0.0F;
        }
        if (gain > MAX_SOURCE_GAIN) {
            return MAX_SOURCE_GAIN;
        }
        return gain;
    }

    private void quarantine(String reason) {
        this.quarantined = true;
        this.lastError = reason;
        LOGGER.error("WeatherSound output quarantined: {}", reason);
    }

    // Telemetry getters for /weatherSound status

    public boolean isEngineLoaded() {
        return engineLoaded;
    }

    public boolean isPaused() {
        return paused;
    }

    public boolean isQuarantined() {
        return quarantined;
    }

    @Nullable
    public String lastError() {
        return lastError;
    }

    public boolean hasExtBformat() {
        return hasExtBformat;
    }

    public boolean hasSoftBformatEx() {
        return hasSoftBformatEx;
    }

    public boolean hasExtSourceRadius() {
        return hasExtSourceRadius;
    }

    public boolean isUsingFoaMode() {
        return usingFoaMode;
    }

    public boolean isSpotCurrentlyActive() {
        return spotCurrentlyActive;
    }

    public int queuedMainBuffers() {
        return alQueuedMainBuffers;
    }

    public int queuedSpotBuffers() {
        return alQueuedSpotBuffers;
    }

    public int underrunCount() {
        return underrunCount;
    }

    public int openAlErrorCount() {
        return openAlErrorCount;
    }

    public long lastSecondSynthBlocks() {
        return lastSecondSynthBlocks;
    }

    public double lastSecondSynthAvgMillis() {
        long blocks = lastSecondSynthBlocks;
        if (blocks <= 0L) {
            return 0.0;
        }
        return (lastSecondSynthTotalNs / (double) blocks) * 1.0E-6;
    }

    public double lastSecondSynthMaxMillis() {
        return lastSecondSynthMaxNs * 1.0E-6;
    }

    public long lastSecondSynthAllocatedBytes() {
        return lastSecondSynthAllocatedBytes;
    }

    /**
     * Publishes camera orientation to AcousticFrame while calibration tones are active (for stereo fallback
     * rotation) and stops calibration tones cleanly on world unload or disconnect.
     */
    @Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class ClientLifecycleEvents {
        private ClientLifecycleEvents() {
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            if (INSTANCE.toneMode == StormAudioProducer.CalibrationToneMode.OFF) {
                return;
            }
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null) {
                INSTANCE.onWorldUnload();
                return;
            }
            Camera camera = minecraft.gameRenderer.getMainCamera();
            if (!camera.isInitialized()) {
                return;
            }
            AcousticFrame frame = INSTANCE.frameBuffer.beginWrite();
            Vec3 position = camera.getPosition();
            Vector3f look = camera.getLookVector();
            Vector3f left = camera.getLeftVector();
            frame.eyeX = position.x;
            frame.eyeY = position.y;
            frame.eyeZ = position.z;
            frame.lookX = look.x();
            frame.lookY = look.y();
            frame.lookZ = look.z();
            frame.rightX = -left.x();
            frame.rightY = -left.y();
            frame.rightZ = -left.z();
            if (INSTANCE.toneMode == StormAudioProducer.CalibrationToneMode.SPOT) {
                frame.spotWeight = 1.0F;
                frame.spotX = INSTANCE.toneSpotX;
                frame.spotY = INSTANCE.toneSpotY;
                frame.spotZ = INSTANCE.toneSpotZ;
                frame.spotRadius = INSTANCE.toneSpotRadius;
            } else {
                frame.spotWeight = 0.0F;
            }
            INSTANCE.frameBuffer.publish();
        }

        @SubscribeEvent
        public static void onLevelUnload(LevelEvent.Unload event) {
            if (event.getLevel().isClientSide()) {
                INSTANCE.onWorldUnload();
            }
        }

        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            INSTANCE.onWorldUnload();
        }
    }
}
