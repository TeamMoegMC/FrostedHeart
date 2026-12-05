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

/**
 * Andrew Simper's trapezoidal (TPT) state variable filter with simultaneous low, band and high outputs.
 * It matches the bilinear transform response up to Nyquist and stays stable when the cutoff is modulated
 * quickly, which is why every resonator and crossover of the weather synthesizer uses it.
 * State and coefficients are doubles so low cutoffs keep their precision.
 *
 * <p>Equations, with {@code g = tan(pi * fc / fs)} and {@code k = 1 / Q}:
 * <pre>
 * a1 = 1 / (1 + g * (g + k)),  a2 = g * a1,  a3 = g * a2
 * v3 = v0 - ic2eq
 * v1 = a1 * ic1eq + a2 * v3
 * v2 = ic2eq + a2 * ic1eq + a3 * v3
 * ic1eq = 2 * v1 - ic1eq,  ic2eq = 2 * v2 - ic2eq
 * low = v2,  band = v1,  normalizedBand = k * v1,  high = v0 - k * v1 - v2
 * </pre>
 * {@code normalizedBand} has a 0 dB peak at any Q, so raising Q never raises the output level.
 */
public final class CytomicSvf {
    public static final double MIN_Q = 0.5;
    public static final double MAX_Q = 16.0;
    /** Lowest cutoff as a fraction of the sample rate, about 20 Hz at 48 kHz. */
    public static final double MIN_CUTOFF_RATIO = 0.0004;
    /** Highest cutoff as a fraction of the sample rate. */
    public static final double MAX_CUTOFF_RATIO = 0.45;

    private double a1;
    private double a2;
    private double a3;
    private double k;
    private double ic1eq;
    private double ic2eq;
    private double lastInput;
    private double lastBand;
    private double lastLow;

    public CytomicSvf() {
        setCoefficients(1000.0, 0.70710678, AudioRingBuffer.SAMPLE_RATE);
    }

    /**
     * Sets cutoff and Q. The cutoff is clamped to [{@link #MIN_CUTOFF_RATIO}, {@link #MAX_CUTOFF_RATIO}] of the
     * sample rate and Q to [{@link #MIN_Q}, {@link #MAX_Q}]. Filter state is kept so the cutoff can move
     * while audio runs.
     */
    public void setCoefficients(double cutoffHz, double q, double sampleRate) {
        double minimumCutoff = MIN_CUTOFF_RATIO * sampleRate;
        double maximumCutoff = MAX_CUTOFF_RATIO * sampleRate;
        double cutoff = Double.isFinite(cutoffHz) ? cutoffHz : minimumCutoff;
        if (cutoff < minimumCutoff) {
            cutoff = minimumCutoff;
        } else if (cutoff > maximumCutoff) {
            cutoff = maximumCutoff;
        }
        double clampedQ = Double.isFinite(q) ? q : MIN_Q;
        if (clampedQ < MIN_Q) {
            clampedQ = MIN_Q;
        } else if (clampedQ > MAX_Q) {
            clampedQ = MAX_Q;
        }
        double g = Math.tan(Math.PI * cutoff / sampleRate);
        k = 1.0 / clampedQ;
        a1 = 1.0 / (1.0 + g * (g + k));
        a2 = g * a1;
        a3 = g * a2;
    }

    /**
     * Clears the integrator state.
     */
    public void reset() {
        ic1eq = 0.0;
        ic2eq = 0.0;
        lastInput = 0.0;
        lastBand = 0.0;
        lastLow = 0.0;
    }

    /**
     * Advances the filter by one sample. Read the outputs with {@link #low()}, {@link #band()},
     * {@link #normalizedBand()} and {@link #high()}.
     */
    public void process(float input) {
        double v0 = input;
        double v3 = v0 - ic2eq;
        double v1 = a1 * ic1eq + a2 * v3;
        double v2 = ic2eq + a2 * ic1eq + a3 * v3;
        ic1eq = 2.0 * v1 - ic1eq;
        ic2eq = 2.0 * v2 - ic2eq;
        lastInput = v0;
        lastBand = v1;
        lastLow = v2;
    }

    /**
     * Advances one sample and returns the low-pass output.
     */
    public float processLow(float input) {
        process(input);
        return (float) lastLow;
    }

    /**
     * Advances one sample and returns the high-pass output.
     */
    public float processHigh(float input) {
        process(input);
        return high();
    }

