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
package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input;

import static com.teammoeg.frostedheart.content.climate.WorldTemperature.BlockTemperatureUse.SURROUNDINGS;

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.block.IcicleBlock;
import com.teammoeg.frostedheart.content.climate.data.StateTransitionData;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialBoundaryRegistry;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.PagePublication;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.ThermalPageHandle;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MinecraftThermalChunkAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.query.QueryPublication;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftGameplayFields;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.message.ResolvedGeometryBatch.MaterialChanges;
import com.teammoeg.frostedheart.content.climate.thermal.solver.PhaseTransitionRuntime;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayDeque;

/** Main-thread application and acknowledgement of worker phase requests. */
public final class MinecraftPhaseController {
    // Phase readers run on the main thread and finish reading before modifying the world.
    private static final MaterialSample MATERIAL_SAMPLE = new MaterialSample();

    public enum PhaseAttempt {
        GAMEPLAY,
        DEFERRED,
        CHANGED
    }

    public static final class Mutation {
        private final long position, tick;
        private final byte cause;
        private final BlockState before, target;
        private final double energyJ;
        private boolean superseded;

        public Mutation(
                long position,
                byte cause,
                BlockState before,
                BlockState target,
                double energyJ,
                long tick) {
            this.position = position;
            this.cause = cause;
            this.before = before;
            this.target = target;
            this.energyJ = energyJ;
            this.tick = tick;
        }

        public double energyJ() {
            return energyJ;
        }

        public long tick() {
            return tick;
        }
    }

    private static final ThreadLocal<Mutation> APPLYING = new ThreadLocal<>();

    /** Main-thread random updates share the same ownership and phase rules as worker commits. */
    public static PhaseAttempt tryAtRandomTick(
            ServerLevel level, LevelChunk chunk, BlockPos position, BlockState state) {
        if (chunk == null || level.isOutsideBuildHeight(position)) return PhaseAttempt.DEFERRED;
        int sectionY = position.getY() >> 4;
        int block =
                (position.getX() & 15) | (position.getZ() & 15) << 4 | (position.getY() & 15) << 8;
        var profiles = MinecraftThermalProfiles.prepare();
        int signature = profiles.states().signatureId(state);
        int profileId = profiles.signatures().materialProfileId(signature);
        var profile = profiles.materials().profileOrNull(profileId);
        if (profile == null) {
            return state == Blocks.LAVA.defaultBlockState()
                    ? tryCoolLava(level, position, state) : PhaseAttempt.GAMEPLAY;
        }
        var law = profile.thermalLaw();
        if (law.heating() == null && law.cooling() == null) return PhaseAttempt.GAMEPLAY;
        var section = chunk.getSection(chunk.getSectionIndex(position.getY()));
        var owner =
                ((MinecraftThermalSectionAttachment) (Object) section)
                        .frostedheart$getThermalInputOwner();
        if (owner != null && owner.ownsMaterialPosition(block)) {
            if (law.heating() != null
                    && MinecraftGameplayFields.guaranteedFloor(level, position)
                            >= law.heating().transitionTemperatureC())
                MinecraftThermalInput.requestGameplayPhase(
                        level, position, state, MaterialThermalLaw.HEATING);
            return PhaseAttempt.DEFERRED;
        }
        var stored =
                ((MinecraftThermalChunkAttachment) (Object) chunk)
                        .frostedheart$getDormantThermalState();
        var sample = MATERIAL_SAMPLE;
        sample.clear();
        var read =
                stored == null
                        ? DormantChunkThermalState.MaterialRead.MISSING
                        : stored.readMaterial(
                                sectionY, block, Block.BLOCK_STATE_REGISTRY.getId(state), sample);
        if (read == DormantChunkThermalState.MaterialRead.MISSING) {
            double temperature = (float) WorldTemperature.getTempAtBlock(level, position, SURROUNDINGS);
            var edge =
                    law.heating() != null && temperature >= law.heating().transitionTemperatureC()
                            ? law.heating()
                            : law.cooling() != null
                                            && temperature <= law.cooling().transitionTemperatureC()
                                    ? law.cooling()
                                    : null;
            if (edge == null) return PhaseAttempt.GAMEPLAY;
            var definition = profiles.transitionData(profileId, edge.heating());
            if (!canTransition(level, position, state, edge, definition, true))
                return PhaseAttempt.GAMEPLAY;
            byte branch = law.initialBranch(temperature);
            double energy = law.enthalpyAtTemperature(temperature);
            boolean forcedHeat = edge.heating() && MinecraftGameplayFields.guaranteedFloor(level, position)
                    >= edge.transitionTemperatureC();
            if (!forcedHeat && !edge.complete(energy)) {
                if (energy != edge.sourceEnthalpyJ())
                    MinecraftThermalInput.startDormantPhase(chunk, position, state, law, energy, branch, level.getGameTime());
                return PhaseAttempt.DEFERRED;
            }
            boolean changed =
                    IcicleBlock.isIcicle(state) && edge.heating()
                            ? meltIcicle(level, position)
                            : setMaterialBlock(
                                    level,
                                    position,
                                    state,
                                    definition.target(),
                                    MaterialChanges.GAMEPLAY_TRANSITION);
            if (changed) playEffect(level, position, definition.effect());
            return changed ? PhaseAttempt.CHANGED : PhaseAttempt.GAMEPLAY;
        }
        if (read == DormantChunkThermalState.MaterialRead.MISMATCH) return PhaseAttempt.DEFERRED;
        stored.projectMaterial(level, position, law, sample, NEIGHBOR.get());
        double energy = sample.enthalpyJ();
        var edge = law.transition(sample.branch());
        if (law.heating() != null
                && MinecraftGameplayFields.guaranteedFloor(level, position)
                        >= law.heating().transitionTemperatureC()) {
            edge = law.heating();
            energy = Math.max(energy, edge.targetEnthalpyJ());
        }
        if (edge == null || !edge.complete(energy)) return PhaseAttempt.DEFERRED;
        return applyDormantTransition(level, position, state, edge, energy, level.getGameTime())
                ? PhaseAttempt.CHANGED
                : PhaseAttempt.DEFERRED;
    }

