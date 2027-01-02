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

package com.teammoeg.frostedheart.content.climate.thermal.solver;

import com.teammoeg.frostedheart.content.climate.thermal.mesh.AirBackingMeter;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockBrickLayout;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockFace;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialBoundaryRegistry;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.ThermalRetentionPolicy;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.AirFieldCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.profile.ThermalSignatureTable;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import com.teammoeg.frostedheart.content.climate.thermal.source.AirMixingRegion;
import com.teammoeg.frostedheart.content.climate.thermal.source.ThermalHeatStep;
import com.teammoeg.frostedheart.content.climate.thermal.topology.AirCornerTopology;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.function.LongPredicate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.LongConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;

/**
 * Fixed-space finite volumes: each air or material cell owns one enthalpy.
 * Faces exchange equal and opposite energy.
 * Accepted frames and the section directory are mutated on the main thread while the sole worker advances working frames.
 */
public final class TiledThermalField implements AutoCloseable {
    private static final int CELLS = 4096;
    private static final int SENSIBLE_FACE_SLOTS = 8;
    private static final int QUERY_CACHE_CELLS = 128;
    private static final int QUERY_CACHE_TABLE = HashCommon.arraySize(QUERY_CACHE_CELLS, 0.75f) + 1;
    private static final int MIX_CASES = 3;
    private static final int RISING_AIR = MIX_CASES;
    private static final int STABLE_AIR = 2 * MIX_CASES;
    private static final int AIR_WEIGHT_COUNT = 3 * MIX_CASES;
    private static final double BUOYANCY_THRESHOLD_K = 1.0D;
    private static final long DIRECTORY_BASE_BYTES = 2176L + Long.BYTES
            + AirBackingMeter.arrayPayloadBytes(AIR_WEIGHT_COUNT, Double.BYTES)
            + 2L * (Long.BYTES + AirBackingMeter.arrayPayloadBytes(ThermalExchangeKernel.MutableMaterialPairResult.RELAXATION_SLOTS, Double.BYTES))
            + Long.BYTES + 2L * (Long.BYTES + AirBackingMeter.arrayPayloadBytes(SENSIBLE_FACE_SLOTS, Long.BYTES))
            + Long.BYTES + AirBackingMeter.arrayPayloadBytes(3 * SENSIBLE_FACE_SLOTS, Double.BYTES)
            + AirBackingMeter.arrayPayloadBytes(81, 8)
            + AirBackingMeter.arrayPayloadBytes(QUERY_CACHE_CELLS, 8)
            + AirBackingMeter.arrayPayloadBytes(8 * QUERY_CACHE_CELLS, 8)
            + AirBackingMeter.arrayPayloadBytes(QUERY_CACHE_TABLE, 8)
            + AirBackingMeter.arrayPayloadBytes(QUERY_CACHE_TABLE, 4);
    private static final int IDLE = 0;
    private static final int PREPARE = 1;
    private static final int FIRST_INPUT = 2;
    private static final int FORWARD = 3;
    private static final int REVERSE = 4;
    private static final int SECOND_INPUT = 5;
    private static final int SUMMARIZE = 6;
    private static final int READY = 7;

    public static final byte CUT_RECORD_KEEP_PENDING = 0;
    public static final byte CUT_RECORD_DISPATCH = 1;
    public static final byte CUT_RECORD_DROP_STALE = 2;

    public enum Change { PHYSICAL, REPLACEMENT, PHASE, GAMEPLAY }

    @FunctionalInterface
    public interface PhaseCompletionConsumer {
        void accept(long worldPosition, long sectionKey, int materialGeneration, int profileId,
                int stateId, byte branch, int targetStateId, double enthalpyJ, long requestSequence);
    }

    public static final class Sample {
        private double temperatureC;
        private double enthalpyJ;
        private double naturalC = Double.NaN;
        private MaterialThermalLaw law;
        private long sampleTick;
        private long requestSequence;
        private int materialStateId;
        private int materialGeneration;
        private byte branch;
        private boolean waiting;
        private boolean vetoed;
        private boolean ambientPassive;
        private boolean frozen;

        public double temperatureC() {
            return temperatureC;
        }

        public double enthalpyJ() {
            return enthalpyJ;
        }

        public double naturalC() {
            return naturalC;
        }

        public MaterialThermalLaw law() {
            return law;
        }

        public long sampleTick() {
            return sampleTick;
        }

        /** A deliberately paused sample stays readable even when its clock stops advancing. */
        public boolean frozen() {
            return frozen;
        }

        public long requestSequence() {
            return requestSequence;
        }

        public int materialStateId() {
            return materialStateId;
        }

        public int materialGeneration() {
            return materialGeneration;
        }

        public byte branch() {
            return branch;
        }

        public boolean waiting() {
            return waiting;
        }

        public boolean vetoed() {
            return vetoed;
        }

        public boolean ambientPassive() {
            return ambientPassive;
        }
    }

    public static final class SectionSnapshot {
        public long section;
        public long sampleTick;
        public long activeBricks;
        public long geometryRevision = -1L;
        public double ambientC;
        public final int[] signatures = new int[CELLS];
        public final int[] materialGenerations = new int[CELLS];
        public final double[] enthalpyJ = new double[CELLS];
        public final byte[] branches = new byte[CELLS];
        public final double[] naturalC = new double[CELLS];

        public SectionSnapshot() {
            Arrays.fill(naturalC, Double.NaN);
        }
    }

    private static final class Frame {
        int[] signatures;
        final double[] h;
        final byte[] branches;
        final long[] waiting;
        final long[] vetoed;
        final long[] ambientPassive;
        final double[] brickMaxDepartureC;
        final byte[] brickFaceMaxDepartureQ;
        long phaseBrickMask;
        long summaryBasis = -1L;

        Frame(int[] sharedSignatures, int count) {
            this.signatures = sharedSignatures;
            this.h = new double[count];
            this.branches = new byte[count];
            this.waiting = new long[(count + 63) / 64];
            this.vetoed = new long[(count + 63) / 64];
            this.ambientPassive = new long[(count + 63) / 64];
            int brickCount = count >>> 6;
            this.brickMaxDepartureC = new double[brickCount];
            this.brickFaceMaxDepartureQ = new byte[brickCount * 6];
        }
    }

    private static final class Tile implements Comparable<Tile> {
        final long section;
        final Frame[] frames;
        final Tile[] neighbours = new Tile[6];
        final byte[] brickSlots = new byte[64];
        final byte[] brickIds;
        final byte[] skyY = new byte[256];
        final long activeBricks;
        final long[] mixingMasks;
        final float[] natural;
        int[] materialGenerations;
        int[] workingMaterialGenerations;
        byte[] changes;
        Int2LongOpenHashMap requests;
        Int2LongOpenHashMap workingRequests;
        NaturalProfile profile;
        final ThermalMemoryBudget.Reservation storage;
        double ambientC;
        long sampleTick;
        long activeSince;
        long geometryRevision = -1L;
        long pendingGeometryRevision = -1L;
        long preparedSequence;
        long stepSequence;
        long mutationRevision;
        long stepSummaryBasis;
        boolean geometryChanged;
        boolean geometryPrepared;
        boolean frozen;
        boolean published;
        int current;
        int directorySlot;
        long activateAt = Long.MIN_VALUE;
        double reentryAmbientC;
        double reentryHalfLife;

        Tile(long section, long activeBricks, double ambientC, ThermalMemoryBudget.Reservation storage) {
            this.section = section;
            this.ambientC = ambientC;
            this.storage = storage;
            this.activeBricks = activeBricks;
            int count = Long.bitCount(activeBricks);
            int cellCount = count * 64;
            int[] sharedSignatures = new int[cellCount];
            this.frames = new Frame[] {new Frame(sharedSignatures, cellCount), new Frame(sharedSignatures, cellCount)};
            this.materialGenerations = new int[cellCount];
            this.brickIds = new byte[count];
            Arrays.fill(brickSlots, (byte) -1);
            Arrays.fill(skyY, (byte) 16);
            this.mixingMasks = new long[count];
            this.natural = new float[cellCount];
            Arrays.fill(natural, (float) ambientC);
            long remaining = activeBricks;
            int ordinal = 0;
            while (remaining != 0L) {
                int brick = Long.numberOfTrailingZeros(remaining);
                remaining &= remaining - 1L;
                brickSlots[brick] = (byte) ordinal;
                brickIds[ordinal++] = (byte) brick;
            }
        }

        Frame current() {
            return frames[current];
        }

        Frame working() {
            return frames[current ^ 1];
        }

        void ensureWorkingEditable() {
            Frame accepted = current();
            Frame trial = working();
            if (trial.signatures == accepted.signatures) {
                trial.signatures = accepted.signatures.clone();
            }
            if (workingMaterialGenerations == null) {
                workingMaterialGenerations = materialGenerations.clone();
            }
            if (changes == null) {
                changes = new byte[accepted.h.length];
            }
        }

        int workingGeneration(int cell) {
            return workingMaterialGenerations != null ? workingMaterialGenerations[cell] : materialGenerations[cell];
        }

        long requestAt(int cell) {
            return requests == null ? 0L : requests.get(cell);
        }

        void setRequest(int cell, long sequence) {
            if (sequence == 0L) {
                if (requests != null) {
                    requests.remove(cell);
                    if (requests.isEmpty()) {
                        requests = null;
                    }
                }
                return;
            }
            if (requests == null) {
                requests = new Int2LongOpenHashMap(4);
            }
            requests.put(cell, sequence);
        }

        void clearWorkingRequest(int cell) {
            if (workingRequests != null) {
                workingRequests.remove(cell);
                if (workingRequests.isEmpty()) {
                    workingRequests = null;
                }
            }
        }

        void acceptGeometryRevision() {
            if (pendingGeometryRevision >= 0L) {
                geometryRevision = pendingGeometryRevision;
                pendingGeometryRevision = -1L;
            }
        }

        void publishWorkingFrame() {
            current ^= 1;
            Frame accepted = current();
            Frame spare = working();
            if (geometryChanged) {
                spare.signatures = accepted.signatures;
                if (workingMaterialGenerations != null) {
                    materialGenerations = workingMaterialGenerations;
                    workingMaterialGenerations = null;
                }
                changes = null;
                geometryChanged = false;
            } else {
                spare.signatures = accepted.signatures;
            }
            if (workingRequests != null || requests != null) {
                requests = workingRequests;
                workingRequests = null;
            }
            acceptGeometryRevision();
        }

        @Override
        public int compareTo(Tile other) {
            return Long.compare(section, other.section);
        }

        int index(int pageCell) {
            int brick = (pageCell & 15) >>> 2 | ((pageCell >>> 4 & 15) >>> 2) << 2 | ((pageCell >>> 8) >>> 2) << 4;
            int ordinal = brickSlots[brick];
            return ordinal < 0 ? -1 : ordinal * 64 + (pageCell & 3) + ((pageCell >>> 4 & 3) << 2) + ((pageCell >>> 8 & 3) << 4);
        }

        int pageCell(int index) {
            return BlockBrickLayout.pageBlock(Byte.toUnsignedInt(brickIds[index >>> 6]), index & 63);
        }

        int airMixingBit(int cell) {
            return (int) (mixingMasks[cell >>> 6] >>> (cell & 63)) & 1;
        }

        boolean paused() {
            return frozen;
        }
    }

    private final ThermalMemoryBudget budget;
    private final ThermalSignatureTable signatures;
    private final MaterialBoundaryRegistry materials;
    private final MaterialThermalLaw airLaw;
    private final double airConductance;
    private final double boundaryScale;
    private final double skyConductance;
    private final double lateralSkyConductance;
    private final double inverseAirCapacity;
    private double windScale = 1.0D;
    private final int maximumTiles;
    private ThermalMemoryBudget.Reservation directory;
    private Long2ObjectOpenHashMap<Tile> bySection = new Long2ObjectOpenHashMap<>();
    private final ArrayList<Tile> ordered = new ArrayList<>();
    private final ArrayList<Tile> stepTiles = new ArrayList<>();
    private final ArrayList<Domain> domains = new ArrayList<>();
    private boolean domainsDirty = true;
    private LongConsumer residencyChanged;
    private long visibilityRevision;
    private final MaterialSample restoredMaterial = new MaterialSample();
    private final ThermalExchangeKernel.MutablePairResult airPair = new ThermalExchangeKernel.MutablePairResult();
    private final ThermalExchangeKernel.MutableMaterialPairResult materialPair = new ThermalExchangeKernel.MutableMaterialPairResult();
    private final ThermalExchangeKernel.MutableBoundaryResult airBoundary = new ThermalExchangeKernel.MutableBoundaryResult();
    private final double[] queryStencil = new double[125];
    private final double[] queryGradients = new double[81];
    private int queryGradientMask;
    private Long2IntOpenHashMap queryCells;
    private long[] queryKeys;
    private double[] queryValues;
    private int nextQueryCell;
    private long queryCacheHits;
    private long queryCacheMisses;
    private ThermalHeatStep input;
    private volatile int stage;
    private volatile boolean abortRequested;
    private int tileCursor;
    private int inputCursor;
    private int cellCursor;
    private int nextMaterialGeneration;
    private int directoryCapacity;
    private final long initialTick;
    private long latestLifetimeStart = Long.MIN_VALUE;
    private long targetTick;
    private double halfSeconds;
    private double acceptedExternalJ;
    private double trialExternalJ;
    private final long[] sensibleFaceKeys;
    private final double[] sensibleFaceSlopes;
    private final double[] sensibleFaceRelaxation;
    private double airWeightSeconds = Double.NaN;
    private final double[] airFaceWeights;
    // Last ordinary solid per axis, plus fully permeable air. No per-cell cache.
    private final int[] boundarySignatures = new int[3];
    private final double[] boundaryWeights = new double[3];
    private double openAirWeight;
    private double acceptedRejectedInputJ;
    private double trialRejectedInputJ;
    private int minimumSectionY = Integer.MAX_VALUE;
    private int maximumSectionY = Integer.MIN_VALUE;
    private long pairUpdates;
    private long geometryCells;
    private long activeNanos;
    private boolean closed;
    private final NaturalProfiles naturalProfiles;
    private long appliedProfileRevision = Long.MIN_VALUE;
    private long nextRequestSequence = 1L;
    private long heatingCollectSectionCursor;
    private boolean hasHeatingCollectCursor;
    private boolean heatingCollectCursorInclusive;
    private long coolingCollectSectionCursor;
    private boolean hasCoolingCollectCursor;
    private boolean coolingCollectCursorInclusive;
    private final int[] fallbackNeighborOrder = new int[6];
    private final double[] fallbackNeighborDist = new double[6];
    private final Long2IntOpenHashMap sectionCountByChunk = new Long2IntOpenHashMap();
    private int frozenSectionCount;

    public static final class Domain {
        private final LongSet sections;

        private Domain(LongOpenHashSet sections) {
            this.sections = LongSets.unmodifiable(sections);
        }

        public LongSet sections() {
            return sections;
        }

        public boolean contains(long section) {
            return sections.contains(section);
        }
    }

    public TiledThermalField(ThermalMemoryBudget budget, ThermalSignatureTable signatures,
            MaterialBoundaryRegistry materials, double airCapacity, double airConductance,
            double boundaryScale, int maximumTiles, long initialTick) {
        this(budget, signatures, materials, airCapacity, airConductance, boundaryScale,
                0.0D, maximumTiles, initialTick, null);
    }

    public TiledThermalField(ThermalMemoryBudget budget, ThermalSignatureTable signatures,
            MaterialBoundaryRegistry materials, double airCapacity, double airConductance,
            double boundaryScale, int maximumTiles, long initialTick, NaturalProfiles naturalProfiles) {
        this(budget, signatures, materials, airCapacity, airConductance, boundaryScale,
                0.0D, maximumTiles, initialTick, naturalProfiles);
    }

    public TiledThermalField(ThermalMemoryBudget budget, ThermalSignatureTable signatures,
            MaterialBoundaryRegistry materials, double airCapacity, double airConductance,
            double boundaryScale, double skyConductance, int maximumTiles,
            long initialTick, NaturalProfiles naturalProfiles) {
        this(budget, signatures, materials, airCapacity, airConductance, boundaryScale,
                skyConductance, 0.0D, maximumTiles, initialTick, naturalProfiles);
    }

    public TiledThermalField(ThermalMemoryBudget budget, ThermalSignatureTable signatures,
            MaterialBoundaryRegistry materials, double airCapacity, double airConductance,
            double boundaryScale, double skyConductance, double lateralSkyConductance,
            int maximumTiles, long initialTick, NaturalProfiles naturalProfiles) {
        if (!(airCapacity > 0.0D) || !(airConductance >= 0.0D) || !(boundaryScale >= 0.0D)
                || !(skyConductance >= 0.0D) || !(lateralSkyConductance >= 0.0D)
                || maximumTiles <= 0 || initialTick < 0L) {
            throw new IllegalArgumentException("Invalid tiled field parameters");
        }
        this.naturalProfiles = naturalProfiles;
        this.budget = budget;
        this.signatures = signatures;
        this.materials = materials;
        this.airLaw = MaterialThermalLaw.sensible(airCapacity);
        this.inverseAirCapacity = 1.0D / airCapacity;
        this.airConductance = airConductance;
        this.boundaryScale = boundaryScale;
        this.skyConductance = skyConductance;
        this.lateralSkyConductance = lateralSkyConductance;
        this.maximumTiles = maximumTiles;
        this.initialTick = initialTick;
        this.directory = budget.tryReserve(DIRECTORY_BASE_BYTES);
        if (this.directory == null) {
            throw new ThermalMemoryBudget.AllocationRefused(DIRECTORY_BASE_BYTES);
        }
        this.airFaceWeights = new double[AIR_WEIGHT_COUNT];
        this.sensibleFaceKeys = new long[SENSIBLE_FACE_SLOTS];
        this.sensibleFaceSlopes = new double[SENSIBLE_FACE_SLOTS];
        this.sensibleFaceRelaxation = new double[3 * SENSIBLE_FACE_SLOTS];
        this.queryCells = new Long2IntOpenHashMap(QUERY_CACHE_CELLS, 0.75f);
        this.queryCells.defaultReturnValue(-1);
        this.queryKeys = new long[QUERY_CACHE_CELLS];
        this.queryValues = new double[8 * QUERY_CACHE_CELLS];
    }

    public static long tileBytes() {
        return tileBytes(-1L);
    }

    /** Steady-state tile storage with shared COW signatures, single material generations, and lazy request maps. */
    public static long tileBytes(long activeBricks) {
        int bricks = Long.bitCount(activeBricks);
        int count = bricks * 64;
        return 1024L
                + AirBackingMeter.arrayPayloadBytes(count, 4)
                + AirBackingMeter.arrayPayloadBytes(count, 4)
                + 2L * (AirBackingMeter.arrayPayloadBytes(count, 8)
                        + AirBackingMeter.arrayPayloadBytes(count, 1)
                        + AirBackingMeter.arrayPayloadBytes((count + 63) / 64, 8)
                        + AirBackingMeter.arrayPayloadBytes((count + 63) / 64, 8)
                        + AirBackingMeter.arrayPayloadBytes((count + 63) / 64, 8)
                        + AirBackingMeter.arrayPayloadBytes(bricks, 8)
                        + AirBackingMeter.arrayPayloadBytes(bricks * 6, 1))
                + AirBackingMeter.arrayPayloadBytes(64, 1)
                + AirBackingMeter.arrayPayloadBytes(256, 1)
                + AirBackingMeter.arrayPayloadBytes(bricks, 1)
                + AirBackingMeter.arrayPayloadBytes(bricks, 8)
                + AirBackingMeter.arrayPayloadBytes(count, 4);
    }

    public synchronized void onResidencyChanged(LongConsumer listener) {
        residencyChanged = listener;
    }

    private void notifyResidency(Tile tile) {
        if (residencyChanged != null && tile.published && !tile.frozen) {
            residencyChanged.accept(tile.section);
        }
    }

