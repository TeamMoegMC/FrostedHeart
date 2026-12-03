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

package com.teammoeg.frostedheart.content.climate.thermal.mesh;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable material energy laws and full-face conductances. Entries use
 * dense IDs in list order, starting at one; zero is the reserved "no material
 * boundary" value carried by geometry-only signatures.
 */
public final class MaterialBoundaryRegistry {
    /** Full-face defaults for air and solid neighbours, in W/K, and the material energy law. */
    public record Profile(int id, double faceConductanceWPerK, double solidFaceConductanceWPerK, MaterialThermalLaw thermalLaw) {
        public Profile(int id, double faceConductanceWPerK, MaterialThermalLaw thermalLaw) {
            this(id, faceConductanceWPerK, faceConductanceWPerK, thermalLaw);
        }

        public Profile {
            requirePositiveId("material profile", id);
            requirePositiveFinite("faceConductanceWPerK", faceConductanceWPerK);
            requirePositiveFinite("solidFaceConductanceWPerK", solidFaceConductanceWPerK);
            Objects.requireNonNull(thermalLaw, "thermalLaw");
        }
    }

    private final Profile[] profiles;

    private final double[][] directional;
    private final double[][] solidBoosts;

    public MaterialBoundaryRegistry(List<Profile> profiles) {
        this(profiles, Map.of());
    }

    /** Sparse by material: only profiles that change a face own a row of six world-space conductances. */
    public MaterialBoundaryRegistry(List<Profile> profiles, Map<Integer, Map<BlockFace, Double>> overrides) {
        this(profiles, overrides, Map.of());
    }

    /** Compiles sparse full-face values and dimensionless boosts for contacting solids. */
    public MaterialBoundaryRegistry(List<Profile> profiles, Map<Integer, Map<BlockFace, Double>> overrides,
            Map<Integer, Map<BlockFace, Double>> boosts) {
        this.profiles = indexProfiles(profiles);
        double[][] table = null;
        for (var entry : overrides.entrySet()) {
            int id = entry.getKey();
            double scalar = this.profiles[id].faceConductanceWPerK();
            for (var face : entry.getValue().entrySet()) {
                double value = face.getValue();
                if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("invalid face conductance: " + value);
                if (value == scalar && value == this.profiles[id].solidFaceConductanceWPerK()) continue;
                if (table == null) table = new double[this.profiles.length][];
                if (table[id] == null) {
                    table[id] = new double[BlockFace.COUNT];
                    Arrays.fill(table[id], Double.NaN);
                }
                table[id][face.getKey().ordinal()] = value;
            }
        }
        directional = table;
        solidBoosts = boosts.isEmpty() ? null : new double[this.profiles.length][];
        boosts.forEach((id, faces) -> {
            double[] factors = new double[BlockFace.COUNT];
            Arrays.fill(factors, 1);
            faces.forEach((face, factor) -> {
                if (!Double.isFinite(factor) || factor < 1) throw new IllegalArgumentException("invalid solid contact boost: " + factor);
                factors[face.ordinal()] = factor;
            });
            solidBoosts[id] = factors;
        });
    }

    public boolean hasDirectionalFaces(int id) { return directional != null && directional[id] != null; }

    /** Full-face conductance to air on a world-space face, in W/K. */
    public double faceConductance(int body, int face) {
        return resolveFace(body, face, profiles[body].faceConductanceWPerK());
    }

    private double resolveFace(int body, int face, double fallback) {
        if (hasDirectionalFaces(body)) {
            double override = directional[body][face];
            if (!Double.isNaN(override)) return override;
        }
        return fallback;
    }

    /** Direct exchange between adjacent cells uses a whole face. Zero denotes an air profile. */
    public double fullFaceConductance(int first, int second, int axis) {
        return contactConductance(first, second, 1.0, axis);
    }

    /** First body is at the lower world coordinate on the supplied axis, second at the higher. Zero denotes air. */
    public double contactConductance(int first, int second, double area, int axis) {
        int negative = axis * 2;
        if (first == 0) return faceConductance(second, negative);
        if (second == 0) return faceConductance(first, negative + 1);
        double a = resolveFace(first, negative + 1, profiles[first].solidFaceConductanceWPerK());
        if (a == 0) return 0;
        double b = resolveFace(second, negative, profiles[second].solidFaceConductanceWPerK());
        double conductance = area * 2 * a * b / (a + b);
        if (solidBoosts == null) return conductance;
        double[] firstBoost = solidBoosts[first], secondBoost = solidBoosts[second];
        if (firstBoost == null && secondBoost == null) return conductance;
        // Each interface uses the strongest of its two facing features exactly once.
        return conductance * Math.max(firstBoost == null ? 1 : firstBoost[negative + 1],
                secondBoost == null ? 1 : secondBoost[negative]);
    }

    public Profile profileOrNull(int id) {
        return id > 0 && id < profiles.length ? profiles[id] : null;
    }

    private static Profile[] indexProfiles(List<Profile> values) {
        Profile[] indexed = new Profile[values.size() + 1];
        int expectedId = 1;
        for (Profile profile : values) {
            Objects.requireNonNull(profile, "profiles contains null");
            if (profile.id() != expectedId) {
                throw new IllegalArgumentException(
                        "material profile ID must be dense and ordered: expected "
                                + expectedId + ", got " + profile.id());
            }
            indexed[expectedId++] = profile;
        }
        return indexed;
    }

    private static void requirePositiveId(String name, int value) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " ID must be positive; zero means none");
        }
    }

    private static void requirePositiveFinite(String name, double value) {
        requireFinite(name, value);
        if (value <= 0.0D) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }

    private static void requireFinite(String name, double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite");
        }
    }
}