    /** Chance per sampled source, linearly interpolated at 20°C intervals below freezing. */
    private static final double[] LAVA_COOLING_CHANCE = {0, .02, .05, .10, .20, .30};

    /** Ambient cooling is independent of solver residency and does not transfer heat to basalt. */
    private static PhaseAttempt tryCoolLava(ServerLevel level, BlockPos position, BlockState state) {
        var data = StateTransitionData.getData(state);
        var edge = data == null ? null : data.cooling();
        if (edge == null || !worldAllowsTransition(level, position, state, edge.worldConditions(), true))
            return PhaseAttempt.GAMEPLAY;
        double temperature = WorldTemperature.getTempAtBlock(level, position, SURROUNDINGS);
        double chance = lavaCoolingChance(temperature);
        if (chance == 0 || level.random.nextDouble() >= chance || !level.setBlockAndUpdate(position, edge.target()))
            return PhaseAttempt.GAMEPLAY;
        playEffect(level, position, edge.effect());
        return PhaseAttempt.CHANGED;
    }

    /** Probability that one eligible source turns to basalt at the sampled air temperature in °C. */
    public static double lavaCoolingChance(double temperatureC) {
        if (!(temperatureC < 0)) return 0;
        double band = -temperatureC / 20;
        int lower = (int) band;
        int last = LAVA_COOLING_CHANCE.length - 1;
        if (lower >= last) return LAVA_COOLING_CHANCE[last];
        double start = LAVA_COOLING_CHANCE[lower];
        return start + (band - lower) * (LAVA_COOLING_CHANCE[lower + 1] - start);
    }

    public static byte materialChangeCause(
            BlockState before, BlockState after, int x, int y, int z) {
        Mutation mutation = APPLYING.get();
        if (mutation != null && mutation.position == BlockPos.asLong(x, y, z)) {
            if (!mutation.superseded && mutation.before == before && mutation.target == after)
                return mutation.cause;
            mutation.superseded = true;
        }
        if (before.getBlock() != after.getBlock()) return MaterialChanges.REPLACE;
        return before.getFluidState() != after.getFluidState() ? MaterialChanges.MASS_CHANGE : 0;
    }

