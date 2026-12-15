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

import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.PendingHeatCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.radiation.RadiationService;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.AirMixingRegion;
import com.teammoeg.frostedheart.content.climate.thermal.source.ThermalHeatStep;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Main-thread physical heat source registry, wattage integrator, pending heat store, and radiation source index. */
public final class ThermalSourceRegistry implements RadiationService.SourceIndex, AutoCloseable {
    private static final double SECONDS_PER_TICK = 0.05D;
    private static final int MAX_PENDING_PER_CHUNK = 1024;

    private final ServerLevel level;
    private final MinecraftPhysicalSourceProfile campfireProfile;
    private final boolean enableAirMixing;
    private final Long2ObjectOpenHashMap<ActiveEmitter> emitters = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ArrayList<ActiveEmitter>> emittersBySection = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ArrayList<ActiveEmitter>> emittersByChunk = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ArrayList<PendingRecord>> pendingByChunk = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet deferredBlockResyncs = new LongOpenHashSet();
    private final LongOpenHashSet dirtyMixingSections = new LongOpenHashSet();
    private final LongArrayList expiredEmittersScratch = new LongArrayList();
    private final BlockPos.MutableBlockPos stateScratch = new BlockPos.MutableBlockPos();
    private long nextSourceRevision = 1L;
    private long mixingRevision = 1L;
    private long seedRevision = 1L;
    private long pendingCapWarnedCount;
    private boolean closed;

    private static final class ActiveEmitter {
        final long sourceKey;
        final long sectionKey;
        final long chunkKey;
        final int sourceX;
        final int sourceY;
        final int sourceZ;
        MinecraftPhysicalSourceProfile profile;
        int targetX;
        int targetY;
        int targetZ;
        double powerW;
        long lastIntegratedTick;
        long paidUntilTick;
        long revision;
        boolean blockStateManaged;

        ActiveEmitter(long sourceKey, int sourceX, int sourceY, int sourceZ,
                int targetX, int targetY, int targetZ, MinecraftPhysicalSourceProfile profile,
                double powerW, long startTick, long paidUntilTick, long revision, boolean blockStateManaged) {
            this.sourceKey = sourceKey;
            this.sectionKey = SectionPos.asLong(sourceX >> 4, sourceY >> 4, sourceZ >> 4);
            this.chunkKey = ChunkPos.asLong(sourceX >> 4, sourceZ >> 4);
            this.sourceX = sourceX;
            this.sourceY = sourceY;
            this.sourceZ = sourceZ;
            this.targetX = targetX;
            this.targetY = targetY;
            this.targetZ = targetZ;
            this.profile = profile;
            this.powerW = powerW;
            this.lastIntegratedTick = startTick;
            this.paidUntilTick = paidUntilTick;
            this.revision = revision;
            this.blockStateManaged = blockStateManaged;
        }

        boolean isEmittingAt(long tick) {
            return powerW > 0.0D && tick < paidUntilTick;
        }
    }

    private static final class PendingRecord {
        final long position;
        final byte face;
        final int materialStateId;
        long fromTick;
        long toTick;
        double joules;

        PendingRecord(long position, byte face, int materialStateId, long fromTick, long toTick, double joules) {
            this.position = position;
            this.face = face;
            this.materialStateId = materialStateId;
            this.fromTick = fromTick;
            this.toTick = toTick;
            this.joules = joules;
        }
    }

    public ThermalSourceRegistry(
            ServerLevel level,
            MinecraftPhysicalSourceProfile campfireProfile,
            boolean enableAirMixing) {
        this.level = level;
        this.campfireProfile = campfireProfile;
        this.enableAirMixing = enableAirMixing;
    }

    public long mixingRevision() {
        return mixingRevision;
    }

    public void drainDirtyMixingSections(LongOpenHashSet out) {
        if (!dirtyMixingSections.isEmpty()) {
            out.addAll(dirtyMixingSections);
            dirtyMixingSections.clear();
        }
    }

    public long seedRevision() {
        return seedRevision;
    }

    public boolean hasSeedWork() {
        return !emitters.isEmpty() || !pendingByChunk.isEmpty();
    }

    public int enabledCount() {
        long now = level.getGameTime();
        int count = 0;
        for (ActiveEmitter emitter : emitters.values()) {
            if (emitter.isEmittingAt(now)) {
                count++;
            }
        }
        return count;
    }

    public boolean hasActiveSources() {
        return !emitters.isEmpty() || !pendingByChunk.isEmpty();
    }

    public boolean hasPendingForChunk(long chunkKey) {
        ArrayList<PendingRecord> list = pendingByChunk.get(chunkKey);
        return list != null && !list.isEmpty();
    }

    public boolean hasActiveSource(long sourcePos) {
        ActiveEmitter emitter = emitters.get(sourcePos);
        return emitter != null && emitter.isEmittingAt(level.getGameTime());
    }

