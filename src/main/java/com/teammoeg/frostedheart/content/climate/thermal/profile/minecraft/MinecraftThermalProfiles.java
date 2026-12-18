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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.reference.FHTags;
import com.teammoeg.frostedheart.content.climate.data.StateTransitionData;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockFace;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialBoundaryRegistry;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.profile.ResolvedThermalSignature;
import com.teammoeg.frostedheart.content.climate.thermal.profile.ThermalSignatureTable;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.GameplayMaterial.Trait;
import com.teammoeg.frostedheart.content.climate.thermal.radiation.minecraft.MinecraftRadiationOcclusion;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.BlockStatePhysicalSource;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Server-wide immutable gameplay resolver/material cut. */
public final class MinecraftThermalProfiles {
    public static final int TOPOLOGY_MUTATION = 1;
    public static final int OCCLUSION_MUTATION = 1 << 3;
    private static final double STEFAN_BOLTZMANN_W_PER_M2_K4 = 5.670_374_419e-8D;
    private static volatile Snapshot snapshot;
    private static volatile int profileEpoch;
    /** A full rock face has 10 W/K of solid conductance for a base value of 1.4 W/K. */
    private static final double SOLID_CONTACT_SCALE = 10.0D / 1.4D;
    private static final double WATER_CAPACITY_J_PER_K = 6_600;
    // An effective reference amount, not a volume inferred from ventilation.
    private static final double WATERLOGGED_CAPACITY_J_PER_K = WATER_CAPACITY_J_PER_K / 4;

    private MinecraftThermalProfiles() {}

