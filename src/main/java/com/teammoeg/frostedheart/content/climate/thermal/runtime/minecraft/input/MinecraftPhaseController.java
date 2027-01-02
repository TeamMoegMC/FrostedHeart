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

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.block.CooledMagmaBlock;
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
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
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
import net.minecraft.world.level.block.Blocks;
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
        if (MinecraftThermalProfiles.coolsByAmbientChance(state)) {
            PhaseAttempt cooling = tryAmbientCooling(level, position, state);
            if (cooling == PhaseAttempt.CHANGED) {
                return cooling;
            }
        }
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
            } else if (law.cooling() != null && MinecraftThermalInput.isAmbientPassiveMaterial(level, position)) {
                double temperature = (float) WorldTemperature.getTempAtBlock(level, position, SURROUNDINGS);
                MaterialThermalLaw.Transition cooling = law.cooling();
                if (temperature <= cooling.transitionTemperatureC()) {
                    StateTransitionData.Edge definition = profiles.transitionData(profileId, false);
                    if (canTransition(level, position, state, cooling, definition, true)) {
                        BlockState target = definition.target();
                        if (setMaterialBlock(level, position, state, target, MaterialSectionState.CAUSE_GAMEPLAY_TRANSITION)) {
                            playEffect(level, position, definition.effect());
                            return PhaseAttempt.CHANGED;
                        }
                    }
                }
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
            // Natural freezing takes no latent record, thin ice still hardens through its plateau.
            boolean ambientFreeze = !edge.heating() && !state.is(FHBlocks.THIN_ICE_BLOCK.get());
            if (!forcedHeat && !ambientFreeze && !edge.complete(energy)) {
                if (!profiles.tuning().enableDormantThermalDecay() || energy != edge.sourceEnthalpyJ()) {
                    MinecraftThermalInput.startDormantPhase(chunk, position, state, law, energy, branch, level.getGameTime());
                    if (!profiles.tuning().enableDormantThermalDecay()) {
                        MinecraftThermalInput.requestPhaseAdmission(level, chunk, position);
                    }
                }
                return PhaseAttempt.DEFERRED;
            }
            boolean changed = IcicleBlock.isIcicle(state) && edge.heating()
                    ? meltIcicle(level, position)
                    : setMaterialBlock(level, position, state, definition.target(), MaterialSectionState.CAUSE_GAMEPLAY_TRANSITION);
            if (changed) {
                playEffect(level, position, definition.effect());
            }
            return changed ? PhaseAttempt.CHANGED : PhaseAttempt.GAMEPLAY;
        }
        if (read == DormantChunkThermalState.MaterialRead.MISMATCH) {
            return PhaseAttempt.DEFERRED;
        }
        stored.projectMaterial(level, position, Block.getId(state), law, sample, NEIGHBOR.get());
        double energy = sample.enthalpyJ();
        MaterialThermalLaw.Transition edge = law.transition(sample.branch());
        if (law.heating() != null
                && MinecraftGameplayFields.guaranteedFloor(level, position) >= law.heating().transitionTemperatureC()) {
            edge = law.heating();
            energy = Math.max(energy, edge.targetEnthalpyJ());
        }
        if (edge == null || !edge.complete(energy)) {
            if (!profiles.tuning().enableDormantThermalDecay()) {
                MinecraftThermalInput.requestPhaseAdmission(level, chunk, position);
            }
            return PhaseAttempt.DEFERRED;
        }
        return applyDormantTransition(level, position, state, edge, energy, level.getGameTime())
                ? PhaseAttempt.CHANGED
                : PhaseAttempt.DEFERRED;
    }

    /** Chance per sampled block, linearly interpolated at 20°C intervals below freezing. */
    private static final double[] AMBIENT_COOLING_CHANCE = {0, .02, .05, .10, .20, .30};

    /**
     * Rolls a block that {@link MinecraftThermalProfiles#coolsByAmbientChance} against the surrounding temperature.
     * The roll is independent of solver residency. Lava hands no heat to basalt. Magma keeps its body temperature.
     */
    private static PhaseAttempt tryAmbientCooling(ServerLevel level, BlockPos position, BlockState state) {
        StateTransitionData data = StateTransitionData.getData(state);
        StateTransitionData.Edge edge = data == null ? null : data.cooling();
        if (edge == null || worldVetoReason(level, position, state, edge.worldConditions(), true) != VETO_NONE) {
            return PhaseAttempt.GAMEPLAY;
        }
        double chance = ambientCoolingChance(WorldTemperature.getTempAtBlock(level, position, SURROUNDINGS));
        if (chance == 0 || level.random.nextDouble() >= chance) {
            return PhaseAttempt.GAMEPLAY;
        }
        byte cause = MaterialSectionState.CAUSE_REPLACE;
        if (state.is(Blocks.MAGMA_BLOCK)) {
            // Lava supplies no heat to the solver, so contact with it is checked here.
            if (CooledMagmaBlock.isTouchingLava(level, position)
                    || MinecraftThermalInput.sampleMaterialTemperature(level, position, MATERIAL_SAMPLE)
                            && MATERIAL_SAMPLE.temperatureC() > edge.temperatureC()) {
                return PhaseAttempt.GAMEPLAY;
            }
            cause = MaterialSectionState.CAUSE_GAMEPLAY_TRANSITION;
        }
        if (!setMaterialBlock(level, position, state, edge.target(), cause)) {
            return PhaseAttempt.GAMEPLAY;
        }
        playEffect(level, position, edge.effect());
        return PhaseAttempt.CHANGED;
    }

    /** Probability that one eligible block cools at the sampled air temperature in °C. */
    public static double ambientCoolingChance(double temperatureC) {
        if (!(temperatureC < 0)) {
            return 0;
        }
        double band = -temperatureC / 20;
        int lower = (int) band;
        int last = AMBIENT_COOLING_CHANCE.length - 1;
        if (lower >= last) {
            return AMBIENT_COOLING_CHANCE[last];
        }
        double start = AMBIENT_COOLING_CHANCE[lower];
        return start + (band - lower) * (AMBIENT_COOLING_CHANCE[lower + 1] - start);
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

    private static final int MAXIMUM_PROBES_PER_TICK = 64;
    private static final int MAX_REARM_PROBES_PER_CUT = 16;
    private static final int MAX_REARM_SCANS_PER_CUT = MAX_REARM_PROBES_PER_CUT * 16;
    private static final long PROBE_GRACE_CUTS = 2L;
    private static final int QUEUE_CAP_PER_BRANCH = 256;
    private static final int PER_TILE_PER_ROUND = 8;

    private static final byte VETO_NONE = 0;
    private static final byte VETO_RANDOM_TICK_RULE = 1;
    private static final byte VETO_MIN_Y = 2;
    private static final byte VETO_FLOOR_SPHERE = 4;
    private static final byte VETO_EXCLUDED_BIOME = 8;
    private static final byte VETO_INVALID_DEFINITION = 16;
    private static final byte VETO_FLUID_BOUNDARY = 32;
    private static final byte VETO_TRANSIENT_STATE = 64;

    private record FieldVetoSync(int materialGeneration, byte branch, boolean vetoed) {
    }

    private final ServerLevel level;
    private final MinecraftThermalProfiles.Snapshot profiles;
    private final int maximumPerTick;
    private final ArrayDeque<PhaseRequest> pendingHeating = new ArrayDeque<>();
    private final ArrayDeque<PhaseRequest> pendingCooling = new ArrayDeque<>();
    private final LongOpenHashSet queuedPositions = new LongOpenHashSet();
    private final VetoedPhaseMap vetoed = new VetoedPhaseMap();
    private final Long2ObjectOpenHashMap<FieldVetoSync> pendingFieldVetoSync = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet pendingClearSections = new LongOpenHashSet();
    private final TiledThermalField.Sample fieldSample = new TiledThermalField.Sample();
    private final BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();
    private long cutNumber;
    private long vetoEpoch;
    private long lastAnalyticFieldRevision = Long.MIN_VALUE;
    private boolean lastRandomTickEnabled = true;

    public MinecraftPhaseController(ServerLevel level, MinecraftThermalProfiles.Snapshot profiles, int maximumPerTick) {
        if (maximumPerTick <= 0) {
            throw new IllegalArgumentException("phase mutation limit must be positive");
        }
        this.level = level;
        this.profiles = profiles;
        this.maximumPerTick = maximumPerTick;
        this.lastRandomTickEnabled = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING) > 0;
        this.lastAnalyticFieldRevision = MinecraftGameplayFields.revision(level);
    }

    public int vetoedCount() {
        return vetoed.size();
    }

    public void syncFieldVetoes(TiledThermalField field) {
        if ((pendingClearSections.isEmpty() && pendingFieldVetoSync.isEmpty()) || !field.idle()) {
            return;
        }
        if (!pendingClearSections.isEmpty()) {
            var it = pendingClearSections.iterator();
            while (it.hasNext()) {
                if (field.clearSectionPhaseVetoes(it.nextLong())) {
                    it.remove();
                }
            }
        }
        if (!pendingFieldVetoSync.isEmpty()) {
            for (Long2ObjectMap.Entry<FieldVetoSync> entry : pendingFieldVetoSync.long2ObjectEntrySet()) {
                long worldPos = entry.getLongKey();
                FieldVetoSync sync = entry.getValue();
                boolean applied = field.setPhaseVetoed(worldPos, sync.materialGeneration(), sync.branch(), sync.vetoed());
                if (sync.vetoed() && !applied) {
                    vetoed.removeIfMatches(worldPos, sync.materialGeneration(), sync.branch());
                }
            }
            pendingFieldVetoSync.clear();
        }
    }

    public void collectFromField(TiledThermalField field, SectionResidencyManager residency) {
        cutNumber++;
        refreshVetoEpoch();
        probeVetoed(field, residency);
        syncFieldVetoes(field);
        int freeHeating = QUEUE_CAP_PER_BRANCH - pendingHeating.size();
        if (freeHeating > 0) {
            field.collectCompletedPhaseRequests(
                    MaterialThermalLaw.HEATING,
                    freeHeating,
                    PER_TILE_PER_ROUND,
                    queuedPositions::contains,
                    (worldPos, sectionKey, generation, profileId, stateId, branch, targetStateId, enthalpyJ, requestSeq) ->
                            acceptCollectedRequest(field, worldPos, sectionKey, generation, profileId, stateId, branch, targetStateId, enthalpyJ, requestSeq));
        }
        int freeCooling = QUEUE_CAP_PER_BRANCH - pendingCooling.size();
        if (freeCooling > 0) {
            field.collectCompletedPhaseRequests(
                    MaterialThermalLaw.COOLING,
                    freeCooling,
                    PER_TILE_PER_ROUND,
                    queuedPositions::contains,
                    (worldPos, sectionKey, generation, profileId, stateId, branch, targetStateId, enthalpyJ, requestSeq) ->
                            acceptCollectedRequest(field, worldPos, sectionKey, generation, profileId, stateId, branch, targetStateId, enthalpyJ, requestSeq));
        }
    }

    private void acceptCollectedRequest(
            TiledThermalField field,
            long worldPos,
            long sectionKey,
            int generation,
            int profileId,
            int stateId,
            byte branch,
            int targetStateId,
            double enthalpyJ,
            long requestSeq) {
        int existingSlot = vetoed.findSlot(worldPos);
        if (existingSlot >= 0) {
            if (vetoed.materialGeneration(existingSlot) == generation && vetoed.branch(existingSlot) == branch) {
                field.setPhaseVetoed(worldPos, generation, branch, true);
                queueFieldVetoSync(worldPos, generation, branch, true);
                return;
            }
            vetoed.removeSlot(existingSlot);
        }
        enqueueRequest(new PhaseRequest(worldPos, sectionKey, generation, profileId, stateId, branch, targetStateId, enthalpyJ, requestSeq));
    }

    private boolean enqueueRequest(PhaseRequest request) {
        ArrayDeque<PhaseRequest> targetQueue = request.branch() == MaterialThermalLaw.HEATING
                ? pendingHeating
                : pendingCooling;
        if (targetQueue.size() >= QUEUE_CAP_PER_BRANCH) {
            return false;
        }
        if (!queuedPositions.add(request.worldPosition())) {
            return false;
        }
        targetQueue.addLast(request);
        return true;
    }

    private PhaseRequest pollQueue(ArrayDeque<PhaseRequest> queue) {
        PhaseRequest request = queue.pollFirst();
        if (request != null) {
            queuedPositions.remove(request.worldPosition());
        }
        return request;
    }

    private void removeQueuedPosition(long worldPos) {
        if (!queuedPositions.remove(worldPos)) {
            return;
        }
        removePositionFromDeque(pendingHeating, worldPos);
        removePositionFromDeque(pendingCooling, worldPos);
    }

    private static void removePositionFromDeque(ArrayDeque<PhaseRequest> queue, long worldPos) {
        var it = queue.iterator();
        while (it.hasNext()) {
            if (it.next().worldPosition() == worldPos) {
                it.remove();
            }
        }
    }

    private void removeQueuedSection(long sectionKey) {
        removeSectionFromDeque(pendingHeating, sectionKey);
        removeSectionFromDeque(pendingCooling, sectionKey);
    }

    private void removeSectionFromDeque(ArrayDeque<PhaseRequest> queue, long sectionKey) {
        var it = queue.iterator();
        while (it.hasNext()) {
            PhaseRequest request = it.next();
            if (request.sectionKey() == sectionKey) {
                it.remove();
                queuedPositions.remove(request.worldPosition());
            }
        }
    }

    private void removeQueuedBricks(long sectionKey, long droppedBricksMask) {
        removeBricksFromDeque(pendingHeating, sectionKey, droppedBricksMask);
        removeBricksFromDeque(pendingCooling, sectionKey, droppedBricksMask);
    }

    private void removeBricksFromDeque(ArrayDeque<PhaseRequest> queue, long sectionKey, long droppedBricksMask) {
        var it = queue.iterator();
        while (it.hasNext()) {
            PhaseRequest request = it.next();
            if (request.sectionKey() == sectionKey) {
                long pos = request.worldPosition();
                int brick = ((BlockPos.getX(pos) & 15) >>> 2)
                        | (((BlockPos.getZ(pos) & 15) >>> 2) << 2)
                        | (((BlockPos.getY(pos) & 15) >>> 2) << 4);
                if ((droppedBricksMask & (1L << brick)) != 0L) {
                    it.remove();
                    queuedPositions.remove(pos);
                }
            }
        }
    }

    private void removeQueuedChunk(int chunkX, int chunkZ) {
        removeChunkFromDeque(pendingHeating, chunkX, chunkZ);
        removeChunkFromDeque(pendingCooling, chunkX, chunkZ);
    }

    private void removeChunkFromDeque(ArrayDeque<PhaseRequest> queue, int chunkX, int chunkZ) {
        var it = queue.iterator();
        while (it.hasNext()) {
            PhaseRequest request = it.next();
            long pos = request.worldPosition();
            if ((BlockPos.getX(pos) >> 4) == chunkX && (BlockPos.getZ(pos) >> 4) == chunkZ) {
                it.remove();
                queuedPositions.remove(pos);
            }
        }
    }

    public void tick(TiledThermalField field, SectionResidencyManager residency) {
        int heatingShare = Math.min(maximumPerTick, Math.max(1, (maximumPerTick * 3) / 4));
        if (maximumPerTick > 1 && heatingShare >= maximumPerTick) {
            heatingShare = maximumPerTick - 1;
        }
        int coolingShare = maximumPerTick - heatingShare;
        int mutations = 0;
        int probes = 0;
        int heatingMutations = 0;
        while (heatingMutations < heatingShare
                && mutations < maximumPerTick
                && probes < MAXIMUM_PROBES_PER_TICK
                && !pendingHeating.isEmpty()) {
            PhaseRequest request = pollQueue(pendingHeating);
            probes++;
            if (apply(field, residency, request)) {
                heatingMutations++;
                mutations++;
            }
        }
        int coolingMutations = 0;
        int coolingLimit = pendingHeating.isEmpty() ? maximumPerTick - mutations : coolingShare;
        while (coolingMutations < coolingLimit
                && mutations < maximumPerTick
                && probes < MAXIMUM_PROBES_PER_TICK
                && !pendingCooling.isEmpty()) {
            PhaseRequest request = pollQueue(pendingCooling);
            probes++;
            if (apply(field, residency, request)) {
                coolingMutations++;
                mutations++;
            }
        }
        while (mutations < maximumPerTick
                && probes < MAXIMUM_PROBES_PER_TICK
                && !pendingHeating.isEmpty()) {
            PhaseRequest request = pollQueue(pendingHeating);
            probes++;
            if (apply(field, residency, request)) {
                mutations++;
            }
        }
        while (mutations < maximumPerTick
                && probes < MAXIMUM_PROBES_PER_TICK
                && !pendingCooling.isEmpty()) {
            PhaseRequest request = pollQueue(pendingCooling);
            probes++;
            if (apply(field, residency, request)) {
                mutations++;
            }
        }
    }

    public void onBlockEdited(long worldPos) {
        removeQueuedPosition(worldPos);
        int slot = vetoed.findSlot(worldPos);
        if (slot >= 0) {
            int generation = vetoed.materialGeneration(slot);
            byte branch = vetoed.branch(slot);
            vetoed.removeSlot(slot);
            queueFieldVetoSync(worldPos, generation, branch, false);
        } else {
            FieldVetoSync existing = pendingFieldVetoSync.get(worldPos);
            if (existing != null && existing.vetoed()) {
                pendingFieldVetoSync.remove(worldPos);
            }
        }
    }

    public void onPhaseForced(long worldPos) {
        removeQueuedPosition(worldPos);
        vetoed.removePosition(worldPos);
        pendingFieldVetoSync.remove(worldPos);
    }

    public void onSectionResynced(long sectionKey) {
        onSectionRetired(sectionKey);
        pendingClearSections.add(sectionKey);
    }

    public void onSectionRetired(long sectionKey) {
        removeQueuedSection(sectionKey);
        vetoed.removeSection(sectionKey);
        pendingClearSections.remove(sectionKey);
        if (!pendingFieldVetoSync.isEmpty()) {
            var it = pendingFieldVetoSync.long2ObjectEntrySet().iterator();
            while (it.hasNext()) {
                long pos = it.next().getLongKey();
                long sec = SectionPos.asLong(BlockPos.getX(pos) >> 4, BlockPos.getY(pos) >> 4, BlockPos.getZ(pos) >> 4);
                if (sec == sectionKey) {
                    it.remove();
                }
            }
        }
    }

    public void onBricksDropped(long sectionKey, long droppedBricksMask) {
        if (droppedBricksMask == 0L) {
            return;
        }
        removeQueuedBricks(sectionKey, droppedBricksMask);
        vetoed.removeBricks(sectionKey, droppedBricksMask);
        if (!pendingFieldVetoSync.isEmpty()) {
            var it = pendingFieldVetoSync.long2ObjectEntrySet().iterator();
            while (it.hasNext()) {
                long pos = it.next().getLongKey();
                long sec = SectionPos.asLong(BlockPos.getX(pos) >> 4, BlockPos.getY(pos) >> 4, BlockPos.getZ(pos) >> 4);
                if (sec == sectionKey) {
                    int brick = ((BlockPos.getX(pos) & 15) >>> 2)
                            | (((BlockPos.getZ(pos) & 15) >>> 2) << 2)
                            | (((BlockPos.getY(pos) & 15) >>> 2) << 4);
                    if ((droppedBricksMask & (1L << brick)) != 0L) {
                        it.remove();
                    }
                }
            }
        }
    }

    public void onChunkUnload(int chunkX, int chunkZ, int minSectionY, int sectionCount) {
        removeQueuedChunk(chunkX, chunkZ);
        vetoed.removeChunk(chunkX, chunkZ, minSectionY, sectionCount);
        if (!pendingFieldVetoSync.isEmpty()) {
            var it = pendingFieldVetoSync.long2ObjectEntrySet().iterator();
            while (it.hasNext()) {
                long pos = it.next().getLongKey();
                if ((BlockPos.getX(pos) >> 4) == chunkX && (BlockPos.getZ(pos) >> 4) == chunkZ) {
                    it.remove();
                }
            }
        }
    }

    public void clear() {
        pendingHeating.clear();
        pendingCooling.clear();
        queuedPositions.clear();
        vetoed.clear();
        pendingFieldVetoSync.clear();
        pendingClearSections.clear();
    }

    private void refreshVetoEpoch() {
        long fieldRevision = MinecraftGameplayFields.revision(level);
        boolean randomTickEnabled = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING) > 0;
        if (fieldRevision != lastAnalyticFieldRevision || randomTickEnabled != lastRandomTickEnabled) {
            lastAnalyticFieldRevision = fieldRevision;
            lastRandomTickEnabled = randomTickEnabled;
            vetoEpoch++;
        }
    }

    private void queueFieldVetoSync(long worldPos, int generation, byte branch, boolean isVetoed) {
        pendingFieldVetoSync.put(worldPos, new FieldVetoSync(generation, branch, isVetoed));
    }

    private void probeVetoed(TiledThermalField field, SectionResidencyManager residency) {
        int scanLimit = Math.min(MAX_REARM_SCANS_PER_CUT, vetoed.size());
        int probes = 0;
        for (int scanned = 0; scanned < scanLimit && probes < MAX_REARM_PROBES_PER_CUT && !vetoed.isEmpty(); scanned++) {
            int slot = vetoed.currentProbeSlot();
            if (slot < 0) {
                break;
            }
            boolean epochChanged = vetoed.lastProbedEpoch(slot) != vetoEpoch;
            if (!epochChanged && vetoed.recordedCut(slot) == cutNumber) {
                vetoed.advanceProbeCursor();
                continue;
            }
            if (!epochChanged && cutNumber - vetoed.recordedCut(slot) < PROBE_GRACE_CUTS) {
                vetoed.advanceProbeCursor();
                continue;
            }
            probes++;
            long worldPos = vetoed.worldPosition(slot);
            long sectionKey = vetoed.sectionKey(slot);
            if (field.frozen(sectionKey)) {
                vetoed.advanceProbeCursor();
                continue;
            }
            int generation = vetoed.materialGeneration(slot);
            int profileId = vetoed.profileId(slot);
            int stateId = vetoed.stateId(slot);
            int targetStateId = vetoed.targetStateId(slot);
            byte branch = vetoed.branch(slot);

            scratchPos.set(BlockPos.getX(worldPos), BlockPos.getY(worldPos), BlockPos.getZ(worldPos));
            LevelChunk chunk = level.getChunkSource().getChunkNow(
                    SectionPos.blockToSectionCoord(scratchPos.getX()),
                    SectionPos.blockToSectionCoord(scratchPos.getZ()));
            if (chunk == null || level.isOutsideBuildHeight(scratchPos.getY())) {
                vetoed.removeSlot(slot);
                pendingFieldVetoSync.remove(worldPos);
                continue;
            }
            if (!field.read(worldPos, true, fieldSample)
                    || fieldSample.materialGeneration() != generation
                    || fieldSample.branch() != branch
                    || !fieldSample.waiting()) {
                vetoed.removeSlot(slot);
                pendingFieldVetoSync.remove(worldPos);
                field.setPhaseVetoed(worldPos, generation, branch, false);
                continue;
            }
            MaterialBoundaryRegistry.Profile profile = profiles.materials().profileOrNull(profileId);
            BlockState state = chunk.getBlockState(scratchPos);
            if (profile == null || Block.BLOCK_STATE_REGISTRY.getId(state) != stateId) {
                vetoed.removeSlot(slot);
                pendingFieldVetoSync.remove(worldPos);
                field.setPhaseVetoed(worldPos, generation, branch, false);
                continue;
            }
            MaterialThermalLaw.Transition transition = profile.thermalLaw().transition(branch);
            if (transition == null || transition.targetStateId() != targetStateId) {
                vetoed.removeSlot(slot);
                pendingFieldVetoSync.remove(worldPos);
                field.setPhaseVetoed(worldPos, generation, branch, false);
                continue;
            }
            if (!transition.stillWaiting(fieldSample.enthalpyJ(), fieldSample.waiting())) {
                vetoed.markProbed(slot, vetoed.vetoReason(slot), cutNumber, vetoEpoch);
                vetoed.advanceProbeCursor();
                continue;
            }
            ThermalSectionTracker tracker = residency.tracker(sectionKey);
            int localBlock = (scratchPos.getX() & 15) | (scratchPos.getZ() & 15) << 4 | (scratchPos.getY() & 15) << 8;
            if (tracker != null && tracker.hasPendingEditAt(localBlock)) {
                vetoed.removeSlot(slot);
                pendingFieldVetoSync.remove(worldPos);
                field.setPhaseVetoed(worldPos, generation, branch, false);
                continue;
            }
            StateTransitionData.Edge definition = profiles.transitionData(profile.id(), transition.heating());
            byte reason = vetoReason(level, scratchPos, state, transition, definition, false);
            if (reason == VETO_NONE) {
                vetoed.removeSlot(slot);
                pendingFieldVetoSync.remove(worldPos);
                field.setPhaseVetoed(worldPos, generation, branch, false);
                enqueueRequest(new PhaseRequest(
                        worldPos, sectionKey, generation, profileId, stateId, branch,
                        targetStateId, fieldSample.enthalpyJ(), fieldSample.requestSequence()));
            } else if (reason == VETO_TRANSIENT_STATE) {
                vetoed.removeSlot(slot);
                pendingFieldVetoSync.remove(worldPos);
                field.setPhaseVetoed(worldPos, generation, branch, false);
            } else {
                vetoed.markProbed(slot, reason, cutNumber, vetoEpoch);
                vetoed.advanceProbeCursor();
            }
        }
    }

    private boolean apply(TiledThermalField field, SectionResidencyManager residency, PhaseRequest request) {
        if (!residency.canTickSection(request.sectionKey())) return false;
        BlockPos position = BlockPos.of(request.worldPosition());
        LevelChunk chunk = level.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(position.getX()),
                SectionPos.blockToSectionCoord(position.getZ()));
        if (chunk == null || level.isOutsideBuildHeight(position.getY())) {
            return false;
        }
        MaterialBoundaryRegistry.Profile profile = profiles.materials().profileOrNull(request.profileId());
        if (profile == null) {
            return false;
        }
        BlockState state = chunk.getBlockState(position);
        if (Block.BLOCK_STATE_REGISTRY.getId(state) != request.stateId()) {
            return false;
        }
        int signatureId = profiles.states().signatureId(state);
        if (!profiles.signatures().valid(signatureId)
                || profiles.signatures().materialProfileId(signatureId) != profile.id()) {
            return false;
        }
        MaterialThermalLaw.Transition transition = profile.thermalLaw().transition(request.branch());
        if (transition == null || transition.targetStateId() != request.targetStateId()) {
            return false;
        }
        ThermalSectionTracker tracker = residency.tracker(request.sectionKey());
        int localBlock = (position.getX() & 15) | (position.getZ() & 15) << 4 | (position.getY() & 15) << 8;
        if (tracker != null && tracker.hasPendingEditAt(localBlock)) {
            return false;
        }
        if (!field.read(request.worldPosition(), true, fieldSample)) {
            return false;
        }
        if (fieldSample.materialGeneration() != request.materialGeneration()
                || fieldSample.branch() != request.branch()
                || !transition.stillWaiting(fieldSample.enthalpyJ(), fieldSample.waiting())) {
            return false;
        }
        StateTransitionData.Edge definition = profiles.transitionData(profile.id(), transition.heating());
        byte reason = vetoReason(level, position, state, transition, definition, false);
        if (reason != VETO_NONE) {
            if (reason != VETO_TRANSIENT_STATE) {
                vetoed.put(
                        request.worldPosition(),
                        request.sectionKey(),
                        request.materialGeneration(),
                        request.profileId(),
                        request.stateId(),
                        request.targetStateId(),
                        request.branch(),
                        reason,
                        cutNumber,
                        vetoEpoch,
                        (evictedPos, evictedGen, evictedBranch) -> queueFieldVetoSync(evictedPos, evictedGen, evictedBranch, false));
                queueFieldVetoSync(request.worldPosition(), request.materialGeneration(), request.branch(), true);
            }
            return false;
        }
        boolean changed;
        if (IcicleBlock.isIcicle(state) && transition.heating()) {
            changed = meltIcicle(level, position);
        } else {
            BlockState target = Block.BLOCK_STATE_REGISTRY.byId(transition.targetStateId());
            if (target == null) {
                return false;
            }
            changed = setMaterialBlock(level, position, state, target, MaterialSectionState.CAUSE_THERMAL_TRANSITION);
        }
        if (changed && definition != null) {
            playEffect(level, position, definition.effect());
        }
        return changed;
    }

    private static boolean canTransition(
            ServerLevel level,
            BlockPos position,
            BlockState state,
            MaterialThermalLaw.Transition transition,
            StateTransitionData.Edge definition,
            boolean requireFluidBoundary) {
        return vetoReason(level, position, state, transition, definition, requireFluidBoundary) == VETO_NONE;
    }

    private static byte vetoReason(
            ServerLevel level,
            BlockPos position,
            BlockState state,
            MaterialThermalLaw.Transition transition,
            StateTransitionData.Edge definition,
            boolean requireFluidBoundary) {
        if (definition == null
                || Block.BLOCK_STATE_REGISTRY.getId(definition.target()) != transition.targetStateId()) {
            return VETO_INVALID_DEFINITION;
        }
        byte worldReason = worldVetoReason(level, position, state, definition.worldConditions(), requireFluidBoundary);
        if (worldReason != VETO_NONE) {
            return worldReason;
        }
        return !transition.heating()
                && MinecraftGameplayFields.guaranteedFloor(level, position) >= transition.transitionTemperatureC()
                ? VETO_FLOOR_SPHERE
                : VETO_NONE;
    }

    private static byte worldVetoReason(
            ServerLevel level,
            BlockPos position,
            BlockState state,
            StateTransitionData.WorldConditions conditions,
            boolean requireFluidBoundary) {
        if (level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING) <= 0) {
            return VETO_RANDOM_TICK_RULE;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4);
        if (chunk == null || chunk.getBlockState(position) != state) {
            return VETO_TRANSIENT_STATE;
        }
        if (position.getY() <= conditions.minYExclusive()) {
            return VETO_MIN_Y;
        }
        if (requireFluidBoundary && conditions.fluidBoundary() != null) {
            if (!level.isAreaLoaded(position, 1)) {
                return VETO_TRANSIENT_STATE;
            }
            BlockPos.MutableBlockPos neighbor = NEIGHBOR.get();
            var fluid = conditions.fluidBoundary();
            boolean boundary = !level.getFluidState(neighbor.set(position).move(Direction.WEST)).is(fluid)
                    || !level.getFluidState(neighbor.set(position).move(Direction.EAST)).is(fluid)
                    || !level.getFluidState(neighbor.set(position).move(Direction.NORTH)).is(fluid)
                    || !level.getFluidState(neighbor.set(position).move(Direction.SOUTH)).is(fluid);
            if (!boundary) {
                return VETO_FLUID_BOUNDARY;
            }
        }
        if (conditions.excludedBiome() != null && level.getBiome(position).is(conditions.excludedBiome())) {
            return VETO_EXCLUDED_BIOME;
        }
        return VETO_NONE;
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
