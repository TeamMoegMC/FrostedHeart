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

package com.teammoeg.frostedheart.content.climate.thermal.source.minecraft;

import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockFace;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** Frozen physical defaults used by the Minecraft thermal runtime. */
public final class MinecraftPhysicalSourceProfile {
    private static final double SHARE_TOLERANCE = 1.0e-12D;
    /** Shares the existing heat budget; calibrated with the campfire's effective mean-temperature law. */
    private static final double CAMPFIRE_BODY_SHARE_OF_THERMAL_POWER = 0.375D;

    private final int profileId;
    private final double ratedPowerW;
    private final Port[] ports;
    private final boolean hasAirMixingOutlets;
    private final double radiativePowerShare;
    private final double radiationOffsetX;
    private final double radiationOffsetY;
    private final double radiationOffsetZ;
    private final double radiationDirectionalUpperBound;

    public static final MinecraftPhysicalSourceProfile CAMPFIRE =
            campfire(8_000.0D, 0.2D);

    /** Keeps an upward plume and sends part of the same heat budget to the campfire body. */
    public static MinecraftPhysicalSourceProfile campfire(
            double ratedPowerW,
            double radiationShare
    ) {
        double thermalShare = 1.0D - radiationShare;
        double bodyShare = thermalShare * CAMPFIRE_BODY_SHARE_OF_THERMAL_POWER;
        return new MinecraftPhysicalSourceProfile(
                    1,
                    ratedPowerW,
                    new Port[]{
                            Port.airFace(
                                    0, thermalShare - bodyShare,
                                    0, 1, 0,
                                    BlockFace.NEGATIVE_Y),
                            Port.radiationLoss(1, radiationShare),
                            Port.sourceMaterial(2, bodyShare)
                    },
                    0.5D, 0.75D, 0.5D, 1.0D);
    }

    /** T1 output at multiplier one: four 6,000 W Air targets and 2,000 W radiation. */
    public static final MinecraftPhysicalSourceProfile GENERATOR = generator(2, 6_000.0D);

    /** T2 output at multiplier one: four 8,000 W Air targets and 2,000 W radiation. */
    public static final MinecraftPhysicalSourceProfile GENERATOR_T2 = generator(5, 8_000.0D);

    /** Builds the shared four-direction geometry once, with independently fixed radiation power. */
    private static MinecraftPhysicalSourceProfile generator(int profileId, double airPowerPerOutletW) {
        double radiationPowerW = 2_000.0D;
        double totalPowerW = 4 * airPowerPerOutletW + radiationPowerW;
        double airShare = airPowerPerOutletW / totalPowerW;
        return new MinecraftPhysicalSourceProfile(
                    profileId,
                    totalPowerW,
                    new Port[]{
                            Port.airFace(
                                    0, airShare,
                                    2, 2, 0,
                                    BlockFace.NEGATIVE_X),
                            Port.airFace(
                                    1, airShare,
                                    -2, 2, 0,
                                    BlockFace.POSITIVE_X),
                            Port.airFace(
                                    2, airShare,
                                    0, 2, -2,
                                    BlockFace.POSITIVE_Z),
                            Port.airFace(
                                    3, airShare,
                                    0, 2, 2,
                                    BlockFace.NEGATIVE_Z),
                            Port.radiationLoss(4, radiationPowerW / totalPowerW)
                    },
                    0.5D, 0.5D, 0.5D, 1.0D);
    }

    public static final MinecraftPhysicalSourceProfile FOUNTAIN =
            new MinecraftPhysicalSourceProfile(
                    3,
                    2_000.0D,
                    new Port[]{
                            Port.airFace(
                                    0, 0.9D,
                                    0, 0, 0,
                                    BlockFace.NEGATIVE_Y),
                            Port.radiationLoss(1, 0.1D)
                    },
                    0.5D, 0.5D, 0.5D, 1.0D);

    public static final MinecraftPhysicalSourceProfile RADIATOR =
            new MinecraftPhysicalSourceProfile(
                    4,
                    16_000.0D,
                    new Port[]{
                            Port.airFace(
                                    0, 0.9D,
                                    0, 0, 0,
                                    BlockFace.NEGATIVE_Y),
                            Port.radiationLoss(1, 0.1D)
                    },
                    0.5D, 0.5D, 0.5D, 1.0D);

    /** Cast-iron stove: heat the air above and the iron body, without direct radiation. */
    public static final MinecraftPhysicalSourceProfile STOVE =
            new MinecraftPhysicalSourceProfile(6, 10_000.0D, new Port[]{
                    Port.airFace(0, 0.9D, 0, 1, 0, BlockFace.NEGATIVE_Y),
                    Port.sourceMaterial(1, 0.1D)
            }, 0.5D, 0.875D, 0.5D, 1.0D, false);

