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

import com.teammoeg.frostedheart.content.climate.render.fog.FlakeShapeSet.ShapeCategory;

/**
 * The crystal types of the falling snow by the air temperature and the wind, and the drawn size and fall speed of the
 * flakes that their mix gives.
 * The rows of habits follow Bailey and Hallett 2009, placed on the game's temperatures by the map of
 * WeatherLaw.physicalTemperature. The sizes and fall speeds follow Locatelli and Hobbs 1974 and Rasmussen et al. 1999,
 * and the shares of each row are look choices.
 * Neighboring rows blend over BLEND_HALF_WIDTH_CELSIUS on each side of their boundary, and wind above
 * FRAGMENT_WIND_START_LEVEL breaks crystals into fragments.
 * The calm mix at REFERENCE_GAME_CELSIUS is the snow the flake settings were tuned in, so it gives a size share and a
 * fall share of exactly 1.
 * Weights are indexed by the ordinal of ShapeCategory and sum to 1.
 */
public final class SnowCrystalMix {
    public static final int TYPE_COUNT = ShapeCategory.values().length;
    /**
     * Standard gravitational acceleration in meters per second squared used to derive a crystal's aerodynamic response
     * time tau = V / g from its terminal fall speed.
     */
    public static final double GRAVITY = 9.81;
    /**
     * The temperature in degrees Celsius of the game whose calm mix the flake settings stand for.
     */
    public static final double REFERENCE_GAME_CELSIUS = -30.0;
    /**
     * The degrees Celsius of the game on each side of a boundary between rows over which the two rows blend.
     */
    public static final double BLEND_HALF_WIDTH_CELSIUS = 2.0;
    /**
     * The wind level above which crystals break, the levels over which the fragments grow, and their largest share.
     */
    public static final double FRAGMENT_WIND_START_LEVEL = 50.0;
    public static final double FRAGMENT_WIND_RANGE_LEVELS = 40.0;
    public static final double FRAGMENT_MOST_SHARE = 0.4;

    private static final double[] SIZE_MILLIMETERS = typeValues(5.0, 3.0, 0.5, 1.0, 3.0, 0.6);
    private static final double[] FALL_METERS_PER_SECOND = typeValues(1.0, 1.5, 0.3, 0.4, 0.3, 0.4);
    /**
     * The physical temperatures in degrees Celsius between the rows, from warm to cold.
     */
    private static final double[] BOUNDARY_PHYSICAL_CELSIUS = {-4.0, -8.0, -21.0, -40.0};
    private static final double[] BOUNDARY_GAME_CELSIUS = gameBoundaries();
    /**
     * The mix of each row, from the warmest above the first boundary to the coldest below the last.
     */
    private static final double[][] ROW_WEIGHTS = {
            typeValues(0.6, 0.3, 0.0, 0.1, 0.0, 0.0),
            typeValues(0.4, 0.1, 0.0, 0.0, 0.0, 0.5),
            typeValues(0.3, 0.0, 0.0, 0.3, 0.4, 0.0),
            typeValues(0.1, 0.0, 0.3, 0.6, 0.0, 0.0),
            typeValues(0.0, 0.0, 0.2, 0.2, 0.0, 0.6)};
    private static final double REFERENCE_SIZE_MILLIMETERS;
    private static final double REFERENCE_FALL_METERS_PER_SECOND;

    static {
        double[] referenceWeights = new double[TYPE_COUNT];
        weigh(REFERENCE_GAME_CELSIUS, 0.0, referenceWeights);
        REFERENCE_SIZE_MILLIMETERS = meanSizeMillimeters(referenceWeights);
        REFERENCE_FALL_METERS_PER_SECOND = meanFallMetersPerSecond(referenceWeights);
    }

    private SnowCrystalMix() {
    }

