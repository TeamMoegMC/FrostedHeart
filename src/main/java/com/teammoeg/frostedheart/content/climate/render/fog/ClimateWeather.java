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

import com.teammoeg.frostedheart.content.climate.ClientClimateData;
import com.teammoeg.frostedheart.content.climate.data.BiomeTempData;
import com.teammoeg.frostedheart.content.climate.data.WorldTempData;
import com.teammoeg.frostedheart.content.climate.render.cloud.CloudWeatherLaw;
import com.teammoeg.frostedheart.content.climate.render.sky.CalculatedSkyScreenshots;
import com.teammoeg.frostedheart.content.climate.render.sky.SkyFrame;
import com.teammoeg.frostedheart.content.climate.render.sky.SkySetting;
import com.teammoeg.frostedheart.content.climate.render.weather.ClientWeatherState;
import it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Feeds the session's WeatherLaw from the client level once per frame and holds what it fed it for the client command.
 * The temperature is the natural air temperature at the surface of the camera's column, so a cave or a house does not
 * change the snow overhead. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class ClimateWeather {
    private static final double SECONDS_PER_CLIMATE_HOUR = 50.0;
    private static final WeatherLaw LAW = new WeatherLaw();
    private static final CloudWeatherLaw CLOUD_LAW = new CloudWeatherLaw();
    private static final BlockPos.MutableBlockPos surfacePosition = new BlockPos.MutableBlockPos();
    private static final Object2FloatOpenHashMap<Biome> biomeTemperatures = new Object2FloatOpenHashMap<>();
    private static WeakReference<ClientLevel> updatedLevel = new WeakReference<>(null);
    private static Map<ResourceLocation, BiomeTempData> biomeTable;
    private static Map<ResourceLocation, WorldTempData> dimensionTable;
    private static long updatedFrame = Long.MIN_VALUE;
    private static float updatedPartialTick = Float.NaN;
    private static long updatedNanos;
    private static float dimensionTemperature;
    private static float biomeTemperature = Float.NaN;
    private static int surfaceY;
    private static double surfaceTemperature = Double.NaN;

    static {
        biomeTemperatures.defaultReturnValue(Float.NaN);
    }

    private ClimateWeather() {
    }

    /**
     * The session's weather law, which the sky and the fog draw from.
     */
    public static WeatherLaw law() {
        return LAW;
    }

    /**
     * The session's cloud weather law, which the cloud renderer, daylight modulation, and horizon fog draw from.
     */
    public static CloudWeatherLaw clouds() {
        return CLOUD_LAW;
    }

    /**
     * Brings the law up to this frame. Only the first call of a frame moves the smoothed values on, and a later call
     * of the same frame with another partial tick takes the new levels without moving them.
     */
    public static void update(ClientLevel level, float partialTick) {
        long frame = SkyFrame.frameNumber();
        boolean newFrame = frame != updatedFrame;
        if (!newFrame && partialTick == updatedPartialTick) {
            return;
        }
        if (updatedLevel.get() != level) {
            updatedLevel = new WeakReference<>(level);
            LAW.reset();
            CLOUD_LAW.reset();
            biomeTemperatures.clear();
            dimensionTable = null;
            updatedNanos = 0L;
        }
        if (dimensionTable != WorldTempData.cacheList) {
            dimensionTable = WorldTempData.cacheList;
            dimensionTemperature = WorldTempData.getWorldTemp(level);
        }
        if (biomeTable != BiomeTempData.cacheList) {
            biomeTable = BiomeTempData.cacheList;
            biomeTemperatures.clear();
        }
        double stepSeconds = 0.0;
        if (newFrame) {
            long now = System.nanoTime();
            if (updatedNanos != 0L && !Minecraft.getInstance().isPaused()) {
                stepSeconds = Math.min((now - updatedNanos) * 1.0e-9, WeatherWind.MAXIMUM_STEP_SECONDS);
            }
            updatedNanos = now;
        }
        updatedFrame = frame;
        updatedPartialTick = partialTick;
        surfaceTemperature = ClientClimateData.synced ? findSurfaceTemperature(level) : Double.NaN;
        double climateWind = ClientClimateData.synced ? ClientClimateData.getWind() : Double.NaN;
        double climateHumidity = ClientClimateData.synced ? ClientClimateData.getHumidity() : Double.NaN;
        double hoursSinceSnow = Double.POSITIVE_INFINITY;
        double hoursUntilSnow = Double.POSITIVE_INFINITY;
        if (ClientClimateData.synced) {
            double climateHours = ClientWeatherState.INSTANCE.frameClimateSeconds(partialTick)
                    / SECONDS_PER_CLIMATE_HOUR;
            if (ClientClimateData.lastSnowEndHour >= 0L) {
                hoursSinceSnow = Math.max(0.0, climateHours - ClientClimateData.lastSnowEndHour);
            }
            if (ClientClimateData.nextSnowStartHour >= 0L) {
                hoursUntilSnow = Math.max(0.0, ClientClimateData.nextSnowStartHour - climateHours);
            }
        }
        boolean isCloudyClimate = ClientClimateData.synced && ClientClimateData.climate != null
                && ClientClimateData.climate.isCloudy();
        double dayTicks = level.getDayTime() + partialTick;
        boolean weatherHeld = CalculatedSkyScreenshots.isWeatherHeld();
        double fogDayTopY = level.getSeaLevel() + SkySetting.FOG_DAY_TOP_ABOVE_SEA.get();
        LAW.update(stepSeconds, level.getRainLevel(partialTick), level.getThunderLevel(partialTick),
                weatherHeld, surfaceTemperature, climateWind,
                SkySetting.FOG_SNOW_VISIBILITY.get(), SkySetting.FOG_BLIZZARD_VISIBILITY.get(),
                SkySetting.FOG_HEIGHT_SCALE.get(), SkySetting.FOG_SNOW_DECAY_LENGTH.get(),
                SkySetting.FOG_BLIZZARD_DECAY_LENGTH.get(), SkySetting.FOG_WIND_SCALE.get(),
                dayTicks,
                SkySetting.FOG_SNOW_STRUCTURE_SHARE.get(), SkySetting.FOG_BLIZZARD_STRUCTURE_SHARE.get(),
                hoursSinceSnow, SkySetting.WEATHER_BLOWING_ENABLED.isOn(),
                SkySetting.WEATHER_BLOWING_VISIBILITY.get(), climateHumidity, SkySetting.FOG_DAY_ENABLED.isOn(),
                SkySetting.FOG_DAY_VISIBILITY.get(), fogDayTopY);
        CLOUD_LAW.update(stepSeconds, hoursUntilSnow, LAW.hoursSinceSnow(), LAW.snowfallIntensity(),
                LAW.stormIntensity(), isCloudyClimate, LAW.humidity(), LAW.temperature(), LAW.windLevel(), dayTicks,
                LAW.pinnedWeather() == WeatherLaw.PinnedWeather.CLEAR, SkySetting.CLOUD_DAYLIGHT_DIMMING.get(),
                SkySetting.CLOUD_HORIZON_OVERCAST.get(), weatherHeld);
    }

    /**
     * The natural air temperature at the surface of the camera's column, or NaN before the camera is set up. A column
     * whose chunk is not loaded counts its surface at sea level.
     */
    private static double findSurfaceTemperature(ClientLevel level) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        if (!camera.isInitialized()) {
            return Double.NaN;
        }
        BlockPos cameraBlock = camera.getBlockPosition();
        int x = cameraBlock.getX();
        int z = cameraBlock.getZ();
        if (level.hasChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z))) {
            surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        } else {
            surfaceY = level.getSeaLevel();
        }
        surfacePosition.set(x, surfaceY, z);
        Biome biome = level.getBiome(surfacePosition).value();
        float cached = biomeTemperatures.getFloat(biome);
        if (Float.isNaN(cached)) {
            cached = BiomeTempData.getBiomeTemp(level, biome);
            biomeTemperatures.put(biome, cached);
        }
        biomeTemperature = cached;
        return WeatherLaw.surfaceAirTemperature(ClientClimateData.climateTemperatureC, dimensionTemperature,
                biomeTemperature, surfaceY);
    }

    /**
     * Holds the temperature of the law, or lets it go for NaN.
     */
    public static void pinTemperature(double celsius) {
        if (Double.doubleToLongBits(celsius) != Double.doubleToLongBits(LAW.pinnedTemperature())) {
            CLOUD_LAW.snapNextUpdate();
        }
        LAW.pinTemperature(celsius);
    }

    /**
     * Holds the wind level of the law, or lets it go for NaN. A change also sets the fog's wind speed to its new target
     * at once.
     */
    public static void pinWindLevel(double level) {
        if (Double.compare(level, LAW.pinnedWindLevel()) != 0) {
            WeatherFogRenderer.wind().snapSpeed();
            CLOUD_LAW.snapNextUpdate();
        }
        LAW.pinWindLevel(level);
    }

    /**
     * Holds the hours since snow of the law, or lets it go for NaN.
     */
    public static void pinHoursSinceSnow(double hours) {
        if (Double.doubleToLongBits(hours) != Double.doubleToLongBits(LAW.pinnedHoursSinceSnow())) {
            CLOUD_LAW.snapNextUpdate();
        }
        LAW.pinHoursSinceSnow(hours);
    }

    /**
     * Holds the humidity of the law, or lets it go for NaN.
     */
    public static void pinHumidity(double humidity) {
        if (Double.doubleToLongBits(humidity) != Double.doubleToLongBits(LAW.pinnedHumidity())) {
            CLOUD_LAW.snapNextUpdate();
        }
        LAW.pinHumidity(humidity);
    }

    /**
     * Holds the weather of the law, or lets it go for null.
     */
    public static void pinWeather(@Nullable WeatherLaw.PinnedWeather weather) {
        if (weather != LAW.pinnedWeather()) {
            CLOUD_LAW.snapNextUpdate();
        }
        LAW.pinWeather(weather);
    }

    /**
     * Lines about the law as the last update left it, for the client command.
     */
    public static String[] describe() {
        WeatherLaw.PinnedWeather pinnedWeather = LAW.pinnedWeather();
        String hoursText = Double.isFinite(LAW.hoursSinceSnow())
                ? String.format(Locale.ROOT, "%.1f h", LAW.hoursSinceSnow()) : "none";
        String humidityText = Double.isFinite(LAW.humidity())
                ? String.format(Locale.ROOT, "%.1f", LAW.humidity()) : "unknown";
        return new String[] {
                String.format(Locale.ROOT, "Weather law temperature %.2f C toward %.2f at the surface y %d "
                                + "(climate %.1f, dimension %.1f, biome %.1f), physical %.1f C",
                        LAW.temperature(), surfaceTemperature, surfaceY, ClientClimateData.climateTemperatureC,
                        dimensionTemperature, biomeTemperature, WeatherLaw.physicalTemperature(LAW.temperature())),
                String.format(Locale.ROOT, "Wind level %.1f toward %d from the climate, fog wind %.2f blocks/s",
                        LAW.windLevel(), ClientClimateData.getWind(), LAW.windSpeed()),
                String.format(Locale.ROOT, "Crystals %s; flake size x%.3f, fall x%.3f; cold enough to snow %s",
                        describeCrystals(), LAW.flakeSizeShare(), LAW.flakeFallShare(),
                        LAW.isColdEnoughToSnow() ? "yes" : "no"),
                String.format(Locale.ROOT, "Sky rain %.3f, thunder %.3f; fog snowfall %.3f, storm %.3f, "
                                + "extinction %.4f per block",
                        LAW.skyRainLevel(), LAW.skyThunderLevel(), LAW.snowfallIntensity(), LAW.stormIntensity(),
                        LAW.referenceExtinction()),
                String.format(Locale.ROOT, "Blowing snow amount %.3f, hours since snow %s, ground extinction %.4f "
                                + "per block, Hb %.2f blocks",
                        LAW.blowingAmount(), hoursText, LAW.blowingExtinction(), LAW.blowingHeightScale()),
                String.format(Locale.ROOT, "Fog day intensity %.3f, humidity %s (climate %.1f), extinction %.4f "
                                + "per block, top y %.1f",
                        LAW.fogDayIntensity(), humidityText, ClientClimateData.getHumidity(), LAW.fogDayExtinction(),
                        LAW.fogDayTopY()),
                String.format(Locale.ROOT, "Pins: temperature %s, wind %s, hoursSinceSnow %s, humidity %s, "
                                + "weather %s; screenshot weather held %s",
                        describePin(LAW.pinnedTemperature(), "%.1f C"), describePin(LAW.pinnedWindLevel(), "%.1f"),
                        describePin(LAW.pinnedHoursSinceSnow(), "%.1f h"), describePin(LAW.pinnedHumidity(), "%.1f"),
                        pinnedWeather == null ? "off" : pinnedWeather.name().toLowerCase(Locale.ROOT),
                        CalculatedSkyScreenshots.isWeatherHeld() ? "yes" : "no")
        };
    }

    private static String describeCrystals() {
        StringJoiner crystals = new StringJoiner(", ");
        for (FlakeShapeSet.ShapeCategory type : FlakeShapeSet.ShapeCategory.values()) {
            crystals.add(String.format(Locale.ROOT, "%s %.2f", type.name().toLowerCase(Locale.ROOT),
                    LAW.crystalWeight(type)));
        }
        return crystals.toString();
    }

    private static String describePin(double value, String format) {
        return Double.isNaN(value) ? "off" : String.format(Locale.ROOT, format, value);
    }
}
