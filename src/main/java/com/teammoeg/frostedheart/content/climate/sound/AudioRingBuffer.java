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

import javax.annotation.Nullable;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lock-free 4-slot single-producer single-consumer ring buffer of pre-allocated direct PCM ByteBuffers.
 * Bridges the dedicated synthesis daemon thread to Minecraft's SoundEngine executor thread with zero allocations.
 */
public final class AudioRingBuffer {
    public static final int SAMPLE_RATE = 48000;
    public static final int BLOCK_FRAMES = 1440;
    public static final int SLOT_COUNT = 4;
    public static final int TARGET_QUEUED_BUFFERS = 3;

    private static final int INDEX_MASK = SLOT_COUNT - 1;
    private static final int MAIN_BUFFER_CAPACITY = BLOCK_FRAMES * FoaEncoder.FOA_BYTES_PER_FRAME;
    private static final int SPOT_BUFFER_CAPACITY = BLOCK_FRAMES * FoaEncoder.MONO_BYTES_PER_FRAME;

    private final Slot[] slots = new Slot[SLOT_COUNT];
    private final AtomicLong writeIndex = new AtomicLong(0L);
    private final AtomicLong readIndex = new AtomicLong(0L);

    public AudioRingBuffer() {
        for (int i = 0; i < SLOT_COUNT; i++) {
            slots[i] = new Slot();
        }
    }

    /**
     * Number of committed blocks currently waiting for the consumer.
     */
    public int readableCount() {
        long diff = writeIndex.getAcquire() - readIndex.getAcquire();
        if (diff <= 0L) {
            return 0;
        }
        if (diff >= SLOT_COUNT) {
            return SLOT_COUNT;
        }
        return (int) diff;
    }

    /**
     * Number of free slots available for the producer.
     */
    public int writableCount() {
        return SLOT_COUNT - readableCount();
    }

    public boolean isEmpty() {
        return readableCount() == 0;
    }

    public boolean isFull() {
        return readableCount() >= SLOT_COUNT;
    }

    /**
     * Claims the next writable slot for the producer thread, or returns null when the ring is full.
     */
    @Nullable
    public Slot claimWriteSlot() {
        long currentWrite = writeIndex.getPlain();
        long currentRead = readIndex.getAcquire();
        if (currentWrite - currentRead >= SLOT_COUNT) {
            return null;
        }
        return slots[(int) (currentWrite & INDEX_MASK)];
    }

    /**
     * Publishes the slot previously claimed by claimWriteSlot to the consumer thread.
     */
    public void commitWriteSlot() {
        long currentWrite = writeIndex.getPlain();
        writeIndex.setRelease(currentWrite + 1L);
    }

    /**
     * Peeks the oldest unread slot on the consumer thread, or returns null when the ring is empty.
     */
    @Nullable
    public Slot peekReadSlot() {
        long currentRead = readIndex.getPlain();
        long currentWrite = writeIndex.getAcquire();
        if (currentWrite - currentRead <= 0L) {
            return null;
        }
        return slots[(int) (currentRead & INDEX_MASK)];
    }

    /**
     * Releases the slot previously peeked by peekReadSlot back to the producer thread.
     */
    public void releaseReadSlot() {
        long currentRead = readIndex.getPlain();
        readIndex.setRelease(currentRead + 1L);
    }

    /**
     * Discards all currently unread blocks from the consumer side without reallocating buffers.
     */
    public void clear() {
        long currentWrite = writeIndex.getAcquire();
        readIndex.setRelease(currentWrite);
    }

    /**
     * One pre-allocated block of packed main (FOA or stereo fallback) and optional mono spot PCM data.
     */
    public static final class Slot {
        public final ByteBuffer mainPcm;
        public final ByteBuffer spotPcm;
        public boolean foaFormat;
        public int mainByteCount;
        public boolean spotActive;
        public int spotByteCount;
        public double spotX;
        public double spotY;
        public double spotZ;
        public float spotRadius;
        public int frameCount;

        Slot() {
            mainPcm = ByteBuffer.allocateDirect(MAIN_BUFFER_CAPACITY).order(ByteOrder.LITTLE_ENDIAN);
            spotPcm = ByteBuffer.allocateDirect(SPOT_BUFFER_CAPACITY).order(ByteOrder.LITTLE_ENDIAN);
            foaFormat = true;
            mainByteCount = 0;
            spotActive = false;
            spotByteCount = 0;
            spotX = 0.0;
            spotY = 0.0;
            spotZ = 0.0;
            spotRadius = 1.0F;
            frameCount = BLOCK_FRAMES;
        }
    }
}
