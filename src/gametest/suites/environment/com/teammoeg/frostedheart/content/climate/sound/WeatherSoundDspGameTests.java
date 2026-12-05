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
import com.teammoeg.frostedheart.FHMain;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;

/**
 * Stage 2 GameTests for the procedural storm DSP: noise moments, Cytomic SVF response and modulation stability,
 * Linkwitz-Riley 3-band flatness, gust field statistics, FDN decay and outdoor silence, calm-snow silence and hiss
 * gating, underwater low-pass, inter-channel decorrelation, spot power conservation, all winter scenarios staying
 * finite, and zero allocation. Measured values are logged with the tag WEATHER_SOUND_DSP.
 */
@GameTestHolder("frostedheart_weather_sound")
@PrefixGameTestTemplate(false)
public final class WeatherSoundDspGameTests {
    private static final int RATE = AudioRingBuffer.SAMPLE_RATE;
    private static final int FRAMES = AudioRingBuffer.BLOCK_FRAMES;
    private static final int CONTROL = StormSynthesizer.CONTROL_INTERVAL;
    private static final ThreadMXBean ALLOCATION_COUNTER = findAllocationCounter();

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void fastNoiseRngMomentsAndIndependence(GameTestHelper helper) {
        FastNoiseRng first = new FastNoiseRng(1L);
        FastNoiseRng second = new FastNoiseRng(2L);
        FastNoiseRng gaussian = new FastNoiseRng(3L);
        int count = 1 << 20;
        double sum = 0.0;
        double sumSquares = 0.0;
        double cross = 0.0;
        double secondSquares = 0.0;
        double gaussianSum = 0.0;
        double gaussianSquares = 0.0;
        float minimum = Float.MAX_VALUE;
        float maximum = -Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            float a = first.nextBipolar();
            float b = second.nextBipolar();
            float g = gaussian.nextGaussian();
            sum += a;
            sumSquares += a * a;
            cross += a * b;
            secondSquares += b * b;
            gaussianSum += g;
            gaussianSquares += g * g;
            minimum = Math.min(minimum, a);
            maximum = Math.max(maximum, a);
        }
        double mean = sum / count;
        double rms = Math.sqrt(sumSquares / count);
        double correlation = cross / Math.sqrt(sumSquares * secondSquares);
        double gaussianMean = gaussianSum / count;
        double gaussianVariance = gaussianSquares / count - gaussianMean * gaussianMean;
        FHMain.LOGGER.info("WEATHER_SOUND_DSP rng mean={} rms={} streamCorrelation={} gaussianMean={} "
                + "gaussianVariance={}", mean, rms, correlation, gaussianMean, gaussianVariance);

        helper.assertTrue(minimum >= -1.0F && maximum < 1.0F, "bipolar noise must stay in [-1, 1)");
        helper.assertTrue(Math.abs(mean) < 0.004, "bipolar noise mean " + mean);
        helper.assertTrue(Math.abs(rms / FastNoiseRng.BIPOLAR_RMS - 1.0) < 0.005, "bipolar noise RMS " + rms);
        helper.assertTrue(Math.abs(correlation) < 0.005, "streams with different seeds correlate " + correlation);
        helper.assertTrue(Math.abs(gaussianMean) < 0.005, "gaussian mean " + gaussianMean);
        helper.assertTrue(Math.abs(gaussianVariance - 1.0) < 0.01, "gaussian variance " + gaussianVariance);