    /** Cassette stove: all paid power reaches the upward air outlet; no direct radiation port. */
    public static final MinecraftPhysicalSourceProfile CASSETTE_STOVE =
            new MinecraftPhysicalSourceProfile(7, 2_000.0D, new Port[]{
                    Port.airFace(0, 1.0D, 0, 1, 0, BlockFace.NEGATIVE_Y)
            }, 0.5D, 0.875D, 0.5D, 1.0D);

    /** Identifies profiles whose active interval is renewed by a stove's paid server tick. */
    public static boolean isPaidStoveProfile(int profileId) {
        return profileId == STOVE.profileId() || profileId == CASSETTE_STOVE.profileId();
    }

    /** Vanilla furnace output while its fuel is burning. */
    public static final MinecraftPhysicalSourceProfile FURNACE = selfHeating(8, 1_500.0D);

    /** Self-heating output shared by the three Steam Powered boiler burner tiers. */
    public static final MinecraftPhysicalSourceProfile STEAM_BURNER = selfHeating(9, 3_000.0D);

    /**
     * Pottery kiln while its straw and logs burn: about 300 kJ over the 100 s firing. The fire block on top
     * already radiates to players, so this source only heats the air above and the kiln body.
     */
    public static final MinecraftPhysicalSourceProfile KILN =
            new MinecraftPhysicalSourceProfile(10, 3_000.0D, new Port[]{
                    Port.airFace(0, 0.7D, 0, 1, 0, BlockFace.NEGATIVE_Y),
                    Port.sourceMaterial(1, 0.3D)
            }, 0.5D, 0.5D, 0.5D, 1.0D);

    private static MinecraftPhysicalSourceProfile selfHeating(int profileId, double ratedPowerW) {
        return new MinecraftPhysicalSourceProfile(profileId, ratedPowerW,
                new Port[]{Port.sourceMaterial(0, 1.0D)}, 0.5D, 0.5D, 0.5D, 1.0D);
    }

    public static MinecraftPhysicalSourceProfile byId(int profileId) {
        return switch (profileId) {
            case 1 -> CAMPFIRE;
            case 2 -> GENERATOR;
            case 3 -> FOUNTAIN;
            case 4 -> RADIATOR;
            case 5 -> GENERATOR_T2;
            case 6 -> STOVE;
            case 7 -> CASSETTE_STOVE;
            case 8 -> FURNACE;
            case 9 -> STEAM_BURNER;
            case 10 -> KILN;
            default -> throw new IllegalArgumentException(
                    "unknown Minecraft physical source profile: " + profileId);
        };
    }

    public MinecraftPhysicalSourceProfile(
            int profileId,
            double ratedPowerW,
            Port[] ports,
            double radiationOffsetX,
            double radiationOffsetY,
            double radiationOffsetZ,
            double radiationDirectionalUpperBound
    ) {
        this(profileId, ratedPowerW, ports, radiationOffsetX, radiationOffsetY, radiationOffsetZ,
                radiationDirectionalUpperBound, true);
    }

    /** Defines a source whose air outlets may be excluded from the local mixing boost. */
    private MinecraftPhysicalSourceProfile(
            int profileId,
            double ratedPowerW,
            Port[] ports,
            double radiationOffsetX,
            double radiationOffsetY,
            double radiationOffsetZ,
            double radiationDirectionalUpperBound,
            boolean allowAirMixing
    ) {
        if (profileId < 0) {
            throw new IllegalArgumentException("profileId must be non-negative");
        }
        if (!Double.isFinite(ratedPowerW) || ratedPowerW < 0.0D) {
            throw new IllegalArgumentException("ratedPowerW must be finite and non-negative");
        }
        if (!Double.isFinite(radiationOffsetX)
                || !Double.isFinite(radiationOffsetY)
                || !Double.isFinite(radiationOffsetZ)) {
            throw new IllegalArgumentException("radiation origin offsets must be finite");
        }
        if (!Double.isFinite(radiationDirectionalUpperBound)
                || radiationDirectionalUpperBound <= 0.0D) {
            throw new IllegalArgumentException(
                    "radiationDirectionalUpperBound must be finite and positive");
        }
        ports = Objects.requireNonNull(ports, "ports").clone();
        if (ports.length == 0) {
            throw new IllegalArgumentException("a physical source requires at least one port");
        }
        Set<Integer> portIds = new HashSet<>();
        double share = 0.0D;
        double radiationShare = 0.0D;
        boolean hasAirOutlet = false;
        for (Port port : ports) {
            Objects.requireNonNull(port, "ports contains null");
            if (!portIds.add(port.portId())) {
                throw new IllegalArgumentException("duplicate portId: " + port.portId());
            }
            share += port.powerShare();
            hasAirOutlet |= port.kind() == PortKind.AIR_FACE && port.powerShare() > 0;
            if (port.kind() == PortKind.RADIATION_LOSS) {
                radiationShare += port.powerShare();
            }
        }
        if (!Double.isFinite(share) || Math.abs(share - 1.0D) > SHARE_TOLERANCE) {
            throw new IllegalArgumentException("physical source port shares must sum to one");
        }
        this.profileId = profileId;
        this.ratedPowerW = ratedPowerW;
        this.ports = ports;
        this.hasAirMixingOutlets = allowAirMixing && hasAirOutlet;
        this.radiativePowerShare = radiationShare;
        this.radiationOffsetX = radiationOffsetX;
        this.radiationOffsetY = radiationOffsetY;
        this.radiationOffsetZ = radiationOffsetZ;
        this.radiationDirectionalUpperBound =
                radiationDirectionalUpperBound;
    }

