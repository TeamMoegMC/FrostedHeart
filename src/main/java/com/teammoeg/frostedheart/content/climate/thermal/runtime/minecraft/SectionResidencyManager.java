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

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockBrickLayout;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockFace;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.AirFieldCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftSignatureCapture;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftEnvironmentCapture;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftThermalSectionAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.ThermalSectionTracker;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.AirMixingRegion;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.ThermalSourceRegistry;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import java.util.function.LongConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Main-thread section/brick residency manager with anti-thrash eviction.
 * Protects a 1-brick shell around active sources, evicts coldest outer tails first,
 * and dynamically raises expansion thresholds under memory pressure.
 */
public final class SectionResidencyManager implements AutoCloseable {
    private static final double BASE_ENTER_C = 3.0D;
    private static final double HIGH_PRESSURE_ENTER_C = 6.0D;
    private static final double CRITICAL_PRESSURE_ENTER_C = 12.0D;
    private static final double EXIT_C = 0.2D;
    private static final int EXIT_COOLDOWN_STEPS = 3;
    private static final int MAX_ADMIT_SECTIONS_PER_CUT = 16;
    private static final int MAX_RETIRE_SECTIONS_PER_CUT = 16;
    private static final int EVICTION_BATCH_CAPACITY = 128;

    private final ServerLevel level;
    private final MinecraftThermalInput input;
    private final MinecraftThermalProfiles.Snapshot profiles;
    private final TiledThermalField field;
    private final ThermalMemoryBudget budget;
    private final int maximumSections;
    private final MinecraftEnvironmentCapture environment;
    private final Long2ObjectOpenHashMap<ThermalSectionTracker> trackers = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<byte[]> brickCooldowns = new Long2ObjectOpenHashMap<>();
    private final Long2LongOpenHashMap seedBricks = new Long2LongOpenHashMap();
    private final Long2LongOpenHashMap protectedBricks = new Long2LongOpenHashMap();
    private final Long2LongOpenHashMap desiredExpansions = new Long2LongOpenHashMap();
    private final LongOpenHashSet pendingRetireSections = new LongOpenHashSet();
    private final LongOpenHashSet dirtyMixingSections = new LongOpenHashSet();
    private final LongArrayList activeSectionsScratch = new LongArrayList();
    // A stopped chunk has no wake time until its first live block entity pass.
    private final Long2LongOpenHashMap frozenChunks = new Long2LongOpenHashMap();
    private final LongArrayList wakingChunks = new LongArrayList();
    private final LongConsumer checkTicking = this::checkTicking;
    private final LongConsumer freezeSection;
    private final LongConsumer resumeSection = this::resumeSection;
    private long resumeTick;
    private boolean tickingChanged;
    private final int[] capturedSignatures = new int[4096];
    private final AirMixingRegion mixingScratch = new AirMixingRegion();
    private final BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();
    private final MaterialSample restoreSample = new MaterialSample();
    private final double[] restoredBlockTemps = new double[64];
    private final TiledThermalField.ResidencyAnalysis analysisScratch = new TiledThermalField.ResidencyAnalysis();
    private final long[] evictionVictimSections = new long[EVICTION_BATCH_CAPACITY];
    private final double[] evictionVictimDepartures = new double[EVICTION_BATCH_CAPACITY];
    private int evictionVictimCount;
    private int evictionVictimCursor;
    private long maintainAdmitTick = Long.MIN_VALUE;
    private boolean inMaintain;
    private long lastSeedRevision = -1L;
    private boolean closed;

    public SectionResidencyManager(
            ServerLevel level,
            MinecraftThermalInput input,
            MinecraftThermalProfiles.Snapshot profiles,
            TiledThermalField field,
            ThermalMemoryBudget budget,
            int maximumSections,
            MinecraftEnvironmentCapture environment) {
        this.level = level;
        this.input = input;
        this.profiles = profiles;
        this.field = field;
        this.freezeSection = field::freeze;
        frozenChunks.defaultReturnValue(Long.MIN_VALUE);
        this.budget = budget;
        this.maximumSections = maximumSections;
        this.environment = environment;
    }

    public ThermalSectionTracker tracker(long sectionKey) {
        return trackers.get(sectionKey);
    }

