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

package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import static com.teammoeg.frostedheart.content.climate.WorldTemperature.BlockTemperatureUse.SURROUNDINGS;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.network.FHRequestInfraredViewDataSyncPacket;
import com.teammoeg.frostedheart.content.climate.network.InfraredNaturalClimate;
import com.teammoeg.frostedheart.content.climate.thermal.consumer.TownThermalProjection;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticFieldIndex;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.AirFieldCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MinecraftThermalChunkAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.PendingHeatCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftSignatureCapture;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.query.ThermalEnvironmentSample;
import com.teammoeg.frostedheart.content.climate.thermal.radiation.RadiationService;
import com.teammoeg.frostedheart.content.climate.thermal.radiation.minecraft.BlockRadiationIndex;
import com.teammoeg.frostedheart.content.climate.thermal.radiation.minecraft.MinecraftRadiationOcclusion;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftEnvironmentCapture;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftPhaseController;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftThermalSectionAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.ThermalSectionTracker;
import com.teammoeg.frostedheart.content.climate.thermal.solver.NaturalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalDiagnostics;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.BlockStatePhysicalSource;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.ThermalSourceRegistry;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntToDoubleFunction;
import java.util.function.LongPredicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Main-thread Minecraft thermal runtime coordinator backed by a single-worker TiledThermalField.
 * Accepted frames and the section directory are mutated on the server thread only; queries and chunk
 * saves read accepted frames directly without blocking on the worker.
 */
public final class MinecraftThermalInput implements AutoCloseable {
    static final int CUT_INTERVAL_TICKS = 20;
    private static final int MAX_STEP_DT_TICKS = 60;
    static final int MAX_PUBLICATION_AGE_TICKS = 100;
    private static final int MAXIMUM_SECTIONS = 3_200;
    private static final int MAXIMUM_RADIATION_SECTIONS = 3_200;
    private static final int MAXIMUM_PHASE_MUTATIONS_PER_TICK = 8;
    private static final int MAX_DISCOVERY_CHUNKS_PER_TICK = 4;
    private static final int MAX_DISCOVERY_BLOCK_ENTITIES_PER_TICK = 64;
    private static final int MAX_DORMANT_ADMISSIONS_PER_TICK = 16;
    private static final int MAX_WORKER_RESTARTS = 3;
    private static final double SKY_REFERENCE_OPENING_AREA = 32.0D;
    private static final double LATERAL_FAR_FIELD_RADIUS_BLOCKS = 8.0D;
    private static final int ACTIVE_EMITTER_SNOW_OWNERSHIP_RADIUS_BLOCKS = 6;
    static final int GAMEPLAY_ITEM_ENVIRONMENT_SAMPLES_PER_TICK = 64;

    private static final ThermalMemoryBudget MEMORY = new ThermalMemoryBudget(() ->
            FHConfig.COMMON.THERMAL_RUNTIME.thermalMemoryTargetMiB.get() * 1024L * 1024L);
    private static final long RESOURCE_LOG_INTERVAL_NANOS = 60_000_000_000L;
    private static long nextResourceLogNanos = System.nanoTime();
    private static long reportedAdmissionRefusals;

    private static final RadiationService.Parameters RADIATION_PARAMETERS =
            new RadiationService.Parameters(
                    MAXIMUM_RADIATION_SECTIONS,
                    128,
                    64,
                    8,
                    24,
                    8,
                    256,
                    16.0D,
                    0.1D,
                    0.5D,
                    0.1D,
                    0.9D,
                    1.62D);

    private static final IdentityHashMap<ServerLevel, MinecraftThermalInput> ACTIVE = new IdentityHashMap<>();
    private static final IdentityHashMap<ServerLevel, StartupRetry> STARTUP_RETRIES = new IdentityHashMap<>();
    private static final AtomicLong NEXT_GENERATION = new AtomicLong(1_000L);
    private static final ThreadLocal<BlockPos.MutableBlockPos> DORMANT_QUERY_POSITION =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    private static final ThreadLocal<ThermalAnalyticFieldIndex.Sample> TOWN_FIELD_SAMPLE =
            ThreadLocal.withInitial(ThermalAnalyticFieldIndex.Sample::new);
    private static final ThreadLocal<MaterialSample> MATERIAL_SAMPLE =
            ThreadLocal.withInitial(MaterialSample::new);
    private static final ThreadLocal<MaterialSample> MATERIAL_EDIT_SAMPLE =
            ThreadLocal.withInitial(MaterialSample::new);
    private static InfraredCapture infraredCapture;

    static {
        MinecraftThermalLoadTelemetryBridge.register();
    }

    public record SourceDiscoveryStats(int pendingChunks, long completedChunks, long scannedBlockEntities) {
    }

    public record InfraredSnapshot(
            int centerChunkX,
            int centerChunkZ,
            int centerSectionY,
            long generation,
            int infraredEpoch,
            boolean readable,
            boolean full,
            long[] presence,
            long[] fieldPages,
            byte[][] brickRecords,
            long storedEpoch,
            long storedSampleTick,
            InfraredNaturalClimate natural, int networkBits) {
        public InfraredSnapshot(int centerChunkX, int centerChunkZ, int centerSectionY, long generation,
                int infraredEpoch, boolean readable, boolean full, long[] presence, long[] fieldPages,
                byte[][] brickRecords, long storedEpoch, long storedSampleTick) {
            this(centerChunkX, centerChunkZ, centerSectionY, generation, infraredEpoch, readable, full, presence,
                    fieldPages, brickRecords, storedEpoch, storedSampleTick, null, 16);
        }
    }

    private record PhaseIntent(long position, int stateId, byte branch) {
    }

    private static final class StartupRetry {
        final BlockPos center;
        long nextAttemptTick;
        int attempts;

        StartupRetry(BlockPos center, long nextAttemptTick) {
            this.center = center;
            this.nextAttemptTick = nextAttemptTick;
        }
    }

    private final ServerLevel level;
    private final Thread mainThread;
    private final long dimensionGeneration;
    private final MinecraftThermalProfiles.Snapshot profiles;
    private final ThermalAnalyticFieldIndex analyticFields;
    private final NaturalProfiles naturalProfiles = new NaturalProfiles();
    private final MinecraftEnvironmentCapture environment;
    private final ThermalSourceRegistry physicalSources;
    private final MinecraftPhaseController phaseController;
    private MinecraftRadiationOcclusion radiationOcclusion;
    private BlockRadiationIndex blockRadiation;
    private RadiationService radiation;
    private final ItemEnvironmentSampleCache itemEnvironmentCache =
            new ItemEnvironmentSampleCache(GAMEPLAY_ITEM_ENVIRONMENT_SAMPLES_PER_TICK);
    private final ThermalEnvironmentSample passiveScratch = new ThermalEnvironmentSample();
    private final ThermalEnvironmentSample townScratch = new ThermalEnvironmentSample();
    private final RadiationService.MutableSample radiationSample = new RadiationService.MutableSample();
    private final TiledThermalField.Sample airSampleScratch = new TiledThermalField.Sample();
    private final TiledThermalField.Sample materialSampleScratch = new TiledThermalField.Sample();
    private final TiledThermalField.SectionSnapshot saveSnapshotScratch = new TiledThermalField.SectionSnapshot();
    private final MaterialSectionState.CaptureScratch materialCaptureScratch = new MaterialSectionState.CaptureScratch();
    private final DormantChunkThermalState.CaptureScratch airCaptureScratch = new DormantChunkThermalState.CaptureScratch();
    private final BlockPos.MutableBlockPos townPosition = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos dormantPosition = new BlockPos.MutableBlockPos();
    private final LongArrayList saveSectionsScratch = new LongArrayList();
    private final int[] resyncSignaturesScratch = new int[4096];
    private int saveNaturalSectionX;
    private int saveNaturalSectionY;
    private int saveNaturalSectionZ;
    private final IntToDoubleFunction saveNaturalLookup;
    private static final int MAX_PENDING_PHASE_INTENTS_PER_TICK = 512;
    private final Set<ThermalSectionTracker> offThreadResyncOwners = ConcurrentHashMap.newKeySet();
    private final Set<LevelChunk> unloadFlushedChunks = Collections.newSetFromMap(new IdentityHashMap<>());
    private final ArrayDeque<PhaseIntent> pendingPhaseIntents = new ArrayDeque<>();
    private final LongOpenHashSet pendingPhaseIntentPositions = new LongOpenHashSet();
    private final LongLinkedOpenHashSet pendingSourceChunks = new LongLinkedOpenHashSet();
    private final LongLinkedOpenHashSet pendingDormantAdmissions = new LongLinkedOpenHashSet();
    private final LongLinkedOpenHashSet deferredDormantAdmissions = new LongLinkedOpenHashSet();
    private final Long2ByteOpenHashMap tickingChunks = new Long2ByteOpenHashMap();
    private final LongPredicate ticking = this::chunkTicks;
    private long lastBlockEntityPass = Long.MIN_VALUE;
    private boolean inThermalTick;
    private long nextDormantRetryTick;

    private TiledThermalField field;
    private ThermalDimensionWorker worker;
    private SectionResidencyManager residency;
    private ThermalSourceRegistry.CutStep inFlightCut;
    private long nextCutSequence = 1L;
    private long lastCutTick = Long.MIN_VALUE;
    private int infraredEpoch = 1;
    private int workerRestarts;
    private long lastMainTickNanos;
    private long completedDiscoveryChunks;
    private long scannedDiscoveryBlockEntities;
    private boolean closed;

    private enum AirReadSource {
        CURRENT,
        DORMANT,
        UNAVAILABLE
    }