    /** Whether this source defines a positive-power outlet eligible for local air mixing. */
    public boolean hasAirMixingOutlets() { return hasAirMixingOutlets; }

    public int profileId() { return profileId; }
    public double ratedPowerW() { return ratedPowerW; }
    public double radiationOffsetX() { return radiationOffsetX; }
    public double radiationOffsetY() { return radiationOffsetY; }
    public double radiationOffsetZ() { return radiationOffsetZ; }
    public double radiationDirectionalUpperBound() {
        return radiationDirectionalUpperBound;
    }

    /** Safe indexed access for runtime code that must not clone the port table. */
    public int portCount() {
        return ports.length;
    }

    /** Ports are immutable values; returning one element does not expose the array. */
    public Port port(int index) {
        return ports[index];
    }

    public double powerForLevel(double level) {
        if (!Double.isFinite(level) || level < 0.0D) {
            throw new IllegalArgumentException("source level must be finite and non-negative");
        }
        double power = ratedPowerW * level;
        if (!Double.isFinite(power)) {
            throw new ArithmeticException("physical source power exceeded the finite domain");
        }
        return power == 0.0D ? 0.0D : power;
    }

    public double radiativePowerW(double totalPowerW) {
        if (!Double.isFinite(totalPowerW) || totalPowerW < 0.0D) {
            throw new IllegalArgumentException("totalPowerW must be finite and non-negative");
        }
        return totalPowerW * radiativePowerShare;
    }

    /** Power allocated to thermal cells before resolving their availability. */
    public double nonRadiativePowerW(double totalPowerW) {
        return totalPowerW - radiativePowerW(totalPowerW);
    }

    public enum PortKind {
        AIR_FACE,
        RADIATION_LOSS,
        SOURCE_MATERIAL
    }

    public record Port(
            int portId,
            double powerShare,
            PortKind kind,
            int offsetX,
            int offsetY,
            int offsetZ,
            BlockFace targetFace
    ) {
        public Port {
            if (portId < 0) {
                throw new IllegalArgumentException("portId must be non-negative");
            }
            if (!Double.isFinite(powerShare) || powerShare < 0.0D || powerShare > 1.0D) {
                throw new IllegalArgumentException("powerShare must be finite and in [0, 1]");
            }
            Objects.requireNonNull(kind, "kind");
            if ((kind == PortKind.AIR_FACE) != (targetFace != null)) {
                throw new IllegalArgumentException("only AIR_FACE ports carry a target face");
            }
            if (kind != PortKind.AIR_FACE
                    && (offsetX != 0 || offsetY != 0 || offsetZ != 0)) {
                throw new IllegalArgumentException("only AIR_FACE ports carry a world offset");
            }
        }

        public static Port airFace(
                int portId,
                double powerShare,
                int offsetX,
                int offsetY,
                int offsetZ,
                BlockFace targetFace
        ) {
            return new Port(
                    portId, powerShare, PortKind.AIR_FACE,
                    offsetX, offsetY, offsetZ, targetFace);
        }

        /** Delivers heat to the material at the source's own block. */
        public static Port sourceMaterial(int portId, double powerShare) {
            return new Port(portId, powerShare, PortKind.SOURCE_MATERIAL, 0, 0, 0, null);
        }

        public static Port radiationLoss(
                int portId,
                double powerShare
        ) {
            return new Port(
                    portId, powerShare, PortKind.RADIATION_LOSS,
                    0, 0, 0, null);
        }
    }
}
