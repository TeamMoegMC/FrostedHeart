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

import com.teammoeg.frostedheart.content.climate.WorldTemperature;

import javax.annotation.Nullable;

/**
 * The weather the client draws, made from the climate the client knows: the rain and thunder levels, the air
 * temperature at the surface, and the wind level.
 * It gives the sky its rain and thunder levels and gives the fog renderers their WeatherConditions, which the falling
 * snow fog of ClientMockWeather works out. From the smoothed temperature and wind level it keeps the crystal mix of
 * SnowCrystalMix, which scales the drawn size and the fall speed of the flakes, and whether it is cold enough for the
 * fog and its flakes to draw. Pins replace an input for testing.
 * It is a plain class that takes its inputs from the caller, so a dedicated server can load it. One instance lives for
 * the session and is updated every frame without allocating.
 */
public final class WeatherLaw implements WeatherConditions {
    /**
     * The seconds over which the smoothed temperature approaches the surface temperature.
     */
    public static final double TEMPERATURE_TIME_CONSTANT_SECONDS = 10.0;
    /**
     * The seconds over which the smoothed wind level approaches the climate's wind level.
     */
    public static final double WIND_TIME_CONSTANT_SECONDS = 8.0;
    /**
     * The warm end of the map from the game's temperatures to the physical ones the crystal habits are known at.
     */
    public static final double WARM_GAME_CELSIUS = -15.0;
    public static final double WARM_PHYSICAL_CELSIUS = -3.0;
    /**
     * The cold end of the map from the game's temperatures to the physical ones the crystal habits are known at.
     */
    public static final double COLD_GAME_CELSIUS = -80.0;
    public static final double COLD_PHYSICAL_CELSIUS = -45.0;
    /**
     * The smoothed temperature in degrees Celsius above which the falling snow does not draw, unless a weather is
     * pinned or held while the temperature is not pinned.
     */
    public static final double MELTING_CELSIUS = 0.0;
    /**
     * The range of temperatures in degrees Celsius that the client command and the screenshot harness pin.
     */
    public static final double LOWEST_PINNED_CELSIUS = -100.0;
    public static final double HIGHEST_PINNED_CELSIUS = 50.0;
    /**
     * The highest wind level that the client command and the screenshot harness pin, which is the climate's highest.
     */
    public static final double HIGHEST_PINNED_WIND_LEVEL = 100.0;
    /**
     * The highest hours-since-snow value that the client command and the screenshot harness pin.
     */
    public static final double HIGHEST_PINNED_HOURS_SINCE_SNOW = BlowingSnowLaw.HIGHEST_PINNED_HOURS_SINCE_SNOW;
    /**
     * The highest humidity value that the client command and the screenshot harness pin.
     */
    public static final double HIGHEST_PINNED_HUMIDITY = FogDayLaw.MAXIMUM_HUMIDITY;

    /**
     * A weather that a pin holds in place of the client's rain and thunder levels.
     */
    public enum PinnedWeather {
        CLEAR(0.0F, 0.0F),
        SNOW((float) ClientMockWeather.FULL_LEVEL, 0.0F),
        BLIZZARD((float) ClientMockWeather.FULL_LEVEL, (float) ClientMockWeather.FULL_LEVEL);

        private final float rainLevel;
        private final float thunderLevel;

        PinnedWeather(float rainLevel, float thunderLevel) {
            this.rainLevel = rainLevel;
            this.thunderLevel = thunderLevel;
        }

        /**
         * The rain level of the weather, as the server sends it.
         */
        public float rainLevel() {
            return rainLevel;
        }

        /**
         * The thunder level of the weather as the server sends it, before Level.getThunderLevel multiplies it by the
         * rain level.
         */
        public float thunderLevel() {
            return thunderLevel;
        }
    }

    private final ClientMockWeather snowfallFog = new ClientMockWeather();
    private final double[] crystalWeights = new double[SnowCrystalMix.TYPE_COUNT];
    private double temperature = Double.NaN;
    private double windLevel = Double.NaN;
    private boolean snapTemperature = true;
    private boolean snapWind = true;
    private float skyRainLevel;
    private float skyThunderLevel;
    private double flakeSizeShare = 1.0;
    private double flakeFallShare = 1.0;
    private boolean coldEnoughToSnow = true;
    private double hoursSinceSnow = Double.POSITIVE_INFINITY;
    private double blowingAmount;
    private double blowingExtinction;
    private double blowingHeightScale = BlowingSnowLaw.MINIMUM_HEIGHT_SCALE;
    private double humidity = Double.NaN;
    private double fogDayIntensity;
    private double fogDayExtinction;
    private double fogDayTopY = 79.0;
    private boolean snapFogDay = true;
    private boolean lastFogDayEnabled;
    private double lastDayTicks = Double.NaN;
    private double pinnedTemperature = Double.NaN;
    private double pinnedWindLevel = Double.NaN;
    private double pinnedHoursSinceSnow = Double.NaN;
    private double pinnedHumidity = Double.NaN;
    @Nullable
    private PinnedWeather pinnedWeather;