    public ThermalSectionTracker attachSectionIfLoaded(long sectionKey) {
        if (closed) {
            return null;
        }
        ThermalSectionTracker existing = trackers.get(sectionKey);
        if (existing != null && existing.isValid()) {
            return existing;
        }
        int cx = SectionPos.x(sectionKey);
        int sy = SectionPos.y(sectionKey);
        int cz = SectionPos.z(sectionKey);
        LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) {
            return null;
        }
        int sectionIndex = chunk.getSectionIndexFromSectionY(sy);
        if (sectionIndex < 0 || sectionIndex >= chunk.getSections().length) {
            return null;
        }
        return attach(sectionKey, chunk, chunk.getSections()[sectionIndex]);
    }

    private ThermalSectionTracker attach(long sectionKey, LevelChunk chunk, LevelChunkSection section) {
        if (closed) {
            return null;
        }
        ThermalSectionTracker existing = trackers.get(sectionKey);
        if (existing != null && existing.isValid() && existing.section() == section) {
            return existing;
        }
        if (existing != null) {
            detachSection(sectionKey);
        }
        ThermalSectionTracker tracker = new ThermalSectionTracker(input, sectionKey, chunk, section);
        ((MinecraftThermalSectionAttachment) (Object) section).frostedheart$setThermalInputOwner(tracker);
        trackers.put(sectionKey, tracker);
        return tracker;
    }

    public void detachSection(long sectionKey) {
        ThermalSectionTracker existing = trackers.remove(sectionKey);
        if (existing != null) {
            if (((MinecraftThermalSectionAttachment) (Object) existing.section()).frostedheart$getThermalInputOwner() == existing) {
                ((MinecraftThermalSectionAttachment) (Object) existing.section()).frostedheart$setThermalInputOwner(null);
            }
            existing.invalidate();
        }
        brickCooldowns.remove(sectionKey);
    }

    public void onSectionIdentityReplaced(LevelChunk chunk, int sectionIndex, LevelChunkSection previous, LevelChunkSection current) {
        if (closed) {
            return;
        }
        int sy = chunk.getSectionYFromSectionIndex(sectionIndex);
        long sectionKey = SectionPos.asLong(chunk.getPos().x, sy, chunk.getPos().z);
        ThermalSectionTracker oldTracker = trackers.get(sectionKey);
        if (oldTracker != null) {
            if (previous != null && ((MinecraftThermalSectionAttachment) (Object) previous).frostedheart$getThermalInputOwner() == oldTracker) {
                ((MinecraftThermalSectionAttachment) (Object) previous).frostedheart$setThermalInputOwner(null);
            }
            long bricks = oldTracker.residentBricks();
            oldTracker.invalidate();
            if (current != null && bricks != 0L) {
                ThermalSectionTracker replacement = new ThermalSectionTracker(input, sectionKey, chunk, current);
                replacement.setResidentBricks(bricks);
                replacement.requestFullResync();
                ((MinecraftThermalSectionAttachment) (Object) current).frostedheart$setThermalInputOwner(replacement);
                trackers.put(sectionKey, replacement);
            } else {
                trackers.remove(sectionKey);
            }
        }
    }

    /** Detaches trackers for an unloading chunk (only if the chunk instance matches) and queues field retirement. */
    public void onChunkUnload(LevelChunk chunk) {
        frozenChunks.remove(chunk.getPos().toLong());
        int minY = chunk.getMinSection();
        int count = chunk.getSections().length;
        int cx = chunk.getPos().x;
        int cz = chunk.getPos().z;
        for (int i = 0; i < count; i++) {
            long sec = SectionPos.asLong(cx, minY + i, cz);
            ThermalSectionTracker tracker = trackers.get(sec);
            if (tracker != null && tracker.chunk() == chunk) {
                detachSection(sec);
                if (field.hasSection(sec)) {
                    pendingRetireSections.add(sec);
                }
            }
        }
    }

    public boolean hasPendingRetirements() {
        return !pendingRetireSections.isEmpty();
    }

    /**
     * Switch ownership only between worker steps. A returning chunk joins the first accepted
     * boundary at or after its return, so no pre-return time is replayed. If the entire field
     * was stopped, start a new clock immediately instead of simulating the inactive interval.
     */
    boolean syncTickingChunks(long gameTick) {
        tickingChanged = false;
        wakingChunks.clear();
        field.forEachResidentChunk(checkTicking);
        if (!wakingChunks.isEmpty()) {
            resumeTick = field.hasAdvancingSections() ? field.acceptedTick() : gameTick;
            for (int i = 0; i < wakingChunks.size(); i++) {
                long key = wakingChunks.getLong(i);
                if (resumeTick < frozenChunks.get(key)) continue;
                field.forEachSectionInChunk(key, resumeSection);
                frozenChunks.remove(key);
                tickingChanged = true;
            }
        }
        return tickingChanged;
    }

    private void checkTicking(long key) {
        long wake = frozenChunks.get(key);
        if (input.chunkTicks(key)) {
            if (wake == Long.MIN_VALUE) return;
            if (wake == Long.MAX_VALUE) frozenChunks.put(key, level.getGameTime());
            wakingChunks.add(key);
        } else if (wake != Long.MAX_VALUE) {
            frozenChunks.put(key, Long.MAX_VALUE);
            if (wake == Long.MIN_VALUE) {
                field.forEachSectionInChunk(key, freezeSection);
                tickingChanged = true;
            }
        }
    }

    private void resumeSection(long section) {
        field.resumeFrozen(section, resumeTick);
        dirtyMixingSections.add(section);
    }

    /** Includes the interval while an already submitted step is finishing. */
    public boolean canTickSection(long section) {
        long key = ChunkPos.asLong(SectionPos.x(section), SectionPos.z(section));
        return !frozenChunks.containsKey(key) && input.chunkTicks(key);
    }

    /** Retires queued unloaded sections on an idle field without running full cut residency maintenance. */
    public void flushPendingRetirements() {
        if (closed || !field.idle() || pendingRetireSections.isEmpty()) {
            return;
        }
        var it = pendingRetireSections.iterator();
        while (it.hasNext()) {
            long sec = it.nextLong();
            environment.untrack(sec);
            field.retire(sec);
            input.onSectionRetired(sec);
            brickCooldowns.remove(sec);
            dirtyMixingSections.remove(sec);
        }
        pendingRetireSections.clear();
    }

    /** Applies all queued section edits, retirements, seed admissions, frontier expansions, and mixing masks on an idle field. */
    public void maintain(ThermalSourceRegistry sources, long gameTick) {
        if (closed || !field.idle()) {
            return;
        }
        evictionVictimCount = 0;
        evictionVictimCursor = 0;
        maintainAdmitTick = Long.MIN_VALUE;
        inMaintain = true;
        try {
        // 1. Retire unloaded sections first.
        flushPendingRetirements();

        // 2. Apply pending block edits from trackers into TiledThermalField.
        applyPendingTrackerEdits();

        // 3. Collect active source seed bricks & 1-brick protective rings only when sources changed.
        long currentSeedRev = sources.seedRevision();
        if (currentSeedRev != lastSeedRevision) {
            seedBricks.clear();
            protectedBricks.clear();
            sources.collectSeedBricks(seedBricks, protectedBricks);
            lastSeedRevision = currentSeedRev;
        }

        // 4. Admit or grow seed bricks (and restored warm dormant bricks).
        int admittedSections = 0;
        for (Long2LongMap.Entry entry : seedBricks.long2LongEntrySet()) {
            if (admittedSections >= MAX_ADMIT_SECTIONS_PER_CUT) {
                break;
            }
            long sec = entry.getLongKey();
            long needed = entry.getLongValue();
            if (ensureBricksResident(sec, needed, gameTick, true)) {
                admittedSections++;
            }
        }

        // 5. Evaluate frontier expansion and natural retirement across resident tiles in one pass per section.
        double enterC = currentEnterThresholdC();
        desiredExpansions.clear();
        activeSectionsScratch.clear();
        field.forEachSection(activeSectionsScratch::add);
        int retiredSections = 0;
        for (int i = 0; i < activeSectionsScratch.size(); i++) {
            long sec = activeSectionsScratch.getLong(i);
            if (!field.analyzeSectionResidency(sec, enterC, EXIT_C, analysisScratch)) {
                continue;
            }
            long allocated = analysisScratch.allocatedMask;
            long protectedMask = protectedBricks.get(sec);
            long activeOrPhase = analysisScratch.activeOrPhaseMask;
            long expandMask = analysisScratch.expandBrickMask;
            long keepMask = (protectedMask | activeOrPhase) & allocated;
            byte[] cooldowns = brickCooldowns.computeIfAbsent(sec, ignored -> new byte[64]);
            long coolCandidates = allocated & ~keepMask;
            while (coolCandidates != 0L) {
                int brick = Long.numberOfTrailingZeros(coolCandidates);
                coolCandidates &= coolCandidates - 1L;
                int cool = Math.min(Byte.toUnsignedInt(cooldowns[brick]) + 1, EXIT_COOLDOWN_STEPS);
                // A finished cooldown stays finished until the brick is dropped, so a deferred drop retries at the next cut.
                cooldowns[brick] = (byte) cool;
                if (cool < EXIT_COOLDOWN_STEPS) {
                    keepMask |= 1L << brick;
                }
            }
            clearCooldowns(cooldowns, keepMask & (protectedMask | activeOrPhase));
            while (expandMask != 0L) {
                int brick = Long.numberOfTrailingZeros(expandMask);
                expandMask &= expandMask - 1L;
                int faceBits = Byte.toUnsignedInt(analysisScratch.expandFaceMasks[brick]);
                collectFrontierNeighborsFromMask(sec, brick, faceBits);
            }
            if (keepMask != allocated && retiredSections < MAX_RETIRE_SECTIONS_PER_CUT) {
                if (field.hasPendingGeometryChange(sec)) {
                    continue;
                }
                long dropping = allocated & ~keepMask;
                flushDroppingBricksToDormant(sec, dropping, gameTick);
                if (keepMask == 0L) {
                    retireSection(sec);
                    retiredSections++;
                } else if (field.shrink(sec, keepMask)) {
                    input.onBricksDropped(sec, dropping);
                    clearCooldowns(cooldowns, dropping);
                    ThermalSectionTracker tracker = trackers.get(sec);
                    if (tracker != null) {
                        tracker.setResidentBricks(keepMask);
                    }
                    retiredSections++;
                }
            }
        }

        // 6. Admit frontier expansion bricks within budget.
        for (Long2LongMap.Entry entry : desiredExpansions.long2LongEntrySet()) {
            if (admittedSections >= MAX_ADMIT_SECTIONS_PER_CUT) {
                break;
            }
            long sec = entry.getLongKey();
            long needed = entry.getLongValue();
            if (ensureBricksResident(sec, needed, gameTick, false)) {
                admittedSections++;
            }
        }

        // 7. Refresh air mixing masks only for sections affected by source changes or new admissions.
        sources.drainDirtyMixingSections(dirtyMixingSections);
        if (!dirtyMixingSections.isEmpty()) {
            refreshMixingMasks(sources, dirtyMixingSections);
            dirtyMixingSections.clear();
        }
        } finally {
            inMaintain = false;
            maintainAdmitTick = Long.MIN_VALUE;
        }
    }

    private static void clearCooldowns(byte[] cooldowns, long bricks) {
        while (bricks != 0L) {
            cooldowns[Long.numberOfTrailingZeros(bricks)] = 0;
            bricks &= bricks - 1L;
        }
    }

    /** Returns false only while a loaded chunk still needs an admission attempt. */
    public boolean admitDormantChunk(LevelChunk chunk, DormantChunkThermalState dormant, long gameTick) {
        if (closed || dormant == null) return true;
        if (!field.idle()) return false;
        boolean complete = true;
        int cx = chunk.getPos().x;
        int cz = chunk.getPos().z;
        int minY = chunk.getMinSection();
        int count = chunk.getSections().length;
        for (int i = 0; i < count; i++) {
            int sy = minY + i;
            DormantChunkThermalState.SectionEntry air = dormant.air(sy);
            MaterialSectionState mats = dormant.materials(sy);
            long bricks = air == null ? 0L : air.brickMask();
            if (mats != null) {
                // Without offline cooling, even sensible-only records need a live solver.
                bricks |= profiles.tuning().enableDormantThermalDecay() ? mats.wakeBrickMask() : mats.brickMask();
            }
            if (bricks != 0L) {
                long key = SectionPos.asLong(cx, sy, cz);
                if (!ensureBricksResident(key, bricks, gameTick, false)
                        && (bricks & ~field.allocatedBricks(key)) != 0L) {
                    complete = false;
                }
            }
        }
        return complete;
    }

    private double currentEnterThresholdC() {
        double memRatio = budget.limitBytes() > 0L ? (double) budget.usedBytes() / budget.limitBytes() : 0.0D;
        double tileRatio = (double) field.tileCount() / maximumSections;
        double ratio = Math.max(memRatio, tileRatio);
        if (ratio >= 0.95D) {
            return CRITICAL_PRESSURE_ENTER_C;
        }
        if (ratio >= 0.85D) {
            return HIGH_PRESSURE_ENTER_C;
        }
        return BASE_ENTER_C;
    }

    private void collectFrontierNeighborsFromMask(long sectionKey, int brick, int faceBits) {
        int sx = SectionPos.x(sectionKey);
        int sy = SectionPos.y(sectionKey);
        int sz = SectionPos.z(sectionKey);
        int bx = brick & 3;
        int bz = (brick >>> 2) & 3;
        int by = (brick >>> 4) & 3;
        while (faceBits != 0) {
            int faceOrdinal = Integer.numberOfTrailingZeros(faceBits);
            faceBits &= faceBits - 1;
            int nx = bx + (faceOrdinal == 1 ? 1 : faceOrdinal == 0 ? -1 : 0);
            int ny = by + (faceOrdinal == 3 ? 1 : faceOrdinal == 2 ? -1 : 0);
            int nz = bz + (faceOrdinal == 5 ? 1 : faceOrdinal == 4 ? -1 : 0);
            int nsx = sx;
            int nsy = sy;
            int nsz = sz;
            if (nx < 0) { nx = 3; nsx--; } else if (nx > 3) { nx = 0; nsx++; }
            if (ny < 0) { ny = 3; nsy--; } else if (ny > 3) { ny = 0; nsy++; }
            if (nz < 0) { nz = 3; nsz--; } else if (nz > 3) { nz = 0; nsz++; }
            long neighborSec = SectionPos.asLong(nsx, nsy, nsz);
            int neighborBrick = nx | (nz << 2) | (ny << 4);
            long bit = 1L << neighborBrick;
            if ((field.allocatedBricks(neighborSec) & bit) != 0L) {
                continue;
            }
            desiredExpansions.put(neighborSec, desiredExpansions.get(neighborSec) | bit);
        }
    }

    private long resolveAdmitTick(long gameTick) {
        if (!inMaintain) {
            return field.hasAdvancingSections() ? field.acceptedTick() : gameTick;
        }
        if (maintainAdmitTick == Long.MIN_VALUE) {
            maintainAdmitTick = field.hasAdvancingSections() ? field.acceptedTick() : gameTick;
        }
        return maintainAdmitTick;
    }

    boolean ensureBricksResident(long sectionKey, long neededBricks, long gameTick, boolean allowEviction) {
        if (neededBricks == 0L || closed || !field.idle() || !canTickSection(sectionKey)) {
            return false;
        }
        if (pendingRetireSections.remove(sectionKey)) {
            retireSection(sectionKey);
            dirtyMixingSections.remove(sectionKey);
        }
        int cx = SectionPos.x(sectionKey);
        int sy = SectionPos.y(sectionKey);
        int cz = SectionPos.z(sectionKey);
        LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) {
            return false;
        }
        int sectionIndex = chunk.getSectionIndexFromSectionY(sy);
        if (sectionIndex < 0 || sectionIndex >= chunk.getSections().length) {
            return false;
        }
        long existing = field.allocatedBricks(sectionKey);
        long added = neededBricks & ~existing;
        if (added == 0L) {
            return false;
        }
        LevelChunkSection chunkSection = chunk.getSections()[sectionIndex];
        MinecraftSignatureCapture.capture(chunkSection, profiles.states(), capturedSignatures);
        if (existing == 0L) {
            MinecraftEnvironmentCapture.Captured env = environment.capture(sectionKey, chunk, neededBricks);
            long admitTick = resolveAdmitTick(gameTick);
            boolean admitted = field.admit(sectionKey, capturedSignatures, neededBricks, env.naturalTemperatureC(), admitTick, null);
            if (!admitted && allowEviction) {
                evictColdestUnprotectedSections(TiledThermalField.tileBytes(neededBricks), sectionKey, gameTick);
                admitTick = resolveAdmitTick(gameTick);
                admitted = field.admit(sectionKey, capturedSignatures, neededBricks, env.naturalTemperatureC(), admitTick, null);
            }
            if (!admitted) {
                return false;
            }
            field.setSky(sectionKey, env.firstExposedLocalY());
            environment.track(sectionKey, env, gameTick);
            ThermalSectionTracker tracker = attach(sectionKey, chunk, chunkSection);
            tracker.setResidentBricks(neededBricks);
            restoreDormantIntoNewBricks(chunk, sectionKey, sy, neededBricks, gameTick);
            dirtyMixingSections.add(sectionKey);
            return true;
        }
        boolean grown = field.grow(sectionKey, capturedSignatures, added, null);
        if (!grown && allowEviction) {
            evictColdestUnprotectedSections(TiledThermalField.tileBytes(existing | added), sectionKey, gameTick);
            grown = field.grow(sectionKey, capturedSignatures, added, null);
        }
        if (!grown) {
            return false;
        }
        environment.captureNewBricks(sectionKey, chunk, added, field);
        ThermalSectionTracker tracker = attach(sectionKey, chunk, chunkSection);
        tracker.setResidentBricks(existing | added);
        restoreDormantIntoNewBricks(chunk, sectionKey, sy, added, gameTick);
        dirtyMixingSections.add(sectionKey);
        return true;
    }

    /** Anti-thrash eviction: evicts coldest non-protected outer plumes first, never touching active source shells. */
    private void evictColdestUnprotectedSections(long neededBytes, long excludedSection, long gameTick) {
        int maxEvictions = 8;
        long freed = 0L;
        int evicted = 0;
        int evictedAtLastPopulate = -1;
        while (evicted < maxEvictions && (freed < neededBytes || field.tileCount() >= maximumSections)) {
            if (evictionVictimCursor >= evictionVictimCount) {
                if (evicted == evictedAtLastPopulate) {
                    break;
                }
                evictedAtLastPopulate = evicted;
                populateEvictionVictims(excludedSection);
                if (evictionVictimCount == 0) {
                    break;
                }
            }
            long victim = evictionVictimSections[evictionVictimCursor++];
            if (victim == excludedSection
                    || !field.hasSection(victim)
                    || protectedBricks.get(victim) != 0L
                    || seedBricks.get(victim) != 0L
                    || field.hasPendingGeometryChange(victim)) {
                continue;
            }
            long bricks = field.allocatedBricks(victim);
            if (bricks == 0L) {
                continue;
            }
            flushDroppingBricksToDormant(victim, bricks, gameTick);
            freed += TiledThermalField.tileBytes(bricks);
            retireSection(victim);
            input.deferEvictedHeat(ChunkPos.asLong(SectionPos.x(victim), SectionPos.z(victim)));
            evicted++;
        }
    }

    private void populateEvictionVictims(long excludedSection) {
        evictionVictimCount = 0;
        evictionVictimCursor = 0;
        activeSectionsScratch.clear();
        field.forEachSection(activeSectionsScratch::add);
        for (int i = 0; i < activeSectionsScratch.size(); i++) {
            long sec = activeSectionsScratch.getLong(i);
            if (sec == excludedSection
                    || field.frozen(sec)
                    || protectedBricks.get(sec) != 0L
                    || seedBricks.get(sec) != 0L
                    || field.hasPendingGeometryChange(sec)
                    || field.allocatedBricks(sec) == 0L) {
                continue;
            }
            double dep = field.sectionMaxDepartureC(sec);
            if (evictionVictimCount == EVICTION_BATCH_CAPACITY
                    && dep >= evictionVictimDepartures[EVICTION_BATCH_CAPACITY - 1]) {
                continue;
            }
            int insert = evictionVictimCount < EVICTION_BATCH_CAPACITY
                    ? evictionVictimCount++
                    : EVICTION_BATCH_CAPACITY - 1;
            while (insert > 0 && dep < evictionVictimDepartures[insert - 1]) {
                evictionVictimDepartures[insert] = evictionVictimDepartures[insert - 1];
                evictionVictimSections[insert] = evictionVictimSections[insert - 1];
                insert--;
            }
            evictionVictimDepartures[insert] = dep;
            evictionVictimSections[insert] = sec;
        }
    }

    private void retireSection(long sectionKey) {
        environment.untrack(sectionKey);
        field.retire(sectionKey);
        input.onSectionRetired(sectionKey);
        detachSection(sectionKey);
        maintainAdmitTick = Long.MIN_VALUE;
    }

    void flushDroppingBricksToDormant(long sectionKey, long droppingBricks, long gameTick) {
        if (droppingBricks == 0L) {
            return;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.x(sectionKey), SectionPos.z(sectionKey));
        if (chunk == null) {
            return;
        }
        if (input.flushSectionToDormant(chunk, sectionKey, droppingBricks, gameTick)) {
            chunk.setUnsaved(true);
        }
    }

    private void restoreDormantIntoNewBricks(LevelChunk chunk, long sectionKey, int sectionY, long addedBricks, long gameTick) {
        DormantChunkThermalState dormant = MinecraftThermalInput.dormantState(chunk);
        if (dormant == null) {
            return;
        }
        double sensibleRate = DormantThermalCooling.rate(profiles.tuning().storedHeatHalfLife());
        double phaseRate = DormantThermalCooling.rate(profiles.tuning().storedPhaseHalfLife());
        DormantChunkThermalState.SectionEntry air = dormant.air(sectionY);
        if (air != null && (air.brickMask() & addedBricks) != 0L) {
            long airBricks = air.brickMask() & addedBricks;
            AirFieldCheckpoint spatialAir = air.spatialAir();
            if (spatialAir != null) {
                field.restoreIdleAirBricks(sectionKey, airBricks, (brick, cell, naturalC) -> {
                    double saved = spatialAir.blockCenterC(brick, cell);
                    if (!Double.isFinite(saved)) {
                        return Double.NaN;
                    }
                    int pageCell = BlockBrickLayout.pageBlock(brick, cell);
                    long sampled = spatialAir.sampleTickAt(
                            (SectionPos.x(sectionKey) << 4) + (pageCell & 15) + 0.5D,
                            (SectionPos.y(sectionKey) << 4) + (pageCell >>> 8) + 0.5D,
                            (SectionPos.z(sectionKey) << 4) + (pageCell >>> 4 & 15) + 0.5D,
                            air.savedGameTick());
                    double factor = DormantThermalCooling.factor(sampled, gameTick, sensibleRate);
                    return DormantThermalCooling.temperature(saved, naturalC, factor);
                }, true);
            } else {
                double sectionNatural = dormant.naturalTemperature(
                        level, SectionPos.x(sectionKey), sectionY, SectionPos.z(sectionKey), gameTick, scratchPos);
                double factor = DormantThermalCooling.factor(air.savedGameTick(), gameTick, sensibleRate);
                int[] lastBrick = {-1};
                field.restoreIdleAirBricks(sectionKey, airBricks, (brick, cell, naturalC) -> {
                    if (lastBrick[0] != brick) {
                        air.fillBlockTemperatures(brick, sectionNatural, factor, restoredBlockTemps);
                        lastBrick[0] = brick;
                    }
                    return restoredBlockTemps[cell];
                }, false);
            }
        }
        MaterialSectionState materials = dormant.materials(sectionY);
        if (materials != null && (materials.brickMask() & addedBricks) != 0L) {
            int minX = SectionPos.sectionToBlockCoord(SectionPos.x(sectionKey));
            int minY = SectionPos.sectionToBlockCoord(sectionY);
            int minZ = SectionPos.sectionToBlockCoord(SectionPos.z(sectionKey));
            for (int index = 0; index < materials.size(); index++) {
                int local = materials.position(index);
                int brick = (local & 15) >>> 2 | ((local >>> 4 & 15) >>> 2) << 2 | ((local >>> 8) >>> 2) << 4;
                if ((addedBricks & (1L << brick)) == 0L) {
                    continue;
                }
                int wx = minX + (local & 15);
                int wy = minY + (local >>> 8);
                int wz = minZ + (local >>> 4 & 15);
                scratchPos.set(wx, wy, wz);
                BlockState liveState = chunk.getBlockState(scratchPos);
                MaterialThermalLaw liveLaw = MinecraftThermalProfiles.materialLaw(liveState);
                if (liveLaw == null) {
                    continue;
                }
                int liveStateId = Block.BLOCK_STATE_REGISTRY.getId(liveState);
                double localNatural = WorldTemperature.naturalAir(level, scratchPos);
                double legRate = profiles.isDormantPhaseMaterialState(liveStateId) ? phaseRate : sensibleRate;
                if (materials.readMatchingState(index, liveStateId, liveLaw, gameTick, localNatural, legRate, phaseRate, restoreSample)) {
                    field.restoreIdleMaterialCell(
                            BlockPos.asLong(wx, wy, wz),
                            liveStateId,
                            restoreSample.enthalpyJ(),
                            restoreSample.branch());
                }
            }
        }
    }

    private void applyPendingTrackerEdits() {
        for (ThermalSectionTracker tracker : trackers.values()) {
            if (!tracker.isValid() || !tracker.hasPendingEdits()) {
                continue;
            }
            long sectionKey = tracker.sectionKey();
            if (!field.hasSection(sectionKey)) {
                tracker.clearPendingEdits();
                continue;
            }
            int minX = SectionPos.sectionToBlockCoord(SectionPos.x(sectionKey));
            int minY = SectionPos.sectionToBlockCoord(SectionPos.y(sectionKey));
            int minZ = SectionPos.sectionToBlockCoord(SectionPos.z(sectionKey));
            if (tracker.isFullResyncRequested()) {
                MinecraftSignatureCapture.capture(tracker.section(), profiles.states(), capturedSignatures);
                long bricks = field.allocatedBricks(sectionKey);
                while (bricks != 0L) {
                    int brick = Long.numberOfTrailingZeros(bricks);
                    bricks &= bricks - 1L;
                    for (int cell = 0; cell < 64; cell++) {
                        int local = BlockBrickLayout.pageBlock(brick, cell);
                        long pos = BlockPos.asLong(minX + (local & 15), minY + (local >>> 8), minZ + (local >>> 4 & 15));
                        field.changeCell(pos, capturedSignatures[local], TiledThermalField.Change.REPLACEMENT);
                    }
                }
                tracker.clearPendingEdits();
                continue;
            }
            var edits = tracker.pendingSignatures();
            if (edits != null) {
                var iterator = edits.int2IntEntrySet().fastIterator();
                while (iterator.hasNext()) {
                    var entry = iterator.next();
                    int local = entry.getIntKey();
                    int sig = entry.getIntValue();
                    byte cause = tracker.pendingCauseAt(local);
                    TiledThermalField.Change change = toFieldChange(cause);
                    long pos = BlockPos.asLong(minX + (local & 15), minY + (local >>> 8), minZ + (local >>> 4 & 15));
                    field.changeCell(pos, sig, change);
                }
            }
            tracker.clearPendingEdits();
        }
    }

    public static TiledThermalField.Change toFieldChange(byte cause) {
        if (cause == MaterialSectionState.CAUSE_REPLACE) {
            return TiledThermalField.Change.REPLACEMENT;
        }
        if (cause == MaterialSectionState.CAUSE_THERMAL_TRANSITION) {
            return TiledThermalField.Change.PHASE;
        }
        if (cause == MaterialSectionState.CAUSE_GAMEPLAY_TRANSITION) {
            return TiledThermalField.Change.GAMEPLAY;
        }
        return TiledThermalField.Change.PHYSICAL;
    }

    private void refreshMixingMasks(ThermalSourceRegistry sources, LongOpenHashSet sections) {
        var it = sections.iterator();
        while (it.hasNext()) {
            long sec = it.nextLong();
            long bricks = field.allocatedBricks(sec);
            while (bricks != 0L) {
                int brick = Long.numberOfTrailingZeros(bricks);
                bricks &= bricks - 1L;
                long mask = sources.computeMixingMask(sec, brick, mixingScratch);
                field.replaceMixingMask(sec, brick, mask);
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        for (ThermalSectionTracker tracker : trackers.values()) {
            if (((MinecraftThermalSectionAttachment) (Object) tracker.section()).frostedheart$getThermalInputOwner() == tracker) {
                ((MinecraftThermalSectionAttachment) (Object) tracker.section()).frostedheart$setThermalInputOwner(null);
            }
            tracker.invalidate();
        }
        trackers.clear();
        frozenChunks.clear();
        wakingChunks.clear();
        brickCooldowns.clear();
        seedBricks.clear();
        protectedBricks.clear();
        desiredExpansions.clear();
        pendingRetireSections.clear();
        dirtyMixingSections.clear();
    }
}
