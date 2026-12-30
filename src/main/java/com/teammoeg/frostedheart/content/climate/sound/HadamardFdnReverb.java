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

import java.util.Arrays;

/**
 * Four-line feedback delay network that colors enclosed spaces (cabins, corridors, caves) with a short diffuse tail.
 *
 * <p>Delay lengths interpolate between {@code 11, 17, 23, 31 ms} at a mean free path of 1 block and
 * {@code 31, 47, 67, 97 ms} at 20 blocks. They slew by at most {@link #MAX_DELAY_SLEW_PER_SAMPLE} samples per
 * sample, which bends the pitch of the tail by less than 1 percent while the player walks between rooms.
 *
 * <p>The target decay follows Sabine with the mean free path in blocks as meters,
 * {@code RT60 = 0.04 * meanFreePath / meanAbsorption} clamped to [{@link #MIN_RT60_SECONDS},
 * {@link #MAX_RT60_SECONDS}]. Each line gets {@code min(0.78, 10^(-3 * delay / RT60))}, so with the orthogonal
 * Hadamard mix {@code 0.5 * [[1,1,1,1],[1,-1,1,-1],[1,1,-1,-1],[1,-1,-1,1]]} and unit-DC damping filters the
 * loop gain stays below 0.78 for any input. A one-pole low-pass in each loop darkens the tail more for
 * absorbing rooms (snow, wool) than for hard ones (stone, glass).
 *
 * <p>The four line outputs are encoded as plane waves from the four corners of a tetrahedron, which is a
 * physically valid diffuse field in ACN/SN3D.
 */
public final class HadamardFdnReverb {
    public static final int LINE_COUNT = 4;
    public static final float MAX_FEEDBACK_GAIN = 0.65F;
    public static final float MIN_RT60_SECONDS = 0.12F;
    public static final float MAX_RT60_SECONDS = 1.8F;
    public static final double MAX_DELAY_SLEW_PER_SAMPLE = 0.01;
    public static final float BRIGHT_DAMPING_HZ = 650.0F;
    public static final float DARK_DAMPING_HZ = 260.0F;

    private static final float[] SMALL_ROOM_DELAY_MILLIS = {13.0F, 19.0F, 27.0F, 37.0F};
    private static final float[] LARGE_ROOM_DELAY_MILLIS = {31.0F, 47.0F, 67.0F, 97.0F};
    private static final double[] MOD_RATE_HZ = {0.17, 0.23, 0.31, 0.41};
    private static final double[] MOD_DEPTH_MILLIS = {0.55, 0.68, 0.82, 0.96};
    private static final double[] MOD_INITIAL_PHASE = {0.0, 1.5707963, 3.1415926, 4.7123889};
    private static final int BUFFER_SIZE = 8192;
    private static final int BUFFER_MASK = BUFFER_SIZE - 1;
    private static final float INPUT_GAIN = 0.5F;
    private static final float OUTPUT_GAIN = 0.5F;
    private static final float DENORMAL_FLOOR = 1.0E-20F;
    private static final float IDLE_THRESHOLD = 1.0E-7F;
    private static final float TETRAHEDRON_AXIS = 0.57735026F;

    private final float sampleRate;
    private final float[] line0 = new float[BUFFER_SIZE];
    private final float[] line1 = new float[BUFFER_SIZE];
    private final float[] line2 = new float[BUFFER_SIZE];
    private final float[] line3 = new float[BUFFER_SIZE];
    private final double[] currentDelaySamples = new double[LINE_COUNT];
    private final double[] targetDelaySamples = new double[LINE_COUNT];
    private final double[] effectiveDelaySamples = new double[LINE_COUNT];
    private final double[] modPhase = new double[LINE_COUNT];
    private final float[] feedbackGain = new float[LINE_COUNT];
    private final double[] delayStart = new double[LINE_COUNT];
    private final double[] delayStep = new double[LINE_COUNT];

    private int writeIndex;
    private float dampCoefficient;
    private float damp0;
    private float damp1;
    private float damp2;
    private float damp3;
    private boolean idle;
    private int quietSamples;

    public HadamardFdnReverb(float sampleRate) {
        this.sampleRate = sampleRate;
        reset();
    }

    /**
     * Clears all delay lines, returns to the idle state and restores the default room.
     */
    public void reset() {
        clearLines();
        setRoom(AcousticFrame.MAX_MEAN_FREE_PATH, 0.78F);
    }

    private void clearLines() {
        Arrays.fill(line0, 0.0F);
        Arrays.fill(line1, 0.0F);
        Arrays.fill(line2, 0.0F);
        Arrays.fill(line3, 0.0F);
        writeIndex = 0;
        damp0 = 0.0F;
        damp1 = 0.0F;
        damp2 = 0.0F;
        damp3 = 0.0F;
        quietSamples = 0;
        idle = true;
        for (int line = 0; line < LINE_COUNT; line++) {
            modPhase[line] = MOD_INITIAL_PHASE[line];
            effectiveDelaySamples[line] = currentDelaySamples[line];
        }
    }

