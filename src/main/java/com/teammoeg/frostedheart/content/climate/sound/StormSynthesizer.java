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
 * <li>Octahedral moving-formant storm bed: six decorrelated lobes with staggered gust lags
 * ({@code 0, 150, 260, 380, 510, 640 ms}), each combining a 4-pole band-limited warm storm body
 * ({@code 50-380 Hz} with 2-pole subsonic rolloff), a wandering moderate-Q mid-band wind formant
 * ({@code 180-720 Hz}, {@code -18 dB/oct} upper skirt), and a gust-gated upper air rush ({@code 1.1-2.6 kHz},
 * steeply rolled off above {@code 2.6 kHz}).</li>
 * <li>Headwind buffeting: band-limited {@code 50-135 Hz} pressure swell in W when facing into exposed wind.</li>
 * <li>Portal airway and edge draft: a wandering moderate-Q draft ribbon ({@code 270-560 Hz}, {@code Q = 3.2-5.2})
 * paired with a turbulent low-mid draft surge ({@code 110-250 Hz}) anchored at doorways, vents, windows, and
 * cave mouths.</li>
 * <li>Blowing snow hiss: spiky squared-envelope ice-crystal grain texture ({@code 3.4-5.5 kHz} outdoors,
 * {@code 2.6-4.0 kHz} through windows and portals indoors, steeply cut above {@code 5.8 kHz}). Strictly zero
 * when it is too warm to snow or {@code blowingAmount < 0.02}.</li>
 * <li>Foliage: two fluttering band-pass voices at {@code 950 Hz} and {@code 2300 Hz} with a {@code 3.8 kHz}
 * upper rolloff from the foliage direction, driven by the gust 300 ms late.</li>
 * <li>Interior coloration: heavily damped, delay-modulated {@link HadamardFdnReverb} fed gently with FOA W and
 * spot signals times {@code enclosure * (1 - meanAbsorption)}.</li>
 * <li>Spot emitter: independent noise streams carrying {@code spotMid}, {@code spotHigh}, {@code spotHiss}, and
 * {@code spotShare} of the portal draft so FOA and spot remain uncorrelated with conserved total power.</li>
 * </ul>
 */
public final class StormSynthesizer implements StormAudioProducer {
    public static final long DEFAULT_SEED = 0x5EEDF00DL;
    public static final int CONTROL_INTERVAL = 32;
    public static final double CONTROL_SECONDS = CONTROL_INTERVAL / (double) AudioRingBuffer.SAMPLE_RATE;
    public static final float SAMPLE_RATE = AudioRingBuffer.SAMPLE_RATE;
    public static final float CONTROL_RATE = SAMPLE_RATE / CONTROL_INTERVAL;

    public static final float CLOSE_SECONDS = 0.020F;
    public static final float OPEN_SECONDS = 0.045F;
    public static final float MOVE_SECONDS = 0.280F;
    public static final float SNAP_HOLD_SECONDS = 0.25F;
    public static final float WEATHER_SECONDS = 0.5F;
    public static final float BUFFET_SECONDS = 0.05F;

    public static final float BED_LEVEL = 0.21F;
    public static final float BED_GAIN_EXPONENT = 1.7F;
    public static final float BODY_SHARE = 0.92F;
    public static final float FORMANT_SHARE = 0.74F;
    public static final float RUSH_SHARE = 0.28F;
    public static final float UPWIND_BIAS = 0.35F;

    public static final float BODY_HP_OPEN_HZ = 72.0F;
    public static final float BODY_HP_SHELTER_HZ = 48.0F;
    public static final float BODY_LP_BASE_HZ = 185.0F;
    public static final float BODY_LP_SPEED_HZ = 170.0F;
    public static final float BODY_LP_MUFFLE_RATIO = 0.50F;
    public static final float BODY_STAGE1_Q = 0.95F;
    public static final float BODY_STAGE2_Q = 0.70710678F;
    public static final float RUSH_CUTOFF_HZ = 2250.0F;
    public static final float RUSH_Q = 1.35F;

    public static final float BUFFET_LEVEL = 0.052F;
    public static final float BUFFET_HP_HZ = 48.0F;
    public static final float BUFFET_LP_HZ = 135.0F;

    public static final float AERO_LEVEL = 0.055F;
    public static final float AERO_GATE_WIDTH = 0.25F;
    public static final float AERO_MIN_HZ = 260.0F;
    public static final float AERO_MAX_HZ = 760.0F;
    public static final float AERO_MAX_Q = 5.5F;
    public static final float AERO_MIN_Q = 3.5F;
    public static final float AERO_PITCH_WANDER = 0.20F;
    public static final float MOAN_LEVEL = 0.055F;
    public static final float MOAN_MIN_HZ = 110.0F;
    public static final float MOAN_MAX_HZ = 240.0F;
    public static final float MOAN_Q = 2.4F;
    public static final float MOAN_ROLLOFF_HZ = 480.0F;

