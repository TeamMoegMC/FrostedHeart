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

/**
 * The weather that the fog renderers read, which they take from this interface alone.
 * WeatherLaw gives it from the climate the client knows, and ClientMockWeather works out its falling snow fog from the
 * rain and thunder levels.
 * Implementations are read on the render thread and allocate nothing.
 */
public interface WeatherConditions {
    /**
     * How strongly it snows, from 0 when it does not snow to 1 when it snows fully.
     * @return the snowfall intensity, in the range 0 to 1
     */
    double snowfallIntensity();

    /**
     * How much of a blizzard the snow is, from 0 for plain snowfall to 1 for a full blizzard.
     * @return the storm intensity, in the range 0 to 1, never above snowfallIntensity
     */
    double stormIntensity();

    /**
     * The fog's extinction per block at sea level, which sets how thick the fog is.
     * @return the extinction per block at sea level, 0 when there is no fog
     */
    double referenceExtinction();

    /**
     * The height in blocks over which the fog's extinction falls by a factor of e, which sets how low the fog hangs.
     * @return the height scale in blocks, positive
     */
    double heightScale();

    /**
     * The distance in blocks over which the snow share falls by a factor of e going under cover.
     * @return the decay length in blocks, positive
     */
    double decayLength();

    /**
     * The speed of the wind, which carries the structures of the fog.
     * @return the wind speed in blocks per second, not negative
     */
    double windSpeed();

    /**
     * The direction the wind blows toward in the x-z plane, where the wind blows toward (cos, sin) of it.
     * @return the wind direction in radians
     */
    double windDirection();

    /**
     * The share of the fog that sits in the moving structures, with the rest spread thin as clear air between them.
     * @return the structure share from 0 for fog of an even density to 1 for fog that all sits in the structures
     */
    double structureShare();

    /**
     * How strongly wind lifts snow off the ground, from 0 when wind is calm to 1 in a fresh-snow gale.
     * @return the blowing snow amount, in the range 0 to 1
     */
    default double blowingAmount() {
        return 0.0;
    }

    /**
     * The blowing snow layer's extinction per block right at the ground surface, 0 when snow is not blowing.
     * @return the ground extinction per block, not negative
     */
    default double blowingExtinction() {
        return 0.0;
    }

    /**
     * The exponential scale height in blocks of the blowing snow layer above real ground height.
     * @return the blowing scale height in blocks, positive
     */
    default double blowingHeightScale() {
        return BlowingSnowLaw.MINIMUM_HEIGHT_SCALE;
    }

    /**
     * How strongly a calm, humid fog day is active, from 0 to 1.
     * @return the fog day intensity, in the range 0 to 1
     */
    default double fogDayIntensity() {
        return 0.0;
    }

    /**
     * The valley fog layer's extinction per block below its top fade band, 0 outside fog days.
     * @return the fog day extinction per block, not negative
     */
    default double fogDayExtinction() {
        return 0.0;
    }

    /**
     * World height in blocks at and above which the valley fog layer's extinction is strictly 0.
     * @return the valley fog top height in blocks
     */
    default double fogDayTopY() {
        return 0.0;
    }
}