    public WeatherLaw() {
        SnowCrystalMix.weigh(Double.NaN, Double.NaN, crystalWeights);
    }

    /**
     * Takes the weather of this frame.
     * @param stepSeconds the seconds since the last update, where 0, negative or NaN holds the smoothed values
     * @param rainLevel the client's rain level, as Level.getRainLevel gives it
     * @param thunderLevel the client's thunder level, as Level.getThunderLevel gives it, already multiplied by the rain
     *        level
     * @param weatherHeld whether the rain and thunder levels are held for testing, as the screenshot harness does
     * @param surfaceTemperature the air temperature in degrees Celsius at the surface of the camera's column, where NaN
     *        keeps the smoothed temperature
     * @param windLevel the wind level of the climate, from 0 to 100, where NaN keeps the smoothed wind level
     * @param snowVisibility the fog visibility in blocks of plain snowfall, from the fog settings
     * @param blizzardVisibility the fog visibility in blocks of a full blizzard, from the fog settings
     * @param heightScale the height scale in blocks of the fog, from the fog settings
     * @param snowDecayLength the decay length in blocks of the snow share in snowfall, from the fog settings
     * @param blizzardDecayLength the decay length in blocks of the snow share in a full blizzard, from the fog settings
     * @param windScale the speed in blocks per second of a full wind, from the fog settings
     * @param dayTicks the day time in ticks with the partial tick, which sets the direction of the wind
     * @param snowStructureShare the share of the fog of plain snowfall that sits in the structures
     * @param blizzardStructureShare the share of the fog of a full blizzard that sits in the structures
     */
    public void update(double stepSeconds, float rainLevel, float thunderLevel, boolean weatherHeld,
            double surfaceTemperature, double windLevel, double snowVisibility, double blizzardVisibility,
            double heightScale, double snowDecayLength, double blizzardDecayLength, double windScale, double dayTicks,
            double snowStructureShare, double blizzardStructureShare) {
        update(stepSeconds, rainLevel, thunderLevel, weatherHeld, surfaceTemperature, windLevel, snowVisibility,
                blizzardVisibility, heightScale, snowDecayLength, blizzardDecayLength, windScale, dayTicks,
                snowStructureShare, blizzardStructureShare, Double.POSITIVE_INFINITY, false, 32.0);
    }

    /**
     * Takes the weather of this frame, including blowing snow inputs.
     * @param hoursSinceSnow climate hours since the last snow or storm ended, or positive infinity when none is known
     * @param blowingEnabled whether the blowing snow fog layer is enabled
     * @param blowingVisibility ground visibility in blocks at full blowing snow
     */
    public void update(double stepSeconds, float rainLevel, float thunderLevel, boolean weatherHeld,
            double surfaceTemperature, double windLevel, double snowVisibility, double blizzardVisibility,
            double heightScale, double snowDecayLength, double blizzardDecayLength, double windScale, double dayTicks,
            double snowStructureShare, double blizzardStructureShare, double hoursSinceSnow, boolean blowingEnabled,
            double blowingVisibility) {
        update(stepSeconds, rainLevel, thunderLevel, weatherHeld, surfaceTemperature, windLevel, snowVisibility,
                blizzardVisibility, heightScale, snowDecayLength, blizzardDecayLength, windScale, dayTicks,
                snowStructureShare, blizzardStructureShare, hoursSinceSnow, blowingEnabled, blowingVisibility,
                Double.NaN, false, 48.0, 79.0);
    }