    public long visibilityRevision() {
        return visibilityRevision;
    }

    public void requestAbort() {
        abortRequested = true;
    }

    private double naturalOf(Tile tile, NaturalProfile profile, int pageCell) {
        return profile == null ? tile.ambientC : profile.at(pageCell);
    }

    private void initializeNatural(Tile tile) {
        NaturalProfile profile = naturalProfiles == null ? null : naturalProfiles.get(tile.section);
        tile.profile = profile;
        for (int cell = 0; cell < tile.natural.length; cell++) {
            tile.natural[cell] = (float) naturalOf(tile, profile, tile.pageCell(cell));
        }
    }

    private void shiftToNatural(Tile tile) {
        NaturalProfile profile = naturalProfiles == null ? null : naturalProfiles.get(tile.section);
        tile.profile = profile;
        boolean changed = false;
        for (int cell = 0; cell < tile.natural.length; cell++) {
            float next = (float) naturalOf(tile, profile, tile.pageCell(cell));
            changed |= tile.natural[cell] != next;
            tile.natural[cell] = next;
        }
        if (changed) {
            tile.mutationRevision++;
            notifyResidency(tile);
        }
        invalidateQueries();
    }

    private void refreshNaturalProfiles() {
        if (naturalProfiles == null) {
            return;
        }
        long revision = naturalProfiles.revision();
        if (revision == appliedProfileRevision) {
            return;
        }
        appliedProfileRevision = revision;
        for (Tile tile : ordered) {
            if (tile.profile != naturalProfiles.get(tile.section)) {
                shiftToNatural(tile);
            }
        }
    }

    private int directoryCapacityFor(int required) {
        return Math.max(required, Math.min(maximumTiles, Math.max(16, directoryCapacity * 2)));
    }

    private boolean prepareDirectory(int required) {
        return prepareDirectory(required, null);
    }

    private boolean prepareDirectory(int required, ThermalMemoryBudget.Reservation prepaid) {
        if (required <= directoryCapacity) {
            return true;
        }
        int capacity = directoryCapacityFor(required);
        ThermalMemoryBudget.Reservation next = storage(DIRECTORY_BASE_BYTES + 256L * capacity, prepaid);
        if (next == null) {
            return false;
        }
        try {
            Long2ObjectOpenHashMap<Tile> map = new Long2ObjectOpenHashMap<>(capacity);
            map.putAll(bySection);
            ordered.ensureCapacity(capacity);
            bySection = map;
        } catch (RuntimeException | Error failure) {
            next.close();
            throw failure;
        }
        directoryCapacity = capacity;
        directory.close();
        directory = next;
        return true;
    }

    public synchronized long geometryStorageBytes(long section, long bricks, boolean replacement) {
        Tile previous = bySection.get(section);
        if (previous == null || replacement) {
            return tileBytes(bricks);
        }
        long union = previous.activeBricks | bricks;
        return union == previous.activeBricks ? 0L : tileBytes(union);
    }

    public synchronized ThermalMemoryBudget.Reservation reserveGeometryStorage(long bytes, int additions, int retirements, boolean completingExisting) {
        if (closed || stage != IDLE || ordered.size() + additions - retirements > maximumTiles) {
            return null;
        }
        int required = ordered.size() + additions;
        if (required > directoryCapacity) {
            bytes += DIRECTORY_BASE_BYTES + 256L * directoryCapacityFor(required);
        }
        ThermalMemoryBudget.Reservation credit = completingExisting || bytes == 0L
                ? budget.reserveCompletion(Math.max(1L, bytes))
                : budget.tryReserve(bytes);
        if (credit == null) {
            return null;
        }
        try {
            prepareDirectory(required, credit);
            return credit;
        } catch (RuntimeException | Error failure) {
            credit.close();
            throw failure;
        }
    }

    private ThermalMemoryBudget.Reservation storage(long bytes, ThermalMemoryBudget.Reservation prepaid) {
        return prepaid == null ? budget.tryReserve(bytes) : prepaid.split(bytes);
    }

    public synchronized boolean admit(long section, int[] captured, long activeBricks, double ambientC) {
        return admit(section, captured, activeBricks, ambientC, null);
    }

    public synchronized boolean admit(long section, int[] captured, long activeBricks, double ambientC, ThermalMemoryBudget.Reservation prepaid) {
        return admit(section, captured, activeBricks, ambientC, latestTick(), prepaid);
    }

    public synchronized boolean admit(long section, int[] captured, long activeBricks, double ambientC, long sampleTick, ThermalMemoryBudget.Reservation prepaid) {
        if (closed || stage != IDLE || bySection.containsKey(section) || (prepaid == null && ordered.size() >= maximumTiles)) {
            return false;
        }
        if (captured.length != CELLS || !Double.isFinite(ambientC)) {
            throw new IllegalArgumentException("Invalid tile capture");
        }
        if (!prepareDirectory(ordered.size() + 1, prepaid)) {
            return false;
        }
        ThermalMemoryBudget.Reservation credit = storage(tileBytes(activeBricks), prepaid);
        if (credit == null) {
            return false;
        }
        Tile tile;
        try {
            tile = new Tile(section, activeBricks, ambientC, credit);
            tile.sampleTick = tile.activeSince = sampleTick;
            initializeNatural(tile);
            int[] sharedSigs = tile.frames[0].signatures;
            for (int cell = 0; cell < sharedSigs.length; cell++) {
                int sig = captured[tile.pageCell(cell)];
                sharedSigs[cell] = sig;
                MaterialThermalLaw cellLaw = law(sig);
                if (cellLaw != null) {
                    double initialC = tile.natural[cell];
                    double h = cellLaw.enthalpyAtTemperature(initialC);
                    boolean passive = cellLaw != airLaw && isAmbientColdUntracked(cellLaw, initialC);
                    byte branch = passive ? MaterialThermalLaw.SENSIBLE : cellLaw.initialBranch(initialC);
                    MaterialThermalLaw.Transition edge = passive ? null : cellLaw.transition(branch);
                    boolean isWaiting = edge != null && edge.complete(h);
                    tile.frames[0].h[cell] = h;
                    tile.frames[1].h[cell] = h;
                    tile.frames[0].branches[cell] = branch;
                    tile.frames[1].branches[cell] = branch;
                    if (isWaiting) {
                        setWaiting(tile.frames[0], cell, true);
                        setWaiting(tile.frames[1], cell, true);
                    }
                    if (passive) {
                        setAmbientPassive(tile.frames[0], cell, true);
                        setAmbientPassive(tile.frames[1], cell, true);
                    }
                    if (cellLaw != airLaw) {
                        tile.materialGenerations[cell] = nextMaterialGeneration = Math.incrementExact(nextMaterialGeneration);
                    }
                }
            }
            bySection.put(section, tile);
            sectionCountByChunk.addTo(ChunkPos.asLong(SectionPos.x(section), SectionPos.z(section)), 1);
            ordered.add(-Collections.binarySearch(ordered, tile) - 1, tile);
            domainsDirty = true;
            latestLifetimeStart = Math.max(latestLifetimeStart, sampleTick);
            invalidateQueries();
            minimumSectionY = Math.min(minimumSectionY, SectionPos.y(section));
            maximumSectionY = Math.max(maximumSectionY, SectionPos.y(section));
            for (int axis = 0; axis < 3; axis++) {
                for (int side = 0; side < 2; side++) {
                    long neighbourKey = neighbourSection(section, axis, side == 0 ? -1 : 1);
                    Tile neighbour = bySection.get(neighbourKey);
                    if (neighbour != null) {
                        tile.neighbours[2 * axis + side] = neighbour;
                        neighbour.neighbours[2 * axis + (side ^ 1)] = tile;
                    }
                }
            }
        } catch (RuntimeException | Error failure) {
            credit.close();
            throw failure;
        }
        return true;
    }

