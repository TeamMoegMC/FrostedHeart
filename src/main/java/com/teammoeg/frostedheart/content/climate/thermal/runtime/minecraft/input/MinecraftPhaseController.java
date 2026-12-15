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

package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input;

import static com.teammoeg.frostedheart.content.climate.WorldTemperature.BlockTemperatureUse.SURROUNDINGS;

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.block.IcicleBlock;
import com.teammoeg.frostedheart.content.climate.data.StateTransitionData;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialBoundaryRegistry;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MinecraftThermalChunkAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftGameplayFields;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.SectionResidencyManager;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Main-thread application of completed phase transitions directly against TiledThermalField accepted frames. */
public final class MinecraftPhaseController {
    private static final MaterialSample MATERIAL_SAMPLE = new MaterialSample();
    private static final ThreadLocal<BlockPos.MutableBlockPos> NEIGHBOR =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    public enum PhaseAttempt {
        GAMEPLAY,
        DEFERRED,
        CHANGED
    }

    public record PhaseRequest(
            long worldPosition,
            long sectionKey,
            int materialGeneration,
            int profileId,
            int stateId,
            byte branch,
            int targetStateId,
            double enthalpyJ,
            long requestSequence) {
    }

    public static final class Mutation {
        private final long position;
        private final long tick;
        private final byte cause;
        private final BlockState before;
        private final BlockState target;
        private final double energyJ;
        private boolean superseded;