    /**
     * Takes the weather of this frame, including blowing snow and fog day inputs.
     * @param humidity climate humidity in the range 0 to 50, or NaN when unknown
     * @param fogDayEnabled whether calm humid valley fog days are enabled
     * @param fogDayVisibility visibility in blocks inside a full valley fog layer
     * @param fogDayTopY world height in blocks at and above which the valley fog layer ends
     */
    public void update(double stepSeconds, float rainLevel, float thunderLevel, boolean weatherHeld,
            double surfaceTemperature, double windLevel, double snowVisibility, double blizzardVisibility,
            double heightScale, double snowDecayLength, double blizzardDecayLength, double windScale, double dayTicks,
            double snowStructureShare, double blizzardStructureShare, double hoursSinceSnow, boolean blowingEnabled,
            double blowingVisibility, double humidity, boolean fogDayEnabled, double fogDayVisibility,
            double fogDayTopY) {
        double temperatureTarget = Double.isNaN(pinnedTemperature) ? surfaceTemperature : pinnedTemperature;
        double windTarget = Double.isNaN(pinnedWindLevel) ? windLevel : pinnedWindLevel;
        if (!Double.isNaN(temperatureTarget)) {
            temperature = smooth(temperature, temperatureTarget, stepSeconds, TEMPERATURE_TIME_CONSTANT_SECONDS,
                    snapTemperature);
            snapTemperature = false;
        }
        if (!Double.isNaN(windTarget)) {
            this.windLevel = smooth(this.windLevel, windTarget, stepSeconds, WIND_TIME_CONSTANT_SECONDS, snapWind);
            snapWind = false;
        }
        SnowCrystalMix.weigh(temperature, this.windLevel, crystalWeights);
        flakeSizeShare = SnowCrystalMix.sizeShare(crystalWeights);
        flakeFallShare = SnowCrystalMix.fallShare(crystalWeights);
        // A weather held or pinned for testing snows wherever the camera is, unless the temperature is pinned too:
        boolean weatherForced = weatherHeld || pinnedWeather != null;
        coldEnoughToSnow = !(temperature > MELTING_CELSIUS) || (weatherForced && Double.isNaN(pinnedTemperature));
        float fogRainLevel;
        float fogThunderLevel;
        if (pinnedWeather == null) {
            skyRainLevel = rainLevel;
            skyThunderLevel = thunderLevel;
            fogRainLevel = rainLevel;
            // Level.getThunderLevel multiplies the thunder level by the rain level, so this divides it back out:
            fogThunderLevel = rainLevel > 0.0F ? thunderLevel / rainLevel : 0.0F;
        } else {
            skyRainLevel = pinnedWeather.rainLevel();
            skyThunderLevel = pinnedWeather.rainLevel() * pinnedWeather.thunderLevel();
            fogRainLevel = pinnedWeather.rainLevel();
            fogThunderLevel = pinnedWeather.thunderLevel();
        }
        // WeatherWind smooths the fog's wind speed itself, so the fog takes the wind level unsmoothed:
        snowfallFog.update(fogRainLevel, fogThunderLevel, snowVisibility, blizzardVisibility, heightScale,
                snowDecayLength, blizzardDecayLength, windTarget, windScale, dayTicks, snowStructureShare,
                blizzardStructureShare);
        double effectiveHours = Double.isNaN(pinnedHoursSinceSnow) ? hoursSinceSnow : pinnedHoursSinceSnow;
        this.hoursSinceSnow = effectiveHours;
        boolean canBlow = blowingEnabled && coldEnoughToSnow;
        boolean snowing = snowfallFog.snowfallIntensity() > 0.0;
        double computedBlowingAmount = canBlow ? BlowingSnowLaw.amount(this.windLevel, effectiveHours, snowing) : 0.0;
        this.blowingAmount = computedBlowingAmount;
        this.blowingHeightScale = BlowingSnowLaw.heightScale(computedBlowingAmount);
        this.blowingExtinction = canBlow ? BlowingSnowLaw.groundExtinction(blowingVisibility, computedBlowingAmount)
                : 0.0;
        double effectiveHumidity = Double.isNaN(pinnedHumidity) ? humidity : pinnedHumidity;
        this.humidity = effectiveHumidity;
        boolean timeJumped = !Double.isNaN(lastDayTicks)
                && Math.abs(dayTicks - lastDayTicks) > FogDayLaw.DAY_TIME_SNAP_TICKS;
        lastDayTicks = dayTicks;
        boolean fogDayToggled = fogDayEnabled != lastFogDayEnabled;
        lastFogDayEnabled = fogDayEnabled;
        double fogDayTarget = fogDayEnabled
                ? FogDayLaw.targetIntensity(this.windLevel, effectiveHumidity, snowfallFog.snowfallIntensity(),
                        dayTicks)
                : 0.0;
        this.fogDayIntensity = smooth(this.fogDayIntensity, fogDayTarget, stepSeconds,
                FogDayLaw.INTENSITY_TIME_CONSTANT_SECONDS, snapFogDay || timeJumped || fogDayToggled || !fogDayEnabled);
        snapFogDay = false;
        this.fogDayTopY = fogDayTopY;
        this.fogDayExtinction = fogDayEnabled ? FogDayLaw.extinction(fogDayVisibility, this.fogDayIntensity) : 0.0;
    }

