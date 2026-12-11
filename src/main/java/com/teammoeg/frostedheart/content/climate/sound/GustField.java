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
 * Shared control-rate gust field that drives every layer of the storm synthesizer, so all layers surge together.
 *
 * <p>Two Ornstein-Uhlenbeck processes, a macro gust ({@code tau = 5.0 s, sigma = 0.35}) and a micro squall
 * ({@code tau = 0.55 s, sigma = 0.22}), each advance as
 * {@code g += (dt / tau) * (-g) + sigma * sqrt(2 * dt / tau) * xi} with {@code xi ~ N(0, 1)}.
 * Their sum passes an asymmetric one-pole smoother (attack {@code 0.25 s}, release {@code 1.6 s}), so gusts
 * hit fast and die slowly. The result is {@link #envelope()}.
 *
 * <p>The gust factor {@code 0.65 + 0.55 * envelope}, floored at 0, scales the smoothed wind:
 * {@code uEff = clamp(windNorm * gustFactor, 0, 1.4)}. At {@code windNorm = 1} this gives about 9 dB between
 * the 10th and 90th percentile of the {@code pow(uEff, 1.6)} bed gain, so long blizzards breathe.
 *
 * <p>A history ring of gust factors gives lagged taps up to {@link #MAX_LAG_SECONDS}, so the octahedral lobes
 * and the foliage layer hear the same gust at staggered times.
 */
public final class GustField {
    public static final float MACRO_TAU_SECONDS = 3.2F;
    public static final float MACRO_SIGMA = 0.34F;
    public static final float MICRO_TAU_SECONDS = 0.55F;
    public static final float MICRO_SIGMA = 0.22F;
    public static final float ATTACK_SECONDS = 0.22F;
    public static final float RELEASE_SECONDS = 1.25F;
    public static final float GUST_FACTOR_BASE = 0.80F;
    public static final float GUST_FACTOR_DEPTH = 0.50F;
    public static final float MIN_GUST_FACTOR = 0.50F;
    public static final float MAX_EFFECTIVE_SPEED = 1.4F;
    /** Time constant that removes the 20 Hz steps of the published wind level. */
    public static final float WIND_SMOOTHING_SECONDS = 0.5F;
    public static final float MAX_LAG_SECONDS = 0.68F;

    private static final int HISTORY_SIZE = 1024;
    private static final int HISTORY_MASK = HISTORY_SIZE - 1;
    private static final float SETTLE_EPSILON = 1.0E-5F;
    private static final float FLOOR_KNEE_WIDTH = 0.07F;

    private final FastNoiseRng rng;
    private final long seed;
    private final double stepSeconds;
    private final float macroDecay;
    private final float macroDrive;
    private final float microDecay;
    private final float microDrive;
    private final float attackCoefficient;
    private final float releaseCoefficient;
    private final float windCoefficient;
    private final float[] gustFactorHistory = new float[HISTORY_SIZE];

    private int historyHead;
    private float macro;
    private float micro;
    private float envelope;
    private float smoothedWind;
    private float gustFactor;
    private boolean windInitialized;

    /**
     * @param stepSeconds control interval between {@link #step(float)} calls
     */
    public GustField(long seed, double stepSeconds) {
        if (!(stepSeconds > 0.0) || HISTORY_SIZE * stepSeconds < MAX_LAG_SECONDS) {
            throw new IllegalArgumentException("Gust field step must be positive and cover the maximum lag");
        }
        this.seed = seed;
        this.stepSeconds = stepSeconds;
        this.rng = new FastNoiseRng(seed);
        this.macroDecay = (float) (stepSeconds / MACRO_TAU_SECONDS);
        this.macroDrive = (float) (MACRO_SIGMA * Math.sqrt(2.0 * stepSeconds / MACRO_TAU_SECONDS));
        this.microDecay = (float) (stepSeconds / MICRO_TAU_SECONDS);
        this.microDrive = (float) (MICRO_SIGMA * Math.sqrt(2.0 * stepSeconds / MICRO_TAU_SECONDS));
        this.attackCoefficient = (float) (1.0 - Math.exp(-stepSeconds / ATTACK_SECONDS));
        this.releaseCoefficient = (float) (1.0 - Math.exp(-stepSeconds / RELEASE_SECONDS));
        this.windCoefficient = (float) (1.0 - Math.exp(-stepSeconds / WIND_SMOOTHING_SECONDS));
        reset();
    }

    /**
     * Restarts the gust field from its seed with a calm, unbiased state.
     */
    public void reset() {
        rng.setSeed(seed);
        macro = 0.0F;
        micro = 0.0F;
        envelope = 0.0F;
        smoothedWind = 0.0F;
        windInitialized = false;
        gustFactor = GUST_FACTOR_BASE;
        historyHead = 0;
        for (int i = 0; i < HISTORY_SIZE; i++) {
            gustFactorHistory[i] = GUST_FACTOR_BASE;
        }
    }

    /**
     * Advances the gust field by one control interval.
     *
     * @param windNorm target wind level in [0, 1], smoothed here over {@link #WIND_SMOOTHING_SECONDS}
     */
    public void step(float windNorm) {
        float target = Float.isFinite(windNorm) ? Math.max(0.0F, Math.min(1.0F, windNorm)) : 0.0F;
        if (!windInitialized) {
            smoothedWind = target;
            windInitialized = true;
        } else {
            smoothedWind += (target - smoothedWind) * windCoefficient;
            if (Math.abs(target - smoothedWind) < SETTLE_EPSILON) {
                smoothedWind = target;
            }
        }

        macro += -macro * macroDecay + macroDrive * rng.nextGaussian();
        micro += -micro * microDecay + microDrive * rng.nextGaussian();
        float excursion = macro + micro;
        float coefficient = excursion > envelope ? attackCoefficient : releaseCoefficient;
        envelope += (excursion - envelope) * coefficient;

        float rawFactor = GUST_FACTOR_BASE + GUST_FACTOR_DEPTH * envelope;
        gustFactor = softFloor(rawFactor, MIN_GUST_FACTOR, FLOOR_KNEE_WIDTH);
        historyHead = (historyHead + 1) & HISTORY_MASK;
        gustFactorHistory[historyHead] = gustFactor;
    }

    private static float softFloor(float value, float floor, float knee) {
        float excess = value - floor;
        if (excess > 4.0F * knee) {
            return value;
        }
        if (excess < -4.0F * knee) {
            return floor;
        }
        return floor + knee * (float) Math.log1p(Math.exp(excess / knee));
    }

    /**
     * Converts a lag in seconds to whole control steps, clamped to the history length.
     */
    public int lagSteps(double lagSeconds) {
        long steps = Math.round(lagSeconds / stepSeconds);
        if (steps < 0L) {
            return 0;
        }
        return (int) Math.min(steps, HISTORY_SIZE - 1);
    }

    /**
     * Gust factor from {@code lagSteps} control steps ago.
     */
    public float gustFactorDelayed(int lagSteps) {
        return gustFactorHistory[(historyHead - lagSteps) & HISTORY_MASK];
    }

    /**
     * Effective wind speed in [0, {@link #MAX_EFFECTIVE_SPEED}] using the gust factor from {@code lagSteps} ago.
     */
    public float effectiveSpeedDelayed(int lagSteps) {
        return Math.min(MAX_EFFECTIVE_SPEED, smoothedWind * gustFactorDelayed(lagSteps));
    }

    public float effectiveSpeed() {
        return Math.min(MAX_EFFECTIVE_SPEED, smoothedWind * gustFactor);
    }

    public float gustFactor() {
        return gustFactor;
    }

    public float envelope() {
        return envelope;
    }

    public float macro() {
        return macro;
    }

    public float micro() {
        return micro;
    }

    public float smoothedWind() {
        return smoothedWind;
    }

    public double stepSeconds() {
        return stepSeconds;
    }
}