    /** Only the world result differs; energy migration and persistence stay generic. */
    private static boolean meltIcicle(ServerLevel level, BlockPos position) {
        if (!IcicleBlock.meltTip(level, position)) return false;
        BlockState remaining = level.getBlockState(position);
        return !IcicleBlock.isIcicle(remaining)
                || setMaterialBlock(level, position, remaining, remaining.cycle(IcicleBlock.MELT_CYCLE),
                        MaterialChanges.GAMEPLAY_TRANSITION);
    }

    private static boolean setMaterialBlock(
            ServerLevel level,
            BlockPos position,
            BlockState before,
            BlockState target,
            byte cause) {
        return setMaterialBlock(
                level,
                position,
                target,
                new Mutation(position.asLong(), cause, before, target, Double.NaN, 0));
    }

    private static boolean setMaterialBlock(
            ServerLevel level, BlockPos position, BlockState target, Mutation mutation) {
        Mutation previous = APPLYING.get();
        APPLYING.set(mutation);
        try {
            boolean changed = level.setBlockAndUpdate(position, target);
            if (previous != null
                    && previous.position == mutation.position
                    && (changed || mutation.superseded)) previous.superseded = true;
            return changed;
        } finally {
            if (previous == null) APPLYING.remove();
            else APPLYING.set(previous);
        }
    }

    /** Valid only during the actual matching chunk mutation, before neighbor callbacks run. */
    public static Mutation dormantTransition(
            BlockPos position, BlockState before, BlockState target) {
        Mutation mutation = APPLYING.get();
        return mutation != null
                        && !mutation.superseded
                        && Double.isFinite(mutation.energyJ)
                        && mutation.position == position.asLong()
                        && mutation.before == before
                        && mutation.target == target
                ? mutation
                : null;
    }

    public static boolean applyDormantTransition(
            ServerLevel level,
            BlockPos position,
            BlockState state,
            MaterialThermalLaw.Transition edge,
            double energyJ,
            long tick) {
        if (!edge.complete(energyJ)) return false;
        var profiles = MinecraftThermalProfiles.prepare();
        int profileId =
                profiles.signatures().materialProfileId(profiles.states().signatureId(state));
        if (!canTransition(
                level, position, state, edge, profiles.transitionData(profileId, edge.heating()), false))
            return false;
        if (IcicleBlock.isIcicle(state) && edge.heating()) return meltIcicle(level, position);
        BlockState target =
                net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY.byId(
                        edge.targetStateId());
        return target != null
                && setMaterialBlock(
                        level,
                        position,
                        target,
                        new Mutation(
                                position.asLong(),
                                MaterialChanges.THERMAL_TRANSITION,
                                state,
                                target,
                                energyJ,
                                tick));
    }

    private enum Outcome {
        APPLIED,
        REJECTED,
        RETRY
    }

    private final ServerLevel level;
    private final MinecraftPageManager pages;
    private final MinecraftThermalProfiles.Snapshot profiles;
    private DimensionInputAccumulator accumulator;
    private final int maximumPerTick;
    private final ArrayDeque<PhaseTransitionRuntime.Request> pending = new ArrayDeque<>();
    private static final ThreadLocal<BlockPos.MutableBlockPos> NEIGHBOR =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    public MinecraftPhaseController(
            ServerLevel level,
            MinecraftPageManager pages,
            MinecraftThermalProfiles.Snapshot profiles,
            DimensionInputAccumulator accumulator,
            int maximumPerTick) {
        if (maximumPerTick <= 0) {
            throw new IllegalArgumentException("phase mutation limit must be positive");
        }
        this.level = level;
        this.pages = pages;
        this.profiles = profiles;
        this.accumulator = accumulator;
        this.maximumPerTick = maximumPerTick;
    }

    public void accept(PhaseTransitionRuntime.Request[] requests) {
        for (PhaseTransitionRuntime.Request request : requests) {
            pending.addLast(request);
        }
    }