        public Mutation(long position, byte cause, BlockState before, BlockState target, double energyJ, long tick) {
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

    public static PhaseAttempt tryAtRandomTick(
            ServerLevel level, LevelChunk chunk, BlockPos position, BlockState state) {
        if (chunk == null || level.isOutsideBuildHeight(position)) {
            return PhaseAttempt.DEFERRED;
        }
        int sectionY = position.getY() >> 4;
        int block = (position.getX() & 15) | (position.getZ() & 15) << 4 | (position.getY() & 15) << 8;
        MinecraftThermalProfiles.Snapshot profiles = MinecraftThermalProfiles.prepare();
        int signature = profiles.states().signatureId(state);
        int profileId = profiles.signatures().materialProfileId(signature);
        MaterialBoundaryRegistry.Profile profile = profiles.materials().profileOrNull(profileId);
        if (profile == null) {
            return PhaseAttempt.GAMEPLAY;
        }
        MaterialThermalLaw law = profile.thermalLaw();
        if (law.heating() == null && law.cooling() == null) {
            return PhaseAttempt.GAMEPLAY;
        }
        LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(position.getY()));
        ThermalSectionTracker owner = ((MinecraftThermalSectionAttachment) (Object) section).frostedheart$getThermalInputOwner();
        if (owner != null && owner.ownsMaterialPosition(block)) {
            if (law.heating() != null
                    && MinecraftGameplayFields.guaranteedFloor(level, position) >= law.heating().transitionTemperatureC()) {
                MinecraftThermalInput.requestGameplayPhase(level, position, state, MaterialThermalLaw.HEATING);
            }
            return PhaseAttempt.DEFERRED;
        }
        DormantChunkThermalState stored = ((MinecraftThermalChunkAttachment) (Object) chunk).frostedheart$getDormantThermalState();
        MaterialSample sample = MATERIAL_SAMPLE;
        sample.clear();
        DormantChunkThermalState.MaterialRead read = stored == null
                ? DormantChunkThermalState.MaterialRead.MISSING
                : stored.readMaterial(sectionY, block, Block.BLOCK_STATE_REGISTRY.getId(state), sample);
        if (read == DormantChunkThermalState.MaterialRead.MISSING) {
            if (Double.isFinite(law.freshTemperatureC()) && law.cooling() != null) {
                if (canTransition(level, position, state, law.cooling(), profiles.transitionData(profileId, false), true)) {
                    double initialC = law.freshTemperatureC();
                    MinecraftThermalInput.startDormantPhase(chunk, position, state, law,
                            law.enthalpyAtTemperature(initialC), law.initialBranch(initialC), level.getGameTime());
                }
                return PhaseAttempt.GAMEPLAY;
            }
            double temperature = (float) WorldTemperature.getTempAtBlock(level, position, SURROUNDINGS);
            MaterialThermalLaw.Transition edge =
                    law.heating() != null && temperature >= law.heating().transitionTemperatureC()
                            ? law.heating()
                            : law.cooling() != null && temperature <= law.cooling().transitionTemperatureC()
                                    ? law.cooling()
                                    : null;
            if (edge == null) {
                return PhaseAttempt.GAMEPLAY;
            }
            StateTransitionData.Edge definition = profiles.transitionData(profileId, edge.heating());
            if (!canTransition(level, position, state, edge, definition, true)) {
                return PhaseAttempt.GAMEPLAY;
            }
            byte branch = law.initialBranch(temperature);
            double energy = law.enthalpyAtTemperature(temperature);
            boolean forcedHeat = edge.heating()
                    && MinecraftGameplayFields.guaranteedFloor(level, position) >= edge.transitionTemperatureC();
            if (!forcedHeat && !edge.complete(energy)) {
                if (energy != edge.sourceEnthalpyJ()) {
                    MinecraftThermalInput.startDormantPhase(chunk, position, state, law, energy, branch, level.getGameTime());
                }
                return PhaseAttempt.DEFERRED;
            }
            boolean changed;
            if (IcicleBlock.isIcicle(state) && edge.heating()) {
                changed = meltIcicle(level, position);
            } else {
                BlockState target = definition.target();
                double targetEnergy = Double.NaN;
                if (Double.isFinite(MinecraftThermalProfiles.freshTemperatureC(target))) {
                    MaterialThermalLaw targetLaw = MinecraftThermalProfiles.materialLaw(target);
                    if (targetLaw != null) {
                        targetEnergy = targetLaw.enthalpyAtTemperature(temperature);
                    }
                }
                changed = setMaterialBlock(level, position, target, new Mutation(position.asLong(),
                        MaterialSectionState.CAUSE_GAMEPLAY_TRANSITION, state, target, targetEnergy, level.getGameTime()));
            }
            if (changed) {
                playEffect(level, position, definition.effect());
            }
            return changed ? PhaseAttempt.CHANGED : PhaseAttempt.GAMEPLAY;
        }
        if (read == DormantChunkThermalState.MaterialRead.MISMATCH) {
            return PhaseAttempt.DEFERRED;
        }
        stored.projectMaterial(level, position, law, sample, NEIGHBOR.get());
        double energy = sample.enthalpyJ();
        MaterialThermalLaw.Transition edge = law.transition(sample.branch());
        if (law.heating() != null
                && MinecraftGameplayFields.guaranteedFloor(level, position) >= law.heating().transitionTemperatureC()) {
            edge = law.heating();
            energy = Math.max(energy, edge.targetEnthalpyJ());
        }
        if (edge == null || !edge.complete(energy)) {
            return PhaseAttempt.DEFERRED;
        }
        return applyDormantTransition(level, position, state, edge, energy, level.getGameTime())
                ? PhaseAttempt.CHANGED
                : PhaseAttempt.DEFERRED;
    }

    public static byte materialChangeCause(BlockState before, BlockState after, int x, int y, int z) {
        Mutation mutation = APPLYING.get();
        if (mutation != null && mutation.position == BlockPos.asLong(x, y, z)) {
            if (!mutation.superseded && mutation.before == before && mutation.target == after) {
                return mutation.cause;
            }
            mutation.superseded = true;
        }
        if (before.getBlock() != after.getBlock()) {
            return MaterialSectionState.CAUSE_REPLACE;
        }
        return before.getFluidState() != after.getFluidState() ? MaterialSectionState.CAUSE_MASS_CHANGE : 0;
    }

    private static boolean meltIcicle(ServerLevel level, BlockPos position) {
        if (!IcicleBlock.meltTip(level, position)) {
            return false;
        }
        BlockState remaining = level.getBlockState(position);
        return !IcicleBlock.isIcicle(remaining)
                || setMaterialBlock(level, position, remaining, remaining.cycle(IcicleBlock.MELT_CYCLE),
                        MaterialSectionState.CAUSE_GAMEPLAY_TRANSITION);
    }

    private static boolean setMaterialBlock(ServerLevel level, BlockPos position, BlockState before, BlockState target, byte cause) {
        return setMaterialBlock(level, position, target, new Mutation(position.asLong(), cause, before, target, Double.NaN, 0L));
    }

