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

import com.sun.management.ThreadMXBean;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashSet;
import java.util.Set;

/**
 * Stage 1 plumbing GameTests for procedural spatial weather audio:
 * FoaEncoder axis polarity and stereo fallback, PCM16 clamping/sanitization, AudioRingBuffer SPSC wraparound,
 * AcousticFrame sanitization and triple-buffer snapshot handoff, CalibrationToneProducer modes and zero-alloc gate,
 * and WeatherSoundSetting defaults and bounds.
 */
@GameTestHolder("frostedheart_weather_sound")
@PrefixGameTestTemplate(false)
public final class WeatherSoundPlumbingGameTests {
    private static final float FLOAT_TOLERANCE = 1.0E-5F;
    private static final ThreadMXBean ALLOCATION_COUNTER = findAllocationCounter();

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void foaEncoderCardinalDirectionsAndPolarity(GameTestHelper helper) {
        float[] foa = new float[FoaEncoder.FOA_CHANNELS];

        // North (0, 0, -1) -> [W=1, Y=0, Z=0, X=+1]
        checkCardinalEncoding(helper, "north", 0.0F, 0.0F, -1.0F, AcousticFrame.FACE_NORTH,
                1.0F, 0.0F, 0.0F, 1.0F, foa);
        // South (0, 0, +1) -> [W=1, Y=0, Z=0, X=-1]
        checkCardinalEncoding(helper, "south", 0.0F, 0.0F, 1.0F, AcousticFrame.FACE_SOUTH,
                1.0F, 0.0F, 0.0F, -1.0F, foa);
        // West (-1, 0, 0) -> [W=1, Y=+1, Z=0, X=0]
        checkCardinalEncoding(helper, "west", -1.0F, 0.0F, 0.0F, AcousticFrame.FACE_WEST,
                1.0F, 1.0F, 0.0F, 0.0F, foa);
        // East (+1, 0, 0) -> [W=1, Y=-1, Z=0, X=0]
        checkCardinalEncoding(helper, "east", 1.0F, 0.0F, 0.0F, AcousticFrame.FACE_EAST,
                1.0F, -1.0F, 0.0F, 0.0F, foa);
        // Up (0, +1, 0) -> [W=1, Y=0, Z=+1, X=0]
        checkCardinalEncoding(helper, "up", 0.0F, 1.0F, 0.0F, AcousticFrame.FACE_UP,
                1.0F, 0.0F, 1.0F, 0.0F, foa);
        // Down (0, -1, 0) -> [W=1, Y=0, Z=-1, X=0]
        checkCardinalEncoding(helper, "down", 0.0F, -1.0F, 0.0F, AcousticFrame.FACE_DOWN,
                1.0F, 0.0F, -1.0F, 0.0F, foa);

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void foaEncoderStereoFallbackRotation(GameTestHelper helper) {
        // Sound arriving from North (0, 0, -1) => ACN/SN3D [1, 0, 0, +1]
        float w = 1.0F;
        float y = 0.0F;
        float z = 0.0F;
        float x = 1.0F;
        float[] stereo = new float[2];

        // Facing North: front center (L == R == 0.75)
        FoaEncoder.decodeStereo(w, y, z, x, 0.0F, 0.0F, -1.0F, 1.0F, 0.0F, 0.0F, stereo, 0);
        checkNear(helper, "facing north left", stereo[0], 0.75F, FLOAT_TOLERANCE);
        checkNear(helper, "facing north right", stereo[1], 0.75F, FLOAT_TOLERANCE);

        // Facing East (+X): North is directly to the left (L >> R)
        FoaEncoder.decodeStereo(w, y, z, x, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, stereo, 0);
        helper.assertTrue(stereo[0] > 0.9F && stereo[1] < 0.1F,
                "expected north source panned left when facing east, got L=" + stereo[0] + " R=" + stereo[1]);

        // Facing West (-X): North is directly to the right (R >> L)
        FoaEncoder.decodeStereo(w, y, z, x, -1.0F, 0.0F, 0.0F, 0.0F, 0.0F, -1.0F, stereo, 0);
        helper.assertTrue(stereo[1] > 0.9F && stereo[0] < 0.1F,
                "expected north source panned right when facing west, got L=" + stereo[0] + " R=" + stereo[1]);

        // Facing South (+Z): North is directly behind (L == R == 0.25, quieter than front)
        FoaEncoder.decodeStereo(w, y, z, x, 0.0F, 0.0F, 1.0F, -1.0F, 0.0F, 0.0F, stereo, 0);
        checkNear(helper, "facing south left", stereo[0], 0.25F, FLOAT_TOLERANCE);
        checkNear(helper, "facing south right", stereo[1], 0.25F, FLOAT_TOLERANCE);

        // Verify per-sample orientation ramping stays continuous across a 90-degree head turn
        int frames = AudioRingBuffer.BLOCK_FRAMES;
        float[] constantNorth = new float[frames * FoaEncoder.FOA_CHANNELS];
        for (int i = 0; i < frames; i++) {
            int base = i * FoaEncoder.FOA_CHANNELS;
            constantNorth[base + FoaEncoder.CHANNEL_W] = 0.5F;
            constantNorth[base + FoaEncoder.CHANNEL_X] = 0.5F;
        }
        ByteBuffer stereoBuf = ByteBuffer.allocateDirect(frames * FoaEncoder.STEREO_BYTES_PER_FRAME)
                .order(ByteOrder.LITTLE_ENDIAN);
        FoaEncoder.writeStereoFromFoaPcm16(constantNorth, frames,
                0.0F, 0.0F, -1.0F, 1.0F, 0.0F, 0.0F,
                1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F,
                stereoBuf);
        int maxStep = 0;
        short prevLeft = stereoBuf.getShort(0);
        short prevRight = stereoBuf.getShort(2);
        for (int i = 1; i < frames; i++) {
            short curLeft = stereoBuf.getShort(i * 4);
            short curRight = stereoBuf.getShort(i * 4 + 2);
            int stepL = Math.abs(curLeft - prevLeft);
            int stepR = Math.abs(curRight - prevRight);
            if (stepL > maxStep) {
                maxStep = stepL;
            }
            if (stepR > maxStep) {
                maxStep = stepR;
            }
            prevLeft = curLeft;
            prevRight = curRight;
        }
        helper.assertTrue(maxStep <= 32, "expected click-free stereo orientation ramp, max sample step=" + maxStep);

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void foaEncoderPcm16ClampingAndSanitization(GameTestHelper helper) {
        helper.assertTrue(FoaEncoder.floatToPcm16(0.0F) == 0, "0.0 must encode to 0");
        helper.assertTrue(FoaEncoder.floatToPcm16(1.0F) == 32767, "1.0 must encode to 32767");
        helper.assertTrue(FoaEncoder.floatToPcm16(-1.0F) == -32767, "-1.0 must encode to -32767");
        helper.assertTrue(FoaEncoder.floatToPcm16(2.5F) == 32767, "overflow must clamp to 32767");
        helper.assertTrue(FoaEncoder.floatToPcm16(-3.0F) == -32767, "underflow must clamp to -32767");
        helper.assertTrue(FoaEncoder.floatToPcm16(Float.NaN) == 0, "NaN must sanitize to 0");
        helper.assertTrue(FoaEncoder.floatToPcm16(Float.POSITIVE_INFINITY) == 0, "+Inf must sanitize to 0");
        helper.assertTrue(FoaEncoder.floatToPcm16(Float.NEGATIVE_INFINITY) == 0, "-Inf must sanitize to 0");

        float[] foa = {0.5F, -0.5F, Float.NaN, 1.0F, -1.0F, 0.0F, 0.25F, -0.25F};
        ByteBuffer buf = ByteBuffer.allocateDirect(64).order(ByteOrder.LITTLE_ENDIAN);
        int foaBytes = FoaEncoder.writeFoaPcm16(foa, 2, buf);
        helper.assertTrue(foaBytes == 16 && buf.remaining() == 16, "2 FOA frames must write 16 bytes");
        helper.assertTrue(buf.getShort(4) == 0, "NaN sample in FOA buffer must pack as 0");
        helper.assertTrue(buf.getShort(6) == 32767, "1.0 sample in FOA buffer must pack as 32767");

        int stereoBytes = FoaEncoder.writeStereoFromFoaPcm16(foa, 2, 0.0F, 0.0F, -1.0F, 1.0F, 0.0F, 0.0F, buf);
        helper.assertTrue(stereoBytes == 8 && buf.remaining() == 8, "2 stereo frames must write 8 bytes");

        float[] mono = {0.5F, -1.5F, Float.POSITIVE_INFINITY};
        int monoBytes = FoaEncoder.writeMonoPcm16(mono, 3, buf);
        helper.assertTrue(monoBytes == 6 && buf.remaining() == 6, "3 mono frames must write 6 bytes");
        helper.assertTrue(buf.getShort(2) == -32767, "-1.5 mono sample must clamp to -32767");
        helper.assertTrue(buf.getShort(4) == 0, "+Inf mono sample must sanitize to 0");

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void audioRingBufferSpscWraparoundAndBackpressure(GameTestHelper helper) {
        AudioRingBuffer ring = new AudioRingBuffer();
        helper.assertTrue(ring.isEmpty() && ring.readableCount() == 0
                && ring.writableCount() == AudioRingBuffer.SLOT_COUNT, "fresh ring must be empty");
        helper.assertTrue(ring.peekReadSlot() == null, "empty ring peek must return null");

        for (int i = 0; i < AudioRingBuffer.SLOT_COUNT; i++) {
            AudioRingBuffer.Slot slot = ring.claimWriteSlot();
            helper.assertTrue(slot != null, "claimWriteSlot must succeed for slot " + i);
            slot.frameCount = 100 + i;
            ring.commitWriteSlot();
        }
        helper.assertTrue(ring.isFull() && ring.readableCount() == AudioRingBuffer.SLOT_COUNT
                && ring.writableCount() == 0, "ring must be full after SLOT_COUNT commits");
        helper.assertTrue(ring.claimWriteSlot() == null, "full ring claimWriteSlot must return null");

        for (int i = 0; i < AudioRingBuffer.SLOT_COUNT; i++) {
            AudioRingBuffer.Slot slot = ring.peekReadSlot();
            helper.assertTrue(slot != null && slot.frameCount == 100 + i, "FIFO order mismatch at " + i);
            ring.releaseReadSlot();
        }
        helper.assertTrue(ring.isEmpty(), "ring must be empty after draining all slots");

        // Warmup wraparound
        for (int i = 0; i < 16; i++) {
            AudioRingBuffer.Slot w = ring.claimWriteSlot();
            w.frameCount = i;
            ring.commitWriteSlot();
            AudioRingBuffer.Slot r = ring.peekReadSlot();
            helper.assertTrue(r != null && r.frameCount == i, "wraparound mismatch at " + i);
            ring.releaseReadSlot();
        }

        long allocBefore = allocatedBytes();
        for (int i = 0; i < 100; i++) {
            AudioRingBuffer.Slot w = ring.claimWriteSlot();
            if (w == null) {
                helper.fail("expected free slot at iteration " + i);
                return;
            }
            w.frameCount = i;
            ring.commitWriteSlot();
            AudioRingBuffer.Slot r = ring.peekReadSlot();
            if (r == null || r.frameCount != i) {
                helper.fail("unexpected read value at iteration " + i);
                return;
            }
            ring.releaseReadSlot();
        }
        long allocDelta = allocatedBytes() - allocBefore;
        if (ALLOCATION_COUNTER != null) {
            helper.assertTrue(allocDelta == 0L, "AudioRingBuffer steady-state allocated " + allocDelta + " bytes");
        }

        // Verify clear drops unread items cleanly
        AudioRingBuffer.Slot s = ring.claimWriteSlot();
        helper.assertTrue(s != null, "claim before clear must succeed");
        ring.commitWriteSlot();
        helper.assertTrue(ring.readableCount() == 1, "expected 1 unread slot before clear");
        ring.clear();
        helper.assertTrue(ring.isEmpty() && ring.peekReadSlot() == null, "clear must discard unread slots");

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void acousticFrameSanitizationAndSnapshotBuffer(GameTestHelper helper) {
        AcousticFrame frame = new AcousticFrame();
        frame.windNorm = Float.NaN;
        frame.windDirX = 0.0F;
        frame.windDirZ = 0.0F;
        frame.snowfallIntensity = 2.5F;
        frame.stormIntensity = -0.5F;
        frame.blowingAmount = Float.POSITIVE_INFINITY;
        frame.eyeX = Double.NaN;
        frame.lookX = 0.0F;
        frame.lookY = 0.0F;
        frame.lookZ = 0.0F;
        frame.octLow[0] = 3.0F;
        frame.octMid[1] = -1.0F;
        frame.octHigh[2] = Float.NaN;
        frame.portalCutoffHz = 10.0F;
        frame.meanFreePath = 999.0F;
        frame.meanAbsorption = 0.0F;
        frame.spotWeight = 0.0F;
        frame.spotMid = 0.8F;
        frame.spotHigh = 0.8F;
        frame.spotHiss = 0.8F;
        frame.spotRadius = 0.1F;

        frame.sanitize();

        checkNear(helper, "windNorm sanitized", frame.windNorm, 0.0F, FLOAT_TOLERANCE);
        checkNear(helper, "windDir length", frame.windDirX * frame.windDirX + frame.windDirZ * frame.windDirZ,
                1.0F, FLOAT_TOLERANCE);
        checkNear(helper, "snowfall clamped", frame.snowfallIntensity, 1.0F, FLOAT_TOLERANCE);
        checkNear(helper, "storm clamped", frame.stormIntensity, 0.0F, FLOAT_TOLERANCE);
        checkNear(helper, "blowing sanitized", frame.blowingAmount, 0.0F, FLOAT_TOLERANCE);
        helper.assertTrue(Double.isFinite(frame.eyeX), "eyeX must be finite");
        checkNear(helper, "look length",
                frame.lookX * frame.lookX + frame.lookY * frame.lookY + frame.lookZ * frame.lookZ,
                1.0F, FLOAT_TOLERANCE);
        checkNear(helper, "octLow clamped", frame.octLow[0], 1.0F, FLOAT_TOLERANCE);
        checkNear(helper, "octMid clamped", frame.octMid[1], 0.0F, FLOAT_TOLERANCE);
        checkNear(helper, "octHigh sanitized", frame.octHigh[2], 0.0F, FLOAT_TOLERANCE);
        checkNear(helper, "portalCutoffHz clamped", frame.portalCutoffHz, AcousticFrame.MIN_PORTAL_CUTOFF_HZ,
                FLOAT_TOLERANCE);
        checkNear(helper, "meanFreePath clamped", frame.meanFreePath, AcousticFrame.MAX_MEAN_FREE_PATH,
                FLOAT_TOLERANCE);
        checkNear(helper, "meanAbsorption clamped", frame.meanAbsorption, AcousticFrame.MIN_MEAN_ABSORPTION,
                FLOAT_TOLERANCE);
        checkNear(helper, "spotMid zeroed when spotWeight=0", frame.spotMid, 0.0F, FLOAT_TOLERANCE);
        checkNear(helper, "spotHigh zeroed when spotWeight=0", frame.spotHigh, 0.0F, FLOAT_TOLERANCE);
        checkNear(helper, "spotHiss zeroed when spotWeight=0", frame.spotHiss, 0.0F, FLOAT_TOLERANCE);
        checkNear(helper, "spotRadius clamped", frame.spotRadius, AcousticFrame.MIN_SPOT_RADIUS, FLOAT_TOLERANCE);

        // SnapshotBuffer triple-buffer handoff: writer and reader must never alias, newest publish wins, 0 alloc
        AcousticFrame.SnapshotBuffer snapshots = new AcousticFrame.SnapshotBuffer();
        AcousticFrame firstRead = snapshots.acquireRead();
        for (int i = 1; i <= 5; i++) {
            AcousticFrame write = snapshots.beginWrite();
            helper.assertTrue(write != firstRead, "writer must not alias active reader slot");
            write.snapGeneration = i;
            write.windNorm = 0.2F * i;
            snapshots.publish();
        }
        AcousticFrame latest = snapshots.acquireRead();
        helper.assertTrue(latest.snapGeneration == 5, "reader must receive latest published snapshot");

        long allocBefore = allocatedBytes();
        for (int i = 0; i < 100; i++) {
            AcousticFrame w = snapshots.beginWrite();
            w.snapGeneration = i;
            w.windNorm = 0.5F;
            snapshots.publish();
            AcousticFrame r = snapshots.acquireRead();
            if (r.snapGeneration != i) {
                helper.fail("snapshot handoff mismatch at " + i);
                return;
            }
        }
        long allocDelta = allocatedBytes() - allocBefore;
        if (ALLOCATION_COUNTER != null) {
            helper.assertTrue(allocDelta == 0L, "SnapshotBuffer steady-state allocated " + allocDelta + " bytes");
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void calibrationToneProducerAllModesZeroAllocAndFinite(GameTestHelper helper) {
        StormAudioProducer.CalibrationToneProducer producer = new StormAudioProducer.CalibrationToneProducer();
        AcousticFrame frame = new AcousticFrame();
        int frames = AudioRingBuffer.BLOCK_FRAMES;
        float[] foa = new float[frames * FoaEncoder.FOA_CHANNELS];
        float[] spot = new float[frames];

        // OFF mode must produce silence and spotActive == false
        producer.setMode(StormAudioProducer.CalibrationToneMode.OFF);
        boolean offSpot = producer.renderBlock(frame, foa, spot, frames);
        helper.assertTrue(!offSpot, "OFF mode must not activate spot");
        for (float v : foa) {
            helper.assertTrue(v == 0.0F, "OFF mode must produce exact zeros");
        }

        // All 6 cardinal modes must match FoaEncoder polarity with finite output and spotActive == false
        for (StormAudioProducer.CalibrationToneMode mode : StormAudioProducer.CalibrationToneMode.values()) {
            if (!mode.isCardinal()) {
                continue;
            }
            producer.reset();
            producer.setMode(mode);
            boolean spotActive = producer.renderBlock(frame, foa, spot, frames);
            helper.assertTrue(!spotActive, "cardinal mode " + mode + " must not activate spot");
            double energyW = 0.0;
            for (int i = 0; i < frames; i++) {
                int base = i * FoaEncoder.FOA_CHANNELS;
                float w = foa[base + FoaEncoder.CHANNEL_W];
                float y = foa[base + FoaEncoder.CHANNEL_Y];
                float z = foa[base + FoaEncoder.CHANNEL_Z];
                float x = foa[base + FoaEncoder.CHANNEL_X];
                helper.assertTrue(Float.isFinite(w) && Float.isFinite(y) && Float.isFinite(z) && Float.isFinite(x),
                        "non-finite FOA sample in mode " + mode);
                checkNear(helper, mode + " Y polarity", y, w * (-mode.worldX()), FLOAT_TOLERANCE);
                checkNear(helper, mode + " Z polarity", z, w * mode.worldY(), FLOAT_TOLERANCE);
                checkNear(helper, mode + " X polarity", x, w * (-mode.worldZ()), FLOAT_TOLERANCE);
                energyW += w * w;
            }
            helper.assertTrue(energyW > 1.0, "cardinal mode " + mode + " must produce audible energy");
        }

        // DIFFUSE mode must energize all 4 FOA channels with low cross-channel correlation
        producer.reset();
        producer.setMode(StormAudioProducer.CalibrationToneMode.DIFFUSE);
        boolean diffuseSpot = producer.renderBlock(frame, foa, spot, frames);
        helper.assertTrue(!diffuseSpot, "DIFFUSE mode must not activate spot");
        double[] channelEnergy = new double[FoaEncoder.FOA_CHANNELS];
        for (int i = 0; i < frames; i++) {
            int base = i * FoaEncoder.FOA_CHANNELS;
            for (int ch = 0; ch < FoaEncoder.FOA_CHANNELS; ch++) {
                float v = foa[base + ch];
                helper.assertTrue(Float.isFinite(v), "non-finite diffuse sample");
                channelEnergy[ch] += v * v;
            }
        }
        for (int ch = 0; ch < FoaEncoder.FOA_CHANNELS; ch++) {
            helper.assertTrue(channelEnergy[ch] > 0.1, "diffuse channel " + ch + " must have energy");
        }

        // SPOT mode must leave FOA silent and populate spotMono with spotActive == true
        producer.reset();
        producer.setMode(StormAudioProducer.CalibrationToneMode.SPOT);
        boolean spotModeActive = producer.renderBlock(frame, foa, spot, frames);
        helper.assertTrue(spotModeActive, "SPOT mode must return spotActive == true");
        for (float v : foa) {
            helper.assertTrue(v == 0.0F, "SPOT mode must keep FOA silent");
        }
        double spotEnergy = 0.0;
        for (int i = 0; i < frames; i++) {
            helper.assertTrue(Float.isFinite(spot[i]), "non-finite spot sample");
            spotEnergy += spot[i] * spot[i];
        }
        helper.assertTrue(spotEnergy > 1.0, "SPOT mode must produce audible spot energy");

        // Zero-allocation check across 50 rendered blocks
        producer.setMode(StormAudioProducer.CalibrationToneMode.DIFFUSE);
        for (int i = 0; i < 4; i++) {
            producer.renderBlock(frame, foa, spot, frames);
        }
        long allocBefore = allocatedBytes();
        for (int i = 0; i < 50; i++) {
            producer.renderBlock(frame, foa, spot, frames);
        }
        long allocDelta = allocatedBytes() - allocBefore;
        if (ALLOCATION_COUNTER != null) {
            helper.assertTrue(allocDelta == 0L,
                    "CalibrationToneProducer allocated " + allocDelta + " bytes over 50 blocks");
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void weatherSoundSettingsDefaultsAndBounds(GameTestHelper helper) {
        Set<String> keys = new HashSet<>();
        for (WeatherSoundSetting setting : WeatherSoundSetting.values()) {
            helper.assertTrue(setting.key() != null && !setting.key().isEmpty(), "setting key must not be empty");
            helper.assertTrue(keys.add(setting.key()), "duplicate setting key: " + setting.key());
            helper.assertTrue(Double.isFinite(setting.minimum()) && Double.isFinite(setting.maximum())
                    && Double.isFinite(setting.defaultValue()), "non-finite bounds on " + setting.key());
            helper.assertTrue(setting.minimum() <= setting.defaultValue()
                    && setting.defaultValue() <= setting.maximum(),
                    "default out of range on " + setting.key());
            double current = setting.cachedDouble();
            helper.assertTrue(current >= setting.minimum() && current <= setting.maximum(),
                    "cached value out of range on " + setting.key());
        }
        helper.succeed();
    }

    private static void checkCardinalEncoding(GameTestHelper helper, String label,
            float worldX, float worldY, float worldZ, int faceIndex,
            float expectedW, float expectedY, float expectedZ, float expectedX, float[] foa) {
        for (int i = 0; i < FoaEncoder.FOA_CHANNELS; i++) {
            foa[i] = 0.0F;
        }
        FoaEncoder.encodeWorldDir(foa, 0, 1.0F, worldX, worldY, worldZ);
        checkNear(helper, label + " worldDir W", foa[FoaEncoder.CHANNEL_W], expectedW, FLOAT_TOLERANCE);
        checkNear(helper, label + " worldDir Y", foa[FoaEncoder.CHANNEL_Y], expectedY, FLOAT_TOLERANCE);
        checkNear(helper, label + " worldDir Z", foa[FoaEncoder.CHANNEL_Z], expectedZ, FLOAT_TOLERANCE);
        checkNear(helper, label + " worldDir X", foa[FoaEncoder.CHANNEL_X], expectedX, FLOAT_TOLERANCE);

        for (int i = 0; i < FoaEncoder.FOA_CHANNELS; i++) {
            foa[i] = 0.0F;
        }
        FoaEncoder.encodeOctahedralFace(foa, 0, faceIndex, 1.0F);
        checkNear(helper, label + " face W", foa[FoaEncoder.CHANNEL_W], expectedW, FLOAT_TOLERANCE);
        checkNear(helper, label + " face Y", foa[FoaEncoder.CHANNEL_Y], expectedY, FLOAT_TOLERANCE);
        checkNear(helper, label + " face Z", foa[FoaEncoder.CHANNEL_Z], expectedZ, FLOAT_TOLERANCE);
        checkNear(helper, label + " face X", foa[FoaEncoder.CHANNEL_X], expectedX, FLOAT_TOLERANCE);
    }

    private static void checkNear(GameTestHelper helper, String label, float actual, float expected, float tolerance) {
        helper.assertTrue(Math.abs(actual - expected) <= tolerance,
                label + ": expected " + expected + " but got " + actual);
    }

    private static ThreadMXBean findAllocationCounter() {
        java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        if (bean instanceof ThreadMXBean sunBean
                && sunBean.isThreadAllocatedMemorySupported()
                && sunBean.isThreadAllocatedMemoryEnabled()) {
            return sunBean;
        }
        return null;
    }

    private static long allocatedBytes() {
        return ALLOCATION_COUNTER != null ? ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() : 0L;
    }
}
