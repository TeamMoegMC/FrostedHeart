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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.network;

import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;

import java.util.ArrayList;
import java.util.Arrays;

/** Flat changed-Brick wire codec shared by server encoding and client decode. */
public final class InfraredBrickCodec {
    public static final int BLOCKS_PER_BRICK = 64;
    public static final int MAX_LOCAL_BRICKS = 729 * 64;
    public static final int FIRST_PACKET_BYTES = 32 * 1024;
    public static final int MAX_PACKET_BYTES = 128 * 1024;
    // Reserve the complete display header and both Page masks on every part.
    public static final int MAX_PAYLOAD_BYTES = MAX_PACKET_BYTES - 2048;
    public static final short INVALID_TEMPERATURE = Short.MIN_VALUE;
    public static final byte[][] NO_PARTS = new byte[0][];
    private static final int MAX_PAGE_BYTES = 64 * (3 + 64 * Short.BYTES);

    private static final int INVALID = 0;
    private static final int UNIFORM = 1;
    private static final int INDEXED = 2;
    private static final int RAW = 3;

    private InfraredBrickCodec() {
    }

    public static short quantize(double temperatureC) {
        if (!Double.isFinite(temperatureC)) return INVALID_TEMPERATURE;
        return (short) Math.max(-32767L, Math.min(32767L, Math.round(temperatureC * 4.0)));
    }

    /** Wire values use quarter degrees internally. Code zero in the 4-bit palette denotes missing data. */
    private static final short[] PALETTE = {INVALID_TEMPERATURE, -200, -160, -120, -80, -40, -20, 0,
            20, 40, 60, 80, 100, 128, 150, 200};

    /** The two spare response flag bits also distinguish delta baselines across config reloads. */
    public static int widthTag(int width) {
        return switch (width) {
            case 16 -> 0;
            case 8 -> 1;
            case 4 -> 2;
            default -> throw new IllegalArgumentException("Invalid infrared width " + width);
        };
    }