    /**
     * Writes the share of each crystal type into weights, by ShapeCategory ordinal.
     * @param gameCelsius the air temperature in degrees Celsius of the game, where NaN counts as REFERENCE_GAME_CELSIUS
     * @param windLevel the wind level from 0 to 100, where NaN counts as calm
     * @param weights receives TYPE_COUNT shares that sum to 1
     */
    public static void weigh(double gameCelsius, double windLevel, double[] weights) {
        double temperature = Double.isNaN(gameCelsius) ? REFERENCE_GAME_CELSIUS : gameCelsius;
        for (int type = 0; type < TYPE_COUNT; type++) {
            weights[type] = 0.0;
        }
        // Each row takes the share of the temperature colder than the boundary above it minus the share colder than
        // the boundary below it, so the shares of the rows sum to 1:
        double colderThanAbove = 1.0;
        for (int row = 0; row < ROW_WEIGHTS.length; row++) {
            double colderThanBelow = row < BOUNDARY_GAME_CELSIUS.length ? colderShare(row, temperature) : 0.0;
            double rowShare = colderThanAbove - colderThanBelow;
            for (int type = 0; type < TYPE_COUNT; type++) {
                weights[type] += rowShare * ROW_WEIGHTS[row][type];
            }
            colderThanAbove = colderThanBelow;
        }
        double fragmentShare = fragmentShare(windLevel);
        for (int type = 0; type < TYPE_COUNT; type++) {
            weights[type] *= 1.0 - fragmentShare;
        }
        weights[ShapeCategory.FRAGMENT.ordinal()] += fragmentShare;
    }

    /**
     * The share of the mix that wind of the given level breaks into fragments, from 0 to FRAGMENT_MOST_SHARE, and 0
     * for NaN.
     */
    public static double fragmentShare(double windLevel) {
        if (Double.isNaN(windLevel)) {
            return 0.0;
        }
        double ramp = Math.max(0.0, Math.min(1.0, (windLevel - FRAGMENT_WIND_START_LEVEL) / FRAGMENT_WIND_RANGE_LEVELS));
        return FRAGMENT_MOST_SHARE * ramp;
    }

    /**
     * The boundary between a row and the next colder one, in degrees Celsius of the game.
     * @param boundary from 0, the warmest, to boundaryCount() - 1
     */
    public static double boundaryGameCelsius(int boundary) {
        return BOUNDARY_GAME_CELSIUS[boundary];
    }

    public static int boundaryCount() {
        return BOUNDARY_GAME_CELSIUS.length;
    }

    /**
     * The share of a crystal type in a row, for GameTests.
     * @param row from 0, the warmest, to boundaryCount()
     */
    public static double rowWeight(int row, ShapeCategory type) {
        return ROW_WEIGHTS[row][type.ordinal()];
    }

    /**
     * The mean of the typical sizes in millimeters of the crystal types, weighted by their shares.
     */
    public static double meanSizeMillimeters(double[] weights) {
        return weightedMean(weights, SIZE_MILLIMETERS);
    }

    /**
     * The mean of the fall speeds in meters per second of the crystal types, weighted by their shares.
     */
    public static double meanFallMetersPerSecond(double[] weights) {
        return weightedMean(weights, FALL_METERS_PER_SECOND);
    }

    /**
     * What the drawn width of the flakes is multiplied by, the square root of the mean size over the reference's,
     * which keeps cold powder visible at game distances.
     */
    public static double sizeShare(double[] weights) {
        return Math.sqrt(meanSizeMillimeters(weights) / REFERENCE_SIZE_MILLIMETERS);
    }

    /**
     * What the fall speed of the flakes is multiplied by, the mean fall speed over the reference's.
     */
    public static double fallShare(double[] weights) {
        return meanFallMetersPerSecond(weights) / REFERENCE_FALL_METERS_PER_SECOND;
    }

    /**
     * Typical size in millimeters of one crystal category by ShapeCategory ordinal.
     */
    public static double typeSizeMillimeters(int category) {
        return SIZE_MILLIMETERS[clampCategory(category)];
    }

    /**
     * Typical terminal fall speed in meters per second of one crystal category by ShapeCategory ordinal.
     */
    public static double typeFallMetersPerSecond(int category) {
        return FALL_METERS_PER_SECOND[clampCategory(category)];
    }

    /**
     * Weighted typical size in millimeters of the calm reference mix at REFERENCE_GAME_CELSIUS.
     */
    public static double referenceSizeMillimeters() {
        return REFERENCE_SIZE_MILLIMETERS;
    }

    /**
     * Weighted terminal fall speed in meters per second of the calm reference mix at REFERENCE_GAME_CELSIUS.
     */
    public static double referenceFallMetersPerSecond() {
        return REFERENCE_FALL_METERS_PER_SECOND;
    }