    public void replaceAccumulator(DimensionInputAccumulator next) {
        accumulator = next;
        pending.clear();
    }

    /** The caller supplies this generation's publication; no worker reference is cached here. */
    public void tick(QueryPublication publication) {
        int remaining = maximumPerTick;
        while (remaining-- > 0 && !pending.isEmpty()) {
            PhaseTransitionRuntime.Request request = pending.removeFirst();
            accumulator.acknowledgePhase(
                    request,
                    switch (apply(request, publication)) {
                        case APPLIED -> PhaseTransitionRuntime.AckOutcome.APPLIED;
                        case REJECTED -> PhaseTransitionRuntime.AckOutcome.REJECTED;
                        case RETRY -> PhaseTransitionRuntime.AckOutcome.RETRY;
                    });
        }
    }

    private Outcome apply(PhaseTransitionRuntime.Request request, QueryPublication publication) {
        BlockPos position = new BlockPos(request.blockX(), request.blockY(), request.blockZ());
        ThermalPageHandle page = pages.handle(sectionKey(position));
        if (page == null
                || page.lifecycleGeneration() != request.lifecycleGeneration()) {
            return Outcome.REJECTED;
        }
        LevelChunk chunk =
                level.getChunkSource()
                        .getChunkNow(
                                SectionPos.blockToSectionCoord(request.blockX()),
                                SectionPos.blockToSectionCoord(request.blockZ()));
        if (chunk == null || level.isOutsideBuildHeight(request.blockY())) {
            return Outcome.REJECTED;
        }
        MaterialBoundaryRegistry.Profile profile =
                profiles.materials().profileOrNull(request.profileId());
        if (profile == null) {
            return Outcome.REJECTED;
        }
        BlockState state = chunk.getBlockState(position);
        int signatureId = profiles.states().signatureId(state);
        if (!profiles.signatures().valid(signatureId)
                || profiles.signatures().materialProfileId(signatureId) != profile.id()) {
            return Outcome.REJECTED;
        }
        var transition = profile.thermalLaw().transition(request.materialBranch());
        if (transition == null || transition.targetStateId() != request.targetStateId())
            return Outcome.REJECTED;
        if (!matchesMaterialRequest(page, request, publication)) return Outcome.RETRY;
        if (!canTransition(
                level,
                position,
                state,
                transition,
                profiles.transitionData(profile.id(), transition.heating()), false)) return Outcome.RETRY;
        if (IcicleBlock.isIcicle(state) && transition.heating())
            return meltIcicle(level, position) ? Outcome.APPLIED : Outcome.RETRY;
        BlockState target =
                net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY.byId(
                        transition.targetStateId());
        if (target == null) return Outcome.REJECTED;
        return setMaterialBlock(level, position, state, target, MaterialChanges.THERMAL_TRANSITION)
                ? Outcome.APPLIED
                : Outcome.REJECTED;
    }

    private boolean matchesMaterialRequest(
            ThermalPageHandle page,
            PhaseTransitionRuntime.Request request,
            QueryPublication queries) {
        int x = request.blockX(), y = request.blockY(), z = request.blockZ();
        PagePublication publication = page.lastPublication();
        if (publication == null
                || pages.materialChangedSince(
                        page.sectionKey(),
                        (x & 15) | (z & 15) << 4 | (y & 15) << 8,
                        publication.geometryRevision())) return false;
        var brick = publication.brickAt(x & 15, y & 15, z & 15);
        if (brick.firstSlot() < 0 || brick.blockLayout() == null) return false;
        var sample = MATERIAL_SAMPLE;
        if (!queries.tryReadMaterial(
                publication, (x & 15) | (z & 15) << 4 | (y & 15) << 8,
                profiles.signatures().materialStateId(brick.signatureAtBlock((x & 3) | (z & 3) << 2 | (y & 3) << 4)),
                sample)) return false;
        if (sample.requestSequence() != request.requestSequence()
                || sample.branch() != request.materialBranch()) return false;
        var edge = sample.law().transition(sample.branch());
        return edge != null
                && edge.targetStateId() == request.targetStateId()
                && edge.complete(sample.enthalpyJ());
    }