    /**
     * Clears stale smoothed values and makes the next update take its targets at once, as after a change of level.
     */
    public void reset() {
        temperature = Double.NaN;
        windLevel = Double.NaN;
        snapTemperature = true;
        snapWind = true;
        SnowCrystalMix.weigh(Double.NaN, Double.NaN, crystalWeights);
        flakeSizeShare = 1.0;
        flakeFallShare = 1.0;
        coldEnoughToSnow = true;
        hoursSinceSnow = Double.POSITIVE_INFINITY;
        blowingAmount = 0.0;
        blowingExtinction = 0.0;
        blowingHeightScale = BlowingSnowLaw.MINIMUM_HEIGHT_SCALE;
        humidity = Double.NaN;
        fogDayIntensity = 0.0;
        fogDayExtinction = 0.0;
        snapFogDay = true;
        lastFogDayEnabled = false;
        lastDayTicks = Double.NaN;
    }

    /**
     * Holds the temperature in degrees Celsius in place of the surface temperature, or lets it go for NaN. A change
     * makes the next update take the temperature at once.
     */
    public void pinTemperature(double celsius) {
        if (Double.doubleToLongBits(celsius) != Double.doubleToLongBits(pinnedTemperature)) {
            pinnedTemperature = celsius;
            snapTemperature = true;
        }
    }

    /**
     * Holds the wind level in place of the climate's wind level, or lets it go for NaN. A change makes the next update
     * take the wind level at once.
     */
    public void pinWindLevel(double level) {
        if (Double.doubleToLongBits(level) != Double.doubleToLongBits(pinnedWindLevel)) {
            pinnedWindLevel = level;
            snapWind = true;
            snapFogDay = true;
        }
    }

    /**
     * Holds the hours since snow in place of the climate history, or lets it go for NaN.
     */
    public void pinHoursSinceSnow(double hours) {
        pinnedHoursSinceSnow = hours;
    }

    /**
     * Holds the humidity in place of the climate's humidity, or lets it go for NaN. A change makes the next update
     * take the fog day intensity at once.
     */
    public void pinHumidity(double humidity) {
        if (Double.doubleToLongBits(humidity) != Double.doubleToLongBits(pinnedHumidity)) {
            pinnedHumidity = humidity;
            snapFogDay = true;
        }
    }

    /**
     * Holds a weather in place of the client's rain and thunder levels, or lets it go for null.
     */
    public void pinWeather(@Nullable PinnedWeather weather) {
        if (weather != pinnedWeather) {
            pinnedWeather = weather;
            snapFogDay = true;
        }
    }

    /**
     * The pinned temperature in degrees Celsius, or NaN when none is pinned.
     */
    public double pinnedTemperature() {
        return pinnedTemperature;
    }

    /**
     * The pinned wind level, or NaN when none is pinned.
     */
    public double pinnedWindLevel() {
        return pinnedWindLevel;
    }

    /**
     * The pinned hours since snow, or NaN when none is pinned.
     */
    public double pinnedHoursSinceSnow() {
        return pinnedHoursSinceSnow;
    }

    /**
     * The pinned humidity (0 to 50), or NaN when none is pinned.
     */
    public double pinnedHumidity() {
        return pinnedHumidity;
    }

    /**
     * The pinned weather, or null when none is pinned.
     */
    @Nullable
    public PinnedWeather pinnedWeather() {
        return pinnedWeather;
    }

    /**
     * The rain level the sky is drawn with, on the scale of Level.getRainLevel.
     */
    public float skyRainLevel() {
        return skyRainLevel;
    }

    /**
     * The thunder level the sky is drawn with, on the scale of Level.getThunderLevel, which multiplies it by the rain
     * level.
     */
    public float skyThunderLevel() {
        return skyThunderLevel;
    }

    /**
     * The smoothed air temperature in degrees Celsius of the game, or NaN before an update gave one.
     */
    public double temperature() {
        return temperature;
    }

    /**
     * The smoothed wind level from 0 to 100, or NaN before an update gave one.
     */
    public double windLevel() {
        return windLevel;
    }