    public int activeSourceProfileId(long sourcePos) {
        ActiveEmitter emitter = emitters.get(sourcePos);
        return emitter != null && emitter.isEmittingAt(level.getGameTime()) ? emitter.profile.profileId() : -1;
    }

    public double activeSourcePowerW(long sourcePos) {
        ActiveEmitter emitter = emitters.get(sourcePos);
        return emitter != null && emitter.isEmittingAt(level.getGameTime()) ? emitter.powerW : 0.0D;
    }

    public double pendingAirJoulesAt(long airPos) {
        double sum = 0.0D;
        long chunkKey = ChunkPos.asLong(BlockPos.getX(airPos) >> 4, BlockPos.getZ(airPos) >> 4);
        ArrayList<PendingRecord> list = pendingByChunk.get(chunkKey);
        if (list != null) {
            for (int i = 0; i < list.size(); i++) {
                PendingRecord record = list.get(i);
                if (record.position == airPos && record.face >= 0) {
                    sum += record.joules;
                }
            }
        }
        long now = level.getGameTime();
        for (ActiveEmitter emitter : emitters.values()) {
            long end = Math.min(now, emitter.paidUntilTick);
            if (end <= emitter.lastIntegratedTick || emitter.powerW <= 0.0D) {
                continue;
            }
            double totalJ = (end - emitter.lastIntegratedTick) * SECONDS_PER_TICK * emitter.powerW;
            MinecraftPhysicalSourceProfile profile = emitter.profile;
            for (int i = 0; i < profile.portCount(); i++) {
                MinecraftPhysicalSourceProfile.Port port = profile.port(i);
                if (port.kind() == MinecraftPhysicalSourceProfile.PortKind.AIR_FACE && port.powerShare() > 0.0D) {
                    long targetPos = BlockPos.asLong(
                            emitter.targetX + port.offsetX(),
                            emitter.targetY + port.offsetY(),
                            emitter.targetZ + port.offsetZ());
                    if (targetPos == airPos) {
                        sum += totalJ * port.powerShare();
                    }
                }
            }
        }
        return sum;
    }

    public void deferBlockSourceState(int x, int y, int z) {
        if (!closed) {
            deferredBlockResyncs.add(BlockPos.asLong(x, y, z));
        }
    }

    public void drainDeferredBlockResyncs(long gameTick) {
        if (closed || deferredBlockResyncs.isEmpty() || level.captureBlockSnapshots) {
            return;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        var iterator = deferredBlockResyncs.iterator();
        while (iterator.hasNext()) {
            long packed = iterator.nextLong();
            int x = BlockPos.getX(packed);
            int y = BlockPos.getY(packed);
            int z = BlockPos.getZ(packed);
            LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk != null) {
                pos.set(x, y, z);
                resyncBlock(x, y, z, chunk.getBlockState(pos), gameTick);
            }
        }
        deferredBlockResyncs.clear();
    }

    public boolean resyncBlock(int x, int y, int z, BlockState state, long gameTick) {
        if (closed) {
            return false;
        }
        long key = BlockPos.asLong(x, y, z);
        BlockStatePhysicalSource kind = BlockStatePhysicalSource.forState(state);
        boolean lit = kind != null && BlockStatePhysicalSource.isLit(state);
        if (!lit) {
            ActiveEmitter existing = emitters.get(key);
            if (existing != null && existing.blockStateManaged) {
                removeInternal(existing, gameTick);
            }
            return true;
        }
        MinecraftPhysicalSourceProfile profile = kind.profile(campfireProfile);
        double powerW = profile.ratedPowerW();
        if (powerW <= 0.0D) {
            ActiveEmitter existing = emitters.get(key);
            if (existing != null && existing.blockStateManaged) {
                removeInternal(existing, gameTick);
            }
            return true;
        }
        upsertEmitter(key, x, y, z, x, y, z, profile, powerW, gameTick, Long.MAX_VALUE, true);
        return true;
    }

    public void observeMachine(
            BlockPos source,
            BlockPos target,
            MinecraftPhysicalSourceProfile profile,
            double thermalLevel,
            boolean enabled,
            long gameTick) {
        if (closed) {
            return;
        }
        long key = source.asLong();
        double powerW = enabled ? profile.powerForLevel(thermalLevel) : 0.0D;
        if (!enabled || powerW <= 0.0D) {
            ActiveEmitter existing = emitters.get(key);
            if (existing != null && !existing.blockStateManaged) {
                removeInternal(existing, gameTick);
            }
            return;
        }
        upsertEmitter(
                key,
                source.getX(), source.getY(), source.getZ(),
                target.getX(), target.getY(), target.getZ(),
                profile, powerW, gameTick, Long.MAX_VALUE, false);
    }