    private MinecraftThermalInput(ServerLevel level, BlockPos center) {
        this.level = Objects.requireNonNull(level, "level");
        this.saveNaturalLookup = local -> {
            double natural = saveSnapshotScratch.naturalC[local];
            if (Double.isFinite(natural)) {
                return natural;
            }
            return WorldTemperature.naturalAir(this.level, dormantPosition.set(
                    (saveNaturalSectionX << 4) + (local & 15),
                    (saveNaturalSectionY << 4) + (local >>> 8),
                    (saveNaturalSectionZ << 4) + ((local >>> 4) & 15)));
        };
        this.mainThread = Thread.currentThread();
        this.dimensionGeneration = nextGeneration();
        this.profiles = MinecraftThermalProfiles.prepare();
        this.analyticFields = MinecraftGameplayFields.indexFor(level);
        long initialTick = level.getGameTime();
        MinecraftThermalProfiles.Tuning tuning = profiles.tuning();
        double skyConductance = tuning.farFieldConductanceWPerK() / SKY_REFERENCE_OPENING_AREA;
        double lateralSkyConductance = skyConductance > 0.0D
                ? tuning.airMixingWPerBlockK() / LATERAL_FAR_FIELD_RADIUS_BLOCKS
                : 0.0D;
        this.field = new TiledThermalField(
                MEMORY.createCategory(),
                profiles.signatures(),
                profiles.materials(),
                tuning.airHeatCapacityJPerBlockK(),
                tuning.airMixingWPerBlockK(),
                tuning.boundaryConductanceScale(),
                skyConductance,
                lateralSkyConductance,
                MAXIMUM_SECTIONS,
                initialTick,
                naturalProfiles);
        this.worker = new ThermalDimensionWorker(level.dimension().location().getPath(), field);
        this.environment = new MinecraftEnvironmentCapture(level, naturalProfiles);
        this.residency = new SectionResidencyManager(level, this, profiles, field, MEMORY, MAXIMUM_SECTIONS, environment);
        this.physicalSources = new ThermalSourceRegistry(level, profiles, tuning.campfire(), tuning.enableHeatSourceAirMixing());
        this.phaseController = new MinecraftPhaseController(level, profiles, MAXIMUM_PHASE_MUTATIONS_PER_TICK);
        createRadiation();
        for (var holder : level.getChunkSource().chunkMap.getChunks()) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(holder.getPos().x, holder.getPos().z);
            if (chunk != null) {
                enqueueSourceDiscovery(chunk);
            }
        }
        FHMain.LOGGER.info("Thermal runtime started (direct TiledThermalField), dimension={}", level.dimension().location());
    }

    /** Builds the radiation occlusion, block radiation index, and radiation service against the current residency manager. */
    private void createRadiation() {
        radiationOcclusion = new MinecraftRadiationOcclusion(level, residency, MAXIMUM_RADIATION_SECTIONS);
        blockRadiation = profiles.states().radiationEnabled()
                ? BlockRadiationIndex.tryCreate(
                        level,
                        residency,
                        profiles.states(),
                        MEMORY.createDimensionBudget(BlockRadiationIndex.projectedMaximumBytes(MAXIMUM_RADIATION_SECTIONS)),
                        MAXIMUM_RADIATION_SECTIONS)
                : null;
        radiation = RadiationService.tryCreate(
                RADIATION_PARAMETERS,
                physicalSources,
                blockRadiation,
                radiationOcclusion,
                MEMORY.createDimensionBudget(RadiationService.projectedMaximumBytes(RADIATION_PARAMETERS)));
    }

    private void tick() {
        ThermalDiagnostics.Observer stageObserver = ThermalDiagnostics.observer;
        boolean observeStage = stageObserver != null;
        if (observeStage) {
            stageObserver.stage("thermal_input_tick", true);
        }
        try {
            requireMainThread();
            if (closed) {
                return;
            }
            long started = System.nanoTime();
            try {
                inThermalTick = true;
                tickOpen();
            } finally {
                inThermalTick = false;
                lastMainTickNanos = System.nanoTime() - started;
            }
        } finally {
            if (observeStage) {
                stageObserver.stage("thermal_input_tick", false);
            }
        }
    }

    private void tickOpen() {
        ThermalDiagnostics.Observer diagnostics = ThermalDiagnostics.observer;
        if (diagnostics != null) {
            diagnostics.mainTick(level);
        }
        long gameTick = level.getGameTime();
        tickingChunks.clear();
        drainOffThreadResyncOwners(gameTick);

        if (worker.failure() != null) {
            handleWorkerFailure(gameTick);
            if (closed) {
                return;
            }
        }

        boolean committed = worker.consumeReady() && field.commit();
        if (committed) {
            infraredEpoch++;
            inFlightCut = null;
        }
        if (field.idle() && !worker.isStepInFlight()) {
            if (residency.hasPendingRetirements()) residency.flushPendingRetirements();
            if (residency.syncTickingChunks(gameTick)) infraredEpoch++;
            if (committed) {
                phaseController.syncFieldVetoes(field);
                phaseController.collectFromField(field, residency);
            }
        }

        physicalSources.drainDeferredBlockResyncs(gameTick);
        drainPendingSources(gameTick);
        physicalSources.syncTickingChunks(ticking, gameTick);
        admitPendingDormantChunks(gameTick);

        if (field.idle() && !worker.isStepInFlight()) {
            drainPhaseIntents();
            phaseController.syncFieldVetoes(field);
            environment.tick(gameTick, field);
            maybeStartNextCut(gameTick);
        }

        phaseController.tick(field, residency);
        if (blockRadiation != null) {
            blockRadiation.tick(gameTick);
        }
        reportResourcePressure();
    }

    private void maybeStartNextCut(long gameTick) {
        boolean needsBootstrap = field.tileCount() == 0 && physicalSources.hasSeedWork();
        boolean needsInitialCommit = lastCutTick == Long.MIN_VALUE;
        long fromTick = field.hasAdvancingSections() ? field.acceptedTick() : gameTick;
        boolean cutDue = needsBootstrap
                || needsInitialCommit
                || gameTick >= lastCutTick + CUT_INTERVAL_TICKS
                || gameTick - fromTick >= CUT_INTERVAL_TICKS;
        if (residency.hasPendingRetirements()) {
            residency.flushPendingRetirements();
        }
        if (!cutDue) {
            return;
        }
        unloadFlushedChunks.clear();
        if (needsBootstrap || needsInitialCommit || field.tileCount() == 0 || gameTick > fromTick) {
            physicalSources.refreshOutletRoutes(gameTick, ticking);
            physicalSources.maintainRadiantSurfaces();
        }
        residency.maintain(physicalSources, gameTick);
        if (!field.hasAdvancingSections()) {
            // Retained frames have no running clock. Never submit empty catch-up steps.
            lastCutTick = field.tileCount() == 0 ? Long.MIN_VALUE : gameTick;
            return;
        }
        fromTick = field.acceptedTick();
        long toTick = gameTick <= fromTick ? fromTick : Math.min(gameTick, fromTick + MAX_STEP_DT_TICKS);
        if (toTick == fromTick && !needsInitialCommit) {
            return;
        }
        ThermalSourceRegistry.CutStep cut = physicalSources.prepareCut(nextCutSequence++, fromTick, toTick, field);
        if (field.begin(cut)) {
            inFlightCut = cut;
            lastCutTick = toTick;
            if (!worker.submitStep()) {
                field.cancel();
                inFlightCut = null;
            }
        } else {
            cut.cancel();
        }
    }

    private void handleWorkerFailure(long gameTick) {
        FHMain.LOGGER.error("Recovering thermal worker after failure in dimension {}", level.dimension().location(), worker.failure());
        if (workerRestarts >= MAX_WORKER_RESTARTS) {
            close();
            STARTUP_RETRIES.put(level, new StartupRetry(BlockPos.ZERO, gameTick + 200L));
            return;
        }
        ThermalDimensionWorker failedWorker = worker;
        flushAllSectionsToDormant(gameTick, false);
        if (inFlightCut != null && field.idle()) {
            inFlightCut.cancel();
        }
        inFlightCut = null;
        workerRestarts++;
        try {
            failedWorker.close();
            MinecraftThermalProfiles.Tuning tuning = profiles.tuning();
            double skyConductance = tuning.farFieldConductanceWPerK() / SKY_REFERENCE_OPENING_AREA;
            double lateralSkyConductance = skyConductance > 0.0D
                    ? tuning.airMixingWPerBlockK() / LATERAL_FAR_FIELD_RADIUS_BLOCKS
                    : 0.0D;
            field = new TiledThermalField(
                    MEMORY.createCategory(),
                    profiles.signatures(),
                    profiles.materials(),
                    tuning.airHeatCapacityJPerBlockK(),
                    tuning.airMixingWPerBlockK(),
                    tuning.boundaryConductanceScale(),
                    skyConductance,
                    lateralSkyConductance,
                    MAXIMUM_SECTIONS,
                    gameTick,
                    naturalProfiles);
            worker = new ThermalDimensionWorker(level.dimension().location().getPath(), field);
            environment.resetWindScale();
            if (radiation != null) {
                radiation.close();
                radiation = null;
            }
            if (blockRadiation != null) {
                blockRadiation.close();
                blockRadiation = null;
            }
            residency.close();
            environment.close();
            residency = new SectionResidencyManager(level, this, profiles, field, MEMORY, MAXIMUM_SECTIONS, environment);
            createRadiation();
            physicalSources.markAllRadiantSurfacesDirty();
            phaseController.clear();
            infraredEpoch++;
            lastCutTick = Long.MIN_VALUE;
        } catch (RuntimeException failure) {
            FHMain.LOGGER.error("Failed to restart thermal worker for dimension {}", level.dimension().location(), failure);
            close();
            STARTUP_RETRIES.put(level, new StartupRetry(BlockPos.ZERO, gameTick + 200L));
        }
    }

    private void drainOffThreadResyncOwners(long gameTick) {
        if (offThreadResyncOwners.isEmpty()) {
            return;
        }
        Iterator<ThermalSectionTracker> iterator = offThreadResyncOwners.iterator();
        while (iterator.hasNext()) {
            ThermalSectionTracker owner = iterator.next();
            iterator.remove();
            if (owner != null && owner.isValid()) {
                owner.requestFullResync();
                invalidateSectionDependents(owner.sectionKey(), gameTick);
            }
        }
    }

    private void drainPhaseIntents() {
        while (!pendingPhaseIntents.isEmpty()) {
            PhaseIntent intent = pendingPhaseIntents.removeFirst();
            pendingPhaseIntentPositions.remove(intent.position());
            if (field.forcePhaseIntent(intent.position(), intent.stateId(), intent.branch())) {
                phaseController.onPhaseForced(intent.position());
            }
        }
    }

    private void enqueueSourceDiscovery(LevelChunk chunk) {
        if (!closed && chunk != null) {
            pendingSourceChunks.add(chunk.getPos().toLong());
        }
    }

    private void drainPendingSources(long gameTick) {
        if (pendingSourceChunks.isEmpty()) {
            return;
        }
        int chunksBudget = MAX_DISCOVERY_CHUNKS_PER_TICK;
        int beBudget = MAX_DISCOVERY_BLOCK_ENTITIES_PER_TICK;
        while (chunksBudget-- > 0 && beBudget > 0 && !pendingSourceChunks.isEmpty()) {
            long chunkKey = pendingSourceChunks.removeFirstLong();
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey));
            if (chunk == null) {
                continue;
            }
            for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                scannedDiscoveryBlockEntities++;
                BlockState state = chunk.getBlockState(pos);
                if (isEmittingBlockSource(state)) {
                    physicalSources.resyncBlock(pos.getX(), pos.getY(), pos.getZ(), state, gameTick);
                }
                beBudget--;
            }
            DormantChunkThermalState dormant = dormantState(chunk);
            if (dormant != null) {
                PendingHeatCheckpoint cold = dormant.coldPending();
                if (cold != null && !cold.empty()) {
                    physicalSources.restorePendingCheckpoint(cold, gameTick, dormantHalfLifeSeconds());
                    dormant.acceptedColdPending(cold);
                }
                deferredDormantAdmissions.remove(chunkKey);
                pendingDormantAdmissions.add(chunkKey);
            }
            completedDiscoveryChunks++;
        }
    }

    /** Retry evicted records through the existing bounded queue, never by evicting another tile. */
    void deferEvictedHeat(long chunkKey) {
        if (!profiles.tuning().enableDormantThermalDecay()) {
            deferredDormantAdmissions.add(chunkKey);
        }
    }

    /** A frozen latent record needs an actual solver step before a later random tick can finish it. */
    public static void requestPhaseAdmission(ServerLevel level, LevelChunk chunk, BlockPos position) {
        MinecraftThermalInput runtime = start(level, position);
        if (runtime != null) runtime.pendingDormantAdmissions.add(chunk.getPos().toLong());
    }

    /** Stored heat waits here while a step runs, because a busy field cannot take new sections. */
    private void admitPendingDormantChunks(long gameTick) {
        if (!field.idle() || worker.isStepInFlight()) {
            return;
        }
        // Back off under pressure. A failed chunk cannot consume the rest of this tick's budget.
        if (!deferredDormantAdmissions.isEmpty() && gameTick >= nextDormantRetryTick) {
            int retries = Math.min(MAX_DORMANT_ADMISSIONS_PER_TICK, deferredDormantAdmissions.size());
            while (retries-- > 0) pendingDormantAdmissions.add(deferredDormantAdmissions.removeFirstLong());
            nextDormantRetryTick = gameTick + CUT_INTERVAL_TICKS;
        }
        int budget = MAX_DORMANT_ADMISSIONS_PER_TICK;
        while (budget-- > 0 && !pendingDormantAdmissions.isEmpty()) {
            long chunkKey = pendingDormantAdmissions.removeFirstLong();
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey));
            if (chunk != null && !residency.admitDormantChunk(chunk, dormantState(chunk), gameTick)) {
                deferredDormantAdmissions.add(chunkKey);
            }
        }
    }

    private AirReadSource sampleAir(double x, double y, double z, long gameTick, int maximumAgeTicks, ThermalEnvironmentSample out) {
        if (field.sampleAir(x, y, z, airSampleScratch)) {
            long age = gameTick - airSampleScratch.sampleTick();
            if (age >= 0L && (age <= maximumAgeTicks || airSampleScratch.frozen())) {
                out.setAir(airSampleScratch.temperatureC(), airSampleScratch.sampleTick(), 8, false);
                return AirReadSource.CURRENT;
            }
        }
        double dormant = dormantTemperatureAt(level, x, y, z, gameTick, dormantPosition);
        if (Double.isFinite(dormant)) {
            out.setAir(dormant);
            return AirReadSource.DORMANT;
        }
        return AirReadSource.UNAVAILABLE;
    }

    private void sampleRadiation(ServerPlayer player, ThermalEnvironmentSample out) {
        if (radiation == null) {
            return;
        }
        radiation.samplePlayer(
                receiverKey(player),
                player.getId() & Integer.MAX_VALUE,
                player.getX(),
                player.getY(),
                player.getEyeY(),
                player.getZ(),
                radiationSample);
        out.setRadiation(radiationSample.radiantFluxWPerM2());
    }

    boolean flushSectionToDormant(LevelChunk chunk, long sectionKey, long bricks, long gameTick) {
        if (bricks == 0L || !field.snapshot(sectionKey, saveSnapshotScratch)) {
            return false;
        }
        ThermalSectionTracker tracker = residency.tracker(sectionKey);
        overlayTrackerEdits(tracker, saveSnapshotScratch);
        int sectionX = SectionPos.x(sectionKey);
        int sectionY = SectionPos.y(sectionKey);
        int sectionZ = SectionPos.z(sectionKey);
        DormantChunkThermalState previousState = dormantState(chunk);
        DormantChunkThermalState state = previousState != null
                ? previousState
                : new DormantChunkThermalState(chunk.getMinSection(), chunk.getSections().length);
        dormantPosition.set(
                SectionPos.sectionToBlockCoord(sectionX) + 8,
                SectionPos.sectionToBlockCoord(sectionY) + 8,
                SectionPos.sectionToBlockCoord(sectionZ) + 8);
        double natural = WorldTemperature.naturalAir(level, dormantPosition);
        double airNatural = state.captureNatural(sectionY, saveSnapshotScratch.sampleTick, natural);
        AirFieldCheckpoint capturedAir = field.captureAir(sectionKey, bricks, natural, saveSnapshotScratch);
        DormantChunkThermalState.SectionEntry airEntry = capturedAir == null
                ? null
                : new DormantChunkThermalState.SectionEntry(saveSnapshotScratch.sampleTick, airNatural, capturedAir);
        double rate = DormantThermalCooling.rate(dormantHalfLifeSeconds());
        boolean airChanged = state.mergeAir(sectionY, airEntry, bricks, saveSnapshotScratch.sampleTick, airNatural, rate, airCaptureScratch);
        saveNaturalSectionX = sectionX;
        saveNaturalSectionY = sectionY;
        saveNaturalSectionZ = sectionZ;
        MaterialSectionState capturedMaterials = MaterialSectionState.captureCells(
                saveSnapshotScratch.signatures,
                saveSnapshotScratch.enthalpyJ,
                saveSnapshotScratch.branches,
                saveSnapshotScratch.sampleTick,
                profiles.signatures(),
                profiles.materials(),
                materialCaptureScratch,
                bricks,
                saveNaturalLookup);
        boolean matChanged = state.mergeMaterials(sectionY, capturedMaterials, bricks);
        if (state.isEmpty()) {
            if (previousState != null) {
                setDormantState(chunk, null);
                return true;
            }
            return false;
        }
        if (previousState == null) {
            setDormantState(chunk, state);
        }
        DormantThermalMaintenance.track(chunk);
        return airChanged || matChanged || previousState == null;
    }

    private void overlayTrackerEdits(ThermalSectionTracker tracker, TiledThermalField.SectionSnapshot snapshot) {
        if (tracker == null || !tracker.hasPendingEdits()) {
            return;
        }
        if (tracker.isFullResyncRequested()) {
            MinecraftSignatureCapture.capture(tracker.section(), profiles.states(), resyncSignaturesScratch);
            for (int local = 0; local < 4096; local++) {
                if (snapshot.signatures[local] != resyncSignaturesScratch[local]) {
                    field.projectSnapshotCell(snapshot, local, resyncSignaturesScratch[local], TiledThermalField.Change.REPLACEMENT);
                }
            }
            return;
        }
        var edits = tracker.pendingSignatures();
        if (edits != null) {
            var it = edits.int2IntEntrySet().fastIterator();
            while (it.hasNext()) {
                var entry = it.next();
                int local = entry.getIntKey();
                int nextSig = entry.getIntValue();
                byte cause = tracker.pendingCauseAt(local);
                field.projectSnapshotCell(snapshot, local, nextSig, SectionResidencyManager.toFieldChange(cause));
            }
        }
    }

    private boolean flushChunkToDormant(LevelChunk chunk, long gameTick) {
        return flushChunkToDormant(chunk, gameTick, false);
    }

    private boolean flushChunkToDormant(LevelChunk chunk, long gameTick, boolean preserveAsCold) {
        long chunkKey = chunk.getPos().toLong();
        boolean changed = false;
        saveSectionsScratch.clear();
        field.forEachSectionInChunk(chunkKey, saveSectionsScratch::add);
        for (int i = 0; i < saveSectionsScratch.size(); i++) {
            long sec = saveSectionsScratch.getLong(i);
            long bricks = field.allocatedBricks(sec);
            if (bricks != 0L && flushSectionToDormant(chunk, sec, bricks, gameTick)) {
                changed = true;
            }
        }
        PendingHeatCheckpoint livePending = physicalSources.capturePendingForChunk(chunkKey, gameTick, inFlightCut);
        DormantChunkThermalState state = dormantState(chunk);
        PendingHeatCheckpoint existingCold = state == null ? PendingHeatCheckpoint.EMPTY : state.coldPending();
        PendingHeatCheckpoint combinedPending = PendingHeatCheckpoint.merge(existingCold, livePending);
        PendingHeatCheckpoint nextCold = preserveAsCold ? combinedPending : existingCold;
        if (!combinedPending.empty()) {
            if (state == null) {
                state = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSections().length);
                setDormantState(chunk, state);
                changed = true;
            }
            if (state.pending() != combinedPending || state.coldPending() != nextCold) {
                changed = true;
            }
            state.setPending(combinedPending, nextCold, 0L);
        } else if (state != null) {
            if (!state.pending().empty() || !state.coldPending().empty()) {
                changed = true;
            }
            state.setPending(PendingHeatCheckpoint.EMPTY, PendingHeatCheckpoint.EMPTY, 0L);
            if (state.isEmpty()) {
                setDormantState(chunk, null);
                changed = true;
            }
        }
        return changed;
    }

    private void invalidateSectionDependents(long sectionKey, long gameTick) {
        physicalSources.invalidateSection(sectionKey, gameTick);
        phaseController.onSectionResynced(sectionKey);
        if (blockRadiation != null) {
            blockRadiation.onSectionIdentityReplaced(sectionKey);
        }
    }

    void onSectionRetired(long sectionKey) {
        phaseController.onSectionRetired(sectionKey);
    }

    void onBricksDropped(long sectionKey, long droppedBricksMask) {
        phaseController.onBricksDropped(sectionKey, droppedBricksMask);
    }

    @Override
    public void close() {
        requireMainThread();
        if (closed) {
            return;
        }
        closed = true;
        flushAllSectionsToDormant(level.getGameTime(), true);
        offThreadResyncOwners.clear();
        unloadFlushedChunks.clear();
        pendingPhaseIntents.clear();
        pendingPhaseIntentPositions.clear();
        phaseController.clear();
        pendingSourceChunks.clear();
        pendingDormantAdmissions.clear();
        deferredDormantAdmissions.clear();
        nextDormantRetryTick = 0L;
        worker.close();
        inFlightCut = null;
        residency.close();
        physicalSources.close();
        if (blockRadiation != null) {
            blockRadiation.close();
        }
        environment.close();
        if (radiation != null) {
            radiation.close();
        }
        itemEnvironmentCache.clear();
        synchronized (ACTIVE) {
            ACTIVE.remove(level, this);
        }
    }

    private void flushAllSectionsToDormant(long gameTick, boolean preserveAsCold) {
        it.unimi.dsi.fastutil.longs.LongArrayList sections = new it.unimi.dsi.fastutil.longs.LongArrayList();
        field.forEachSection(sections::add);
        it.unimi.dsi.fastutil.longs.LongOpenHashSet chunks = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        for (int i = 0; i < sections.size(); i++) {
            long sec = sections.getLong(i);
            chunks.add(ChunkPos.asLong(SectionPos.x(sec), SectionPos.z(sec)));
        }
        physicalSources.forEachPendingChunk(inFlightCut, chunks::add);
        var it = chunks.iterator();
        while (it.hasNext()) {
            long chunkKey = it.nextLong();
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey));
            if (chunk != null && flushChunkToDormant(chunk, gameTick, preserveAsCold)) {
                chunk.setUnsaved(true);
            }
        }
    }

    // --- Public & package-private static entry points ---

    public static SourceDiscoveryStats sourceDiscoveryStats(ServerLevel level) {
        MinecraftThermalInput input = active(level);
        if (input == null) {
            return new SourceDiscoveryStats(0, 0L, 0L);
        }
        return new SourceDiscoveryStats(
                input.pendingSourceChunks.size(),
                input.completedDiscoveryChunks,
                input.scannedDiscoveryBlockEntities);
    }

    static TiledThermalField liveFieldForObservation(ServerLevel level) {
        MinecraftThermalInput input = active(level);
        return input == null ? null : input.field;
    }

    static long thermalBudgetUsedBytes() {
        return MEMORY.usedBytes();
    }

    static long thermalBudgetLimitBytes() {
        return MEMORY.limitBytes();
    }

    static long thermalBudgetPeakBytes() {
        return MEMORY.peakUsedBytes();
    }

    static long thermalBudgetRefusals() {
        return MEMORY.admissionRefusals();
    }

    static long observedMainTickNanos(ServerLevel level) {
        MinecraftThermalInput input = active(level);
        return input == null ? 0L : input.lastMainTickNanos;
    }

    static int enabledPhysicalSourceCount(ServerLevel level) {
        MinecraftThermalInput input = active(level);
        return input == null ? 0 : input.physicalSources.enabledCount();
    }

    static String describeWorkerProgress(ServerLevel level) {
        MinecraftThermalInput input = active(level);
        if (input == null) {
            return "inactive";
        }
        return "tiles=" + input.field.tileCount()
                + ",steps=" + input.worker.completedSteps()
                + ",stepMs=" + (input.worker.totalStepNanos() / 1_000_000L);
    }

    public static double samplePlayerAirTemperature(
            ServerPlayer player, double naturalTemperatureC, ThermalEnvironmentSample out) {
        ThermalDiagnostics.Observer stageObserver = ThermalDiagnostics.observer;
        if (stageObserver != null) {
            stageObserver.stage("thermal_player_query", true);
        }
        try {
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(out, "out").clear();
            if (!Double.isFinite(naturalTemperatureC)) {
                return naturalTemperatureC;
            }
            MinecraftThermalInput input = active(player.serverLevel());
            if (input == null) {
                input = start(player.serverLevel(), player.blockPosition());
            }
            if (input == null) {
                ThermalAnalyticFieldIndex fields = MinecraftGameplayFields.existing(player.serverLevel());
                double composed = fields == null
                        ? naturalTemperatureC
                        : fields.compose(player.getX(), player.getEyeY(), player.getZ(), naturalTemperatureC, naturalTemperatureC);
                if (Double.compare(composed, naturalTemperatureC) != 0) {
                    out.setComposedAir(composed);
                }
                return composed;
            }
            AirReadSource source = input.sampleAir(
                    player.getX(), player.getEyeY(), player.getZ(),
                    player.serverLevel().getGameTime(), MAX_PUBLICATION_AGE_TICKS, out);
            ThermalDiagnostics.Observer diagnostics = ThermalDiagnostics.observer;
            if (diagnostics != null) {
                diagnostics.playerAirSampled(player, out, source.name());
            }
            input.sampleRadiation(player, out);
            double base = out.airAvailable() ? out.airTemperatureC() : naturalTemperatureC;
            double composed = input.analyticFields.compose(
                    player.getX(), player.getEyeY(), player.getZ(), naturalTemperatureC, base);
            if (Double.compare(composed, base) != 0) {
                out.setComposedAir(composed);
            }
            return composed;
        } finally {
            if (stageObserver != null) {
                stageObserver.stage("thermal_player_query", false);
            }
        }
    }

    public static double sampleAirTemperature(
            LevelReader level, BlockPos position, double naturalTemperatureC) {
        ThermalDiagnostics.Observer stageObserver = ThermalDiagnostics.observer;
        if (stageObserver != null) {
            stageObserver.stage("thermal_passive_query", true);
        }
        try {
            if (!(level instanceof ServerLevel server)
                    || !Double.isFinite(naturalTemperatureC)
                    || !server.getServer().isSameThread()) {
                return naturalTemperatureC;
            }
            MinecraftThermalInput input = active(server);
            double base;
            if (input == null) {
                double dormant = dormantTemperature(
                        server, position.getX(), position.getY(), position.getZ(),
                        server.getGameTime(), DORMANT_QUERY_POSITION.get());
                base = Double.isFinite(dormant) ? dormant : naturalTemperatureC;
            } else {
                ThermalEnvironmentSample out = input.passiveScratch;
                out.clear();
                input.sampleAir(
                        position.getX() + 0.5D, position.getY() + 0.5D, position.getZ() + 0.5D,
                        server.getGameTime(), MAX_PUBLICATION_AGE_TICKS, out);
                base = out.airAvailable() ? out.airTemperatureC() : naturalTemperatureC;
            }
            ThermalAnalyticFieldIndex fields = input == null ? MinecraftGameplayFields.existing(server) : input.analyticFields;
            if (fields == null || fields.isEmpty()) {
                return base;
            }
            return fields.compose(position.getX() + 0.5D, position.getY() + 0.5D, position.getZ() + 0.5D, naturalTemperatureC, base);
        } finally {
            if (stageObserver != null) {
                stageObserver.stage("thermal_passive_query", false);
            }
        }
    }

    public static void sampleDroppedItemAirAndRadiation(
            ItemEntity entity, double naturalTemperatureC, ThermalEnvironmentSample out) {
        Objects.requireNonNull(entity, "entity");
        if (!(entity.level() instanceof ServerLevel server)) {
            out.clear();
            return;
        }
        sampleReservoirAirAndRadiation(
                server,
                receiverKey(entity),
                entity.getId() & Integer.MAX_VALUE,
                entity.getX(),
                entity.getY() + entity.getBbHeight() * 0.5D,
                entity.getZ(),
                naturalTemperatureC,
                out);
    }

    public static void samplePlacedReservoirAirAndRadiation(
            ServerLevel server, BlockPos position, double naturalTemperatureC, ThermalEnvironmentSample out) {
        sampleReservoirAirAndRadiation(
                server,
                position.asLong(),
                0,
                position.getX() + 0.5D,
                position.getY() + 0.3125D,
                position.getZ() + 0.5D,
                naturalTemperatureC,
                out);
    }

    private static void sampleReservoirAirAndRadiation(
            ServerLevel server, long receiverIdentity, int receiverGeneration,
            double x, double y, double z, double naturalTemperatureC, ThermalEnvironmentSample out) {
        ThermalDiagnostics.Observer stageObserver = ThermalDiagnostics.observer;
        if (stageObserver != null) {
            stageObserver.stage("thermal_item_query", true);
        }
        try {
            Objects.requireNonNull(out, "out").clear();
            if (!server.getServer().isSameThread() || !Double.isFinite(naturalTemperatureC)) {
                return;
            }
            MinecraftThermalInput input = active(server);
            long tick = server.getGameTime();
            if (input == null) {
                double dormant = dormantTemperatureAt(server, x, y, z, tick, DORMANT_QUERY_POSITION.get());
                if (Double.isFinite(dormant)) {
                    out.setAir(dormant);
                }
            } else {
                int quarterX = floorQuarter(x);
                int quarterY = floorQuarter(y);
                int quarterZ = floorQuarter(z);
                int cached = input.itemEnvironmentCache.find(tick, quarterX, quarterY, quarterZ);
                if (cached >= 0) {
                    input.itemEnvironmentCache.copyTo(cached, out);
                    double rad = out.radiantFluxWPerM2();
                    out.clear();
                    input.sampleAir(x, y, z, tick, MAX_PUBLICATION_AGE_TICKS, out);
                    out.setRadiation(rad);
                } else {
                    input.sampleAir(x, y, z, tick, MAX_PUBLICATION_AGE_TICKS, out);
                    if (input.radiation != null) {
                        input.radiation.sampleItem(receiverIdentity, receiverGeneration, x, y, z, input.radiationSample);
                        out.setRadiation(input.radiationSample.radiantFluxWPerM2());
                    }
                    input.itemEnvironmentCache.store(quarterX, quarterY, quarterZ, out);
                }
            }
            double base = out.airAvailable() ? out.airTemperatureC() : naturalTemperatureC;
            ThermalAnalyticFieldIndex fields = input == null ? MinecraftGameplayFields.existing(server) : input.analyticFields;
            out.setComposedAir(fields == null ? base : fields.compose(x, y, z, naturalTemperatureC, base));
        } finally {
            if (stageObserver != null) {
                stageObserver.stage("thermal_item_query", false);
            }
        }
    }

    public static double sampleWeightedAirTemperature(
            LevelAccessor level, TownThermalProjection projection, double naturalTemperatureC) {
        ThermalDiagnostics.Observer stageObserver = ThermalDiagnostics.observer;
        if (stageObserver != null) {
            stageObserver.stage("thermal_town_query", true);
        }
        try {
            if (!(level instanceof ServerLevel server)
                    || projection.voxelCount() == 0
                    || !Double.isFinite(naturalTemperatureC)
                    || !server.getServer().isSameThread()) {
                return naturalTemperatureC;
            }
            MinecraftThermalInput input = active(server);
            ThermalAnalyticFieldIndex fields = input == null ? MinecraftGameplayFields.existing(server) : input.analyticFields;
            ThermalAnalyticFieldIndex.Sample fieldSample = fields == null || fields.isEmpty() ? null : TOWN_FIELD_SAMPLE.get();
            int totalWeight = 0;
            double total = 0.0D;
            for (long key : projection.groupKeys()) {
                int weight = projection.weight(key);
                if (weight <= 0) {
                    continue;
                }
                int x = projection.representativeX(key);
                int y = projection.representativeY(key);
                int z = projection.representativeZ(key);
                if (fieldSample != null) {
                    fields.sample(x + 0.5D, y + 0.5D, z + 0.5D, fieldSample);
                }
                double natural = Double.NaN;
                double base;
                if (input != null) {
                    ThermalEnvironmentSample out = input.townScratch;
                    out.clear();
                    input.sampleAir(x + 0.5D, y + 0.5D, z + 0.5D, server.getGameTime(), MAX_PUBLICATION_AGE_TICKS, out);
                    if (out.airAvailable()) {
                        base = out.airTemperatureC();
                    } else {
                        input.townPosition.set(x, y, z);
                        base = natural = WorldTemperature.naturalAir(server, input.townPosition);
                    }
                } else {
                    double dormant = dormantTemperature(server, x, y, z, server.getGameTime(), DORMANT_QUERY_POSITION.get());
                    base = Double.isFinite(dormant)
                            ? dormant
                            : (natural = WorldTemperature.naturalAir(server, DORMANT_QUERY_POSITION.get().set(x, y, z)));
                }
                if (fieldSample != null) {
                    if (fieldSample.requiresNatural() && !Double.isFinite(natural)) {
                        natural = WorldTemperature.naturalAir(server, DORMANT_QUERY_POSITION.get().set(x, y, z));
                    }
                    base = fieldSample.compose(natural, base);
                }
                total += base * weight;
                totalWeight += weight;
            }
            return totalWeight == 0 ? naturalTemperatureC : total / totalWeight;
        } finally {
            if (stageObserver != null) {
                stageObserver.stage("thermal_town_query", false);
            }
        }
    }

    public static List<ThermalAnalyticField> analyticFieldsAt(ServerLevel level, BlockPos position) {
        if (!level.getServer().isSameThread()) {
            return List.of();
        }
        ThermalAnalyticFieldIndex fields = MinecraftGameplayFields.existing(level);
        return fields == null
                ? List.of()
                : fields.fieldsAt(position.getX() + 0.5D, position.getY() + 0.5D, position.getZ() + 0.5D);
    }

    public static boolean hasAnalyticFieldAt(ServerLevel level, BlockPos position) {
        if (!level.getServer().isSameThread()) {
            return false;
        }
        ThermalAnalyticFieldIndex fields = MinecraftGameplayFields.existing(level);
        return fields != null && fields.appliesAt(position.getX() + 0.5D, position.getY() + 0.5D, position.getZ() + 0.5D);
    }

    public static InfraredSnapshot captureInfraredSnapshot(
            ServerPlayer player, FHRequestInfraredViewDataSyncPacket request) {
        return captureInfraredSnapshot(player, request.forceFull(), request.knownGeneration(), request.knownCenter(),
                request.lastEpoch(), request.knownPresence(), request.knownReadable(), request.knownFieldPages(),
                request.knownStoredEpoch(), request.knownStoredSampleTick(), request.knownDisplayRequestId(),
                request.requestId(), request.knownNaturalRevision());
    }

    public static InfraredSnapshot captureInfraredSnapshot(
            ServerPlayer player, boolean forceFull, long knownGeneration, long knownCenter, int lastEpoch,
            long[] knownPresence, boolean knownReadable, long[] knownFieldPages,
            long knownStoredEpoch, long knownStoredSampleTick) {
        return captureInfraredSnapshot(player, forceFull, knownGeneration, knownCenter, lastEpoch, knownPresence,
                knownReadable, knownFieldPages, knownStoredEpoch, knownStoredSampleTick, -1, -1,
                InfraredNaturalClimate.UNTRACKED);
    }

    private static InfraredSnapshot captureInfraredSnapshot(
            ServerPlayer player, boolean forceFull, long knownGeneration, long knownCenter, int lastEpoch,
            long[] knownPresence, boolean knownReadable, long[] knownFieldPages,
            long knownStoredEpoch, long knownStoredSampleTick, int knownDisplayRequestId, int requestId,
            long knownNaturalRevision) {
        if (knownPresence.length != InfraredCapture.INFRARED_PRESENCE_WORDS
                || (knownFieldPages.length != 0 && knownFieldPages.length != InfraredCapture.INFRARED_PRESENCE_WORDS)) {
            throw new IllegalArgumentException("infrared presence requires 12 words");
        }
        if (infraredCapture == null) {
            infraredCapture = new InfraredCapture();
        }
        MinecraftThermalInput input = active(player.serverLevel());
        return infraredCapture.capture(
                input == null ? null : input.field,
                input == null ? null : input.residency,
                input == null ? 0L : input.dimensionGeneration,
                input == null ? 0 : input.infraredEpoch,
                player, forceFull, knownGeneration, knownCenter, lastEpoch, knownPresence, knownReadable,
                knownFieldPages, knownStoredEpoch, knownStoredSampleTick, knownDisplayRequestId, requestId,
                knownNaturalRevision);
    }

    static InfraredDisplayCache.Statistics infraredDisplayStatistics() {
        return infraredCapture == null ? new InfraredDisplayCache.Statistics(0, 0, 0) : infraredCapture.displayStatistics();
    }

    public static void keepInfraredTransferActive(ServerLevel level) {
        // Accepted frames are always readable directly on the main thread; no lease renewal needed.
    }

    public static double materialTemperature(ServerLevel level, BlockPos position) {
        return materialTemperature(level, position, null);
    }

    public static double materialTemperature(ServerLevel level, BlockPos position, @Nullable MaterialSample material) {
        return materialTemperature(level, null, position, material);
    }

    public static double materialTemperature(
            ServerLevel level, @Nullable LevelChunk chunk, BlockPos position, @Nullable MaterialSample material) {
        MaterialSample sample = material == null ? MATERIAL_SAMPLE.get() : material;
        return readMaterial(level, chunk, position, sample, false)
                ? composeMaterialTemperature(level, position, sample.temperatureC())
                : Double.NaN;
    }

    public static boolean sampleMaterialTemperature(ServerLevel level, BlockPos position, MaterialSample out) {
        return readMaterial(level, position, out, false);
    }

    public static double sampleMaterialTemperatureWithEstimate(ServerLevel level, BlockPos position) {
        return sampleMaterialTemperatureWithEstimate(level, position, MATERIAL_SAMPLE.get());
    }

    public static double sampleMaterialTemperatureWithEstimate(ServerLevel level, BlockPos position, MaterialSample out) {
        readMaterial(level, position, out, true);
        return out.source() == MaterialSample.Source.ESTIMATED
                ? out.temperatureC()
                : composeMaterialTemperature(level, position, out.temperatureC());
    }

    private static double composeMaterialTemperature(ServerLevel level, BlockPos position, double base) {
        if (!Double.isFinite(base)) {
            return base;
        }
        ThermalAnalyticFieldIndex fields = MinecraftGameplayFields.existing(level);
        if (fields == null || fields.isEmpty()) {
            return base;
        }
        return fields.compose(
                position.getX() + 0.5D, position.getY() + 0.5D, position.getZ() + 0.5D,
                WorldTemperature.naturalAir(level, position), base);
    }

    public static double materialMeltProgress(ServerLevel level, BlockPos position) {
        MaterialSample sample = MATERIAL_SAMPLE.get();
        readMaterial(level, position, sample, true);
        if (sample.branch() != MaterialThermalLaw.HEATING) {
            return -1.0D;
        }
        MaterialThermalLaw law = sample.law();
        if (law == null || law.heating() == null) {
            return -1.0D;
        }
        return law.heating().progress(sample.enthalpyJ());
    }

    public static double materialTemperatureEstimate(ServerLevel level, BlockPos position) {
        return sampleMaterialTemperatureWithEstimate(level, position, MATERIAL_SAMPLE.get());
    }

    public static double coolingTransitionEnergyJ(BlockState state) {
        MaterialThermalLaw law = MinecraftThermalProfiles.materialLaw(state);
        if (law == null || law.cooling() == null) {
            return Double.NaN;
        }
        return law.cooling().sourceEnthalpyJ() - law.cooling().targetEnthalpyJ();
    }

    public static double materialPhaseRepairConductanceWPerK(BlockState state) {
        MaterialThermalLaw law = MinecraftThermalProfiles.materialLaw(state);
        if (law == null) {
            return 0.0D;
        }
        return DormantThermalCooling.rate(MinecraftThermalProfiles.dormantPhaseMaterialHalfLifeSeconds())
                * law.capacityJPerK();
    }

    private static boolean readMaterial(ServerLevel level, BlockPos position, MaterialSample out, boolean estimate) {
        return readMaterial(level, null, position, out, estimate);
    }

    private static boolean readMaterial(
            ServerLevel level, @Nullable LevelChunk knownChunk, BlockPos position, MaterialSample out, boolean estimate) {
        ThermalDiagnostics.Observer stageObserver = ThermalDiagnostics.observer;
        if (stageObserver != null) {
            stageObserver.stage("thermal_material_query", true);
        }
        try {
            out.clear();
            if (level.getServer() != null && !level.getServer().isSameThread()) {
                if (estimate) {
                    out.estimate((float) WorldTemperature.naturalAir(level, position));
                }
                return false;
            }
            MinecraftThermalInput input = active(level);
            int x = position.getX();
            int y = position.getY();
            int z = position.getZ();
            long section = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
            int block = (x & 15) | (z & 15) << 4 | (y & 15) << 8;
            if (input != null && input.field.hasPublishedSection(section)) {
                ThermalSectionTracker tracker = input.residency.tracker(section);
                if ((tracker == null || !tracker.hasPendingEditAt(block))
                        && input.field.read(position.asLong(), true, input.materialSampleScratch)) {
                    TiledThermalField.Sample live = input.materialSampleScratch;
                    out.setLive(live.enthalpyJ(), live.law(), live.branch(), live.sampleTick(), live.requestSequence());
                    return true;
                }
            }
            LevelChunk chunk = knownChunk != null
                    && knownChunk.getPos().x == (x >> 4)
                    && knownChunk.getPos().z == (z >> 4)
                    ? knownChunk
                    : level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null || level.isOutsideBuildHeight(position)) {
                return false;
            }
            ThermalSectionTracker owner = ((MinecraftThermalSectionAttachment) (Object) chunk.getSection(chunk.getSectionIndex(y)))
                    .frostedheart$getThermalInputOwner();
            if (owner != null && owner.ownsMaterialPosition(block)) {
                return false;
            }
            DormantChunkThermalState stored = dormantState(chunk);
            if (!estimate && (stored == null || !stored.hasMaterials(y >> 4))) {
                return false;
            }
            BlockState state = chunk.getBlockState(position);
            MaterialThermalLaw law = MinecraftThermalProfiles.materialLaw(state);
            if (law == null) {
                return false;
            }
            int stateId = Block.getId(state);
            DormantChunkThermalState.MaterialRead read = stored == null
                    ? DormantChunkThermalState.MaterialRead.MISSING
                    : stored.readMaterial(y >> 4, block, stateId, out);
            if (read == DormantChunkThermalState.MaterialRead.MATCH) {
                stored.projectMaterial(level, position, stateId, law, out, DORMANT_QUERY_POSITION.get());
                return true;
            }
            if (estimate && read == DormantChunkThermalState.MaterialRead.MISSING) {
                out.estimate((float) WorldTemperature.getTempAtBlock(level, position, SURROUNDINGS));
            }
            return false;
        } finally {
            if (stageObserver != null) {
                stageObserver.stage("thermal_material_query", false);
            }
        }
    }

    /** Keep partially funded natural phase changes in the same chunk checkpoint as other sleeping materials. */
    public static void startDormantPhase(LevelChunk chunk, BlockPos position, BlockState blockState,
            MaterialThermalLaw law, double energyJ, byte branch, long tick) {
        int section = position.getY() >> 4;
        int block = (position.getX() & 15) | (position.getZ() & 15) << 4 | (position.getY() & 15) << 8;
        DormantChunkThermalState stored = dormantState(chunk);
        if (stored == null) {
            stored = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSections().length);
            setDormantState(chunk, stored);
        }
        if (stored.hasMaterial(section, block)) {
            return;
        }
        if (chunk.getLevel() instanceof ServerLevel level) {
            stored.naturalTemperature(level, chunk.getPos().x, section, chunk.getPos().z,
                    tick, DORMANT_QUERY_POSITION.get());
        }
        stored.replaceMaterials(section, MaterialSectionState.startPhase(stored.materials(section), block,
                Block.getId(blockState), law, energyJ, branch, tick));
        chunk.setUnsaved(true);
        DormantThermalMaintenance.track(chunk);
    }

    public static MinecraftPhaseController.PhaseAttempt tryMaterialPhaseAtRandomTick(
            ServerLevel level, LevelChunk chunk, BlockPos position, BlockState state) {
        return MinecraftPhaseController.tryAtRandomTick(level, chunk, position, state);
    }

    public static boolean isThermallyManagedSnow(ServerLevel level, LevelChunk chunk, BlockPos position) {
        if (chunk == null || level.isOutsideBuildHeight(position)) {
            return false;
        }
        int block = (position.getX() & 15) | ((position.getZ() & 15) << 4) | ((position.getY() & 15) << 8);
        LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(position.getY()));
        ThermalSectionTracker owner = ((MinecraftThermalSectionAttachment) (Object) section).frostedheart$getThermalInputOwner();
        if (owner != null && owner.ownsMaterialPosition(block)) {
            return true;
        }
        DormantChunkThermalState stored = ((MinecraftThermalChunkAttachment) (Object) chunk).frostedheart$getDormantThermalState();
        if (stored != null && stored.hasMaterial(position.getY() >> 4, block)) {
            return true;
        }
        if (MinecraftGameplayFields.guaranteedFloor(level, position) >= WorldTemperature.WATER_ICE_MELTS) {
            return true;
        }
        MinecraftServer server = level.getServer();
        if (server != null && server.isSameThread()) {
            MinecraftThermalInput input = active(level);
            if (input != null && input.physicalSources.hasActiveEmitterNear(
                    position.getX(),
                    position.getY(),
                    position.getZ(),
                    ACTIVE_EMITTER_SNOW_OWNERSHIP_RADIUS_BLOCKS)) {
                return true;
            }
        }
        return false;
    }

    public static double sampleSurfaceRadiantPowerW(
            ServerLevel level, int worldX, int substrateY, int depositY, int worldZ) {
        if (level == null) {
            return 0.0D;
        }
        MinecraftServer server = level.getServer();
        if (server == null || !server.isSameThread()) {
            return 0.0D;
        }
        MinecraftThermalInput input = active(level);
        if (input == null) {
            return 0.0D;
        }
        return input.physicalSources.radiantPowerAtSurface(worldX, substrateY, depositY, worldZ);
    }

    public static BlockPos nearestGameplayGenerator(Level level, BlockPos position, double maximumDistanceBlocks) {
        if (!(level instanceof ServerLevel server)
                || !server.getServer().isSameThread()
                || !Double.isFinite(maximumDistanceBlocks)
                || maximumDistanceBlocks <= 0.0D) {
            return null;
        }
        MinecraftThermalInput input = active(server);
        return input == null
                ? null
                : input.physicalSources.nearestEnabledGenerator(position, maximumDistanceBlocks * maximumDistanceBlocks);
    }

    public static boolean isAmbientPassiveMaterial(ServerLevel level, BlockPos position) {
        if (level == null || position == null || !level.getServer().isSameThread()) {
            return false;
        }
        MinecraftThermalInput input = active(level);
        if (input == null) {
            return false;
        }
        TiledThermalField.Sample sample = input.materialSampleScratch;
        return input.field.read(position.asLong(), true, sample) && sample.ambientPassive();
    }

    public static boolean requestGameplayPhase(ServerLevel level, BlockPos position, BlockState state, byte branch) {
        MinecraftThermalInput input = active(level);
        if (input == null) {
            return false;
        }
        int signature = input.profiles.states().signatureId(state);
        var profile = input.profiles.materials().profileOrNull(input.profiles.signatures().materialProfileId(signature));
        if (profile == null || profile.thermalLaw() == null || profile.thermalLaw().transition(branch) == null) {
            return false;
        }
        long packedPos = position.asLong();
        if (input.pendingPhaseIntents.size() >= MAX_PENDING_PHASE_INTENTS_PER_TICK
                || !input.pendingPhaseIntentPositions.add(packedPos)) {
            return false;
        }
        input.pendingPhaseIntents.addLast(new PhaseIntent(packedPos, Block.BLOCK_STATE_REGISTRY.getId(state), branch));
        return true;
    }

    public static void prepareGameplayProfiles() {
        MinecraftThermalProfiles.prepare();
    }

    public static void invalidateGameplayProfilesForRecipeReload() {
        checkpointAllForStop();
        closeAll();
        MinecraftThermalProfiles.invalidate();
    }

    public static void bootstrapLoadedSources(MinecraftServer server) {
        if (!server.isSameThread()) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (active(level) != null) {
                continue;
            }
            startLoadedSources(level);
        }
    }

    private static MinecraftThermalInput startLoadedSources(ServerLevel level) {
        for (var holder : level.getChunkSource().chunkMap.getChunks()) {
            ChunkPos pos = holder.getPos();
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            MinecraftThermalInput input = chunk == null ? null : startFromChunkSources(level, chunk);
            if (input != null) {
                return input;
            }
            if (STARTUP_RETRIES.containsKey(level)) {
                break;
            }
        }
        return null;
    }

    private static MinecraftThermalInput startFromChunkSources(ServerLevel level, LevelChunk chunk) {
        if (!level.getServer().isSameThread()) {
            return null;
        }
        DormantChunkThermalState cold = dormantState(chunk);
        if (cold != null && cold.hasStoredState()) {
            return start(level, chunk.getPos().getMiddleBlockPosition(level.getMinBuildHeight()));
        }
        for (BlockPos pos : chunk.getBlockEntitiesPos()) {
            if (isEmittingBlockSource(chunk.getBlockState(pos))) {
                return start(level, pos);
            }
        }
        return null;
    }

    public static void onSectionSetBlockState(
            ThermalSectionTracker owner, int localX, int localY, int localZ, BlockState oldState, BlockState newState) {
        ThermalDiagnostics.Observer stageObserver = ThermalDiagnostics.observer;
        if (stageObserver != null) {
            stageObserver.stage("thermal_world_mutation", true);
        }
        try {
            if (oldState == newState || owner == null || !owner.isValid()) {
                return;
            }
            MinecraftThermalInput input = owner.input();
            if (input == null || input.closed) {
                return;
            }
            if (Thread.currentThread() != input.mainThread) {
                input.offThreadResyncOwners.add(owner);
                return;
            }
            var states = input.profiles.states();
            int oldCode = states.code(oldState);
            int newCode = states.code(newState);
            int flags = states.mutationFlagsFromCodes(oldCode, newCode);
            int oldSignature = states.signatureIdFromCode(oldCode);
            int newSignature = states.signatureIdFromCode(newCode);
            long sectionKey = owner.sectionKey();
            int worldX = SectionPos.sectionToBlockCoord(SectionPos.x(sectionKey)) + localX;
            int worldY = SectionPos.sectionToBlockCoord(SectionPos.y(sectionKey)) + localY;
            int worldZ = SectionPos.sectionToBlockCoord(SectionPos.z(sectionKey)) + localZ;
            byte cause = 0;
            if (input.profiles.signatures().materialProfileId(oldSignature) != 0
                    || input.profiles.signatures().materialProfileId(newSignature) != 0) {
                cause = MinecraftPhaseController.materialChangeCause(oldState, newState, worldX, worldY, worldZ);
                if (cause != 0) {
                    flags |= MinecraftThermalProfiles.TOPOLOGY_MUTATION;
                }
            }
            if (oldState != newState) {
                input.phaseController.onBlockEdited(BlockPos.asLong(worldX, worldY, worldZ));
                input.physicalSources.onBlockChanged(worldX, worldY, worldZ);
            }
            if ((flags & MinecraftThermalProfiles.TOPOLOGY_MUTATION) != 0) {
                int localBlock = localX | (localZ << 4) | (localY << 8);
                owner.recordCellEdit(localBlock, newSignature, cause);
                input.environment.markSkyColumn(worldX, worldZ);
                if (owner.ownsMaterialPosition(localBlock)) {
                    input.infraredEpoch++;
                }
            }
            if (input.blockRadiation != null) {
                input.blockRadiation.onStateChanged(owner, localX, localY, localZ);
            }
            if ((flags & MinecraftThermalProfiles.OCCLUSION_MUTATION) != 0) {
                input.radiationOcclusion.onSectionMutation(
                        SectionPos.x(sectionKey), SectionPos.y(sectionKey), SectionPos.z(sectionKey));
            }
        } finally {
            if (stageObserver != null) {
                stageObserver.stage("thermal_world_mutation", false);
            }
        }
    }

    public static void onChunkLoad(ServerLevel level, LevelChunk chunk) {
        DormantThermalMaintenance.loaded(chunk);
        MinecraftThermalInput input = active(level);
        if (input == null) {
            input = startFromChunkSources(level, chunk);
            if (input == null) {
                return;
            }
        }
        input.unloadFlushedChunks.remove(chunk);
        input.physicalSources.onChunkLoaded(chunk.getPos().x, chunk.getPos().z);
        input.enqueueSourceDiscovery(chunk);
        if (input.radiationOcclusion != null) {
            input.radiationOcclusion.onChunkLoad(chunk);
        }
    }

    public static void onChunkUnload(ServerLevel level, LevelChunk chunk) {
        DormantThermalMaintenance.unload(chunk);
        MinecraftThermalInput input = active(level);
        if (input == null) {
            return;
        }
        long chunkKey = chunk.getPos().toLong();
        LevelChunk current = level.getChunkSource().getChunkNow(chunk.getPos().x, chunk.getPos().z);
        if (current != null && current != chunk) {
            // Late unload of a replaced chunk instance: never wipe the replacement chunk's tracking.
            return;
        }
        long gameTick = level.getGameTime();
        input.physicalSources.onChunkUnload(chunkKey, gameTick);
        boolean flushed = input.flushChunkToDormant(chunk, gameTick, true);
        DormantChunkThermalState dormant = dormantState(chunk);
        if (flushed || (dormant != null && !dormant.isEmpty())) {
            chunk.setUnsaved(true);
            input.unloadFlushedChunks.add(chunk);
        }
        if (input.inFlightCut != null) {
            input.inFlightCut.markChunkUnloaded(chunkKey);
        }
        input.physicalSources.discardPendingForChunk(chunkKey);
        input.phaseController.onChunkUnload(chunk.getPos().x, chunk.getPos().z, chunk.getMinSection(), chunk.getSections().length);
        input.residency.onChunkUnload(chunk);
        input.pendingSourceChunks.remove(chunkKey);
        input.pendingDormantAdmissions.remove(chunkKey);
        input.deferredDormantAdmissions.remove(chunkKey);
        if (input.blockRadiation != null) {
            int minY = chunk.getMinSection();
            for (int i = 0; i < chunk.getSections().length; i++) {
                input.blockRadiation.onSectionIdentityReplaced(SectionPos.asLong(chunk.getPos().x, minY + i, chunk.getPos().z));
            }
        }
        if (input.radiationOcclusion != null) {
            input.radiationOcclusion.onChunkUnload(chunk);
        }
    }

    /** Called after the dimension actually ran its block entity pass, including newly started runtimes. */
    public static void onBlockEntitiesTicked(ServerLevel level) {
        MinecraftThermalInput input = active(level);
        if (input != null) input.lastBlockEntityPass = level.getGameTime();
    }

    /** Shared by resident sections, physical sources and new admissions during this main-thread tick. */
    boolean chunkTicks(long key) {
        // Admissions can also be requested before the level's end-of-tick pass.
        if (!inThermalTick) return blockTickingNow(key);
        if (lastBlockEntityPass != level.getGameTime()) return false;
        byte cached = tickingChunks.get(key);
        if (cached != 0) return cached > 0;
        boolean allowed = blockTickingNow(key);
        tickingChunks.put(key, (byte) (allowed ? 1 : -1));
        return allowed;
    }

    private boolean blockTickingNow(long key) {
        if (!level.shouldTickBlocksAt(key) || !level.areEntitiesLoaded(key)) return false;
        LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
        return chunk != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)
                && level.getWorldBorder().isWithinBounds(chunk.getPos());
    }

    public static void tickLevel(ServerLevel level) {
        MinecraftThermalInput input = active(level);
        if (input == null) {
            input = retryStartup(level);
        }
        if (input != null) {
            input.tick();
        }
    }

    private static void reportResourcePressure() {
        long now = System.nanoTime();
        if (now < nextResourceLogNanos) {
            return;
        }
        nextResourceLogNanos = now + RESOURCE_LOG_INTERVAL_NANOS;
        long refusals = MEMORY.admissionRefusals();
        if (refusals > reportedAdmissionRefusals) {
            FHMain.LOGGER.warn("Thermal memory budget reached: used={} MiB, peak={} MiB, limit={} MiB, refusals={}",
                    MEMORY.usedBytes() / (1024L * 1024L),
                    MEMORY.peakUsedBytes() / (1024L * 1024L),
                    MEMORY.limitBytes() / (1024L * 1024L),
                    refusals);
            reportedAdmissionRefusals = refusals;
        }
    }

    private static MinecraftThermalInput retryStartup(ServerLevel level) {
        StartupRetry retry = STARTUP_RETRIES.get(level);
        if (retry == null || level.getGameTime() < retry.nextAttemptTick) {
            return null;
        }
        STARTUP_RETRIES.remove(level);
        return start(level, retry.center);
    }

    public static void closeActiveLevel(ServerLevel level) {
        STARTUP_RETRIES.remove(level);
        MinecraftThermalInput input = active(level);
        if (input != null) {
            input.close();
        }
    }

    public static void onPlayerLogout(ServerPlayer player) {
        if (infraredCapture != null) {
            infraredCapture.forget(player.getUUID());
        }
    }

    public static void onPlayerChangedDimension(ServerPlayer player, ServerLevel previousLevel) {
        if (infraredCapture != null) {
            infraredCapture.forget(player.getUUID());
        }
    }

    public static void closeAll() {
        MinecraftThermalInput[] open;
        synchronized (ACTIVE) {
            open = ACTIVE.values().toArray(MinecraftThermalInput[]::new);
            ACTIVE.clear();
        }
        STARTUP_RETRIES.clear();
        for (MinecraftThermalInput input : open) {
            input.close();
        }
        if (infraredCapture != null) {
            infraredCapture.close();
            infraredCapture = null;
        }
    }

    static void onInfraredLevelUnload(ServerLevel level) {
        if (infraredCapture != null) {
            infraredCapture.unload(level);
        }
    }

    public static void onRawBlockContainerReplaced(LevelChunkSection section) {
        ThermalSectionTracker owner = ((MinecraftThermalSectionAttachment) (Object) section).frostedheart$getThermalInputOwner();
        if (owner != null) {
            MinecraftThermalInput input = owner.input();
            if (input == null || input.closed) {
                return;
            }
            if (Thread.currentThread() == input.mainThread) {
                owner.requestFullResync();
                input.invalidateSectionDependents(owner.sectionKey(), input.level.getGameTime());
            } else {
                input.offThreadResyncOwners.add(owner);
            }
        }
    }

    public static void onSectionIdentityReplaced(
            ServerLevel level, LevelChunk chunk, int sectionIndex, LevelChunkSection previous) {
        DormantChunkThermalState stored = dormantState(chunk);
        if (stored != null && sectionIndex >= 0 && sectionIndex < chunk.getSections().length) {
            stored.replaceMaterials(chunk.getSectionYFromSectionIndex(sectionIndex), null);
            chunk.setUnsaved(true);
        }
        MinecraftThermalInput input = active(level);
        if (input != null && sectionIndex >= 0 && sectionIndex < chunk.getSections().length) {
            input.residency.onSectionIdentityReplaced(chunk, sectionIndex, previous, chunk.getSections()[sectionIndex]);
            int sy = chunk.getSectionYFromSectionIndex(sectionIndex);
            input.invalidateSectionDependents(SectionPos.asLong(chunk.getPos().x, sy, chunk.getPos().z), level.getGameTime());
            input.radiationOcclusion.onSectionIdentityReplaced(chunk.getPos().x, sy, chunk.getPos().z);
        }
    }

    public static void onGeneratorTick(
            ServerLevel level, BlockPos source, BlockPos target,
            MinecraftPhysicalSourceProfile profile, double thermalLevel, boolean active) {
        observeMachine(level, source, target, profile, thermalLevel, active);
    }

    /**
     * Offers power for [now, now + 1). Debit fuel only on acceptance. A missed renewal expires
     * at the server tick boundary, including when the block entity stops ticking.
     *
     * @return true if the producer accepted a positive interval, independent of downstream heat loss
     */
    public static boolean onStoveOutput(
            ServerLevel level, BlockPos stove, MinecraftPhysicalSourceProfile profile, double outputW) {
        if (!level.getServer().isSameThread() || !Double.isFinite(outputW)) {
            return false;
        }
        MinecraftThermalInput input = active(level);
        if (input == null && outputW > 0.0D) {
            input = start(level, stove);
        }
        return input != null && input.physicalSources.observeStoveOutput(stove, profile, outputW, level.getGameTime());
    }

    public static void onFountainTick(
            ServerLevel level, BlockPos source, BlockPos target, double thermalLevel, boolean active) {
        observeMachine(level, source, target, MinecraftPhysicalSourceProfile.FOUNTAIN, thermalLevel, active);
    }

    public static void onRadiatorTick(
            ServerLevel level, BlockPos source, BlockPos target, double thermalLevel, boolean active) {
        observeMachine(level, source, target, MinecraftPhysicalSourceProfile.RADIATOR, thermalLevel, active);
    }

    private static void observeMachine(
            ServerLevel level, BlockPos source, BlockPos target,
            MinecraftPhysicalSourceProfile profile, double thermalLevel, boolean enabled) {
        MinecraftThermalInput input = active(level);
        if (input == null && enabled && profile.powerForLevel(thermalLevel) > 0.0D && level.getServer().isSameThread()) {
            input = start(level, source);
        }
        if (input != null) {
            input.physicalSources.observeMachine(source, target, profile, thermalLevel, enabled, level.getGameTime());
        }
    }

    public static void onClimateCoverChanged(ServerLevel level, int worldX, int worldZ) {
        if (!level.getServer().isSameThread()) {
            return;
        }
        MinecraftThermalInput input = active(level);
        if (input != null) {
            input.environment.markCoverColumn(worldX, worldZ);
        }
    }

    public static void onPhysicalSourceRemoved(ServerLevel level, BlockPos source) {
        MinecraftThermalInput input = active(level);
        if (input != null) {
            input.physicalSources.remove(source.getX(), source.getY(), source.getZ(), level.getGameTime());
        }
    }

    public static void onCampfireStateChanged(ServerLevel level, BlockPos position) {
        ThermalDiagnostics.Observer stageObserver = ThermalDiagnostics.observer;
        if (stageObserver != null) {
            stageObserver.stage("thermal_campfire_input", true);
        }
        try {
            if (!level.getServer().isSameThread()) {
                BlockPos capturedPosition = position.immutable();
                level.getServer().execute(() -> onCampfireStateChanged(level, capturedPosition));
                return;
            }
            LevelChunk chunk = level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4);
            if (chunk != null) {
                resyncBlockSource(level, chunk, position, chunk.getBlockState(position));
            }
        } finally {
            if (stageObserver != null) {
                stageObserver.stage("thermal_campfire_input", false);
            }
        }
    }

    private static boolean isEmittingBlockSource(BlockState state) {
        BlockStatePhysicalSource source = BlockStatePhysicalSource.forState(state);
        return source != null
                && BlockStatePhysicalSource.isLit(state)
                && (source != BlockStatePhysicalSource.CAMPFIRE
                        || MinecraftThermalProfiles.prepare().tuning().campfire().ratedPowerW() > 0.0D);
    }

    private static void resyncBlockSource(ServerLevel level, LevelChunk chunk, BlockPos position, BlockState state) {
        MinecraftThermalInput input = active(level);
        if (level.captureBlockSnapshots) {
            if (input != null) {
                input.physicalSources.deferBlockSourceState(position.getX(), position.getY(), position.getZ());
            }
            return;
        }
        if (input == null && isEmittingBlockSource(state)) {
            input = start(level, position);
        }
        if (input != null && !input.physicalSources.resyncBlock(
                position.getX(), position.getY(), position.getZ(), state, level.getGameTime())) {
            input.enqueueSourceDiscovery(chunk);
        }
    }

    public static void onMaterialStateWritten(
            LevelChunk chunk, BlockPos position, BlockState previous, BlockState next) {
        if (previous == null || previous == next || !(chunk.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!level.getServer().isSameThread()) {
            BlockPos capturedPosition = position.immutable();
            level.getServer().execute(() -> onMaterialStateWritten(chunk, capturedPosition, previous, next));
            return;
        }
        if (chunk.getBlockState(position) != next) {
            return;
        }
        if (BlockStatePhysicalSource.machineEmissionChanged(previous, next)) {
            if (level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4) == chunk) {
                resyncBlockSource(level, chunk, position, next);
            }
        } else if (previous.hasBlockEntity()
                || next.hasBlockEntity()
                || BlockStatePhysicalSource.forState(previous) != null
                || BlockStatePhysicalSource.forState(next) != null) {
            MinecraftThermalInput input = active(level);
            if (input != null
                    && input.physicalSources.hasEmitterAt(position.asLong())
                    && level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4) == chunk) {
                input.physicalSources.refreshCachedSourceState(
                        position.getX(), position.getY(), position.getZ(), next);
            }
        }
        DormantChunkThermalState stored = dormantState(chunk);
        int sectionY = SectionPos.blockToSectionCoord(position.getY());
        int sectionIndex = chunk.getSectionIndex(position.getY());
        if (sectionIndex < 0 || sectionIndex >= chunk.getSections().length) {
            return;
        }
        ThermalSectionTracker owner = ((MinecraftThermalSectionAttachment) (Object) chunk.getSections()[sectionIndex])
                .frostedheart$getThermalInputOwner();
        int block = (position.getX() & 15) | (position.getZ() & 15) << 4 | (position.getY() & 15) << 8;
        boolean saved = stored != null && stored.hasMaterial(sectionY, block);
        if (saved) {
            byte cause = MinecraftPhaseController.materialChangeCause(previous, next, position.getX(), position.getY(), position.getZ());
            int nextId = Block.BLOCK_STATE_REGISTRY.getId(next);
            MaterialThermalLaw nextLaw = MinecraftThermalProfiles.materialLaw(next);
            MinecraftPhaseController.Mutation transition = MinecraftPhaseController.dormantTransition(position, previous, next);
            if (transition != null) {
                if (stored.updateMaterial(sectionY, block, nextId, nextLaw, transition.energyJ(), (byte) 0, transition.tick())) {
                    chunk.setUnsaved(true);
                }
                return;
            }
            boolean live = owner != null && owner.ownsMaterialPosition(block);
            byte effectiveCause = cause;
            double sensibleCoolingRate = 0.0D;
            double phaseCoolingRate = 0.0D;
            double natural = 0.0D;
            double coolingNatural = 0.0D;
            if (nextLaw != null) {
                MaterialSample prior = MATERIAL_EDIT_SAMPLE.get();
                int storedStateId = stored.readMaterialCheckpoint(sectionY, block, prior);
                int previousId = Block.BLOCK_STATE_REGISTRY.getId(previous);
                if (storedStateId >= 0 && storedStateId != previousId && effectiveCause != MaterialSectionState.CAUSE_REPLACE) {
                    effectiveCause = MaterialSectionState.CAUSE_REPLACE;
                }
                boolean sameLawNoOp = effectiveCause == MaterialSectionState.CAUSE_NONE
                        && storedStateId >= 0
                        && nextLaw.equals(prior.law());
                boolean needsNatural = effectiveCause == MaterialSectionState.CAUSE_REPLACE
                        || effectiveCause == MaterialSectionState.CAUSE_MASS_CHANGE
                        || (effectiveCause == MaterialSectionState.CAUSE_NONE && !sameLawNoOp);
                if (needsNatural) {
                    natural = WorldTemperature.naturalAir(level, position);
                }
                if (!live && effectiveCause != MaterialSectionState.CAUSE_REPLACE) {
                    stored.naturalTemperature(level, chunk.getPos().x, sectionY, chunk.getPos().z,
                            level.getGameTime(), DORMANT_QUERY_POSITION.get());
                    coolingNatural = needsNatural
                            ? natural
                            : WorldTemperature.naturalAir(level, position);
                    MinecraftThermalProfiles.Snapshot profiles = MinecraftThermalProfiles.currentOrPrepare();
                    phaseCoolingRate = DormantThermalCooling.rate(
                            profiles.tuning().storedPhaseHalfLife());
                    sensibleCoolingRate = storedStateId >= 0 && profiles.isDormantPhaseMaterialState(storedStateId)
                            ? phaseCoolingRate
                            : DormantThermalCooling.rate(profiles.tuning().storedHeatHalfLife());
                }
            }
            if (stored.applyMaterialChange(sectionY, block, nextId, nextLaw, effectiveCause, natural,
                    level.getGameTime(), sensibleCoolingRate, phaseCoolingRate, coolingNatural)) {
                chunk.setUnsaved(true);
            }
        }
    }

    static long dormantMaintenanceMask(ServerLevel level, LevelChunk chunk, int sectionY) {
        MinecraftThermalInput input = active(level);
        if (input == null) {
            return -1L;
        }
        long sec = SectionPos.asLong(chunk.getPos().x, sectionY, chunk.getPos().z);
        return ~input.field.allocatedBricks(sec);
    }

    static boolean dormantMaintenanceReady(ServerLevel level, LevelChunk chunk) {
        MinecraftThermalInput input = active(level);
        if (input == null) {
            return true;
        }
        return !input.physicalSources.hasPendingForChunk(chunk.getPos().toLong());
    }

    static void checkpointForSave(ServerLevel level, LevelChunk chunk) {
        MinecraftThermalInput input = active(level);
        if (input != null && level.getServer().isSameThread()) {
            if (input.unloadFlushedChunks.remove(chunk)) {
                return;
            }
            input.flushChunkToDormant(chunk, level.getGameTime());
        }
    }

    TiledThermalField fieldForTest() {
        return field;
    }

    SectionResidencyManager residencyForTest() {
        return residency;
    }

    ThermalSourceRegistry physicalSourcesForTest() {
        return physicalSources;
    }

    MinecraftPhaseController phaseControllerForTest() {
        return phaseController;
    }

    boolean workerIdleForTest() {
        return field.idle() && !worker.isStepInFlight();
    }

    boolean workerRunningForTest() {
        return worker.isStepInFlight() && worker.failure() == null;
    }

    void drainPendingSourcesForChunkForTest(long chunkKey, long gameTick) {
        int guard = 256;
        while (pendingSourceChunks.contains(chunkKey) && guard-- > 0) {
            drainPendingSources(gameTick);
            admitPendingDormantChunks(gameTick);
        }
    }

    void flushAllSectionsForTest(long gameTick, boolean preserveAsCold) {
        flushAllSectionsToDormant(gameTick, preserveAsCold);
    }

    static void checkpointAllForStop() {
        MinecraftThermalInput[] open;
        synchronized (ACTIVE) {
            open = ACTIVE.values().toArray(MinecraftThermalInput[]::new);
        }
        for (MinecraftThermalInput input : open) {
            if (!input.level.getServer().isSameThread()) {
                continue;
            }
            long tick = input.level.getGameTime();
            for (var holder : input.level.getChunkSource().chunkMap.getChunks()) {
                ChunkPos pos = holder.getPos();
                LevelChunk chunk = input.level.getChunkSource().getChunkNow(pos.x, pos.z);
                if (chunk != null) {
                    input.flushChunkToDormant(chunk, tick);
                    chunk.setUnsaved(true);
                }
            }
        }
    }

    private static double dormantTemperature(
            ServerLevel level, int worldX, int worldY, int worldZ, long tick, BlockPos.MutableBlockPos scratch) {
        return dormantTemperatureAt(level, worldX + 0.5D, worldY + 0.5D, worldZ + 0.5D, tick, scratch);
    }

    private static double dormantTemperatureAt(
            ServerLevel level, double x, double y, double z, long tick, BlockPos.MutableBlockPos scratch) {
        int bx = floor(x);
        int bz = floor(z);
        LevelChunk chunk = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
        if (chunk == null) {
            return Double.NaN;
        }
        DormantChunkThermalState state = dormantState(chunk);
        return state == null ? Double.NaN : state.sampleAt(x, y, z, tick, dormantHalfLifeSeconds(), level, scratch);
    }

    static DormantChunkThermalState dormantState(LevelChunk chunk) {
        return ((MinecraftThermalChunkAttachment) (Object) chunk).frostedheart$getDormantThermalState();
    }

    static void setDormantState(LevelChunk chunk, DormantChunkThermalState state) {
        ((MinecraftThermalChunkAttachment) (Object) chunk).frostedheart$setDormantThermalState(state);
    }

    static double dormantHalfLifeSeconds() {
        return MinecraftThermalProfiles.dormantTemperatureHalfLifeSeconds();
    }

    static MinecraftThermalInput start(ServerLevel level, BlockPos center) {
        MinecraftThermalInput existing = active(level);
        if (existing != null) {
            return existing;
        }
        if (!level.getServer().isSameThread()) {
            return null;
        }
        try {
            MinecraftThermalInput created = new MinecraftThermalInput(level, center);
            synchronized (ACTIVE) {
                ACTIVE.put(level, created);
            }
            STARTUP_RETRIES.remove(level);
            return created;
        } catch (RuntimeException failure) {
            FHMain.LOGGER.error("Failed to start thermal runtime for dimension {}", level.dimension().location(), failure);
            STARTUP_RETRIES.put(level, new StartupRetry(center, level.getGameTime() + 100L));
            return null;
        }
    }

    static MinecraftThermalInput active(ServerLevel level) {
        synchronized (ACTIVE) {
            return ACTIVE.get(level);
        }
    }

    private void requireMainThread() {
        if (Thread.currentThread() != mainThread) {
            throw new IllegalStateException("Minecraft thermal input requires the level thread");
        }
    }

    private static long receiverKey(Entity entity) {
        return entity.getUUID().getMostSignificantBits()
                ^ Long.rotateLeft(entity.getUUID().getLeastSignificantBits(), 17);
    }

    private static long nextGeneration() {
        return NEXT_GENERATION.getAndUpdate(Math::incrementExact);
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

    private static int floorQuarter(double value) {
        return (int) Math.floor(value * 4.0D);
    }

    static final class ItemEnvironmentSampleCache {
        private final int[] quarterX;
        private final int[] quarterY;
        private final int[] quarterZ;
        private final ThermalEnvironmentSample[] samples;
        private long generationTick = Long.MIN_VALUE;
        private int size;

        ItemEnvironmentSampleCache(int capacity) {
            if (capacity <= 0) {
                throw new IllegalArgumentException("capacity must be positive");
            }
            this.quarterX = new int[capacity];
            this.quarterY = new int[capacity];
            this.quarterZ = new int[capacity];
            this.samples = new ThermalEnvironmentSample[capacity];
            for (int index = 0; index < capacity; index++) {
                this.samples[index] = new ThermalEnvironmentSample();
            }
        }

        int find(long tick, int x, int y, int z) {
            beginGeneration(tick);
            for (int index = 0; index < size; index++) {
                if (quarterX[index] == x && quarterY[index] == y && quarterZ[index] == z) {
                    return index;
                }
            }
            return -1;
        }

        boolean canAdmit() {
            return size < samples.length;
        }

        boolean store(int x, int y, int z, ThermalEnvironmentSample sample) {
            if (!canAdmit()) {
                return false;
            }
            quarterX[size] = x;
            quarterY[size] = y;
            quarterZ[size] = z;
            samples[size].copyFrom(sample);
            size++;
            return true;
        }

        void copyTo(int index, ThermalEnvironmentSample out) {
            if (index < 0 || index >= size) {
                throw new IndexOutOfBoundsException(index);
            }
            out.copyFrom(samples[index]);
        }

        void clear() {
            generationTick = Long.MIN_VALUE;
            size = 0;
        }

        private void beginGeneration(long tick) {
            if (tick < 0L) {
                throw new IllegalArgumentException("tick must be non-negative");
            }
            if (generationTick != tick) {
                generationTick = tick;
                size = 0;
            }
        }
    }

    static void setWindScaleOverride(ServerLevel level, double scale) {
        MinecraftThermalInput instance = active(level);
        if (instance != null) {
            instance.requireMainThread();
            instance.environment.setWindScaleOverride(scale);
        }
    }
}
