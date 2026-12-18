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

package com.teammoeg.frostedheart.content.climate.render.cloud;

import com.sun.management.ThreadMXBean;
import com.teammoeg.frostedheart.content.climate.render.sky.IceCrystalData;
import com.teammoeg.frostedheart.content.climate.render.sky.IceHaloMap;
import com.teammoeg.frostedheart.content.climate.render.sky.IceHaloProfile;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyAtmosphere;
import com.teammoeg.frostedheart.content.climate.render.sky.SkySetting;
import com.teammoeg.frostedheart.content.climate.render.sky.SkySettings;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyTables;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyView;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyViewSet;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.management.ManagementFactory;

/**
 * Pure-Java GameTests verifying CloudWeatherLaw (humidity-driven non-snow overcast, extreme-cold polar stratus shift,
 * 24h..8h halo forecast window preservation, 8h..0h monotonic storm close, CLOUDY, snow/blizzard, post-snow breakup,
 * PinnedWeather.CLEAR override, smoothing/snap/pins, zero allocations) and SkyViewSet continuous daylight/horizon
 * modulation without 1-tick snowfall onset pops.
 */
@GameTestHolder("frostedheart_calculated_sky")
@PrefixGameTestTemplate(false)
public final class CloudStage4GameTests {
    private static final double EPSILON = 1.0e-6;
    private static final double[] FULL_LIGHT = {1.0, 1.0, 1.0};
    private static final double[] NO_FLOOR = {0.0, 0.0, 0.0};
    private static final ThreadMXBean ALLOCATION_COUNTER = findAllocationCounter();

    private static final class SharedFixture {
        private static final SkySettings SETTINGS = SkySettings.DEFAULT;
        private static final SkyTables TABLES = new SkyTables(SETTINGS);
        private static final IceCrystalData CRYSTALS = IceCrystalData.get();
        private static final double BLUR_SIGMA = IceHaloMap.blurSigma(SETTINGS.actualTexelDegrees());
        private static final IceHaloProfile PROFILE = new IceHaloProfile(CRYSTALS, BLUR_SIGMA);
        private static final SkyViewSet DAY_VIEWS = buildSingleElevationSet(Math.toRadians(28.0));

