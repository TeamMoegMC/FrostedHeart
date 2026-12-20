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
import java.util.HashSet;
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
    public record Profile(int id, double faceConductanceWPerK, double solidFaceConductanceWPerK, MaterialThermalLaw thermalLaw,
            boolean inheritsAirOnPlacement) {
        public Profile(int id, double faceConductanceWPerK, double solidFaceConductanceWPerK, MaterialThermalLaw thermalLaw) {
            this(id, faceConductanceWPerK, solidFaceConductanceWPerK, thermalLaw, false);
        }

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
    private final MaterialThermalLaw[] passiveCoolingLaws;

    private final FaceRules[] faceRules;

    /** Shared by all states of one configured material. Each setting allocates only the six values it uses. */
    private record FaceRules(double[] conductances, double[] solidBoosts) {
        double conductance(int face, double fallback) {
            if (conductances == null) return fallback;
            double value = conductances[face];
            return Double.isNaN(value) ? fallback : value;
        }

        double solidBoost(int face) {
            return solidBoosts == null ? 1 : solidBoosts[face];
        }
    }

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
        this.passiveCoolingLaws = buildPassiveCoolingLaws(this.profiles);
        var configured = new HashSet<>(overrides.keySet());
        configured.addAll(boosts.keySet());
        FaceRules[] rules = null;
        for (int id : configured) {
            var profile = this.profiles[id];
            double[] conductances = null, factors = null;
            for (var face : overrides.getOrDefault(id, Map.of()).entrySet()) {
                double value = face.getValue();
                if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("invalid face conductance: " + value);
                if (value == profile.faceConductanceWPerK() && value == profile.solidFaceConductanceWPerK()) continue;
                if (conductances == null) {
                    conductances = new double[BlockFace.COUNT];
                    Arrays.fill(conductances, Double.NaN);
                }
                conductances[face.getKey().ordinal()] = value;
            }
            for (var face : boosts.getOrDefault(id, Map.of()).entrySet()) {
                double factor = face.getValue();
                if (!Double.isFinite(factor) || factor < 1) throw new IllegalArgumentException("invalid solid contact boost: " + factor);
                if (factor == 1) continue;
                if (factors == null) {
                    factors = new double[BlockFace.COUNT];
                    Arrays.fill(factors, 1);
                }
                factors[face.getKey().ordinal()] = factor;
            }
            if (conductances != null || factors != null) {
                if (rules == null) rules = new FaceRules[this.profiles.length];
                rules[id] = new FaceRules(conductances, factors);
            }
        }
        faceRules = rules;
    }

    private FaceRules rulesFor(int id) {
        return faceRules == null ? null : faceRules[id];
    }

    /** Whether an air passage must resolve its terminal world face to select the surface conductance. */
    public boolean hasDirectionalFaces(int id) {
        var rules = rulesFor(id);
        return rules != null && rules.conductances != null;
    }

    /** Full-face conductance to air on a world-space face, in W/K. */
    public double faceConductance(int body, int face) {
        double fallback = profiles[body].faceConductanceWPerK();
        var rules = rulesFor(body);
        return rules == null ? fallback : rules.conductance(face, fallback);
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
        double a = profiles[first].solidFaceConductanceWPerK(), b = profiles[second].solidFaceConductanceWPerK();
        FaceRules left = rulesFor(first), right = rulesFor(second);
        if (left == null && right == null) return interfaceConductance(area, a, b);

        double leftBoost = 1, rightBoost = 1;
        if (left != null) {
            a = left.conductance(negative + 1, a);
            leftBoost = left.solidBoost(negative + 1);
        }
        if (right != null) {
            b = right.conductance(negative, b);
            rightBoost = right.solidBoost(negative);
        }
        return a == 0 ? 0 : interfaceConductance(area, a, b) * Math.max(leftBoost, rightBoost);
    }

    /** Two opposing solid faces in series, with the same full-face normalization for both sides. */
    private static double interfaceConductance(double area, double a, double b) {
        return area * 2 * a * b / (a + b);
    }

    public Profile profileOrNull(int id) {
        return id > 0 && id < profiles.length ? profiles[id] : null;
    }

    public MaterialThermalLaw passiveCoolingLawOrNull(int id) {
        return id > 0 && id < passiveCoolingLaws.length ? passiveCoolingLaws[id] : null;
    }

    private static MaterialThermalLaw[] buildPassiveCoolingLaws(Profile[] profiles) {
        MaterialThermalLaw[] result = new MaterialThermalLaw[profiles.length];
        for (int i = 1; i < profiles.length; i++) {
            if (profiles[i] != null) {
                result[i] = profiles[i].thermalLaw().withoutCooling();
            }
        }
        return result;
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
