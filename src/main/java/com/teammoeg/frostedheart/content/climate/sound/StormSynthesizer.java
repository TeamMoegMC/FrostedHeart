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
 * Procedural winter storm synthesizer that renders the {@link AcousticFrame} into world-fixed ACN/SN3D FOA plus the
 * narrow-aperture mono spot emitter. It is pure Java, allocates nothing after construction, and runs on the
 * synthesis thread only.
 *
 * <p>Parameters update every {@link #CONTROL_INTERVAL} samples and gains ramp linearly per sample in between.
 * One shared {@link GustField} drives every layer:
 * <ul>
 * <li>Broadband bed: six octahedral lobes with independent noise, pink tilt, a 120 Hz warmth shelf and a 25 Hz
 * high-pass, split by a 400 Hz / 2500 Hz Linkwitz-Riley crossover and weighted by {@code sqrt(octLow/octMid/octHigh)}. Each lobe hears the
 * gust at its own lag ({@code 0, 150, 260, 380, 510, 640 ms}) and scales as {@code pow(uEff, 1.6)}. Gusts also
 * brighten the mid and high bands, and exposed lobes facing upwind are slightly louder.</li>
 * <li>Headwind buffeting: 110 Hz low-passed noise in W when facing into exposed wind, with a 4 to 10 Hz squall
 * envelope.</li>
 * <li>Aeroacoustics: two velocity-gated Aeolian whistles ({@code uCrit = 0.55, 0.85}) at 320 to 1150 Hz scaled by
 * {@code edgeFactor * (0.25 + 0.75 * apertureNarrowness)}, and one 75 to 210 Hz cavity moan scaled by
 * {@code apertureNarrowness * portalGain}, all from the portal direction.</li>
 * <li>Blowing snow hiss: 3.8 to 8 kHz grain hiss outdoors, and a 2.2 to 5.5 kHz trace through windows and
 * portals indoors. It is exactly zero when it is too warm to snow or {@code blowingAmount < 0.02}.</li>
 * <li>Foliage: two fluttering band-pass voices at 1.35 kHz and 3.6 kHz from the foliage direction, driven by the
 * gust 300 ms late.</li>
 * <li>Interior coloration: {@link HadamardFdnReverb} fed with the FOA W and spot signals times
 * {@code enclosure * (1 - meanAbsorption)}.</li>
 * <li>Spot emitter: its own noise streams carry {@code spotMid}, {@code spotHigh}, {@code spotHiss} and
 * {@code spotShare} of the whistles, so FOA and spot never play the same noise and the total power is
 * conserved.</li>
 * </ul>
 * The output stage applies a presence dip of up to -2.5 dB at 1.8 kHz scaled by {@code enclosure}, a 350 Hz
 * low-pass when underwater, and a soft tanh peak guard above 0.85.
 *
 * <p>Probe magnitudes ({@code octLow/octMid/octHigh}, {@code portalGain}, {@code foliageGain},
 * {@code windowHissGain} and the spot shares) are energy fractions. Their square roots are used as amplitudes.
 * Geometry parameters follow their targets with an 80 ms time constant, or close in 20 ms and open in 45 ms for
 * 250 ms after {@code snapGeneration} changes.
 */
public final class StormSynthesizer implements StormAudioProducer {
    public static final long DEFAULT_SEED = 0x5EEDF00DL;
    public static final int CONTROL_INTERVAL = 32;
    public static final double CONTROL_SECONDS = CONTROL_INTERVAL / (double) AudioRingBuffer.SAMPLE_RATE;
    public static final float SAMPLE_RATE = AudioRingBuffer.SAMPLE_RATE;
    public static final float CONTROL_RATE = SAMPLE_RATE / CONTROL_INTERVAL;

    public static final float CLOSE_SECONDS = 0.020F;
    public static final float OPEN_SECONDS = 0.045F;
    public static final float MOVE_SECONDS = 0.080F;
    public static final float SNAP_HOLD_SECONDS = 0.25F;
    public static final float WEATHER_SECONDS = 0.5F;
    public static final float BUFFET_SECONDS = 0.05F;

    public static final float BED_LEVEL = 0.16F;
    public static final float BED_GAIN_EXPONENT = 1.6F;
    public static final float CROSSOVER_LOW_HZ = 400.0F;
    public static final float CROSSOVER_HIGH_HZ = 2500.0F;
    public static final float CROSSOVER_Q = 0.5F;
    public static final float WARMTH_SHELF_HZ = 120.0F;
    public static final float WARMTH_SHELF_BOOST = 0.41F;
    public static final float MID_TILT_FLOOR = 0.55F;
    public static final float HIGH_TILT_FLOOR = 0.25F;
    public static final float UPWIND_BIAS = 0.35F;

    public static final float BUFFET_LEVEL = 0.10F;
    public static final float BUFFET_CUTOFF_HZ = 110.0F;

    public static final float AERO_LEVEL = 0.08F;
    public static final float AERO_GATE_WIDTH = 0.22F;
    public static final float AERO_MIN_HZ = 320.0F;
    public static final float AERO_MAX_HZ = 1150.0F;
    public static final float AERO_MAX_Q = 13.0F;
    public static final float AERO_MIN_Q = 6.0F;
    public static final float AERO_PITCH_WANDER = 0.04F;
    public static final float MOAN_LEVEL = 0.08F;
    public static final float MOAN_MIN_HZ = 75.0F;
    public static final float MOAN_MAX_HZ = 210.0F;
    public static final float MOAN_Q = 4.5F;

    public static final float HISS_LEVEL = 0.035F;
    public static final float INDOOR_HISS_LEVEL = 0.018F;
    public static final float MIN_BLOWING_FOR_HISS = 0.02F;
    public static final float HISS_MIN_HZ = 3800.0F;
    public static final float HISS_MAX_HZ = 8000.0F;
    public static final float HISS_Q = 0.9F;
    public static final float INDOOR_HISS_HZ = 3480.0F;
    public static final float INDOOR_HISS_Q = 1.05F;

    public static final float FOLIAGE_LEVEL = 0.10F;
    public static final float FOLIAGE_LAG_SECONDS = 0.30F;

    public static final float REVERB_SEND_LEVEL = 1.0F;
    public static final float PRESENCE_DIP_HZ = 1800.0F;
    public static final float PRESENCE_DIP_Q = 0.8F;
    public static final float PRESENCE_DIP_DEPTH = -0.2501F;
    public static final float UNDERWATER_CUTOFF_HZ = 350.0F;
    public static final float UNDERWATER_GAIN = 1.4F;
    public static final float LIMIT_THRESHOLD = 0.85F;

    private static final float[] LOBE_LAG_SECONDS = {0.0F, 0.15F, 0.26F, 0.38F, 0.51F, 0.64F};
    private static final float[] AERO_CRITICAL_SPEED = {0.55F, 0.85F};
    private static final float[] AERO_HZ_PER_SPEED = {620.0F, 900.0F};
    private static final float[] FOLIAGE_HZ = {1350.0F, 3600.0F};
    private static final float[] FOLIAGE_Q = {1.2F, 1.4F};
    private static final int OUTDOOR_HISS_STREAMS = 3;
    private static final int HISS_WINDOW = 3;
    private static final int HISS_PORTAL = 4;
    private static final int HISS_SPOT = 5;
    private static final int HISS_VOICES = 6;
    private static final float HISS_DOWN_TILT = 0.35F;
    private static final float GUST_FACTOR_REFERENCE = 0.73F;
    private static final float MAX_HISS_GUST = 3.0F;
    private static final float GRAIN_FLOOR = 0.4F;
    private static final float GRAIN_DEPTH = 0.6F;
    // RMS of GRAIN_FLOOR + GRAIN_DEPTH * a^2 for unit Gaussian a.
    private static final float GRAIN_ENVELOPE_RMS = 1.3115F;
    private static final float FOLIAGE_SPREAD = 0.45F;
    private static final float SETTLE_EPSILON = 1.0E-5F;
    private static final float MIN_DIRECTION_LENGTH_SQUARED = 1.0E-8F;
    private static final long STREAM_SEED_STRIDE = 0x9E3779B97F4A7C15L;
    /** One-pole high-pass at 25 Hz that keeps inaudible rumble from eating limiter headroom. */
    private static final float SUBSONIC_COEFFICIENT = (float) (1.0 - Math.exp(-2.0 * Math.PI * 25.0 / SAMPLE_RATE));
    /** Scales the bed noise chain to unit RMS. Measured once when the class loads. */
    private static final float BED_NOISE_NORMALIZATION = measureBedNoiseNormalization();

    private final long seed;
    private final GustField gust;
    private final FastNoiseRng controlNoise;
    private final BedVoice[] lobes = new BedVoice[AcousticFrame.OCT_FACE_COUNT];
    private final BedVoice spotBed;
    private final ResonatorVoice buffet;
    private final ResonatorVoice[] whistles = new ResonatorVoice[2];
    private final ResonatorVoice spotWhistle;
    private final ResonatorVoice moan;
    private final HissVoice[] hiss = new HissVoice[HISS_VOICES];
    private final ResonatorVoice[] foliage = new ResonatorVoice[2];
    private final HadamardFdnReverb reverb = new HadamardFdnReverb(SAMPLE_RATE);
    private final CytomicSvf squallFilter = new CytomicSvf();
    private final CytomicSvf[] flutterFilters = {new CytomicSvf(), new CytomicSvf()};
    private final CytomicSvf[] dipFilters = new CytomicSvf[FoaEncoder.FOA_CHANNELS];
    private final CytomicSvf[] underwaterFilters = new CytomicSvf[FoaEncoder.FOA_CHANNELS];
    private final CytomicSvf spotDipFilter = new CytomicSvf();
    private final CytomicSvf spotUnderwaterFilter = new CytomicSvf();
    private final float[] scratch = new float[CONTROL_INTERVAL];
    private final float[] splitScratch = new float[CONTROL_INTERVAL];
    private final float[] trebleScratch = new float[CONTROL_INTERVAL];
    private final int[] lobeLagSteps = new int[AcousticFrame.OCT_FACE_COUNT];
    private final int foliageLagSteps;

    private final float moveCoefficient;
    private final float closeCoefficient;
    private final float openCoefficient;
    private final float weatherCoefficient;
    private final float buffetCoefficient;
    private final int snapHoldSteps;
    private final float wanderCoefficient;
    private final float wanderNormalization;
    private final float squallNormalization;
    private final float flutterNormalization;
    private final float buffetNormalization;

    // Smoothed geometry
    private final float[] lobeLowAmp = new float[AcousticFrame.OCT_FACE_COUNT];
    private final float[] lobeMidAmp = new float[AcousticFrame.OCT_FACE_COUNT];
    private final float[] lobeHighAmp = new float[AcousticFrame.OCT_FACE_COUNT];
    private float spotMidAmp;
    private float spotHighAmp;
    private float spotHissAmp;
    private float spotShare;
    private float portalAmp;
    private float logPortalCutoff;
    private float narrowness;
    private float foliageAmp;
    private float windowHissAmp;
    private float lee;
    private float edge;
    private float enclosure;
    private float absorption;
    private float underwaterMix;
    private final float[] portalDir = new float[3];
    private final float[] foliageDir = new float[3];
    private final float[] windowHissDir = new float[3];
    private final float[] spotDir = new float[3];
    private final float[] targetDir = new float[3];

    // Smoothed weather
    private float windDirX;
    private float windDirZ;
    private float hissDrive;
    private float storm;
    private float buffetBeta;

    // Control-rate modulators and per-block settings
    private final float[] pitchWander = new float[2];
    private double moanPhase;
    private float dipDepth;
    private float underwaterRamp;
    private boolean dipActive;
    private boolean underwaterActive;
    private int lastSnapGeneration;
    private int snapStepsRemaining;
    private boolean initialized;
    private float bedSetting;
    private float aeroSetting;
    private float hissSetting;
    private float foliageSetting;
    private float reverbSetting;
    private float buffetSetting;
    private float reverbSend;

    public StormSynthesizer() {
        this(DEFAULT_SEED);
    }

    public StormSynthesizer(long seed) {
        this.seed = seed;
        this.gust = new GustField(streamSeed(0), CONTROL_SECONDS);
        this.controlNoise = new FastNoiseRng(streamSeed(1));
        for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
            lobes[face] = new BedVoice(streamSeed(2 + face), BED_NOISE_NORMALIZATION);
            lobeLagSteps[face] = gust.lagSteps(LOBE_LAG_SECONDS[face]);
        }
        spotBed = new BedVoice(streamSeed(8), BED_NOISE_NORMALIZATION);
        buffet = new ResonatorVoice(streamSeed(9));
        whistles[0] = new ResonatorVoice(streamSeed(10));
        whistles[1] = new ResonatorVoice(streamSeed(11));
        spotWhistle = new ResonatorVoice(streamSeed(12));
        moan = new ResonatorVoice(streamSeed(13));
        for (int voice = 0; voice < HISS_VOICES; voice++) {
            hiss[voice] = new HissVoice(streamSeed(14 + voice));
        }
        foliage[0] = new ResonatorVoice(streamSeed(20));
        foliage[1] = new ResonatorVoice(streamSeed(21));
        buffetNormalization = audioNormalization(CytomicSvf.lowPassNoiseBandwidth(BUFFET_CUTOFF_HZ, 0.70710678));
        for (int channel = 0; channel < FoaEncoder.FOA_CHANNELS; channel++) {
            dipFilters[channel] = new CytomicSvf();
            underwaterFilters[channel] = new CytomicSvf();
        }
        foliageLagSteps = gust.lagSteps(FOLIAGE_LAG_SECONDS);

        moveCoefficient = timeCoefficient(MOVE_SECONDS);
        closeCoefficient = timeCoefficient(CLOSE_SECONDS);
        openCoefficient = timeCoefficient(OPEN_SECONDS);
        weatherCoefficient = timeCoefficient(WEATHER_SECONDS);
        buffetCoefficient = timeCoefficient(BUFFET_SECONDS);
        snapHoldSteps = (int) Math.ceil(SNAP_HOLD_SECONDS / CONTROL_SECONDS);

        wanderCoefficient = (float) (1.0 - Math.exp(-2.0 * Math.PI * 1.5 * CONTROL_SECONDS));
        wanderNormalization = (float) Math.sqrt((2.0 - wanderCoefficient) / wanderCoefficient);
        squallNormalization = controlBandNormalization(7.0, 0.7);
        flutterNormalization = controlBandNormalization(6.5, 0.8);
        reset();
    }

    @Override
    public void reset() {
        gust.reset();
        controlNoise.setSeed(streamSeed(1));
        for (BedVoice lobe : lobes) {
            lobe.reset();
        }
        spotBed.reset();
        buffet.reset();
        buffet.setLowPass(BUFFET_CUTOFF_HZ);
        for (ResonatorVoice whistle : whistles) {
            whistle.reset();
        }
        spotWhistle.reset();
        moan.reset();
        for (HissVoice voice : hiss) {
            voice.reset();
        }
        for (int voice = 0; voice < 2; voice++) {
            foliage[voice].reset();
            flutterFilters[voice].reset();
            flutterFilters[voice].setCoefficients(6.5, 0.8, CONTROL_RATE);
            pitchWander[voice] = 0.0F;
        }
        squallFilter.reset();
        squallFilter.setCoefficients(7.0, 0.7, CONTROL_RATE);
        reverb.reset();
        for (int channel = 0; channel < FoaEncoder.FOA_CHANNELS; channel++) {
            dipFilters[channel].reset();
            dipFilters[channel].setCoefficients(PRESENCE_DIP_HZ, PRESENCE_DIP_Q, SAMPLE_RATE);
            underwaterFilters[channel].reset();
            underwaterFilters[channel].setCoefficients(UNDERWATER_CUTOFF_HZ, 0.70710678, SAMPLE_RATE);
        }
        spotDipFilter.reset();
        spotDipFilter.setCoefficients(PRESENCE_DIP_HZ, PRESENCE_DIP_Q, SAMPLE_RATE);
        spotUnderwaterFilter.reset();
        spotUnderwaterFilter.setCoefficients(UNDERWATER_CUTOFF_HZ, 0.70710678, SAMPLE_RATE);

        Arrays.fill(lobeLowAmp, 0.0F);
        Arrays.fill(lobeMidAmp, 0.0F);
        Arrays.fill(lobeHighAmp, 0.0F);
        spotMidAmp = 0.0F;
        spotHighAmp = 0.0F;
        spotHissAmp = 0.0F;
        spotShare = 0.0F;
        portalAmp = 0.0F;
        logPortalCutoff = (float) Math.log(AcousticFrame.MAX_PORTAL_CUTOFF_HZ);
        narrowness = 0.0F;
        foliageAmp = 0.0F;
        windowHissAmp = 0.0F;
        lee = 0.0F;
        edge = 0.0F;
        enclosure = 0.0F;
        absorption = AcousticFrame.MAX_MEAN_ABSORPTION;
        underwaterMix = 0.0F;
        setVector(portalDir, 0.0F, 0.0F, -1.0F);
        setVector(foliageDir, 0.0F, 1.0F, 0.0F);
        setVector(windowHissDir, 0.0F, 0.0F, -1.0F);
        setVector(spotDir, 0.0F, 0.0F, -1.0F);
        windDirX = 1.0F;
        windDirZ = 0.0F;
        hissDrive = 0.0F;
        storm = 0.0F;
        buffetBeta = 0.0F;
        moanPhase = 0.0;
        dipDepth = 0.0F;
        underwaterRamp = 0.0F;
        dipActive = false;
        underwaterActive = false;
        lastSnapGeneration = 0;
        snapStepsRemaining = 0;
        initialized = false;
        reverbSend = 0.0F;
    }

    @Override
    public boolean renderBlock(AcousticFrame frame, float[] foaOut, float[] spotMonoOut, int frameCount) {
        Arrays.fill(foaOut, 0, frameCount * FoaEncoder.FOA_CHANNELS, 0.0F);
        Arrays.fill(spotMonoOut, 0, frameCount, 0.0F);
        if (frame == null || frameCount <= 0) {
            return false;
        }
        readSettings();
        if (!initialized) {
            initializeFrom(frame);
        }
        if (frame.snapGeneration != lastSnapGeneration) {
            lastSnapGeneration = frame.snapGeneration;
            snapStepsRemaining = snapHoldSteps;
        }

        boolean spotActive = false;
        for (int start = 0; start < frameCount; start += CONTROL_INTERVAL) {
            int count = Math.min(CONTROL_INTERVAL, frameCount - start);
            spotActive |= renderSubBlock(frame, foaOut, spotMonoOut, start, count);
        }
        return spotActive;
    }

    private void readSettings() {
        bedSetting = WeatherSoundSetting.BED_GAIN.cachedFloat();
        aeroSetting = WeatherSoundSetting.AERO_GAIN.cachedFloat();
        hissSetting = WeatherSoundSetting.SNOW_HISS_GAIN.cachedFloat();
        foliageSetting = WeatherSoundSetting.FOLIAGE_GAIN.cachedFloat();
        reverbSetting = WeatherSoundSetting.REVERB_WET.cachedFloat();
        buffetSetting = WeatherSoundSetting.BUFFET_GAIN.cachedFloat();
    }

    private void initializeFrom(AcousticFrame frame) {
        initialized = true;
        lastSnapGeneration = frame.snapGeneration;
        setVector(portalDir, frame.portalDirX, frame.portalDirY, frame.portalDirZ);
        setVector(foliageDir, frame.foliageDirX, frame.foliageDirY, frame.foliageDirZ);
        setVector(windowHissDir, frame.windowHissDirX, frame.windowHissDirY, frame.windowHissDirZ);
        if (computeSpotDirection(frame)) {
            setVector(spotDir, targetDir[0], targetDir[1], targetDir[2]);
        }
        windDirX = frame.windDirX;
        windDirZ = frame.windDirZ;
        storm = frame.stormIntensity;
        logPortalCutoff = (float) Math.log(frame.portalCutoffHz);
        absorption = frame.meanAbsorption;
        reverb.setRoom(frame.meanFreePath, frame.meanAbsorption);
    }

    private boolean renderSubBlock(AcousticFrame frame, float[] foa, float[] spotOut, int start, int count) {
        gust.step(frame.windNorm);
        updateSmoothing(frame);

        float speed = gust.effectiveSpeed();
        float speedGain = bedGain(speed);
        float upwindX = -windDirX;
        float upwindZ = -windDirZ;
        boolean spotActive = false;

        // Broadband octahedral bed.
        float bedLevel = BED_LEVEL * bedSetting;
        for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
            float lobeSpeed = gust.effectiveSpeedDelayed(lobeLagSteps[face]);
            float upwindDot = AcousticFrame.OCT_AXIS_X[face] * upwindX + AcousticFrame.OCT_AXIS_Z[face] * upwindZ;
            float base = bedLevel * bedGain(lobeSpeed) * upwindWeight(upwindDot);
            if (lobes[face].render(scratch, splitScratch, trebleScratch, count,
                    base * lobeLowAmp[face],
                    base * lobeMidAmp[face] * midTilt(lobeSpeed),
                    base * lobeHighAmp[face] * highTilt(lobeSpeed))) {
                addFace(foa, start, count, face);
            }
        }

        // Spot share of the bed, gusting in step with the lobe it faces.
        int spotFace = nearestFace(spotDir[0], spotDir[1], spotDir[2]);
        float spotSpeed = gust.effectiveSpeedDelayed(lobeLagSteps[spotFace]);
        float spotBase = bedLevel * bedGain(spotSpeed)
                * upwindWeight(spotDir[0] * upwindX + spotDir[2] * upwindZ);
        if (spotBed.render(scratch, splitScratch, trebleScratch, count, 0.0F,
                spotBase * spotMidAmp * midTilt(spotSpeed),
                spotBase * spotHighAmp * highTilt(spotSpeed))) {
            addMono(spotOut, start, count);
            spotActive = true;
        }

        renderBuffet(frame, foa, start, count, speed, speedGain);
        spotActive |= renderAeroacoustics(foa, spotOut, start, count, speed, speedGain);
        spotActive |= renderHiss(foa, spotOut, start, count, speed);
        renderFoliage(foa, start, count);

        float previousSend = reverbSend;
        reverbSend = REVERB_SEND_LEVEL * reverbSetting * enclosure * (1.0F - absorption);
        reverb.setRoom(frame.meanFreePath, absorption);
        reverb.processFoa(foa, spotOut, start, count, previousSend, reverbSend);

        applyOutputStage(foa, spotOut, start, count, spotActive);
        return spotActive;
    }

    private void renderBuffet(AcousticFrame frame, float[] foa, int start, int count, float speed, float speedGain) {
        float headwind = Math.max(0.0F, -(frame.lookX * windDirX + frame.lookZ * windDirZ));
        buffetBeta = settle(buffetBeta, headwind, buffetCoefficient);
        float squall = squallFilter.processNormalizedBand(controlNoise.nextGaussian()) * squallNormalization;
        float squallEnvelope = Math.max(0.0F, 1.0F + 0.6F * squall);
        float level = BUFFET_LEVEL * buffetSetting * buffetBeta * lee * smoothstep(0.25F, 0.8F, speed)
                * speedGain * squallEnvelope;
        if (buffet.renderLow(scratch, count, level, buffetNormalization)) {
            addOmni(foa, start, count);
        }
    }

    private boolean renderAeroacoustics(float[] foa, float[] spotOut, int start, int count, float speed,
            float speedGain) {
        float edgeScale = edge * (0.25F + 0.75F * narrowness);
        float foaShare = (float) Math.sqrt(1.0F - spotShare);
        float chaosQ = AERO_MAX_Q - (AERO_MAX_Q - AERO_MIN_Q) * smoothstep(0.85F, 1.3F, speed);
        float whistleEnergy = 0.0F;
        float firstHz = AERO_MIN_HZ;
        for (int voice = 0; voice < 2; voice++) {
            float wanderInput = controlNoise.nextGaussian() * wanderNormalization;
            pitchWander[voice] += (wanderInput - pitchWander[voice]) * wanderCoefficient;
            float wander = clamp(0.5F * AERO_PITCH_WANDER * pitchWander[voice],
                    -AERO_PITCH_WANDER, AERO_PITCH_WANDER);
            float hz = clamp(AERO_HZ_PER_SPEED[voice] * speed * (1.0F + wander), AERO_MIN_HZ, AERO_MAX_HZ);
            float offset = (speed - AERO_CRITICAL_SPEED[voice]) / AERO_GATE_WIDTH;
            float gate = (float) Math.exp(-offset * offset);
            float level = AERO_LEVEL * aeroSetting * edgeScale * gate * speedGain * portalTransmission(hz);
            whistleEnergy += level * level;
            if (voice == 0) {
                firstHz = hz;
            }
            if (whistles[voice].renderBand(scratch, count, hz, chaosQ, level * foaShare)) {
                addDirectional(foa, start, count, portalDir[0], portalDir[1], portalDir[2]);
            }
        }

        boolean spotActive = false;
        float spotLevel = (float) Math.sqrt(spotShare * whistleEnergy);
        if (spotWhistle.renderBand(scratch, count, firstHz, chaosQ, spotLevel)) {
            addMono(spotOut, start, count);
            spotActive = true;
        }

        float speedBlend = Math.min(speed, 1.0F);
        float moanHz = MOAN_MIN_HZ + (MOAN_MAX_HZ - MOAN_MIN_HZ) * clamp(0.5F * narrowness + 0.5F * speedBlend,
                0.0F, 1.0F);
        moanPhase += 2.0 * Math.PI * (6.0 + 4.0 * speedBlend) * CONTROL_SECONDS;
        if (moanPhase > 2.0 * Math.PI) {
            moanPhase -= 2.0 * Math.PI;
        }
        float ripple = 1.0F + 0.3F * (float) Math.sin(moanPhase);
        float moanLevel = MOAN_LEVEL * aeroSetting * narrowness * portalAmp * smoothstep(0.3F, 0.8F, speed)
                * speedGain * ripple * portalTransmission(moanHz);
        if (moan.renderBand(scratch, count, moanHz, MOAN_Q, moanLevel)) {
            addDirectional(foa, start, count, portalDir[0], portalDir[1], portalDir[2]);
        }
        return spotActive;
    }

    private boolean renderHiss(float[] foa, float[] spotOut, int start, int count, float speed) {
        float gustRatio = gust.gustFactor() / GUST_FACTOR_REFERENCE;
        float drive = hissDrive * Math.min(MAX_HISS_GUST, gustRatio * gustRatio);
        float speedBlend = clamp(speed / 1.2F, 0.0F, 1.0F);
        float outdoorHz = HISS_MIN_HZ + (HISS_MAX_HZ - HISS_MIN_HZ) * speedBlend;
        float grainHz = 70.0F + 150.0F * Math.min(speed, 1.0F);

        // Outdoor grain hiss from upwind and slightly below, spreading to all around as the storm grows.
        float outdoorLevel = HISS_LEVEL * hissSetting * drive * lee;
        float upwindLength = (float) Math.sqrt(windDirX * windDirX + windDirZ * windDirZ);
        float upwindX = upwindLength > 0.0F ? -windDirX / upwindLength : -1.0F;
        float upwindZ = upwindLength > 0.0F ? -windDirZ / upwindLength : 0.0F;
        float horizontalScale = (float) (1.0 / Math.sqrt(1.0 + HISS_DOWN_TILT * HISS_DOWN_TILT));
        for (int stream = 0; stream < OUTDOOR_HISS_STREAMS; stream++) {
            float cos = stream == 0 ? 1.0F : -0.5F;
            float sin = stream == 0 ? 0.0F : (stream == 1 ? 0.8660254F : -0.8660254F);
            float share = stream == 0 ? 1.0F / 3.0F + (2.0F / 3.0F) * (1.0F - storm) : storm / 3.0F;
            float level = outdoorLevel * (float) Math.sqrt(share);
            if (hiss[stream].render(scratch, splitScratch, count, outdoorHz, HISS_Q, grainHz, level)) {
                float dirX = (upwindX * cos - upwindZ * sin) * horizontalScale;
                float dirZ = (upwindZ * cos + upwindX * sin) * horizontalScale;
                addDirectional(foa, start, count, dirX, -HISS_DOWN_TILT * horizontalScale, dirZ);
            }
        }

        // Indoor traces through windows and openings.
        float indoorLevel = INDOOR_HISS_LEVEL * hissSetting * drive * enclosure;
        if (hiss[HISS_WINDOW].render(scratch, splitScratch, count, INDOOR_HISS_HZ, INDOOR_HISS_Q, grainHz,
                indoorLevel * windowHissAmp)) {
            addDirectional(foa, start, count, windowHissDir[0], windowHissDir[1], windowHissDir[2]);
        }
        float portalLevel = indoorLevel * portalAmp * (float) Math.sqrt(1.0F - spotShare)
                * portalTransmission(INDOOR_HISS_HZ);
        if (hiss[HISS_PORTAL].render(scratch, splitScratch, count, INDOOR_HISS_HZ, INDOOR_HISS_Q, grainHz,
                portalLevel)) {
            addDirectional(foa, start, count, portalDir[0], portalDir[1], portalDir[2]);
        }
        if (hiss[HISS_SPOT].render(scratch, splitScratch, count, INDOOR_HISS_HZ, INDOOR_HISS_Q, grainHz,
                indoorLevel * spotHissAmp)) {
            addMono(spotOut, start, count);
            return true;
        }
        return false;
    }

    private void renderFoliage(float[] foa, int start, int count) {
        float speed = gust.effectiveSpeedDelayed(foliageLagSteps);
        float level = FOLIAGE_LEVEL * foliageSetting * foliageAmp * bedGain(speed);
        float crossX = -windDirZ;
        float crossZ = windDirX;
        for (int voice = 0; voice < 2; voice++) {
            float flutter = flutterFilters[voice].processNormalizedBand(controlNoise.nextGaussian())
                    * flutterNormalization;
            float envelope = Math.max(0.0F, 1.0F + 0.45F * flutter);
            float weight = voice == 0 ? 0.8F : 0.55F * (0.5F + 0.5F * Math.min(speed, 1.0F));
            if (foliage[voice].renderBand(scratch, count, FOLIAGE_HZ[voice], FOLIAGE_Q[voice],
                    level * weight * envelope)) {
                float side = voice == 0 ? FOLIAGE_SPREAD : -FOLIAGE_SPREAD;
                float dirX = foliageDir[0] + side * crossX;
                float dirY = foliageDir[1];
                float dirZ = foliageDir[2] + side * crossZ;
                float length = (float) Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
                if (length * length < MIN_DIRECTION_LENGTH_SQUARED) {
                    addDirectional(foa, start, count, foliageDir[0], foliageDir[1], foliageDir[2]);
                } else {
                    addDirectional(foa, start, count, dirX / length, dirY / length, dirZ / length);
                }
            }
        }
    }

    private void applyOutputStage(float[] foa, float[] spotOut, int start, int count, boolean spotActive) {
        float dipStart = dipDepth;
        float dipEnd = PRESENCE_DIP_DEPTH * enclosure;
        dipDepth = dipEnd;
        boolean needDip = dipStart != 0.0F || dipEnd != 0.0F;
        if (needDip && !dipActive) {
            for (CytomicSvf filter : dipFilters) {
                filter.reset();
            }
            spotDipFilter.reset();
        }
        dipActive = needDip;

        float wetStart = underwaterRamp;
        float wetEnd = underwaterMix;
        underwaterRamp = wetEnd;
        boolean needUnderwater = wetStart != 0.0F || wetEnd != 0.0F;
        if (needUnderwater && !underwaterActive) {
            for (CytomicSvf filter : underwaterFilters) {
                filter.reset();
            }
            spotUnderwaterFilter.reset();
        }
        underwaterActive = needUnderwater;

        float invCount = 1.0F / count;
        if (needDip) {
            float step = (dipEnd - dipStart) * invCount;
            for (int channel = 0; channel < FoaEncoder.FOA_CHANNELS; channel++) {
                for (int frame = 0; frame < count; frame++) {
                    scratch[frame] = foa[(start + frame) * FoaEncoder.FOA_CHANNELS + channel];
                }
                dipFilters[channel].normalizedBandInPlace(scratch, count);
                float depth = dipStart;
                for (int frame = 0; frame < count; frame++) {
                    depth += step;
                    foa[(start + frame) * FoaEncoder.FOA_CHANNELS + channel] += depth * scratch[frame];
                }
            }
        }
        if (needUnderwater) {
            float step = (wetEnd - wetStart) * invCount;
            for (int channel = 0; channel < FoaEncoder.FOA_CHANNELS; channel++) {
                for (int frame = 0; frame < count; frame++) {
                    scratch[frame] = foa[(start + frame) * FoaEncoder.FOA_CHANNELS + channel];
                }
                underwaterFilters[channel].lowPassInPlace(scratch, count);
                float mix = wetStart;
                for (int frame = 0; frame < count; frame++) {
                    mix += step;
                    int index = (start + frame) * FoaEncoder.FOA_CHANNELS + channel;
                    float input = foa[index];
                    foa[index] = input + mix * (UNDERWATER_GAIN * scratch[frame] - input);
                }
            }
        }
        for (int frame = 0; frame < count; frame++) {
            int base = (start + frame) * FoaEncoder.FOA_CHANNELS;
            float peak = Math.max(Math.max(Math.abs(foa[base]), Math.abs(foa[base + 1])),
                    Math.max(Math.abs(foa[base + 2]), Math.abs(foa[base + 3])));
            if (peak > LIMIT_THRESHOLD) {
                float scale = limitedPeak(peak) / peak;
                foa[base] *= scale;
                foa[base + 1] *= scale;
                foa[base + 2] *= scale;
                foa[base + 3] *= scale;
            }
        }

        if (!spotActive) {
            return;
        }
        if (needDip) {
            System.arraycopy(spotOut, start, scratch, 0, count);
            spotDipFilter.normalizedBandInPlace(scratch, count);
            float step = (dipEnd - dipStart) * invCount;
            float depth = dipStart;
            for (int frame = 0; frame < count; frame++) {
                depth += step;
                spotOut[start + frame] += depth * scratch[frame];
            }
        }
        if (needUnderwater) {
            System.arraycopy(spotOut, start, scratch, 0, count);
            spotUnderwaterFilter.lowPassInPlace(scratch, count);
            float step = (wetEnd - wetStart) * invCount;
            float mix = wetStart;
            for (int frame = 0; frame < count; frame++) {
                mix += step;
                float input = spotOut[start + frame];
                spotOut[start + frame] = input + mix * (UNDERWATER_GAIN * scratch[frame] - input);
            }
        }
        for (int frame = 0; frame < count; frame++) {
            float sample = spotOut[start + frame];
            float magnitude = Math.abs(sample);
            if (magnitude > LIMIT_THRESHOLD) {
                spotOut[start + frame] = Math.copySign(limitedPeak(magnitude), sample);
            }
        }
    }

    private void updateSmoothing(AcousticFrame frame) {
        boolean snapping = snapStepsRemaining > 0;
        if (snapping) {
            snapStepsRemaining--;
        }
        for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
            lobeLowAmp[face] = approach(lobeLowAmp[face], sqrt(frame.octLow[face]), snapping);
            lobeMidAmp[face] = approach(lobeMidAmp[face], sqrt(frame.octMid[face]), snapping);
            lobeHighAmp[face] = approach(lobeHighAmp[face], sqrt(frame.octHigh[face]), snapping);
        }
        boolean spotWanted = frame.spotWeight > 0.0F;
        spotMidAmp = approach(spotMidAmp, spotWanted ? sqrt(frame.spotMid) : 0.0F, snapping);
        spotHighAmp = approach(spotHighAmp, spotWanted ? sqrt(frame.spotHigh) : 0.0F, snapping);
        spotHissAmp = approach(spotHissAmp, spotWanted ? sqrt(frame.spotHiss) : 0.0F, snapping);
        spotShare = approach(spotShare, frame.spotShare(), snapping);
        portalAmp = approach(portalAmp, sqrt(frame.portalGain), snapping);
        logPortalCutoff = approach(logPortalCutoff, (float) Math.log(frame.portalCutoffHz), snapping);
        narrowness = approach(narrowness, frame.apertureNarrowness, snapping);
        foliageAmp = approach(foliageAmp, sqrt(frame.foliageGain), snapping);
        windowHissAmp = approach(windowHissAmp, sqrt(frame.windowHissGain), snapping);
        lee = approach(lee, frame.leeFactor, snapping);
        edge = approach(edge, frame.edgeFactor, snapping);
        enclosure = approach(enclosure, frame.enclosure, snapping);
        absorption = approach(absorption, frame.meanAbsorption, snapping);
        underwaterMix = approach(underwaterMix, frame.underwater ? 1.0F : 0.0F, snapping);

        approachDirection(portalDir, frame.portalDirX, frame.portalDirY, frame.portalDirZ, snapping);
        approachDirection(foliageDir, frame.foliageDirX, frame.foliageDirY, frame.foliageDirZ, snapping);
        approachDirection(windowHissDir, frame.windowHissDirX, frame.windowHissDirY, frame.windowHissDirZ,
                snapping);
        if (spotWanted && computeSpotDirection(frame)) {
            approachDirection(spotDir, targetDir[0], targetDir[1], targetDir[2], snapping);
        }

        float blowing = frame.coldEnoughToSnow && frame.blowingAmount >= MIN_BLOWING_FOR_HISS
                ? frame.blowingAmount : 0.0F;
        hissDrive = settle(hissDrive, blowing, weatherCoefficient);
        storm = settle(storm, frame.stormIntensity, weatherCoefficient);
        float nextWindX = windDirX + (frame.windDirX - windDirX) * weatherCoefficient;
        float nextWindZ = windDirZ + (frame.windDirZ - windDirZ) * weatherCoefficient;
        float windLength = (float) Math.sqrt(nextWindX * nextWindX + nextWindZ * nextWindZ);
        if (windLength * windLength >= MIN_DIRECTION_LENGTH_SQUARED) {
            windDirX = nextWindX / windLength;
            windDirZ = nextWindZ / windLength;
        }
    }

    private boolean computeSpotDirection(AcousticFrame frame) {
        double deltaX = frame.spotX - frame.eyeX;
        double deltaY = frame.spotY - frame.eyeY;
        double deltaZ = frame.spotZ - frame.eyeZ;
        double lengthSquared = deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
        if (!(lengthSquared >= MIN_DIRECTION_LENGTH_SQUARED)) {
            return false;
        }
        double invLength = 1.0 / Math.sqrt(lengthSquared);
        targetDir[0] = (float) (deltaX * invLength);
        targetDir[1] = (float) (deltaY * invLength);
        targetDir[2] = (float) (deltaZ * invLength);
        return true;
    }

    private float approach(float current, float target, boolean snapping) {
        float coefficient;
        if (snapping) {
            coefficient = target < current ? closeCoefficient : openCoefficient;
        } else {
            coefficient = moveCoefficient;
        }
        return settle(current, target, coefficient);
    }

    private void approachDirection(float[] direction, float targetX, float targetY, float targetZ,
            boolean snapping) {
        float coefficient = snapping ? closeCoefficient : moveCoefficient;
        float x = direction[0] + (targetX - direction[0]) * coefficient;
        float y = direction[1] + (targetY - direction[1]) * coefficient;
        float z = direction[2] + (targetZ - direction[2]) * coefficient;
        float lengthSquared = x * x + y * y + z * z;
        if (lengthSquared < MIN_DIRECTION_LENGTH_SQUARED) {
            return;
        }
        float invLength = (float) (1.0 / Math.sqrt(lengthSquared));
        direction[0] = x * invLength;
        direction[1] = y * invLength;
        direction[2] = z * invLength;
    }

    private float portalTransmission(float hz) {
        float cutoff = (float) Math.exp(logPortalCutoff);
        if (cutoff >= hz) {
            return 1.0F;
        }
        float ratio = cutoff / hz;
        return ratio * ratio;
    }

    private void addFace(float[] foa, int start, int count, int face) {
        int channel;
        float sign;
        switch (face) {
            case AcousticFrame.FACE_EAST -> {
                channel = FoaEncoder.CHANNEL_Y;
                sign = -1.0F;
            }
            case AcousticFrame.FACE_WEST -> {
                channel = FoaEncoder.CHANNEL_Y;
                sign = 1.0F;
            }
            case AcousticFrame.FACE_UP -> {
                channel = FoaEncoder.CHANNEL_Z;
                sign = 1.0F;
            }
            case AcousticFrame.FACE_DOWN -> {
                channel = FoaEncoder.CHANNEL_Z;
                sign = -1.0F;
            }
            case AcousticFrame.FACE_SOUTH -> {
                channel = FoaEncoder.CHANNEL_X;
                sign = -1.0F;
            }
            default -> {
                channel = FoaEncoder.CHANNEL_X;
                sign = 1.0F;
            }
        }
        for (int frame = 0; frame < count; frame++) {
            int base = (start + frame) * FoaEncoder.FOA_CHANNELS;
            float sample = scratch[frame];
            foa[base + FoaEncoder.CHANNEL_W] += sample;
            foa[base + channel] += sign * sample;
        }
    }

    private void addDirectional(float[] foa, int start, int count, float dirX, float dirY, float dirZ) {
        for (int frame = 0; frame < count; frame++) {
            FoaEncoder.encodeWorldDir(foa, (start + frame) * FoaEncoder.FOA_CHANNELS, scratch[frame],
                    dirX, dirY, dirZ);
        }
    }

    private void addOmni(float[] foa, int start, int count) {
        for (int frame = 0; frame < count; frame++) {
            foa[(start + frame) * FoaEncoder.FOA_CHANNELS + FoaEncoder.CHANNEL_W] += scratch[frame];
        }
    }

    private void addMono(float[] mono, int start, int count) {
        for (int frame = 0; frame < count; frame++) {
            mono[start + frame] += scratch[frame];
        }
    }

    private long streamSeed(int stream) {
        return seed + STREAM_SEED_STRIDE * (stream + 1L);
    }

    private static float bedGain(float speed) {
        if (speed <= 0.0F) {
            return 0.0F;
        }
        return (float) Math.pow(speed, BED_GAIN_EXPONENT);
    }

    private float upwindWeight(float upwindDot) {
        return (float) Math.sqrt(Math.max(0.0F, 1.0F + UPWIND_BIAS * lee * upwindDot));
    }

    private static float midTilt(float speed) {
        return MID_TILT_FLOOR + (1.0F - MID_TILT_FLOOR) * Math.min(speed, 1.0F);
    }

    private static float highTilt(float speed) {
        float blend = Math.min(speed, 1.0F);
        return HIGH_TILT_FLOOR + (1.0F - HIGH_TILT_FLOOR) * blend * blend;
    }

    private static int nearestFace(float x, float y, float z) {
        float absX = Math.abs(x);
        float absY = Math.abs(y);
        float absZ = Math.abs(z);
        if (absX >= absY && absX >= absZ) {
            return x >= 0.0F ? AcousticFrame.FACE_EAST : AcousticFrame.FACE_WEST;
        }
        if (absY >= absZ) {
            return y >= 0.0F ? AcousticFrame.FACE_UP : AcousticFrame.FACE_DOWN;
        }
        return z >= 0.0F ? AcousticFrame.FACE_SOUTH : AcousticFrame.FACE_NORTH;
    }

    private static float limitedPeak(float peak) {
        float headroom = 1.0F - LIMIT_THRESHOLD;
        return LIMIT_THRESHOLD + headroom * (float) Math.tanh((peak - LIMIT_THRESHOLD) / headroom);
    }

    /**
     * Multiplies the span by a gain ramping linearly from {@code start} to {@code end}.
     */
    private static void applyRamp(float[] buffer, int count, float start, float end) {
        float gain = start;
        float step = (end - start) / count;
        for (int frame = 0; frame < count; frame++) {
            gain += step;
            buffer[frame] *= gain;
        }
    }

    private static float settle(float current, float target, float coefficient) {
        float next = current + (target - current) * coefficient;
        if (Math.abs(target - next) < SETTLE_EPSILON) {
            return target;
        }
        return next;
    }

    private static float sqrt(float value) {
        return value > 0.0F ? (float) Math.sqrt(value) : 0.0F;
    }

    private static float clamp(float value, float minimum, float maximum) {
        return value < minimum ? minimum : (value > maximum ? maximum : value);
    }

    private static float smoothstep(float edge0, float edge1, float value) {
        float t = clamp((value - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static void setVector(float[] vector, float x, float y, float z) {
        vector[0] = x;
        vector[1] = y;
        vector[2] = z;
    }

    private static float timeCoefficient(float seconds) {
        return (float) (1.0 - Math.exp(-CONTROL_SECONDS / seconds));
    }

    /**
     * Unit-RMS scale of the bed noise chain, measured over about 5.5 seconds of seeded noise after it settles.
     */
    public static float bedNoiseNormalization() {
        return BED_NOISE_NORMALIZATION;
    }

    private static float measureBedNoiseNormalization() {
        BedVoice voice = new BedVoice(DEFAULT_SEED, 1.0F);
        float[] buffer = new float[CONTROL_INTERVAL];
        float[] split = new float[CONTROL_INTERVAL];
        float[] treble = new float[CONTROL_INTERVAL];
        for (int block = 0; block < 256; block++) {
            voice.render(buffer, split, treble, CONTROL_INTERVAL, 1.0F, 1.0F, 1.0F);
        }
        double energy = 0.0;
        int measuredBlocks = 8192;
        for (int block = 0; block < measuredBlocks; block++) {
            voice.render(buffer, split, treble, CONTROL_INTERVAL, 1.0F, 1.0F, 1.0F);
            for (float sample : buffer) {
                energy += sample * sample;
            }
        }
        double rms = Math.sqrt(energy / (measuredBlocks * (double) CONTROL_INTERVAL));
        return rms > 0.0 ? (float) (1.0 / rms) : 1.0F;
    }

    private static float controlBandNormalization(double hz, double q) {
        double bandwidth = CytomicSvf.bandPassNoiseBandwidth(hz, q);
        return (float) (1.0 / Math.sqrt(bandwidth / (0.5 * CONTROL_RATE)));
    }

    private static float audioNormalization(double noiseBandwidthHz) {
        return (float) (1.0 / (FastNoiseRng.BIPOLAR_RMS * Math.sqrt(noiseBandwidthHz / (0.5 * SAMPLE_RATE))));
    }

    /**
     * One octahedral lobe or the spot share of the bed: pink-tilted noise with a warmth shelf, split into three
     * Linkwitz-Riley bands that are weighted and summed.
     */
    private static final class BedVoice {
        private final long seed;
        private final float noiseScale;
        private final FastNoiseRng noise;
        private final CytomicSvf warmth = new CytomicSvf();
        private final CytomicSvf crossoverLow = new CytomicSvf();
        private final CytomicSvf crossoverHigh = new CytomicSvf();
        private float pink0;
        private float pink1;
        private float pink2;
        private float rumble;
        private float lowGain;
        private float midGain;
        private float highGain;

        BedVoice(long seed, float noiseScale) {
            this.seed = seed;
            this.noiseScale = noiseScale;
            this.noise = new FastNoiseRng(seed);
            warmth.setCoefficients(WARMTH_SHELF_HZ, 0.70710678, SAMPLE_RATE);
            crossoverLow.setCoefficients(CROSSOVER_LOW_HZ, CROSSOVER_Q, SAMPLE_RATE);
            crossoverHigh.setCoefficients(CROSSOVER_HIGH_HZ, CROSSOVER_Q, SAMPLE_RATE);
        }

        void reset() {
            noise.setSeed(seed);
            warmth.reset();
            crossoverLow.reset();
            crossoverHigh.reset();
            pink0 = 0.0F;
            pink1 = 0.0F;
            pink2 = 0.0F;
            rumble = 0.0F;
            lowGain = 0.0F;
            midGain = 0.0F;
            highGain = 0.0F;
        }

        /**
         * Renders into scratch with gains ramped from the previous targets, using split and treble as work
         * buffers. Returns false and leaves all buffers untouched when the voice is silent for the whole span.
         */
        boolean render(float[] scratch, float[] split, float[] treble, int count, float lowTarget,
                float midTarget, float highTarget) {
            float low = lowGain;
            float mid = midGain;
            float high = highGain;
            if (low == 0.0F && mid == 0.0F && high == 0.0F
                    && lowTarget == 0.0F && midTarget == 0.0F && highTarget == 0.0F) {
                return false;
            }
            float state0 = pink0;
            float state1 = pink1;
            float state2 = pink2;
            float scale = noiseScale;
            for (int frame = 0; frame < count; frame++) {
                float white = noise.nextBipolar();
                state0 = 0.99765F * state0 + white * 0.0990460F;
                state1 = 0.96300F * state1 + white * 0.2965164F;
                state2 = 0.57000F * state2 + white * 1.0526913F;
                scratch[frame] = (state0 + state1 + state2 + white * 0.1848F) * scale;
            }
            pink0 = state0;
            pink1 = state1;
            pink2 = state2;

            warmth.lowShelfInPlace(scratch, count, WARMTH_SHELF_BOOST);
            float subsonic = rumble;
            for (int frame = 0; frame < count; frame++) {
                subsonic += (scratch[frame] - subsonic) * SUBSONIC_COEFFICIENT;
                scratch[frame] -= subsonic;
            }
            rumble = subsonic;

            // Linkwitz-Riley split: low = LP1, mid = LP2(-HP1) = -LP2(HP1), high = -HP2(-HP1) = HP2(HP1).
            crossoverLow.splitInPlace(scratch, split, count);
            crossoverHigh.splitInPlace(split, treble, count);
            float invCount = 1.0F / count;
            float lowStep = (lowTarget - low) * invCount;
            float midStep = (midTarget - mid) * invCount;
            float highStep = (highTarget - high) * invCount;
            for (int frame = 0; frame < count; frame++) {
                low += lowStep;
                mid += midStep;
                high += highStep;
                scratch[frame] = scratch[frame] * low - split[frame] * mid + treble[frame] * high;
            }
            lowGain = lowTarget;
            midGain = midTarget;
            highGain = highTarget;
            return true;
        }
    }

    /**
     * White noise through one Cytomic filter, normalized to unit RMS before the level is applied.
     */
    private static final class ResonatorVoice {
        private final long seed;
        private final FastNoiseRng noise;
        private final CytomicSvf filter = new CytomicSvf();
        private float gain;

        ResonatorVoice(long seed) {
            this.seed = seed;
            this.noise = new FastNoiseRng(seed);
        }

        void reset() {
            noise.setSeed(seed);
            filter.reset();
            gain = 0.0F;
        }

        /**
         * Renders the 0 dB band-pass output at the given RMS level. Returns false and skips all work when the
         * voice is silent for the whole span.
         */
        boolean renderBand(float[] scratch, int count, float hz, float q, float level) {
            float current = gain;
            if (current == 0.0F && level <= 0.0F) {
                return false;
            }
            filter.setCoefficients(hz, q, SAMPLE_RATE);
            float target = Math.max(0.0F, level) * audioNormalization(CytomicSvf.bandPassNoiseBandwidth(hz, q));
            for (int frame = 0; frame < count; frame++) {
                scratch[frame] = noise.nextBipolar();
            }
            filter.normalizedBandInPlace(scratch, count);
            applyRamp(scratch, count, current, target);
            gain = target;
            return true;
        }

        /**
         * Renders the low-pass output at the given RMS level, with coefficients set once in
         * {@link #setLowPass(float)}.
         */
        boolean renderLow(float[] scratch, int count, float level, float normalization) {
            float current = gain;
            if (current == 0.0F && level <= 0.0F) {
                return false;
            }
            float target = Math.max(0.0F, level) * normalization;
            for (int frame = 0; frame < count; frame++) {
                scratch[frame] = noise.nextBipolar();
            }
            filter.lowPassInPlace(scratch, count);
            applyRamp(scratch, count, current, target);
            gain = target;
            return true;
        }

        void setLowPass(float hz) {
            filter.setCoefficients(hz, 0.70710678, SAMPLE_RATE);
        }
    }

    /**
     * Band-passed noise amplitude-modulated by a spiky squared grain envelope, for dry ice-grain sibilance.
     */
    private static final class HissVoice {
        private final long seed;
        private final FastNoiseRng noise;
        private final CytomicSvf band = new CytomicSvf();
        private final CytomicSvf grain = new CytomicSvf();
        private float gain;

        HissVoice(long seed) {
            this.seed = seed;
            this.noise = new FastNoiseRng(seed);
        }

        void reset() {
            noise.setSeed(seed);
            band.reset();
            grain.reset();
            gain = 0.0F;
        }

        /**
         * Renders hiss at the given RMS level. Returns false and skips all work when the voice is silent for the
         * whole span.
         */
        boolean render(float[] scratch, float[] grainScratch, int count, float hz, float q, float grainHz,
                float level) {
            float current = gain;
            if (current == 0.0F && level <= 0.0F) {
                return false;
            }
            band.setCoefficients(hz, q, SAMPLE_RATE);
            grain.setCoefficients(grainHz, 0.7, SAMPLE_RATE);
            float target = Math.max(0.0F, level) * audioNormalization(CytomicSvf.bandPassNoiseBandwidth(hz, q))
                    / GRAIN_ENVELOPE_RMS;
            float grainScale = audioNormalization(CytomicSvf.bandPassNoiseBandwidth(grainHz, 0.7));
            for (int frame = 0; frame < count; frame++) {
                scratch[frame] = noise.nextBipolar();
                grainScratch[frame] = noise.nextBipolar();
            }
            band.normalizedBandInPlace(scratch, count);
            grain.normalizedBandInPlace(grainScratch, count);
            float step = (target - current) / count;
            for (int frame = 0; frame < count; frame++) {
                current += step;
                float grainValue = grainScratch[frame] * grainScale;
                scratch[frame] *= (GRAIN_FLOOR + GRAIN_DEPTH * grainValue * grainValue) * current;
            }
            gain = target;
            return true;
        }
    }
}