        private static SkyViewSet buildSingleElevationSet(double elevationRadians) {
            IceHaloMap map = new IceHaloMap(CRYSTALS, elevationRadians, BLUR_SIGMA);
            SkyView view = TABLES.computeView(elevationRadians, PROFILE, map);
            return SkyViewSet.of(view);
        }
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudWeatherHumidityOvercastAndColdStratus(GameTestHelper helper) {
        CloudWeatherLaw law = new CloudWeatherLaw();
        double dimming = SkySetting.CLOUD_DAYLIGHT_DIMMING.defaultValue();
        double horizon = SkySetting.CLOUD_HORIZON_OVERCAST.defaultValue();

        law.update(0.0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0, 0.0, false, 5.0, -20.0, 15.0, 6000.0,
                false, dimming, horizon, true);
        double dryCoverage = law.coverage();
        double moderateType = law.cloudType();
        double moderateDensity = law.densityScale();
        helper.assertTrue(dryCoverage >= 0.08 && dryCoverage <= 0.30,
                "Dry clear spell coverage should stay light/broken (0.08..0.30), got " + dryCoverage);

        law.update(0.0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0, 0.0, false, 50.0, -20.0, 15.0,
                6000.0, false, dimming, horizon, true);
        double humidCoverage = law.coverage();
        helper.assertTrue(humidCoverage >= 0.60 && humidCoverage <= 0.88,
                "High humidity clear spell should produce natural overcast (0.60..0.88), got " + humidCoverage);
        helper.assertTrue(law.overcastFactor() > 0.45 && law.daylightAttenuation() < 0.85,
                "High humidity overcast should noticeably dim daylight, overcast=" + law.overcastFactor()
                        + " attenuation=" + law.daylightAttenuation());

        law.update(0.0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0, 0.0, false, 5.0, -60.0, 15.0, 6000.0,
                false, dimming, horizon, true);
        helper.assertTrue(law.cloudType() < 0.25 && law.cloudType() < moderateType - 0.20,
                "Extreme cold (-60 C) should shift clouds to thin polar stratus, got type=" + law.cloudType());
        helper.assertTrue(law.densityScale() < 0.80 && law.densityScale() < moderateDensity,
                "Extreme cold polar stratus should have lower density scale, got " + law.densityScale());

        law.update(0.0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0, 0.0, true, 5.0, -20.0, 15.0, 6000.0,
                false, dimming, horizon, true);
        helper.assertTrue(law.coverage() >= 0.78,
                "ClimateType.CLOUDY should produce overcast coverage >= 0.78, got " + law.coverage());

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudWeatherHaloWindowStormApproachAndPostSnow(GameTestHelper helper) {
        CloudWeatherLaw law = new CloudWeatherLaw();
        double dimming = SkySetting.CLOUD_DAYLIGHT_DIMMING.defaultValue();
        double horizon = SkySetting.CLOUD_HORIZON_OVERCAST.defaultValue();

        // Even with high humidity, the 20h..8h halo forecast window keeps low clouds <= 0.40 so halos remain visible:
        double[] haloHours = {20.0, 16.0, 12.0, 8.0};
        for (double hours : haloHours) {
            law.update(0.0, hours, Double.POSITIVE_INFINITY, 0.0, 0.0, false, 50.0, -25.0, 20.0, 6000.0, false,
                    dimming, horizon, true);
            helper.assertTrue(law.coverage() <= 0.40 + EPSILON,
                    "Halo window at " + hours + "h before snow must stay <= 0.40, got " + law.coverage());
        }

        // Storm approach (8h -> 0h): strictly monotonic close from <= 0.40 through ~0.72 at 4h to >= 0.96 at 0h:
        double previousCoverage = -1.0;
        double coverageAt4h = 0.0;
        for (int step = 8; step >= 0; step--) {
            double hours = step;
            law.update(0.0, hours, Double.POSITIVE_INFINITY, 0.0, 0.0, false, 15.0, -25.0, 35.0, 6000.0, false,
                    dimming, horizon, true);
            double cov = law.coverage();
            helper.assertTrue(cov > previousCoverage,
                    "Storm approach coverage must rise monotonically at " + hours + "h: prev=" + previousCoverage
                            + " cur=" + cov);
            if (step == 4) {
                coverageAt4h = cov;
            }
            previousCoverage = cov;
        }
        helper.assertTrue(coverageAt4h >= 0.65 && coverageAt4h <= 0.80,
                "Coverage at 4h before snow should be around 0.72, got " + coverageAt4h);
        helper.assertTrue(previousCoverage >= 0.96 && law.cloudType() >= 0.90 && law.densityScale() >= 1.30,
                "Storm onset (0h) should reach dense nimbostratus: cov=" + previousCoverage + " type="
                        + law.cloudType() + " density=" + law.densityScale());

        // Snow and blizzard ceilings:
        law.update(0.0, 0.0, Double.POSITIVE_INFINITY, 1.0, 0.0, false, 15.0, -30.0, 40.0, 6000.0, false, dimming,
                horizon, true);
        double snowDensity = law.densityScale();
        helper.assertTrue(law.coverage() >= 0.96, "Snowfall coverage must be >= 0.96, got " + law.coverage());

        law.update(0.0, 0.0, Double.POSITIVE_INFINITY, 1.0, 1.0, false, 15.0, -35.0, 90.0, 6000.0, false, dimming,
                horizon, true);
        helper.assertTrue(law.coverage() >= 0.99 && law.densityScale() > snowDensity,
                "Blizzard should reach full coverage and higher density than plain snow: cov=" + law.coverage()
                        + " density=" + law.densityScale());

        // Post-snow breakup (0h -> 6h): monotonic decrease back to clear-day target:
        double prevPost = 2.0;
        for (int hour = 0; hour <= 6; hour++) {
            law.update(0.0, Double.POSITIVE_INFINITY, hour, 0.0, 0.0, false, 5.0, -20.0, 15.0, 6000.0, false, dimming,
                    horizon, true);
            helper.assertTrue(law.coverage() < prevPost + EPSILON,
                    "Post-snow coverage should break up monotonically at " + hour + "h: prev=" + prevPost + " cur="
                            + law.coverage());
            prevPost = law.coverage();
        }
        helper.assertTrue(prevPost <= 0.30, "After 6h post-snow recovery, dry coverage should return <= 0.30, got "
                + prevPost);

        // PinnedWeather.CLEAR suppresses imminent snow, post-snow, CLOUDY, and snowfall:
        law.update(0.0, 1.0, 0.5, 1.0, 1.0, true, 5.0, -20.0, 50.0, 6000.0, true, dimming, horizon, true);
        helper.assertTrue(law.coverage() <= 0.30,
                "clearWeatherPinned must suppress storm/snow/CLOUDY ramps, got coverage=" + law.coverage());

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudWeatherSmoothingSnapPinsAndZeroAllocations(GameTestHelper helper) {
        CloudWeatherLaw law = new CloudWeatherLaw();
        double dimming = SkySetting.CLOUD_DAYLIGHT_DIMMING.defaultValue();
        double horizon = SkySetting.CLOUD_HORIZON_OVERCAST.defaultValue();

        // Initialize at dry clear day:
        law.update(0.0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0, 0.0, false, 5.0, -20.0, 15.0, 6000.0,
                false, dimming, horizon, false);
        double startCov = law.coverage();

        // Switch target to full snow with 1 second step (no snap): should glide partway, not jump immediately:
        law.update(1.0, 0.0, Double.POSITIVE_INFINITY, 1.0, 0.0, false, 5.0, -20.0, 15.0, 6020.0, false, dimming,
                horizon, false);
        double midCov = law.coverage();
        helper.assertTrue(midCov > startCov + 0.05 && midCov < 0.80,
                "1s smoothing step should glide partway toward snow target: start=" + startCov + " mid=" + midCov);

        // Jumping dayTicks > DAY_TIME_SNAP_TICKS snaps immediately:
        law.update(0.05, 0.0, Double.POSITIVE_INFINITY, 1.0, 0.0, false, 5.0, -20.0, 15.0, 7000.0, false, dimming,
                horizon, false);
        helper.assertTrue(Math.abs(law.coverage() - law.targetCoverage()) < EPSILON,
                "dayTicks jump should snap coverage immediately, got " + law.coverage() + " vs "
                        + law.targetCoverage());

        // Pins override targets immediately and clearPins restores weather-driven values:
        law.pinCoverage(0.42);
        law.pinCloudType(0.22);
        law.pinDensityScale(1.85);
        law.pinOvercast(0.70);
        law.update(0.016, 0.0, Double.POSITIVE_INFINITY, 1.0, 0.0, false, 5.0, -20.0, 15.0, 7001.0, false, dimming,
                horizon, false);
        helper.assertTrue(Math.abs(law.coverage() - 0.42) < EPSILON
                        && Math.abs(law.cloudType() - 0.22) < EPSILON
                        && Math.abs(law.densityScale() - 1.85) < EPSILON
                        && Math.abs(law.overcastFactor() - 0.70) < EPSILON,
                "Cloud pins must override outputs immediately");

        law.clearPins();
        law.update(0.016, 0.0, Double.POSITIVE_INFINITY, 1.0, 0.0, false, 5.0, -20.0, 15.0, 7002.0, false, dimming,
                horizon, false);
        helper.assertTrue(law.coverage() >= 0.96, "clearPins should restore weather-driven snow coverage");

        // Allocation check:
        if (ALLOCATION_COUNTER != null) {
            for (int warmup = 0; warmup < 32; warmup++) {
                law.update(0.016, 4.0, Double.POSITIVE_INFINITY, 0.0, 0.0, false, 20.0, -25.0, 30.0, 7003.0 + warmup,
                        false, dimming, horizon, false);
            }
            long before = currentThreadAllocatedBytes();
            for (int iteration = 0; iteration < 256; iteration++) {
                law.update(0.016, 4.0, Double.POSITIVE_INFINITY, 0.0, 0.0, false, 20.0, -25.0, 30.0,
                        7100.0 + iteration, false, dimming, horizon, false);
            }
            long allocated = currentThreadAllocatedBytes() - before;
            helper.assertTrue(allocated == 0L,
                    "CloudWeatherLaw.update must not allocate, allocated " + allocated + " bytes across 256 calls");
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void skyViewSetContinuousDaylightAndHorizonModulation(GameTestHelper helper) {
        SkyViewSet views = SharedFixture.DAY_VIEWS;
        double exposure = SkySetting.EXPOSURE.defaultValue();

        // 1. Legacy parity when cloudsActive == false:
        float[] legacyDay = new float[SkyAtmosphere.CHANNEL_COUNT];
        float[] compatDay = new float[SkyAtmosphere.CHANNEL_COUNT];
        views.daylightColor(0.0, 0.0, exposure, FULL_LIGHT, 0.8F, 0.65F, legacyDay);
        views.daylightColor(0.0, 0.0, exposure, FULL_LIGHT, 0.8F, 0.65F, 0.6, 1.0, false, compatDay);
        for (int c = 0; c < SkyAtmosphere.CHANNEL_COUNT; c++) {
            helper.assertTrue(Math.abs(legacyDay[c] - compatDay[c]) < EPSILON,
                    "daylightColor must match legacy when cloudsActive is false on channel " + c);
        }

        float[] legacyHorizon = new float[SkyAtmosphere.CHANNEL_COUNT];
        float[] compatHorizon = new float[SkyAtmosphere.CHANNEL_COUNT];
        views.horizonDisplayColor(0.0, 0.0, 0.0, 1.0, exposure, FULL_LIGHT, NO_FLOOR, 0.8F, 0.5F, legacyHorizon);
        views.horizonDisplayColor(0.0, 0.0, 0.0, 1.0, exposure, FULL_LIGHT, NO_FLOOR, 0.8F, 0.5F, 0.75, false,
                compatHorizon);
        for (int c = 0; c < SkyAtmosphere.CHANNEL_COUNT; c++) {
            helper.assertTrue(Math.abs(legacyHorizon[c] - compatHorizon[c]) < EPSILON,
                    "horizonDisplayColor must match legacy when cloudsActive is false on channel " + c);
        }

        // 2. Continuous dimming with cloudsActive == true and zero 1-tick jump on rainLevel 0 -> 0.8:
        float[] clearDay = new float[SkyAtmosphere.CHANNEL_COUNT];
        float[] midDay = new float[SkyAtmosphere.CHANNEL_COUNT];
        float[] preSnowDay = new float[SkyAtmosphere.CHANNEL_COUNT];
        float[] onsetSnowDay = new float[SkyAtmosphere.CHANNEL_COUNT];
        views.daylightColor(0.0, 0.0, exposure, FULL_LIGHT, 0.0F, 1.0F, 1.0, 0.0, true, clearDay);
        views.daylightColor(0.0, 0.0, exposure, FULL_LIGHT, 0.0F, 1.0F, 0.80, 0.5, true, midDay);
        views.daylightColor(0.0, 0.0, exposure, FULL_LIGHT, 0.0F, 1.0F, 0.60, 1.0, true, preSnowDay);
        views.daylightColor(0.0, 0.0, exposure, FULL_LIGHT, 0.8F, 0.65F, 0.60, 1.0, true, onsetSnowDay);

        for (int c = 0; c < SkyAtmosphere.CHANNEL_COUNT; c++) {
            helper.assertTrue(clearDay[c] > midDay[c] && midDay[c] > preSnowDay[c],
                    "Cloud overcast must dim daylight monotonically on channel " + c + ": " + clearDay[c] + " -> "
                            + midDay[c] + " -> " + preSnowDay[c]);
            helper.assertTrue(Math.abs(preSnowDay[c] - onsetSnowDay[c]) < EPSILON,
                    "daylightColor must have zero 1-tick jump when rainLevel jumps 0 -> 0.8 on channel " + c);
        }

        // 3. Horizon fog has zero 1-tick jump on rainLevel 0 -> 0.8 and flattens azimuth contrast under overcast:
        float[] clearSunward = new float[SkyAtmosphere.CHANNEL_COUNT];
        float[] clearOpposite = new float[SkyAtmosphere.CHANNEL_COUNT];
        float[] overcastSunward = new float[SkyAtmosphere.CHANNEL_COUNT];
        float[] overcastOpposite = new float[SkyAtmosphere.CHANNEL_COUNT];
        float[] onsetHorizon = new float[SkyAtmosphere.CHANNEL_COUNT];
        views.horizonDisplayColor(0.0, 0.0, 0.0, 1.0, exposure, FULL_LIGHT, NO_FLOOR, 0.0F, 0.0F, 0.0, true,
                clearSunward);
        views.horizonDisplayColor(0.0, 0.0, Math.PI, 1.0, exposure, FULL_LIGHT, NO_FLOOR, 0.0F, 0.0F, 0.0, true,
                clearOpposite);
        views.horizonDisplayColor(0.0, 0.0, 0.0, 1.0, exposure, FULL_LIGHT, NO_FLOOR, 0.0F, 0.0F, 0.75, true,
                overcastSunward);
        views.horizonDisplayColor(0.0, 0.0, Math.PI, 1.0, exposure, FULL_LIGHT, NO_FLOOR, 0.0F, 0.0F, 0.75, true,
                overcastOpposite);
        views.horizonDisplayColor(0.0, 0.0, 0.0, 1.0, exposure, FULL_LIGHT, NO_FLOOR, 0.8F, 0.8F, 0.75, true,
                onsetHorizon);

        double clearContrast = colorDistance(clearSunward, clearOpposite);
        double overcastContrast = colorDistance(overcastSunward, overcastOpposite);
        helper.assertTrue(overcastContrast < clearContrast * 0.5,
                "Overcast horizon should flatten azimuth contrast: clear=" + clearContrast + " overcast="
                        + overcastContrast);
        for (int c = 0; c < SkyAtmosphere.CHANNEL_COUNT; c++) {
            helper.assertTrue(Math.abs(overcastSunward[c] - onsetHorizon[c]) < EPSILON,
                    "horizonDisplayColor must have zero 1-tick jump when rain/thunder jumps on channel " + c);
        }

        helper.succeed();
    }

    private static double colorDistance(float[] a, float[] b) {
        double sum = 0.0;
        for (int c = 0; c < SkyAtmosphere.CHANNEL_COUNT; c++) {
            double diff = a[c] - b[c];
            sum += diff * diff;
        }
        return Math.sqrt(sum);
    }

    private static ThreadMXBean findAllocationCounter() {
        if (ManagementFactory.getThreadMXBean() instanceof ThreadMXBean bean
                && bean.isThreadAllocatedMemorySupported()) {
            if (!bean.isThreadAllocatedMemoryEnabled()) {
                bean.setThreadAllocatedMemoryEnabled(true);
            }
            return bean;
        }
        return null;
    }

    private static long currentThreadAllocatedBytes() {
        return ALLOCATION_COUNTER.getThreadAllocatedBytes(Thread.currentThread().getId());
    }
}
