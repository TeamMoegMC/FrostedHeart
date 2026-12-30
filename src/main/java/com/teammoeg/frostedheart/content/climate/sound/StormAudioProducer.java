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
import java.util.Arrays;
import java.util.Locale;

/**
 * Zero-allocation DSP block producer contract for the weather sound backend, together with the built-in
 * spatial calibration tone producer used to verify OpenAL B-Format axis polarity, HRTF elevation,
 * diffuse envelopment, and mono spot emitter positioning.
 */
public interface StormAudioProducer {
    /**
     * Synthesizes one block of audio into pre-allocated float buffers.
     *
     * @param frame       latest sanitized acoustic snapshot
     * @param foaOut      interleaved ACN/SN3D [W, Y, Z, X] output buffer with length at least frameCount * 4
     * @param spotMonoOut mono spot emitter output buffer with length at least frameCount
     * @param frameCount  number of frames to synthesize
     * @return true if spotMonoOut contains active audio for this block, false if the spot emitter should be silent
     */
    boolean renderBlock(AcousticFrame frame, float[] foaOut, float[] spotMonoOut, int frameCount);

    /**
     * Resets internal oscillator, filter, and reverb state.
     */
    void reset();

    /**
     * Modes supported by /weatherSound tone for spatial calibration.
     */
    enum CalibrationToneMode {
        OFF("off", 0.0F, 0.0F, 0.0F),
        NORTH("north", 0.0F, 0.0F, -1.0F),
        SOUTH("south", 0.0F, 0.0F, 1.0F),
        EAST("east", 1.0F, 0.0F, 0.0F),
        WEST("west", -1.0F, 0.0F, 0.0F),
        UP("up", 0.0F, 1.0F, 0.0F),
        DOWN("down", 0.0F, -1.0F, 0.0F),
        DIFFUSE("diffuse", 0.0F, 0.0F, 0.0F),
        SPOT("spot", 0.0F, 0.0F, 0.0F);

        private final String commandName;
        private final float worldX;
        private final float worldY;
        private final float worldZ;

        CalibrationToneMode(String commandName, float worldX, float worldY, float worldZ) {
            this.commandName = commandName;
            this.worldX = worldX;
            this.worldY = worldY;
            this.worldZ = worldZ;
        }

        public String commandName() {
            return commandName;
        }

        public float worldX() {
            return worldX;
        }

        public float worldY() {
            return worldY;
        }

        public float worldZ() {
            return worldZ;
        }

        public boolean isCardinal() {
            return this == NORTH || this == SOUTH || this == EAST || this == WEST || this == UP || this == DOWN;
        }

        @Nullable
        public static CalibrationToneMode byName(String name) {
            String normalized = name.toLowerCase(Locale.ROOT);
            for (CalibrationToneMode mode : values()) {
                if (mode.commandName.equals(normalized)) {
                    return mode;
                }
            }
            return null;
        }
    }

    /**
     * Deterministic zero-allocation calibration signal generator.
     * Combines a pulsed harmonic chime with a crisp high-frequency noise transient so both interaural
     * azimuth cues and pinna front/back/elevation cues are easy to judge by ear.
     */
    final class CalibrationToneProducer implements StormAudioProducer {
        private static final double TWO_PI = Math.PI * 2.0;
        private static final double BASE_FREQ_HZ = 440.0;
        private static final double PULSE_FREQ_HZ = 2.0;
        private static final double PHASE_INC_BASE = TWO_PI * BASE_FREQ_HZ / AudioRingBuffer.SAMPLE_RATE;
        private static final double PHASE_INC_PULSE = PULSE_FREQ_HZ / AudioRingBuffer.SAMPLE_RATE;
        private static final float CARDINAL_AMPLITUDE = 0.28F;
        private static final float DIFFUSE_FACE_AMPLITUDE = 0.14F;

        private volatile CalibrationToneMode mode = CalibrationToneMode.OFF;
        private double carrierPhase;
        private double pulsePhase;
        private int noiseState = 0x13579BDF;
        private float highPassPrevIn;
        private float highPassPrevOut;
        private final int[] diffuseStates = new int[AcousticFrame.OCT_FACE_COUNT];
        private final float[] diffuseLpState = new float[AcousticFrame.OCT_FACE_COUNT];