    /**
     * Advances one sample and returns the band-pass output with a 0 dB peak.
     */
    public float processNormalizedBand(float input) {
        process(input);
        return (float) (k * lastBand);
    }

    /**
     * Replaces the first {@code count} samples of the buffer with the low-pass output.
     */
    public void lowPassInPlace(float[] buffer, int count) {
        double state1 = ic1eq;
        double state2 = ic2eq;
        double v0 = lastInput;
        double v1 = lastBand;
        double v2 = lastLow;
        for (int i = 0; i < count; i++) {
            v0 = buffer[i];
            double v3 = v0 - state2;
            v1 = a1 * state1 + a2 * v3;
            v2 = state2 + a2 * state1 + a3 * v3;
            state1 = 2.0 * v1 - state1;
            state2 = 2.0 * v2 - state2;
            buffer[i] = (float) v2;
        }
        storeBlockState(state1, state2, v0, v1, v2);
    }

    /**
     * Replaces the first {@code count} samples of the buffer with the 0 dB band-pass output.
     */
    public void normalizedBandInPlace(float[] buffer, int count) {
        double state1 = ic1eq;
        double state2 = ic2eq;
        double v0 = lastInput;
        double v1 = lastBand;
        double v2 = lastLow;
        for (int i = 0; i < count; i++) {
            v0 = buffer[i];
            double v3 = v0 - state2;
            v1 = a1 * state1 + a2 * v3;
            v2 = state2 + a2 * state1 + a3 * v3;
            state1 = 2.0 * v1 - state1;
            state2 = 2.0 * v2 - state2;
            buffer[i] = (float) (k * v1);
        }
        storeBlockState(state1, state2, v0, v1, v2);
    }

    /**
     * Adds {@code boost} times the low-pass output to each sample, which makes a low shelf of
     * {@code 20 * log10(1 + boost)} dB below the cutoff.
     */
    public void lowShelfInPlace(float[] buffer, int count, float boost) {
        double state1 = ic1eq;
        double state2 = ic2eq;
        double v0 = lastInput;
        double v1 = lastBand;
        double v2 = lastLow;
        for (int i = 0; i < count; i++) {
            v0 = buffer[i];
            double v3 = v0 - state2;
            v1 = a1 * state1 + a2 * v3;
            v2 = state2 + a2 * state1 + a3 * v3;
            state1 = 2.0 * v1 - state1;
            state2 = 2.0 * v2 - state2;
            buffer[i] = (float) (v0 + boost * v2);
        }
        storeBlockState(state1, state2, v0, v1, v2);
    }

    /**
     * Replaces the first {@code count} samples of the buffer with the low-pass output and writes the high-pass
     * output of the same samples to {@code highOut}.
     */
    public void splitInPlace(float[] buffer, float[] highOut, int count) {
        double state1 = ic1eq;
        double state2 = ic2eq;
        double v0 = lastInput;
        double v1 = lastBand;
        double v2 = lastLow;
        for (int i = 0; i < count; i++) {
            v0 = buffer[i];
            double v3 = v0 - state2;
            v1 = a1 * state1 + a2 * v3;
            v2 = state2 + a2 * state1 + a3 * v3;
            state1 = 2.0 * v1 - state1;
            state2 = 2.0 * v2 - state2;
            buffer[i] = (float) v2;
            highOut[i] = (float) (v0 - k * v1 - v2);
        }
        storeBlockState(state1, state2, v0, v1, v2);
    }

    private void storeBlockState(double state1, double state2, double v0, double v1, double v2) {
        ic1eq = state1;
        ic2eq = state2;
        lastInput = v0;
        lastBand = v1;
        lastLow = v2;
    }

    public float low() {
        return (float) lastLow;
    }

    public float band() {
        return (float) lastBand;
    }

    public float normalizedBand() {
        return (float) (k * lastBand);
    }

    public float high() {
        return (float) (lastInput - k * lastBand - lastLow);
    }

    /**
     * Equivalent noise bandwidth in Hz of the normalized band-pass output, {@code pi * fc / (2 * Q)}.
     */
    public static double bandPassNoiseBandwidth(double cutoffHz, double q) {
        return Math.PI * cutoffHz / (2.0 * q);
    }

    /**
     * Equivalent noise bandwidth in Hz of the low-pass output, {@code pi * fc * Q / 2}.
     */
    public static double lowPassNoiseBandwidth(double cutoffHz, double q) {
        return Math.PI * cutoffHz * q / 2.0;
    }
}
