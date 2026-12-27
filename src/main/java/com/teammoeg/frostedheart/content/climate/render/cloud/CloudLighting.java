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

import com.teammoeg.frostedheart.content.climate.render.sky.SkyAtmosphere;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyTables;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyView;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyViewSet;

/**
 * Computes the four unscaled linear-radiance light probes that illuminate the volumetric cloud deck from the
 * calculated sky's precomputed tables and views. Because SkyViewSet and SkyTables represent the active light
 * (sun by day, moon at night) at unit top-of-atmosphere irradiance and calculated_sky.fsh multiplies by lightScale
 * afterward, one unified path handles both day and night without FP16 subnormal banding.
 * Pure Java, zero allocations per update.
 */
public final class CloudLighting {
    public static final int CHANNELS = SkyAtmosphere.CHANNEL_COUNT;
    public static final double DEFAULT_CLOUD_ALTITUDE_KM =
            (CloudGeometry.DEFAULT_BASE_ALTITUDE + 0.5 * CloudGeometry.DEFAULT_THICKNESS) * 0.001;
    /**
     * Angular width in sine space over which direct sunlight eases across the planet's geometric shadow horizon at
     * cloud altitude, avoiding a single-frame snap at sunset and sunrise.
     */
    private static final double SHADOW_PENUMBRA_SINE = 0.0045;

    private final double[] directLight = new double[CHANNELS];
    private final double[] skyTopLight = new double[CHANNELS];
    private final double[] skyHorizonLight = new double[CHANNELS];
    private final double[] groundBounceLight = new double[CHANNELS];
    private final double[] scratchLowTransmittance = new double[CHANNELS];
    private final double[] scratchHighTransmittance = new double[CHANNELS];

    /**
     * Updates all four unscaled RGB probes in place from the current sky views and depth tables without allocating.
     */
    public void update(SkyViewSet views, SkyTables lowDepthTables, SkyTables highDepthTables, double viewBlend,
            double depthBlend, double lightElevationRadians, double cloudAltitudeKm, double groundBounceAttenuation) {
        double sunWeight = clampUnit(viewBlend);
        double depthWeight = clampUnit(depthBlend);
        double bounceScale = clampUnit(groundBounceAttenuation);
        double altitudeKm = Math.max(0.0, Math.min(SkyAtmosphere.ATMOSPHERE_HEIGHT * 0.001, cloudAltitudeKm));

        double sunSine = Math.sin(lightElevationRadians);
        lowDepthTables.sampleTransmittance(altitudeKm, sunSine, scratchLowTransmittance);
        highDepthTables.sampleTransmittance(altitudeKm, sunSine, scratchHighTransmittance);

        double shadowSine = earthShadowSine(altitudeKm);
        double penumbra = smoothStep(shadowSine, shadowSine + SHADOW_PENUMBRA_SINE, sunSine);

        SkyView lowDepthLowSun = views.view(SkyViewSet.slot(0, 0));
        SkyView lowDepthHighSun = views.view(SkyViewSet.slot(0, 1));
        SkyView highDepthLowSun = views.view(SkyViewSet.slot(1, 0));
        SkyView highDepthHighSun = views.view(SkyViewSet.slot(1, 1));

        for (int channel = 0; channel < CHANNELS; channel++) {
            double blendedTransmittance = scratchLowTransmittance[channel]
                    + (scratchHighTransmittance[channel] - scratchLowTransmittance[channel]) * depthWeight;
            directLight[channel] = clampNonNegative(blendedTransmittance * penumbra);

            double top = blendFour(
                    lowDepthLowSun.adaptationRadiance()[channel],
                    lowDepthHighSun.adaptationRadiance()[channel],
                    highDepthLowSun.adaptationRadiance()[channel],
                    highDepthHighSun.adaptationRadiance()[channel],
                    sunWeight, depthWeight);
            skyTopLight[channel] = clampNonNegative(top);

            double horizon = blendFour(
                    lowDepthLowSun.meanHorizonRadiance()[channel],
                    lowDepthHighSun.meanHorizonRadiance()[channel],
                    highDepthLowSun.meanHorizonRadiance()[channel],
                    highDepthHighSun.meanHorizonRadiance()[channel],
                    sunWeight, depthWeight);
            skyHorizonLight[channel] = clampNonNegative(horizon);

            double ground = blendFour(
                    lowDepthLowSun.groundRadiance()[channel],
                    lowDepthHighSun.groundRadiance()[channel],
                    highDepthLowSun.groundRadiance()[channel],
                    highDepthHighSun.groundRadiance()[channel],
                    sunWeight, depthWeight);
            groundBounceLight[channel] = clampNonNegative(ground * bounceScale);
        }
    }

    /**
     * Unscaled direct beam transmittance at cloud mid-altitude, catching post-sunset alpenglow after ground shadow.
     */
    public double[] directLight() {
        return directLight;
    }

    /**
     * Unscaled overhead sky radiance blended from SkyView.adaptationRadiance.
     */
    public double[] skyTopLight() {
        return skyTopLight;
    }

    /**
     * Unscaled azimuth-averaged horizon sky radiance blended from SkyView.meanHorizonRadiance.
     */
    public double[] skyHorizonLight() {
        return skyHorizonLight;
    }

    /**
     * Unscaled upward snow-pack bounce radiance blended from SkyView.groundRadiance and scaled by attenuation.
     */
    public double[] groundBounceLight() {
        return groundBounceLight;
    }

    /**
     * Sine of the light elevation at which the planet geometrically shadows the given altitude in kilometers.
     */
    public static double earthShadowSine(double cloudAltitudeKm) {
        double altitudeMeters = Math.max(0.0, Math.min(SkyAtmosphere.ATMOSPHERE_HEIGHT, cloudAltitudeKm * 1000.0));
        double radius = SkyAtmosphere.GROUND_RADIUS + altitudeMeters;
        double ratio = SkyAtmosphere.GROUND_RADIUS / radius;
        return -Math.sqrt(Math.max(0.0, 1.0 - ratio * ratio));
    }

    /**
     * Light elevation in radians at which the planet geometrically shadows the given altitude in kilometers.
     */
    public static double earthShadowElevationRadians(double cloudAltitudeKm) {
        return Math.asin(Math.max(-1.0, Math.min(1.0, earthShadowSine(cloudAltitudeKm))));
    }

    private static double blendFour(double lowDepthLowSun, double lowDepthHighSun, double highDepthLowSun,
            double highDepthHighSun, double sunWeight, double depthWeight) {
        double lowDepth = lowDepthLowSun + (lowDepthHighSun - lowDepthLowSun) * sunWeight;
        double highDepth = highDepthLowSun + (highDepthHighSun - highDepthLowSun) * sunWeight;
        return lowDepth + (highDepth - lowDepth) * depthWeight;
    }

    private static double smoothStep(double edge0, double edge1, double value) {
        if (edge1 <= edge0) {
            return value >= edge1 ? 1.0 : 0.0;
        }
        double fraction = clampUnit((value - edge0) / (edge1 - edge0));
        return fraction * fraction * (3.0 - 2.0 * fraction);
    }

    private static double clampUnit(double value) {
        if (!Double.isFinite(value) || value <= 0.0) {
            return 0.0;
        }
        if (value >= 1.0) {
            return 1.0;
        }
        return value;
    }

    private static double clampNonNegative(double value) {
        if (!Double.isFinite(value) || value <= 0.0) {
            return 0.0;
        }
        return value;
    }
}