    public static final float HISS_LEVEL = 0.0075F;
    public static final float INDOOR_HISS_LEVEL = 0.0032F;
    public static final float MIN_BLOWING_FOR_HISS = 0.02F;
    public static final float HISS_MIN_HZ = 2400.0F;
    public static final float HISS_MAX_HZ = 3450.0F;
    public static final float HISS_Q = 1.65F;
    public static final float HISS_ROLLOFF_HZ = 3400.0F;
    public static final float INDOOR_HISS_HZ = 1950.0F;
    public static final float INDOOR_HISS_Q = 1.65F;
    public static final float INDOOR_HISS_ROLLOFF_HZ = 2300.0F;

    public static final float FOLIAGE_LEVEL = 0.075F;
    public static final float FOLIAGE_LAG_SECONDS = 0.30F;
    public static final float FOLIAGE_ROLLOFF_HZ = 3400.0F;

    public static final float REVERB_SEND_LEVEL = 0.22F;
    public static final float PRESENCE_DIP_HZ = 1800.0F;
    public static final float PRESENCE_DIP_Q = 0.8F;
    public static final float PRESENCE_DIP_DEPTH = -0.205F;
    public static final float UNDERWATER_CUTOFF_HZ = 320.0F;
    public static final float UNDERWATER_GAIN = 1.35F;
    public static final float LIMIT_THRESHOLD = 0.85F;

    private static final float[] LOBE_LAG_SECONDS = {0.0F, 0.15F, 0.26F, 0.38F, 0.51F, 0.64F};
    private static final float[] LOBE_FORMANT_MIN_HZ = {210.0F, 225.0F, 240.0F, 320.0F, 345.0F, 370.0F};
    private static final float[] LOBE_FORMANT_MAX_HZ = {450.0F, 480.0F, 520.0F, 640.0F, 680.0F, 720.0F};
    private static final float[] LOBE_FORMANT_Q = {2.8F, 3.0F, 3.2F, 3.5F, 3.8F, 4.0F};
    private static final float[] LOBE_WANDER_TAU = {2.4F, 2.1F, 2.7F, 1.9F, 2.5F, 2.2F};

    private static final float[] AERO_CRITICAL_SPEED = {0.58F, 0.88F};
    private static final float[] AERO_BASE_HZ = {310.0F, 440.0F};
    private static final float[] AERO_SPEED_HZ = {230.0F, 280.0F};
    private static final float[] AERO_VOICE_WEIGHT = {1.0F, 0.45F};
    private static final float[] AERO_ROLLOFF_HZ = {980.0F, 1250.0F};

    private static final float[] FOLIAGE_HZ = {950.0F, 2300.0F};
    private static final float[] FOLIAGE_Q = {1.2F, 1.4F};

    private static final int OUTDOOR_HISS_STREAMS = 3;
    private static final int HISS_WINDOW = 3;
    private static final int HISS_PORTAL = 4;
    private static final int HISS_SPOT = 5;
    private static final int HISS_VOICES = 6;
    private static final float HISS_DOWN_TILT = 0.35F;
    private static final float GUST_FACTOR_REFERENCE = 0.86F;
    private static final float MAX_HISS_GUST = 3.0F;
    private static final float GRAIN_FLOOR = 0.15F;
    private static final float GRAIN_DEPTH = 0.85F;
    // RMS of GRAIN_FLOOR + GRAIN_DEPTH * a^2 for unit Gaussian a.
    private static final float GRAIN_ENVELOPE_RMS = 1.5637F;
    private static final float SWIRL_TAU_SECONDS = 1.8F;
    private static final float SWIRL_SIGMA = 0.78F;
    private static final float RUSH_ROLL_COEFF = onePoleAudioCoefficient(RUSH_CUTOFF_HZ);
    private static final float MOAN_ROLL_COEFF = onePoleAudioCoefficient(MOAN_ROLLOFF_HZ);
    private static final float FOLIAGE_ROLL_COEFF = onePoleAudioCoefficient(FOLIAGE_ROLLOFF_HZ);
    private static final float[] AERO_ROLL_COEFF = {
            onePoleAudioCoefficient(AERO_ROLLOFF_HZ[0]),
            onePoleAudioCoefficient(AERO_ROLLOFF_HZ[1])
    };
    private static final float TWO_PI_OVER_SAMPLE_RATE = (float) (2.0 * Math.PI / SAMPLE_RATE);
    private static final float FOLIAGE_SPREAD = 0.45F;
    private static final float SETTLE_EPSILON = 1.0E-5F;
    private static final float MIN_DIRECTION_LENGTH_SQUARED = 1.0E-8F;
    private static final long STREAM_SEED_STRIDE = 0x9E3779B97F4A7C15L;