        public CalibrationToneProducer() {
            reset();
        }

        public CalibrationToneMode mode() {
            return mode;
        }

        public void setMode(CalibrationToneMode mode) {
            this.mode = mode == null ? CalibrationToneMode.OFF : mode;
        }

        @Override
        public void reset() {
            carrierPhase = 0.0;
            pulsePhase = 0.0;
            noiseState = 0x13579BDF;
            highPassPrevIn = 0.0F;
            highPassPrevOut = 0.0F;
            for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
                diffuseStates[face] = 0x2468ACE1 ^ ((face + 1) * 0x9E3779B9);
                diffuseLpState[face] = 0.0F;
            }
        }

        @Override
        public boolean renderBlock(AcousticFrame frame, float[] foaOut, float[] spotMonoOut, int frameCount) {
            CalibrationToneMode activeMode = this.mode;
            int foaSamples = frameCount * FoaEncoder.FOA_CHANNELS;
            Arrays.fill(foaOut, 0, foaSamples, 0.0F);

            if (activeMode == CalibrationToneMode.OFF) {
                return false;
            }

            if (activeMode == CalibrationToneMode.DIFFUSE) {
                renderDiffuse(foaOut, frameCount);
                return false;
            }

            if (activeMode == CalibrationToneMode.SPOT) {
                for (int i = 0; i < frameCount; i++) {
                    spotMonoOut[i] = nextPulseSample();
                }
                return true;
            }

            float dirX = activeMode.worldX();
            float dirY = activeMode.worldY();
            float dirZ = activeMode.worldZ();
            for (int i = 0; i < frameCount; i++) {
                float sample = nextPulseSample();
                FoaEncoder.encodeWorldDir(foaOut, i * FoaEncoder.FOA_CHANNELS, sample, dirX, dirY, dirZ);
            }
            return false;
        }

        private float nextPulseSample() {
            double p = pulsePhase;
            pulsePhase += PHASE_INC_PULSE;
            if (pulsePhase >= 1.0) {
                pulsePhase -= 1.0;
            }

            double c = carrierPhase;
            carrierPhase += PHASE_INC_BASE;
            if (carrierPhase >= TWO_PI) {
                carrierPhase -= TWO_PI;
            }

            // Smooth Hann-windowed burst for the first 36% of each 500 ms beat, plus a low continuous bed
            float burstEnvelope = 0.0F;
            if (p < 0.36) {
                burstEnvelope = (float) (0.5 - 0.5 * Math.cos(TWO_PI * (p / 0.36)));
            }
            float envelope = 0.22F + 0.78F * burstEnvelope;

            float harmonic = (float) (0.62 * Math.sin(c)
                    + 0.24 * Math.sin(2.0 * c)
                    + 0.14 * Math.sin(3.0 * c));

            // Mild 1-pole high-passed noise transient for HRTF pinna localization cues
            float white = nextWhiteNoise();
            float highPass = 0.75F * (highPassPrevOut + white - highPassPrevIn);
            highPassPrevIn = white;
            highPassPrevOut = highPass;

            return CARDINAL_AMPLITUDE * (harmonic * envelope + 0.35F * highPass * burstEnvelope);
        }

        private void renderDiffuse(float[] foaOut, int frameCount) {
            for (int i = 0; i < frameCount; i++) {
                int offset = i * FoaEncoder.FOA_CHANNELS;
                for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
                    int s = xorshift32(diffuseStates[face]);
                    diffuseStates[face] = s;
                    float white = (s >> 8) * (1.0F / 8388608.0F);
                    float smoothed = diffuseLpState[face] + 0.18F * (white - diffuseLpState[face]);
                    diffuseLpState[face] = smoothed;
                    FoaEncoder.encodeOctahedralFace(foaOut, offset, face, DIFFUSE_FACE_AMPLITUDE * smoothed);
                }
            }
        }

        private float nextWhiteNoise() {
            int s = xorshift32(noiseState);
            noiseState = s;
            return (s >> 8) * (1.0F / 8388608.0F);
        }

        private static int xorshift32(int state) {
            int x = state == 0 ? 0x6D2B79F5 : state;
            x ^= (x << 13);
            x ^= (x >>> 17);
            x ^= (x << 5);
            return x;
        }
    }
}