    public void observeStoveOutput(
            BlockPos stove,
            MinecraftPhysicalSourceProfile profile,
            double outputW,
            long gameTick) {
        if (closed) {
            return;
        }
        long key = stove.asLong();
        ActiveEmitter existing = emitters.get(key);
        if (outputW <= 0.0D) {
            if (existing != null) {
                integrateEmitterToPending(existing, Math.min(existing.paidUntilTick, gameTick), true);
                if (existing.paidUntilTick <= gameTick) {
                    removeInternal(existing, gameTick);
                } else {
                    boolean hadOutlets = existing.profile.hasAirMixingOutlets() && existing.powerW > 0.0D;
                    existing.powerW = 0.0D;
                    existing.revision = nextSourceRevision++;
                    if (hadOutlets) {
                        markMixingDirty(existing.profile, existing.targetX, existing.targetY, existing.targetZ);
                        mixingRevision++;
                    }
                }
            }
            return;
        }
        long paidUntil = gameTick + 1L;
        if (existing != null) {
            if (existing.paidUntilTick >= gameTick
                    && existing.profile == profile
                    && existing.powerW == outputW) {
                existing.paidUntilTick = Math.max(existing.paidUntilTick, paidUntil);
                return;
            }
            boolean hadOutlets = existing.profile.hasAirMixingOutlets() && existing.powerW > 0.0D;
            if (existing.lastIntegratedTick < existing.paidUntilTick && existing.paidUntilTick <= gameTick) {
                integrateEmitterToPending(existing, existing.paidUntilTick, true);
            } else if (existing.lastIntegratedTick < gameTick
                    && (existing.powerW != outputW || existing.profile != profile)) {
                integrateEmitterToPending(existing, gameTick, true);
            }
            if (existing.lastIntegratedTick < gameTick) {
                existing.lastIntegratedTick = gameTick;
            }
            boolean mixingChanged = existing.profile != profile || (existing.powerW == 0.0D && outputW > 0.0D);
            if (mixingChanged && hadOutlets) {
                markMixingDirty(existing.profile, existing.targetX, existing.targetY, existing.targetZ);
            }
            existing.profile = profile;
            existing.powerW = outputW;
            existing.paidUntilTick = Math.max(existing.paidUntilTick, paidUntil);
            existing.revision = nextSourceRevision++;
            if (mixingChanged && (profile.hasAirMixingOutlets() || hadOutlets)) {
                if (profile.hasAirMixingOutlets()) {
                    markMixingDirty(profile, existing.targetX, existing.targetY, existing.targetZ);
                }
                mixingRevision++;
            }
            return;
        }
        upsertEmitter(
                key,
                stove.getX(), stove.getY(), stove.getZ(),
                stove.getX(), stove.getY(), stove.getZ(),
                profile, outputW, gameTick, paidUntil, false);
    }

    public void remove(int x, int y, int z, long gameTick) {
        if (closed) {
            return;
        }
        ActiveEmitter existing = emitters.get(BlockPos.asLong(x, y, z));
        if (existing != null) {
            removeInternal(existing, gameTick);
        }
    }

