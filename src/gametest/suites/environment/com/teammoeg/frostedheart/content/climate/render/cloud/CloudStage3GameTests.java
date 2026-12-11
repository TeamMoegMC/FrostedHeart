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
 * Pure-Java GameTests verifying SkyTables.sampleTransmittance and CloudLighting (physical energy bounds, post-sunset
 * alpenglow at -0.5 degrees, unscaled FP16 subnormal safety, ground-bounce attenuation, and zero allocations).
 */
@GameTestHolder("frostedheart_calculated_sky")
@PrefixGameTestTemplate(false)
public final class CloudStage3GameTests {
    private static final double FP16_SUBNORMAL_FLOOR = 6.1e-5;
    private static final double EPSILON = 1.0e-9;
    private static final ThreadMXBean ALLOCATION_COUNTER = findAllocationCounter();

    private static final class SharedFixture {
        private static final SkySettings SETTINGS = SkySettings.DEFAULT;
        private static final SkyTables TABLES = new SkyTables(SETTINGS);
        private static final IceCrystalData CRYSTALS = IceCrystalData.get();
        private static final double BLUR_SIGMA = IceHaloMap.blurSigma(SETTINGS.actualTexelDegrees());
        private static final IceHaloProfile PROFILE = new IceHaloProfile(CRYSTALS, BLUR_SIGMA);
        private static final SkyViewSet DAY_VIEWS = buildSingleElevationSet(Math.toRadians(30.0));
        private static final SkyViewSet TWILIGHT_VIEWS = buildSingleElevationSet(Math.toRadians(-0.5));