    private static int code(short value, int width) {
        if (width == 16) return value;
        if (width == 8) return value == INVALID_TEMPERATURE ? -128 : Math.max(-100, Math.min(100, (value + 1) >> 1));
        if (value == INVALID_TEMPERATURE) return 0;
        int low = 1, high = 15;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (2 * value < PALETTE[mid] + PALETTE[mid + 1]) high = mid;
            else low = mid + 1;
        }
        return low;
    }

    public static final class Builder implements AutoCloseable {
        private final FriendlyByteBuf output = new FriendlyByteBuf(
                Unpooled.buffer(1024, MAX_PAYLOAD_BYTES));
        private final short[] dictionary = new short[BLOCKS_PER_BRICK];
        private final short[] codes = new short[BLOCKS_PER_BRICK];
        private final int[] indexes = new int[BLOCKS_PER_BRICK];
        private final SimpleBitStorage[] storageByBits = storages();
        private final ArrayList<byte[]> parts = new ArrayList<>();
        private int completedBytes;
        private final int[] previousOffsets = new int[64];

        private int width = 16;

        /** Start a snapshot with one encoding for every page and continuation. */
        public void reset(int width) {
            widthTag(width);
            reset();
            this.width = width;
        }

        private int bytes(int count) { return (count * width + 7) / 8; }

        private void writeValues(short[] values, int count) {
            for (int i = 0; i < count; i++) {
                int v = values[i];
                if (width == 16) output.writeShort(v);
                else if (width == 8) output.writeByte(v);
                else {
                    int next = ++i < count ? values[i] : 0;
                    output.writeByte(v | (next << 4));
                }
            }
        }

        public void reset() {
            output.clear();
            parts.clear();
            completedBytes = 0;
        }

        /** A Page and its rollback point always remain in one bounded buffer. */
        public void beginPage() {
            int budget=parts.isEmpty()?FIRST_PACKET_BYTES-2048:MAX_PAYLOAD_BYTES;
            if (output.writerIndex() > budget - MAX_PAGE_BYTES) flushPart();
        }

        public int pageStart() { return output.writerIndex(); }

        /** Canonical addresses are local to one Page; absent records mean INVALID. */
        public byte[] finishPage(int start, byte[] previous) {
            int end = output.writerIndex(), length = 0;
            for (int read = start; read < end;) {
                int mode = output.getUnsignedByte(read + 2);
                int size = recordSize(mode, mode == INDEXED ? output.getUnsignedByte(read + 3) : 0);
                if (mode != INVALID) length += size;
                read += size;
            }
            byte[] canonical = new byte[length];
            int copied = 0;
            for (int read = start; read < end;) {
                int mode = output.getUnsignedByte(read + 2);
                int size = recordSize(mode, mode == INDEXED ? output.getUnsignedByte(read + 3) : 0);
                if (mode != INVALID) {
                    canonical[copied] = 0;
                    canonical[copied + 1] = (byte) (output.getUnsignedShort(read) & 63);
                    output.getBytes(read + 2, canonical, copied + 2, size - 2);
                    copied += size;
                }
                read += size;
            }
            if (previous == null) return canonical;
            if (Arrays.equals(canonical, previous)) {
                output.writerIndex(start);
                return previous;
            }
            Arrays.fill(previousOffsets, -1);
            for (int read = 0; read < previous.length;) {
                int mode = previous[read + 2] & 255;
                previousOffsets[previous[read + 1] & 63] = read;
                read += recordSize(mode, mode == INDEXED ? previous[read + 3] & 255 : 0);
            }
            int written = start;
            for (int read = start; read < end;) {
                int mode = output.getUnsignedByte(read + 2);
                int size = recordSize(mode, mode == INDEXED ? output.getUnsignedByte(read + 3) : 0);
                int old = previousOffsets[output.getUnsignedShort(read) & 63];
                boolean same = mode == INVALID ? old < 0 : old >= 0
                        && size == recordSize(previous[old + 2] & 255,
                                (previous[old + 2] & 255) == INDEXED ? previous[old + 3] & 255 : 0);
                if (same && old >= 0) for (int i = 2; i < size; i++)
                    if (output.getByte(read + i) != previous[old + i]) { same = false; break; }
                if (!same) for (int i = 0; i < size; i++) output.setByte(written++, output.getByte(read + i));
                read += size;
            }
            output.writerIndex(written);
            return canonical;
        }

        private int recordSize(int mode, int dictionarySize) {
            return switch (mode) {
                case INVALID -> 3;
                case UNIFORM -> 3 + bytes(1);
                case INDEXED -> 4 + bytes(dictionarySize) + storageByBits[Mth.ceillog2(dictionarySize)].getRaw().length * 8;
                case RAW -> 3 + bytes(BLOCKS_PER_BRICK);
                default -> throw new IllegalArgumentException("unknown infrared record mode: " + mode);
            };
        }

        public boolean writeBrick(
                int localBrickIndex,
                short[] values,
                boolean omitInvalid
        ) {
            requireLocalBrick(localBrickIndex);
            requireValues(values);
            short[] encoded = values;
            if (width != 16) {
                encoded = codes;
                for (int i = 0; i < BLOCKS_PER_BRICK; i++) codes[i] = (short) code(values[i], width);
            }
            int dictionarySize = 0;
            for (int index = 0; index < BLOCKS_PER_BRICK; index++) {
                short value = encoded[index];
                int dictionaryIndex = 0;
                while (dictionaryIndex < dictionarySize
                        && dictionary[dictionaryIndex] != value) {
                    dictionaryIndex++;
                }
                if (dictionaryIndex == dictionarySize) {
                    dictionary[dictionarySize++] = value;
                    // 36 entries need 2 + 7*8 + 36*2 = 130 bytes; RAW needs 129.
                    // Further entries cannot make INDEXED smaller.
                    if (dictionarySize == 36) break;
                }
                indexes[index] = dictionaryIndex;
            }

            if (dictionarySize == 1) {
                return values[0] == INVALID_TEMPERATURE
                        ? writeInvalid(localBrickIndex, omitInvalid)
                        : writeUniform(localBrickIndex, values[0]);
            }

            int bits = Mth.ceillog2(dictionarySize);
            SimpleBitStorage storage = storageByBits[bits];
            int indexedBytes = 2
                    + storage.getRaw().length * Long.BYTES
                    + bytes(dictionarySize);
            if (indexedBytes < 1 + bytes(BLOCKS_PER_BRICK)) {
                for (int index = 0; index < BLOCKS_PER_BRICK; index++) {
                    storage.set(index, indexes[index]);
                }
                writeIdentity(localBrickIndex, INDEXED);
                output.writeByte(dictionarySize);
                writeValues(dictionary, dictionarySize);
                for (long packed : storage.getRaw()) {
                    output.writeLong(packed);
                }
            } else {
                writeIdentity(localBrickIndex, RAW);
                writeValues(encoded, BLOCKS_PER_BRICK);
            }
            return true;
        }

        public boolean writeInvalid(
                int localBrickIndex,
                boolean omitInvalid
        ) {
            requireLocalBrick(localBrickIndex);
            if (omitInvalid) {
                return false;
            }
            writeIdentity(localBrickIndex, INVALID);
            return true;
        }

        public boolean writeUniform(int localBrickIndex, short value) {
            requireLocalBrick(localBrickIndex);
            if (value == INVALID_TEMPERATURE) {
                return writeInvalid(localBrickIndex, false);
            }
            writeIdentity(localBrickIndex, UNIFORM);
            if (width == 16) output.writeShort(value);
            else output.writeByte(code(value, width));
            return true;
        }

        public int size() {
            return completedBytes + output.writerIndex();
        }

        public byte[][] finishParts() {
            if (output.isReadable()) flushPart();
            byte[][] result = parts.toArray(NO_PARTS);
            parts.clear();
            completedBytes = 0;
            return result;
        }

        private void flushPart() {
            int length = output.writerIndex();
            parts.add(ByteBufUtil.getBytes(output, 0, length));
            completedBytes += length;
            output.clear();
        }

        private void writeIdentity(int localBrickIndex, int mode) {
            output.writeShort(localBrickIndex);
            output.writeByte(mode);
        }

        @Override
        public void close() {
            parts.clear();
            output.release();
        }
    }

    public static final class Decoder {
        private final short[] dictionary = new short[BLOCKS_PER_BRICK];
        private final SimpleBitStorage[] storageByBits = storages();
        /** Returns the Brick address, or -1 at EOF. */
        public int readRecord(FriendlyByteBuf input, short[] values) {
            return readRecord(input, values, 16);
        }

        private static short readValue(FriendlyByteBuf input, int width, int index) {
            if (width == 16) return input.readShort();
            if (width == 8) {
                int v = input.readByte();
                return v == -128 ? INVALID_TEMPERATURE : (short) (2 * v);
            }
            return PALETTE[(index & 1) == 0 ? input.readUnsignedByte() & 15
                    : input.getUnsignedByte(input.readerIndex() - 1) >>> 4];
        }

        /** Expand one wire record into the renderer's existing quarter-degree samples. */
        public int readRecord(FriendlyByteBuf input, short[] values, int width) {
            widthTag(width);
            requireValues(values);
            if (!input.isReadable()) {
                return -1;
            }
            int localBrickIndex = input.readUnsignedShort();
            requireLocalBrick(localBrickIndex);
            int mode = input.readUnsignedByte();
            switch (mode) {
                case INVALID -> Arrays.fill(values, INVALID_TEMPERATURE);
                case UNIFORM -> Arrays.fill(values, readValue(input, width, 0));
                case INDEXED -> readIndexed(input, values, width);
                case RAW -> {
                    for (int index = 0; index < BLOCKS_PER_BRICK; index++) {
                        values[index] = readValue(input, width, index);
                    }
                }
                default -> throw new IllegalArgumentException(
                        "unknown infrared Brick mode: " + mode);
            }
            return localBrickIndex;
        }

        private void readIndexed(FriendlyByteBuf input, short[] values, int width) {
            int dictionarySize = input.readUnsignedByte();
            if (dictionarySize < 2 || dictionarySize > BLOCKS_PER_BRICK) {
                throw new IllegalArgumentException(
                        "invalid infrared temperature dictionary");
            }
            for (int index = 0; index < dictionarySize; index++) {
                dictionary[index] = readValue(input, width, index);
            }
            int bits = Mth.ceillog2(dictionarySize);
            SimpleBitStorage storage = storageByBits[bits];
            long[] packed = storage.getRaw();
            for (int index = 0; index < packed.length; index++) {
                packed[index] = input.readLong();
            }
            for (int index = 0; index < BLOCKS_PER_BRICK; index++) {
                int dictionaryIndex = storage.get(index);
                if (dictionaryIndex >= dictionarySize) {
                    throw new IllegalArgumentException(
                            "infrared temperature index is outside its dictionary");
                }
                values[index] = dictionary[dictionaryIndex];
            }
        }
    }

    private static SimpleBitStorage[] storages() {
        SimpleBitStorage[] result = new SimpleBitStorage[7];
        for (int bits = 1; bits <= 6; bits++) {
            result[bits] = new SimpleBitStorage(bits, BLOCKS_PER_BRICK);
        }
        return result;
    }

    private static void requireLocalBrick(int localBrickIndex) {
        if (localBrickIndex < 0 || localBrickIndex >= MAX_LOCAL_BRICKS) {
            throw new IllegalArgumentException("infrared local Brick is out of range");
        }
    }

    private static void requireValues(short[] values) {
        if (values == null || values.length != BLOCKS_PER_BRICK) {
            throw new IllegalArgumentException(
                    "infrared Brick requires 64 block temperatures");
        }
    }
}