    public void invalidateSection(long sectionKey, long gameTick) {
        if (closed) {
            return;
        }
        ArrayList<ActiveEmitter> list = emittersBySection.get(sectionKey);
        if (list == null || list.isEmpty()) {
            return;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.x(sectionKey), SectionPos.z(sectionKey));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int index = list.size() - 1; index >= 0; index--) {
            ActiveEmitter emitter = list.get(index);
            if (!emitter.blockStateManaged) {
                continue;
            }
            if (chunk == null) {
                removeInternal(emitter, gameTick);
            } else {
                pos.set(emitter.sourceX, emitter.sourceY, emitter.sourceZ);
                resyncBlock(emitter.sourceX, emitter.sourceY, emitter.sourceZ, chunk.getBlockState(pos), gameTick);
            }
        }
    }

    public void onChunkUnload(long chunkKey, long gameTick) {
        if (closed) {
            return;
        }
        ArrayList<ActiveEmitter> list = emittersByChunk.get(chunkKey);
        if (list == null || list.isEmpty()) {
            return;
        }
        expiredEmittersScratch.clear();
        for (int i = 0; i < list.size(); i++) {
            expiredEmittersScratch.add(list.get(i).sourceKey);
        }
        for (int i = 0; i < expiredEmittersScratch.size(); i++) {
            ActiveEmitter emitter = emitters.get(expiredEmittersScratch.getLong(i));
            if (emitter != null) {
                removeInternal(emitter, gameTick);
            }
        }
    }

    public void discardPendingForChunk(long chunkKey) {
        if (pendingByChunk.remove(chunkKey) != null) {
            seedRevision++;
        }
    }

    /** Restores saved pending heat from disk into this registry after applying dormant cooling. */
    public void restorePendingCheckpoint(PendingHeatCheckpoint checkpoint, long currentTick, double halfLifeSeconds) {
        if (closed || checkpoint == null || checkpoint.empty()) {
            return;
        }
        for (int index = 0; index < checkpoint.size(); index++) {
            double cooled = checkpoint.cooledEnergyJ(index, currentTick, halfLifeSeconds);
            if (!Double.isFinite(cooled) || Math.abs(cooled) < 1e-6D) {
                continue;
            }
            addPending(
                    checkpoint.position(index),
                    checkpoint.face(index),
                    checkpoint.materialStateId(index),
                    currentTick,
                    currentTick,
                    cooled);
        }
    }

    /** Captures pending heat for one chunk into a v7 checkpoint (optionally including an uncommitted step). */
    public PendingHeatCheckpoint capturePendingForChunk(long chunkKey, long referenceTick, CutStep inFlightStep) {
        ArrayList<PendingRecord> list = pendingByChunk.get(chunkKey);
        boolean hasInFlight = inFlightStep != null && inFlightStep.hasChunk(chunkKey);
        if ((list == null || list.isEmpty()) && !hasInFlight) {
            return PendingHeatCheckpoint.EMPTY;
        }
        int cx = ChunkPos.getX(chunkKey);
        int cz = ChunkPos.getZ(chunkKey);
        int initial = list == null ? 0 : list.size();
        PendingHeatCheckpoint.Builder builder = new PendingHeatCheckpoint.Builder(Math.max(4, initial));
        if (list != null) {
            for (PendingRecord record : list) {
                builder.add(record.position, record.face, record.materialStateId,
                        record.fromTick, record.toTick, record.joules);
            }
        }
        if (hasInFlight) {
            for (int i = 0; i < inFlightStep.size(); i++) {
                long pos = inFlightStep.position(i);
                if ((BlockPos.getX(pos) >> 4) != cx || (BlockPos.getZ(pos) >> 4) != cz) {
                    continue;
                }
                double totalJ = inFlightStep.joules(i) + inFlightStep.pendingJoules(i);
                if (totalJ != 0.0D) {
                    builder.add(pos, (byte) inFlightStep.face(i), inFlightStep.materialStateId(i),
                            inFlightStep.fromTick(), inFlightStep.toTick(), totalJ);
                }
            }
        }
        return builder.build(referenceTick);
    }

    public BlockPos nearestEnabledGenerator(BlockPos position, double maximumDistanceSquared) {
        long now = level.getGameTime();
        BlockPos best = null;
        double bestDistSq = maximumDistanceSquared;
        int px = position.getX();
        int py = position.getY();
        int pz = position.getZ();
        for (ActiveEmitter emitter : emitters.values()) {
            int id = emitter.profile.profileId();
            if ((id != MinecraftPhysicalSourceProfile.GENERATOR.profileId()
                    && id != MinecraftPhysicalSourceProfile.GENERATOR_T2.profileId())
                    || !emitter.isEmittingAt(now)) {
                continue;
            }
            double dx = emitter.sourceX - px;
            double dy = emitter.sourceY - py;
            double dz = emitter.sourceZ - pz;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq <= bestDistSq) {
                bestDistSq = distSq;
                best = new BlockPos(emitter.sourceX, emitter.sourceY, emitter.sourceZ);
            }
        }
        return best;
    }

    /** Marks every brick containing an active emitter or its outlet ports, plus an optional 1-brick Chebyshev shell. */
    public void collectSeedBricks(Long2LongOpenHashMap seedBricksBySection, Long2LongOpenHashMap protectedBricksBySection) {
        long now = level.getGameTime();
        for (ActiveEmitter emitter : emitters.values()) {
            if (!emitter.isEmittingAt(now)) {
                continue;
            }
            markBrickAndShell(emitter.sourceX, emitter.sourceY, emitter.sourceZ, seedBricksBySection, protectedBricksBySection);
            MinecraftPhysicalSourceProfile profile = emitter.profile;
            for (int i = 0; i < profile.portCount(); i++) {
                MinecraftPhysicalSourceProfile.Port port = profile.port(i);
                if (port.kind() == MinecraftPhysicalSourceProfile.PortKind.AIR_FACE && port.powerShare() > 0.0D) {
                    markBrickAndShell(
                            emitter.targetX + port.offsetX(),
                            emitter.targetY + port.offsetY(),
                            emitter.targetZ + port.offsetZ(),
                            seedBricksBySection,
                            protectedBricksBySection);
                }
            }
        }
        for (ArrayList<PendingRecord> list : pendingByChunk.values()) {
            for (PendingRecord record : list) {
                if (Math.abs(record.joules) >= 1.0D) {
                    int x = BlockPos.getX(record.position);
                    int y = BlockPos.getY(record.position);
                    int z = BlockPos.getZ(record.position);
                    markSingleBrick(x, y, z, seedBricksBySection);
                }
            }
        }
    }

    private static void markSingleBrick(int x, int y, int z, Long2LongOpenHashMap map) {
        long sec = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
        int brick = ((x & 15) >>> 2) | (((z & 15) >>> 2) << 2) | (((y & 15) >>> 2) << 4);
        map.put(sec, map.get(sec) | (1L << brick));
    }

    private static void markBrickAndShell(int x, int y, int z,
            Long2LongOpenHashMap seedMap, Long2LongOpenHashMap protectedMap) {
        markSingleBrick(x, y, z, seedMap);
        int brickX = Math.floorDiv(x, 4);
        int brickY = Math.floorDiv(y, 4);
        int brickZ = Math.floorDiv(z, 4);
        for (int dy = -1; dy <= 1; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int bx = (brickX + dx) * 4;
                    int by = (brickY + dy) * 4;
                    int bz = (brickZ + dz) * 4;
                    markSingleBrick(bx, by, bz, protectedMap);
                }
            }
        }
    }

    /** Populates local air mixing region for one brick from nearby active emitters. */
    public long computeMixingMask(long sectionKey, int brick, AirMixingRegion region) {
        if (!enableAirMixing || emitters.isEmpty()) {
            return 0L;
        }
        int brickX = (SectionPos.x(sectionKey) << 4) + ((brick & 3) << 2);
        int brickY = (SectionPos.y(sectionKey) << 4) + ((brick >>> 4) << 2);
        int brickZ = (SectionPos.z(sectionKey) << 4) + ((brick >>> 2 & 3) << 2);
        region.reset(brickX, brickY, brickZ);
        int minSecX = region.minX() >> 4;
        int maxSecX = region.maxX() >> 4;
        int minSecY = region.minY() >> 4;
        int maxSecY = region.maxY() >> 4;
        int minSecZ = region.minZ() >> 4;
        int maxSecZ = region.maxZ() >> 4;
        long now = level.getGameTime();
        for (int sy = minSecY; sy <= maxSecY; sy++) {
            for (int sz = minSecZ; sz <= maxSecZ; sz++) {
                for (int sx = minSecX; sx <= maxSecX; sx++) {
                    ArrayList<ActiveEmitter> list = emittersBySection.get(SectionPos.asLong(sx, sy, sz));
                    if (list == null) {
                        continue;
                    }
                    for (int i = 0; i < list.size(); i++) {
                        ActiveEmitter emitter = list.get(i);
                        if (!emitter.profile.hasAirMixingOutlets() || !emitter.isEmittingAt(now)) {
                            continue;
                        }
                        MinecraftPhysicalSourceProfile profile = emitter.profile;
                        for (int p = 0; p < profile.portCount(); p++) {
                            MinecraftPhysicalSourceProfile.Port port = profile.port(p);
                            if (port.kind() == MinecraftPhysicalSourceProfile.PortKind.AIR_FACE && port.powerShare() > 0.0D) {
                                region.include(
                                        emitter.targetX + port.offsetX(),
                                        emitter.targetY + port.offsetY(),
                                        emitter.targetZ + port.offsetZ());
                            }
                        }
                    }
                }
            }
        }
        return region.cellMask();
    }

    /** Integrates all active emitters and matching pending heat into one immutable worker step. */
    public CutStep prepareCut(long sequence, long fromTick, long toTick, TiledThermalField field) {
        expiredEmittersScratch.clear();
        for (ActiveEmitter emitter : emitters.values()) {
            long end = Math.min(emitter.paidUntilTick, toTick);
            if (end > emitter.lastIntegratedTick && emitter.powerW > 0.0D) {
                integrateEmitterToPending(emitter, end, false);
            }
            if (emitter.paidUntilTick <= toTick) {
                expiredEmittersScratch.add(emitter.sourceKey);
            }
        }
        for (int i = 0; i < expiredEmittersScratch.size(); i++) {
            ActiveEmitter expired = emitters.get(expiredEmittersScratch.getLong(i));
            if (expired != null) {
                removeEmitterEntry(expired);
            }
        }
        if (pendingByChunk.isEmpty()) {
            return new CutStep(this, sequence, fromTick, toTick,
                    new long[0], new int[0], new int[0], new int[0], new double[0], new double[0]);
        }
        int capacity = 0;
        for (ArrayList<PendingRecord> list : pendingByChunk.values()) {
            capacity += list.size();
        }
        long[] positions = new long[capacity];
        int[] generations = new int[capacity];
        int[] faces = new int[capacity];
        int[] stateIds = new int[capacity];
        double[] joules = new double[capacity];
        double[] pendingJ = new double[capacity];
        int count = 0;
        var chunkIterator = pendingByChunk.long2ObjectEntrySet().fastIterator();
        while (chunkIterator.hasNext()) {
            var entry = chunkIterator.next();
            ArrayList<PendingRecord> list = entry.getValue();
            int write = 0;
            for (int read = 0; read < list.size(); read++) {
                PendingRecord record = list.get(read);
                long sec = SectionPos.asLong(
                        BlockPos.getX(record.position) >> 4,
                        BlockPos.getY(record.position) >> 4,
                        BlockPos.getZ(record.position) >> 4);
                if (!field.hasSection(sec)) {
                    list.set(write++, record);
                    continue;
                }
                int gen = -1;
                if (record.face < 0) {
                    gen = field.currentMaterialGeneration(record.position);
                    if (gen < 0) {
                        // Target cell is not yet resident as material; hold in pending until admitted or discarded.
                        list.set(write++, record);
                        continue;
                    }
                    if (record.materialStateId >= 0) {
                        int liveState = field.currentMaterialStateId(record.position, gen);
                        if (liveState >= 0 && liveState != record.materialStateId) {
                            // Block was replaced before pending energy could be delivered; drop stale material heat.
                            continue;
                        }
                    }
                }
                positions[count] = record.position;
                generations[count] = gen;
                faces[count] = record.face;
                stateIds[count] = record.materialStateId;
                joules[count] = record.joules;
                pendingJ[count] = 0.0D;
                count++;
            }
            if (write == 0) {
                chunkIterator.remove();
            } else if (write < list.size()) {
                list.subList(write, list.size()).clear();
            }
        }
        return new CutStep(
                this,
                sequence,
                fromTick,
                toTick,
                Arrays.copyOf(positions, count),
                Arrays.copyOf(generations, count),
                Arrays.copyOf(faces, count),
                Arrays.copyOf(stateIds, count),
                Arrays.copyOf(joules, count),
                Arrays.copyOf(pendingJ, count));
    }

    @Override
    public void visitSection(int sectionX, int sectionY, int sectionZ, RadiationService.SourceVisitor visitor) {
        if (closed) {
            return;
        }
        ArrayList<ActiveEmitter> list = emittersBySection.get(SectionPos.asLong(sectionX, sectionY, sectionZ));
        if (list == null || list.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        for (int i = 0; i < list.size(); i++) {
            ActiveEmitter emitter = list.get(i);
            if (!emitter.isEmittingAt(now)) {
                continue;
            }
            double radPower = emitter.profile.radiativePowerW(emitter.powerW);
            if (radPower <= 0.0D) {
                continue;
            }
            boolean keepGoing = visitor.visit(
                    emitter.sourceKey,
                    emitter.revision,
                    emitter.sourceX + emitter.profile.radiationOffsetX(),
                    emitter.sourceY + emitter.profile.radiationOffsetY(),
                    emitter.sourceZ + emitter.profile.radiationOffsetZ(),
                    radPower,
                    emitter.profile.radiationDirectionalUpperBound());
            if (!keepGoing) {
                return;
            }
        }
    }

    private void upsertEmitter(
            long key,
            int sourceX, int sourceY, int sourceZ,
            int targetX, int targetY, int targetZ,
            MinecraftPhysicalSourceProfile profile,
            double powerW,
            long gameTick,
            long paidUntilTick,
            boolean blockStateManaged) {
        ActiveEmitter existing = emitters.get(key);
        if (existing != null) {
            if (existing.profile == profile
                    && existing.targetX == targetX
                    && existing.targetY == targetY
                    && existing.targetZ == targetZ
                    && existing.powerW == powerW
                    && existing.paidUntilTick == paidUntilTick
                    && existing.blockStateManaged == blockStateManaged) {
                return;
            }
            integrateEmitterToPending(existing, Math.min(existing.paidUntilTick, gameTick), true);
            boolean hadOutlets = existing.profile.hasAirMixingOutlets();
            boolean mixingChanged = existing.profile != profile
                    || existing.targetX != targetX || existing.targetY != targetY || existing.targetZ != targetZ
                    || (existing.powerW == 0.0D) != (powerW == 0.0D);
            if (mixingChanged && hadOutlets) {
                markMixingDirty(existing.profile, existing.targetX, existing.targetY, existing.targetZ);
            }
            existing.profile = profile;
            existing.targetX = targetX;
            existing.targetY = targetY;
            existing.targetZ = targetZ;
            existing.powerW = powerW;
            existing.lastIntegratedTick = Math.max(existing.lastIntegratedTick, gameTick);
            existing.paidUntilTick = paidUntilTick;
            existing.blockStateManaged = blockStateManaged;
            existing.revision = nextSourceRevision++;
            seedRevision++;
            if (mixingChanged && (profile.hasAirMixingOutlets() || hadOutlets)) {
                if (profile.hasAirMixingOutlets()) {
                    markMixingDirty(profile, targetX, targetY, targetZ);
                }
                mixingRevision++;
            }
            return;
        }
        ActiveEmitter created = new ActiveEmitter(
                key, sourceX, sourceY, sourceZ, targetX, targetY, targetZ,
                profile, powerW, gameTick, paidUntilTick, nextSourceRevision++, blockStateManaged);
        emitters.put(key, created);
        emittersBySection.computeIfAbsent(created.sectionKey, ignored -> new ArrayList<>(2)).add(created);
        emittersByChunk.computeIfAbsent(created.chunkKey, ignored -> new ArrayList<>(2)).add(created);
        seedRevision++;
        if (profile.hasAirMixingOutlets()) {
            markMixingDirty(profile, targetX, targetY, targetZ);
            mixingRevision++;
        }
    }

    private void removeInternal(ActiveEmitter emitter, long gameTick) {
        integrateEmitterToPending(emitter, Math.min(emitter.paidUntilTick, gameTick), true);
        removeEmitterEntry(emitter);
    }

    private void removeEmitterEntry(ActiveEmitter emitter) {
        emitters.remove(emitter.sourceKey);
        seedRevision++;
        ArrayList<ActiveEmitter> sectionList = emittersBySection.get(emitter.sectionKey);
        if (sectionList != null) {
            sectionList.remove(emitter);
            if (sectionList.isEmpty()) {
                emittersBySection.remove(emitter.sectionKey);
            }
        }
        ArrayList<ActiveEmitter> chunkList = emittersByChunk.get(emitter.chunkKey);
        if (chunkList != null) {
            chunkList.remove(emitter);
            if (chunkList.isEmpty()) {
                emittersByChunk.remove(emitter.chunkKey);
            }
        }
        if (emitter.profile.hasAirMixingOutlets()) {
            markMixingDirty(emitter.profile, emitter.targetX, emitter.targetY, emitter.targetZ);
            mixingRevision++;
        }
    }

    private void markMixingDirty(MinecraftPhysicalSourceProfile profile, int targetX, int targetY, int targetZ) {
        if (!enableAirMixing) {
            return;
        }
        for (int p = 0; p < profile.portCount(); p++) {
            MinecraftPhysicalSourceProfile.Port port = profile.port(p);
            if (port.kind() != MinecraftPhysicalSourceProfile.PortKind.AIR_FACE || port.powerShare() <= 0.0D) {
                continue;
            }
            int px = targetX + port.offsetX();
            int py = targetY + port.offsetY();
            int pz = targetZ + port.offsetZ();
            int minSx = (px - AirMixingRegion.RADIUS) >> 4;
            int maxSx = (px + AirMixingRegion.RADIUS) >> 4;
            int minSy = (py - AirMixingRegion.RADIUS) >> 4;
            int maxSy = (py + AirMixingRegion.RADIUS) >> 4;
            int minSz = (pz - AirMixingRegion.RADIUS) >> 4;
            int maxSz = (pz + AirMixingRegion.RADIUS) >> 4;
            for (int sy = minSy; sy <= maxSy; sy++) {
                for (int sz = minSz; sz <= maxSz; sz++) {
                    for (int sx = minSx; sx <= maxSx; sx++) {
                        dirtyMixingSections.add(SectionPos.asLong(sx, sy, sz));
                    }
                }
            }
        }
    }

    private void integrateEmitterToPending(ActiveEmitter emitter, long endTick, boolean bumpSeed) {
        if (endTick <= emitter.lastIntegratedTick || emitter.powerW <= 0.0D) {
            if (endTick > emitter.lastIntegratedTick) {
                emitter.lastIntegratedTick = endTick;
            }
            return;
        }
        long startTick = emitter.lastIntegratedTick;
        double seconds = (endTick - startTick) * SECONDS_PER_TICK;
        double totalJ = emitter.powerW * seconds;
        emitter.lastIntegratedTick = endTick;
        MinecraftPhysicalSourceProfile profile = emitter.profile;
        for (int i = 0; i < profile.portCount(); i++) {
            MinecraftPhysicalSourceProfile.Port port = profile.port(i);
            double portJ = totalJ * port.powerShare();
            if (portJ == 0.0D) {
                continue;
            }
            if (port.kind() == MinecraftPhysicalSourceProfile.PortKind.AIR_FACE) {
                long pos = BlockPos.asLong(
                        emitter.targetX + port.offsetX(),
                        emitter.targetY + port.offsetY(),
                        emitter.targetZ + port.offsetZ());
                addPending(pos, (byte) port.targetFace().ordinal(), -1, startTick, endTick, portJ, bumpSeed);
            } else if (port.kind() == MinecraftPhysicalSourceProfile.PortKind.SOURCE_MATERIAL) {
                int stateId = currentBlockStateId(emitter.sourceX, emitter.sourceY, emitter.sourceZ);
                addPending(emitter.sourceKey, (byte) -1, stateId, startTick, endTick, portJ, bumpSeed);
            }
        }
    }

    private int currentBlockStateId(int x, int y, int z) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) {
            return -1;
        }
        return Block.BLOCK_STATE_REGISTRY.getId(chunk.getBlockState(stateScratch.set(x, y, z)));
    }

    private void addPending(long position, byte face, int materialStateId, long fromTick, long toTick, double joules) {
        addPending(position, face, materialStateId, fromTick, toTick, joules, true);
    }

    private void addPending(
            long position, byte face, int materialStateId, long fromTick, long toTick, double joules, boolean bumpSeed) {
        if (!Double.isFinite(joules) || joules == 0.0D) {
            return;
        }
        long chunkKey = ChunkPos.asLong(BlockPos.getX(position) >> 4, BlockPos.getZ(position) >> 4);
        ArrayList<PendingRecord> list = pendingByChunk.computeIfAbsent(chunkKey, ignored -> new ArrayList<>(4));
        for (int i = 0; i < list.size(); i++) {
            PendingRecord record = list.get(i);
            if (record.position == position && record.face == face && record.materialStateId == materialStateId) {
                record.joules += joules;
                record.fromTick = Math.min(record.fromTick, fromTick);
                record.toTick = Math.max(record.toTick, toTick);
                if (Math.abs(record.joules) < 1e-12D) {
                    list.remove(i);
                    if (list.isEmpty()) {
                        pendingByChunk.remove(chunkKey);
                    }
                }
                return;
            }
        }
        if (list.size() < MAX_PENDING_PER_CHUNK) {
            list.add(new PendingRecord(position, face, materialStateId, fromTick, toTick, joules));
            if (bumpSeed) {
                seedRevision++;
            }
        } else {
            pendingCapWarnedCount++;
            if (pendingCapWarnedCount <= 4L || (pendingCapWarnedCount & 255L) == 0L) {
                com.teammoeg.frostedheart.FHMain.LOGGER.warn(
                        "Thermal pending heat record cap ({}) reached for chunk ({}, {}); dropped {} J (total={})",
                        MAX_PENDING_PER_CHUNK, ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey),
                        joules, pendingCapWarnedCount);
            }
        }
    }

    private void onCutCommitted(CutStep step) {
        for (int i = 0; i < step.size(); i++) {
            double deferred = step.deferred[i];
            if (deferred != 0.0D && Double.isFinite(deferred)) {
                addPending(step.positions[i], (byte) step.faces[i], step.materialStateIds[i],
                        step.fromTick, step.toTick, deferred);
            }
        }
    }

    private void onCutCancelled(CutStep step) {
        for (int i = 0; i < step.size(); i++) {
            double restored = step.joules[i] + step.pendingJoules[i];
            if (restored != 0.0D && Double.isFinite(restored)) {
                addPending(step.positions[i], (byte) step.faces[i], step.materialStateIds[i],
                        step.fromTick, step.toTick, restored);
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        emitters.clear();
        emittersBySection.clear();
        emittersByChunk.clear();
        pendingByChunk.clear();
        deferredBlockResyncs.clear();
        dirtyMixingSections.clear();
    }

    /** Immutable per-cut heat step borrowed by TiledThermalField; never loses joules on cancel or deferral. */
    public static final class CutStep implements ThermalHeatStep {
        private final ThermalSourceRegistry owner;
        private final long sequence;
        private final long fromTick;
        private final long toTick;
        private final long[] positions;
        private final int[] materialGenerations;
        private final int[] faces;
        private final int[] materialStateIds;
        private final double[] joules;
        private final double[] pendingJoules;
        private final double[] deferred;
        private final LongOpenHashSet chunkKeys;
        private boolean settled;

        CutStep(ThermalSourceRegistry owner, long sequence, long fromTick, long toTick,
                long[] positions, int[] materialGenerations, int[] faces, int[] materialStateIds,
                double[] joules, double[] pendingJoules) {
            this.owner = owner;
            this.sequence = sequence;
            this.fromTick = fromTick;
            this.toTick = toTick;
            this.positions = positions;
            this.materialGenerations = materialGenerations;
            this.faces = faces;
            this.materialStateIds = materialStateIds;
            this.joules = joules;
            this.pendingJoules = pendingJoules;
            this.deferred = new double[positions.length];
            if (positions.length > 0) {
                LongOpenHashSet keys = new LongOpenHashSet();
                for (long pos : positions) {
                    keys.add(ChunkPos.asLong(BlockPos.getX(pos) >> 4, BlockPos.getZ(pos) >> 4));
                }
                this.chunkKeys = keys;
            } else {
                this.chunkKeys = null;
            }
        }

        boolean hasChunk(long chunkKey) {
            return chunkKeys != null && chunkKeys.contains(chunkKey);
        }

        public int materialStateId(int slot) {
            return materialStateIds[slot];
        }

        @Override
        public long sequence() {
            return sequence;
        }

        @Override
        public long fromTick() {
            return fromTick;
        }

        @Override
        public long toTick() {
            return toTick;
        }

        @Override
        public int size() {
            return positions.length;
        }

        @Override
        public long position(int slot) {
            return positions[slot];
        }

        @Override
        public int materialGeneration(int slot) {
            return materialGenerations[slot];
        }

        @Override
        public int face(int slot) {
            return faces[slot];
        }

        @Override
        public double joules(int slot) {
            return joules[slot];
        }

        @Override
        public double pendingJoules(int slot) {
            return pendingJoules[slot];
        }

        @Override
        public void defer(int slot, double amount) {
            deferred[slot] += amount;
        }

        @Override
        public void commit() {
            if (settled) {
                return;
            }
            settled = true;
            owner.onCutCommitted(this);
        }

        @Override
        public void cancel() {
            if (settled) {
                return;
            }
            settled = true;
            owner.onCutCancelled(this);
        }
    }
}
