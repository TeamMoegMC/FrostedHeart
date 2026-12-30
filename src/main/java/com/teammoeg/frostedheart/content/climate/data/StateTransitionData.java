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
package com.teammoeg.frostedheart.content.climate.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.recipe.CodecRecipeSerializer;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockFace;

import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.registries.RegistryObject;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/** Content declares two independent directions; simulation never infers a material's phase family. */
public record StateTransitionData(
        BlockState block,
        boolean allStates,
        double capacityJPerK,
        double offsetJ,
        double conductanceWPerK,
        Edge heating,
        Edge cooling,
        Map<BlockFace, Double> faceConductanceWPerK, Map<BlockFace, Double> solidContactBoost) {
    public StateTransitionData {
        faceConductanceWPerK = Map.copyOf(faceConductanceWPerK);
        solidContactBoost = Map.copyOf(solidContactBoost);
    }

    /** Face-conductance recipes use unit contact boosts unless requested explicitly. */
    public StateTransitionData(BlockState block, boolean allStates, double capacityJPerK, double offsetJ,
            double conductanceWPerK, Edge heating, Edge cooling, Map<BlockFace, Double> faces) {
        this(block, allStates, capacityJPerK, offsetJ, conductanceWPerK, heating, cooling, faces, Map.of());
    }

    /** Existing generated recipes use a single conductance for every face. */
    public StateTransitionData(BlockState block, boolean allStates, double capacityJPerK, double offsetJ,
            double conductanceWPerK, Edge heating, Edge cooling) {
        this(block, allStates, capacityJPerK, offsetJ, conductanceWPerK, heating, cooling, Map.of());
    }

    private static final Codec<Map<BlockFace, Double>> FACES = Codec.unboundedMap(
            StringRepresentable.fromEnum(BlockFace::values), Codec.doubleRange(0.0, Double.MAX_VALUE));
    private static final Codec<Map<BlockFace, Double>> CONTACT_BOOST = Codec.unboundedMap(
            StringRepresentable.fromEnum(BlockFace::values), Codec.doubleRange(1.0, Double.MAX_VALUE));
    public static final Codec<StateTransitionData> CODEC =
            RecordCodecBuilder.create(
                    instance ->
                            instance.group(
                                            BlockState.CODEC
                                                    .fieldOf("block")
                                                    .forGetter(StateTransitionData::block),
                                            Codec.BOOL
                                                    .optionalFieldOf("all_states", false)
                                                    .forGetter(StateTransitionData::allStates),
                                            Codec.DOUBLE
                                                    .optionalFieldOf("capacity_j_per_k", Double.NaN)
                                                    .forGetter(StateTransitionData::capacityJPerK),
                                            Codec.DOUBLE
                                                    .optionalFieldOf("enthalpy_offset_j", 0.0)
                                                    .forGetter(StateTransitionData::offsetJ),
                                            Codec.DOUBLE
                                                    .optionalFieldOf(
                                                            "conductance_w_per_k", Double.NaN)
                                                    .forGetter(
                                                            StateTransitionData::conductanceWPerK),
                                            Edge.CODEC
                                                    .optionalFieldOf("heating")
                                                    .forGetter(
                                                            data ->
                                                                    Optional.ofNullable(
                                                                            data.heating)),
                                            Edge.CODEC
                                                    .optionalFieldOf("cooling")
                                                    .forGetter(
                                                            data ->
                                                                    Optional.ofNullable(
                                                                            data.cooling)),
                                            FACES.optionalFieldOf("face_conductance_w_per_k", Map.of())
                                                    .forGetter(StateTransitionData::faceConductanceWPerK),
                                            CONTACT_BOOST.optionalFieldOf("solid_contact_boost", Map.of())
                                                    .forGetter(StateTransitionData::solidContactBoost))
                                    .apply(
                                            instance,
                                            (block,
                                                    all,
                                                    capacity,
                                                    offset,
                                                    conductance,
                                                    hot,
                                                    cold, faces, boost) ->
                                                    new StateTransitionData(
                                                            block,
                                                            all,
                                                            capacity,
                                                            offset,
                                                            conductance,
                                                            hot.orElse(null),
                                                            cold.orElse(null), faces, boost)));

    public enum Effect implements StringRepresentable {
        NONE,
        MELTING,
        SUBLIMATION,
        FREEZING,
        EVAPORATION,
        CONDENSATION,
        DEPOSITION;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Edge(
            BlockState target,
            double temperatureC,
            double latentHeatJ,
            WorldConditions worldConditions,
            Effect effect) {
        public static final Codec<Edge> CODEC =
                RecordCodecBuilder.create(
                        instance ->
                                instance.group(
                                                BlockState.CODEC
                                                        .fieldOf("target")
                                                        .forGetter(Edge::target),
                                                Codec.DOUBLE
                                                        .fieldOf("temperature_c")
                                                        .forGetter(Edge::temperatureC),
                                                Codec.DOUBLE
                                                        .optionalFieldOf("latent_heat_j", 38_000.0)
                                                        .forGetter(Edge::latentHeatJ),
                                                WorldConditions.CODEC
                                                        .optionalFieldOf(
                                                                "world_conditions",
                                                                WorldConditions.NONE)
                                                        .forGetter(Edge::worldConditions),
                                                StringRepresentable.fromEnum(Effect::values)
                                                        .optionalFieldOf("effect", Effect.NONE)
                                                        .forGetter(Edge::effect))
                                        .apply(instance, Edge::new));
    }

    /** Shared world constraints; fluidBoundary selects where untracked natural transitions start. */
    public record WorldConditions(
            int minYExclusive, TagKey<Fluid> fluidBoundary, TagKey<Biome> excludedBiome) {
        public static final WorldConditions NONE =
                new WorldConditions(Integer.MIN_VALUE, null, null);
        public static final Codec<WorldConditions> CODEC =
                RecordCodecBuilder.create(
                        instance ->
                                instance.group(
                                                Codec.INT
                                                        .optionalFieldOf(
                                                                "min_y_exclusive",
                                                                Integer.MIN_VALUE)
                                                        .forGetter(WorldConditions::minYExclusive),
                                                TagKey.codec(Registries.FLUID)
                                                        .optionalFieldOf("fluid_boundary_tag")
                                                        .forGetter(
                                                                rules ->
                                                                        Optional.ofNullable(
                                                                                rules.fluidBoundary)),
                                                TagKey.codec(Registries.BIOME)
                                                        .optionalFieldOf("excluded_biome_tag")
                                                        .forGetter(
                                                                rules ->
                                                                        Optional.ofNullable(
                                                                                rules.excludedBiome)))
                                        .apply(
                                                instance,
                                                (minY, fluid, biome) ->
                                                        new WorldConditions(
                                                                minY,
                                                                fluid.orElse(null),
                                                                biome.orElse(null))));
    }

    public static RegistryObject<CodecRecipeSerializer<StateTransitionData>> TYPE;
    private static Map<BlockState, StateTransitionData> cache = Map.of();

    public boolean hasTransitions() {
        return heating != null || cooling != null;
    }

    /** Water uses the chunk surface sample; a phase law must not make entire oceans randomly tick. */
    public boolean hasRandomTransitions() {
        return hasTransitions() && !block.is(Blocks.WATER);
    }

    public static StateTransitionData getData(BlockState state) {
        return cache.get(state);
    }

    private Stream<BlockState> states() {
        return allStates
                ? block.getBlock().getStateDefinition().getPossibleStates().stream()
                : Stream.of(block);
    }

    public static void updateCache(RecipeManager manager) {
        var definitions =
                TYPE.get()
                        .filterRecipes(manager.getRecipes())
                        .sorted(Comparator.comparing(recipe -> recipe.getId().toString()))
                        .map(recipe -> recipe.getData())
                        .toList();
        Map<BlockState, StateTransitionData> next = new HashMap<>();
        // Exact state definitions override broad declarations, independently of recipe iteration
        // order.
        for (boolean broad : new boolean[] {true, false}) {
            for (var data : definitions) {
                if (data.allStates == broad) data.states().forEach(state -> next.put(state, data));
            }
        }
        cache = Map.copyOf(next);
    }

    public FinishedRecipe toFinished(ResourceLocation name) {
        return TYPE.get().toFinished(name, this);
    }
}