        FastNoiseRng replay = new FastNoiseRng(1L);
        FastNoiseRng reference = new FastNoiseRng(1L);
        for (int i = 0; i < 1000; i++) {
            helper.assertTrue(replay.nextInt() == reference.nextInt(), "same seed must replay the same stream");
        }
        replay.setSeed(1L);
        reference.setSeed(1L);
        helper.assertTrue(replay.nextInt() == reference.nextInt(), "setSeed must restart the stream");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void cytomicSvfMatchesBilinearResponseAndSurvivesModulation(GameTestHelper helper) {
        double[][] configurations = {{1000.0, 0.70710678}, {400.0, 0.5}, {5000.0, 2.0}, {200.0, 8.0},
                {2500.0, 16.0}};
        double[] ratios = {0.25, 0.5, 1.0, 2.0, 4.0};
        double worstErrorDb = 0.0;
        for (double[] configuration : configurations) {
            double cutoff = configuration[0];
            double q = configuration[1];
            for (double ratio : ratios) {
                int frequency = (int) Math.round(cutoff * ratio);
                if (frequency < 10 || frequency >= CytomicSvf.MAX_CUTOFF_RATIO * RATE) {
                    continue;
                }
                double[] measured = measureSvf(cutoff, q, frequency);
                double omega = Math.tan(Math.PI * frequency / RATE) / Math.tan(Math.PI * cutoff / RATE);
                double k = 1.0 / q;
                double denominator = Math.sqrt((1.0 - omega * omega) * (1.0 - omega * omega)
                        + k * k * omega * omega);
                double[] expected = {1.0 / denominator, k * omega / denominator, omega * omega / denominator};
                String[] outputs = {"low", "normalizedBand", "high"};
                for (int output = 0; output < 3; output++) {
                    if (expected[output] < 1.0E-3) {
                        continue;
                    }
                    double errorDb = 20.0 * Math.log10(measured[output] / expected[output]);
                    worstErrorDb = Math.max(worstErrorDb, Math.abs(errorDb));
                    helper.assertTrue(Math.abs(errorDb) <= 0.05, String.format(Locale.ROOT,
                            "SVF %s fc=%.0f Q=%.2f at %d Hz is off by %.3f dB", outputs[output], cutoff, q,
                            frequency, errorDb));
                }
            }
        }

        CytomicSvf swept = new CytomicSvf();
        FastNoiseRng noise = new FastNoiseRng(7L);
        float largest = 0.0F;
        for (int block = 0; block < 15000; block++) {
            double cutoff = 10.0 * Math.pow(3000.0, noise.nextFloat());
            swept.setCoefficients(cutoff, CytomicSvf.MAX_Q, RATE);
            for (int i = 0; i < CONTROL; i++) {
                swept.process(noise.nextBipolar());
                float low = swept.low();
                float band = swept.band();
                float high = swept.high();
                if (!Float.isFinite(low) || !Float.isFinite(band) || !Float.isFinite(high)) {
                    helper.fail("SVF went non-finite under fast cutoff modulation at block " + block);
                    return;
                }
                largest = Math.max(largest, Math.max(Math.abs(low), Math.max(Math.abs(band), Math.abs(high))));
            }
        }
        FHMain.LOGGER.info("WEATHER_SOUND_DSP svf worstResponseError={} dB sweptPeak={}", worstErrorDb, largest);
        helper.assertTrue(largest < 1000.0F, "SVF output grew to " + largest + " under fast modulation at Q=16");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void linkwitzRileyThreeBandsSumFlat(GameTestHelper helper) {
        int points = 24;
        double minimumDb = Double.MAX_VALUE;
        double maximumDb = -Double.MAX_VALUE;
        for (int point = 0; point < points; point++) {
            int frequency = (int) Math.round(20.0 * Math.pow(1000.0, point / (double) (points - 1)));
            double[] bands = measureCrossover(frequency);
            double sumDb = 20.0 * Math.log10(bands[3]);
            minimumDb = Math.min(minimumDb, sumDb);
            maximumDb = Math.max(maximumDb, sumDb);
            helper.assertTrue(Math.abs(sumDb) <= 0.5, String.format(Locale.ROOT,
                    "3-band sum at %d Hz is %.3f dB", frequency, sumDb));
        }
        double[] bass = measureCrossover(100);
        double[] presence = measureCrossover(1000);
        double[] treble = measureCrossover(10000);
        FHMain.LOGGER.info("WEATHER_SOUND_DSP crossover sum range {} .. {} dB, 1 kHz mid {} dB", minimumDb, maximumDb,
                20.0 * Math.log10(presence[1]));
        helper.assertTrue(20.0 * Math.log10(bass[0]) > -1.0 && 20.0 * Math.log10(bass[2]) < -30.0,
                "100 Hz must sit in the low band");
        helper.assertTrue(20.0 * Math.log10(presence[1]) > -3.5, "1 kHz must sit in the mid band");
        helper.assertTrue(20.0 * Math.log10(treble[2]) > -1.0 && 20.0 * Math.log10(treble[0]) < -30.0,
                "10 kHz must sit in the high band");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void gustFieldStaysBoundedBreathesAndRisesFasterThanItFalls(GameTestHelper helper) {
        GustField field = new GustField(42L, StormSynthesizer.CONTROL_SECONDS);
        int steps = (int) Math.round(600.0 / StormSynthesizer.CONTROL_SECONDS);
        int sampleEvery = 15;
        float[] gains = new float[steps / sampleEvery];
        float[] recentFactors = new float[1024];
        int shortLag = field.lagSteps(0.15);
        int longLag = field.lagSteps(0.64);
        double macroSum = 0.0;
        double macroSquares = 0.0;
        double riseSum = 0.0;
        long riseCount = 0L;
        double fallSum = 0.0;
        long fallCount = 0L;
        float minimumSpeed = Float.MAX_VALUE;
        float maximumSpeed = -Float.MAX_VALUE;
        float previousEnvelope = 0.0F;
        int gainCount = 0;
        for (int step = 0; step < steps; step++) {
            field.step(1.0F);
            float speed = field.effectiveSpeed();
            if (!Float.isFinite(speed)) {
                helper.fail("gust speed went non-finite at step " + step);
                return;
            }
            minimumSpeed = Math.min(minimumSpeed, speed);
            maximumSpeed = Math.max(maximumSpeed, speed);
            macroSum += field.macro();
            macroSquares += field.macro() * field.macro();
            float envelope = field.envelope();
            float delta = envelope - previousEnvelope;
            if (step > 0) {
                if (delta > 0.0F) {
                    riseSum += delta;
                    riseCount++;
                } else if (delta < 0.0F) {
                    fallSum -= delta;
                    fallCount++;
                }
            }
            previousEnvelope = envelope;
            recentFactors[step & 1023] = field.gustFactor();
            if (step > 1024 && step % 997 == 0) {
                helper.assertTrue(field.gustFactorDelayed(shortLag) == recentFactors[(step - shortLag) & 1023]
                        && field.gustFactorDelayed(longLag) == recentFactors[(step - longLag) & 1023],
                        "lagged gust taps must return the factor from that many steps ago");
            }
            if (step % sampleEvery == 0 && gainCount < gains.length) {
                gains[gainCount++] = (float) Math.pow(speed, StormSynthesizer.BED_GAIN_EXPONENT);
            }
        }
        double macroMean = macroSum / steps;
        double macroStd = Math.sqrt(macroSquares / steps - macroMean * macroMean);
        double riseRate = riseSum / Math.max(1L, riseCount);
        double fallRate = fallSum / Math.max(1L, fallCount);
        Arrays.sort(gains, 0, gainCount);
        float p10 = gains[gainCount / 10];
        float p90 = gains[gainCount * 9 / 10];
        double swingDb = 20.0 * Math.log10(p90 / Math.max(p10, 1.0E-9F));
        FHMain.LOGGER.info("WEATHER_SOUND_DSP gust speed {} .. {}, macroStd={} riseRate={} fallRate={} "
                + "bedGainSwing p10..p90={} dB", minimumSpeed, maximumSpeed, macroStd, riseRate, fallRate, swingDb);
        helper.assertTrue(minimumSpeed >= 0.0F && maximumSpeed <= GustField.MAX_EFFECTIVE_SPEED,
                "effective speed left [0, 1.4]: " + minimumSpeed + " .. " + maximumSpeed);
        helper.assertTrue(macroStd > 0.25 && macroStd < 0.45, "macro gust std " + macroStd);
        helper.assertTrue(riseRate > 2.0 * fallRate, "gusts must rise faster than they fall: rise " + riseRate
                + " fall " + fallRate);
        helper.assertTrue(swingDb >= 6.0 && swingDb <= 13.0, "bed gain swing " + swingDb + " dB");

        GustField calm = new GustField(43L, StormSynthesizer.CONTROL_SECONDS);
        for (int step = 0; step < 10000; step++) {
            calm.step(0.0F);
            if (calm.effectiveSpeed() != 0.0F) {
                helper.fail("calm wind must give exactly zero effective speed");
                return;
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void hadamardFdnDecaysStablyAndStaysSilentWithoutSend(GameTestHelper helper) {
        HadamardFdnReverb reverb = new HadamardFdnReverb(RATE);
        float[] foa = new float[CONTROL * FoaEncoder.FOA_CHANNELS];
        float[] mono = new float[CONTROL];
        FastNoiseRng noise = new FastNoiseRng(9L);

        // Zero send leaves the dry signal untouched and keeps the network idle.
        reverb.setRoom(3.0F, 0.15F);
        float[] dryW = new float[CONTROL];
        for (int block = 0; block < 1000; block++) {
            fillNoise(foa, mono, noise, 0.5F, true);
            for (int i = 0; i < CONTROL; i++) {
                dryW[i] = foa[i * FoaEncoder.FOA_CHANNELS];
            }
            reverb.processFoa(foa, mono, 0, CONTROL, 0.0F, 0.0F);
            for (int i = 0; i < CONTROL; i++) {
                int base = i * FoaEncoder.FOA_CHANNELS;
                if (foa[base] != dryW[i] || foa[base + 1] != 0.0F || foa[base + 2] != 0.0F
                        || foa[base + 3] != 0.0F) {
                    helper.fail("reverb with zero send changed the signal");
                    return;
                }
            }
        }
        helper.assertTrue(reverb.isIdle(), "reverb with zero send must stay idle");

        // Impulse in the largest, hardest room decays window by window.
        reverb.reset();
        reverb.setRoom(AcousticFrame.MAX_MEAN_FREE_PATH, AcousticFrame.MIN_MEAN_ABSORPTION);
        int windowBlocks = RATE / 2 / CONTROL;
        double[] windowEnergy = new double[24];
        for (int block = 0; block < windowEnergy.length * windowBlocks; block++) {
            Arrays.fill(foa, 0.0F);
            Arrays.fill(mono, 0.0F);
            boolean first = block == 0;
            if (first) {
                foa[0] = 1.0F;
            }
            reverb.processFoa(foa, mono, 0, CONTROL, first ? 1.0F : 0.0F, first ? 1.0F : 0.0F);
            if (first) {
                foa[0] -= 1.0F;
            }
            double energy = 0.0;
            for (float sample : foa) {
                if (!Float.isFinite(sample)) {
                    helper.fail("reverb tail went non-finite");
                    return;
                }
                energy += sample * sample;
            }
            windowEnergy[block / windowBlocks] += energy;
        }
        for (int window = 1; window < 10; window++) {
            helper.assertTrue(windowEnergy[window] <= windowEnergy[window - 1] * 1.05,
                    "reverb tail grew in window " + window + ": " + windowEnergy[window - 1] + " -> "
                            + windowEnergy[window]);
        }
        helper.assertTrue(windowEnergy[10] < windowEnergy[0] * 1.0E-6,
                "reverb tail must fall 60 dB within 5 seconds: " + windowEnergy[10] / windowEnergy[0]);
        helper.assertTrue(reverb.isIdle(), "reverb must go idle after its tail decays");

        // Continuous noise while the room keeps changing stays bounded.
        reverb.reset();
        float largest = 0.0F;
        for (int block = 0; block < 20 * RATE / CONTROL; block++) {
            if (block % 150 == 0) {
                reverb.setRoom(1.0F + 19.0F * noise.nextFloat(), 0.04F + 0.81F * noise.nextFloat());
            }
            fillNoise(foa, mono, noise, 0.5F, false);
            reverb.processFoa(foa, mono, 0, CONTROL, 1.0F, 1.0F);
            for (float sample : foa) {
                if (!Float.isFinite(sample)) {
                    helper.fail("reverb went non-finite while the room changed");
                    return;
                }
                largest = Math.max(largest, Math.abs(sample));
            }
        }
        helper.assertTrue(largest < 20.0F, "reverb output reached " + largest + " under changing rooms");

        double cabinDb = reverbGainDb(3.0F, 0.15F);
        double caveDb = reverbGainDb(8.0F, 0.06F);
        double snowHutDb = reverbGainDb(3.0F, 0.78F);
        FHMain.LOGGER.info("WEATHER_SOUND_DSP reverb tail/input cabin={} dB cave={} dB snowHut={} dB, "
                + "changingRoomPeak={}", cabinDb, caveDb, snowHutDb, largest);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void calmSnowfallIsSilentAndHissNeedsColdBlowingSnow(GameTestHelper helper) {
        float[] foa = new float[FRAMES * FoaEncoder.FOA_CHANNELS];
        float[] spot = new float[FRAMES];

        AcousticFrame calm = scenario(Scenario.CALM_SNOWFALL);
        StormSynthesizer synth = new StormSynthesizer(11L);
        for (int block = 0; block < 50; block++) {
            boolean spotActive = synth.renderBlock(calm, foa, spot, FRAMES);
            helper.assertTrue(!spotActive, "calm snowfall must not start the spot emitter");
            for (float sample : foa) {
                if (sample != 0.0F) {
                    helper.fail("calm snowfall must be exactly silent, got " + sample);
                    return;
                }
            }
        }

        AcousticFrame blowing = scenario(Scenario.OPEN_PLAIN);
        blowing.windNorm = 0.8F;
        blowing.blowingAmount = 0.9F;
        AcousticFrame warm = scenario(Scenario.OPEN_PLAIN);
        warm.windNorm = 0.8F;
        warm.blowingAmount = 0.9F;
        warm.coldEnoughToSnow = false;
        AcousticFrame barelyBlowing = scenario(Scenario.OPEN_PLAIN);
        barelyBlowing.windNorm = 0.8F;
        barelyBlowing.blowingAmount = 0.01F;

        StormSynthesizer withHiss = new StormSynthesizer(12L);
        StormSynthesizer tooWarm = new StormSynthesizer(12L);
        StormSynthesizer tooCalm = new StormSynthesizer(12L);
        float[] warmFoa = new float[foa.length];
        float[] calmFoa = new float[foa.length];
        BandProbe hissProbe = new BandProbe(4000.0, true);
        BandProbe warmProbe = new BandProbe(4000.0, true);
        double hissEnergy = 0.0;
        double warmEnergy = 0.0;
        for (int block = 0; block < 100; block++) {
            withHiss.renderBlock(blowing, foa, spot, FRAMES);
            tooWarm.renderBlock(warm, warmFoa, spot, FRAMES);
            tooCalm.renderBlock(barelyBlowing, calmFoa, spot, FRAMES);
            if (!Arrays.equals(warmFoa, calmFoa)) {
                helper.fail("hiss must be exactly zero both when too warm and when blowing < 0.02");
                return;
            }
            if (block >= 20) {
                hissEnergy += hissProbe.energyOfW(foa);
                warmEnergy += warmProbe.energyOfW(warmFoa);
            }
        }
        double hissGainDb = 10.0 * Math.log10(hissEnergy / warmEnergy);
        FHMain.LOGGER.info("WEATHER_SOUND_DSP hiss adds {} dB above 4 kHz at blowingAmount 0.9", hissGainDb);
        helper.assertTrue(hissGainDb > 3.0, "blowing snow hiss must add energy above 4 kHz, got " + hissGainDb
                + " dB");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void underwaterLowPassesTheStorm(GameTestHelper helper) {
        float[] dry = new float[FRAMES * FoaEncoder.FOA_CHANNELS];
        float[] wet = new float[FRAMES * FoaEncoder.FOA_CHANNELS];
        float[] spot = new float[FRAMES];
        AcousticFrame surface = scenario(Scenario.OPEN_PLAIN);
        AcousticFrame underwater = scenario(Scenario.UNDERWATER);
        StormSynthesizer surfaceSynth = new StormSynthesizer(13L);
        StormSynthesizer underwaterSynth = new StormSynthesizer(13L);
        BandProbe dryHigh = new BandProbe(2000.0, true);
        BandProbe wetHigh = new BandProbe(2000.0, true);
        BandProbe dryLow = new BandProbe(200.0, false);
        BandProbe wetLow = new BandProbe(200.0, false);
        double dryHighEnergy = 0.0;
        double wetHighEnergy = 0.0;
        double dryLowEnergy = 0.0;
        double wetLowEnergy = 0.0;
        for (int block = 0; block < 110; block++) {
            surfaceSynth.renderBlock(surface, dry, spot, FRAMES);
            underwaterSynth.renderBlock(underwater, wet, spot, FRAMES);
            if (block >= 10) {
                dryHighEnergy += dryHigh.energyOfW(dry);
                wetHighEnergy += wetHigh.energyOfW(wet);
                dryLowEnergy += dryLow.energyOfW(dry);
                wetLowEnergy += wetLow.energyOfW(wet);
            }
        }
        double highDb = 10.0 * Math.log10(wetHighEnergy / dryHighEnergy);
        double lowDb = 10.0 * Math.log10(wetLowEnergy / dryLowEnergy);
        FHMain.LOGGER.info("WEATHER_SOUND_DSP underwater above 2 kHz {} dB, below 200 Hz {} dB", highDb, lowDb);
        helper.assertTrue(highDb < -20.0, "underwater must cut highs by more than 20 dB, got " + highDb);
        helper.assertTrue(lowDb > -3.0, "underwater must keep the low surge, got " + lowDb + " dB");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void diffusePlainAndSpotEmitterStayDecorrelated(GameTestHelper helper) {
        float[] foa = new float[FRAMES * FoaEncoder.FOA_CHANNELS];
        float[] spot = new float[FRAMES];
        SignalStats plain = render(new StormSynthesizer(14L), scenario(Scenario.OPEN_PLAIN), 10, 300, foa, spot);
        double xy = correlation(plain.crossXY, plain.energyX, plain.energyY);
        double yz = correlation(plain.crossYZ, plain.energyY, plain.energyZ);
        double xz = correlation(plain.crossXZ, plain.energyX, plain.energyZ);

        SignalStats window = render(new StormSynthesizer(15L), scenario(Scenario.TRAPDOOR_WINDOW), 10, 300, foa,
                spot);
        double spotCorrelation = correlation(window.crossWSpot, window.energyW, window.energySpot);
        FHMain.LOGGER.info("WEATHER_SOUND_DSP correlation plain XY={} YZ={} XZ={}, trapdoor W-spot={}", xy, yz, xz,
                spotCorrelation);
        helper.assertTrue(Math.abs(xy) < 0.1 && Math.abs(yz) < 0.1 && Math.abs(xz) < 0.1,
                "diffuse plain channels correlate: XY=" + xy + " YZ=" + yz + " XZ=" + xz);
        helper.assertTrue(window.energySpot > 0.0, "trapdoor window must drive the spot emitter");
        helper.assertTrue(Math.abs(spotCorrelation) < 0.1, "FOA W and spot correlate " + spotCorrelation);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void spotTransferConservesTotalPower(GameTestHelper helper) {
        float[] foa = new float[FRAMES * FoaEncoder.FOA_CHANNELS];
        float[] spot = new float[FRAMES];
        float[] weights = {0.0F, 0.5F, 1.0F};
        double referenceEnergy = 0.0;
        for (float weight : weights) {
            SignalStats stats = render(new StormSynthesizer(16L), doorwayWithSpot(weight), 20, 250, foa, spot);
            double total = stats.energyW + stats.energySpot;
            if (weight == 0.0F) {
                referenceEnergy = total;
                helper.assertTrue(stats.energySpot == 0.0, "spotWeight 0 must keep the spot emitter silent");
                continue;
            }
            double changeDb = 10.0 * Math.log10(total / referenceEnergy);
            double spotFraction = stats.energySpot / total;
            FHMain.LOGGER.info("WEATHER_SOUND_DSP spotWeight={} total power change {} dB, spot carries {}",
                    weight, changeDb, spotFraction);
            helper.assertTrue(Math.abs(changeDb) < 0.5, "spotWeight " + weight + " changed total power by "
                    + changeDb + " dB");
            helper.assertTrue(spotFraction > 0.03, "spotWeight " + weight + " moved only " + spotFraction
                    + " of the power to the spot");
            helper.assertTrue(stats.peak <= 1.0F && stats.spotPeak <= 1.0F, "doorway output clipped");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void allWinterScenariosStayFiniteBoundedAndOrdered(GameTestHelper helper) {
        float[] foa = new float[FRAMES * FoaEncoder.FOA_CHANNELS];
        float[] spot = new float[FRAMES];
        double[] rms = new double[Scenario.values().length];
        for (Scenario scenario : Scenario.values()) {
            SignalStats stats = render(new StormSynthesizer(17L), scenario(scenario), 15, 60, foa, spot);
            rms[scenario.ordinal()] = stats.rmsW();
            FHMain.LOGGER.info(String.format(Locale.ROOT,
                    "WEATHER_SOUND_DSP scenario %-16s W rms=%.4f (%.1f dBFS) peak=%.3f spot rms=%.4f "
                            + "spot peak=%.3f spot blocks=%d",
                    scenario, stats.rmsW(), 20.0 * Math.log10(Math.max(stats.rmsW(), 1.0E-9)), stats.peak,
                    stats.rmsSpot(), stats.spotPeak, stats.spotActiveBlocks));
            helper.assertTrue(stats.finite, scenario + " produced a non-finite sample");
            helper.assertTrue(stats.peak <= 1.0F && stats.spotPeak <= 1.0F, scenario + " exceeded full scale");
        }
        double plain = rms[Scenario.OPEN_PLAIN.ordinal()];
        helper.assertTrue(plain > 0.02 && plain < 0.3, "open plain blizzard W rms " + plain);

        SignalStats longRun = render(new StormSynthesizer(22L), scenario(Scenario.OPEN_PLAIN), 15, 1000, foa, spot);
        FHMain.LOGGER.info(String.format(Locale.ROOT,
                "WEATHER_SOUND_DSP open plain blizzard over 30 s: W rms=%.4f (%.1f dBFS) peak=%.3f",
                longRun.rmsW(), 20.0 * Math.log10(longRun.rmsW()), longRun.peak));
        helper.assertTrue(rms[Scenario.CALM_SNOWFALL.ordinal()] == 0.0, "calm snowfall must be silent");
        helper.assertTrue(rms[Scenario.STONE_BUNKER.ordinal()] < 1.0E-6, "stone bunker must be silent");
        helper.assertTrue(rms[Scenario.WOOD_CABIN.ordinal()] < plain * 0.5,
                "closed cabin must be at least 6 dB quieter than the plain");
        helper.assertTrue(rms[Scenario.LEE_BEHIND_WALL.ordinal()] < plain, "lee must be quieter than the plain");

        // One synthesizer walking through every scenario with a snap at each change stays finite and bounded.
        StormSynthesizer walker = new StormSynthesizer(18L);
        int generation = 0;
        for (Scenario scenario : Scenario.values()) {
            AcousticFrame frame = scenario(scenario);
            frame.snapGeneration = ++generation;
            SignalStats stats = render(walker, frame, 0, 20, foa, spot);
            helper.assertTrue(stats.finite && stats.peak <= 1.0F && stats.spotPeak <= 1.0F,
                    "walking into " + scenario + " broke the output");
        }

        AcousticFrame broken = scenario(Scenario.OPEN_PLAIN);
        broken.windNorm = Float.NaN;
        broken.octMid[2] = Float.POSITIVE_INFINITY;
        broken.portalDirX = Float.NaN;
        broken.meanFreePath = -5.0F;
        broken.spotWeight = Float.NaN;
        broken.sanitize();
        SignalStats sanitized = render(new StormSynthesizer(19L), broken, 0, 20, foa, spot);
        helper.assertTrue(sanitized.finite && sanitized.peak <= 1.0F, "a sanitized broken frame broke the output");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void renderBlockAllocatesNothing(GameTestHelper helper) {
        float[] foa = new float[FRAMES * FoaEncoder.FOA_CHANNELS];
        float[] spot = new float[FRAMES];
        AcousticFrame everything = scenario(Scenario.TRAPDOOR_WINDOW);
        everything.foliageGain = 0.6F;
        everything.windowHissGain = 0.3F;
        everything.leeFactor = 0.6F;
        everything.edgeFactor = 1.0F;
        everything.sanitize();
        StormSynthesizer synth = new StormSynthesizer(20L);
        for (int block = 0; block < 300; block++) {
            synth.renderBlock(everything, foa, spot, FRAMES);
        }
        long allocatedBefore = allocatedBytes();
        for (int block = 0; block < 100; block++) {
            synth.renderBlock(everything, foa, spot, FRAMES);
        }
        long allocated = allocatedBytes() - allocatedBefore;

        long totalNanos = 0L;
        long slowestNanos = 0L;
        int timedBlocks = 200;
        for (int block = 0; block < timedBlocks; block++) {
            long start = System.nanoTime();
            synth.renderBlock(everything, foa, spot, FRAMES);
            long elapsed = System.nanoTime() - start;
            totalNanos += elapsed;
            slowestNanos = Math.max(slowestNanos, elapsed);
        }
        double averageMillis = totalNanos / (double) timedBlocks * 1.0E-6;
        FHMain.LOGGER.info("WEATHER_SOUND_DSP render all layers avg={} ms max={} ms per 30 ms block, allocated={} B "
                + "over 100 blocks, bedNoiseNormalization={}", averageMillis, slowestNanos * 1.0E-6,
                ALLOCATION_COUNTER != null ? allocated : -1L, StormSynthesizer.bedNoiseNormalization());
        if (ALLOCATION_COUNTER != null) {
            helper.assertTrue(allocated == 0L, "renderBlock allocated " + allocated + " bytes over 100 blocks");
        }
        helper.assertTrue(averageMillis < 5.0, "renderBlock averaged " + averageMillis + " ms per block");
        helper.succeed();
    }

    private enum Scenario {
        OPEN_PLAIN,
        LEE_BEHIND_WALL,
        RAVINE_FLOOR,
        CONIFER_FOREST,
        TRAPDOOR_WINDOW,
        BENT_CAVE,
        WOOD_CABIN,
        STONE_BUNKER,
        UNDERWATER,
        CALM_SNOWFALL
    }

    private static AcousticFrame scenario(Scenario scenario) {
        AcousticFrame frame = new AcousticFrame();
        frame.windNorm = 1.0F;
        frame.windDirX = 0.8F;
        frame.windDirZ = 0.6F;
        frame.snowfallIntensity = 1.0F;
        frame.stormIntensity = 1.0F;
        frame.blowingAmount = 1.0F;
        frame.coldEnoughToSnow = true;
        frame.eyeX = 0.5;
        frame.eyeY = 70.6;
        frame.eyeZ = 0.5;
        frame.lookX = 0.0F;
        frame.lookY = 0.0F;
        frame.lookZ = -1.0F;
        frame.rightX = 1.0F;
        frame.rightY = 0.0F;
        frame.rightZ = 0.0F;
        setAllBands(frame, 0.14F, 0.14F, 0.40F, 0.04F, 0.14F, 0.14F);
        setPortal(frame, -0.8F, 0.0F, -0.6F, 0.0F, AcousticFrame.MAX_PORTAL_CUTOFF_HZ, 0.0F);
        frame.leeFactor = 1.0F;
        frame.edgeFactor = 0.05F;
        frame.enclosure = 0.0F;
        frame.meanFreePath = AcousticFrame.MAX_MEAN_FREE_PATH;
        frame.meanAbsorption = 0.78F;
        switch (scenario) {
            case OPEN_PLAIN -> {
            }
            case LEE_BEHIND_WALL -> {
                setBands(frame.octLow, 0.12F, 0.04F, 0.36F, 0.04F, 0.12F, 0.04F);
                setBands(frame.octMid, 0.12F, 0.01F, 0.36F, 0.04F, 0.12F, 0.01F);
                setBands(frame.octHigh, 0.12F, 0.005F, 0.36F, 0.04F, 0.12F, 0.005F);
                setPortal(frame, 0.0F, 0.7F, -0.7F, 0.3F, AcousticFrame.MAX_PORTAL_CUTOFF_HZ, 0.1F);
                frame.leeFactor = 0.25F;
                frame.edgeFactor = 0.6F;
            }
            case RAVINE_FLOOR -> {
                setAllBands(frame, 0.02F, 0.02F, 0.35F, 0.02F, 0.02F, 0.02F);
                setPortal(frame, 0.0F, 1.0F, 0.0F, 0.4F, AcousticFrame.MAX_PORTAL_CUTOFF_HZ, 0.2F);
                frame.leeFactor = 0.1F;
                frame.edgeFactor = 0.7F;
                frame.enclosure = 0.3F;
                frame.meanFreePath = 6.0F;
                frame.meanAbsorption = 0.5F;
            }
            case CONIFER_FOREST -> {
                setAllBands(frame, 0.12F, 0.12F, 0.30F, 0.04F, 0.12F, 0.12F);
                frame.foliageDirX = 0.0F;
                frame.foliageDirY = 1.0F;
                frame.foliageDirZ = 0.0F;
                frame.foliageGain = 0.8F;
                frame.leeFactor = 0.6F;
                frame.edgeFactor = 0.4F;
            }
            case TRAPDOOR_WINDOW -> configureDoorway(frame, 0.9F);
            case BENT_CAVE -> {
                setBands(frame.octLow, 0.08F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
                setBands(frame.octMid, 0.02F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
                setBands(frame.octHigh, 0.002F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
                setPortal(frame, 1.0F, 0.0F, 0.0F, 0.3F, 600.0F, 0.3F);
                frame.leeFactor = 0.0F;
                frame.edgeFactor = 0.2F;
                frame.enclosure = 1.0F;
                frame.meanFreePath = 4.0F;
                frame.meanAbsorption = 0.06F;
            }
            case WOOD_CABIN -> {
                setBands(frame.octLow, 0.035F, 0.035F, 0.035F, 0.0F, 0.035F, 0.035F);
                setBands(frame.octMid, 0.003F, 0.003F, 0.003F, 0.0F, 0.003F, 0.003F);
                setBands(frame.octHigh, 0.0003F, 0.0003F, 0.0003F, 0.0F, 0.0003F, 0.0003F);
                frame.windowHissDirX = 0.0F;
                frame.windowHissDirY = 0.0F;
                frame.windowHissDirZ = -1.0F;
                frame.windowHissGain = 0.15F;
                frame.leeFactor = 0.0F;
                frame.edgeFactor = 0.0F;
                frame.enclosure = 1.0F;
                frame.meanFreePath = 3.0F;
                frame.meanAbsorption = 0.15F;
            }
            case STONE_BUNKER -> {
                setAllBands(frame, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
                frame.leeFactor = 0.0F;
                frame.edgeFactor = 0.0F;
                frame.enclosure = 1.0F;
                frame.meanFreePath = 3.0F;
                frame.meanAbsorption = 0.06F;
            }
            case UNDERWATER -> frame.underwater = true;
            case CALM_SNOWFALL -> {
                frame.windNorm = 0.0F;
                frame.stormIntensity = 0.0F;
                frame.blowingAmount = 0.0F;
            }
        }
        frame.sanitize();
        return frame;
    }

    /**
     * Doorway to the north whose mid, high and hiss energy is split between FOA and the spot emitter.
     */
    private static AcousticFrame doorwayWithSpot(float spotWeight) {
        AcousticFrame frame = scenario(Scenario.OPEN_PLAIN);
        configureDoorway(frame, spotWeight);
        frame.leeFactor = 0.0F;
        frame.blowingAmount = 0.8F;
        frame.enclosure = 0.5F;
        frame.sanitize();
        return frame;
    }

    private static void configureDoorway(AcousticFrame frame, float spotWeight) {
        float opening = 0.3F;
        float share = AcousticFrame.SPOT_SHARE_PER_WEIGHT * spotWeight;
        setBands(frame.octLow, 0.02F, 0.02F, 0.02F, 0.02F, 0.02F, opening);
        setBands(frame.octMid, 0.02F, 0.02F, 0.02F, 0.02F, 0.02F, opening * (1.0F - share));
        setBands(frame.octHigh, 0.02F, 0.02F, 0.02F, 0.02F, 0.02F, opening * (1.0F - share));
        setPortal(frame, 0.0F, 0.0F, -1.0F, opening, AcousticFrame.MAX_PORTAL_CUTOFF_HZ, 0.8F);
        frame.spotWeight = spotWeight;
        frame.spotMid = opening * share;
        frame.spotHigh = opening * share;
        frame.spotHiss = opening * share;
        frame.spotX = frame.eyeX;
        frame.spotY = frame.eyeY;
        frame.spotZ = frame.eyeZ - 3.0;
        frame.spotRadius = 0.8F;
        frame.leeFactor = 0.05F;
        frame.edgeFactor = 0.8F;
        frame.enclosure = 0.85F;
        frame.meanFreePath = 3.0F;
        frame.meanAbsorption = 0.15F;
    }

    private static void setAllBands(AcousticFrame frame, float east, float west, float up, float down, float south,
            float north) {
        setBands(frame.octLow, east, west, up, down, south, north);
        setBands(frame.octMid, east, west, up, down, south, north);
        setBands(frame.octHigh, east, west, up, down, south, north);
    }

    private static void setBands(float[] band, float east, float west, float up, float down, float south,
            float north) {
        band[AcousticFrame.FACE_EAST] = east;
        band[AcousticFrame.FACE_WEST] = west;
        band[AcousticFrame.FACE_UP] = up;
        band[AcousticFrame.FACE_DOWN] = down;
        band[AcousticFrame.FACE_SOUTH] = south;
        band[AcousticFrame.FACE_NORTH] = north;
    }

    private static void setPortal(AcousticFrame frame, float x, float y, float z, float gain, float cutoffHz,
            float narrowness) {
        frame.portalDirX = x;
        frame.portalDirY = y;
        frame.portalDirZ = z;
        frame.portalGain = gain;
        frame.portalCutoffHz = cutoffHz;
        frame.apertureNarrowness = narrowness;
    }

    private static SignalStats render(StormSynthesizer synth, AcousticFrame frame, int warmBlocks, int blocks,
            float[] foa, float[] spot) {
        SignalStats stats = new SignalStats();
        for (int block = 0; block < warmBlocks + blocks; block++) {
            boolean spotActive = synth.renderBlock(frame, foa, spot, FRAMES);
            if (block >= warmBlocks) {
                stats.accumulate(foa, spot, spotActive);
            }
        }
        return stats;
    }

    private static final class SignalStats {
        private double energyW;
        private double energyY;
        private double energyZ;
        private double energyX;
        private double crossXY;
        private double crossYZ;
        private double crossXZ;
        private double energySpot;
        private double crossWSpot;
        private float peak;
        private float spotPeak;
        private boolean finite = true;
        private long frames;
        private int spotActiveBlocks;

        void accumulate(float[] foa, float[] spot, boolean spotActive) {
            for (int frame = 0; frame < FRAMES; frame++) {
                int base = frame * FoaEncoder.FOA_CHANNELS;
                float w = foa[base + FoaEncoder.CHANNEL_W];
                float y = foa[base + FoaEncoder.CHANNEL_Y];
                float z = foa[base + FoaEncoder.CHANNEL_Z];
                float x = foa[base + FoaEncoder.CHANNEL_X];
                float s = spotActive ? spot[frame] : 0.0F;
                if (!Float.isFinite(w) || !Float.isFinite(y) || !Float.isFinite(z) || !Float.isFinite(x)
                        || !Float.isFinite(s)) {
                    finite = false;
                    continue;
                }
                energyW += w * w;
                energyY += y * y;
                energyZ += z * z;
                energyX += x * x;
                crossXY += x * y;
                crossYZ += y * z;
                crossXZ += x * z;
                energySpot += s * s;
                crossWSpot += w * s;
                peak = Math.max(peak, Math.max(Math.max(Math.abs(w), Math.abs(y)),
                        Math.max(Math.abs(z), Math.abs(x))));
                spotPeak = Math.max(spotPeak, Math.abs(s));
            }
            frames += FRAMES;
            if (spotActive) {
                spotActiveBlocks++;
            }
        }

        double rmsW() {
            return frames > 0L ? Math.sqrt(energyW / frames) : 0.0;
        }

        double rmsSpot() {
            return frames > 0L ? Math.sqrt(energySpot / frames) : 0.0;
        }
    }

    private static double correlation(double cross, double firstEnergy, double secondEnergy) {
        double denominator = Math.sqrt(firstEnergy * secondEnergy);
        return denominator > 0.0 ? cross / denominator : 0.0;
    }

    /**
     * Returns the steady-state output amplitude of the low, normalized band and high outputs for a unit sine.
     */
    private static double[] measureSvf(double cutoff, double q, int frequency) {
        CytomicSvf filter = new CytomicSvf();
        filter.setCoefficients(cutoff, q, RATE);
        double step = 2.0 * Math.PI * frequency / RATE;
        int settle = RATE / 2;
        for (int n = 0; n < settle; n++) {
            filter.process((float) Math.sin(step * n));
        }
        double[] real = new double[3];
        double[] imaginary = new double[3];
        for (int n = settle; n < settle + RATE; n++) {
            double phase = step * n;
            double cos = Math.cos(phase);
            double sin = Math.sin(phase);
            filter.process((float) sin);
            double[] outputs = {filter.low(), filter.normalizedBand(), filter.high()};
            for (int output = 0; output < 3; output++) {
                real[output] += outputs[output] * cos;
                imaginary[output] += outputs[output] * sin;
            }
        }
        double[] amplitude = new double[3];
        for (int output = 0; output < 3; output++) {
            amplitude[output] = 2.0 * Math.hypot(real[output], imaginary[output]) / RATE;
        }
        return amplitude;
    }

    /**
     * Returns the steady-state amplitudes of the low, mid and high crossover bands and their sum for a unit sine,
     * using the same topology as the synthesizer's bed voices.
     */
    private static double[] measureCrossover(int frequency) {
        CytomicSvf lowSplit = new CytomicSvf();
        CytomicSvf highSplit = new CytomicSvf();
        lowSplit.setCoefficients(StormSynthesizer.CROSSOVER_LOW_HZ, StormSynthesizer.CROSSOVER_Q, RATE);
        highSplit.setCoefficients(StormSynthesizer.CROSSOVER_HIGH_HZ, StormSynthesizer.CROSSOVER_Q, RATE);
        double step = 2.0 * Math.PI * frequency / RATE;
        int settle = RATE / 2;
        double[] real = new double[4];
        double[] imaginary = new double[4];
        for (int n = 0; n < settle + RATE; n++) {
            double phase = step * n;
            double sin = Math.sin(phase);
            lowSplit.process((float) sin);
            float low = lowSplit.low();
            highSplit.process(-lowSplit.high());
            float mid = highSplit.low();
            float high = -highSplit.high();
            if (n < settle) {
                continue;
            }
            double cos = Math.cos(phase);
            double[] outputs = {low, mid, high, low + mid + high};
            for (int output = 0; output < 4; output++) {
                real[output] += outputs[output] * cos;
                imaginary[output] += outputs[output] * sin;
            }
        }
        double[] amplitude = new double[4];
        for (int output = 0; output < 4; output++) {
            amplitude[output] = 2.0 * Math.hypot(real[output], imaginary[output]) / RATE;
        }
        return amplitude;
    }

    /**
     * Steady-state tail energy over input energy in dB for unit noise sent into the given room.
     */
    private static double reverbGainDb(float meanFreePath, float meanAbsorption) {
        HadamardFdnReverb reverb = new HadamardFdnReverb(RATE);
        reverb.setRoom(meanFreePath, meanAbsorption);
        float[] foa = new float[CONTROL * FoaEncoder.FOA_CHANNELS];
        float[] mono = new float[CONTROL];
        FastNoiseRng noise = new FastNoiseRng(21L);
        double inputEnergy = 0.0;
        double tailEnergy = 0.0;
        int blocks = 3 * RATE / CONTROL;
        for (int block = 0; block < blocks; block++) {
            Arrays.fill(foa, 0.0F);
            float[] dry = new float[CONTROL];
            for (int i = 0; i < CONTROL; i++) {
                dry[i] = noise.nextBipolar();
                foa[i * FoaEncoder.FOA_CHANNELS] = dry[i];
            }
            reverb.processFoa(foa, mono, 0, CONTROL, 1.0F, 1.0F);
            if (block < blocks / 3) {
                continue;
            }
            for (int i = 0; i < CONTROL; i++) {
                int base = i * FoaEncoder.FOA_CHANNELS;
                float tailW = foa[base] - dry[i];
                inputEnergy += dry[i] * dry[i];
                tailEnergy += tailW * tailW;
            }
        }
        return 10.0 * Math.log10(tailEnergy / inputEnergy);
    }

    private static void fillNoise(float[] foa, float[] mono, FastNoiseRng noise, float amplitude,
            boolean silentMono) {
        Arrays.fill(foa, 0.0F);
        for (int i = 0; i < CONTROL; i++) {
            foa[i * FoaEncoder.FOA_CHANNELS] = amplitude * noise.nextBipolar();
            mono[i] = silentMono ? 0.0F : amplitude * noise.nextBipolar();
        }
    }

    /**
     * Second-order Butterworth filter that measures the energy of the W channel above or below a cutoff.
     */
    private static final class BandProbe {
        private final CytomicSvf filter = new CytomicSvf();
        private final boolean highPass;

        BandProbe(double hz, boolean highPass) {
            filter.setCoefficients(hz, 0.70710678, RATE);
            this.highPass = highPass;
        }

        double energyOfW(float[] foa) {
            double energy = 0.0;
            for (int frame = 0; frame < FRAMES; frame++) {
                filter.process(foa[frame * FoaEncoder.FOA_CHANNELS]);
                float value = highPass ? filter.high() : filter.low();
                energy += value * value;
            }
            return energy;
        }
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