    /**
     * Updates the room. Cheap enough to call once per control sub-block.
     *
     * @param meanFreePath mean distance between reflections in blocks
     * @param meanAbsorption mean reflection absorption coefficient of the surrounding surfaces
     */
    public void setRoom(float meanFreePath, float meanAbsorption) {
        float freePath = clampFinite(meanFreePath, AcousticFrame.MIN_MEAN_FREE_PATH,
                AcousticFrame.MAX_MEAN_FREE_PATH, AcousticFrame.MAX_MEAN_FREE_PATH);
        float absorption = clampFinite(meanAbsorption, AcousticFrame.MIN_MEAN_ABSORPTION,
                AcousticFrame.MAX_MEAN_ABSORPTION, AcousticFrame.MAX_MEAN_ABSORPTION);
        float sizeBlend = (freePath - AcousticFrame.MIN_MEAN_FREE_PATH)
                / (AcousticFrame.MAX_MEAN_FREE_PATH - AcousticFrame.MIN_MEAN_FREE_PATH);
        float rt60 = clampFinite(0.04F * freePath / absorption, MIN_RT60_SECONDS, MAX_RT60_SECONDS,
                MIN_RT60_SECONDS);
        for (int line = 0; line < LINE_COUNT; line++) {
            float delayMillis = SMALL_ROOM_DELAY_MILLIS[line]
                    + (LARGE_ROOM_DELAY_MILLIS[line] - SMALL_ROOM_DELAY_MILLIS[line]) * sizeBlend;
            double delaySamples = delayMillis * 0.001 * sampleRate;
            targetDelaySamples[line] = delaySamples;
            if (idle) {
                currentDelaySamples[line] = delaySamples;
                double modSamples = Math.sin(modPhase[line]) * MOD_DEPTH_MILLIS[line] * 0.001 * sampleRate;
                effectiveDelaySamples[line] = Math.max(16.0, delaySamples + modSamples);
            }
            float gain = (float) Math.pow(10.0, -3.0 * (delayMillis * 0.001) / rt60);
            feedbackGain[line] = Math.min(MAX_FEEDBACK_GAIN, gain);
        }

        float absorptionBlend = (absorption - AcousticFrame.MIN_MEAN_ABSORPTION)
                / (AcousticFrame.MAX_MEAN_ABSORPTION - AcousticFrame.MIN_MEAN_ABSORPTION);
        float dampingHz = BRIGHT_DAMPING_HZ + (DARK_DAMPING_HZ - BRIGHT_DAMPING_HZ) * absorptionBlend;
        dampCoefficient = (float) (1.0 - Math.exp(-2.0 * Math.PI * dampingHz / sampleRate));
    }

    /**
     * Whether the network has fully decayed and is skipping work until it receives input again.
     */
    public boolean isIdle() {
        return idle;
    }

