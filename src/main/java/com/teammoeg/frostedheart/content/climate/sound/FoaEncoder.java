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

import java.nio.ByteBuffer;

/**
 * Single source of truth for Minecraft world-space to First-Order Ambisonics (ACN/SN3D) encoding,
 * stereo fallback decoding, and little-endian 16-bit PCM packing.
 *
 * Minecraft world coordinates use +X East, +Y Up, +Z South.
 * OpenAL's default listener faces -Z North with -X West to its left and +Y Up.
 * ACN/SN3D channels are ordered [W, Y, Z, X] where +Y is Left (West), +Z is Up, and +X is Front (North).
 */
public final class FoaEncoder {
    public static final int FOA_CHANNELS = 4;
    public static final int STEREO_CHANNELS = 2;
    public static final int MONO_CHANNELS = 1;

    public static final int CHANNEL_W = 0;
    public static final int CHANNEL_Y = 1;
    public static final int CHANNEL_Z = 2;
    public static final int CHANNEL_X = 3;

    public static final int BYTES_PER_SAMPLE = 2;
    public static final int FOA_BYTES_PER_FRAME = FOA_CHANNELS * BYTES_PER_SAMPLE;
    public static final int STEREO_BYTES_PER_FRAME = STEREO_CHANNELS * BYTES_PER_SAMPLE;
    public static final int MONO_BYTES_PER_FRAME = MONO_CHANNELS * BYTES_PER_SAMPLE;

    // Virtual cardioid stereo pair angled at +/-60 degrees from forward
    private static final float STEREO_FORWARD_WEIGHT = 0.5F;
    private static final float STEREO_SIDE_WEIGHT = 0.8660254F;
    private static final float PCM16_SCALE = 32767.0F;

    private FoaEncoder() {
    }

    /**
     * Accumulates one sample arriving from Minecraft world unit direction (worldX, worldY, worldZ)
     * into an interleaved ACN/SN3D [W, Y, Z, X] frame buffer at offset.
     */
    public static void encodeWorldDir(float[] foaFrame, int offset, float sample,
            float worldX, float worldY, float worldZ) {
        foaFrame[offset + CHANNEL_W] += sample;
        foaFrame[offset + CHANNEL_Y] += sample * (-worldX);
        foaFrame[offset + CHANNEL_Z] += sample * worldY;
        foaFrame[offset + CHANNEL_X] += sample * (-worldZ);
    }

    /**
     * Accumulates one sample arriving from one of the six cardinal octahedral faces defined in AcousticFrame.
     */
    public static void encodeOctahedralFace(float[] foaFrame, int offset, int faceIndex, float sample) {
        foaFrame[offset + CHANNEL_W] += sample;
        switch (faceIndex) {
            case AcousticFrame.FACE_EAST -> foaFrame[offset + CHANNEL_Y] -= sample;
            case AcousticFrame.FACE_WEST -> foaFrame[offset + CHANNEL_Y] += sample;
            case AcousticFrame.FACE_UP -> foaFrame[offset + CHANNEL_Z] += sample;
            case AcousticFrame.FACE_DOWN -> foaFrame[offset + CHANNEL_Z] -= sample;
            case AcousticFrame.FACE_SOUTH -> foaFrame[offset + CHANNEL_X] -= sample;
            case AcousticFrame.FACE_NORTH -> foaFrame[offset + CHANNEL_X] += sample;
            default -> {
            }
        }
    }

    /**
     * Accumulates an omnidirectional sample into the W channel only.
     */
    public static void addOmni(float[] foaFrame, int offset, float sample) {
        foaFrame[offset + CHANNEL_W] += sample;
    }

    /**
     * Decodes one world-space ACN/SN3D sample into a stereo pair using +/-60 degree virtual cardioids
     * oriented by the listener's world-space look and right unit vectors.
     */
    public static void decodeStereo(float w, float y, float z, float x,
            float lookX, float lookY, float lookZ,
            float rightX, float rightY, float rightZ,
            float[] stereoOut, int offset) {
        float dirX = -y;
        float dirY = z;
        float dirZ = -x;
        float forward = dirX * lookX + dirY * lookY + dirZ * lookZ;
        float side = dirX * rightX + dirY * rightY + dirZ * rightZ;
        float forwardTerm = STEREO_FORWARD_WEIGHT * forward;
        float sideTerm = STEREO_SIDE_WEIGHT * side;
        stereoOut[offset] = 0.5F * (w + forwardTerm - sideTerm);
        stereoOut[offset + 1] = 0.5F * (w + forwardTerm + sideTerm);
    }