    /**
     * Drawn width multiplier sqrt(typeSize / referenceSize) for a single flake of the given crystal category. Because
     * drawn area scales with the square of this factor, its expectation over any crystal weight mix equals
     * sizeShare(weights) squared.
     */
    public static double typeSizeShare(int category) {
        return Math.sqrt(SIZE_MILLIMETERS[clampCategory(category)] / REFERENCE_SIZE_MILLIMETERS);
    }

    /**
     * Fall speed multiplier typeFall / referenceFall for a single flake of the given crystal category. Its expectation
     * over any crystal weight mix equals fallShare(weights).
     */
    public static double typeFallShare(int category) {
        return FALL_METERS_PER_SECOND[clampCategory(category)] / REFERENCE_FALL_METERS_PER_SECOND;
    }

    /**
     * Aerodynamic velocity response time tau = V / g in seconds for a single flake of the given crystal category at
     * snowInertia = 1.
     */
    public static double typeResponseSeconds(int category) {
        return FALL_METERS_PER_SECOND[clampCategory(category)] / GRAVITY;
    }

    /**
     * Picks a crystal category ordinal from a uniform hash unit in [0, 1) and TYPE_COUNT weights summing to 1, falling
     * back to the last category with positive weight so floating-point rounding near 1 never picks a zero-weight type.
     * Matches snowChooseCategory in snow_flakes.glsl.
     */
    public static int chooseCategory(double unit, double[] weights) {
        double clampedUnit = Double.isFinite(unit) ? Math.max(0.0, unit) : 0.0;
        double cumulative = 0.0;
        int lastPositive = 0;
        for (int category = 0; category < TYPE_COUNT; category++) {
            double weight = weights[category];
            if (weight > 0.0) {
                lastPositive = category;
                cumulative += weight;
                if (clampedUnit < cumulative) {
                    return category;
                }
            }
        }
        return lastPositive;
    }

    private static int clampCategory(int category) {
        if (category <= 0) {
            return 0;
        }
        if (category >= TYPE_COUNT) {
            return TYPE_COUNT - 1;
        }
        return category;
    }

    /**
     * The share of the temperature that counts as colder than a boundary, from 0 a blend's half width above it to 1 a
     * half width below it.
     */
    private static double colderShare(int boundary, double temperature) {
        double share = (BOUNDARY_GAME_CELSIUS[boundary] + BLEND_HALF_WIDTH_CELSIUS - temperature)
                / (2.0 * BLEND_HALF_WIDTH_CELSIUS);
        return Math.max(0.0, Math.min(1.0, share));
    }

    private static double weightedMean(double[] weights, double[] values) {
        double sum = 0.0;
        for (int type = 0; type < TYPE_COUNT; type++) {
            sum += weights[type] * values[type];
        }
        return sum;
    }

    /**
     * The boundaries between the rows on the game's scale, by the map of WeatherLaw.physicalTemperature run backward.
     */
    private static double[] gameBoundaries() {
        double[] boundaries = new double[BOUNDARY_PHYSICAL_CELSIUS.length];
        for (int boundary = 0; boundary < boundaries.length; boundary++) {
            boundaries[boundary] = WeatherLaw.WARM_GAME_CELSIUS
                    + (BOUNDARY_PHYSICAL_CELSIUS[boundary] - WeatherLaw.WARM_PHYSICAL_CELSIUS)
                    * (WeatherLaw.COLD_GAME_CELSIUS - WeatherLaw.WARM_GAME_CELSIUS)
                    / (WeatherLaw.COLD_PHYSICAL_CELSIUS - WeatherLaw.WARM_PHYSICAL_CELSIUS);
        }
        return boundaries;
    }

    private static double[] typeValues(double aggregate, double rimed, double fragment, double plate, double dendrite,
            double column) {
        double[] values = new double[TYPE_COUNT];
        values[ShapeCategory.AGGREGATE.ordinal()] = aggregate;
        values[ShapeCategory.RIMED.ordinal()] = rimed;
        values[ShapeCategory.FRAGMENT.ordinal()] = fragment;
        values[ShapeCategory.PLATE.ordinal()] = plate;
        values[ShapeCategory.DENDRITE.ordinal()] = dendrite;
        values[ShapeCategory.COLUMN.ordinal()] = column;
        return values;
    }
}
