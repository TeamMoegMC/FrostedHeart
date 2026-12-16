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

package com.teammoeg.frostedheart.content.climate.render.fog;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * Pure-Java formatter for the compact 2-line /calculatedSky timings readout, combining active weather systems (fog,
 * snowfall, clouds) into the headline weather total while listing sky draw time separately for context.
 */
public final class WeatherTimingSummary {
    private WeatherTimingSummary() {
    }

    /**
     * Formats the two compact chat lines for /calculatedSky timings. Any system with a non-empty state tag (such as
     * "skipped", "paused", "settled", "idle", or "off") contributes 0.000 ms to the combined Weather total and prints
     * its tag in parentheses.
     */
    public static String[] format(
            String fogPreset, String snowPreset, String cloudPreset,
            @Nullable String fogStateTag, double fogTotalGpuMs, double fogTotalCpuMs,
            double fogInjectGpuMs, double fogIntegrateGpuMs, double fogLampGpuMs,
            @Nullable String snowStateTag, double snowUpdateGpuMs, double snowBehindGpuMs, double snowDrawGpuMs,
            double snowTotalCpuMs,
            @Nullable String cloudStateTag, double cloudGpuMs, double cloudCpuMs,
            @Nullable String skyStateTag, double skyGpuMs) {
        boolean fogActive = isActive(fogStateTag);
        boolean snowActive = isActive(snowStateTag);
        boolean cloudActive = isActive(cloudStateTag);
        boolean skyActive = isActive(skyStateTag);

        double fogGpu = fogActive ? safeMillis(fogTotalGpuMs) : 0.0;
        double fogCpu = fogActive ? safeMillis(fogTotalCpuMs) : 0.0;
        double snowUpd = snowActive ? safeMillis(snowUpdateGpuMs) : 0.0;
        double snowBeh = snowActive ? safeMillis(snowBehindGpuMs) : 0.0;
        double snowDrw = snowActive ? safeMillis(snowDrawGpuMs) : 0.0;
        double snowGpu = snowUpd + snowBeh + snowDrw;
        double snowCpu = snowActive ? safeMillis(snowTotalCpuMs) : 0.0;
        double cloudGpu = cloudActive ? safeMillis(cloudGpuMs) : 0.0;
        double cloudCpu = cloudActive ? safeMillis(cloudCpuMs) : 0.0;
        double skyGpu = skyActive ? safeMillis(skyGpuMs) : 0.0;

        double weatherGpu = fogGpu + snowGpu + cloudGpu;
        double weatherCpu = fogCpu + snowCpu + cloudCpu;

        String line1 = String.format(Locale.ROOT,
                "Weather: GPU %.3f ms, CPU %.3f ms (presets: fog %s, snow %s, clouds %s)",
                weatherGpu, weatherCpu, fogPreset, snowPreset, cloudPreset);

        String fogSegment = fogActive
                ? String.format(Locale.ROOT, "Fog %.3f (inj %.3f, int %.3f, lamp %.3f)",
                        fogGpu, safeMillis(fogInjectGpuMs), safeMillis(fogIntegrateGpuMs), safeMillis(fogLampGpuMs))
                : String.format(Locale.ROOT, "Fog 0.000 (%s)", fogStateTag);

        String snowSegment = snowActive
                ? String.format(Locale.ROOT, "Snow %.3f (upd %.3f, beh %.3f, draw %.3f)",
                        snowGpu, snowUpd, snowBeh, snowDrw)
                : String.format(Locale.ROOT, "Snow 0.000 (%s)", snowStateTag);

        String cloudSegment = cloudActive
                ? String.format(Locale.ROOT, "Clouds %.3f", cloudGpu)
                : String.format(Locale.ROOT, "Clouds 0.000 (%s)", cloudStateTag);

        String skySegment = skyActive
                ? String.format(Locale.ROOT, "Sky %.3f", skyGpu)
                : String.format(Locale.ROOT, "Sky 0.000 (%s)", skyStateTag);

        String line2 = fogSegment + " | " + snowSegment + " | " + cloudSegment + " | " + skySegment;
        return new String[] {line1, line2};
    }

    private static boolean isActive(@Nullable String stateTag) {
        return stateTag == null || stateTag.isEmpty();
    }

    private static double safeMillis(double value) {
        return Double.isFinite(value) && value > 0.0 ? value : 0.0;
    }
}