    /**
     * The share of a crystal type in the falling snow, from the smoothed temperature and wind level.
     */
    public double crystalWeight(FlakeShapeSet.ShapeCategory type) {
        return crystalWeights[type.ordinal()];
    }

    /**
     * What the drawn width of the flakes is multiplied by, 1 for the snow the flake settings were tuned in.
     */
    public double flakeSizeShare() {
        return flakeSizeShare;
    }

    /**
     * What the fall speed of the flakes is multiplied by, 1 for the snow the flake settings were tuned in.
     */
    public double flakeFallShare() {
        return flakeFallShare;
    }

    /**
     * Whether it is cold enough for the weather fog and its flakes to draw, which is true until an update gives a
     * temperature.
     */
    public boolean isColdEnoughToSnow() {
        return coldEnoughToSnow;
    }

    @Override
    public double snowfallIntensity() {
        return snowfallFog.snowfallIntensity();
    }

    @Override
    public double stormIntensity() {
        return snowfallFog.stormIntensity();
    }

    @Override
    public double referenceExtinction() {
        return snowfallFog.referenceExtinction();
    }

    @Override
    public double heightScale() {
        return snowfallFog.heightScale();
    }

    @Override
    public double decayLength() {
        double snowfall = snowfallFog.snowfallIntensity();
        if (fogDayExtinction > 0.0 && snowfall < 1.0) {
            return FogDayLaw.DECAY_LENGTH + (snowfallFog.decayLength() - FogDayLaw.DECAY_LENGTH) * snowfall;
        }
        return snowfallFog.decayLength();
    }

    @Override
    public double windSpeed() {
        return snowfallFog.windSpeed();
    }

    @Override
    public double windDirection() {
        return snowfallFog.windDirection();
    }

    /**
     * Climate hours since the last snow ended as used by the last update, or positive infinity when none is known.
     */
    public double hoursSinceSnow() {
        return hoursSinceSnow;
    }

    @Override
    public double structureShare() {
        return snowfallFog.structureShare();
    }

    @Override
    public double blowingAmount() {
        return blowingAmount;
    }

    @Override
    public double blowingExtinction() {
        return blowingExtinction;
    }

    /**
     * Climate humidity (0 to 50) used by the last update, or NaN before an update gave one.
     */
    public double humidity() {
        return humidity;
    }

    @Override
    public double blowingHeightScale() {
        return blowingHeightScale;
    }

    @Override
    public double fogDayIntensity() {
        return fogDayIntensity;
    }

    @Override
    public double fogDayExtinction() {
        return fogDayExtinction;
    }

    @Override
    public double fogDayTopY() {
        return fogDayTopY;
    }

    /**
     * The natural air temperature at a surface height, as WorldTemperature adds it up outside of any cover.
     * @param climateCelsius the temperature of the climate's hour
     * @param dimensionCelsius the temperature of the dimension, from WorldTempData
     * @param biomeCelsius the temperature of the biome, from BiomeTempData
     * @param surfaceY the height of the surface
     * @return the temperature in degrees Celsius
     */
    public static double surfaceAirTemperature(double climateCelsius, double dimensionCelsius, double biomeCelsius,
            int surfaceY) {
        return climateCelsius + dimensionCelsius + biomeCelsius + WorldTemperature.altitude(surfaceY, false);
    }

    /**
     * The physical temperature that a temperature of the game stands for, which picks the crystal habits.
     * The map is linear between its warm and cold ends and holds the end beyond them, and NaN gives NaN.
     * @param gameCelsius the temperature of the game in degrees Celsius
     * @return the physical temperature in degrees Celsius
     */
    public static double physicalTemperature(double gameCelsius) {
        double physical = WARM_PHYSICAL_CELSIUS + (gameCelsius - WARM_GAME_CELSIUS)
                * (COLD_PHYSICAL_CELSIUS - WARM_PHYSICAL_CELSIUS) / (COLD_GAME_CELSIUS - WARM_GAME_CELSIUS);
        return Math.max(COLD_PHYSICAL_CELSIUS, Math.min(WARM_PHYSICAL_CELSIUS, physical));
    }

    private static double smooth(double current, double target, double stepSeconds, double timeConstantSeconds,
            boolean snap) {
        if (snap || Double.isNaN(current)) {
            return target;
        }
        if (!(stepSeconds > 0.0)) {
            return current;
        }
        return current + (target - current) * (1.0 - Math.exp(-stepSeconds / timeConstantSeconds));
    }
}