    private static boolean canTransition(
            ServerLevel level,
            BlockPos position,
            BlockState state,
            MaterialThermalLaw.Transition transition,
            StateTransitionData.Edge definition,
            boolean requireFluidBoundary) {
        if (definition == null
                || Block.BLOCK_STATE_REGISTRY.getId(definition.target())
                        != transition.targetStateId()) return false;
        if (!worldAllowsTransition(level, position, state, definition.worldConditions(), requireFluidBoundary)) return false;
        if (transition.heating()) return true;
        double floor = MinecraftGameplayFields.guaranteedFloor(level, position);
        return !(floor >= transition.transitionTemperatureC());
    }

    private static boolean worldAllowsTransition(ServerLevel level, BlockPos position, BlockState state,
            StateTransitionData.WorldConditions conditions, boolean requireFluidBoundary) {
        if (level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING) <= 0) return false;
        LevelChunk chunk =
                level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4);
        if (chunk == null || chunk.getBlockState(position) != state) return false;
        if (position.getY() <= conditions.minYExclusive()) return false;
        // Untracked natural freezing starts at a boundary. A body whose latent
        // interval already completed commits the funded phase without that start condition.
        if (requireFluidBoundary && conditions.fluidBoundary() != null) {
            if (!level.isAreaLoaded(position, 1)) return false;
            var neighbor = NEIGHBOR.get();
            var fluid = conditions.fluidBoundary();
            boolean boundary =
                    !level.getFluidState(neighbor.set(position).move(Direction.WEST)).is(fluid)
                            || !level.getFluidState(neighbor.set(position).move(Direction.EAST))
                                    .is(fluid)
                            || !level.getFluidState(neighbor.set(position).move(Direction.NORTH))
                                    .is(fluid)
                            || !level.getFluidState(neighbor.set(position).move(Direction.SOUTH))
                                    .is(fluid);
            if (!boundary) return false;
        }
        return conditions.excludedBiome() == null
                || !level.getBiome(position).is(conditions.excludedBiome());
    }

    private static void playEffect(
            ServerLevel level, BlockPos position, StateTransitionData.Effect effect) {
        double x = position.getX() + .5, y = position.getY() + .5, z = position.getZ() + .5;
        if (effect == StateTransitionData.Effect.NONE || !level.hasNearbyAlivePlayer(x, y, z, 12))
            return;
        switch (effect) {
            case MELTING -> {
                level.sendParticles(ParticleTypes.DRIPPING_WATER, x, y, z, 8, .3, .3, .3, 0);
                level.playSound(
                        null,
                        position,
                        SoundEvents.FIRE_EXTINGUISH,
                        SoundSource.BLOCKS,
                        .5F,
                        2.6F + (level.random.nextFloat() - level.random.nextFloat()) * .8F);
            }
            case EVAPORATION, SUBLIMATION -> {
                level.sendParticles(ParticleTypes.CLOUD, x, y, z, 12, .25, .25, .25, .05);
                level.playSound(
                        null,
                        position,
                        SoundEvents.FIRE_EXTINGUISH,
                        SoundSource.BLOCKS,
                        .4F,
                        2 + level.random.nextFloat() * .4F);
            }
            case FREEZING ->
                    level.sendParticles(ParticleTypes.SNOWFLAKE, x, y, z, 10, .3, .3, .3, 0);
            case CONDENSATION, DEPOSITION -> {
                level.sendParticles(
                        ParticleTypes.DRIPPING_WATER,
                        x,
                        position.getY() + .8,
                        z,
                        15,
                        .4,
                        .1,
                        .4,
                        0);
                level.playSound(
                        null,
                        position,
                        SoundEvents.POINTED_DRIPSTONE_DRIP_WATER,
                        SoundSource.AMBIENT,
                        .5F,
                        1);
            }
            default -> {}
        }
    }

    private static long sectionKey(BlockPos position) {
        return SectionPos.asLong(
                SectionPos.blockToSectionCoord(position.getX()),
                SectionPos.blockToSectionCoord(position.getY()),
                SectionPos.blockToSectionCoord(position.getZ()));
    }
}