    public synchronized boolean setSky(long section, byte[] skyY) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.get(section);
        if (tile == null || skyY == null || skyY.length != 256) {
            return false;
        }
        System.arraycopy(skyY, 0, tile.skyY, 0, 256);
        return true;
    }

    public synchronized boolean setSkyColumn(long section, int column, int localY) {
        if (closed || stage != IDLE || column < 0 || column >= 256) {
            return false;
        }
        Tile tile = bySection.get(section);
        if (tile == null) {
            return false;
        }
        tile.skyY[column] = (byte) Math.max(0, Math.min(16, localY));
        return true;
    }

    public synchronized boolean changeCell(long position, int signature, Change change) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.get(section(position));
        if (tile == null) {
            return false;
        }
        int capturedCell = tile.index(local(position));
        if (capturedCell < 0) {
            return false;
        }
        if (change == Change.PHYSICAL && (tile.geometryChanged ? tile.working() : tile.current()).signatures[capturedCell] == signature) {
            return true;
        }
        if (tile.frozen) {
            return changeFrozenCell(tile, capturedCell, signature, change);
        }
        tile.ensureWorkingEditable();
        tile.geometryPrepared = false;
        tile.geometryChanged = true;
        tile.mutationRevision++;
        int cell = capturedCell;
        Frame before = tile.current();
        Frame trial = tile.working();
        int previousSignature = trial.signatures[cell];
        int previousGeneration = tile.workingMaterialGenerations[cell];
        trial.signatures[cell] = signature;
        tile.changes[cell] |= (byte) (1 << change.ordinal());
        if (material(signature)) {
            if (conversionKeepsMatter(tile, before, trial, cell) || sameMatter(tile, before, trial, cell)) {
                tile.workingMaterialGenerations[cell] = tile.materialGenerations[cell];
            } else if (change != Change.REPLACEMENT && previousGeneration > 0
                    && signatures.sameMaterialType(previousSignature, signature)) {
                tile.workingMaterialGenerations[cell] = previousGeneration;
            } else {
                tile.workingMaterialGenerations[cell] = nextMaterialGeneration = Math.incrementExact(nextMaterialGeneration);
            }
        } else {
            tile.workingMaterialGenerations[cell] = 0;
        }
        return true;
    }

    public synchronized boolean grow(long section, int[] captured, long addedBricks) {
        return grow(section, captured, addedBricks, null);
    }

    public synchronized boolean grow(long section, int[] captured, long addedBricks, ThermalMemoryBudget.Reservation prepaid) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile previous = bySection.get(section);
        if (previous == null || captured.length != CELLS) {
            return false;
        }
        long union = previous.activeBricks | addedBricks;
        if (union == previous.activeBricks) {
            return true;
        }
        return resizeTile(previous, captured, union, prepaid);
    }

    public synchronized boolean compact(long section) {
        Tile tile = bySection.get(section);
        if (closed || stage != IDLE || tile == null || tile.geometryChanged || tile.paused()) {
            return false;
        }
        long captured = capturedBricks(tile);
        if (captured == tile.activeBricks) {
            return true;
        }
        try (ThermalMemoryBudget.Reservation credit = budget.reserveCompletion(tileBytes(captured))) {
            return resizeTile(tile, null, captured, credit);
        }
    }

    public synchronized boolean shrink(long section, long keepBricks) {
        Tile tile = bySection.get(section);
        if (closed || stage != IDLE || tile == null || tile.geometryChanged || tile.paused()) {
            return false;
        }
        long retained = tile.activeBricks & keepBricks;
        if (retained == 0L) {
            return retire(section);
        }
        if (retained == tile.activeBricks) {
            return true;
        }
        try (ThermalMemoryBudget.Reservation credit = budget.reserveCompletion(tileBytes(retained))) {
            return resizeTile(tile, null, retained, credit);
        }
    }

    private boolean resizeTile(Tile previous, int[] captured, long bricks, ThermalMemoryBudget.Reservation prepaid) {
        long section = previous.section;
        ThermalMemoryBudget.Reservation credit = storage(tileBytes(bricks), prepaid);
        if (credit == null) {
            return false;
        }
        Tile next;
        try {
            next = new Tile(section, bricks, previous.ambientC, credit);
            next.sampleTick = previous.sampleTick;
            next.activeSince = previous.activeSince;
            next.geometryChanged = previous.geometryChanged;
            next.geometryRevision = previous.geometryRevision;
            next.pendingGeometryRevision = previous.pendingGeometryRevision;
            next.mutationRevision = previous.mutationRevision + 1L;
            next.stepSummaryBasis = previous.stepSummaryBasis;
            next.frozen = previous.frozen;
            next.published = previous.published;
            next.current = previous.current;
            next.activateAt = previous.activateAt;
            next.reentryAmbientC = previous.reentryAmbientC;
            next.reentryHalfLife = previous.reentryHalfLife;
            System.arraycopy(previous.skyY, 0, next.skyY, 0, 256);
            next.profile = previous.profile;
            NaturalProfile currentProfile = naturalProfiles == null ? null : naturalProfiles.get(section);
            for (int ordinal = 0; ordinal < next.brickIds.length; ordinal++) {
                int oldOrdinal = previous.brickSlots[Byte.toUnsignedInt(next.brickIds[ordinal])];
                if (oldOrdinal >= 0) {
                    next.mixingMasks[ordinal] = previous.mixingMasks[oldOrdinal];
                }
            }
            if (previous.geometryChanged) {
                next.ensureWorkingEditable();
            }
            for (int cell = 0; cell < next.current().h.length; cell++) {
                int pageCell = next.pageCell(cell);
                int oldCell = previous.index(pageCell);
                next.natural[cell] = oldCell >= 0 ? previous.natural[oldCell] : (float) naturalOf(next, currentProfile, pageCell);
                if (oldCell >= 0) {
                    Frame prevCurrent = previous.current();
                    Frame prevWorking = previous.geometryChanged ? previous.working() : prevCurrent;
                    Frame nextCurrent = next.current();
                    Frame nextWorking = next.working();
                    nextCurrent.signatures[cell] = prevCurrent.signatures[oldCell];
                    nextCurrent.h[cell] = prevCurrent.h[oldCell];
                    nextCurrent.branches[cell] = prevCurrent.branches[oldCell];
                    setWaiting(nextCurrent, cell, waiting(prevCurrent, oldCell));
                    setVetoed(nextCurrent, cell, vetoed(prevCurrent, oldCell));
                    setAmbientPassive(nextCurrent, cell, ambientPassive(prevCurrent, oldCell));
                    next.materialGenerations[cell] = previous.materialGenerations[oldCell];
                    if (nextWorking.signatures != nextCurrent.signatures) {
                        nextWorking.signatures[cell] = prevWorking.signatures[oldCell];
                    }
                    nextWorking.h[cell] = prevWorking.h[oldCell];
                    nextWorking.branches[cell] = prevWorking.branches[oldCell];
                    setWaiting(nextWorking, cell, waiting(prevWorking, oldCell));
                    setVetoed(nextWorking, cell, vetoed(prevWorking, oldCell));
                    setAmbientPassive(nextWorking, cell, ambientPassive(prevWorking, oldCell));
                    if (next.workingMaterialGenerations != null) {
                        next.workingMaterialGenerations[cell] = previous.workingGeneration(oldCell);
                    }
                    if (next.changes != null && previous.changes != null) {
                        next.changes[cell] = previous.changes[oldCell];
                    }
                    long req = previous.requestAt(oldCell);
                    if (req != 0L) {
                        next.setRequest(cell, req);
                    }
                } else {
                    int signature = captured[pageCell];
                    MaterialThermalLaw cellLaw = law(signature);
                    int generation = material(signature) ? (nextMaterialGeneration = Math.incrementExact(nextMaterialGeneration)) : 0;
                    next.current().signatures[cell] = signature;
                    next.working().signatures[cell] = signature;
                    next.materialGenerations[cell] = generation;
                    if (next.workingMaterialGenerations != null) {
                        next.workingMaterialGenerations[cell] = generation;
                    }
                    if (cellLaw != null) {
                        double initialC = next.natural[cell];
                        double h = cellLaw.enthalpyAtTemperature(initialC);
                        boolean passive = cellLaw != airLaw && isAmbientColdUntracked(cellLaw, initialC);
                        byte branch = passive ? MaterialThermalLaw.SENSIBLE : cellLaw.initialBranch(initialC);
                        MaterialThermalLaw.Transition edge = passive ? null : cellLaw.transition(branch);
                        boolean isWaiting = edge != null && edge.complete(h);
                        for (Frame frame : next.frames) {
                            frame.h[cell] = h;
                            frame.branches[cell] = branch;
                            setWaiting(frame, cell, isWaiting);
                            setAmbientPassive(frame, cell, passive);
                        }
                    }
                }
            }
        } catch (RuntimeException | Error failure) {
            credit.close();
            throw failure;
        }
        acceptedExternalJ += ownedEnthalpyJ(previous.current()) - ownedEnthalpyJ(next.current());
        System.arraycopy(previous.neighbours, 0, next.neighbours, 0, 6);
        for (int face = 0; face < 6; face++) {
            Tile neighbour = next.neighbours[face];
            if (neighbour != null) {
                neighbour.neighbours[face ^ 1] = next;
            }
        }
        bySection.put(section, next);
        ordered.set(Collections.binarySearch(ordered, previous), next);
        domainsDirty = true;
        Arrays.fill(previous.neighbours, null);
        previous.storage.close();
        invalidateQueries();
        return true;
    }

    public synchronized boolean replaceMixing(long section, int brick, AirMixingRegion sources) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.get(section);
        if (tile == null || (tile.activeBricks & 1L << brick) == 0L) {
            return false;
        }
        tile.mixingMasks[tile.brickSlots[brick]] = sources.cellMask();
        return true;
    }

    public synchronized boolean replaceMixingMask(long section, int brick, long cellMask) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.get(section);
        if (tile == null || (tile.activeBricks & 1L << brick) == 0L) {
            return false;
        }
        tile.mixingMasks[tile.brickSlots[brick]] = cellMask;
        return true;
    }

    public synchronized boolean windScale(double scale) {
        if (closed || stage != IDLE) {
            return false;
        }
        if (!(scale > 0.0D) || !Double.isFinite(scale)) {
            throw new IllegalArgumentException("Invalid wind conductance scale");
        }
        windScale = scale;
        return true;
    }

    public synchronized boolean retire(long section) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.remove(section);
        if (tile == null) {
            return false;
        }
        if (tile.frozen) {
            frozenSectionCount--;
        }
        long chunkKey = ChunkPos.asLong(SectionPos.x(section), SectionPos.z(section));
        int prevCount = sectionCountByChunk.addTo(chunkKey, -1);
        if (prevCount <= 1) {
            sectionCountByChunk.remove(chunkKey);
        }
        acceptedExternalJ += ownedEnthalpyJ(tile.current());
        invalidateQueries();
        ordered.remove(tile);
        domainsDirty = true;
        for (int face = 0; face < 6; face++) {
            Tile neighbour = tile.neighbours[face];
            if (neighbour != null && neighbour.neighbours[face ^ 1] == tile) {
                neighbour.neighbours[face ^ 1] = null;
            }
        }
        Arrays.fill(tile.neighbours, null);
        tile.storage.close();
        return true;
    }

    /** Forces a gameplay phase transition (e.g. resident snow/ice inside a heat floor sphere). */
    public synchronized boolean forcePhaseIntent(long position, int expectedStateId, byte branch) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.get(section(position));
        if (tile == null || tile.frozen) {
            return false;
        }
        int cell = tile.index(local(position));
        if (cell < 0) {
            return false;
        }
        Frame frame = tile.current();
        int sig = frame.signatures[cell];
        if (!material(sig) || signatures.materialStateId(sig) != expectedStateId) {
            return false;
        }
        MaterialThermalLaw cellLaw = law(sig);
        if (cellLaw == null) {
            return false;
        }
        MaterialThermalLaw.Transition edge = cellLaw.transition(branch);
        if (edge == null) {
            return false;
        }
        double targetJ = edge.targetEnthalpyJ();
        if (branch == MaterialThermalLaw.HEATING) {
            if (frame.h[cell] < targetJ) {
                acceptedExternalJ += frame.h[cell] - targetJ;
                frame.h[cell] = targetJ;
            }
        } else if (branch == MaterialThermalLaw.COOLING) {
            if (frame.h[cell] > targetJ) {
                acceptedExternalJ += frame.h[cell] - targetJ;
                frame.h[cell] = targetJ;
            }
        }
        boolean branchChanged = frame.branches[cell] != branch;
        frame.branches[cell] = branch;
        setWaiting(frame, cell, edge.complete(frame.h[cell]));
        setVetoed(frame, cell, false);
        setAmbientPassive(frame, cell, false);
        if (branchChanged) {
            tile.setRequest(cell, 0L);
        }
        if (waiting(frame, cell) && tile.requestAt(cell) == 0L) {
            tile.setRequest(cell, nextRequestSequence++);
        }
        tile.mutationRevision++;
        notifyResidency(tile);
        return true;
    }

    /** Marks or clears the main-thread phase veto bit on an idle accepted cell. */
    public synchronized boolean setPhaseVetoed(long position, int expectedGeneration, byte expectedBranch, boolean vetoed) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.get(section(position));
        if (tile == null) {
            return !vetoed;
        }
        if (vetoed && tile.frozen) {
            return false;
        }
        int cell = tile.index(local(position));
        if (cell < 0) {
            return !vetoed;
        }
        Frame frame = tile.current();
        int sig = frame.signatures[cell];
        if (!material(sig) || tile.materialGenerations[cell] != expectedGeneration) {
            return !vetoed;
        }
        if (vetoed) {
            if (frame.branches[cell] != expectedBranch || !waiting(frame, cell)) {
                return false;
            }
        }
        if (vetoed(frame, cell) == vetoed) {
            return true;
        }
        setVetoed(frame, cell, vetoed);
        tile.mutationRevision++;
        notifyResidency(tile);
        return true;
    }

    /** Clears all phase veto bits on an idle accepted tile (used on section identity replacement / full resync). */
    public synchronized boolean clearSectionPhaseVetoes(long section) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.get(section);
        if (tile == null) {
            return true;
        }
        Frame frame = tile.current();
        boolean cleared = false;
        for (int i = 0; i < frame.vetoed.length; i++) {
            if (frame.vetoed[i] != 0L) {
                frame.vetoed[i] = 0L;
                cleared = true;
            }
        }
        if (cleared) {
            tile.mutationRevision++;
            notifyResidency(tile);
        }
        return true;
    }

    /** Scans accepted tiles for completed non-vetoed waiting phase transitions and allocates request sequences. */
    public synchronized void collectCompletedPhaseRequests(PhaseCompletionConsumer consumer) {
        if (closed || stage != IDLE) {
            return;
        }
        for (Tile tile : ordered) {
            if (tile.frozen || !tile.published) {
                continue;
            }
            collectTilePhaseRequests(tile, (byte) 0, Integer.MAX_VALUE, null, consumer);
        }
    }

    /** Multi-round section-key round-robin phase collector for a single branch, bounded by maxToCollect. */
    public synchronized int collectCompletedPhaseRequests(
            byte branchFilter,
            int maxToCollect,
            int perTilePerRound,
            LongPredicate alreadyQueued,
            PhaseCompletionConsumer consumer) {
        if (closed || stage != IDLE || maxToCollect <= 0 || perTilePerRound <= 0 || ordered.isEmpty()) {
            return 0;
        }
        boolean heating = branchFilter == MaterialThermalLaw.HEATING;
        boolean hasCursor = heating ? hasHeatingCollectCursor : hasCoolingCollectCursor;
        long cursorKey = heating ? heatingCollectSectionCursor : coolingCollectSectionCursor;
        boolean cursorInclusive = heating ? heatingCollectCursorInclusive : coolingCollectCursorInclusive;
        int tileCount = ordered.size();
        int startIndex = !hasCursor ? 0 : firstOrderedIndexAfter(cursorKey, cursorInclusive);
        if (startIndex >= tileCount) {
            startIndex = 0;
        }
        int totalCollected = 0;
        while (totalCollected < maxToCollect) {
            int roundCollected = 0;
            for (int step = 0; step < tileCount && totalCollected < maxToCollect; step++) {
                int index = (startIndex + step) % tileCount;
                Tile tile = ordered.get(index);
                if (tile.frozen || !tile.published) {
                    continue;
                }
                int tileLimit = Math.min(perTilePerRound, maxToCollect - totalCollected);
                int taken = collectTilePhaseRequests(tile, branchFilter, tileLimit, alreadyQueued, consumer);
                if (taken <= 0) {
                    continue;
                }
                totalCollected += taken;
                roundCollected += taken;
                if (totalCollected >= maxToCollect) {
                    boolean hitMidTile = taken < perTilePerRound;
                    setPhaseCollectCursor(heating, tile.section, hitMidTile);
                    return totalCollected;
                }
                setPhaseCollectCursor(heating, tile.section, false);
            }
            if (roundCollected == 0 || alreadyQueued == null) {
                break;
            }
        }
        return totalCollected;
    }

    private int collectTilePhaseRequests(
            Tile tile,
            byte branchFilter,
            int limit,
            LongPredicate alreadyQueued,
            PhaseCompletionConsumer consumer) {
        Frame frame = tile.current();
        long[] waitingWords = frame.waiting;
        long[] vetoedWords = frame.vetoed;
        int minX = SectionPos.x(tile.section) << 4;
        int minY = SectionPos.y(tile.section) << 4;
        int minZ = SectionPos.z(tile.section) << 4;
        int collected = 0;
        for (int wordIndex = 0; wordIndex < waitingWords.length && collected < limit; wordIndex++) {
            long word = waitingWords[wordIndex] & ~vetoedWords[wordIndex];
            while (word != 0L && collected < limit) {
                int bit = Long.numberOfTrailingZeros(word);
                word &= word - 1L;
                int cell = (wordIndex << 6) + bit;
                int sig = frame.signatures[cell];
                if (!material(sig)) {
                    continue;
                }
                byte branch = frame.branches[cell];
                if (branchFilter != 0 && branch != branchFilter) {
                    continue;
                }
                MaterialThermalLaw cellLaw = law(sig);
                if (cellLaw == null) {
                    continue;
                }
                MaterialThermalLaw.Transition edge = cellLaw.transition(branch);
                if (edge == null || !edge.stillWaiting(frame.h[cell], waiting(frame, cell))) {
                    continue;
                }
                int pageCell = tile.pageCell(cell);
                long worldPos = BlockPos.asLong(
                        minX + (pageCell & 15),
                        minY + (pageCell >>> 8),
                        minZ + (pageCell >>> 4 & 15));
                if (alreadyQueued != null && alreadyQueued.test(worldPos)) {
                    continue;
                }
                long seq = tile.requestAt(cell);
                if (seq == 0L) {
                    seq = nextRequestSequence++;
                    tile.setRequest(cell, seq);
                }
                consumer.accept(
                        worldPos,
                        tile.section,
                        tile.materialGenerations[cell],
                        signatures.materialProfileId(sig),
                        signatures.materialStateId(sig),
                        branch,
                        edge.targetStateId(),
                        frame.h[cell],
                        seq);
                collected++;
            }
        }
        return collected;
    }

    private int firstOrderedIndexAfter(long sectionKey, boolean inclusive) {
        int low = 0;
        int high = ordered.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            int cmp = Long.compare(ordered.get(mid).section, sectionKey);
            if (inclusive ? cmp < 0 : cmp <= 0) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }

    private void setPhaseCollectCursor(boolean heating, long sectionKey, boolean inclusive) {
        if (heating) {
            heatingCollectSectionCursor = sectionKey;
            hasHeatingCollectCursor = true;
            heatingCollectCursorInclusive = inclusive;
        } else {
            coolingCollectSectionCursor = sectionKey;
            hasCoolingCollectCursor = true;
            coolingCollectCursorInclusive = inclusive;
        }
    }

    public synchronized boolean begin(ThermalHeatStep batch) {
        return begin(batch, null);
    }

    public synchronized boolean begin(ThermalHeatStep batch, LongSet sections) {
        if (closed || stage != IDLE || batch == null) {
            return false;
        }
        if (batch.toTick() < batch.fromTick()) {
            throw new IllegalArgumentException("A numerical interval cannot move backwards");
        }
        abortRequested = false;
        refreshNaturalProfiles();
        stepTiles.clear();
        for (Tile tile : ordered) {
            if (!tile.frozen && (sections == null || sections.contains(tile.section))) {
                if (batch.toTick() != batch.fromTick() && tile.sampleTick != batch.fromTick()) {
                    stepTiles.clear();
                    return false;
                }
                tile.stepSequence = batch.sequence();
                tile.stepSummaryBasis = tile.mutationRevision;
                stepTiles.add(tile);
            }
        }
        input = batch;
        targetTick = batch.toTick();
        halfSeconds = (targetTick - batch.fromTick()) / 40.0D;
        if (halfSeconds != 0.0D && halfSeconds != airWeightSeconds) {
            airWeightSeconds = halfSeconds;
            Arrays.fill(boundarySignatures, -1);
            openAirWeight = -Math.expm1(-boundaryScale * airConductance * inverseAirCapacity * halfSeconds);
            Arrays.fill(sensibleFaceKeys, 0L);
            for (int mixedEnds = 0; mixedEnds < MIX_CASES; mixedEnds++) {
                double scaleSum = 2.0D + mixedEnds * (AirMixingRegion.MULTIPLIER - 1.0D);
                airFaceWeights[mixedEnds] = airWeight(scaleSum);
                airFaceWeights[RISING_AIR + mixedEnds] = airWeight(2.0D * scaleSum);
                airFaceWeights[STABLE_AIR + mixedEnds] = airWeight(0.5D * scaleSum);
            }
        }
        trialExternalJ = acceptedExternalJ;
        trialRejectedInputJ = acceptedRejectedInputJ;
        tileCursor = 0;
        inputCursor = 0;
        cellCursor = 0;
        stage = PREPARE;
        return true;
    }

    private boolean selected(Tile tile) {
        return tile != null && input != null && tile.stepSequence == input.sequence() && !tile.frozen;
    }

    public synchronized boolean domainsDirty() {
        return domainsDirty;
    }

    public synchronized List<Domain> domains() {
        if (!domainsDirty || stage != IDLE) {
            return domains;
        }
        int[] parent = new int[ordered.size()];
        for (int index = 0; index < ordered.size(); index++) {
            parent[index] = index;
            ordered.get(index).directorySlot = index;
        }
        for (Tile tile : ordered) {
            if (!tile.frozen) {
                for (Tile neighbour : tile.neighbours) {
                    if (neighbour != null && !neighbour.frozen) {
                        join(parent, tile.directorySlot, neighbour.directorySlot);
                    }
                }
            }
        }
        LinkedHashMap<Integer, LongOpenHashSet> members = new LinkedHashMap<>();
        for (Tile tile : ordered) {
            if (!tile.frozen) {
                members.computeIfAbsent(root(parent, tile.directorySlot), ignored -> new LongOpenHashSet())
                        .add(tile.section);
            }
        }
        domains.clear();
        for (LongOpenHashSet sections : members.values()) {
            domains.add(new Domain(sections));
        }
        domainsDirty = false;
        return domains;
    }

    private static int root(int[] parent, int index) {
        while (parent[index] != index) {
            parent[index] = parent[parent[index]];
            index = parent[index];
        }
        return index;
    }

    private static void join(int[] parent, int first, int second) {
        int a = root(parent, first);
        int b = root(parent, second);
        if (a != b) {
            parent[Math.max(a, b)] = Math.min(a, b);
        }
    }

    public synchronized long minimumTick(LongSet sections) {
        long tick = Long.MAX_VALUE;
        for (var iterator = sections.iterator(); iterator.hasNext(); ) {
            Tile tile = bySection.get(iterator.nextLong());
            if (tile != null && !tile.frozen) {
                tick = Math.min(tick, tile.sampleTick);
            }
        }
        return tick;
    }

    public synchronized long maximumTick(LongSet sections) {
        long tick = Long.MIN_VALUE;
        for (var iterator = sections.iterator(); iterator.hasNext(); ) {
            Tile tile = bySection.get(iterator.nextLong());
            if (tile != null && !tile.frozen) {
                tick = Math.max(tick, tile.sampleTick);
            }
        }
        return tick;
    }

    public synchronized long alignedTick(LongSet sections) {
        long tick = Long.MAX_VALUE;
        for (var iterator = sections.iterator(); iterator.hasNext(); ) {
            Tile tile = bySection.get(iterator.nextLong());
            if (tile == null || tile.frozen) {
                continue;
            }
            if (tick != Long.MAX_VALUE && tick != tile.sampleTick) {
                return -1L;
            }
            tick = tile.sampleTick;
        }
        return tick;
    }

    public boolean aligned(LongSet sections) {
        return alignedTick(sections) >= 0L;
    }

    public synchronized long applicationTick(LongSet sections, long requestedTick) {
        if (requestedTick >= latestLifetimeStart) {
            return requestedTick;
        }
        long tick = requestedTick;
        for (var iterator = sections.iterator(); iterator.hasNext(); ) {
            Tile tile = bySection.get(iterator.nextLong());
            if (tile != null) {
                tick = Math.max(tick, tile.activeSince);
            }
        }
        return tick;
    }

    public synchronized boolean atBoundary(LongSet sections, long tick) {
        for (var iterator = sections.iterator(); iterator.hasNext(); ) {
            Tile tile = bySection.get(iterator.nextLong());
            if (tile != null && !tile.frozen && tile.sampleTick != tick) {
                return false;
            }
        }
        return true;
    }

    /** Sole worker step execution. Touches only working frames; never mutates accepted frames or directory. */
    public boolean advance(long deadline) {
        long started = System.nanoTime();
        try {
            do {
                if (stage == READY) {
                    return true;
                }
                if (stage == IDLE || closed || abortRequested) {
                    return false;
                }
                if (stage == PREPARE) {
                    prepareNextTile();
                } else if (stage == FIRST_INPUT || stage == SECOND_INPUT) {
                    injectNextBatch();
                } else if (stage == SUMMARIZE) {
                    summarizeNextTile();
                } else {
                    sweepNextCells(stage == REVERSE);
                }
            } while (!abortRequested && System.nanoTime() < deadline);
            return stage == READY;
        } finally {
            activeNanos += System.nanoTime() - started;
        }
    }

    private void prepareNextTile() {
        if (tileCursor == stepTiles.size()) {
            stage = FIRST_INPUT;
            tileCursor = 0;
            cellCursor = 0;
            inputCursor = 0;
            return;
        }
        Tile tile = stepTiles.get(tileCursor++);
        if (!tile.paused() && tile.preparedSequence != input.sequence()
                && (halfSeconds != 0.0D || tile.geometryChanged || !tile.published)) {
            prepareTile(tile);
        }
    }

    private void prepareTile(Tile tile) {
        tile.preparedSequence = input == null ? 0L : input.sequence();
        tile.geometryPrepared = halfSeconds == 0.0D;
        Frame before = tile.current();
        Frame trial = tile.working();
        int count = before.h.length;
        System.arraycopy(before.h, 0, trial.h, 0, count);
        System.arraycopy(before.branches, 0, trial.branches, 0, count);
        System.arraycopy(before.waiting, 0, trial.waiting, 0, before.waiting.length);
        System.arraycopy(before.vetoed, 0, trial.vetoed, 0, before.vetoed.length);
        System.arraycopy(before.ambientPassive, 0, trial.ambientPassive, 0, before.ambientPassive.length);
        tile.workingRequests = tile.requests == null ? null : new Int2LongOpenHashMap(tile.requests);
        if (!tile.geometryChanged) {
            return;
        }
        for (int cell = 0; cell < count; cell++) {
            int oldSig = before.signatures[cell];
            int nextSig = trial.signatures[cell];
            byte changeMask = tile.changes == null ? 0 : tile.changes[cell];
            if (oldSig == nextSig && changeMask == 0) {
                continue;
            }
            geometryCells++;
            MaterialThermalLaw oldLaw = law(oldSig);
            MaterialThermalLaw nextLaw = law(nextSig);
            boolean converted = conversionKeepsMatter(tile, before, trial, cell);
            boolean same = sameMatter(tile, before, trial, cell);
            double nextJ = projectedEnthalpy(tile, before, trial, cell);
            double previousJ = before.h[cell];
            if (oldLaw == airLaw && nextLaw == airLaw) {
                nextJ = previousJ;
            }
            trialExternalJ += previousJ - nextJ;
            trial.h[cell] = nextJ;
            boolean keepBranch = same && oldLaw == nextLaw && !converted;
            boolean freshlyGrown = oldSig == ThermalSignatureTable.UNRESOLVED;
            boolean gameplayFromPassive = converted
                    && (changeMask & 1 << Change.GAMEPLAY.ordinal()) != 0
                    && ambientPassive(before, cell);
            double nextSensibleC = nextLaw == null ? 0.0D : nextLaw.temperatureC(nextJ, MaterialThermalLaw.SENSIBLE);
            boolean nextPassive = nextLaw != null && nextLaw != airLaw
                    && (keepBranch
                            ? ambientPassive(before, cell) && nextLaw.cooling() != null && nextJ <= nextLaw.cooling().sourceEnthalpyJ()
                            : (freshlyGrown || gameplayFromPassive) && isAmbientColdUntracked(nextLaw, nextSensibleC));
            byte nextBranch = nextLaw == null ? 0 : nextPassive ? MaterialThermalLaw.SENSIBLE : keepBranch ? before.branches[cell]
                    : nextLaw.initialBranch(nextSensibleC);
            trial.branches[cell] = nextBranch;
            MaterialThermalLaw.Transition nextEdge = nextLaw == null || nextPassive ? null : nextLaw.transition(nextBranch);
            boolean nextWaiting = nextEdge != null && nextEdge.stillWaiting(nextJ, keepBranch && waiting(before, cell));
            setWaiting(trial, cell, nextWaiting);
            setVetoed(trial, cell, keepBranch && nextWaiting && vetoed(before, cell));
            setAmbientPassive(trial, cell, nextPassive);
            if (!keepBranch || !nextWaiting) {
                tile.clearWorkingRequest(cell);
            }
        }
    }

    private Frame airFrame(Tile tile, boolean working) {
        return working && (input == null ? tile.geometryChanged : tile.preparedSequence == input.sequence())
                ? tile.working()
                : tile.current();
    }

    private boolean airVisible(Tile tile, boolean working, Tile readOwner) {
        if (tile == null) {
            return false;
        }
        if (working) {
            return selected(tile);
        }
        if (readOwner.paused()) {
            return tile == readOwner;
        }
        return !tile.paused() && (tile == readOwner || (tile.published && tile.sampleTick == readOwner.sampleTick));
    }

    private int cornerMask(int x, int y, int z, boolean working, Tile readOwner) {
        int mask = 0;
        for (int octant = 0; octant < 8; octant++) {
            long position = BlockPos.asLong(x - (octant & 1), y - (octant >>> 2), z - (octant >>> 1 & 1));
            Tile tile = bySection.get(section(position));
            if (!airVisible(tile, working, readOwner)) {
                continue;
            }
            int cell = tile.index(local(position));
            if (cell >= 0 && law(airFrame(tile, working).signatures[cell]) == airLaw) {
                mask |= 1 << octant;
            }
        }
        return mask;
    }

    private double airMean(int x, int y, int z, Tile readOwner) {
        long position = BlockPos.asLong(x, y, z);
        long ownerSection = section(position);
        Tile tile = ownerSection == readOwner.section ? readOwner : bySection.get(ownerSection);
        if (!airVisible(tile, false, readOwner)) {
            return Double.NaN;
        }
        int cell = tile.index(local(position));
        Frame frame = tile.current();
        return cell >= 0 && law(frame.signatures[cell]) == airLaw
                ? frame.h[cell] * inverseAirCapacity
                : Double.NaN;
    }

    private double queryCorner(Tile owner, int x, int y, int z, int corner) {
        int vx = corner & 1;
        int vy = corner >>> 2;
        int vz = corner >>> 1 & 1;
        int mask = 0;
        for (int octant = 0; octant < 8; octant++) {
            if (Double.isFinite(queryMean(owner, x, y, z, vx - (octant & 1), vy - (octant >>> 2), vz - (octant >>> 1 & 1)))) {
                mask |= 1 << octant;
            }
        }
        int members = AirCornerTopology.component(mask, AirCornerTopology.group(mask, corner));
        int remaining = members;
        double sum = 0.0D;
        double minimum = Double.POSITIVE_INFINITY;
        double maximum = Double.NEGATIVE_INFINITY;
        while (remaining != 0) {
            int octant = Integer.numberOfTrailingZeros(remaining);
            remaining &= remaining - 1;
            int cx = vx - (octant & 1);
            int cy = vy - (octant >>> 2);
            int cz = vz - (octant >>> 1 & 1);
            double value = queryMean(owner, x, y, z, cx, cy, cz);
            minimum = Math.min(minimum, value);
            maximum = Math.max(maximum, value);
            int gradient = cx + 1 + 3 * (cz + 1) + 9 * (cy + 1);
            int offset = 3 * gradient;
            if ((queryGradientMask & 1 << gradient) == 0) {
                queryGradients[offset] = limitedSlope(value, queryMean(owner, x, y, z, cx - 1, cy, cz), queryMean(owner, x, y, z, cx + 1, cy, cz));
                queryGradients[offset + 1] = limitedSlope(value, queryMean(owner, x, y, z, cx, cy - 1, cz), queryMean(owner, x, y, z, cx, cy + 1, cz));
                queryGradients[offset + 2] = limitedSlope(value, queryMean(owner, x, y, z, cx, cy, cz - 1), queryMean(owner, x, y, z, cx, cy, cz + 1));
                queryGradientMask |= 1 << gradient;
            }
            sum += value + ((octant & 1) - 0.5D) * queryGradients[offset]
                    + ((octant >>> 2) - 0.5D) * queryGradients[offset + 1]
                    + ((octant >>> 1 & 1) - 0.5D) * queryGradients[offset + 2];
        }
        return Math.max(minimum, Math.min(maximum, sum / Integer.bitCount(members)));
    }

    private double queryMean(Tile owner, int x, int y, int z, int dx, int dy, int dz) {
        int index = dx + 2 + 5 * (dz + 2) + 25 * (dy + 2);
        double value = queryStencil[index];
        if (value == Double.NEGATIVE_INFINITY) {
            queryStencil[index] = value = airMean(x + dx, y + dy, z + dz, owner);
        }
        return value;
    }

    private static double limitedSlope(double value, double low, double high) {
        if (!Double.isFinite(low)) {
            return Double.isFinite(high) ? high - value : 0.0D;
        }
        if (!Double.isFinite(high)) {
            return value - low;
        }
        double left = value - low;
        double right = high - value;
        if (left * right <= 0.0D) {
            return 0.0D;
        }
        double central = (left + right) * 0.5D;
        return Math.copySign(Math.min(Math.abs(central), 2.0D * Math.min(Math.abs(left), Math.abs(right))), central);
    }

    private double sampleAirCell(Tile tile, int cell, double fx, double fy, double fz) {
        int pageCell = tile.pageCell(cell);
        int x = (SectionPos.x(tile.section) << 4) + (pageCell & 15);
        int y = (SectionPos.y(tile.section) << 4) + (pageCell >>> 8);
        int z = (SectionPos.z(tile.section) << 4) + (pageCell >>> 4 & 15);
        long position = BlockPos.asLong(x, y, z);
        int cached = queryCells.get(position);
        if (cached < 0) {
            queryCacheMisses++;
            cached = nextQueryCell;
            if (queryCells.size() == QUERY_CACHE_CELLS) {
                queryCells.remove(queryKeys[cached]);
            }
            Arrays.fill(queryStencil, Double.NEGATIVE_INFINITY);
            queryGradientMask = 0;
            for (int corner = 0; corner < 8; corner++) {
                queryValues[cached * 8 + corner] = queryCorner(tile, x, y, z, corner);
            }
            queryKeys[cached] = position;
            queryCells.put(position, cached);
            nextQueryCell = (cached + 1) % QUERY_CACHE_CELLS;
        } else {
            queryCacheHits++;
        }
        double temperature = 0.0D;
        for (int corner = 0; corner < 8; corner++) {
            double weight = ((corner & 1) == 0 ? 1.0D - fx : fx)
                    * ((corner & 4) == 0 ? 1.0D - fy : fy)
                    * ((corner & 2) == 0 ? 1.0D - fz : fz);
            temperature += weight * queryValues[cached * 8 + corner];
        }
        return temperature;
    }

    private void invalidateQueries() {
        if (queryCells != null) {
            queryCells.clear();
            nextQueryCell = 0;
        }
    }

    private boolean material(int signature) {
        return signatures.valid(signature) && !signatures.isAir(signature) && law(signature) != null;
    }

    private boolean conversionKeepsMatter(Tile tile, Frame before, Frame trial, int cell) {
        if (tile.changes == null) {
            return false;
        }
        return (tile.changes[cell] & 1 << Change.REPLACEMENT.ordinal()) == 0
                && (tile.changes[cell] & (1 << Change.PHASE.ordinal() | 1 << Change.GAMEPLAY.ordinal())) != 0
                && material(before.signatures[cell]) && material(trial.signatures[cell]);
    }

    private boolean sameMatter(Tile tile, Frame before, Frame trial, int cell) {
        int oldSig = before.signatures[cell];
        int nextSig = trial.signatures[cell];
        byte changeMask = tile.changes == null ? 0 : tile.changes[cell];
        return (changeMask & 1 << Change.REPLACEMENT.ordinal()) == 0
                && law(oldSig) != null && law(nextSig) != null
                && signatures.isAir(oldSig) == signatures.isAir(nextSig)
                && signatures.sameMaterialType(oldSig, nextSig);
    }

    private double projectedEnthalpy(Tile tile, Frame before, Frame trial, int cell) {
        int nextSig = trial.signatures[cell];
        MaterialThermalLaw nextLaw = law(nextSig);
        if (nextLaw == null) {
            return 0.0D;
        }
        int oldSig = before.signatures[cell];
        MaterialThermalLaw oldLaw = law(oldSig);
        if (oldLaw == airLaw && nextLaw == airLaw) {
            return before.h[cell];
        }
        if (conversionKeepsMatter(tile, before, trial, cell)) {
            return convertedEnthalpy(oldLaw, nextLaw, before.h[cell], before.branches[cell],
                    tile.changes != null && (tile.changes[cell] & 1 << Change.GAMEPLAY.ordinal()) != 0);
        }
        double natural = tile.natural[cell];
        if (sameMatter(tile, before, trial, cell)) {
            return oldLaw.afterMassChange(before.h[cell], nextLaw, natural);
        }
        // Preserve cell temperature across open/close toggles of the same door, trapdoor, or fence gate.
        if (oldLaw != null && oldLaw != airLaw && nextLaw == airLaw
                && signatures.sameMaterialType(oldSig, nextSig)) {
            return airLaw.enthalpyAtTemperature(oldLaw.temperatureC(before.h[cell], before.branches[cell]));
        }
        return replacementEnthalpy(oldLaw, before.h[cell], nextSig, nextLaw, natural);
    }

    private double replacementEnthalpy(MaterialThermalLaw previousLaw, double previousJ, int nextSignature,
            MaterialThermalLaw nextLaw, double naturalC) {
        double initialC = previousLaw == airLaw && inheritsAirOnPlacement(nextSignature)
                ? previousJ * inverseAirCapacity
                : naturalC;
        return nextLaw.enthalpyAtTemperature(initialC);
    }

    private boolean inheritsAirOnPlacement(int signature) {
        MaterialBoundaryRegistry.Profile profile = materials.profileOrNull(signatures.materialProfileId(signature));
        return profile != null && profile.inheritsAirOnPlacement();
    }

    private static double convertedEnthalpy(MaterialThermalLaw before, MaterialThermalLaw after,
            double energy, byte branch, boolean keepTemperature) {
        if (keepTemperature) {
            return after.enthalpyAtTemperature(before.temperatureC(energy, branch));
        }
        MaterialThermalLaw.Transition edge = before.transition(branch);
        if (edge != null) {
            if (edge.heating() ? energy > edge.targetEnthalpyJ() : energy < edge.targetEnthalpyJ()) {
                return after.enthalpyAtTemperature(before.temperatureC(energy, branch));
            }
            return edge.heating()
                    ? Math.max(energy, edge.targetEnthalpyJ())
                    : Math.min(energy, edge.targetEnthalpyJ());
        }
        return energy;
    }

    private boolean changeFrozenCell(Tile tile, int cell, int signature, Change change) {
        Frame frame = tile.current();
        int previous = frame.signatures[cell];
        MaterialThermalLaw oldLaw = law(previous);
        MaterialThermalLaw nextLaw = law(signature);
        boolean converted = (change == Change.PHASE || change == Change.GAMEPLAY)
                && material(previous) && material(signature);
        boolean same = change != Change.REPLACEMENT && oldLaw != null && nextLaw != null
                && signatures.isAir(previous) == signatures.isAir(signature)
                && signatures.sameMaterialType(previous, signature);
        double nextJ = 0.0D;
        if (nextLaw != null) {
            if (converted) {
                nextJ = convertedEnthalpy(oldLaw, nextLaw, frame.h[cell], frame.branches[cell], change == Change.GAMEPLAY);
            } else if (same) {
                nextJ = oldLaw.afterMassChange(frame.h[cell], nextLaw, tile.natural[cell]);
            } else if (oldLaw != null && oldLaw != airLaw && nextLaw == airLaw
                    && signatures.sameMaterialType(previous, signature)) {
                nextJ = airLaw.enthalpyAtTemperature(oldLaw.temperatureC(frame.h[cell], frame.branches[cell]));
            } else {
                nextJ = replacementEnthalpy(oldLaw, frame.h[cell], signature, nextLaw, tile.natural[cell]);
            }
        }
        acceptedExternalJ += frame.h[cell] - nextJ;
        frame.h[cell] = nextJ;
        frame.signatures[cell] = signature;
        boolean inherited = same && oldLaw == nextLaw && !converted;
        if (!inherited) {
            tile.setRequest(cell, 0L);
        }
        boolean gameplayFromPassive = converted && change == Change.GAMEPLAY && ambientPassive(frame, cell);
        double nextSensibleC = nextLaw == null ? 0.0D : nextLaw.temperatureC(nextJ, MaterialThermalLaw.SENSIBLE);
        boolean nextPassive = nextLaw != null && nextLaw != airLaw
                && (inherited
                        ? ambientPassive(frame, cell) && nextLaw.cooling() != null && nextJ <= nextLaw.cooling().sourceEnthalpyJ()
                        : gameplayFromPassive && isAmbientColdUntracked(nextLaw, nextSensibleC));
        frame.branches[cell] = nextLaw == null ? 0 : nextPassive ? MaterialThermalLaw.SENSIBLE : inherited ? frame.branches[cell]
                : nextLaw.initialBranch(nextSensibleC);
        MaterialThermalLaw.Transition edge = nextLaw == null || nextPassive ? null : nextLaw.transition(frame.branches[cell]);
        boolean isWaiting = edge != null && edge.complete(nextJ);
        setWaiting(frame, cell, isWaiting);
        if (!inherited || !isWaiting) {
            setVetoed(frame, cell, false);
        }
        setAmbientPassive(frame, cell, nextPassive);
        if (!material(signature)) {
            tile.materialGenerations[cell] = 0;
        } else if (!converted && !same) {
            tile.materialGenerations[cell] = nextMaterialGeneration = Math.incrementExact(nextMaterialGeneration);
        }
        tile.working().signatures = frame.signatures;
        tile.mutationRevision++;
        geometryCells++;
        invalidateQueries();
        return true;
    }

    private void injectNextBatch() {
        int end = Math.min(input.size(), inputCursor + 128);
        for (; inputCursor < end; inputCursor++) {
            double energy = (input.joules(inputCursor) + input.pendingJoules(inputCursor)) * 0.5D;
            if (energy == 0.0D) {
                continue;
            }
            long position = input.position(inputCursor);
            int generation = input.materialGeneration(inputCursor);
            boolean deferrable = input.deferrable(inputCursor);
            Tile tile = bySection.get(section(position));
            if (tile == null) {
                if (deferrable) {
                    input.defer(inputCursor, energy);
                } else {
                    trialExternalJ += energy;
                    trialRejectedInputJ += energy;
                }
                continue;
            }
            int cell = tile.index(local(position));
            if (cell < 0) {
                if (deferrable) {
                    input.defer(inputCursor, energy);
                } else {
                    trialExternalJ += energy;
                    trialRejectedInputJ += energy;
                }
                continue;
            }
            if (!selected(tile)) {
                Frame held = tile.current();
                boolean matches = generation < 0 ? law(held.signatures[cell]) == airLaw
                        : material(held.signatures[cell]) && tile.materialGenerations[cell] == generation;
                if (deferrable && (matches || !signatures.valid(held.signatures[cell]))) {
                    input.defer(inputCursor, energy);
                } else {
                    trialExternalJ += energy;
                    trialRejectedInputJ += energy;
                }
                continue;
            }
            if (tile.preparedSequence != input.sequence()) {
                prepareTile(tile);
            }
            Frame frame = tile.working();
            int signature = frame.signatures[cell];
            if (!signatures.valid(signature)) {
                if (deferrable) {
                    input.defer(inputCursor, energy);
                } else {
                    trialExternalJ += energy;
                    trialRejectedInputJ += energy;
                }
                continue;
            }
            MaterialThermalLaw cellLaw = law(signature);
            boolean matches = generation < 0 ? signatures.isAir(signature)
                    : tile.workingGeneration(cell) == generation;
            if (!matches || cellLaw == null) {
                trialExternalJ += energy;
                trialRejectedInputJ += energy;
                continue;
            }
            if (cellLaw == airLaw) {
                injectAirFace(position, input.face(inputCursor), energy);
                continue;
            }
            boolean wasWaiting = waiting(frame, cell);
            double remaining = addMaterialEnergy(frame, cell, signature, cellLaw, energy);
            if (wasWaiting && !waiting(frame, cell)) {
                tile.clearWorkingRequest(cell);
            }
            if (remaining != 0.0D) {
                if (deferrable) {
                    input.defer(inputCursor, remaining);
                } else {
                    trialExternalJ += remaining;
                    trialRejectedInputJ += remaining;
                }
            }
        }
        if (inputCursor == input.size()) {
            if (stage == SECOND_INPUT) {
                stage = SUMMARIZE;
                tileCursor = 0;
            } else if (halfSeconds == 0.0D) {
                stage = SECOND_INPUT;
                inputCursor = 0;
            } else {
                stage = FORWARD;
                resetSweep(false);
            }
        }
    }

    private double addMaterialEnergy(Frame frame, int cell, int signature, MaterialThermalLaw baseLaw, double remaining) {
        boolean wasWaiting = waiting(frame, cell);
        while (remaining != 0.0D) {
            MaterialThermalLaw law = effectiveLaw(frame, cell, signature, baseLaw);
            double direction = Math.signum(remaining);
            byte currentBranch = frame.branches[cell];
            byte branch = law.selectBranch(frame.h[cell], currentBranch, direction);
            double limit = law.energyLimitJ(frame.h[cell], branch, direction);
            if (limit == 0.0D) {
                break;
            }
            frame.branches[cell] = branch;
            double amount = direction * Math.min(Math.abs(remaining), limit);
            frame.h[cell] += amount;
            remaining -= amount;
            updateAmbientPassive(frame, cell, baseLaw);
            MaterialThermalLaw.Transition transition = law.transition(branch);
            boolean stillWaiting = transition != null
                    && transition.stillWaiting(frame.h[cell], wasWaiting && branch == currentBranch);
            setWaiting(frame, cell, stillWaiting);
            if (!stillWaiting || branch != currentBranch) {
                setVetoed(frame, cell, false);
            }
            wasWaiting = stillWaiting;
            if (amount == 0.0D) {
                break;
            }
        }
        return remaining;
    }

    private void injectAirFace(long sourcePosition, int face, double energy) {
        int x = BlockPos.getX(sourcePosition);
        int y = BlockPos.getY(sourcePosition);
        int z = BlockPos.getZ(sourcePosition);
        int axisBit = face < 0 ? 0 : switch (face >>> 1) {
            case 0 -> 1;
            case 1 -> 4;
            default -> 2;
        };
        int selectedSide = face < 0 || (face & 1) == 0 ? 0 : axisBit;
        double perCorner = energy / (face < 0 ? 8.0D : 4.0D);
        for (int corner = 0; corner < 8; corner++) {
            if (axisBit != 0 && (corner & axisBit) != selectedSide) {
                continue;
            }
            int vx = x + (corner & 1);
            int vy = y + (corner >>> 2);
            int vz = z + (corner >>> 1 & 1);
            int mask = cornerMask(vx, vy, vz, true, null);
            int members = AirCornerTopology.component(mask, AirCornerTopology.group(mask, corner));
            double share = perCorner / Integer.bitCount(members);
            double remaining = perCorner;
            while (members != 0) {
                int octant = Integer.numberOfTrailingZeros(members);
                members &= members - 1;
                long position = BlockPos.asLong(vx - (octant & 1), vy - (octant >>> 2), vz - (octant >>> 1 & 1));
                Tile tile = bySection.get(section(position));
                if (tile.preparedSequence != input.sequence()) {
                    prepareTile(tile);
                }
                double amount = members == 0 ? remaining : share;
                tile.working().h[tile.index(local(position))] += amount;
                remaining -= amount;
            }
        }
    }

    private void resetSweep(boolean reverse) {
        tileCursor = reverse ? stepTiles.size() - 1 : 0;
        cellCursor = 0;
    }

    private void sweepNextCells(boolean reverse) {
        int processed = 0;
        while (processed < 128 && !abortRequested) {
            if (tileCursor < 0 || tileCursor == stepTiles.size()) {
                if (!reverse) {
                    stage = REVERSE;
                    resetSweep(true);
                } else {
                    stage = SECOND_INPUT;
                    inputCursor = 0;
                }
                return;
            }
            Tile tile = stepTiles.get(tileCursor);
            if (!selected(tile)) {
                tileCursor += reverse ? -1 : 1;
                cellCursor = 0;
                continue;
            }
            Frame frame = tile.working();
            if (cellCursor == frame.h.length) {
                tileCursor += reverse ? -1 : 1;
                cellCursor = 0;
                continue;
            }
            int base = reverse ? frame.h.length - cellCursor - 64 : cellCursor;
            sweepBrick(tile, frame, base, reverse);
            processed += 64;
            cellCursor += 64;
        }
    }

    private void sweepBrick(Tile tile, Frame frame, int base, boolean reverse) {
        int brick = Byte.toUnsignedInt(tile.brickIds[base >>> 6]);
        Tile x = (brick & 3) == 3 ? tile.neighbours[1] : tile;
        Tile y = (brick & 48) == 48 ? tile.neighbours[3] : tile;
        Tile z = (brick & 12) == 12 ? tile.neighbours[5] : tile;
        int bx = positiveBrickBase(x, brick, 1);
        int by = positiveBrickBase(y, brick, 16);
        int bz = positiveBrickBase(z, brick, 4);
        // A resident but unscheduled neighbour is not an external heat bath.
        boolean horizontal = boundaryScale > 0 || lateralSkyConductance > 0;
        boolean brickOpenAbove = (boundaryScale > 0 || skyConductance > 0) && !hasAnyBrickAbove(tile, brick);
        boolean brickOpenBelow = boundaryScale > 0 && !hasAdjacentBrick(tile, brick, 1, false);
        boolean brickOpenNegX = horizontal && !hasAdjacentBrick(tile, brick, 0, false);
        boolean brickOpenPosX = horizontal && !hasAdjacentBrick(tile, brick, 0, true);
        boolean brickOpenNegZ = horizontal && !hasAdjacentBrick(tile, brick, 2, false);
        boolean brickOpenPosZ = horizontal && !hasAdjacentBrick(tile, brick, 2, true);
        for (int i = 0; i < 64; i++) {
            int local = reverse ? 63 - i : i;
            int cell = base + local;
            MaterialThermalLaw firstLaw = law(frame.signatures[cell]);
            if (firstLaw == null) {
                continue;
            }
            if (reverse) {
                sweepBrickFace(tile, frame, cell, local, firstLaw, 2, 4, z, bz, true,
                        brickOpenNegZ, brickOpenPosZ, lateralSkyConductance);
                sweepBrickFace(tile, frame, cell, local, firstLaw, 1, 16, y, by, true,
                        brickOpenBelow, brickOpenAbove, skyConductance);
                sweepBrickFace(tile, frame, cell, local, firstLaw, 0, 1, x, bx, true,
                        brickOpenNegX, brickOpenPosX, lateralSkyConductance);
            } else {
                sweepBrickFace(tile, frame, cell, local, firstLaw, 0, 1, x, bx, false,
                        brickOpenNegX, brickOpenPosX, lateralSkyConductance);
                sweepBrickFace(tile, frame, cell, local, firstLaw, 1, 16, y, by, false,
                        brickOpenBelow, brickOpenAbove, skyConductance);
                sweepBrickFace(tile, frame, cell, local, firstLaw, 2, 4, z, bz, false,
                        brickOpenNegZ, brickOpenPosZ, lateralSkyConductance);
            }
        }
    }

    private static boolean hasAnyBrickAbove(Tile tile, int brick) {
        if ((brick & 48) == 48) {
            Tile above = tile.neighbours[3];
            return above != null && (above.activeBricks & 1L << (brick & 15)) != 0L;
        }
        return (tile.activeBricks & 1L << (brick + 16)) != 0L;
    }

    private static boolean hasAdjacentBrick(Tile tile, int brick, int axis, boolean positive) {
        int stride = axis == 0 ? 1 : axis == 1 ? 16 : 4;
        int mask = 3 * stride;
        int edge = positive ? mask : 0;
        if ((brick & mask) == edge) {
            Tile neighbour = tile.neighbours[axis * 2 + (positive ? 1 : 0)];
            int neighbourBrick = positive ? brick - mask : brick + mask;
            return neighbour != null && (neighbour.activeBricks & 1L << neighbourBrick) != 0L;
        }
        int neighbourBrick = positive ? brick + stride : brick - stride;
        return (tile.activeBricks & 1L << neighbourBrick) != 0L;
    }

    private int positiveBrickBase(Tile neighbour, int brick, int stride) {
        if (!selected(neighbour)) {
            return -1;
        }
        int mask = 3 * stride;
        return neighbour.brickSlots[(brick & ~mask) | ((brick + stride) & mask)] * 64;
    }

    private void sweepBrickFace(Tile tile, Frame frame, int cell, int local, MaterialThermalLaw firstLaw,
            int axis, int stride, Tile adjacent, int adjacentBase, boolean reverse,
            boolean brickOpenNeg, boolean brickOpenPos, double boundarySkyConductance) {
        int edge = 3 * stride;
        boolean negative = brickOpenNeg && (local & edge) == 0;
        if (reverse && negative) {
            exchangeOpenFace(tile, frame, cell, firstLaw, axis, axis == 1 ? 0 : boundarySkyConductance);
        }
        if ((local & edge) != edge) {
            exchangeFace(tile, frame, cell, firstLaw, tile, frame, cell + stride, axis);
        } else if (adjacentBase >= 0) {
            exchangeFace(tile, frame, cell, firstLaw, adjacent, adjacent.working(), adjacentBase + local - edge, axis);
        } else if (brickOpenPos) {
            exchangeOpenFace(tile, frame, cell, firstLaw, axis, boundarySkyConductance);
        }
        if (!reverse && negative) {
            exchangeOpenFace(tile, frame, cell, firstLaw, axis, axis == 1 ? 0 : boundarySkyConductance);
        }
    }

    /** Missing neighbours exchange with the local natural bath. Only sky faces see wind. */
    private void exchangeOpenFace(Tile tile, Frame frame, int cell, MaterialThermalLaw law,
            int axis, double sky) {
        if (law == airLaw && sky > 0 && exchangeSkyBoundary(tile, frame, cell, sky)) return;
        if (boundaryScale == 0) return;
        int signature = frame.signatures[cell];
        double weight;
        if (law == airLaw) {
            int permeability = signatures.airPermeability(signature);
            if (permeability != 100) {
                exchangeEnvironment(tile, frame, cell, boundaryScale * airConductance * permeability * 0.01D);
                return;
            }
            weight = openAirWeight;
        } else if (law.heating() == null && law.cooling() == null) {
            if (boundarySignatures[axis] != signature) {
                double g = faceConductance(signature, signature, law, law, axis);
                boundaryWeights[axis] = -Math.expm1(-boundaryScale * g / law.capacityJPerK() * halfSeconds);
                boundarySignatures[axis] = signature;
            }
            weight = boundaryWeights[axis];
        } else {
            exchangeEnvironment(tile, frame, cell, boundaryScale * faceConductance(signature, signature, law, law, axis));
            return;
        }
        double oldJ = frame.h[cell];
        double equilibriumJ = law.enthalpyAtTemperature(tile.natural[cell]);
        frame.h[cell] += weight * (equilibriumJ - oldJ);
        trialExternalJ += oldJ - frame.h[cell];
    }

    private boolean exchangeSkyBoundary(Tile tile, Frame frame, int cell, double conductance) {
        int pageCell = tile.pageCell(cell);
        int localY = pageCell >>> 8;
        int column = pageCell & 0xFF;
        if (localY < Byte.toUnsignedInt(tile.skyY[column])) {
            return false;
        }
        int perm = signatures.airPermeability(frame.signatures[cell]);
        if (perm > 0) {
            exchangeEnvironment(tile, frame, cell, conductance * windScale * (perm * 0.01D));
        }
        return true;
    }

    private double airWeight(double scaleSum) {
        return ThermalExchangeKernel.equalCapacityPairWeight(airLaw.capacityJPerK(), inverseAirCapacity,
                airConductance * scaleSum * 0.5D, halfSeconds);
    }

    private double faceConductance(int firstSignature, int secondSignature,
            MaterialThermalLaw firstLaw, MaterialThermalLaw secondLaw, int axis) {
        int firstProfile = firstLaw == airLaw ? 0 : signatures.materialProfileId(firstSignature);
        int secondProfile = secondLaw == airLaw ? 0 : signatures.materialProfileId(secondSignature);
        double g = materials.fullFaceConductance(firstProfile, secondProfile, axis);
        if (axis == 1 && firstLaw != airLaw && secondLaw == airLaw) {
            g *= signatures.floorConductanceScale(secondSignature);
        }
        if (firstLaw == airLaw && secondLaw != airLaw) {
            int perm = signatures.airPermeability(secondSignature);
            if (perm > 0) {
                g = Math.max(g, airConductance * (perm * 0.01D) * 0.5D);
            }
        } else if (secondLaw == airLaw && firstLaw != airLaw) {
            int perm = signatures.airPermeability(firstSignature);
            if (perm > 0) {
                g = Math.max(g, airConductance * (perm * 0.01D) * 0.5D);
            }
        }
        return g;
    }

    private void exchangeFace(Tile tile, Frame frame, int cell, MaterialThermalLaw firstLaw,
            Tile other, Frame target, int next, int axis) {
        int nextSignature = target.signatures[next];
        if (!signatures.valid(nextSignature)) {
            return;
        }
        int firstSignature = frame.signatures[cell];
        MaterialThermalLaw secondLaw = nextSignature == firstSignature ? firstLaw : law(nextSignature);
        if (secondLaw == null) {
            return;
        }
        if (firstLaw == airLaw && secondLaw == airLaw) {
            int p1 = signatures.airPermeability(firstSignature);
            int p2 = signatures.airPermeability(nextSignature);
            if (p1 == 0 || p2 == 0) {
                return;
            }
            int weightIndex = tile.airMixingBit(cell) + other.airMixingBit(next);
            double buoyancyScale = 1.0D;
            if (axis == 1) {
                double lowerMinusUpperJ = frame.h[cell] - target.h[next];
                double thresholdJ = airLaw.capacityJPerK() * BUOYANCY_THRESHOLD_K;
                if (lowerMinusUpperJ >= thresholdJ) {
                    weightIndex += RISING_AIR;
                    buoyancyScale = 2.0D;
                } else if (lowerMinusUpperJ <= -thresholdJ) {
                    weightIndex += STABLE_AIR;
                    buoyancyScale = 0.5D;
                }
            }
            double weight;
            if (p1 == 100 && p2 == 100) {
                weight = airFaceWeights[weightIndex];
            } else {
                int mixedEnds = weightIndex % MIX_CASES;
                double scaleSum = 2.0D + mixedEnds * (AirMixingRegion.MULTIPLIER - 1.0D);
                double permScale = (2.0D * p1 * p2) / ((p1 + p2) * 100.0D);
                weight = airWeight(buoyancyScale * scaleSum * permScale);
            }
            if (weight == 0.0D) {
                return;
            }
            double firstJ = frame.h[cell];
            double secondJ = target.h[next];
            ThermalExchangeKernel.applyPairWeight(firstJ, secondJ, firstJ * inverseAirCapacity,
                    secondJ * inverseAirCapacity, weight, airPair);
            frame.h[cell] = airPair.enthalpyAJ();
            target.h[next] = airPair.enthalpyBJ();
            pairUpdates++;
            return;
        }
        MaterialThermalLaw firstEff = effectiveLaw(frame, cell, firstSignature, firstLaw);
        MaterialThermalLaw secondEff = effectiveLaw(target, next, nextSignature, secondLaw);
        if (exchangeSensibleFace(tile, frame, cell, firstEff, firstSignature,
                other, target, next, secondEff, nextSignature, axis)) {
            updateAmbientPassive(frame, cell, firstLaw);
            updateAmbientPassive(target, next, secondLaw);
            return;
        }
        double g = faceConductance(firstSignature, nextSignature, firstLaw, secondLaw, axis);
        if (g == 0.0D) {
            return;
        }
        boolean firstWasWaiting = waiting(frame, cell);
        boolean secondWasWaiting = waiting(target, next);
        byte prevFirstBranch = frame.branches[cell];
        byte prevSecondBranch = target.branches[next];
        ThermalExchangeKernel.exchangeMaterialsInto(firstEff, frame.h[cell], prevFirstBranch, firstWasWaiting,
                secondEff, target.h[next], prevSecondBranch, secondWasWaiting, g, halfSeconds,
                0.0D, materialPair);
        frame.h[cell] = materialPair.firstJ();
        target.h[next] = materialPair.secondJ();
        frame.branches[cell] = materialPair.firstBranch();
        target.branches[next] = materialPair.secondBranch();
        updateAmbientPassive(frame, cell, firstLaw);
        updateAmbientPassive(target, next, secondLaw);
        boolean firstNowWaiting = materialPair.firstWaiting();
        boolean secondNowWaiting = materialPair.secondWaiting();
        setWaiting(frame, cell, firstNowWaiting);
        setWaiting(target, next, secondNowWaiting);
        if (!firstNowWaiting || materialPair.firstBranch() != prevFirstBranch) {
            setVetoed(frame, cell, false);
            if (!firstNowWaiting && firstWasWaiting) {
                tile.clearWorkingRequest(cell);
            }
        }
        if (!secondNowWaiting || materialPair.secondBranch() != prevSecondBranch) {
            setVetoed(target, next, false);
            if (!secondNowWaiting && secondWasWaiting) {
                other.clearWorkingRequest(next);
            }
        }
        pairUpdates += materialPair.updates();
    }

    private boolean exchangeSensibleFace(Tile tile, Frame frame, int cell, MaterialThermalLaw firstLaw, int firstSignature,
            Tile other, Frame target, int next, MaterialThermalLaw secondLaw, int secondSignature, int axis) {
        if (firstLaw.heating() != null || firstLaw.cooling() != null
                || secondLaw.heating() != null || secondLaw.cooling() != null
                || frame.branches[cell] != MaterialThermalLaw.SENSIBLE
                || target.branches[next] != MaterialThermalLaw.SENSIBLE) {
            return false;
        }
        double firstJ = frame.h[cell];
        double secondJ = target.h[next];
        double delta = (firstJ - firstLaw.offsetJ()) / firstLaw.capacityJPerK()
                - (secondJ - secondLaw.offsetJ()) / secondLaw.capacityJPerK();
        if (delta == 0.0D || halfSeconds == 0.0D) {
            return true;
        }
        long key = (long) signatures.contactClass(firstSignature) << 32 | Integer.toUnsignedLong(signatures.contactClass(secondSignature));
        int slot = (int) HashCommon.mix(key) & (SENSIBLE_FACE_SLOTS - 1);
        if (sensibleFaceKeys[slot] != key) {
            refillSensibleFace(slot, key, firstSignature, secondSignature, firstLaw, secondLaw);
        }
        double amount = Math.abs(delta) / sensibleFaceSlopes[slot] * sensibleFaceRelaxation[slot * 3 + axis];
        if (amount > 0.0D) {
            double transfer = Math.copySign(amount, delta);
            frame.h[cell] = firstJ - transfer;
            target.h[next] = secondJ + transfer;
            pairUpdates++;
        } else if (Double.isNaN(amount)) {
            return false;
        }
        return true;
    }

    private void refillSensibleFace(int slot, long key, int firstSignature, int secondSignature,
            MaterialThermalLaw firstLaw, MaterialThermalLaw secondLaw) {
        double slope = 1.0D / firstLaw.capacityJPerK() + 1.0D / secondLaw.capacityJPerK();
        int start = slot * 3;
        double previousG = -1.0D;
        double weight = 0.0D;
        for (int axis = 0; axis < 3; axis++) {
            double g = faceConductance(firstSignature, secondSignature, firstLaw, secondLaw, axis);
            if (g != previousG) {
                weight = materialPair.relaxation(g * slope * halfSeconds);
            }
            sensibleFaceRelaxation[start + axis] = weight;
            previousG = g;
        }
        sensibleFaceSlopes[slot] = slope;
        sensibleFaceKeys[slot] = key;
    }

    private void exchangeEnvironment(Tile tile, Frame frame, int cell, double conductance) {
        if (conductance == 0.0D) {
            return;
        }
        int signature = frame.signatures[cell];
        MaterialThermalLaw cellLaw = law(signature);
        double oldJ = frame.h[cell];
        double bath = tile.natural[cell];
        if (cellLaw == airLaw) {
            ThermalExchangeKernel.exchangeFixedBoundaryInto(oldJ, airLaw.capacityJPerK(), 0.0D, bath,
                    conductance, halfSeconds, airBoundary);
            frame.h[cell] = airBoundary.enthalpyJ();
        } else {
            double remaining = halfSeconds;
            boolean initialWaiting = waiting(frame, cell);
            boolean wasWaiting = initialWaiting;
            for (int part = 0; part < 6 && remaining > 0.0D; part++) {
                MaterialThermalLaw activeLaw = effectiveLaw(frame, cell, signature, cellLaw);
                byte currentBranch = frame.branches[cell];
                double delta = bath - activeLaw.temperatureC(frame.h[cell], currentBranch);
                if (delta == 0.0D) {
                    break;
                }
                double direction = Math.signum(delta);
                byte branch = activeLaw.selectBranch(frame.h[cell], currentBranch, direction);
                double limit = activeLaw.energyLimitJ(frame.h[cell], branch, direction);
                if (limit == 0.0D) {
                    break;
                }
                frame.branches[cell] = branch;
                double slope = activeLaw.slopeKPerJ(frame.h[cell], branch);
                double absDelta = Math.abs(delta);
                double requested = ThermalExchangeKernel.relaxSegmentRequestedJ(absDelta, slope, conductance, remaining);
                double amount = Math.min(requested, limit);
                if (amount == 0.0D) {
                    break;
                }
                frame.h[cell] += direction * amount;
                updateAmbientPassive(frame, cell, cellLaw);
                MaterialThermalLaw.Transition transition = activeLaw.transition(branch);
                boolean stillWaiting = transition != null
                        && transition.stillWaiting(frame.h[cell], wasWaiting && branch == currentBranch);
                setWaiting(frame, cell, stillWaiting);
                if (!stillWaiting || branch != currentBranch) {
                    setVetoed(frame, cell, false);
                }
                wasWaiting = stillWaiting;
                if (amount == requested) {
                    break;
                }
                double elapsed = ThermalExchangeKernel.relaxSegmentElapsedSeconds(absDelta, slope, conductance, amount);
                remaining = Math.max(0.0D, remaining - elapsed);
            }
            if (initialWaiting && !waiting(frame, cell)) {
                tile.clearWorkingRequest(cell);
            }
        }
        trialExternalJ += oldJ - frame.h[cell];
    }

    public synchronized boolean commit() {
        if (closed || stage != READY) {
            return false;
        }
        input.commit();
        invalidateQueries();
        acceptedExternalJ = trialExternalJ;
        acceptedRejectedInputJ = trialRejectedInputJ;
        int published = 0;
        for (Tile tile : stepTiles) {
            if (!tile.paused()) {
                if (tile.preparedSequence != input.sequence()) {
                    continue;
                }
                if (!tile.published) {
                    visibilityRevision++;
                }
                tile.published = true;
                tile.publishWorkingFrame();
                if (halfSeconds != 0.0D) {
                    tile.sampleTick = targetTick;
                }
                notifyResidency(tile);
                published++;
            }
        }
        ThermalDiagnostics.Observer observer = ThermalDiagnostics.observer;
        if (observer != null) {
            observer.valueSectionsPublished(published, ordered.size());
        }
        input = null;
        stepTiles.clear();
        stage = IDLE;
        return true;
    }

    @FunctionalInterface
    public interface RestoredAirCells {
        double temperatureC(int brick, int cell, double naturalC);
    }

    public synchronized void restorePreparedAir(long section, long bricks, RestoredAirCells temperatures, boolean hasCellSamples) {
        if (stage != READY) {
            throw new IllegalStateException("Restore values belong to the prepared geometry publication");
        }
        Tile tile = bySection.get(section);
        Frame frame = tile.working();
        for (int cell = 0; cell < frame.h.length; cell++) {
            int brick = Byte.toUnsignedInt(tile.brickIds[cell >>> 6]);
            if ((bricks & 1L << brick) == 0L) {
                continue;
            }
            int signature = frame.signatures[cell];
            MaterialThermalLaw cellLaw = law(signature);
            if (cellLaw != airLaw && !(hasCellSamples && inheritsAirOnPlacement(signature))) {
                continue;
            }
            double value = temperatures.temperatureC(brick, cell & 63, tile.natural[cell]);
            if (!Double.isFinite(value)) {
                continue;
            }
            if (cellLaw == airLaw) {
                double delta = (value - tile.natural[cell]) * airLaw.capacityJPerK();
                frame.h[cell] += delta;
                trialExternalJ -= delta;
            } else {
                writePreparedMaterial(tile, cell, cellLaw.enthalpyAtTemperature(value), cellLaw.initialBranch(value));
            }
        }
        frame.summaryBasis = -1L;
    }

    public synchronized void restorePreparedMaterial(long position, double energy, byte branch) {
        if (stage != READY) {
            throw new IllegalStateException("Restore values belong to the prepared geometry publication");
        }
        Tile tile = bySection.get(section(position));
        int cell = tile.index(local(position));
        writePreparedMaterial(tile, cell, energy, branch);
        tile.clearWorkingRequest(cell);
        tile.working().summaryBasis = -1L;
    }

    public synchronized void prepareMaterialValue(long position, double energy, byte branch) {
        if (stage != PREPARE) {
            throw new IllegalStateException("Geometry values precede numerical input");
        }
        Tile tile = bySection.get(section(position));
        int cell = tile.index(local(position));
        if (tile.preparedSequence != input.sequence()) {
            prepareTile(tile);
        }
        writePreparedMaterial(tile, cell, energy, branch);
    }

    private void writePreparedMaterial(Tile tile, int cell, double energy, byte branch) {
        Frame frame = tile.working();
        trialExternalJ += frame.h[cell] - energy;
        frame.h[cell] = energy;
        frame.branches[cell] = branch;
        MaterialThermalLaw cellLaw = law(frame.signatures[cell]);
        MaterialThermalLaw.Transition edge = cellLaw.transition(branch);
        setWaiting(frame, cell, edge != null && edge.complete(energy));
        setVetoed(frame, cell, false);
        setAmbientPassive(frame, cell, isAmbientColdRestore(cellLaw, energy, branch, tile.natural[cell]));
    }

    public synchronized void cancel() {
        if (stage == IDLE) {
            return;
        }
        if (input != null) {
            input.cancel();
            input = null;
        }
        stepTiles.clear();
        stage = IDLE;
        abortRequested = false;
    }

    public synchronized boolean read(long position, boolean material, Sample out) {
        if (closed) {
            return false;
        }
        Tile tile = bySection.get(section(position));
        if (tile == null) {
            return false;
        }
        Frame frame = tile.current();
        int cell = tile.index(local(position));
        if (cell < 0) {
            return false;
        }
        int signature = frame.signatures[cell];
        MaterialThermalLaw cellLaw = law(signature);
        if (cellLaw == null || material == signatures.isAir(signature)) {
            return false;
        }
        out.enthalpyJ = frame.h[cell];
        out.branch = frame.branches[cell];
        out.law = cellLaw;
        out.temperatureC = cellLaw.temperatureC(frame.h[cell], out.branch);
        out.naturalC = tile.natural[cell];
        out.sampleTick = tile.sampleTick;
        out.frozen = tile.frozen;
        out.requestSequence = tile.requestAt(cell);
        out.materialStateId = material ? signatures.materialStateId(signature) : -1;
        out.materialGeneration = material ? tile.materialGenerations[cell] : 0;
        out.waiting = waiting(frame, cell);
        out.vetoed = vetoed(frame, cell);
        out.ambientPassive = ambientPassive(frame, cell);
        return true;
    }

    /** Samples air at world coordinates with a deterministic nearest-air fallback when inside a non-air block. */
    public synchronized boolean sampleAir(double x, double y, double z, Sample out) {
        if (closed || bySection.isEmpty()) {
            return false;
        }
        int bx = (int) Math.floor(x);
        int by = (int) Math.floor(y);
        int bz = (int) Math.floor(z);
        double fx = x - bx;
        double fy = y - by;
        double fz = z - bz;
        long position = BlockPos.asLong(bx, by, bz);
        Tile tile = bySection.get(section(position));
        if (tile != null) {
            int cell = tile.index(local(position));
            if (cell >= 0 && law(tile.current().signatures[cell]) == airLaw) {
                out.temperatureC = sampleAirCell(tile, cell, fx, fy, fz);
                out.naturalC = tile.natural[cell];
                out.sampleTick = tile.sampleTick;
                out.frozen = tile.frozen;
                out.enthalpyJ = tile.current().h[cell];
                out.law = airLaw;
                out.branch = 0;
                out.materialStateId = -1;
                out.materialGeneration = 0;
                out.requestSequence = 0L;
                out.waiting = false;
                out.vetoed = false;
                out.ambientPassive = false;
                return true;
            }
            return sampleNearestAirNeighbor(bx, by, bz, fx, fy, fz, out);
        }
        int lx = bx & 15;
        int ly = by & 15;
        int lz = bz & 15;
        if (lx > 0 && lx < 15 && ly > 0 && ly < 15 && lz > 0 && lz < 15) {
            return false;
        }
        return sampleNearestAirNeighbor(bx, by, bz, fx, fy, fz, out);
    }

    private boolean sampleAirExactBlock(int bx, int by, int bz, double fx, double fy, double fz, Sample out) {
        long position = BlockPos.asLong(bx, by, bz);
        Tile tile = bySection.get(section(position));
        int cell = tile == null ? -1 : tile.index(local(position));
        if (cell < 0 || law(tile.current().signatures[cell]) != airLaw) {
            return false;
        }
        out.temperatureC = sampleAirCell(tile, cell, fx, fy, fz);
        out.naturalC = tile.natural[cell];
        out.sampleTick = tile.sampleTick;
        out.frozen = tile.frozen;
        out.enthalpyJ = tile.current().h[cell];
        out.law = airLaw;
        out.branch = 0;
        out.materialStateId = -1;
        out.materialGeneration = 0;
        out.requestSequence = 0L;
        out.waiting = false;
        out.vetoed = false;
        out.ambientPassive = false;
        return true;
    }

    private boolean sampleNearestAirNeighbor(int bx, int by, int bz, double fx, double fy, double fz, Sample out) {
        // Order: 0=+Y, 1=-Y, 2=+X, 3=-X, 4=+Z, 5=-Z (tie-breaks prefer +Y above crops/slabs/campfires).
        fallbackNeighborDist[0] = 1.0D - fy;
        fallbackNeighborDist[1] = fy;
        fallbackNeighborDist[2] = 1.0D - fx;
        fallbackNeighborDist[3] = fx;
        fallbackNeighborDist[4] = 1.0D - fz;
        fallbackNeighborDist[5] = fz;
        for (int i = 0; i < 6; i++) {
            fallbackNeighborOrder[i] = i;
        }
        for (int i = 1; i < 6; i++) {
            int key = fallbackNeighborOrder[i];
            double keyDist = fallbackNeighborDist[key];
            int j = i - 1;
            while (j >= 0 && fallbackNeighborDist[fallbackNeighborOrder[j]] > keyDist) {
                fallbackNeighborOrder[j + 1] = fallbackNeighborOrder[j];
                j--;
            }
            fallbackNeighborOrder[j + 1] = key;
        }
        for (int i = 0; i < 6; i++) {
            int dir = fallbackNeighborOrder[i];
            int nx = bx;
            int ny = by;
            int nz = bz;
            double nfx = fx;
            double nfy = fy;
            double nfz = fz;
            switch (dir) {
                case 0 -> { ny = by + 1; nfy = 0.0D; }
                case 1 -> { ny = by - 1; nfy = 1.0D; }
                case 2 -> { nx = bx + 1; nfx = 0.0D; }
                case 3 -> { nx = bx - 1; nfx = 1.0D; }
                case 4 -> { nz = bz + 1; nfz = 0.0D; }
                default -> { nz = bz - 1; nfz = 1.0D; }
            }
            if (sampleAirExactBlock(nx, ny, nz, nfx, nfy, nfz, out)) {
                return true;
            }
        }
        return false;
    }

    public synchronized AirFieldCheckpoint captureAir(long section, long brickMask, double naturalC) {
        return captureAir(section, brickMask, naturalC, null);
    }

    public synchronized AirFieldCheckpoint captureAir(long section, long brickMask, double naturalC, SectionSnapshot overlay) {
        Tile tile = bySection.get(section);
        if (closed || tile == null) {
            return null;
        }
        Frame frame = tile.current();
        boolean retainOnlyPerturbed = Double.isFinite(naturalC);
        AirFieldCheckpoint.Capture capture = new AirFieldCheckpoint.Capture(Double.NaN).atTick(tile.sampleTick);
        int x0 = SectionPos.x(section) << 4;
        int y0 = SectionPos.y(section) << 4;
        int z0 = SectionPos.z(section) << 4;
        for (int ordinal = 0; ordinal < tile.brickIds.length; ordinal++) {
            int brick = Byte.toUnsignedInt(tile.brickIds[ordinal]);
            if ((brickMask & 1L << brick) == 0L) {
                continue;
            }
            long mask = 0L;
            for (int cell = 0; cell < 64; cell++) {
                int signature = overlay == null
                        ? frame.signatures[ordinal * 64 + cell]
                        : overlay.signatures[BlockBrickLayout.pageBlock(brick, cell)];
                if (law(signature) == airLaw) {
                    mask |= 1L << cell;
                }
            }
            if (mask == 0L) {
                continue;
            }
            double[] values = new double[Long.bitCount(mask)];
            double departure = 0.0D;
            long cells = mask;
            int valueIndex = 0;
            while (cells != 0L) {
                int cell = Long.numberOfTrailingZeros(cells);
                cells &= cells - 1L;
                values[valueIndex] = (overlay == null
                        ? frame.h[ordinal * 64 + cell]
                        : overlay.enthalpyJ[BlockBrickLayout.pageBlock(brick, cell)]) * inverseAirCapacity;
                departure = Math.max(departure, Math.abs(values[valueIndex] - tile.natural[ordinal * 64 + cell]));
                valueIndex++;
            }
            if (retainOnlyPerturbed && !ThermalRetentionPolicy.retains(departure)) {
                continue;
            }
            capture.addCellBrick(x0, y0, z0, brick, mask, values);
        }
        return capture.finish();
    }

    public synchronized boolean applyMaterialControl(long position, int generation, double enthalpyJ, byte branch,
            boolean waiting, long requestSequence) {
        if (closed || stage != IDLE) {
            return false;
        }
        if (!Double.isFinite(enthalpyJ) || requestSequence < 0L) {
            throw new IllegalArgumentException("Invalid material control");
        }
        Tile tile = bySection.get(section(position));
        int cell = tile == null ? -1 : tile.index(local(position));
        if (cell < 0) {
            return false;
        }
        Frame frame = tile.current();
        if (!material(frame.signatures[cell]) || tile.materialGenerations[cell] != generation) {
            return false;
        }
        acceptedExternalJ += frame.h[cell] - enthalpyJ;
        frame.h[cell] = enthalpyJ;
        frame.branches[cell] = branch;
        setWaiting(frame, cell, waiting);
        setVetoed(frame, cell, false);
        setAmbientPassive(frame, cell, false);
        tile.setRequest(cell, requestSequence);
        tile.mutationRevision++;
        notifyResidency(tile);
        return true;
    }

    public synchronized boolean snapshot(long section, SectionSnapshot out) {
        return snapshot(section, out, true);
    }

    public synchronized boolean snapshotAccepted(long section, SectionSnapshot out) {
        return snapshot(section, out, false);
    }

    public synchronized void prepareGeometryRevision(long section, long revision) {
        Tile tile = bySection.get(section);
        if (tile == null) {
            return;
        }
        tile.pendingGeometryRevision = revision;
        if (tile.frozen) {
            tile.acceptGeometryRevision();
        }
    }

    private boolean snapshot(long section, SectionSnapshot out, boolean projectGeometry) {
        Tile tile = bySection.get(section);
        if (closed || tile == null) {
            return false;
        }
        Frame frame = tile.current();
        out.section = section;
        out.sampleTick = tile.sampleTick;
        out.activeBricks = 0L;
        out.ambientC = tile.ambientC;
        out.geometryRevision = projectGeometry && tile.geometryChanged && tile.pendingGeometryRevision >= 0L
                ? tile.pendingGeometryRevision
                : tile.geometryRevision;
        Arrays.fill(out.signatures, ThermalSignatureTable.UNRESOLVED);
        Arrays.fill(out.materialGenerations, 0);
        Arrays.fill(out.enthalpyJ, 0.0D);
        Arrays.fill(out.branches, (byte) 0);
        Arrays.fill(out.naturalC, Double.NaN);
        for (int cell = 0; cell < frame.h.length; cell++) {
            int pageCell = tile.pageCell(cell);
            out.signatures[pageCell] = frame.signatures[cell];
            out.materialGenerations[pageCell] = tile.materialGenerations[cell];
            out.enthalpyJ[pageCell] = frame.h[cell];
            out.naturalC[pageCell] = tile.natural[cell];
            out.branches[pageCell] = frame.branches[cell];
            if (projectGeometry && tile.geometryChanged && tile.changes != null && tile.changes[cell] != 0) {
                Frame trial = tile.working();
                out.signatures[pageCell] = trial.signatures[cell];
                out.materialGenerations[pageCell] = tile.workingGeneration(cell);
                out.enthalpyJ[pageCell] = projectedEnthalpy(tile, frame, trial, cell);
                MaterialThermalLaw nextLaw = law(trial.signatures[cell]);
                boolean converted = conversionKeepsMatter(tile, frame, trial, cell);
                boolean retainBranch = sameMatter(tile, frame, trial, cell)
                        && law(frame.signatures[cell]) == nextLaw
                        && !converted;
                boolean freshlyGrown = frame.signatures[cell] == ThermalSignatureTable.UNRESOLVED;
                boolean gameplayFromPassive = converted
                        && (tile.changes[cell] & 1 << Change.GAMEPLAY.ordinal()) != 0
                        && ambientPassive(frame, cell);
                double nextSensibleC = nextLaw == null ? 0.0D : nextLaw.temperatureC(out.enthalpyJ[pageCell], MaterialThermalLaw.SENSIBLE);
                boolean nextPassive = nextLaw != null && nextLaw != airLaw
                        && (retainBranch
                                ? ambientPassive(frame, cell) && nextLaw.cooling() != null && out.enthalpyJ[pageCell] <= nextLaw.cooling().sourceEnthalpyJ()
                                : (freshlyGrown || gameplayFromPassive) && isAmbientColdUntracked(nextLaw, nextSensibleC));
                out.branches[pageCell] = nextLaw == null ? 0 : nextPassive ? MaterialThermalLaw.SENSIBLE : retainBranch ? frame.branches[cell]
                        : nextLaw.initialBranch(nextSensibleC);
            }
            if (signatures.valid(out.signatures[pageCell])) {
                out.activeBricks |= 1L << Byte.toUnsignedInt(tile.brickIds[cell >>> 6]);
            }
        }
        return true;
    }

    public void projectSnapshotCell(SectionSnapshot out, int pageCell, int next, Change change) {
        int previous = out.signatures[pageCell];
        MaterialThermalLaw before = law(previous);
        MaterialThermalLaw after = law(next);
        boolean converted = (change == Change.PHASE || change == Change.GAMEPLAY)
                && material(previous) && material(next);
        boolean same = change != Change.REPLACEMENT && before != null && after != null
                && signatures.isAir(previous) == signatures.isAir(next)
                && signatures.sameMaterialType(previous, next);
        double nextJ = 0.0D;
        double natural = Double.isFinite(out.naturalC[pageCell]) ? out.naturalC[pageCell] : out.ambientC;
        if (after != null) {
            if (converted) {
                nextJ = convertedEnthalpy(before, after, out.enthalpyJ[pageCell], out.branches[pageCell], change == Change.GAMEPLAY);
            } else if (same) {
                nextJ = before.afterMassChange(out.enthalpyJ[pageCell], after, natural);
            } else if (before != null && before != airLaw && after == airLaw
                    && signatures.sameMaterialType(previous, next)) {
                nextJ = airLaw.enthalpyAtTemperature(before.temperatureC(out.enthalpyJ[pageCell], out.branches[pageCell]));
            } else {
                nextJ = replacementEnthalpy(before, out.enthalpyJ[pageCell], next, after, natural);
            }
        }
        out.enthalpyJ[pageCell] = nextJ;
        out.signatures[pageCell] = next;
        if (!same && !converted) {
            out.materialGenerations[pageCell] = 0;
        }
        if (after == null) {
            out.branches[pageCell] = 0;
        } else if (!(same && before == after && !converted)) {
            out.branches[pageCell] = after.initialBranch(after.temperatureC(nextJ, (byte) 0));
        }
    }

    public synchronized int currentMaterialGeneration(long position) {
        if (closed) {
            return -1;
        }
        Tile tile = bySection.get(section(position));
        int cell = tile == null ? -1 : tile.index(local(position));
        if (cell < 0) {
            return -1;
        }
        Frame frame = tile.geometryChanged ? tile.working() : tile.current();
        if (!material(frame.signatures[cell])) {
            return -1;
        }
        return tile.geometryChanged ? tile.workingGeneration(cell) : tile.materialGenerations[cell];
    }

    public synchronized int currentMaterialStateId(long position, int generation) {
        Tile tile = bySection.get(section(position));
        int cell = tile == null ? -1 : tile.index(local(position));
        if (closed || cell < 0) {
            return -1;
        }
        Frame frame = tile.geometryChanged ? tile.working() : tile.current();
        int signature = frame.signatures[cell];
        int currentGen = tile.geometryChanged ? tile.workingGeneration(cell) : tile.materialGenerations[cell];
        return material(signature) && currentGen == generation ? signatures.materialStateId(signature) : -1;
    }

    public synchronized boolean airReceiverMayRemain(long position) {
        Tile tile = bySection.get(section(position));
        int cell = tile == null ? -1 : tile.index(local(position));
        if (closed) {
            return false;
        }
        if (cell < 0) {
            return true;
        }
        int signature = (tile.geometryChanged ? tile.working() : tile.current()).signatures[cell];
        return !signatures.valid(signature) || law(signature) == airLaw;
    }

    private long tileTick(long section) {
        Tile tile = bySection.get(section);
        return tile == null ? initialTick : tile.sampleTick;
    }

    public synchronized boolean restoreValues(long section, double[] enthalpyJ, byte[] branches) {
        return restoreValues(section, enthalpyJ, branches, null, tileTick(section), tileTick(section), Double.POSITIVE_INFINITY);
    }

    public synchronized boolean restoreValues(long section, double[] enthalpyJ, byte[] branches, AirFieldCheckpoint savedAir,
            long savedTick, long restoreTick, double halfLifeSeconds) {
        Tile tile = bySection.get(section);
        if (closed || stage != IDLE || tile == null) {
            return false;
        }
        for (Frame frame : tile.frames) {
            for (int cell = 0; cell < frame.h.length; cell++) {
                int pageCell = tile.pageCell(cell);
                MaterialThermalLaw cellLaw = law(frame.signatures[cell]);
                if (cellLaw == null) {
                    continue;
                }
                frame.h[cell] = enthalpyJ[pageCell];
                frame.branches[cell] = branches[pageCell];
                MaterialThermalLaw.Transition edge = cellLaw.transition(frame.branches[cell]);
                setWaiting(frame, cell, edge != null && edge.complete(frame.h[cell]));
                setVetoed(frame, cell, false);
                setAmbientPassive(frame, cell, cellLaw != airLaw
                        && isAmbientColdRestore(cellLaw, frame.h[cell], frame.branches[cell], tile.natural[cell]));
            }
        }
        if (savedAir != null) {
            double rate = DormantThermalCooling.rate(halfLifeSeconds);
            Frame frame = tile.current();
            for (int cell = 0; cell < frame.h.length; cell++) {
                if (law(frame.signatures[cell]) != airLaw) {
                    continue;
                }
                int pageCell = tile.pageCell(cell);
                int brick = Byte.toUnsignedInt(tile.brickIds[cell >>> 6]);
                long sampled = savedAir.sampleTickAt(
                        (SectionPos.x(section) << 4) + (pageCell & 15) + 0.5D,
                        (SectionPos.y(section) << 4) + (pageCell >>> 8) + 0.5D,
                        (SectionPos.z(section) << 4) + (pageCell >>> 4 & 15) + 0.5D,
                        savedTick);
                double factor = DormantThermalCooling.factor(sampled, restoreTick, rate);
                double value = savedAir.blockCenterC(brick, cell & 63);
                double temperature = Double.isFinite(value)
                        ? DormantThermalCooling.temperature(value, tile.natural[cell], factor)
                        : enthalpyJ[pageCell] * inverseAirCapacity;
                double restoredH = temperature * airLaw.capacityJPerK();
                for (Frame destination : tile.frames) {
                    destination.h[cell] = restoredH;
                }
            }
        }
        tile.mutationRevision++;
        notifyResidency(tile);
        invalidateQueries();
        return true;
    }

    /** Restores a single material cell on an idle tile (used when admitting bricks from dormant storage). */
    public synchronized boolean restoreIdleMaterialCell(long position, int expectedStateId, double enthalpyJ, byte branch) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.get(section(position));
        int cell = tile == null ? -1 : tile.index(local(position));
        if (cell < 0) {
            return false;
        }
        Frame current = tile.current();
        int sig = current.signatures[cell];
        if (!material(sig) || signatures.materialStateId(sig) != expectedStateId) {
            return false;
        }
        MaterialThermalLaw cellLaw = law(sig);
        if (cellLaw == null) {
            return false;
        }
        acceptedExternalJ += current.h[cell] - enthalpyJ;
        MaterialThermalLaw.Transition edge = cellLaw.transition(branch);
        boolean isWaiting = edge != null && edge.complete(enthalpyJ);
        boolean passive = isAmbientColdRestore(cellLaw, enthalpyJ, branch, tile.natural[cell]);
        for (Frame frame : tile.frames) {
            frame.h[cell] = enthalpyJ;
            frame.branches[cell] = branch;
            setWaiting(frame, cell, isWaiting);
            setVetoed(frame, cell, false);
            setAmbientPassive(frame, cell, passive);
        }
        tile.mutationRevision++;
        invalidateQueries();
        return true;
    }

    /** Restores air cells for selected bricks on an idle tile using a per-cell callback. */
    public synchronized boolean restoreIdleAirBricks(long section, long bricks, RestoredAirCells temperatures, boolean hasCellSamples) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.get(section);
        if (tile == null) {
            return false;
        }
        Frame current = tile.current();
        for (int cell = 0; cell < current.h.length; cell++) {
            int brick = Byte.toUnsignedInt(tile.brickIds[cell >>> 6]);
            if ((bricks & 1L << brick) == 0L) {
                continue;
            }
            int sig = current.signatures[cell];
            MaterialThermalLaw cellLaw = law(sig);
            if (cellLaw != airLaw && !(hasCellSamples && inheritsAirOnPlacement(sig))) {
                continue;
            }
            double value = temperatures.temperatureC(brick, cell & 63, tile.natural[cell]);
            if (!Double.isFinite(value)) {
                continue;
            }
            double restoredH = cellLaw.enthalpyAtTemperature(value);
            byte branch = cellLaw == airLaw ? 0 : cellLaw.initialBranch(value);
            MaterialThermalLaw.Transition edge = cellLaw == airLaw ? null : cellLaw.transition(branch);
            boolean isWaiting = edge != null && edge.complete(restoredH);
            acceptedExternalJ += current.h[cell] - restoredH;
            for (Frame frame : tile.frames) {
                frame.h[cell] = restoredH;
                frame.branches[cell] = branch;
                setWaiting(frame, cell, isWaiting);
                setVetoed(frame, cell, false);
                setAmbientPassive(frame, cell, false);
            }
        }
        tile.mutationRevision++;
        invalidateQueries();
        return true;
    }

    public synchronized boolean hasSection(long section) {
        return !closed && bySection.containsKey(section);
    }

    public synchronized double naturalC(long position) {
        Tile tile = closed ? null : bySection.get(section(position));
        int cell = tile == null ? -1 : tile.index(local(position));
        return cell < 0 ? Double.NaN : tile.natural[cell];
    }

    public synchronized boolean activeBrick(long section, int brick, double thresholdC) {
        Tile tile = bySection.get(section);
        int ordinal = tile == null ? -1 : tile.brickSlots[brick];
        if (closed || ordinal < 0 || !tile.published || tile.frozen) {
            return false;
        }
        Frame frame = tile.current();
        for (int cell = ordinal * 64, end = cell + 64; cell < end; cell++) {
            MaterialThermalLaw cellLaw = law(frame.signatures[cell]);
            if (cellLaw == null || isVetoEquilibrium(tile, frame, cell, cellLaw)) {
                continue;
            }
            MaterialThermalLaw.Transition edge = cellLaw.transition(frame.branches[cell]);
            if ((waiting(frame, cell) && !vetoed(frame, cell))
                    || (edge != null && edge.progress(frame.h[cell]) > 0.0D && !vetoed(frame, cell))
                    || Math.abs(cellLaw.temperatureC(frame.h[cell], frame.branches[cell]) - tile.natural[cell]) >= thresholdC) {
                return true;
            }
        }
        return false;
    }

    public synchronized double brickMaxDepartureC(long section, int brick) {
        Tile tile = bySection.get(section);
        int ordinal = tile == null ? -1 : tile.brickSlots[brick];
        if (closed || ordinal < 0 || tile.frozen) {
            return 0.0D;
        }
        Frame frame = tile.current();
        double max = 0.0D;
        for (int cell = ordinal * 64, end = cell + 64; cell < end; cell++) {
            MaterialThermalLaw cellLaw = law(frame.signatures[cell]);
            if (cellLaw == null || isVetoEquilibrium(tile, frame, cell, cellLaw)) {
                continue;
            }
            double departure = Math.abs(cellLaw.temperatureC(frame.h[cell], frame.branches[cell]) - tile.natural[cell]);
            if (departure > max) {
                max = departure;
            }
        }
        return max;
    }

    public synchronized boolean hasPendingGeometryChange(long section) {
        Tile tile = bySection.get(section);
        return !closed && tile != null && tile.geometryChanged;
    }

    public synchronized boolean hasValidResidencySummary(long section) {
        Tile tile = bySection.get(section);
        return !closed && tile != null && !tile.frozen && tile.current().summaryBasis == tile.mutationRevision;
    }

    /** Resolves section residency, material generation, and state compatibility for a batch of pending records under one lock. */
    public synchronized void resolveCutRecords(
            long[] positions,
            int[] faces,
            int[] expectedStateIds,
            int count,
            int[] outGenerations,
            byte[] outActions) {
        if (closed) {
            Arrays.fill(outActions, 0, count, CUT_RECORD_KEEP_PENDING);
            return;
        }
        for (int i = 0; i < count; i++) {
            long position = positions[i];
            Tile tile = bySection.get(section(position));
            if (tile == null) {
                outActions[i] = CUT_RECORD_KEEP_PENDING;
                continue;
            }
            if (faces[i] >= 0 && !tile.frozen) {
                outGenerations[i] = -1;
                outActions[i] = CUT_RECORD_DISPATCH;
                continue;
            }
            int cell = tile.index(local(position));
            if (cell < 0) {
                outActions[i] = CUT_RECORD_KEEP_PENDING;
                continue;
            }
            Frame frame = tile.geometryChanged ? tile.working() : tile.current();
            int signature = frame.signatures[cell];
            if (faces[i] >= 0) {
                // A paused air outlet can still be replaced while its chunk is loaded.
                outActions[i] = !signatures.valid(signature) || law(signature) == airLaw
                        ? CUT_RECORD_KEEP_PENDING : CUT_RECORD_DROP_STALE;
                continue;
            }
            if (!material(signature)) {
                outActions[i] = signatures.valid(signature) ? CUT_RECORD_DROP_STALE : CUT_RECORD_KEEP_PENDING;
                continue;
            }
            int gen = tile.geometryChanged ? tile.workingGeneration(cell) : tile.materialGenerations[cell];
            int expectedStateId = expectedStateIds[i];
            if (expectedStateId >= 0) {
                int liveState = signatures.materialStateId(signature);
                if (liveState >= 0 && liveState != expectedStateId) {
                    outActions[i] = CUT_RECORD_DROP_STALE;
                    continue;
                }
            }
            outGenerations[i] = gen;
            outActions[i] = tile.frozen ? CUT_RECORD_KEEP_PENDING : CUT_RECORD_DISPATCH;
        }
    }

    /** Inspects resident solid targets for positive-energy spillover headroom under one lock. */
    public synchronized void inspectSolidHeatTargets(
            long[] positions,
            int count,
            double ceilingC,
            int[] outGenerations,
            int[] outStateIds,
            double[] outHeadroomJ) {
        if (closed || !Double.isFinite(ceilingC)) {
            Arrays.fill(outGenerations, 0, count, -1);
            Arrays.fill(outStateIds, 0, count, -1);
            Arrays.fill(outHeadroomJ, 0, count, 0.0D);
            return;
        }
        long lastSectionKey = Long.MIN_VALUE;
        Tile lastTile = null;
        for (int i = 0; i < count; i++) {
            outGenerations[i] = -1;
            outStateIds[i] = -1;
            outHeadroomJ[i] = 0.0D;
            long position = positions[i];
            long secKey = section(position);
            Tile tile;
            if (secKey == lastSectionKey) {
                tile = lastTile;
            } else {
                tile = bySection.get(secKey);
                lastSectionKey = secKey;
                lastTile = tile;
            }
            if (tile == null || tile.frozen) {
                continue;
            }
            int cell = tile.index(local(position));
            if (cell < 0) {
                continue;
            }
            Frame current = tile.current();
            Frame active = tile.geometryChanged ? tile.working() : current;
            int signature = active.signatures[cell];
            if (!material(signature)) {
                continue;
            }
            MaterialThermalLaw cellLaw = law(signature);
            if (cellLaw == null) {
                continue;
            }
            double h;
            byte branch;
            boolean isWaiting;
            if (!tile.geometryChanged
                    || (current.signatures[cell] == signature && (tile.changes == null || tile.changes[cell] == 0))) {
                h = current.h[cell];
                branch = current.branches[cell];
                isWaiting = waiting(current, cell);
            } else {
                MaterialThermalLaw oldLaw = law(current.signatures[cell]);
                boolean converted = conversionKeepsMatter(tile, current, active, cell);
                boolean same = sameMatter(tile, current, active, cell);
                h = projectedEnthalpy(tile, current, active, cell);
                boolean keepBranch = same && oldLaw == cellLaw && !converted;
                branch = keepBranch
                        ? current.branches[cell]
                        : cellLaw.initialBranch(cellLaw.temperatureC(h, (byte) 0));
                MaterialThermalLaw.Transition nextEdge = cellLaw.transition(branch);
                isWaiting = nextEdge != null && nextEdge.stillWaiting(h, keepBranch && waiting(current, cell));
            }
            if (isWaiting) {
                continue;
            }
            MaterialThermalLaw.Transition heating = cellLaw.heating();
            double headroom;
            if (heating != null && heating.transitionTemperatureC() <= ceilingC) {
                // Uncap in-plateau melting cells so conduction loss cannot stall them short of targetEnthalpyJ.
                headroom = branch == MaterialThermalLaw.HEATING
                        ? Double.POSITIVE_INFINITY
                        : Math.max(0.0D, heating.targetEnthalpyJ() - h);
            } else {
                double maxH = cellLaw.enthalpyAtTemperature(ceilingC);
                if (heating != null) {
                    maxH = Math.min(maxH, heating.sourceEnthalpyJ());
                }
                headroom = maxH - h;
            }
            if (headroom <= 0.0D || Double.isNaN(headroom)) {
                continue;
            }
            outGenerations[i] = tile.geometryChanged ? tile.workingGeneration(cell) : tile.materialGenerations[cell];
            outStateIds[i] = signatures.materialStateId(signature);
            outHeadroomJ[i] = headroom;
        }
    }

    public synchronized double sectionMaxDepartureC(long section) {
        Tile tile = bySection.get(section);
        if (closed || tile == null || tile.frozen) {
            return 0.0D;
        }
        Frame frame = tile.current();
        if (frame.summaryBasis == tile.mutationRevision) {
            double max = 0.0D;
            for (double dep : frame.brickMaxDepartureC) {
                if (dep > max) {
                    max = dep;
                }
            }
            return max;
        }
        double max = 0.0D;
        for (int cell = 0; cell < frame.h.length; cell++) {
            MaterialThermalLaw cellLaw = law(frame.signatures[cell]);
            if (cellLaw == null || isVetoEquilibrium(tile, frame, cell, cellLaw)) {
                continue;
            }
            double departure = Math.abs(cellLaw.temperatureC(frame.h[cell], frame.branches[cell]) - tile.natural[cell]);
            if (departure > max) {
                max = departure;
            }
        }
        return max;
    }

    public synchronized boolean hasActivePhaseInBrick(long section, int brick) {
        Tile tile = bySection.get(section);
        int ordinal = tile == null ? -1 : tile.brickSlots[brick];
        if (closed || ordinal < 0 || tile.frozen) {
            return false;
        }
        Frame frame = tile.current();
        if ((frame.waiting[ordinal] & ~frame.vetoed[ordinal]) != 0L) {
            return true;
        }
        for (int cell = ordinal * 64, end = cell + 64; cell < end; cell++) {
            if (frame.branches[cell] != MaterialThermalLaw.SENSIBLE && !vetoed(frame, cell)) {
                MaterialThermalLaw cellLaw = law(frame.signatures[cell]);
                MaterialThermalLaw.Transition edge = cellLaw == null ? null : cellLaw.transition(frame.branches[cell]);
                if (edge != null && edge.progress(frame.h[cell]) > 0.0D) {
                    return true;
                }
            }
        }
        return false;
    }

    public synchronized boolean airFaceAtThreshold(long section, int brick, BlockFace face, int eligible, double thresholdC) {
        Tile tile = bySection.get(section);
        int ordinal = tile == null ? -1 : tile.brickSlots[brick];
        if (closed || ordinal < 0) {
            return false;
        }
        Frame frame = tile.current();
        int axis = face.ordinal() / 2;
        int side = (face.ordinal() & 1) * 3;
        for (int patches = eligible & 0xffff; patches != 0; patches &= patches - 1) {
            int cell = ordinal * 64 + BlockBrickLayout.faceBlock(axis, side, Integer.numberOfTrailingZeros(patches));
            int signature = frame.signatures[cell];
            if (signatures.isAir(signature) && signatures.airPermeability(signature) > 0
                    && Math.abs(airLaw.temperatureC(frame.h[cell], frame.branches[cell]) - tile.natural[cell]) >= thresholdC) {
                return true;
            }
        }
        return false;
    }

    public static final class ResidencyAnalysis {
        public long allocatedMask;
        public long activeOrPhaseMask;
        public long expandBrickMask;
        public final byte[] expandFaceMasks = new byte[64];
    }

    private static byte quantizeDeparture(double departureC) {
        if (!(departureC > 0.0D)) {
            return 0;
        }
        int quantized = (int) (departureC * 20.0D);
        return (byte) Math.min(255, quantized);
    }

    private void summarizeNextTile() {
        if (tileCursor == stepTiles.size()) {
            stage = READY;
            tileCursor = 0;
            return;
        }
        Tile tile = stepTiles.get(tileCursor++);
        if (!tile.paused() && tile.preparedSequence == input.sequence()) {
            summarizeWorkingFrame(tile);
        }
    }

    private void summarizeWorkingFrame(Tile tile) {
        Frame frame = tile.working();
        int brickCount = tile.brickIds.length;
        long phaseMask = 0L;
        for (int ordinal = 0; ordinal < brickCount; ordinal++) {
            int brick = Byte.toUnsignedInt(tile.brickIds[ordinal]);
            boolean phase = (frame.waiting[ordinal] & ~frame.vetoed[ordinal]) != 0L;
            double maxDep = 0.0D;
            double f0 = 0.0D;
            double f1 = 0.0D;
            double f2 = 0.0D;
            double f3 = 0.0D;
            double f4 = 0.0D;
            double f5 = 0.0D;
            int base = ordinal * 64;
            for (int local = 0; local < 64; local++) {
                int cell = base + local;
                int sig = frame.signatures[cell];
                MaterialThermalLaw cellLaw = law(sig);
                if (cellLaw == null || isVetoEquilibrium(tile, frame, cell, cellLaw)) {
                    continue;
                }
                byte branch = frame.branches[cell];
                if (!phase && branch != MaterialThermalLaw.SENSIBLE && !vetoed(frame, cell)) {
                    MaterialThermalLaw.Transition edge = cellLaw.transition(branch);
                    if (edge != null && edge.progress(frame.h[cell]) > 0.0D) {
                        phase = true;
                    }
                }
                double dep = Math.abs(cellLaw.temperatureC(frame.h[cell], branch) - tile.natural[cell]);
                if (dep > maxDep) {
                    maxDep = dep;
                }
                int lx = local & 3;
                if (lx == 0) {
                    if (dep > f0) {
                        f0 = dep;
                    }
                } else if (lx == 3) {
                    if (dep > f1) {
                        f1 = dep;
                    }
                }
                int ly = local >>> 4;
                if (ly == 0) {
                    if (dep > f2) {
                        f2 = dep;
                    }
                } else if (ly == 3) {
                    if (dep > f3) {
                        f3 = dep;
                    }
                }
                int lz = (local >>> 2) & 3;
                if (lz == 0) {
                    if (dep > f4) {
                        f4 = dep;
                    }
                } else if (lz == 3) {
                    if (dep > f5) {
                        f5 = dep;
                    }
                }
            }
            frame.brickMaxDepartureC[ordinal] = maxDep;
            int fBase = ordinal * 6;
            frame.brickFaceMaxDepartureQ[fBase] = quantizeDeparture(f0);
            frame.brickFaceMaxDepartureQ[fBase + 1] = quantizeDeparture(f1);
            frame.brickFaceMaxDepartureQ[fBase + 2] = quantizeDeparture(f2);
            frame.brickFaceMaxDepartureQ[fBase + 3] = quantizeDeparture(f3);
            frame.brickFaceMaxDepartureQ[fBase + 4] = quantizeDeparture(f4);
            frame.brickFaceMaxDepartureQ[fBase + 5] = quantizeDeparture(f5);
            if (phase) {
                phaseMask |= 1L << brick;
            }
        }
        frame.phaseBrickMask = phaseMask;
        frame.summaryBasis = tile.stepSummaryBasis;
    }

    /** Single-pass residency scan per section: uses worker-computed brick maxima when clean, falling back to direct scan. */
    public synchronized boolean analyzeSectionResidency(
            long section, double enterC, double exitC, ResidencyAnalysis out) {
        return analyzeSectionResidency(section, enterC, exitC, out, true);
    }

    /** Direct cell-scan residency analysis for verification against the worker-computed summary. */
    public synchronized boolean analyzeSectionResidencyDirect(
            long section, double enterC, double exitC, ResidencyAnalysis out) {
        return analyzeSectionResidency(section, enterC, exitC, out, false);
    }

    private boolean analyzeSectionResidency(
            long section, double enterC, double exitC, ResidencyAnalysis out, boolean allowSummary) {
        Tile tile = bySection.get(section);
        if (closed || tile == null || tile.frozen || tile.activeBricks == 0L) {
            out.allocatedMask = 0L;
            out.activeOrPhaseMask = 0L;
            out.expandBrickMask = 0L;
            return false;
        }
        out.allocatedMask = tile.activeBricks;
        Frame frame = tile.current();
        boolean checkExpand = tile.published && enterC < Double.POSITIVE_INFINITY;
        double scaledEnter = checkExpand ? enterC * 20.0D : 0.0D;
        boolean exactFaceThreshold = exitC > 0.0D
                && (!checkExpand
                        || (scaledEnter > 0.0D
                                && scaledEnter <= 255.0D
                                && scaledEnter == Math.rint(scaledEnter)
                                && Math.nextDown(enterC) * 20.0D < scaledEnter));
        byte[] faceMasks = out.expandFaceMasks;
        int brickCount = tile.brickIds.length;
        if (allowSummary && exactFaceThreshold && frame.summaryBasis == tile.mutationRevision) {
            int enterQ = checkExpand ? (int) scaledEnter : 256;
            long activeMask = frame.phaseBrickMask;
            long expandMask = 0L;
            for (int ordinal = 0; ordinal < brickCount; ordinal++) {
                int brick = Byte.toUnsignedInt(tile.brickIds[ordinal]);
                long bit = 1L << brick;
                if ((activeMask & bit) == 0L && frame.brickMaxDepartureC[ordinal] >= exitC) {
                    activeMask |= bit;
                }
                int faces = 0;
                if (checkExpand && frame.brickMaxDepartureC[ordinal] >= enterC) {
                    int fBase = ordinal * 6;
                    if (Byte.toUnsignedInt(frame.brickFaceMaxDepartureQ[fBase]) >= enterQ) {
                        faces |= 1;
                    }
                    if (Byte.toUnsignedInt(frame.brickFaceMaxDepartureQ[fBase + 1]) >= enterQ) {
                        faces |= 2;
                    }
                    if (Byte.toUnsignedInt(frame.brickFaceMaxDepartureQ[fBase + 2]) >= enterQ) {
                        faces |= 4;
                    }
                    if (Byte.toUnsignedInt(frame.brickFaceMaxDepartureQ[fBase + 3]) >= enterQ) {
                        faces |= 8;
                    }
                    if (Byte.toUnsignedInt(frame.brickFaceMaxDepartureQ[fBase + 4]) >= enterQ) {
                        faces |= 16;
                    }
                    if (Byte.toUnsignedInt(frame.brickFaceMaxDepartureQ[fBase + 5]) >= enterQ) {
                        faces |= 32;
                    }
                }
                if (faces != 0) {
                    expandMask |= bit;
                    faceMasks[brick] = (byte) faces;
                } else {
                    faceMasks[brick] = 0;
                }
            }
            out.activeOrPhaseMask = activeMask;
            out.expandBrickMask = expandMask;
            return true;
        }
        long activeMask = 0L;
        long expandMask = 0L;
        for (int ordinal = 0; ordinal < brickCount; ordinal++) {
            int brick = Byte.toUnsignedInt(tile.brickIds[ordinal]);
            long bit = 1L << brick;
            boolean keep = (frame.waiting[ordinal] & ~frame.vetoed[ordinal]) != 0L;
            int faces = 0;
            int base = ordinal * 64;
            for (int local = 0; local < 64; local++) {
                int cell = base + local;
                int sig = frame.signatures[cell];
                MaterialThermalLaw cellLaw = law(sig);
                if (cellLaw == null || isVetoEquilibrium(tile, frame, cell, cellLaw)) {
                    continue;
                }
                byte branch = frame.branches[cell];
                if (!keep && branch != MaterialThermalLaw.SENSIBLE && !vetoed(frame, cell)) {
                    MaterialThermalLaw.Transition edge = cellLaw.transition(branch);
                    if (edge != null && edge.progress(frame.h[cell]) > 0.0D) {
                        keep = true;
                    }
                }
                double dep = Math.abs(cellLaw.temperatureC(frame.h[cell], branch) - tile.natural[cell]);
                if (dep >= exitC) {
                    keep = true;
                }
                if (checkExpand && dep >= enterC) {
                    int lx = local & 3;
                    int lz = (local >>> 2) & 3;
                    int ly = local >>> 4;
                    if (lx == 0) {
                        faces |= 1;
                    } else if (lx == 3) {
                        faces |= 2;
                    }
                    if (ly == 0) {
                        faces |= 4;
                    } else if (ly == 3) {
                        faces |= 8;
                    }
                    if (lz == 0) {
                        faces |= 16;
                    } else if (lz == 3) {
                        faces |= 32;
                    }
                }
            }
            if (keep) {
                activeMask |= bit;
            }
            if (faces != 0) {
                expandMask |= bit;
                faceMasks[brick] = (byte) faces;
            } else {
                faceMasks[brick] = 0;
            }
        }
        out.activeOrPhaseMask = activeMask;
        out.expandBrickMask = expandMask;
        return true;
    }

    /** Checks whether any boundary cell on a brick face (air or material) exceeds the expansion threshold. */
    public synchronized boolean boundaryFaceAtThreshold(long section, int brick, BlockFace face, double thresholdC) {
        Tile tile = bySection.get(section);
        int ordinal = tile == null ? -1 : tile.brickSlots[brick];
        if (closed || ordinal < 0 || !tile.published || tile.frozen) {
            return false;
        }
        Frame frame = tile.current();
        int axis = face.ordinal() / 2;
        int side = (face.ordinal() & 1) * 3;
        for (int i = 0; i < 16; i++) {
            int cell = ordinal * 64 + BlockBrickLayout.faceBlock(axis, side, i);
            int signature = frame.signatures[cell];
            MaterialThermalLaw cellLaw = law(signature);
            if (cellLaw == null) {
                continue;
            }
            if (Math.abs(cellLaw.temperatureC(frame.h[cell], frame.branches[cell]) - tile.natural[cell]) >= thresholdC) {
                return true;
            }
        }
        return false;
    }

    public synchronized boolean hasPublishedSection(long section) {
        Tile tile = bySection.get(section);
        return !closed && tile != null && tile.published;
    }

    public synchronized void forEachSection(LongConsumer consumer) {
        if (closed) {
            return;
        }
        for (Tile tile : ordered) {
            consumer.accept(tile.section);
        }
    }

    /** Visits each resident chunk once, including frozen chunks. The visitor must not add or retire sections. */
    public synchronized void forEachResidentChunk(LongConsumer visitor) {
        if (!closed) {
            sectionCountByChunk.keySet().forEach(visitor);
        }
    }

    /** Whether a live solver clock exists, independently of retained frozen sections. */
    public synchronized boolean hasAdvancingSections() {
        return !closed && frozenSectionCount < ordered.size();
    }

    public synchronized void forEachSectionInChunk(long chunk, LongConsumer consumer) {
        if (closed || sectionCountByChunk.get(chunk) <= 0) {
            return;
        }
        for (int y = minimumSectionY; y <= maximumSectionY; y++) {
            long section = SectionPos.asLong(ChunkPos.getX(chunk), y, ChunkPos.getZ(chunk));
            if (bySection.containsKey(section)) {
                consumer.accept(section);
            }
        }
    }

    public synchronized long activeBricks(long section) {
        Tile tile = bySection.get(section);
        return closed || tile == null ? 0L : capturedBricks(tile);
    }

    public synchronized long allocatedBricks(long section) {
        Tile tile = bySection.get(section);
        return closed || tile == null ? 0L : tile.activeBricks;
    }

    private long capturedBricks(Tile tile) {
        Frame frame = tile.current();
        long captured = 0L;
        for (int ordinal = 0; ordinal < tile.brickIds.length; ordinal++) {
            for (int cell = ordinal * 64, end = cell + 64; cell < end; cell++) {
                if (signatures.valid(frame.signatures[cell])) {
                    captured |= 1L << Byte.toUnsignedInt(tile.brickIds[ordinal]);
                    break;
                }
            }
        }
        return captured;
    }

    public boolean idle() {
        return stage == IDLE;
    }

    public boolean ready() {
        return stage == READY;
    }

    public synchronized int sectionCellCount(long section) {
        Tile tile = bySection.get(section);
        return closed || tile == null ? 0 : tile.current().h.length;
    }

    public synchronized boolean freeze(long section) {
        Tile tile = bySection.get(section);
        if (closed || tile == null || (stage != IDLE && (selected(tile) || tile.geometryChanged))) {
            return false;
        }
        if (tile.geometryChanged) {
            double before = ownedEnthalpyJ(tile.current());
            trialExternalJ = acceptedExternalJ;
            if (!tile.geometryPrepared) {
                prepareTile(tile);
            }
            tile.publishWorkingFrame();
            acceptedExternalJ += before - ownedEnthalpyJ(tile.current());
            tile.geometryPrepared = false;
            tile.mutationRevision++;
        }
        if (!tile.frozen) {
            frozenSectionCount++;
            tile.frozen = true;
        }
        tile.activateAt = Long.MIN_VALUE;
        domainsDirty = true;
        invalidateQueries();
        return true;
    }

    public synchronized boolean canAdvance(long section) {
        Tile tile = bySection.get(section);
        return tile != null && !tile.frozen;
    }

    public synchronized boolean thaw(long section, double ambientC, double halfLifeSeconds) {
        return thaw(section, ambientC, halfLifeSeconds, latestTick(), null);
    }

    public synchronized boolean thaw(long section, double ambientC, double halfLifeSeconds, long tick, LongSet influence) {
        if (stage != IDLE || !stageThaw(section, ambientC, halfLifeSeconds, tick)) {
            return false;
        }
        activate(section, influence);
        return true;
    }

    public synchronized boolean stageThaw(long section, double ambientC, double halfLifeSeconds, long tick) {
        if (closed || !Double.isFinite(ambientC)) {
            return false;
        }
        Tile tile = bySection.get(section);
        if (tile == null || (!tile.frozen && stage != IDLE)) {
            return false;
        }
        if (!tile.frozen) {
            tile.ambientC = ambientC;
            if (tile.profile == null) {
                shiftToNatural(tile);
            } else {
                invalidateQueries();
            }
            return true;
        }
        tile.activateAt = Math.max(tick, tile.sampleTick);
        tile.reentryAmbientC = ambientC;
        tile.reentryHalfLife = halfLifeSeconds;
        activationRevision++;
        return true;
    }

    @FunctionalInterface
    public interface ActivationConsumer {
        void accept(long section, long tick);
    }

    private long activationRevision;

    public long activationRevision() {
        return activationRevision;
    }

    public synchronized void forEachPendingActivation(ActivationConsumer consumer) {
        for (Tile tile : ordered) {
            if (tile.frozen && tile.activateAt != Long.MIN_VALUE) {
                consumer.accept(tile.section, tile.activateAt);
            }
        }
    }

    public synchronized long pendingActivationTick(long section) {
        Tile tile = bySection.get(section);
        return tile == null || !tile.frozen ? Long.MIN_VALUE : tile.activateAt;
    }

    public synchronized boolean activate(long section, LongSet influence) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.get(section);
        if (tile == null || !tile.frozen || tile.activateAt == Long.MIN_VALUE) {
            return false;
        }
        if (influence != null && !atBoundary(influence, tile.activateAt)) {
            return false;
        }
        tile.ambientC = tile.reentryAmbientC;
        initializeNatural(tile);
        Frame frame = tile.current();
        double rate = DormantThermalCooling.rate(tile.reentryHalfLife);
        for (int cell = 0; cell < frame.h.length; cell++) {
            MaterialThermalLaw cellLaw = law(frame.signatures[cell]);
            if (cellLaw == null || waiting(frame, cell)) {
                continue;
            }
            double old = frame.h[cell];
            MaterialThermalLaw activeLaw = effectiveLaw(frame, cell, frame.signatures[cell], cellLaw);
            restoredMaterial.setStored(old, activeLaw, frame.branches[cell], tile.sampleTick);
            DormantThermalCooling.project(restoredMaterial, tile.activateAt, tile.natural[cell], rate);
            frame.h[cell] = restoredMaterial.enthalpyJ();
            frame.branches[cell] = restoredMaterial.branch();
            updateAmbientPassive(frame, cell, cellLaw);
            MaterialThermalLaw.Transition edge = activeLaw.transition(frame.branches[cell]);
            setWaiting(frame, cell, edge != null && edge.complete(frame.h[cell]));
            acceptedExternalJ += old - frame.h[cell];
        }
        finishActivation(tile, tile.activateAt);
        return true;
    }

    /**
     * Rejoins the caller's solver boundary after block ticking resumes. Both stored enthalpy and
     * phase progress survive the pause without a per-cell projection or any elapsed-time catch-up.
     */
    public synchronized boolean resumeFrozen(long section, long tick) {
        if (closed || stage != IDLE) {
            return false;
        }
        Tile tile = bySection.get(section);
        if (tile == null || !tile.frozen || tick < tile.sampleTick) {
            return false;
        }
        finishActivation(tile, tick);
        return true;
    }

    private void finishActivation(Tile tile, long tick) {
        tile.sampleTick = tile.activeSince = tick;
        frozenSectionCount--;
        tile.frozen = false;
        tile.mutationRevision++;
        latestLifetimeStart = Math.max(latestLifetimeStart, tile.activeSince);
        tile.activateAt = Long.MIN_VALUE;
        activationRevision++;
        domainsDirty = true;
        invalidateQueries();
        notifyResidency(tile);
    }

    public synchronized boolean frozen(long section) {
        Tile tile = bySection.get(section);
        return tile != null && tile.frozen;
    }

    public synchronized long activeSince(long section) {
        Tile tile = bySection.get(section);
        return tile == null ? Long.MIN_VALUE : tile.activeSince;
    }

    public synchronized boolean ambient(long section, double temperatureC) {
        if (closed || stage != IDLE || !Double.isFinite(temperatureC)) {
            return false;
        }
        Tile tile = bySection.get(section);
        if (tile == null) {
            return false;
        }
        tile.ambientC = temperatureC;
        if (tile.profile == null) {
            shiftToNatural(tile);
        } else {
            invalidateQueries();
        }
        return true;
    }

    public synchronized double totalEnthalpyJ() {
        double total = 0.0D;
        for (Tile tile : ordered) {
            total += ownedEnthalpyJ(tile.current());
        }
        return total;
    }

    private double ownedEnthalpyJ(Frame frame) {
        double total = 0.0D;
        for (double value : frame.h) {
            total += value;
        }
        return total;
    }

    public synchronized long acceptedTick() {
        long tick = Long.MAX_VALUE;
        for (Tile tile : ordered) {
            if (!tile.frozen) {
                tick = Math.min(tick, tile.sampleTick);
            }
        }
        return tick == Long.MAX_VALUE ? latestTick() : tick;
    }

    public synchronized long latestTick() {
        long tick = initialTick;
        for (Tile tile : ordered) {
            tick = Math.max(tick, tile.sampleTick);
        }
        return tick;
    }

    public double airCapacityJPerK() {
        return airLaw.capacityJPerK();
    }

    public ThermalSignatureTable signatureTable() {
        return signatures;
    }

    public long pairUpdates() {
        return pairUpdates;
    }

    public long changedCells() {
        return geometryCells;
    }

    public long activeNanos() {
        return activeNanos;
    }

    public synchronized double externalEnergyJ() {
        return acceptedExternalJ;
    }

    public synchronized double rejectedInputJ() {
        return acceptedRejectedInputJ;
    }

    public synchronized int tileCount() {
        return ordered.size();
    }

    public synchronized long sectionSampleTick(long section) {
        Tile tile = bySection.get(section);
        return closed || tile == null ? -1L : tile.sampleTick;
    }

    public synchronized boolean hasFreshSample(long gameTick, int maximumAgeTicks) {
        if (closed) {
            return false;
        }
        for (Tile tile : ordered) {
            long age = gameTick - tile.sampleTick;
            if (tile.published && tile.activeBricks != 0L && tile.sampleTick >= 0L && age >= 0L
                    && (tile.frozen || age <= maximumAgeTicks)) {
                return true;
            }
        }
        return false;
    }

    private MaterialThermalLaw law(int signature) {
        if (!signatures.valid(signature)) {
            return null;
        }
        if (signatures.isAir(signature)) {
            return signatures.airPermeability(signature) == 0 ? null : airLaw;
        }
        MaterialBoundaryRegistry.Profile profile = materials.profileOrNull(signatures.materialProfileId(signature));
        return profile == null ? null : profile.thermalLaw();
    }

    private static boolean waiting(Frame frame, int cell) {
        return (frame.waiting[cell >>> 6] & 1L << (cell & 63)) != 0L;
    }

    private static void setWaiting(Frame frame, int cell, boolean waiting) {
        if (waiting) {
            frame.waiting[cell >>> 6] |= 1L << (cell & 63);
        } else {
            long mask = ~(1L << (cell & 63));
            frame.waiting[cell >>> 6] &= mask;
            frame.vetoed[cell >>> 6] &= mask;
        }
    }

    private static boolean vetoed(Frame frame, int cell) {
        return (frame.vetoed[cell >>> 6] & 1L << (cell & 63)) != 0L;
    }

    private static void setVetoed(Frame frame, int cell, boolean vetoed) {
        if (vetoed) {
            frame.vetoed[cell >>> 6] |= 1L << (cell & 63);
        } else {
            frame.vetoed[cell >>> 6] &= ~(1L << (cell & 63));
        }
    }

    private static boolean ambientPassive(Frame frame, int cell) {
        return (frame.ambientPassive[cell >>> 6] & 1L << (cell & 63)) != 0L;
    }

    private static void setAmbientPassive(Frame frame, int cell, boolean passive) {
        if (passive) {
            frame.ambientPassive[cell >>> 6] |= 1L << (cell & 63);
        } else {
            frame.ambientPassive[cell >>> 6] &= ~(1L << (cell & 63));
        }
    }

    private static boolean isAmbientColdUntracked(MaterialThermalLaw cellLaw, double initialC) {
        return cellLaw != null
                && cellLaw.cooling() != null
                && initialC <= cellLaw.cooling().transitionTemperatureC();
    }

    private static boolean isAmbientColdRestore(MaterialThermalLaw cellLaw, double enthalpyJ, byte branch, double naturalC) {
        return cellLaw != null && cellLaw.isPassiveCold(enthalpyJ, branch, naturalC);
    }

    private static void updateAmbientPassive(Frame frame, int cell, MaterialThermalLaw cellLaw) {
        if (ambientPassive(frame, cell)) {
            MaterialThermalLaw.Transition cooling = cellLaw == null ? null : cellLaw.cooling();
            if (cooling == null || frame.h[cell] > cooling.sourceEnthalpyJ()) {
                setAmbientPassive(frame, cell, false);
            }
        }
    }

    private MaterialThermalLaw effectiveLaw(Frame frame, int cell, int signature, MaterialThermalLaw baseLaw) {
        if (baseLaw == null || !ambientPassive(frame, cell) || baseLaw.cooling() == null) {
            return baseLaw;
        }
        MaterialThermalLaw passive = materials.passiveCoolingLawOrNull(signatures.materialProfileId(signature));
        return passive != null ? passive : baseLaw;
    }

    private static boolean isVetoEquilibrium(Tile tile, Frame frame, int cell, MaterialThermalLaw cellLaw) {
        if (!waiting(frame, cell) || !vetoed(frame, cell)) {
            return false;
        }
        MaterialThermalLaw.Transition edge = cellLaw.transition(frame.branches[cell]);
        if (edge == null || !edge.complete(frame.h[cell])) {
            return false;
        }
        double natural = tile.natural[cell];
        return edge.heating()
                ? natural >= edge.transitionTemperatureC()
                : natural <= edge.transitionTemperatureC();
    }

    private static int local(long position) {
        return (BlockPos.getX(position) & 15) | (BlockPos.getZ(position) & 15) << 4 | (BlockPos.getY(position) & 15) << 8;
    }

    private static long section(long position) {
        return SectionPos.asLong(BlockPos.getX(position) >> 4, BlockPos.getY(position) >> 4, BlockPos.getZ(position) >> 4);
    }

    private static long neighbourSection(long section, int axis, int step) {
        return SectionPos.asLong(
                SectionPos.x(section) + (axis == 0 ? step : 0),
                SectionPos.y(section) + (axis == 1 ? step : 0),
                SectionPos.z(section) + (axis == 2 ? step : 0));
    }

    /** Releases solver storage from an abandoned worker without invoking main-thread step callbacks. */
    public synchronized void closeAbandoned() {
        input = null;
        close();
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        abortRequested = true;
        if (input != null) {
            input.cancel();
            input = null;
        }
        residencyChanged = null;
        stage = IDLE;
        for (Tile tile : ordered) {
            Arrays.fill(tile.neighbours, null);
            tile.storage.close();
        }
        stepTiles.clear();
        domains.clear();
        ordered.clear();
        ordered.trimToSize();
        bySection.clear();
        bySection.trim(0);
        sectionCountByChunk.clear();
        frozenSectionCount = 0;
        directory.close();
        queryCells = null;
        queryKeys = null;
        queryValues = null;
    }
}