    public static synchronized Snapshot prepare() {
        if (snapshot != null) {
            return snapshot;
        }
        FHConfig.Common.ThermalRuntime config = FHConfig.COMMON.THERMAL_RUNTIME;
        boolean staticRadiationEnabled = config.enableStaticBlockRadiation.get();
        Tuning tuning =
                new Tuning(
                        config.airHeatCapacityJPerBlockK.get(),
                        config.airMixingWPerBlockK.get(),
                        config.farFieldConductanceWPerK.get(),
                        config.dormantTemperatureHalfLifeSeconds.get(),
                        MinecraftPhysicalSourceProfile.campfire(
                                config.campfirePowerW.get(), config.campfireRadiationShare.get()),
                        config.enableHeatSourceAirMixing.get());
        // Profile IDs follow the full registry-name string order. Build each sort key once.
        List<Block> blocks = ForgeRegistries.BLOCKS.getValues().stream()
                .map(block -> Map.entry(String.valueOf(ForgeRegistries.BLOCKS.getKey(block)), block))
                .sorted(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue)
                .toList();
        Map<BodyKey, Integer> bodyIds = new LinkedHashMap<>();
        List<MaterialBoundaryRegistry.Profile> profiles = new ArrayList<>();
        Map<Integer, Map<BlockFace, Double>> directional = new LinkedHashMap<>();
        Map<Integer, Map<BlockFace, Double>> solidBoosts = new LinkedHashMap<>();
        List<StateTransitionData.Edge> heatingData = new ArrayList<>(),
                coolingData = new ArrayList<>();
        heatingData.add(null);
        coolingData.add(null);
        var materials = GameplayMaterial.register(blocks);
        var defaults = new StateDefaults();
        var lawCompiler = new MinecraftMaterialLawCompiler(blocks, materials, defaults::capacity);
        ThermalSignatureTable.Builder signatures = ThermalSignatureTable.builder();
        MinecraftStateThermalTable.Builder states =
                MinecraftStateThermalTable.builder(
                        Block.BLOCK_STATE_REGISTRY.size(), staticRadiationEnabled);
        int fireRadiationProfile =
                states.addRadiationProfile(
                        MinecraftStateThermalTable.RADIATION_FIXED, config.fireRadiantPowerW.get());
        double lavaSurfacePowerWPerM2 = lavaSurfacePowerWPerM2(config);
        int lavaRadiationProfile =
                states.addRadiationProfile(
                        MinecraftStateThermalTable.RADIATION_LAVA_SURFACE, lavaSurfacePowerWPerM2);
        int staticStates = 0;
        int transitionStates = 0;

        for (Block block : blocks) {
            var material = materials.getOrDefault(block, GameplayMaterial.GENERIC_SOLID);
            boolean fullContact = material.has(Trait.FULL_CONTACT);
            boolean inheritsAir = material.has(Trait.INHERIT_AIR);
            boolean staticRadiation = staticRadiationEnabled && !material.has(Trait.NO_STATIC_FIRE);
            boolean fireRadiator = staticRadiation && FHTags.Blocks.STATIC_FIRE_RADIATORS.matches(block);
            boolean physical = material.capacityJPerK > 0 && !material.has(Trait.REFERENCE_ONLY);
            int blockId = BuiltInRegistries.BLOCK.getId(block);
            int ventilationOverride = StateStaticThermalResolver.ventilationOverride(block, material.ventilationOverride);
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                int stateId = Block.BLOCK_STATE_REGISTRY.getId(state);
                int ventilation = StateStaticThermalResolver.ventilation(state, ventilationOverride);
                int profileId = 0;
                var data = physical ? StateTransitionData.getData(state) : null;
                MaterialThermalLaw law = physical ? lawCompiler.compile(state, data) : null;
                if (law != null) {
                    boolean phase = law.heating() != null || law.cooling() != null;
                    double conductance = material.airBase;
                    double solidBase = material.solidBase;
                    if (data != null && Double.isFinite(data.conductanceWPerK())) {
                        conductance = data.conductanceWPerK();
                        solidBase = conductance;
                    }
                    double solidConductance = solidBase * SOLID_CONTACT_SCALE;
                    var heating = data == null ? null : data.heating();
                    var cooling = data == null ? null : data.cooling();
                    Map<BlockFace, Double> faces = data == null ? Map.of() : data.faceConductanceWPerK();
                    Map<BlockFace, Double> boost = data == null ? Map.of() : data.solidContactBoost();
                    BodyKey key = new BodyKey(conductance, solidConductance, law, heating, cooling, faces, boost, inheritsAir);
                    Integer existing = bodyIds.get(key);
                    if (existing == null) {
                        existing = profiles.size() + 1;
                        bodyIds.put(key, existing);
                        if (!faces.isEmpty()) directional.put(existing, faces);
                        if (!boost.isEmpty()) solidBoosts.put(existing, boost);
                        profiles.add(
                                new MaterialBoundaryRegistry.Profile(existing, conductance, solidConductance, law, inheritsAir));
                        heatingData.add(heating);
                        coolingData.add(cooling);
                    }
                    profileId = existing;
                    if (phase) transitionStates++;
                    else staticStates++;
                }
                int faces = profileId == 0 ? 0 : fullContact ? 0x3f : defaults.shapes.contactFaces(state, ventilation);
                int octants = defaults.octants(state, stateId);
                int patches = octants < 0 ? ResolvedThermalSignature.patchesForFullFaces(faces)
                        : ResolvedThermalSignature.patchesForOctants(octants);
                int signatureId =
                        signatures.intern(
                                new ResolvedThermalSignature(
                                        ventilation,
                                        profileId,
                                        profileId == 0 ? -1 : stateId,
                                        faces,
                                        // Unobstructed space without a material body exchanges heat as air (e.g. fire).
                                        state.isAir() || profileId == 0 && ventilation == 100,
                                        profileId == 0 ? -1 : blockId, patches));
                int radiationProfileId = 0;
                if (staticRadiation) {
                    if (state.getFluidState().is(FluidTags.LAVA)) {
                        radiationProfileId = lavaRadiationProfile;
                    } else if (fireRadiator
                            && BlockStatePhysicalSource.forMachineState(state) == null) {
                        radiationProfileId = fireRadiationProfile;
                    }
                }
                states.put(
                        state,
                        signatureId,
                        radiationProfileId,
                        MinecraftRadiationOcclusion.blocksRadiation(state));
            }
        }
        snapshot =
                new Snapshot(
                        signatures.build(),
                        states.build(),
                        new MaterialBoundaryRegistry(profiles, directional, solidBoosts),
                        tuning,
                        heatingData.toArray(StateTransitionData.Edge[]::new),
                        coolingData.toArray(StateTransitionData.Edge[]::new));
        FHMain.LOGGER.info(
                "Compiled {} static material states, {} phase states, " + "{} material profiles",
                staticStates,
                transitionStates,
                profiles.size());
        return snapshot;
    }

    public static double dormantTemperatureHalfLifeSeconds() {
        Snapshot current = snapshot;
        return (current == null ? prepare() : current).tuning().dormantTemperatureHalfLifeSeconds();
    }

    public static synchronized void invalidate() {
        snapshot = null;
        profileEpoch++;
    }

    public static int profileEpoch() {
        return profileEpoch;
    }

    private static double lavaSurfacePowerWPerM2(FHConfig.Common.ThermalRuntime config) {
        double lavaK = config.lavaRadiationTemperatureC.get() + 273.15D;
        double referenceK = config.radiationReferenceTemperatureC.get() + 273.15D;
        return Math.max(
                0.0D,
                config.effectiveLavaEmissivity.get()
                        * STEFAN_BOLTZMANN_W_PER_M2_K4
                        * (Math.pow(lavaK, 4.0D) - Math.pow(referenceK, 4.0D)));
    }

    public static MaterialThermalLaw materialLaw(BlockState state) {
        Snapshot current = snapshot;
        if (current == null) current = prepare();
        var profile =
                current.materials.profileOrNull(
                        current.signatures.materialProfileId(current.states.signatureId(state)));
        return profile == null ? null : profile.thermalLaw();
    }

    /** Share shape samples between energy references and contact compilation during this build. */
    private static final class StateDefaults {
        private final short[] occupiedOctants = new short[Block.BLOCK_STATE_REGISTRY.size()];
        private final StateStaticThermalResolver shapes = new StateStaticThermalResolver();

        // The resolver returns -1 or a nonempty mask. Zero marks an unsampled state.
        int octants(BlockState state, int id) {
            if (id < 0 || id >= occupiedOctants.length) return shapes.occupiedOctants(state);
            if (occupiedOctants[id] == 0) occupiedOctants[id] = (short) shapes.occupiedOctants(state);
            return occupiedOctants[id];
        }

        double capacity(BlockState state, GameplayMaterial material) {
            if (state.isAir() || material.capacityJPerK == 0) return 0;
            if (state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
                return WATER_CAPACITY_J_PER_K * state.getFluidState().getAmount() / 8.0;
            }
            int octants = octants(state, Block.BLOCK_STATE_REGISTRY.getId(state));
            double volume = octants < 0 ? 1 : Integer.bitCount(octants) / 8.0;
            return material.capacityJPerK * volume
                    + (state.getFluidState().is(FluidTags.WATER) ? WATERLOGGED_CAPACITY_J_PER_K : 0);
        }
    }

    public record Snapshot(
            ThermalSignatureTable signatures,
            MinecraftStateThermalTable states,
            MaterialBoundaryRegistry materials,
            Tuning tuning,
            StateTransitionData.Edge[] heatingData,
            StateTransitionData.Edge[] coolingData) {
        public StateTransitionData.Edge transitionData(int profileId, boolean heating) {
            return (heating ? heatingData : coolingData)[profileId];
        }
    }

    public record Tuning(
            double airHeatCapacityJPerBlockK,
            double airMixingWPerBlockK,
            double farFieldConductanceWPerK,
            double dormantTemperatureHalfLifeSeconds,
            MinecraftPhysicalSourceProfile campfire,
            boolean enableHeatSourceAirMixing) {}

    private record BodyKey(
            double conductance, double solidConductance,
            MaterialThermalLaw law,
            StateTransitionData.Edge heating,
            StateTransitionData.Edge cooling, Map<BlockFace, Double> faces, Map<BlockFace, Double> solidBoosts,
            boolean inheritsAirOnPlacement) {}
}