    /**
     * Converts a normalized float sample in [-1, 1] to signed 16-bit PCM, mapping non-finite values to 0.
     */
    public static short floatToPcm16(float sample) {
        if (!Float.isFinite(sample)) {
            return 0;
        }
        float clamped = sample;
        if (clamped > 1.0F) {
            clamped = 1.0F;
        } else if (clamped < -1.0F) {
            clamped = -1.0F;
        }
        return (short) Math.round(clamped * PCM16_SCALE);
    }

    /**
     * Packs interleaved FOA float samples into little-endian signed 16-bit PCM and flips outBuffer for reading.
     */
    public static int writeFoaPcm16(float[] foaSamples, int frameCount, ByteBuffer outBuffer) {
        outBuffer.clear();
        int sampleCount = frameCount * FOA_CHANNELS;
        for (int i = 0; i < sampleCount; i++) {
            outBuffer.putShort(floatToPcm16(foaSamples[i]));
        }
        outBuffer.flip();
        return outBuffer.remaining();
    }

    /**
     * Decodes interleaved FOA float samples to stereo using a constant listener orientation and packs PCM16.
     */
    public static int writeStereoFromFoaPcm16(float[] foaSamples, int frameCount,
            float lookX, float lookY, float lookZ,
            float rightX, float rightY, float rightZ,
            ByteBuffer outBuffer) {
        return writeStereoFromFoaPcm16(foaSamples, frameCount,
                lookX, lookY, lookZ, rightX, rightY, rightZ,
                lookX, lookY, lookZ, rightX, rightY, rightZ,
                outBuffer);
    }

    /**
     * Decodes interleaved FOA float samples to stereo while linearly ramping the listener orientation across
     * the block so rapid head turns produce click-free C0-continuous stereo transitions.
     */
    public static int writeStereoFromFoaPcm16(float[] foaSamples, int frameCount,
            float startLookX, float startLookY, float startLookZ,
            float startRightX, float startRightY, float startRightZ,
            float endLookX, float endLookY, float endLookZ,
            float endRightX, float endRightY, float endRightZ,
            ByteBuffer outBuffer) {
        outBuffer.clear();
        float invFrames = frameCount > 0 ? 1.0F / frameCount : 0.0F;
        float dLookX = (endLookX - startLookX) * invFrames;
        float dLookY = (endLookY - startLookY) * invFrames;
        float dLookZ = (endLookZ - startLookZ) * invFrames;
        float dRightX = (endRightX - startRightX) * invFrames;
        float dRightY = (endRightY - startRightY) * invFrames;
        float dRightZ = (endRightZ - startRightZ) * invFrames;
        float lookX = startLookX;
        float lookY = startLookY;
        float lookZ = startLookZ;
        float rightX = startRightX;
        float rightY = startRightY;
        float rightZ = startRightZ;
        for (int frame = 0; frame < frameCount; frame++) {
            lookX += dLookX;
            lookY += dLookY;
            lookZ += dLookZ;
            rightX += dRightX;
            rightY += dRightY;
            rightZ += dRightZ;
            int base = frame * FOA_CHANNELS;
            float w = foaSamples[base + CHANNEL_W];
            float y = foaSamples[base + CHANNEL_Y];
            float z = foaSamples[base + CHANNEL_Z];
            float x = foaSamples[base + CHANNEL_X];
            float dirX = -y;
            float dirY = z;
            float dirZ = -x;
            float forwardTerm = STEREO_FORWARD_WEIGHT * (dirX * lookX + dirY * lookY + dirZ * lookZ);
            float sideTerm = STEREO_SIDE_WEIGHT * (dirX * rightX + dirY * rightY + dirZ * rightZ);
            float left = 0.5F * (w + forwardTerm - sideTerm);
            float right = 0.5F * (w + forwardTerm + sideTerm);
            outBuffer.putShort(floatToPcm16(left));
            outBuffer.putShort(floatToPcm16(right));
        }
        outBuffer.flip();
        return outBuffer.remaining();
    }

    /**
     * Packs mono float samples into little-endian signed 16-bit PCM and flips outBuffer for reading.
     */
    public static int writeMonoPcm16(float[] monoSamples, int frameCount, ByteBuffer outBuffer) {
        outBuffer.clear();
        for (int i = 0; i < frameCount; i++) {
            outBuffer.putShort(floatToPcm16(monoSamples[i]));
        }
        outBuffer.flip();
        return outBuffer.remaining();
    }
}