    private final long seed;
    private final GustField gust;
    private final FastNoiseRng controlNoise;
    private final BedVoice[] lobes = new BedVoice[AcousticFrame.OCT_FACE_COUNT];
    private final BedVoice spotBed;
    private final BuffetVoice buffet;
    private final ResonatorVoice[] whistles = new ResonatorVoice[2];
    private final ResonatorVoice spotWhistle;
    private final ResonatorVoice moan;
    private final HissVoice[] hiss = new HissVoice[HISS_VOICES];
    private final ResonatorVoice[] foliage = new ResonatorVoice[2];
    private final HadamardFdnReverb reverb = new HadamardFdnReverb(SAMPLE_RATE);
    private final CytomicSvf squallFilter = new CytomicSvf();
    private final CytomicSvf moanEddyFilter = new CytomicSvf();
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
    private final float aeroWanderCoefficient;
    private final float aeroWanderNormalization;
    private final float swirlDecay;
    private final float swirlDrive;
    private final float squallNormalization;
    private final float moanEddyNormalization;
    private final float flutterNormalization;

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
    private float meanFreePath;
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
    private float sharedSwirl;
    private float dipDepth;
    private float underwaterRamp;
    private boolean dipActive;
    private boolean underwaterActive;
    private boolean spotWasActive;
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
            lobes[face] = new BedVoice(streamSeed(2 + face),
                    LOBE_FORMANT_MIN_HZ[face], LOBE_FORMANT_MAX_HZ[face],
                    LOBE_FORMANT_Q[face], LOBE_WANDER_TAU[face]);
            lobeLagSteps[face] = gust.lagSteps(LOBE_LAG_SECONDS[face]);
        }
        spotBed = new BedVoice(streamSeed(8), 300.0F, 620.0F, 2.3F, 2.0F);
        buffet = new BuffetVoice(streamSeed(9));
        whistles[0] = new ResonatorVoice(streamSeed(10));
        whistles[1] = new ResonatorVoice(streamSeed(11));
        spotWhistle = new ResonatorVoice(streamSeed(12));
        moan = new ResonatorVoice(streamSeed(13));
        for (int voice = 0; voice < HISS_VOICES; voice++) {
            float rolloffHz = voice < OUTDOOR_HISS_STREAMS ? HISS_ROLLOFF_HZ : INDOOR_HISS_ROLLOFF_HZ;
            hiss[voice] = new HissVoice(streamSeed(14 + voice), rolloffHz);
        }
        foliage[0] = new ResonatorVoice(streamSeed(20));
        foliage[1] = new ResonatorVoice(streamSeed(21));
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

        aeroWanderCoefficient = (float) (1.0 - Math.exp(-2.0 * Math.PI * 0.45 * CONTROL_SECONDS));
        aeroWanderNormalization = (float) Math.sqrt((2.0 - aeroWanderCoefficient) / aeroWanderCoefficient);
        swirlDecay = (float) (CONTROL_SECONDS / SWIRL_TAU_SECONDS);
        swirlDrive = (float) (SWIRL_SIGMA * Math.sqrt(2.0 * CONTROL_SECONDS / SWIRL_TAU_SECONDS));
        squallNormalization = controlBandNormalization(6.0, 0.7);
        moanEddyNormalization = controlBandNormalization(3.2, 0.7);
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
        squallFilter.setCoefficients(6.0, 0.7, CONTROL_RATE);
        moanEddyFilter.reset();
        moanEddyFilter.setCoefficients(3.2, 0.7, CONTROL_RATE);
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
        meanFreePath = AcousticFrame.MAX_MEAN_FREE_PATH;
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
        sharedSwirl = 0.0F;
        dipDepth = 0.0F;
        underwaterRamp = 0.0F;
        dipActive = false;
        underwaterActive = false;
        spotWasActive = false;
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
        meanFreePath = frame.meanFreePath;
        absorption = frame.meanAbsorption;
        reverb.setRoom(meanFreePath, absorption);
    }

    private boolean renderSubBlock(AcousticFrame frame, float[] foa, float[] spotOut, int start, int count) {
        gust.step(frame.windNorm);
        updateSmoothing(frame);

        float speed = gust.effectiveSpeed();
        float speedGain = bedGain(speed);
        float upwindX = -windDirX;
        float upwindZ = -windDirZ;
        float muffle = computeShelterMuffle();
        sharedSwirl += -sharedSwirl * swirlDecay + swirlDrive * controlNoise.nextGaussian();
        float swirl = clamp(sharedSwirl, -1.0F, 1.0F);
        boolean spotActive = false;

        // Octahedral moving-formant storm bed.
        float bedLevel = BED_LEVEL * bedSetting;
        for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
            float lobeSpeed = gust.effectiveSpeedDelayed(lobeLagSteps[face]);
            float upwindDot = AcousticFrame.OCT_AXIS_X[face] * upwindX + AcousticFrame.OCT_AXIS_Z[face] * upwindZ;
            float base = bedLevel * bedGain(lobeSpeed) * upwindWeight(upwindDot);
            float bodyTarget = base * BODY_SHARE * lobeLowAmp[face];
            float formantTarget = base * FORMANT_SHARE * lobeMidAmp[face] * formantGustScale(lobeSpeed);
            float rushTarget = base * RUSH_SHARE * lobeHighAmp[face] * rushGustGate(lobeSpeed);
            if (lobes[face].render(scratch, splitScratch, trebleScratch, count,
                    bodyTarget, formantTarget, rushTarget, lobeSpeed, muffle, swirl)) {
                addFace(foa, start, count, face);
            }
        }

        // Spot share of the bed, gusting in step with the lobe it faces.
        int spotFace = nearestFace(spotDir[0], spotDir[1], spotDir[2]);
        float spotSpeed = gust.effectiveSpeedDelayed(lobeLagSteps[spotFace]);
        float spotBase = bedLevel * bedGain(spotSpeed)
                * upwindWeight(spotDir[0] * upwindX + spotDir[2] * upwindZ);
        float spotFormantTarget = spotBase * FORMANT_SHARE * spotMidAmp * formantGustScale(spotSpeed);
        float spotRushTarget = spotBase * RUSH_SHARE * spotHighAmp * rushGustGate(spotSpeed);
        if (spotBed.render(scratch, splitScratch, trebleScratch, count,
                0.0F, spotFormantTarget, spotRushTarget, spotSpeed, 0.25F * muffle, swirl)) {
            addMono(spotOut, start, count);
            spotActive = true;
        }

        renderBuffet(frame, foa, start, count, speed, speedGain);
        spotActive |= renderAeroacoustics(foa, spotOut, start, count, speed, speedGain);
        spotActive |= renderHiss(foa, spotOut, start, count, speed);
        renderFoliage(foa, start, count, muffle);

        float previousSend = reverbSend;
        reverbSend = REVERB_SEND_LEVEL * reverbSetting * enclosure * (1.0F - absorption);
        reverb.setRoom(meanFreePath, absorption);
        reverb.processFoa(foa, spotOut, start, count, previousSend, reverbSend);

        applyOutputStage(foa, spotOut, start, count, spotActive);
        return spotActive;
    }

    private float computeShelterMuffle() {
        float lowSum = 0.0F;
        float midSum = spotMidAmp * spotMidAmp;
        for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
            lowSum += lobeLowAmp[face] * lobeLowAmp[face];
            midSum += lobeMidAmp[face] * lobeMidAmp[face];
        }
        float midRatio = lowSum > 1.0E-5F ? clamp(midSum / lowSum, 0.0F, 1.0F) : 0.0F;
        return clamp(enclosure * (1.0F - 0.65F * midRatio), 0.0F, 1.0F);
    }

    private void renderBuffet(AcousticFrame frame, float[] foa, int start, int count, float speed, float speedGain) {
        float headwind = Math.max(0.0F, -(frame.lookX * windDirX + frame.lookZ * windDirZ));
        buffetBeta = settle(buffetBeta, headwind, buffetCoefficient);
        float squall = squallFilter.processNormalizedBand(controlNoise.nextGaussian()) * squallNormalization;
        float squallEnvelope = Math.max(0.0F, 1.0F + 0.55F * squall);
        float level = BUFFET_LEVEL * buffetSetting * buffetBeta * lee * smoothstep(0.30F, 0.85F, speed)
                * speedGain * squallEnvelope;
        if (buffet.render(scratch, count, level)) {
            addOmni(foa, start, count);
        }
    }

    private boolean renderAeroacoustics(float[] foa, float[] spotOut, int start, int count, float speed,
            float speedGain) {
        // Portal vent/airway draft dominates indoors; edges add a restrained gust howl outdoors.
        float portalDrive = portalAmp * (0.30F + 0.70F * narrowness);
        float outdoorEdgeDrive = 0.32F * edge * (1.0F - enclosure);
        float draftScale = Math.max(portalDrive, outdoorEdgeDrive);
        float foaShare = (float) Math.sqrt(1.0F - spotShare);
        float speedNorm = clamp(speed / 1.25F, 0.0F, 1.0F);
        float draftQ = AERO_MAX_Q - (AERO_MAX_Q - AERO_MIN_Q) * smoothstep(0.80F, 1.30F, speed);

        float draftEnergy = 0.0F;
        float primaryHz = AERO_BASE_HZ[0];
        for (int voice = 0; voice < 2; voice++) {
            float wanderInput = controlNoise.nextGaussian() * aeroWanderNormalization;
            pitchWander[voice] += (wanderInput - pitchWander[voice]) * aeroWanderCoefficient;
            float wander = clamp(0.45F * AERO_PITCH_WANDER * pitchWander[voice],
                    -AERO_PITCH_WANDER, AERO_PITCH_WANDER);
            float hz = clamp((AERO_BASE_HZ[voice] + AERO_SPEED_HZ[voice] * speedNorm) * (1.0F + wander),
                    AERO_MIN_HZ, AERO_MAX_HZ);
            float gate;
            if (voice == 0) {
                gate = smoothstep(0.28F, 0.95F, speed);
            } else {
                float offset = (speed - AERO_CRITICAL_SPEED[voice]) / AERO_GATE_WIDTH;
                gate = (float) Math.exp(-offset * offset);
            }
            float level = AERO_LEVEL * aeroSetting * AERO_VOICE_WEIGHT[voice] * draftScale * gate
                    * speedGain * portalTransmission(hz);
            draftEnergy += level * level;
            if (voice == 0) {
                primaryHz = hz;
            }
            if (whistles[voice].renderBand(scratch, count, hz, draftQ, AERO_ROLLOFF_HZ[voice], AERO_ROLL_COEFF[voice],
                    level * foaShare)) {
                addDirectional(foa, start, count, portalDir[0], portalDir[1], portalDir[2]);
            }
        }

        boolean spotActive = false;
        float spotLevel = (float) Math.sqrt(spotShare * draftEnergy);
        if (spotWhistle.renderBand(scratch, count, primaryHz, draftQ, AERO_ROLLOFF_HZ[0], AERO_ROLL_COEFF[0],
                spotLevel)) {
            addMono(spotOut, start, count);
            spotActive = true;
        }

        float moanHz = MOAN_MIN_HZ + (MOAN_MAX_HZ - MOAN_MIN_HZ) * clamp(0.45F * narrowness + 0.55F * speedNorm,
                0.0F, 1.0F);
        float eddy = moanEddyFilter.processNormalizedBand(controlNoise.nextGaussian()) * moanEddyNormalization;
        float eddyEnvelope = Math.max(0.15F, 1.0F + 0.45F * eddy);
        float moanDrive = portalAmp * (0.35F + 0.65F * narrowness);
        float moanLevel = MOAN_LEVEL * aeroSetting * moanDrive * smoothstep(0.25F, 0.80F, speed)
                * speedGain * eddyEnvelope * portalTransmission(moanHz);
        if (moan.renderBand(scratch, count, moanHz, MOAN_Q, MOAN_ROLLOFF_HZ, MOAN_ROLL_COEFF, moanLevel)) {
            addDirectional(foa, start, count, portalDir[0], portalDir[1], portalDir[2]);
        }
        return spotActive;
    }

    private boolean renderHiss(float[] foa, float[] spotOut, int start, int count, float speed) {
        float gustRatio = gust.gustFactor() / GUST_FACTOR_REFERENCE;
        float drive = hissDrive * Math.min(MAX_HISS_GUST, gustRatio * gustRatio);
        float speedBlend = clamp(speed / 1.2F, 0.0F, 1.0F);
        float outdoorHz = HISS_MIN_HZ + (HISS_MAX_HZ - HISS_MIN_HZ) * speedBlend;
        float grainHz = 75.0F + 145.0F * Math.min(speed, 1.0F);

        // Outdoor grain hiss from upwind and slightly below, spreading around as the storm grows.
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
        if (hiss[HISS_WINDOW].render(scratch, splitScratch, count, INDOOR_HISS_HZ, INDOOR_HISS_Q,
                grainHz, indoorLevel * windowHissAmp)) {
            addDirectional(foa, start, count, windowHissDir[0], windowHissDir[1], windowHissDir[2]);
        }
        float portalLevel = indoorLevel * portalAmp * (float) Math.sqrt(1.0F - spotShare)
                * portalTransmission(INDOOR_HISS_HZ);
        if (hiss[HISS_PORTAL].render(scratch, splitScratch, count, INDOOR_HISS_HZ, INDOOR_HISS_Q,
                grainHz, portalLevel)) {
            addDirectional(foa, start, count, portalDir[0], portalDir[1], portalDir[2]);
        }
        if (hiss[HISS_SPOT].render(scratch, splitScratch, count, INDOOR_HISS_HZ, INDOOR_HISS_Q,
                grainHz, indoorLevel * spotHissAmp)) {
            addMono(spotOut, start, count);
            return true;
        }
        return false;
    }

    private void renderFoliage(float[] foa, int start, int count, float muffle) {
        float speed = gust.effectiveSpeedDelayed(foliageLagSteps);
        float level = FOLIAGE_LEVEL * foliageSetting * foliageAmp * bedGain(speed);
        float crossX = -windDirZ;
        float crossZ = windDirX;
        float freqScale = 1.0F - 0.25F * muffle;
        float highVoiceScale = 1.0F - 0.55F * muffle;
        for (int voice = 0; voice < 2; voice++) {
            float flutter = flutterFilters[voice].processNormalizedBand(controlNoise.nextGaussian())
                    * flutterNormalization;
            float envelope = Math.max(0.0F, 1.0F + 0.45F * flutter);
            float weight = voice == 0
                    ? 0.85F
                    : 0.45F * (0.4F + 0.6F * Math.min(speed, 1.0F)) * highVoiceScale;
            if (foliage[voice].renderBand(scratch, count, FOLIAGE_HZ[voice] * freqScale, FOLIAGE_Q[voice],
                    FOLIAGE_ROLLOFF_HZ, FOLIAGE_ROLL_COEFF, level * weight * envelope)) {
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
            spotWasActive = false;
            return;
        }
        if (!spotWasActive) {
            spotDipFilter.reset();
            spotUnderwaterFilter.reset();
            spotWasActive = true;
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
        meanFreePath = approach(meanFreePath, frame.meanFreePath, snapping);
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

    private static float formantGustScale(float speed) {
        return 0.55F + 0.65F * smoothstep(0.25F, 1.15F, speed);
    }

    private static float rushGustGate(float speed) {
        float gate = smoothstep(0.38F, 1.18F, speed);
        return gate * gate;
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
        if (value < minimum) {
            return minimum;
        }
        if (value > maximum) {
            return maximum;
        }
        return value;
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

    private static float onePoleAudioCoefficient(float hz) {
        return (float) (1.0 - Math.exp(-2.0 * Math.PI * hz / SAMPLE_RATE));
    }

    private static float fastOnePoleCoefficient(float hz) {
        float omega = TWO_PI_OVER_SAMPLE_RATE * hz;
        return omega / (1.0F + omega);
    }

    private static float controlBandNormalization(double hz, double q) {
        double bandwidth = CytomicSvf.bandPassNoiseBandwidth(hz, q);
        return (float) (1.0 / Math.sqrt(bandwidth / (0.5 * CONTROL_RATE)));
    }

    private static float audioNormalization(double noiseBandwidthHz) {
        return (float) (1.0 / (FastNoiseRng.BIPOLAR_RMS * Math.sqrt(noiseBandwidthHz / (0.5 * SAMPLE_RATE))));
    }

    /**
     * One octahedral lobe (or the spot share) of the storm bed: 4-pole band-limited warm body, a wandering
     * moderate-Q mid wind formant with an -18 dB/oct upper skirt, and a gust-gated upper air rush steeply rolled
     * off above 2.6 kHz.
     */
    private static final class BedVoice {
        private final long seed;
        private final float formantMinHz;
        private final float formantMaxHz;
        private final float formantBaseQ;
        private final float wanderDecay;
        private final float wanderDrive;
        private final FastNoiseRng noise;
        private final CytomicSvf bodyStage1 = new CytomicSvf();
        private final CytomicSvf bodyStage2 = new CytomicSvf();
        private final CytomicSvf formantFilter = new CytomicSvf();
        private final CytomicSvf rushFilter = new CytomicSvf();

        private float wanderState;
        private float hpState1;
        private float hpState2;
        private float formantRoll1;
        private float formantRoll2;
        private float formantRoll3;
        private float rushRoll1;
        private float rushRoll2;
        private float rushRoll3;
        private float bodyGain;
        private float formantGain;
        private float rushGain;

        BedVoice(long seed, float formantMinHz, float formantMaxHz, float formantBaseQ, float wanderTauSeconds) {
            this.seed = seed;
            this.formantMinHz = formantMinHz;
            this.formantMaxHz = formantMaxHz;
            this.formantBaseQ = formantBaseQ;
            this.wanderDecay = (float) (CONTROL_SECONDS / wanderTauSeconds);
            this.wanderDrive = (float) (0.55 * Math.sqrt(2.0 * CONTROL_SECONDS / wanderTauSeconds));
            this.noise = new FastNoiseRng(seed);
        }

        void reset() {
            noise.setSeed(seed);
            bodyStage1.reset();
            bodyStage2.reset();
            formantFilter.reset();
            rushFilter.reset();
            wanderState = 0.0F;
            hpState1 = 0.0F;
            hpState2 = 0.0F;
            formantRoll1 = 0.0F;
            formantRoll2 = 0.0F;
            formantRoll3 = 0.0F;
            rushRoll1 = 0.0F;
            rushRoll2 = 0.0F;
            rushRoll3 = 0.0F;
            bodyGain = 0.0F;
            formantGain = 0.0F;
            rushGain = 0.0F;
        }

        boolean render(float[] scratch, float[] formantBuffer, float[] rushBuffer, int count,
                float bodyTarget, float formantTarget, float rushTarget, float speed, float muffle,
                float sharedSwirl) {
            boolean needBody = bodyGain != 0.0F || bodyTarget > 0.0F;
            boolean needFormant = formantGain != 0.0F || formantTarget > 0.0F;
            boolean needRush = rushGain != 0.0F || rushTarget > 0.0F;
            if (!needBody && !needFormant && !needRush) {
                return false;
            }

            wanderState += -wanderState * wanderDecay + wanderDrive * noise.nextGaussian();
            float localWander = clamp(wanderState, -1.0F, 1.0F);
            float coherentWander = clamp(0.70F * sharedSwirl + 0.30F * localWander, -1.0F, 1.0F);
            float clampedSpeed = clamp(speed, 0.0F, 1.35F);
            float speedBlend = clamp(clampedSpeed / 1.20F, 0.0F, 1.0F);
            float invCount = 1.0F / count;

            if (needBody) {
                float openBodyHz = (BODY_LP_BASE_HZ + BODY_LP_SPEED_HZ * clampedSpeed) * (1.0F + 0.14F * coherentWander);
                float bodyHz = clamp(openBodyHz * (1.0F - BODY_LP_MUFFLE_RATIO * muffle), 95.0F, 480.0F);
                float hpHz = BODY_HP_OPEN_HZ + (BODY_HP_SHELTER_HZ - BODY_HP_OPEN_HZ) * muffle;
                float hpCoeff = fastOnePoleCoefficient(hpHz);
                bodyStage1.setCoefficients(bodyHz, BODY_STAGE1_Q, SAMPLE_RATE);
                bodyStage2.setCoefficients(bodyHz, BODY_STAGE2_Q, SAMPLE_RATE);
                double bodyBw = Math.max(45.0, 1.18 * bodyHz - 0.75 * hpHz);
                float bodyNorm = audioNormalization(bodyBw);

                float h1 = hpState1;
                float h2 = hpState2;
                for (int frame = 0; frame < count; frame++) {
                    float sample = noise.nextBipolar();
                    h1 += (sample - h1) * hpCoeff;
                    float high1 = sample - h1;
                    h2 += (high1 - h2) * hpCoeff;
                    scratch[frame] = high1 - h2;
                }
                hpState1 = h1;
                hpState2 = h2;
                bodyStage1.lowPassInPlace(scratch, count);
                bodyStage2.lowPassInPlace(scratch, count);

                float current = bodyGain;
                float target = Math.max(0.0F, bodyTarget) * bodyNorm;
                float step = (target - current) * invCount;
                for (int frame = 0; frame < count; frame++) {
                    current += step;
                    scratch[frame] *= current;
                }
                bodyGain = target;
            } else {
                Arrays.fill(scratch, 0, count, 0.0F);
            }

            if (needFormant) {
                float rawFormantHz = (formantMinHz + (formantMaxHz - formantMinHz) * speedBlend)
                        * (1.0F + 0.34F * coherentWander);
                float formantHz = clamp(rawFormantHz * (1.0F - 0.30F * muffle), 140.0F, 850.0F);
                float formantQ = clamp(formantBaseQ * (1.0F + 0.14F * speedBlend), 2.2F, 4.5F);
                float rollHz = formantHz * 1.55F;
                float rollCoeff = fastOnePoleCoefficient(rollHz);
                formantFilter.setCoefficients(formantHz, formantQ, SAMPLE_RATE);
                float formantNorm = audioNormalization(CytomicSvf.bandPassNoiseBandwidth(formantHz, formantQ)) * 1.65F;

                for (int frame = 0; frame < count; frame++) {
                    formantBuffer[frame] = noise.nextBipolar();
                }
                formantFilter.normalizedBandInPlace(formantBuffer, count);

                float r1 = formantRoll1;
                float r2 = formantRoll2;
                float r3 = formantRoll3;
                float current = formantGain;
                float target = Math.max(0.0F, formantTarget) * formantNorm;
                float step = (target - current) * invCount;
                for (int frame = 0; frame < count; frame++) {
                    r1 += (formantBuffer[frame] - r1) * rollCoeff;
                    r2 += (r1 - r2) * rollCoeff;
                    r3 += (r2 - r3) * rollCoeff;
                    current += step;
                    scratch[frame] += r3 * current;
                }
                formantRoll1 = r1;
                formantRoll2 = r2;
                formantRoll3 = r3;
                formantGain = target;
            }

            if (needRush) {
                float rushHz = clamp((1050.0F + 950.0F * speedBlend) * (1.0F + 0.14F * coherentWander),
                        900.0F, 2150.0F);
                float rushRollCoeff = RUSH_ROLL_COEFF;
                rushFilter.setCoefficients(rushHz, RUSH_Q, SAMPLE_RATE);
                float ratio = rushHz / RUSH_CUTOFF_HZ;
                float onePlusRatioSq = 1.0F + ratio * ratio;
                float rollComp = onePlusRatioSq * (float) Math.sqrt(onePlusRatioSq) * 0.82F;
                float rushNorm = audioNormalization(CytomicSvf.bandPassNoiseBandwidth(rushHz, RUSH_Q)) * rollComp;

                for (int frame = 0; frame < count; frame++) {
                    rushBuffer[frame] = noise.nextBipolar();
                }
                rushFilter.normalizedBandInPlace(rushBuffer, count);

                float r1 = rushRoll1;
                float r2 = rushRoll2;
                float r3 = rushRoll3;
                float current = rushGain;
                float target = Math.max(0.0F, rushTarget) * rushNorm;
                float step = (target - current) * invCount;
                for (int frame = 0; frame < count; frame++) {
                    r1 += (rushBuffer[frame] - r1) * rushRollCoeff;
                    r2 += (r1 - r2) * rushRollCoeff;
                    r3 += (r2 - r3) * rushRollCoeff;
                    current += step;
                    scratch[frame] += r3 * current;
                }
                rushRoll1 = r1;
                rushRoll2 = r2;
                rushRoll3 = r3;
                rushGain = target;
            }
            return true;
        }
    }

    /**
     * Band-limited headwind pressure buffeting voice (48 Hz 2-pole HP + 135 Hz 2-pole LP).
     */
    private static final class BuffetVoice {
        private final long seed;
        private final FastNoiseRng noise;
        private final CytomicSvf lowPass = new CytomicSvf();
        private final float hpCoeff;
        private final float normalization;
        private float hp1;
        private float hp2;
        private float gain;

        BuffetVoice(long seed) {
            this.seed = seed;
            this.noise = new FastNoiseRng(seed);
            this.hpCoeff = onePoleAudioCoefficient(BUFFET_HP_HZ);
            this.lowPass.setCoefficients(BUFFET_LP_HZ, 0.70710678, SAMPLE_RATE);
            double bw = Math.max(40.0, CytomicSvf.lowPassNoiseBandwidth(BUFFET_LP_HZ, 0.70710678) - 0.75 * BUFFET_HP_HZ);
            this.normalization = audioNormalization(bw);
        }

        void reset() {
            noise.setSeed(seed);
            lowPass.reset();
            hp1 = 0.0F;
            hp2 = 0.0F;
            gain = 0.0F;
        }

        boolean render(float[] scratch, int count, float level) {
            float current = gain;
            if (current == 0.0F && level <= 0.0F) {
                return false;
            }
            float h1 = hp1;
            float h2 = hp2;
            float c = hpCoeff;
            for (int frame = 0; frame < count; frame++) {
                float sample = noise.nextBipolar();
                h1 += (sample - h1) * c;
                float high1 = sample - h1;
                h2 += (high1 - h2) * c;
                scratch[frame] = high1 - h2;
            }
            hp1 = h1;
            hp2 = h2;
            lowPass.lowPassInPlace(scratch, count);
            float target = Math.max(0.0F, level) * normalization;
            applyRamp(scratch, count, current, target);
            gain = target;
            return true;
        }
    }

    /**
     * White noise through a normalized band-pass SVF followed by a 2-stage one-pole upper rolloff (-18 dB/oct
     * upper skirt) so resonators never leak a flat high-frequency static shelf.
     */
    private static final class ResonatorVoice {
        private final long seed;
        private final FastNoiseRng noise;
        private final CytomicSvf filter = new CytomicSvf();
        private float roll1;
        private float roll2;
        private float gain;

        ResonatorVoice(long seed) {
            this.seed = seed;
            this.noise = new FastNoiseRng(seed);
        }

        void reset() {
            noise.setSeed(seed);
            filter.reset();
            roll1 = 0.0F;
            roll2 = 0.0F;
            gain = 0.0F;
        }

        boolean renderBand(float[] scratch, int count, float hz, float q, float rolloffHz, float rollCoeff,
                float level) {
            float current = gain;
            if (current == 0.0F && level <= 0.0F) {
                return false;
            }
            filter.setCoefficients(hz, q, SAMPLE_RATE);
            float ratio = hz / rolloffHz;
            float rollComp = 1.0F + ratio * ratio;
            float target = Math.max(0.0F, level) * audioNormalization(CytomicSvf.bandPassNoiseBandwidth(hz, q))
                    * rollComp;
            for (int frame = 0; frame < count; frame++) {
                scratch[frame] = noise.nextBipolar();
            }
            filter.normalizedBandInPlace(scratch, count);
            float r1 = roll1;
            float r2 = roll2;
            float step = (target - current) / count;
            for (int frame = 0; frame < count; frame++) {
                r1 += (scratch[frame] - r1) * rollCoeff;
                r2 += (r1 - r2) * rollCoeff;
                current += step;
                scratch[frame] = r2 * current;
            }
            roll1 = r1;
            roll2 = r2;
            gain = target;
            return true;
        }
    }

    /**
     * Band-passed noise amplitude-modulated by a spiky squared grain envelope with a steep 2-pole SVF + 1-pole
     * upper rolloff, preserving dry ice-crystal grain impacts without creating a flat >4 kHz white-noise floor.
     */
    private static final class HissVoice {
        private final long seed;
        private final float rolloffHz;
        private final float rollCoeff;
        private final FastNoiseRng noise;
        private final CytomicSvf band = new CytomicSvf();
        private final CytomicSvf lowPass = new CytomicSvf();
        private final CytomicSvf grain = new CytomicSvf();
        private float roll;
        private float gain;

        HissVoice(long seed, float rolloffHz) {
            this.seed = seed;
            this.rolloffHz = rolloffHz;
            this.rollCoeff = onePoleAudioCoefficient(rolloffHz * 1.15F);
            this.noise = new FastNoiseRng(seed);
            this.lowPass.setCoefficients(rolloffHz, 0.70710678, SAMPLE_RATE);
        }

        void reset() {
            noise.setSeed(seed);
            band.reset();
            lowPass.reset();
            grain.reset();
            roll = 0.0F;
            gain = 0.0F;
        }

        boolean render(float[] scratch, float[] grainScratch, int count, float hz, float q,
                float grainHz, float level) {
            float current = gain;
            if (current == 0.0F && level <= 0.0F) {
                return false;
            }
            band.setCoefficients(hz, q, SAMPLE_RATE);
            grain.setCoefficients(grainHz, 0.7, SAMPLE_RATE);
            float ratio = hz / rolloffHz;
            float ratioSq = ratio * ratio;
            float rollComp = (float) Math.sqrt(1.0F + ratioSq * ratioSq) * 1.15F;
            float target = Math.max(0.0F, level) * audioNormalization(CytomicSvf.bandPassNoiseBandwidth(hz, q))
                    * rollComp / GRAIN_ENVELOPE_RMS;
            float grainScale = audioNormalization(CytomicSvf.bandPassNoiseBandwidth(grainHz, 0.7));
            for (int frame = 0; frame < count; frame++) {
                scratch[frame] = noise.nextBipolar();
                grainScratch[frame] = noise.nextBipolar();
            }
            band.normalizedBandInPlace(scratch, count);
            lowPass.lowPassInPlace(scratch, count);
            grain.normalizedBandInPlace(grainScratch, count);
            float r1 = roll;
            float c = rollCoeff;
            float step = (target - current) / count;
            for (int frame = 0; frame < count; frame++) {
                r1 += (scratch[frame] - r1) * c;
                current += step;
                float grainValue = grainScratch[frame] * grainScale;
                scratch[frame] = r1 * (GRAIN_FLOOR + GRAIN_DEPTH * grainValue * grainValue) * current;
            }
            roll = r1;
            gain = target;
            return true;
        }
    }
}