    private static boolean setMaterialBlock(ServerLevel level, BlockPos position, BlockState target, Mutation mutation) {
        Mutation previous = APPLYING.get();
        APPLYING.set(mutation);
        try {
            boolean changed = level.setBlockAndUpdate(position, target);
            if (previous != null && previous.position == mutation.position && (changed || mutation.superseded)) {
                previous.superseded = true;
            }
            return changed;
        } finally {
            if (previous == null) {
                APPLYING.remove();
            } else {
                APPLYING.set(previous);
            }
        }
    }

    public static Mutation dormantTransition(BlockPos position, BlockState before, BlockState target) {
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
            ServerLevel level, BlockPos position, BlockState state,
            MaterialThermalLaw.Transition edge, double energyJ, long tick) {
        if (!edge.complete(energyJ)) {
            return false;
        }
        MinecraftThermalProfiles.Snapshot profiles = MinecraftThermalProfiles.prepare();
        int profileId = profiles.signatures().materialProfileId(profiles.states().signatureId(state));
        if (!canTransition(level, position, state, edge, profiles.transitionData(profileId, edge.heating()), false)) {
            return false;
        }
        if (IcicleBlock.isIcicle(state) && edge.heating()) {
            return meltIcicle(level, position);
        }
        BlockState target = Block.BLOCK_STATE_REGISTRY.byId(edge.targetStateId());
        return target != null && setMaterialBlock(level, position, target,
                new Mutation(position.asLong(), MaterialSectionState.CAUSE_THERMAL_TRANSITION, state, target, energyJ, tick));
    }

    private final ServerLevel level;
    private final MinecraftThermalProfiles.Snapshot profiles;
    private final int maximumPerTick;
    private final ArrayDeque<PhaseRequest> pending = new ArrayDeque<>();
    private final TiledThermalField.Sample fieldSample = new TiledThermalField.Sample();

    public MinecraftPhaseController(ServerLevel level, MinecraftThermalProfiles.Snapshot profiles, int maximumPerTick) {
        if (maximumPerTick <= 0) {
            throw new IllegalArgumentException("phase mutation limit must be positive");
        }
        this.level = level;
        this.profiles = profiles;
        this.maximumPerTick = maximumPerTick;
    }

    public void collectFromField(TiledThermalField field) {
        pending.clear();
        field.collectCompletedPhaseRequests((worldPos, sectionKey, generation, profileId, stateId, branch, targetStateId, enthalpyJ, requestSeq) ->
                pending.addLast(new PhaseRequest(worldPos, sectionKey, generation, profileId, stateId, branch, targetStateId, enthalpyJ, requestSeq)));
    }

    public void tick(TiledThermalField field, SectionResidencyManager residency) {
        int remaining = maximumPerTick;
        while (remaining-- > 0 && !pending.isEmpty()) {
            PhaseRequest request = pending.removeFirst();
            apply(field, residency, request);
        }
    }

    private void apply(TiledThermalField field, SectionResidencyManager residency, PhaseRequest request) {
        BlockPos position = BlockPos.of(request.worldPosition());
        LevelChunk chunk = level.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(position.getX()),
                SectionPos.blockToSectionCoord(position.getZ()));
        if (chunk == null || level.isOutsideBuildHeight(position.getY())) {
            return;
        }
        MaterialBoundaryRegistry.Profile profile = profiles.materials().profileOrNull(request.profileId());
        if (profile == null) {
            return;
        }
        BlockState state = chunk.getBlockState(position);
        if (Block.BLOCK_STATE_REGISTRY.getId(state) != request.stateId()) {
            return;
        }
        int signatureId = profiles.states().signatureId(state);
        if (!profiles.signatures().valid(signatureId)
                || profiles.signatures().materialProfileId(signatureId) != profile.id()) {
            return;
        }
        MaterialThermalLaw.Transition transition = profile.thermalLaw().transition(request.branch());
        if (transition == null || transition.targetStateId() != request.targetStateId()) {
            return;
        }
        ThermalSectionTracker tracker = residency.tracker(request.sectionKey());
        int localBlock = (position.getX() & 15) | (position.getZ() & 15) << 4 | (position.getY() & 15) << 8;
        if (tracker != null && tracker.hasPendingEditAt(localBlock)) {
            return;
        }
        if (!field.read(request.worldPosition(), true, fieldSample)) {
            return;
        }
        if (fieldSample.materialGeneration() != request.materialGeneration()
                || fieldSample.branch() != request.branch()
                || !transition.complete(fieldSample.enthalpyJ())) {
            return;
        }
        StateTransitionData.Edge definition = profiles.transitionData(profile.id(), transition.heating());
        if (!canTransition(level, position, state, transition, definition, false)) {
            return;
        }
        boolean changed;
        if (IcicleBlock.isIcicle(state) && transition.heating()) {
            changed = meltIcicle(level, position);
        } else {
            BlockState target = Block.BLOCK_STATE_REGISTRY.byId(transition.targetStateId());
            if (target == null) {
                return;
            }
            changed = setMaterialBlock(level, position, state, target, MaterialSectionState.CAUSE_THERMAL_TRANSITION);
        }
        if (changed && definition != null) {
            playEffect(level, position, definition.effect());
        }
    }