        private static SkyViewSet buildSingleElevationSet(double elevationRadians) {
            IceHaloMap map = new IceHaloMap(CRYSTALS, elevationRadians, BLUR_SIGMA);
            SkyView view = TABLES.computeView(elevationRadians, PROFILE, map);
            return SkyViewSet.of(view);
        }
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudLightingEnergyBoundsAndFp16Safety(GameTestHelper helper) {
        CloudLighting lighting = new CloudLighting();
        double elevation = Math.toRadians(30.0);
        lighting.update(SharedFixture.DAY_VIEWS, SharedFixture.TABLES, SharedFixture.TABLES, 0.5, 0.5, elevation,
                CloudLighting.DEFAULT_CLOUD_ALTITUDE_KM, 1.0);

        for (int channel = 0; channel < SkyAtmosphere.CHANNEL_COUNT; channel++) {
            double direct = lighting.directLight()[channel];
            double skyTop = lighting.skyTopLight()[channel];
            double skyHorizon = lighting.skyHorizonLight()[channel];
            double ground = lighting.groundBounceLight()[channel];

            helper.assertTrue(Double.isFinite(direct) && direct > 0.1 && direct <= 1.0,
                    "Direct transmittance at 30 deg out of bounds on channel " + channel + ": " + direct);
            helper.assertTrue(Double.isFinite(skyTop) && skyTop > FP16_SUBNORMAL_FLOOR * 100.0 && skyTop <= 1.0,
                    "Sky top unscaled radiance out of bounds on channel " + channel + ": " + skyTop);
            helper.assertTrue(Double.isFinite(skyHorizon) && skyHorizon > FP16_SUBNORMAL_FLOOR * 100.0
                            && skyHorizon <= 2.0,
                    "Sky horizon unscaled radiance out of bounds on channel " + channel + ": " + skyHorizon);
            helper.assertTrue(Double.isFinite(ground) && ground > FP16_SUBNORMAL_FLOOR * 100.0 && ground <= 1.0,
                    "Ground bounce unscaled radiance out of bounds on channel " + channel + ": " + ground);
        }

        double[] fullGround = lighting.groundBounceLight().clone();
        double[] fullDirect = lighting.directLight().clone();
        lighting.update(SharedFixture.DAY_VIEWS, SharedFixture.TABLES, SharedFixture.TABLES, 0.5, 0.5, elevation,
                CloudLighting.DEFAULT_CLOUD_ALTITUDE_KM, 0.5);
        for (int channel = 0; channel < SkyAtmosphere.CHANNEL_COUNT; channel++) {
            helper.assertTrue(Math.abs(lighting.groundBounceLight()[channel] - fullGround[channel] * 0.5) < EPSILON,
                    "Ground bounce must scale linearly with groundBounceAttenuation");
            helper.assertTrue(Math.abs(lighting.directLight()[channel] - fullDirect[channel]) < EPSILON,
                    "Direct light must not depend on groundBounceAttenuation");
        }

        lighting.update(SharedFixture.DAY_VIEWS, SharedFixture.TABLES, SharedFixture.TABLES, 0.5, 0.5, elevation,
                CloudLighting.DEFAULT_CLOUD_ALTITUDE_KM, 0.0);
        for (int channel = 0; channel < SkyAtmosphere.CHANNEL_COUNT; channel++) {
            helper.assertTrue(lighting.groundBounceLight()[channel] == 0.0,
                    "Ground bounce must be zero when attenuation is 0");
        }

        double[] groundTransmittance = new double[SkyAtmosphere.CHANNEL_COUNT];
        double[] cloudTransmittance = new double[SkyAtmosphere.CHANNEL_COUNT];
        double lowSunSine = Math.sin(Math.toRadians(5.0));
        SharedFixture.TABLES.sampleTransmittance(0.0, lowSunSine, groundTransmittance);
        SharedFixture.TABLES.sampleTransmittance(CloudLighting.DEFAULT_CLOUD_ALTITUDE_KM, lowSunSine,
                cloudTransmittance);
        for (int channel = 0; channel < SkyAtmosphere.CHANNEL_COUNT; channel++) {
            helper.assertTrue(cloudTransmittance[channel] > groundTransmittance[channel],
                    "Transmittance at cloud altitude must exceed ground transmittance at 5 deg on channel " + channel);
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudLightingProducesWarmAlpenglowAfterGroundShadow(GameTestHelper helper) {
        double alpenglowElevation = Math.toRadians(-0.5);
        double alpenglowSine = Math.sin(alpenglowElevation);

        double[] groundTransmittance = new double[SkyAtmosphere.CHANNEL_COUNT];
        SharedFixture.TABLES.sampleTransmittance(0.0, alpenglowSine, groundTransmittance);
        for (int channel = 0; channel < SkyAtmosphere.CHANNEL_COUNT; channel++) {
            helper.assertTrue(groundTransmittance[channel] == 0.0,
                    "Ground must be shadowed at -0.5 deg, got " + groundTransmittance[channel]);
        }

        CloudLighting lighting = new CloudLighting();
        lighting.update(SharedFixture.TWILIGHT_VIEWS, SharedFixture.TABLES, SharedFixture.TABLES, 0.0, 0.0,
                alpenglowElevation, CloudLighting.DEFAULT_CLOUD_ALTITUDE_KM, 1.0);
        double red = lighting.directLight()[0];
        double green = lighting.directLight()[1];
        double blue = lighting.directLight()[2];
        helper.assertTrue(red > 0.001,
                "Clouds at mid-altitude must still receive positive direct alpenglow at -0.5 deg, got red=" + red);
        helper.assertTrue(red > green && green > blue,
                "Alpenglow must be strongly warm-reddened (R > G > B), got (" + red + ", " + green + ", " + blue + ")");

        // Below Earth's geometric shadow at cloud altitude, direct light must drop cleanly to zero while sky glows.
        double shadowElevation = CloudLighting.earthShadowElevationRadians(CloudLighting.DEFAULT_CLOUD_ALTITUDE_KM);
        helper.assertTrue(shadowElevation < alpenglowElevation,
                "Geometric shadow elevation must lie below -0.5 deg at default cloud altitude");

        lighting.update(SharedFixture.TWILIGHT_VIEWS, SharedFixture.TABLES, SharedFixture.TABLES, 0.0, 0.0,
                Math.toRadians(-3.0), CloudLighting.DEFAULT_CLOUD_ALTITUDE_KM, 1.0);
        for (int channel = 0; channel < SkyAtmosphere.CHANNEL_COUNT; channel++) {
            helper.assertTrue(lighting.directLight()[channel] == 0.0,
                    "Direct light must be zero deep inside Earth shadow at -3 deg");
            helper.assertTrue(lighting.skyHorizonLight()[channel] > 0.0,
                    "Twilight horizon ambient must remain positive");
        }

        // Verify smooth penumbra attenuation right above geometric shadow (no hard jump).
        lighting.update(SharedFixture.TWILIGHT_VIEWS, SharedFixture.TABLES, SharedFixture.TABLES, 0.0, 0.0,
                shadowElevation + Math.toRadians(0.01), CloudLighting.DEFAULT_CLOUD_ALTITUDE_KM, 1.0);
        double nearCutoffRed = lighting.directLight()[0];
        helper.assertTrue(nearCutoffRed >= 0.0 && nearCutoffRed < red * 0.1,
                "Direct light must ease smoothly toward zero at geometric shadow boundary, got " + nearCutoffRed);

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void cloudLightingUpdatesWithoutAllocating(GameTestHelper helper) {
        CloudLighting lighting = new CloudLighting();
        double elevation = Math.toRadians(20.0);
        for (int warmup = 0; warmup < 16; warmup++) {
            lighting.update(SharedFixture.DAY_VIEWS, SharedFixture.TABLES, SharedFixture.TABLES, 0.25, 0.75, elevation,
                    CloudLighting.DEFAULT_CLOUD_ALTITUDE_KM, 0.85);
        }

        long before = currentThreadAllocatedBytes();
        if (before >= 0L) {
            for (int iteration = 0; iteration < 256; iteration++) {
                lighting.update(SharedFixture.DAY_VIEWS, SharedFixture.TABLES, SharedFixture.TABLES, 0.25, 0.75,
                        elevation, CloudLighting.DEFAULT_CLOUD_ALTITUDE_KM, 0.85);
            }
            long allocated = currentThreadAllocatedBytes() - before;
            helper.assertTrue(allocated == 0L,
                    "CloudLighting.update must not allocate, allocated " + allocated + " bytes across 256 calls");
        }
        helper.succeed();
    }

    private static ThreadMXBean findAllocationCounter() {
        java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        if (bean instanceof ThreadMXBean sunBean && sunBean.isThreadAllocatedMemorySupported()) {
            return sunBean;
        }
        return null;
    }

    private static long currentThreadAllocatedBytes() {
        if (ALLOCATION_COUNTER == null) {
            return -1L;
        }
        return ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes();
    }
}
