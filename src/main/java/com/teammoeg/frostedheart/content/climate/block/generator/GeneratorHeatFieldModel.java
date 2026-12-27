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

package com.teammoeg.frostedheart.content.climate.block.generator;

/** Shared level-to-spherical-heat-field formulas for generators. */
public final class GeneratorHeatFieldModel {
    /** Uniform increase in degrees Celsius for a generator with a positive base heat field. */
    private static final int ACTIVE_FIELD_BONUS_CELSIUS = 5;

    /** Extra center temperature in Celsius; the boost tapers to zero at the field boundary. */
    public static final double CENTER_BOOST_CELSIUS = 5.0D;

    private GeneratorHeatFieldModel() {
    }

    public static int radiusBlocks(
            double rangeLevel,
            int baseRadiusBlocks,
            int additionalRadiusPerLevelBlocks
    ) {
        if (!Double.isFinite(rangeLevel) || rangeLevel <= 0.0) {
            return 0;
        }
        if (rangeLevel <= 1.0) {
            return (int) (baseRadiusBlocks * rangeLevel);
        }
        return (int) (baseRadiusBlocks
                + (rangeLevel - 1.0) * additionalRadiusPerLevelBlocks);
    }

    /** Temperature rise at the sphere boundary, including the uniform bonus once the field produces heat. */
    public static int temperatureCelsius(double temperatureLevel, int temperaturePerLevelCelsius) {
        if (!Double.isFinite(temperatureLevel) || temperatureLevel <= 0.0) {
            return 0;
        }
        double baseRise = temperatureLevel * temperaturePerLevelCelsius;
        return baseRise >= 1 ? (int) (baseRise + ACTIVE_FIELD_BONUS_CELSIUS) : 0;
    }
}