    private static boolean canTransition(
            ServerLevel level,
            BlockPos position,
            BlockState state,
            MaterialThermalLaw.Transition transition,
            StateTransitionData.Edge definition,
            boolean requireFluidBoundary) {
        if (definition == null
                || Block.BLOCK_STATE_REGISTRY.getId(definition.target()) != transition.targetStateId()) {
            return false;
        }
        if (level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING) <= 0) {
            return false;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4);
        if (chunk == null || chunk.getBlockState(position) != state) {
            return false;
        }
        StateTransitionData.WorldConditions conditions = definition.worldConditions();
        if (position.getY() <= conditions.minYExclusive()) {
            return false;
        }
        if (!transition.heating()
                && MinecraftGameplayFields.guaranteedFloor(level, position) >= transition.transitionTemperatureC()) {
            return false;
        }
        if (requireFluidBoundary && conditions.fluidBoundary() != null) {
            if (!level.isAreaLoaded(position, 1)) {
                return false;
            }
            BlockPos.MutableBlockPos neighbor = NEIGHBOR.get();
            var fluid = conditions.fluidBoundary();
            boolean boundary = !level.getFluidState(neighbor.set(position).move(Direction.WEST)).is(fluid)
                    || !level.getFluidState(neighbor.set(position).move(Direction.EAST)).is(fluid)
                    || !level.getFluidState(neighbor.set(position).move(Direction.NORTH)).is(fluid)
                    || !level.getFluidState(neighbor.set(position).move(Direction.SOUTH)).is(fluid);
            if (!boundary) {
                return false;
            }
        }
        return conditions.excludedBiome() == null || !level.getBiome(position).is(conditions.excludedBiome());
    }

    private static void playEffect(ServerLevel level, BlockPos position, StateTransitionData.Effect effect) {
        double x = position.getX() + 0.5D;
        double y = position.getY() + 0.5D;
        double z = position.getZ() + 0.5D;
        if (effect == StateTransitionData.Effect.NONE || !level.hasNearbyAlivePlayer(x, y, z, 12.0D)) {
            return;
        }
        switch (effect) {
            case MELTING -> {
                level.sendParticles(ParticleTypes.DRIPPING_WATER, x, y, z, 8, 0.3D, 0.3D, 0.3D, 0.0D);
                level.playSound(null, position, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS,
                        0.5F, 2.6F + (level.random.nextFloat() - level.random.nextFloat()) * 0.8F);
            }
            case EVAPORATION, SUBLIMATION -> {
                level.sendParticles(ParticleTypes.CLOUD, x, y, z, 12, 0.25D, 0.25D, 0.25D, 0.05D);
                level.playSound(null, position, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS,
                        0.4F, 2.0F + level.random.nextFloat() * 0.4F);
            }
            case FREEZING -> level.sendParticles(ParticleTypes.SNOWFLAKE, x, y, z, 10, 0.3D, 0.3D, 0.3D, 0.0D);
            case CONDENSATION, DEPOSITION -> {
                level.sendParticles(ParticleTypes.DRIPPING_WATER, x, position.getY() + 0.8D, z, 15, 0.4D, 0.1D, 0.4D, 0.0D);
                level.playSound(null, position, SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.AMBIENT, 0.5F, 1.0F);
            }
            default -> {
            }
        }
    }
}