    /**
     * Runs the network over one span of an interleaved FOA buffer. The input of each frame is that frame's
     * W sample plus the matching mono sample, times the send linearly ramped from {@code sendStart} to
     * {@code sendEnd}. The tail is added back into all four FOA channels.
     *
     * @param mono mono signal that also excites the room, indexed by frame like the FOA buffer
     */
    public void processFoa(float[] foa, float[] mono, int frameOffset, int frameCount, float sendStart,
            float sendEnd) {
        if (sendStart <= 0.0F && sendEnd <= 0.0F && idle) {
            return;
        }
        idle = false;
        double blockSeconds = frameCount / (double) sampleRate;
        double invCount = frameCount > 0 ? 1.0 / frameCount : 0.0;
        double maxStep = MAX_DELAY_SLEW_PER_SAMPLE * frameCount;
        for (int line = 0; line < LINE_COUNT; line++) {
            double startDelay = effectiveDelaySamples[line];
            double current = currentDelaySamples[line];
            double target = targetDelaySamples[line];
            if (target > current + maxStep) {
                current = current + maxStep;
            } else if (target < current - maxStep) {
                current = current - maxStep;
            } else {
                current = target;
            }
            currentDelaySamples[line] = current;

            modPhase[line] += 2.0 * Math.PI * MOD_RATE_HZ[line] * blockSeconds;
            if (modPhase[line] > 2.0 * Math.PI) {
                modPhase[line] -= 2.0 * Math.PI;
            }
            double modSamples = Math.sin(modPhase[line]) * MOD_DEPTH_MILLIS[line] * 0.001 * sampleRate;
            double endDelay = Math.max(16.0, current + modSamples);
            effectiveDelaySamples[line] = endDelay;
            delayStart[line] = startDelay;
            delayStep[line] = (endDelay - startDelay) * invCount;
        }
        double d0 = delayStart[0];
        double d1 = delayStart[1];
        double d2 = delayStart[2];
        double d3 = delayStart[3];
        double dStep0 = delayStep[0];
        double dStep1 = delayStep[1];
        double dStep2 = delayStep[2];
        double dStep3 = delayStep[3];
        float send = sendStart;
        float sendStep = frameCount > 0 ? (sendEnd - sendStart) / frameCount : 0.0F;
        float gain0 = feedbackGain[0];
        float gain1 = feedbackGain[1];
        float gain2 = feedbackGain[2];
        float gain3 = feedbackGain[3];
        float damp = dampCoefficient;
        float peak = 0.0F;
        float lowPass0 = damp0;
        float lowPass1 = damp1;
        float lowPass2 = damp2;
        float lowPass3 = damp3;

        for (int frame = 0; frame < frameCount; frame++) {
            send += sendStep;
            d0 += dStep0;
            d1 += dStep1;
            d2 += dStep2;
            d3 += dStep3;
            int base = (frameOffset + frame) * FoaEncoder.FOA_CHANNELS;
            float input = (foa[base + FoaEncoder.CHANNEL_W] + mono[frameOffset + frame]) * send * INPUT_GAIN;

            float out0 = readLine(line0, d0);
            float out1 = readLine(line1, d1);
            float out2 = readLine(line2, d2);
            float out3 = readLine(line3, d3);

            lowPass0 += (out0 - lowPass0) * damp;
            lowPass1 += (out1 - lowPass1) * damp;
            lowPass2 += (out2 - lowPass2) * damp;
            lowPass3 += (out3 - lowPass3) * damp;

            float y0 = lowPass0 * gain0;
            float y1 = lowPass1 * gain1;
            float y2 = lowPass2 * gain2;
            float y3 = lowPass3 * gain3;
            float sum01 = y0 + y1;
            float diff01 = y0 - y1;
            float sum23 = y2 + y3;
            float diff23 = y2 - y3;
            float mixed0 = 0.5F * (sum01 + sum23);
            float mixed1 = 0.5F * (diff01 + diff23);
            float mixed2 = 0.5F * (sum01 - sum23);
            float mixed3 = 0.5F * (diff01 - diff23);

            line0[writeIndex] = flushDenormal(mixed0 + input);
            line1[writeIndex] = flushDenormal(mixed1 + input);
            line2[writeIndex] = flushDenormal(mixed2 + input);
            line3[writeIndex] = flushDenormal(mixed3 + input);
            writeIndex = (writeIndex + 1) & BUFFER_MASK;

            float tap0 = lowPass0 * OUTPUT_GAIN;
            float tap1 = lowPass1 * OUTPUT_GAIN;
            float tap2 = lowPass2 * OUTPUT_GAIN;
            float tap3 = lowPass3 * OUTPUT_GAIN;
            // Tetrahedron corners in world space: (+,+,+), (+,-,-), (-,+,-), (-,-,+).
            float worldX = TETRAHEDRON_AXIS * (tap0 + tap1 - tap2 - tap3);
            float worldY = TETRAHEDRON_AXIS * (tap0 - tap1 + tap2 - tap3);
            float worldZ = TETRAHEDRON_AXIS * (tap0 - tap1 - tap2 + tap3);
            foa[base + FoaEncoder.CHANNEL_W] += tap0 + tap1 + tap2 + tap3;
            foa[base + FoaEncoder.CHANNEL_Y] -= worldX;
            foa[base + FoaEncoder.CHANNEL_Z] += worldY;
            foa[base + FoaEncoder.CHANNEL_X] -= worldZ;

            float magnitude = Math.abs(lowPass0) + Math.abs(lowPass1) + Math.abs(lowPass2) + Math.abs(lowPass3)
                    + Math.abs(input);
            if (magnitude > peak) {
                peak = magnitude;
            }
        }
        damp0 = lowPass0;
        damp1 = lowPass1;
        damp2 = lowPass2;
        damp3 = lowPass3;

        if (sendEnd <= 0.0F && peak < IDLE_THRESHOLD) {
            quietSamples += frameCount;
            if (quietSamples >= BUFFER_SIZE) {
                clearLines();
            }
        } else {
            quietSamples = 0;
        }
    }

    private float readLine(float[] line, double delaySamples) {
        double readPosition = writeIndex + BUFFER_SIZE - delaySamples;
        int whole = (int) readPosition;
        float fraction = (float) (readPosition - whole);
        float first = line[whole & BUFFER_MASK];
        float second = line[(whole + 1) & BUFFER_MASK];
        return first + (second - first) * fraction;
    }

    private static float flushDenormal(float value) {
        if (value > -DENORMAL_FLOOR && value < DENORMAL_FLOOR) {
            return 0.0F;
        }
        return value;
    }

    private static float clampFinite(float value, float minimum, float maximum, float fallback) {
        if (!Float.isFinite(value)) {
            return fallback;
        }
        if (value < minimum) {
            return minimum;
        }
        if (value > maximum) {
            return maximum;
        }
        return value;
    }
}
