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
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.PendingHeatCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.radiation.RadiationService;
import com.teammoeg.frostedheart.content.climate.thermal.radiation.minecraft.RadiantSurfaceCache;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.AirMixingRegion;
import com.teammoeg.frostedheart.content.climate.thermal.source.ThermalHeatStep;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.LongConsumer;
import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Main-thread physical heat source registry, wattage integrator, pending heat store, and radiation source index. */
public final class ThermalSourceRegistry implements RadiationService.SourceIndex, AutoCloseable {
    /** Tunable 4-tier blocked-outlet spill policy constants. */
    public static final double TIER4_TEMPERATURE_CEILING_C = 300.0D;
    public static final double TIER4_MAX_POWER_PER_TARGET_W = 500.0D;
    public static final int SPILL_SWITCH_HYSTERESIS_CUTS = 1;

    private static final double SECONDS_PER_TICK = 0.05D;
    private static final double BLOCKED_HOLD_MAX_SECONDS = 2.0D;
    private static final double MAX_RADIANT_CUT_SECONDS = 3.0D;
    private static final int MAX_PENDING_PER_CHUNK = 1024;
    private static final int MAX_SPILL_TARGETS = 7;
    private static final int[][] HORIZONTAL_CARDINALS = {
            {-1, 0, BlockFace.POSITIVE_X.ordinal()},
            {1, 0, BlockFace.NEGATIVE_X.ordinal()},
            {0, -1, BlockFace.POSITIVE_Z.ordinal()},
            {0, 1, BlockFace.NEGATIVE_Z.ordinal()}
    };
    private static final int[][] ALL_SIX_OFFSETS = {
            {-1, 0, 0},
            {1, 0, 0},
            {0, -1, 0},
            {0, 1, 0},
            {0, 0, -1},
            {0, 0, 1}
    };
    private static final long[] EMPTY_LONGS = new long[0];
    private static final int[] EMPTY_INTS = new int[0];
    private static final double[] EMPTY_DOUBLES = new double[0];

    private final ServerLevel level;
    private final MinecraftThermalProfiles.Snapshot profiles;
    private final MinecraftPhysicalSourceProfile campfireProfile;
    private final boolean enableAirMixing;
    private final RadiantSurfaceCache radiantSurfaceCache;
    private final Long2ObjectOpenHashMap<ActiveEmitter> emitters = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ArrayList<ActiveEmitter>> emittersBySection = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<SourceChunk> emittersByChunk = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ChunkPendingBucket> pendingByChunk = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet deferredBlockResyncs = new LongOpenHashSet();
    private final LongOpenHashSet dirtyMixingSections = new LongOpenHashSet();
    private final LongArrayList expiredEmittersScratch = new LongArrayList();
    private final LongArrayList cutChunkKeysScratch = new LongArrayList();
    private final ArrayList<ChunkPendingBucket> cutBucketsScratch = new ArrayList<>();
    private final long[] routePosScratch = new long[MAX_SPILL_TARGETS];
    private final byte[] routeFaceScratch = new byte[MAX_SPILL_TARGETS];
    private final ArrayList<PortRoute> tier4RoutesScratch = new ArrayList<>();
    private final Long2DoubleOpenHashMap tier4RemainingCapByPos = new Long2DoubleOpenHashMap();
    private final Long2DoubleOpenHashMap tier4AllocatedByPos = new Long2DoubleOpenHashMap();
    private final Long2DoubleOpenHashMap radiantEnergyByPosScratch = new Long2DoubleOpenHashMap();
    private final double[] tier4SliceCapsScratch = new double[MAX_SPILL_TARGETS];
    private final double[] tier4SliceAllocScratch = new double[MAX_SPILL_TARGETS];
    private final boolean[] tier4SliceActiveScratch = new boolean[MAX_SPILL_TARGETS];
    private long[] radiantPositionsScratch = new long[0];
    private double[] radiantRequestedScratch = new double[0];
    private int[] radiantGenerationsScratch = new int[0];
    private int[] radiantStateIdsScratch = new int[0];
    private double[] radiantHeadroomScratch = new double[0];
    private long[] radiantDispatchPositionsScratch = new long[0];
    private int[] radiantDispatchGenerationsScratch = new int[0];
    private int[] radiantDispatchStateIdsScratch = new int[0];
    private double[] radiantDispatchJoulesScratch = new double[0];
    private int[] tier4RouteOffsetsScratch = new int[0];
    private int[] tier4RouteCountsScratch = new int[0];
    private long[] tier4PositionsScratch = new long[0];
    private int[] tier4GenerationsScratch = new int[0];
    private int[] tier4StateIdsScratch = new int[0];
    private double[] tier4HeadroomScratch = new double[0];
    private long[] tier4DispatchPositionsScratch = new long[0];
    private int[] tier4DispatchGenerationsScratch = new int[0];
    private int[] tier4DispatchStateIdsScratch = new int[0];
    private double[] tier4DispatchJoulesScratch = new double[0];
    private PortRoute[] tier4DispatchRoutesScratch = new PortRoute[0];
    private long[] cutPositionsScratch = new long[0];
    private int[] cutFacesScratch = new int[0];
    private int[] cutStateIdsScratch = new int[0];
    private int[] cutGenerationsScratch = new int[0];
    private byte[] cutActionsScratch = new byte[0];
    private final BlockPos.MutableBlockPos stateScratch = new BlockPos.MutableBlockPos();
    private int cachedRouteChunkX = Integer.MIN_VALUE;
    private int cachedRouteChunkZ = Integer.MIN_VALUE;
    private LevelChunk cachedRouteChunk;
    private boolean cachedRoutePaused;
    private boolean routeHitUnloadedChunk;
    private long lastRouteRefreshTick = Long.MIN_VALUE;
    private long nextSourceRevision = 1L;
    private long mixingRevision = 1L;
    private long seedRevision = 1L;
    private long pendingCapWarnedCount;
    private double throttledSpillJoules;
    private long throttledSpillEvents;
    private boolean closed;

    private static final class PortRoute {
        final long ownerSourceKey;
        final int portIndex;
        final long[] activePositions = new long[MAX_SPILL_TARGETS];
        final byte[] activeFaces = new byte[MAX_SPILL_TARGETS];
        int activeTier;
        int activeCount;
        int pendingDirection;
        int pendingCuts;
        double heldBlockedJ;
        long heldFromTick;
        long heldToTick;
        double tier4CutJ;
        double tier4CutSeconds;

        PortRoute(long ownerSourceKey, int portIndex) {
            this.ownerSourceKey = ownerSourceKey;
            this.portIndex = portIndex;
        }
    }

    /** All sources in a chunk share its block-ticking state, including newly discovered sources. */
    private static final class SourceChunk {
        final ArrayList<ActiveEmitter> sources = new ArrayList<>(2);
        boolean paused;
    }

    private static final class ActiveEmitter {
        final long sourceKey;
        final long sectionKey;
        final SourceChunk chunk;
        final int sourceX;
        final int sourceY;
        final int sourceZ;
        MinecraftPhysicalSourceProfile profile;
        PortRoute[] portRoutes;
        int targetX;
        int targetY;
        int targetZ;
        double powerW;
        double radiantCutJ;
        long lastIntegratedTick;
        long paidUntilTick;
        long revision;
        boolean blockStateManaged;
        int cachedSourceStateId = -1;

        ActiveEmitter(SourceChunk chunk, long sourceKey, int sourceX, int sourceY, int sourceZ,
                int targetX, int targetY, int targetZ, MinecraftPhysicalSourceProfile profile,
                double powerW, long startTick, long paidUntilTick, long revision, boolean blockStateManaged) {
            this.sourceKey = sourceKey;
            this.sectionKey = SectionPos.asLong(sourceX >> 4, sourceY >> 4, sourceZ >> 4);
            this.chunk = chunk;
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
            return !chunk.paused && powerW > 0.0D && tick < paidUntilTick;
        }

        PortRoute routeForPort(int portIndex) {
            if (portRoutes == null) {
                return null;
            }
            for (int i = 0; i < portRoutes.length; i++) {
                if (portRoutes[i].portIndex == portIndex) {
                    return portRoutes[i];
                }
            }
            return null;
        }
    }

    private static final class PendingRecord {
        final long position;
        final byte face;
        final int materialStateId;
        long fromTick;
        long toTick;
        double joules;
        boolean seeded;

        PendingRecord(long position, byte face, int materialStateId, long fromTick, long toTick, double joules, boolean seeded) {
            this.position = position;
            this.face = face;
            this.materialStateId = materialStateId;
            this.fromTick = fromTick;
            this.toTick = toTick;
            this.joules = joules;
            this.seeded = seeded;
        }
    }

    private static final class ChunkPendingBucket {
        final ArrayList<PendingRecord> records = new ArrayList<>(4);
        final Long2IntOpenHashMap indexByKey = new Long2IntOpenHashMap(4);

        ChunkPendingBucket() {
            indexByKey.defaultReturnValue(-1);
        }

        static long recordKey(long position, byte face, int materialStateId) {
            int lx = BlockPos.getX(position) & 15;
            int lz = BlockPos.getZ(position) & 15;
            int yBits = BlockPos.getY(position) & 0xFFFF;
            long faceBits = (face + 1) & 0xFL;
            long stateBits = (materialStateId + 1L) & 0xFFFFFFFFL;
            return lx | ((long) lz << 4) | ((long) yBits << 8) | (faceBits << 24) | (stateBits << 28);
        }

        boolean isEmpty() {
            return records.isEmpty();
        }

        int size() {
            return records.size();
        }

        void removeAt(int index) {
            PendingRecord removed = records.get(index);
            indexByKey.remove(recordKey(removed.position, removed.face, removed.materialStateId));
            int last = records.size() - 1;
            if (index < last) {
                PendingRecord moved = records.remove(last);
                records.set(index, moved);
                indexByKey.put(recordKey(moved.position, moved.face, moved.materialStateId), index);
            } else {
                records.remove(last);
            }
        }

        void rebuildIndex() {
            indexByKey.clear();
            for (int i = 0; i < records.size(); i++) {
                PendingRecord record = records.get(i);
                indexByKey.put(recordKey(record.position, record.face, record.materialStateId), i);
            }
        }
    }

    public ThermalSourceRegistry(
            ServerLevel level,
            MinecraftThermalProfiles.Snapshot profiles,
            MinecraftPhysicalSourceProfile campfireProfile,
            boolean enableAirMixing) {
        this.level = level;
        this.profiles = profiles;
        this.campfireProfile = campfireProfile;
        this.enableAirMixing = enableAirMixing;
        this.radiantSurfaceCache = new RadiantSurfaceCache(level, profiles);
        this.tier4RemainingCapByPos.defaultReturnValue(Double.NaN);
        this.tier4AllocatedByPos.defaultReturnValue(0.0D);
        this.radiantEnergyByPosScratch.defaultReturnValue(0.0D);
    }

    public void maintainRadiantSurfaces() {
        if (!closed && radiantSurfaceCache.rebuildDirty(RadiantSurfaceCache.MAX_REBUILDS_PER_CUT)) {
            seedRevision++;
        }
    }

    public void onBlockChanged(int worldX, int worldY, int worldZ) {
        if (!closed) {
            radiantSurfaceCache.onBlockChanged(worldX, worldY, worldZ);
        }
    }

    public void onSectionChanged(int sectionX, int sectionY, int sectionZ) {
        if (!closed) {
            radiantSurfaceCache.onSectionChanged(sectionX, sectionY, sectionZ);
        }
    }

    public void onChunkLoaded(int chunkX, int chunkZ) {
        if (!closed) {
            radiantSurfaceCache.onChunkLoaded(chunkX, chunkZ);
        }
    }

    public void markAllRadiantSurfacesDirty() {
        if (!closed) {
            radiantSurfaceCache.markAllDirty();
        }
    }

    public double throttledSpillJoules() {
        return throttledSpillJoules;
    }

    public long throttledSpillEvents() {
        return throttledSpillEvents;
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
        ChunkPendingBucket bucket = pendingByChunk.get(chunkKey);
        return bucket != null && !bucket.isEmpty();
    }

    public double pendingTotalJoulesForChunk(long chunkKey) {
        ChunkPendingBucket bucket = pendingByChunk.get(chunkKey);
        if (bucket == null || bucket.isEmpty()) {
            return 0.0D;
        }
        double sum = 0.0D;
        for (int i = 0; i < bucket.records.size(); i++) {
            sum += bucket.records.get(i).joules;
        }
        return sum;
    }

    public boolean hasEmitterAt(long sourcePos) {
        return !closed && emitters.containsKey(sourcePos);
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
        ChunkPendingBucket bucket = pendingByChunk.get(chunkKey);
        if (bucket != null) {
            ArrayList<PendingRecord> list = bucket.records;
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
            if (emitter.chunk.paused || end <= emitter.lastIntegratedTick || emitter.powerW <= 0.0D || emitter.portRoutes == null) {
                continue;
            }
            double totalJ = (end - emitter.lastIntegratedTick) * SECONDS_PER_TICK * emitter.powerW;
            MinecraftPhysicalSourceProfile profile = emitter.profile;
            for (int r = 0; r < emitter.portRoutes.length; r++) {
                PortRoute route = emitter.portRoutes[r];
                if (route.activeTier < 1 || route.activeTier > 3 || route.activeCount <= 0 || route.pendingDirection > 0) {
                    continue;
                }
                MinecraftPhysicalSourceProfile.Port port = profile.port(route.portIndex);
                double shareJ = (totalJ * port.powerShare()) / route.activeCount;
                for (int t = 0; t < route.activeCount; t++) {
                    if (route.activePositions[t] == airPos) {
                        sum += shareJ;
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
        int stateId = Block.BLOCK_STATE_REGISTRY.getId(state);
        ActiveEmitter existing = emitters.get(key);
        if (existing != null) {
            existing.cachedSourceStateId = stateId;
        }
        BlockStatePhysicalSource kind = BlockStatePhysicalSource.forState(state);
        boolean lit = kind != null && BlockStatePhysicalSource.isLit(state);
        if (!lit) {
            if (existing != null && existing.blockStateManaged) {
                removeInternal(existing, gameTick);
            }
            return true;
        }
        MinecraftPhysicalSourceProfile profile = kind.profile(campfireProfile);
        double powerW = profile.ratedPowerW();
        if (powerW <= 0.0D) {
            if (existing != null && existing.blockStateManaged) {
                removeInternal(existing, gameTick);
            }
            return true;
        }
        upsertEmitter(key, x, y, z, x, y, z, profile, powerW, gameTick, Long.MAX_VALUE, true);
        ActiveEmitter updated = emitters.get(key);
        if (updated != null) {
            updated.cachedSourceStateId = stateId;
        }
        return true;
    }

    public void refreshCachedSourceState(int x, int y, int z, BlockState state) {
        if (closed || emitters.isEmpty()) {
            return;
        }
        ActiveEmitter existing = emitters.get(BlockPos.asLong(x, y, z));
        if (existing != null) {
            existing.cachedSourceStateId = Block.BLOCK_STATE_REGISTRY.getId(state);
        }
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

    /** Returns true for a burn interval accepted by the producer. Zero output ends renewal. */
    public boolean observeStoveOutput(
            BlockPos stove,
            MinecraftPhysicalSourceProfile profile,
            double outputW,
            long gameTick) {
        if (closed) {
            return false;
        }
        long key = stove.asLong();
        ActiveEmitter existing = emitters.get(key);
        if (outputW <= 0.0D) {
            if (existing != null) {
                integrateEmitterToPending(existing, Math.min(existing.paidUntilTick, gameTick), true, true);
                if (existing.paidUntilTick <= gameTick) {
                    removeInternal(existing, gameTick);
                } else {
                    boolean wasActive = existing.powerW > 0.0D;
                    boolean hadOutlets = existing.profile.hasAirMixingOutlets() && wasActive;
                    if (hadOutlets) {
                        markMixingDirtyForEmitter(existing);
                    }
                    existing.powerW = 0.0D;
                    existing.revision = nextSourceRevision++;
                    if (wasActive) {
                        seedRevision++;
                    }
                    if (hadOutlets) {
                        mixingRevision++;
                    }
                }
            }
            return false;
        }
        long paidUntil = gameTick + 1L;
        if (existing != null) {
            if (existing.paidUntilTick >= gameTick
                    && existing.profile == profile
                    && existing.powerW == outputW) {
                existing.paidUntilTick = Math.max(existing.paidUntilTick, paidUntil);
                return true;
            }
            boolean seedChanged = existing.profile != profile
                    || existing.powerW <= 0.0D
                    || existing.paidUntilTick <= gameTick;
            boolean hadOutlets = existing.profile.hasAirMixingOutlets() && existing.powerW > 0.0D;
            if (existing.lastIntegratedTick < existing.paidUntilTick && existing.paidUntilTick <= gameTick) {
                integrateEmitterToPending(existing, existing.paidUntilTick, true, false);
            } else if (existing.lastIntegratedTick < gameTick
                    && (existing.powerW != outputW || existing.profile != profile)) {
                integrateEmitterToPending(existing, gameTick, true, false);
            }
            if (existing.lastIntegratedTick < gameTick) {
                existing.lastIntegratedTick = gameTick;
            }
            boolean profileChanged = existing.profile != profile;
            boolean mixingChanged = profileChanged || (existing.powerW == 0.0D && outputW > 0.0D);
            if (mixingChanged && hadOutlets) {
                markMixingDirtyForEmitter(existing);
            }
            existing.profile = profile;
            if (profileChanged) {
                discardRouteScratchEnergy(existing);
                existing.portRoutes = createPortRoutes(existing);
            }
            existing.powerW = outputW;
            existing.paidUntilTick = Math.max(existing.paidUntilTick, paidUntil);
            existing.revision = nextSourceRevision++;
            if (seedChanged) {
                seedRevision++;
            }
            if (mixingChanged && (profile.hasAirMixingOutlets() || hadOutlets)) {
                if (profile.hasAirMixingOutlets()) {
                    markMixingDirtyForEmitter(existing);
                }
                mixingRevision++;
            }
            return true;
        }
        upsertEmitter(
                key,
                stove.getX(), stove.getY(), stove.getZ(),
                stove.getX(), stove.getY(), stove.getZ(),
                profile, outputW, gameTick, paidUntil, false);
        return true;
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
        radiantSurfaceCache.onSectionChanged(
                SectionPos.x(sectionKey), SectionPos.y(sectionKey), SectionPos.z(sectionKey));
        ArrayList<ActiveEmitter> list = emittersBySection.get(sectionKey);
        if (list == null || list.isEmpty()) {
            return;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.x(sectionKey), SectionPos.z(sectionKey));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int index = list.size() - 1; index >= 0; index--) {
            ActiveEmitter emitter = list.get(index);
            emitter.cachedSourceStateId = -1;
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
        radiantSurfaceCache.onChunkUnloaded(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey));
        SourceChunk chunk = emittersByChunk.get(chunkKey);
        if (chunk == null) {
            return;
        }
        ArrayList<ActiveEmitter> list = chunk.sources;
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

    /**
     * Samples each source chunk once on the server thread. Seal continuous output at the pause
     * boundary and keep any already purchased stove interval. A resume starts a new interval,
     * leaving pending and in-flight energy under their existing owners.
     */
    public void syncTickingChunks(LongPredicate ticking, long gameTick) {
        if (closed || emittersByChunk.isEmpty()) return;
        var chunks = emittersByChunk.long2ObjectEntrySet().fastIterator();
        while (chunks.hasNext()) {
            var entry = chunks.next();
            SourceChunk chunk = entry.getValue();
            boolean pause = !ticking.test(entry.getLongKey());
            if (chunk.paused == pause) continue;
            if (!pause) chunk.paused = false;
            seedRevision++;
            for (int i = 0; i < chunk.sources.size(); i++) {
                ActiveEmitter source = chunk.sources.get(i);
                if (pause) {
                    long paidEnd = source.paidUntilTick == Long.MAX_VALUE ? gameTick : source.paidUntilTick;
                    integrateEmitterToPending(source, paidEnd, true, false);
                    radiantSurfaceCache.removeSource(source.sourceKey);
                } else {
                    source.lastIntegratedTick = Math.max(source.lastIntegratedTick, gameTick);
                    syncRadiantSource(source);
                }
                source.revision = nextSourceRevision++;
                if (source.profile.hasAirMixingOutlets()) {
                    markMixingDirtyForEmitter(source);
                    mixingRevision++;
                }
            }
            chunk.paused = pause;
        }
    }

    public void discardPendingForChunk(long chunkKey) {
        if (pendingByChunk.remove(chunkKey) != null) {
            seedRevision++;
        }
    }

    public void forEachPendingChunk(CutStep inFlightStep, LongConsumer consumer) {
        var iterator = pendingByChunk.long2ObjectEntrySet().fastIterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (!entry.getValue().isEmpty()) {
                consumer.accept(entry.getLongKey());
            }
        }
        if (inFlightStep != null) {
            inFlightStep.forEachActiveChunk(consumer);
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
        ChunkPendingBucket bucket = pendingByChunk.get(chunkKey);
        ArrayList<PendingRecord> list = bucket == null ? null : bucket.records;
        boolean hasInFlight = inFlightStep != null
                && inFlightStep.hasChunk(chunkKey)
                && !inFlightStep.isChunkUnloaded(chunkKey);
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
                if (!inFlightStep.deferrable(i)) {
                    continue;
                }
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

    public boolean hasActiveEmitterNear(int worldX, int worldY, int worldZ, int maxDistanceBlocks) {
        if (closed || emittersByChunk.isEmpty() || maxDistanceBlocks < 0) {
            return false;
        }
        long now = level.getGameTime();
        long maxDistanceSquared = (long) maxDistanceBlocks * (long) maxDistanceBlocks;
        int minChunkX = (worldX - maxDistanceBlocks) >> 4;
        int maxChunkX = (worldX + maxDistanceBlocks) >> 4;
        int minChunkZ = (worldZ - maxDistanceBlocks) >> 4;
        int maxChunkZ = (worldZ + maxDistanceBlocks) >> 4;
        for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
                SourceChunk chunk = emittersByChunk.get(ChunkPos.asLong(chunkX, chunkZ));
                if (chunk == null || chunk.paused) {
                    continue;
                }
                ArrayList<ActiveEmitter> list = chunk.sources;
                for (int index = 0; index < list.size(); index++) {
                    ActiveEmitter emitter = list.get(index);
                    if (!emitter.isEmittingAt(now)) {
                        continue;
                    }
                    long deltaX = emitter.sourceX - worldX;
                    long deltaY = emitter.sourceY - worldY;
                    long deltaZ = emitter.sourceZ - worldZ;
                    if (deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ <= maxDistanceSquared) {
                        return true;
                    }
                    if (emitter.targetX != emitter.sourceX
                            || emitter.targetY != emitter.sourceY
                            || emitter.targetZ != emitter.sourceZ) {
                        long targetDeltaX = emitter.targetX - worldX;
                        long targetDeltaY = emitter.targetY - worldY;
                        long targetDeltaZ = emitter.targetZ - worldZ;
                        if (targetDeltaX * targetDeltaX + targetDeltaY * targetDeltaY + targetDeltaZ * targetDeltaZ
                                <= maxDistanceSquared) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    public double radiantPowerAtSurface(int worldX, int substrateY, int depositY, int worldZ) {
        if (closed || emittersByChunk.isEmpty()) {
            return 0.0D;
        }
        long now = level.getGameTime();
        int radius = RadiantSurfaceCache.HORIZONTAL_RADIUS;
        int minChunkX = (worldX - radius) >> 4;
        int maxChunkX = (worldX + radius) >> 4;
        int minChunkZ = (worldZ - radius) >> 4;
        int maxChunkZ = (worldZ + radius) >> 4;
        boolean hasSubstrate = substrateY >= level.getMinBuildHeight() && substrateY < level.getMaxBuildHeight();
        boolean hasDeposit = depositY >= level.getMinBuildHeight() && depositY < level.getMaxBuildHeight();
        if (!hasSubstrate && !hasDeposit) {
            return 0.0D;
        }
        long substrateKey = hasSubstrate ? BlockPos.asLong(worldX, substrateY, worldZ) : Long.MIN_VALUE;
        long depositKey = hasDeposit ? BlockPos.asLong(worldX, depositY, worldZ) : Long.MIN_VALUE;
        int minQueryY = hasSubstrate && hasDeposit
                ? Math.min(substrateY, depositY)
                : (hasSubstrate ? substrateY : depositY);
        int maxQueryY = hasSubstrate && hasDeposit
                ? Math.max(substrateY, depositY)
                : (hasSubstrate ? substrateY : depositY);
        double totalPowerW = 0.0D;
        for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
                SourceChunk chunk = emittersByChunk.get(ChunkPos.asLong(chunkX, chunkZ));
                if (chunk == null || chunk.paused) {
                    continue;
                }
                ArrayList<ActiveEmitter> list = chunk.sources;
                for (int index = 0; index < list.size(); index++) {
                    ActiveEmitter emitter = list.get(index);
                    if (!emitter.isEmittingAt(now)) {
                        continue;
                    }
                    double radiantW = emitter.profile.radiativePowerW(emitter.powerW);
                    if (radiantW <= 0.0D) {
                        continue;
                    }
                    int dx = worldX - emitter.sourceX;
                    int dz = worldZ - emitter.sourceZ;
                    if (dx * dx + dz * dz > RadiantSurfaceCache.RADIUS_SQUARED) {
                        continue;
                    }
                    if (maxQueryY - emitter.sourceY < RadiantSurfaceCache.VERTICAL_MIN
                            || minQueryY - emitter.sourceY > RadiantSurfaceCache.VERTICAL_MAX) {
                        continue;
                    }
                    RadiantSurfaceCache.SurfaceEntry entry = radiantSurfaceCache.readyEntry(emitter.sourceKey);
                    if (entry == null) {
                        continue;
                    }
                    long[] targets = entry.targetPositions;
                    float[] weights = entry.targetWeights;
                    float matchedWeight = 0.0f;
                    for (int targetIndex = 0; targetIndex < targets.length; targetIndex++) {
                        long target = targets[targetIndex];
                        if ((hasSubstrate && target == substrateKey) || (hasDeposit && target == depositKey)) {
                            if (weights[targetIndex] > matchedWeight) {
                                matchedWeight = weights[targetIndex];
                            }
                        }
                    }
                    if (matchedWeight > 0.0f) {
                        totalPowerW += radiantW * matchedWeight;
                    }
                }
            }
        }
        return totalPowerW;
    }

    /** Marks every brick containing an active emitter or its resolved outlet targets, plus a 1-brick Chebyshev shell. */
    public void collectSeedBricks(Long2LongOpenHashMap seedBricksBySection, Long2LongOpenHashMap protectedBricksBySection) {
        long now = level.getGameTime();
        for (ActiveEmitter emitter : emitters.values()) {
            if (!emitter.isEmittingAt(now)) {
                continue;
            }
            markBrickAndShell(emitter.sourceX, emitter.sourceY, emitter.sourceZ, seedBricksBySection, protectedBricksBySection);
            if (emitter.portRoutes != null) {
                for (int r = 0; r < emitter.portRoutes.length; r++) {
                    PortRoute route = emitter.portRoutes[r];
                    for (int t = 0; t < route.activeCount; t++) {
                        long pos = route.activePositions[t];
                        markBrickAndShell(
                                BlockPos.getX(pos),
                                BlockPos.getY(pos),
                                BlockPos.getZ(pos),
                                seedBricksBySection,
                                protectedBricksBySection);
                    }
                }
            }
            double radPowerW = emitter.profile.radiativePowerW(emitter.powerW);
            if (radPowerW > 0.0D) {
                RadiantSurfaceCache.SurfaceEntry surface = radiantSurfaceCache.entry(emitter.sourceKey);
                if (surface != null) {
                    long[] brickCoords = surface.seedBrickCoords;
                    float[] brickWeights = surface.seedBrickWeights;
                    for (int b = 0; b < brickCoords.length; b++) {
                        if (brickWeights[b] * radPowerW >= RadiantSurfaceCache.SEED_BRICK_POWER_THRESHOLD_W) {
                            long pos = brickCoords[b];
                            markSingleBrick(
                                    BlockPos.getX(pos),
                                    BlockPos.getY(pos),
                                    BlockPos.getZ(pos),
                                    seedBricksBySection);
                        }
                    }
                }
            }
        }
        for (ChunkPendingBucket bucket : pendingByChunk.values()) {
            ArrayList<PendingRecord> list = bucket.records;
            for (int i = 0; i < list.size(); i++) {
                PendingRecord record = list.get(i);
                if (Math.abs(record.joules) >= 1.0D) {
                    int x = BlockPos.getX(record.position);
                    int y = BlockPos.getY(record.position);
                    int z = BlockPos.getZ(record.position);
                    markSingleBrick(x, y, z, seedBricksBySection);
                }
            }
        }
    }

    /**
     * Evaluates the 4-tier blocked-outlet spill policy for all active emitters once per cut with hysteresis.
     * Tiers: (1) primary air outlet, (2) cardinal side air, (3) diagonal-eave air over sub-half-height obstacles,
     * (4) entombed solid fallback (origin + 6 cardinal solid neighbors).
     */
    public void refreshOutletRoutes(long gameTick) {
        refreshOutletRoutes(gameTick, null);
    }

    /** Re-evaluates outlets without sending new heat to a paused neighbour. */
    public void refreshOutletRoutes(long gameTick, LongPredicate ticking) {
        if (closed || emitters.isEmpty() || gameTick == lastRouteRefreshTick) {
            return;
        }
        lastRouteRefreshTick = gameTick;
        boolean seedChanged = false;
        boolean mixingChanged = false;
        for (ActiveEmitter emitter : emitters.values()) {
            if (emitter.portRoutes == null || !emitter.isEmittingAt(gameTick)) {
                continue;
            }
            MinecraftPhysicalSourceProfile profile = emitter.profile;
            boolean mixesAir = profile.hasAirMixingOutlets();
            for (int r = 0; r < emitter.portRoutes.length; r++) {
                PortRoute route = emitter.portRoutes[r];
                MinecraftPhysicalSourceProfile.Port port = profile.port(route.portIndex);
                int encoded = resolveSpillTier(
                        ticking, ChunkPos.asLong(emitter.sourceX >> 4, emitter.sourceZ >> 4),
                        emitter.targetX + port.offsetX(),
                        emitter.targetY + port.offsetY(),
                        emitter.targetZ + port.offsetZ(),
                        port.targetFace(),
                        routePosScratch,
                        routeFaceScratch);
                if (encoded < 0) {
                    continue;
                }
                int candidateTier = encoded >>> 4;
                int candidateCount = encoded & 0xF;
                if (route.activeTier == 0) {
                    applyRouteTargets(route, candidateTier, candidateCount, routePosScratch, routeFaceScratch);
                    route.pendingDirection = 0;
                    route.pendingCuts = 0;
                    seedChanged = true;
                    if (mixesAir && candidateTier <= 3) {
                        markMixingDirtyForRoute(route);
                        mixingChanged = true;
                    }
                    continue;
                }
                if (candidateTier == route.activeTier) {
                    route.pendingDirection = 0;
                    route.pendingCuts = 0;
                    if (!sameRouteTargets(route, routePosScratch, routeFaceScratch, candidateCount)) {
                        if (mixesAir && route.activeTier <= 3) {
                            markMixingDirtyForRoute(route);
                            mixingChanged = true;
                        }
                        applyRouteTargets(route, candidateTier, candidateCount, routePosScratch, routeFaceScratch);
                        seedChanged = true;
                        if (mixesAir && route.activeTier <= 3) {
                            markMixingDirtyForRoute(route);
                            mixingChanged = true;
                        }
                    }
                    if (route.heldBlockedJ > 0.0D) {
                        flushHeldBlockedEnergy(route);
                    }
                    continue;
                }
                int direction = candidateTier > route.activeTier ? 1 : -1;
                if (route.pendingDirection == direction) {
                    route.pendingCuts++;
                } else {
                    route.pendingDirection = direction;
                    route.pendingCuts = 1;
                }
                if (route.pendingCuts > SPILL_SWITCH_HYSTERESIS_CUTS) {
                    int previousTier = route.activeTier;
                    if (mixesAir && previousTier <= 3) {
                        markMixingDirtyForRoute(route);
                        mixingChanged = true;
                    }
                    applyRouteTargets(route, candidateTier, candidateCount, routePosScratch, routeFaceScratch);
                    route.pendingDirection = 0;
                    route.pendingCuts = 0;
                    seedChanged = true;
                    if (mixesAir && candidateTier <= 3) {
                        markMixingDirtyForRoute(route);
                        mixingChanged = true;
                    }
                    if (previousTier == 4 && candidateTier <= 3 && route.tier4CutJ > 0.0D) {
                        route.heldBlockedJ += route.tier4CutJ;
                        if (route.heldToTick == 0L) {
                            route.heldFromTick = gameTick;
                            route.heldToTick = gameTick;
                        }
                        route.tier4CutJ = 0.0D;
                        route.tier4CutSeconds = 0.0D;
                    }
                    if (route.heldBlockedJ > 0.0D) {
                        flushHeldBlockedEnergy(route);
                    }
                }
            }
        }
        if (seedChanged) {
            seedRevision++;
        }
        if (mixingChanged) {
            mixingRevision++;
        }
    }

    /** Single centralized 4-tier blocked-outlet routing rule. Returns (tier << 4) | count, or -1 if any needed chunk is unloaded. */
    private int resolveSpillTier(
            LongPredicate ticking, long sourceChunk, int outletX,
            int outletY,
            int outletZ,
            BlockFace targetFace,
            long[] outPositions,
            byte[] outFaces) {
        cachedRouteChunkX = Integer.MIN_VALUE;
        cachedRouteChunkZ = Integer.MIN_VALUE;
        cachedRouteChunk = null;
        routeHitUnloadedChunk = false;
        BlockState outletState = loadedBlockState(ticking, sourceChunk, outletX, outletY, outletZ);
        if (routeHitUnloadedChunk) {
            cachedRouteChunk = null;
            return -1;
        }
        // Tier 1: primary air outlet.
        if (outletState != null && isAirState(outletState)) {
            outPositions[0] = BlockPos.asLong(outletX, outletY, outletZ);
            outFaces[0] = (byte) targetFace.ordinal();
            cachedRouteChunk = null;
            return (1 << 4) | 1;
        }
        int originX = outletX + targetFace.stepX();
        int originY = outletY + targetFace.stepY();
        int originZ = outletZ + targetFace.stepZ();

        // Tier 2: cardinal side air spill.
        int count = 0;
        if (targetFace == BlockFace.NEGATIVE_Y || targetFace == BlockFace.POSITIVE_Y) {
            for (int i = 0; i < HORIZONTAL_CARDINALS.length; i++) {
                int nx = originX + HORIZONTAL_CARDINALS[i][0];
                int nz = originZ + HORIZONTAL_CARDINALS[i][1];
                BlockState sideState = loadedBlockState(ticking, sourceChunk, nx, originY, nz);
                if (sideState != null && isAirState(sideState)) {
                    outPositions[count] = BlockPos.asLong(nx, originY, nz);
                    outFaces[count] = (byte) HORIZONTAL_CARDINALS[i][2];
                    count++;
                }
            }
        } else {
            BlockState upState = loadedBlockState(ticking, sourceChunk, outletX, outletY + 1, outletZ);
            if (upState != null && isAirState(upState)) {
                outPositions[count] = BlockPos.asLong(outletX, outletY + 1, outletZ);
                outFaces[count] = (byte) BlockFace.NEGATIVE_Y.ordinal();
                count++;
            }
            BlockState downState = loadedBlockState(ticking, sourceChunk, outletX, outletY - 1, outletZ);
            if (downState != null && isAirState(downState)) {
                outPositions[count] = BlockPos.asLong(outletX, outletY - 1, outletZ);
                outFaces[count] = (byte) BlockFace.POSITIVE_Y.ordinal();
                count++;
            }
            if (targetFace == BlockFace.NEGATIVE_X || targetFace == BlockFace.POSITIVE_X) {
                BlockState northState = loadedBlockState(ticking, sourceChunk, outletX, outletY, outletZ - 1);
                if (northState != null && isAirState(northState)) {
                    outPositions[count] = BlockPos.asLong(outletX, outletY, outletZ - 1);
                    outFaces[count] = (byte) BlockFace.POSITIVE_Z.ordinal();
                    count++;
                }
                BlockState southState = loadedBlockState(ticking, sourceChunk, outletX, outletY, outletZ + 1);
                if (southState != null && isAirState(southState)) {
                    outPositions[count] = BlockPos.asLong(outletX, outletY, outletZ + 1);
                    outFaces[count] = (byte) BlockFace.NEGATIVE_Z.ordinal();
                    count++;
                }
            } else {
                BlockState westState = loadedBlockState(ticking, sourceChunk, outletX - 1, outletY, outletZ);
                if (westState != null && isAirState(westState)) {
                    outPositions[count] = BlockPos.asLong(outletX - 1, outletY, outletZ);
                    outFaces[count] = (byte) BlockFace.POSITIVE_X.ordinal();
                    count++;
                }
                BlockState eastState = loadedBlockState(ticking, sourceChunk, outletX + 1, outletY, outletZ);
                if (eastState != null && isAirState(eastState)) {
                    outPositions[count] = BlockPos.asLong(outletX + 1, outletY, outletZ);
                    outFaces[count] = (byte) BlockFace.NEGATIVE_X.ordinal();
                    count++;
                }
            }
        }
        if (routeHitUnloadedChunk) {
            cachedRouteChunk = null;
            return -1;
        }
        if (count > 0) {
            cachedRouteChunk = null;
            return (2 << 4) | count;
        }

        // Tier 3: diagonal-eave air above sub-half-height ground obstacles (vertical upward outlets).
        if (targetFace == BlockFace.NEGATIVE_Y) {
            for (int i = 0; i < HORIZONTAL_CARDINALS.length; i++) {
                int nx = originX + HORIZONTAL_CARDINALS[i][0];
                int nz = originZ + HORIZONTAL_CARDINALS[i][1];
                BlockState groundState = loadedBlockState(ticking, sourceChunk, nx, originY, nz);
                if (groundState == null) {
                    continue;
                }
                int groundStateId = Block.BLOCK_STATE_REGISTRY.getId(groundState);
                if (!profiles.isSubHalfHeightSpillObstacle(groundStateId)) {
                    continue;
                }
                BlockState eaveState = loadedBlockState(ticking, sourceChunk, nx, originY + 1, nz);
                if (eaveState != null && isAirState(eaveState)) {
                    outPositions[count] = BlockPos.asLong(nx, originY + 1, nz);
                    outFaces[count] = (byte) BlockFace.NEGATIVE_Y.ordinal();
                    count++;
                }
            }
            if (routeHitUnloadedChunk) {
                cachedRouteChunk = null;
                return -1;
            }
            if (count > 0) {
                cachedRouteChunk = null;
                return (3 << 4) | count;
            }
        }

        // Tier 4: entombed solid fallback (origin block + its 6 cardinal solid neighbors).
        BlockState originState = loadedBlockState(ticking, sourceChunk, originX, originY, originZ);
        if (originState != null && isSolidMaterialState(originState)) {
            outPositions[count] = BlockPos.asLong(originX, originY, originZ);
            outFaces[count] = (byte) -1;
            count++;
        }
        for (int i = 0; i < ALL_SIX_OFFSETS.length; i++) {
            int nx = originX + ALL_SIX_OFFSETS[i][0];
            int ny = originY + ALL_SIX_OFFSETS[i][1];
            int nz = originZ + ALL_SIX_OFFSETS[i][2];
            BlockState neighborState = loadedBlockState(ticking, sourceChunk, nx, ny, nz);
            if (neighborState != null && isSolidMaterialState(neighborState)) {
                outPositions[count] = BlockPos.asLong(nx, ny, nz);
                outFaces[count] = (byte) -1;
                count++;
            }
        }
        cachedRouteChunk = null;
        if (routeHitUnloadedChunk) {
            return -1;
        }
        return (4 << 4) | count;
    }

    private BlockState loadedBlockState(LongPredicate ticking, long sourceChunk, int x, int y, int z) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) {
            return null;
        }
        int cx = x >> 4;
        int cz = z >> 4;
        LevelChunk chunk;
        if (cx == cachedRouteChunkX && cz == cachedRouteChunkZ) {
            chunk = cachedRouteChunk;
        } else {
            chunk = level.getChunkSource().getChunkNow(cx, cz);
            cachedRouteChunkX = cx;
            cachedRouteChunkZ = cz;
            cachedRouteChunk = chunk;
            long target = ChunkPos.asLong(cx, cz);
            cachedRoutePaused = chunk != null && ticking != null && target != sourceChunk && !ticking.test(target);
        }
        if (cachedRoutePaused) return null;
        if (chunk == null) {
            routeHitUnloadedChunk = true;
            return null;
        }
        return chunk.getBlockState(stateScratch.set(x, y, z));
    }

    private boolean isAirState(BlockState state) {
        int sig = profiles.states().signatureId(state);
        return profiles.signatures().isAir(sig);
    }

    private boolean isSolidMaterialState(BlockState state) {
        int sig = profiles.states().signatureId(state);
        return !profiles.signatures().isAir(sig) && profiles.signatures().materialProfileId(sig) != 0;
    }

    private PortRoute[] createPortRoutes(ActiveEmitter emitter) {
        MinecraftPhysicalSourceProfile profile = emitter.profile;
        int airPortCount = 0;
        for (int i = 0; i < profile.portCount(); i++) {
            MinecraftPhysicalSourceProfile.Port port = profile.port(i);
            if (port.kind() == MinecraftPhysicalSourceProfile.PortKind.AIR_FACE && port.powerShare() > 0.0D) {
                airPortCount++;
            }
        }
        if (airPortCount == 0) {
            return null;
        }
        PortRoute[] routes = new PortRoute[airPortCount];
        int index = 0;
        for (int i = 0; i < profile.portCount(); i++) {
            MinecraftPhysicalSourceProfile.Port port = profile.port(i);
            if (port.kind() != MinecraftPhysicalSourceProfile.PortKind.AIR_FACE || port.powerShare() <= 0.0D) {
                continue;
            }
            PortRoute route = new PortRoute(emitter.sourceKey, i);
            int outletX = emitter.targetX + port.offsetX();
            int outletY = emitter.targetY + port.offsetY();
            int outletZ = emitter.targetZ + port.offsetZ();
            int encoded = resolveSpillTier(
                    null, 0L, outletX, outletY, outletZ, port.targetFace(), routePosScratch, routeFaceScratch);
            if (encoded >= 0) {
                applyRouteTargets(route, encoded >>> 4, encoded & 0xF, routePosScratch, routeFaceScratch);
            } else {
                route.activeTier = 1;
                route.activeCount = 1;
                route.activePositions[0] = BlockPos.asLong(outletX, outletY, outletZ);
                route.activeFaces[0] = (byte) port.targetFace().ordinal();
            }
            routes[index++] = route;
        }
        return routes;
    }

    private static void applyRouteTargets(
            PortRoute route, int tier, int count, long[] positions, byte[] faces) {
        route.activeTier = tier;
        route.activeCount = count;
        for (int i = 0; i < count; i++) {
            route.activePositions[i] = positions[i];
            route.activeFaces[i] = faces[i];
        }
    }

    private static boolean sameRouteTargets(PortRoute route, long[] positions, byte[] faces, int count) {
        if (route.activeCount != count) {
            return false;
        }
        for (int i = 0; i < count; i++) {
            if (route.activePositions[i] != positions[i] || route.activeFaces[i] != faces[i]) {
                return false;
            }
        }
        return true;
    }

    private void flushHeldBlockedEnergy(PortRoute route) {
        double heldJ = route.heldBlockedJ;
        long fromTick = route.heldFromTick;
        long toTick = route.heldToTick;
        route.heldBlockedJ = 0.0D;
        route.heldFromTick = 0L;
        route.heldToTick = 0L;
        if (heldJ <= 0.0D || !Double.isFinite(heldJ)) {
            return;
        }
        if (route.activeTier >= 1 && route.activeTier <= 3 && route.activeCount > 0) {
            distributeAirPortToPending(route, fromTick, toTick, heldJ, true);
        } else if (route.activeTier == 4 && route.activeCount > 0) {
            double heldSeconds = Math.min(
                    BLOCKED_HOLD_MAX_SECONDS,
                    Math.max(SECONDS_PER_TICK, (toTick - fromTick) * SECONDS_PER_TICK));
            accumulateTier4Energy(route, heldJ, heldSeconds);
        } else {
            recordThrottledSpill(heldJ);
        }
    }

    private void accumulateTier4Energy(PortRoute route, double joules, double seconds) {
        if (joules <= 0.0D || !Double.isFinite(joules)) {
            return;
        }
        double maxCutJ = MAX_SPILL_TARGETS * TIER4_MAX_POWER_PER_TARGET_W * (2.0D * BLOCKED_HOLD_MAX_SECONDS);
        double nextJ = route.tier4CutJ + joules;
        if (nextJ > maxCutJ) {
            recordThrottledSpill(nextJ - maxCutJ);
            nextJ = maxCutJ;
        }
        route.tier4CutJ = nextJ;
        route.tier4CutSeconds = Math.min(2.0D * BLOCKED_HOLD_MAX_SECONDS, route.tier4CutSeconds + seconds);
    }

    private void discardRouteScratchEnergy(ActiveEmitter emitter) {
        if (emitter.portRoutes == null) {
            return;
        }
        for (int r = 0; r < emitter.portRoutes.length; r++) {
            PortRoute route = emitter.portRoutes[r];
            if (route.heldBlockedJ > 0.0D) {
                recordThrottledSpill(route.heldBlockedJ);
                route.heldBlockedJ = 0.0D;
            }
            if (route.tier4CutJ > 0.0D) {
                recordThrottledSpill(route.tier4CutJ);
                route.tier4CutJ = 0.0D;
                route.tier4CutSeconds = 0.0D;
            }
        }
    }

    private void recordThrottledSpill(double joules) {
        if (joules > 1.0e-9D && Double.isFinite(joules)) {
            throttledSpillJoules += joules;
            throttledSpillEvents++;
        }
    }

    private void distributeAirPortToPending(
            PortRoute route, long startTick, long endTick, double portJ, boolean bumpSeed) {
        int count = route.activeCount;
        if (count == 1) {
            long pos = route.activePositions[0];
            if (level.getChunkSource().getChunkNow(BlockPos.getX(pos) >> 4, BlockPos.getZ(pos) >> 4) == null) {
                recordThrottledSpill(portJ);
                return;
            }
            addPending(pos, route.activeFaces[0], -1, startTick, endTick, portJ, bumpSeed);
            return;
        }
        double share = portJ / count;
        double remaining = portJ;
        for (int t = 0; t < count; t++) {
            double amount = t == count - 1 ? remaining : share;
            remaining -= amount;
            long pos = route.activePositions[t];
            if (level.getChunkSource().getChunkNow(BlockPos.getX(pos) >> 4, BlockPos.getZ(pos) >> 4) == null) {
                recordThrottledSpill(amount);
                continue;
            }
            addPending(pos, route.activeFaces[t], -1, startTick, endTick, amount, bumpSeed);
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
        int minSecX = (region.minX() - 3) >> 4;
        int maxSecX = (region.maxX() + 3) >> 4;
        int minSecY = (region.minY() - 8) >> 4;
        int maxSecY = (region.maxY() + 3) >> 4;
        int minSecZ = (region.minZ() - 3) >> 4;
        int maxSecZ = (region.maxZ() + 3) >> 4;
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
                        if (!emitter.profile.hasAirMixingOutlets() || !emitter.isEmittingAt(now) || emitter.portRoutes == null) {
                            continue;
                        }
                        for (int r = 0; r < emitter.portRoutes.length; r++) {
                            PortRoute route = emitter.portRoutes[r];
                            if (route.activeTier < 1 || route.activeTier > 3) {
                                continue;
                            }
                            for (int t = 0; t < route.activeCount; t++) {
                                long pos = route.activePositions[t];
                                region.include(BlockPos.getX(pos), BlockPos.getY(pos), BlockPos.getZ(pos));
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
        tier4RoutesScratch.clear();
        radiantEnergyByPosScratch.clear();
        for (ActiveEmitter emitter : emitters.values()) {
            if (emitter.chunk.paused) continue;
            long end = Math.min(emitter.paidUntilTick, toTick);
            if (end > emitter.lastIntegratedTick && emitter.powerW > 0.0D) {
                integrateEmitterToPending(emitter, end, false, false);
            }
            if (emitter.radiantCutJ > 0.0D) {
                // Keep the bounded cut budget until the current visibility map can consume it.
                RadiantSurfaceCache.SurfaceEntry surface = radiantSurfaceCache.readyEntry(emitter.sourceKey);
                if (surface != null) {
                    double radiantJ = emitter.radiantCutJ;
                    emitter.radiantCutJ = 0.0D;
                    long[] targets = surface.targetPositions;
                    float[] weights = surface.targetWeights;
                    for (int t = 0; t < targets.length; t++) {
                        double sliceJ = radiantJ * weights[t];
                        if (sliceJ > 1.0e-6D) {
                            radiantEnergyByPosScratch.addTo(targets[t], sliceJ);
                        }
                    }
                }
            }
            if (emitter.portRoutes != null) {
                for (int r = 0; r < emitter.portRoutes.length; r++) {
                    PortRoute route = emitter.portRoutes[r];
                    if (route.tier4CutJ > 0.0D) {
                        if (route.activeTier == 4 && route.activeCount > 0) {
                            tier4RoutesScratch.add(route);
                        } else {
                            recordThrottledSpill(route.tier4CutJ);
                            route.tier4CutJ = 0.0D;
                            route.tier4CutSeconds = 0.0D;
                        }
                    }
                }
            }
            if (emitter.paidUntilTick <= toTick) {
                expiredEmittersScratch.add(emitter.sourceKey);
            }
        }
        for (int i = 0; i < expiredEmittersScratch.size(); i++) {
            ActiveEmitter expired = emitters.get(expiredEmittersScratch.getLong(i));
            if (expired != null) {
                if (expired.portRoutes != null) {
                    for (int r = 0; r < expired.portRoutes.length; r++) {
                        PortRoute route = expired.portRoutes[r];
                        if (route.heldBlockedJ > 0.0D) {
                            recordThrottledSpill(route.heldBlockedJ);
                            route.heldBlockedJ = 0.0D;
                        }
                    }
                }
                removeEmitterEntry(expired);
            }
        }

        int totalPending = 0;
        cutChunkKeysScratch.clear();
        cutBucketsScratch.clear();
        if (!pendingByChunk.isEmpty()) {
            var chunkIterator = pendingByChunk.long2ObjectEntrySet().fastIterator();
            while (chunkIterator.hasNext()) {
                var entry = chunkIterator.next();
                ChunkPendingBucket bucket = entry.getValue();
                if (bucket.isEmpty()) {
                    chunkIterator.remove();
                    continue;
                }
                cutChunkKeysScratch.add(entry.getLongKey());
                cutBucketsScratch.add(bucket);
                totalPending += bucket.size();
            }
        }

        double cutSeconds = Math.max(SECONDS_PER_TICK, (toTick - fromTick) * SECONDS_PER_TICK);
        int tier4DispatchCount = prepareTier4Dispatch(field, cutSeconds);
        int radiantDispatchCount = prepareRadiantDispatch(field, tier4DispatchCount > 0);
        if (totalPending == 0 && tier4DispatchCount == 0 && radiantDispatchCount == 0) {
            return new CutStep(this, sequence, fromTick, toTick,
                    EMPTY_LONGS, EMPTY_INTS, EMPTY_INTS, EMPTY_INTS, EMPTY_DOUBLES, EMPTY_DOUBLES, null, null);
        }

        int pendingDispatchCount = 0;
        if (totalPending > 0) {
            ensureCutScratchCapacity(totalPending);
            int flatIndex = 0;
            for (int b = 0; b < cutBucketsScratch.size(); b++) {
                ArrayList<PendingRecord> list = cutBucketsScratch.get(b).records;
                for (int i = 0; i < list.size(); i++) {
                    PendingRecord record = list.get(i);
                    cutPositionsScratch[flatIndex] = record.position;
                    cutFacesScratch[flatIndex] = record.face;
                    cutStateIdsScratch[flatIndex] = record.materialStateId;
                    flatIndex++;
                }
            }
            field.resolveCutRecords(
                    cutPositionsScratch,
                    cutFacesScratch,
                    cutStateIdsScratch,
                    totalPending,
                    cutGenerationsScratch,
                    cutActionsScratch);
            for (int i = 0; i < totalPending; i++) {
                if (cutActionsScratch[i] == TiledThermalField.CUT_RECORD_DISPATCH) {
                    pendingDispatchCount++;
                }
            }
        }

        int dispatchCount = pendingDispatchCount + tier4DispatchCount + radiantDispatchCount;
        boolean hasNonDeferrable = tier4DispatchCount > 0 || radiantDispatchCount > 0;
        long[] positions = dispatchCount == 0 ? EMPTY_LONGS : new long[dispatchCount];
        int[] generations = dispatchCount == 0 ? EMPTY_INTS : new int[dispatchCount];
        int[] faces = dispatchCount == 0 ? EMPTY_INTS : new int[dispatchCount];
        int[] stateIds = dispatchCount == 0 ? EMPTY_INTS : new int[dispatchCount];
        double[] joules = dispatchCount == 0 ? EMPTY_DOUBLES : new double[dispatchCount];
        double[] pendingJ = dispatchCount == 0 ? EMPTY_DOUBLES : new double[dispatchCount];
        boolean[] deferrable = hasNonDeferrable ? new boolean[dispatchCount] : null;
        PortRoute[] tier4OwnerRoutes = tier4DispatchCount == 0 ? null : new PortRoute[dispatchCount];
        int count = 0;
        int flatIndex = 0;
        boolean pendingChanged = false;
        for (int b = 0; b < cutBucketsScratch.size(); b++) {
            long chunkKey = cutChunkKeysScratch.getLong(b);
            ChunkPendingBucket bucket = cutBucketsScratch.get(b);
            ArrayList<PendingRecord> list = bucket.records;
            int write = 0;
            for (int read = 0; read < list.size(); read++) {
                PendingRecord record = list.get(read);
                byte action = cutActionsScratch[flatIndex];
                int gen = cutGenerationsScratch[flatIndex];
                flatIndex++;
                if (action == TiledThermalField.CUT_RECORD_KEEP_PENDING) {
                    boolean nowEligible = Math.abs(record.joules) >= 1.0D;
                    if (record.seeded != nowEligible) {
                        record.seeded = nowEligible;
                        pendingChanged = true;
                    }
                    list.set(write++, record);
                    continue;
                }
                if (action == TiledThermalField.CUT_RECORD_DROP_STALE) {
                    if (record.seeded) {
                        pendingChanged = true;
                    }
                    continue;
                }
                positions[count] = record.position;
                generations[count] = gen;
                faces[count] = record.face;
                stateIds[count] = record.materialStateId;
                joules[count] = record.joules;
                pendingJ[count] = 0.0D;
                if (deferrable != null) {
                    deferrable[count] = true;
                }
                count++;
                if (record.seeded) {
                    pendingChanged = true;
                }
            }
            if (write == 0) {
                pendingByChunk.remove(chunkKey);
            } else if (write < list.size()) {
                list.subList(write, list.size()).clear();
                bucket.rebuildIndex();
            }
        }
        for (int i = 0; i < tier4DispatchCount; i++) {
            positions[count] = tier4DispatchPositionsScratch[i];
            generations[count] = tier4DispatchGenerationsScratch[i];
            faces[count] = -1;
            stateIds[count] = tier4DispatchStateIdsScratch[i];
            joules[count] = tier4DispatchJoulesScratch[i];
            pendingJ[count] = 0.0D;
            deferrable[count] = false;
            tier4OwnerRoutes[count] = tier4DispatchRoutesScratch[i];
            tier4DispatchRoutesScratch[i] = null;
            count++;
        }
        for (int i = 0; i < radiantDispatchCount; i++) {
            positions[count] = radiantDispatchPositionsScratch[i];
            generations[count] = radiantDispatchGenerationsScratch[i];
            faces[count] = -1;
            stateIds[count] = radiantDispatchStateIdsScratch[i];
            joules[count] = radiantDispatchJoulesScratch[i];
            pendingJ[count] = 0.0D;
            deferrable[count] = false;
            count++;
        }
        if (pendingChanged) {
            seedRevision++;
        }
        cutBucketsScratch.clear();
        return new CutStep(
                this,
                sequence,
                fromTick,
                toTick,
                positions,
                generations,
                faces,
                stateIds,
                joules,
                pendingJ,
                deferrable,
                tier4OwnerRoutes);
    }

    private int prepareTier4Dispatch(TiledThermalField field, double cutSeconds) {
        int routeCount = tier4RoutesScratch.size();
        if (routeCount == 0) {
            return 0;
        }
        if (tier4RouteOffsetsScratch.length < routeCount) {
            int cap = Math.max(routeCount, tier4RouteOffsetsScratch.length * 2);
            tier4RouteOffsetsScratch = new int[cap];
            tier4RouteCountsScratch = new int[cap];
        }
        int totalCandidates = 0;
        for (int r = 0; r < routeCount; r++) {
            PortRoute route = tier4RoutesScratch.get(r);
            tier4RouteOffsetsScratch[r] = totalCandidates;
            tier4RouteCountsScratch[r] = route.activeCount;
            totalCandidates += route.activeCount;
        }
        if (totalCandidates == 0) {
            tier4RoutesScratch.clear();
            return 0;
        }
        ensureTier4ScratchCapacity(totalCandidates);
        int cursor = 0;
        for (int r = 0; r < routeCount; r++) {
            PortRoute route = tier4RoutesScratch.get(r);
            for (int t = 0; t < route.activeCount; t++) {
                tier4PositionsScratch[cursor++] = route.activePositions[t];
            }
        }
        field.inspectSolidHeatTargets(
                tier4PositionsScratch,
                totalCandidates,
                TIER4_TEMPERATURE_CEILING_C,
                tier4GenerationsScratch,
                tier4StateIdsScratch,
                tier4HeadroomScratch);

        double cappedCutSeconds = Math.min(BLOCKED_HOLD_MAX_SECONDS, Math.max(SECONDS_PER_TICK, cutSeconds));
        double perTargetCapJ = TIER4_MAX_POWER_PER_TARGET_W * cappedCutSeconds;
        tier4RemainingCapByPos.clear();
        tier4AllocatedByPos.clear();
        int dispatchCount = 0;
        for (int r = 0; r < routeCount; r++) {
            PortRoute route = tier4RoutesScratch.get(r);
            double availableJ = route.tier4CutJ;
            route.tier4CutJ = 0.0D;
            route.tier4CutSeconds = 0.0D;
            int offset = tier4RouteOffsetsScratch[r];
            int sliceCount = tier4RouteCountsScratch[r];
            double totalCap = 0.0D;
            int activeCount = 0;
            for (int k = 0; k < sliceCount; k++) {
                int idx = offset + k;
                long pos = tier4PositionsScratch[idx];
                double cap = 0.0D;
                if (tier4GenerationsScratch[idx] >= 0) {
                    double sharedRemaining = tier4RemainingCapByPos.get(pos);
                    if (Double.isNaN(sharedRemaining)) {
                        sharedRemaining = Math.min(perTargetCapJ, tier4HeadroomScratch[idx]);
                        tier4RemainingCapByPos.put(pos, sharedRemaining);
                    }
                    cap = Math.min(perTargetCapJ, sharedRemaining);
                }
                if (cap > 1.0e-6D) {
                    tier4SliceCapsScratch[k] = cap;
                    tier4SliceAllocScratch[k] = 0.0D;
                    tier4SliceActiveScratch[k] = true;
                    totalCap += cap;
                    activeCount++;
                } else {
                    tier4SliceCapsScratch[k] = 0.0D;
                    tier4SliceAllocScratch[k] = 0.0D;
                    tier4SliceActiveScratch[k] = false;
                }
            }
            if (activeCount == 0 || totalCap <= 1.0e-6D) {
                recordThrottledSpill(availableJ);
                continue;
            }
            double remainingJ = availableJ;
            if (remainingJ >= totalCap) {
                for (int k = 0; k < sliceCount; k++) {
                    if (tier4SliceActiveScratch[k]) {
                        tier4SliceAllocScratch[k] = tier4SliceCapsScratch[k];
                    }
                }
                recordThrottledSpill(remainingJ - totalCap);
                remainingJ = 0.0D;
            } else {
                while (remainingJ > 1.0e-9D && activeCount > 0) {
                    double share = remainingJ / activeCount;
                    boolean cappedAny = false;
                    for (int k = 0; k < sliceCount; k++) {
                        if (!tier4SliceActiveScratch[k]) {
                            continue;
                        }
                        double room = tier4SliceCapsScratch[k] - tier4SliceAllocScratch[k];
                        if (share >= room) {
                            tier4SliceAllocScratch[k] = tier4SliceCapsScratch[k];
                            remainingJ -= room;
                            tier4SliceActiveScratch[k] = false;
                            activeCount--;
                            cappedAny = true;
                        }
                    }
                    if (!cappedAny) {
                        int left = activeCount;
                        for (int k = 0; k < sliceCount; k++) {
                            if (!tier4SliceActiveScratch[k]) {
                                continue;
                            }
                            double grant = left == 1 ? remainingJ : share;
                            tier4SliceAllocScratch[k] += grant;
                            remainingJ -= grant;
                            left--;
                        }
                        break;
                    }
                }
                if (remainingJ > 0.0D) {
                    recordThrottledSpill(remainingJ);
                }
            }
            for (int k = 0; k < sliceCount; k++) {
                double allocated = tier4SliceAllocScratch[k];
                if (allocated <= 1.0e-9D) {
                    if (allocated > 0.0D) {
                        recordThrottledSpill(allocated);
                    }
                    continue;
                }
                int idx = offset + k;
                long pos = tier4PositionsScratch[idx];
                tier4DispatchPositionsScratch[dispatchCount] = pos;
                tier4DispatchGenerationsScratch[dispatchCount] = tier4GenerationsScratch[idx];
                tier4DispatchStateIdsScratch[dispatchCount] = tier4StateIdsScratch[idx];
                tier4DispatchJoulesScratch[dispatchCount] = allocated;
                tier4DispatchRoutesScratch[dispatchCount] = route;
                dispatchCount++;
                double remainingShared = tier4RemainingCapByPos.get(pos);
                if (!Double.isNaN(remainingShared)) {
                    tier4RemainingCapByPos.put(pos, Math.max(0.0D, remainingShared - allocated));
                }
                tier4AllocatedByPos.addTo(pos, allocated);
            }
        }
        tier4RoutesScratch.clear();
        return dispatchCount;
    }

    private int prepareRadiantDispatch(TiledThermalField field, boolean hasTier4Allocations) {
        int candidateCount = radiantEnergyByPosScratch.size();
        if (candidateCount == 0) {
            return 0;
        }
        ensureRadiantScratchCapacity(candidateCount);
        int cursor = 0;
        var iterator = radiantEnergyByPosScratch.long2DoubleEntrySet().fastIterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            radiantPositionsScratch[cursor] = entry.getLongKey();
            radiantRequestedScratch[cursor] = entry.getDoubleValue();
            cursor++;
        }
        radiantEnergyByPosScratch.clear();
        field.inspectSolidHeatTargets(
                radiantPositionsScratch,
                candidateCount,
                RadiantSurfaceCache.RADIANT_TEMPERATURE_CEILING_C,
                radiantGenerationsScratch,
                radiantStateIdsScratch,
                radiantHeadroomScratch);
        int dispatchCount = 0;
        for (int i = 0; i < candidateCount; i++) {
            if (radiantGenerationsScratch[i] < 0) {
                continue;
            }
            double headroom = radiantHeadroomScratch[i];
            if (hasTier4Allocations) {
                double alreadyAllocated = tier4AllocatedByPos.get(radiantPositionsScratch[i]);
                if (alreadyAllocated > 0.0D && Double.isFinite(headroom)) {
                    headroom -= alreadyAllocated;
                }
            }
            if (headroom <= 1.0e-6D) {
                continue;
            }
            double grant = Math.min(radiantRequestedScratch[i], headroom);
            if (grant <= 1.0e-6D) {
                continue;
            }
            radiantDispatchPositionsScratch[dispatchCount] = radiantPositionsScratch[i];
            radiantDispatchGenerationsScratch[dispatchCount] = radiantGenerationsScratch[i];
            radiantDispatchStateIdsScratch[dispatchCount] = radiantStateIdsScratch[i];
            radiantDispatchJoulesScratch[dispatchCount] = grant;
            dispatchCount++;
        }
        return dispatchCount;
    }

    private void ensureRadiantScratchCapacity(int required) {
        if (radiantPositionsScratch.length >= required) {
            return;
        }
        int capacity = Math.max(required, radiantPositionsScratch.length * 2);
        radiantPositionsScratch = new long[capacity];
        radiantRequestedScratch = new double[capacity];
        radiantGenerationsScratch = new int[capacity];
        radiantStateIdsScratch = new int[capacity];
        radiantHeadroomScratch = new double[capacity];
        radiantDispatchPositionsScratch = new long[capacity];
        radiantDispatchGenerationsScratch = new int[capacity];
        radiantDispatchStateIdsScratch = new int[capacity];
        radiantDispatchJoulesScratch = new double[capacity];
    }

    private void ensureTier4ScratchCapacity(int required) {
        if (tier4PositionsScratch.length >= required) {
            return;
        }
        int capacity = Math.max(required, tier4PositionsScratch.length * 2);
        tier4PositionsScratch = new long[capacity];
        tier4GenerationsScratch = new int[capacity];
        tier4StateIdsScratch = new int[capacity];
        tier4HeadroomScratch = new double[capacity];
        tier4DispatchPositionsScratch = new long[capacity];
        tier4DispatchGenerationsScratch = new int[capacity];
        tier4DispatchStateIdsScratch = new int[capacity];
        tier4DispatchJoulesScratch = new double[capacity];
        tier4DispatchRoutesScratch = new PortRoute[capacity];
    }

    private void ensureCutScratchCapacity(int required) {
        if (cutPositionsScratch.length >= required) {
            return;
        }
        int capacity = Math.max(required, cutPositionsScratch.length * 2);
        cutPositionsScratch = new long[capacity];
        cutFacesScratch = new int[capacity];
        cutStateIdsScratch = new int[capacity];
        cutGenerationsScratch = new int[capacity];
        cutActionsScratch = new byte[capacity];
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
            integrateEmitterToPending(existing, Math.min(existing.paidUntilTick, gameTick), true, false);
            boolean hadOutlets = existing.profile.hasAirMixingOutlets();
            boolean routeAnchorChanged = existing.profile != profile
                    || existing.targetX != targetX || existing.targetY != targetY || existing.targetZ != targetZ;
            boolean mixingChanged = routeAnchorChanged || (existing.powerW == 0.0D) != (powerW == 0.0D);
            if (mixingChanged && hadOutlets) {
                markMixingDirtyForEmitter(existing);
            }
            existing.profile = profile;
            existing.targetX = targetX;
            existing.targetY = targetY;
            existing.targetZ = targetZ;
            if (routeAnchorChanged) {
                discardRouteScratchEnergy(existing);
                existing.portRoutes = createPortRoutes(existing);
            }
            existing.powerW = powerW;
            existing.lastIntegratedTick = Math.max(existing.lastIntegratedTick, gameTick);
            existing.paidUntilTick = paidUntilTick;
            existing.blockStateManaged = blockStateManaged;
            existing.revision = nextSourceRevision++;
            syncRadiantSource(existing);
            seedRevision++;
            if (mixingChanged && (profile.hasAirMixingOutlets() || hadOutlets)) {
                if (profile.hasAirMixingOutlets()) {
                    markMixingDirtyForEmitter(existing);
                }
                mixingRevision++;
            }
            return;
        }
        SourceChunk chunk = emittersByChunk.computeIfAbsent(ChunkPos.asLong(sourceX >> 4, sourceZ >> 4),
                ignored -> new SourceChunk());
        ActiveEmitter created = new ActiveEmitter(
                chunk, key, sourceX, sourceY, sourceZ, targetX, targetY, targetZ,
                profile, powerW, gameTick, paidUntilTick, nextSourceRevision++, blockStateManaged);
        created.portRoutes = createPortRoutes(created);
        emitters.put(key, created);
        emittersBySection.computeIfAbsent(created.sectionKey, ignored -> new ArrayList<>(2)).add(created);
        chunk.sources.add(created);
        syncRadiantSource(created);
        seedRevision++;
        if (profile.hasAirMixingOutlets()) {
            markMixingDirtyForEmitter(created);
            mixingRevision++;
        }
    }

    private void syncRadiantSource(ActiveEmitter emitter) {
        if (emitter.chunk.paused) return;
        if (emitter.profile.radiativePowerW(emitter.powerW) > 0.0D) {
            radiantSurfaceCache.syncSource(
                    emitter.sourceKey,
                    emitter.sourceX,
                    emitter.sourceY,
                    emitter.sourceZ,
                    emitter.sourceX + emitter.profile.radiationOffsetX(),
                    emitter.sourceY + emitter.profile.radiationOffsetY(),
                    emitter.sourceZ + emitter.profile.radiationOffsetZ());
        } else {
            recordThrottledSpill(emitter.radiantCutJ);
            emitter.radiantCutJ = 0.0D;
            radiantSurfaceCache.removeSource(emitter.sourceKey);
        }
    }

    private void removeInternal(ActiveEmitter emitter, long gameTick) {
        integrateEmitterToPending(emitter, Math.min(emitter.paidUntilTick, gameTick), true, true);
        discardRouteScratchEnergy(emitter);
        removeEmitterEntry(emitter);
    }

    private void removeEmitterEntry(ActiveEmitter emitter) {
        recordThrottledSpill(emitter.radiantCutJ);
        emitter.radiantCutJ = 0.0D;
        emitters.remove(emitter.sourceKey);
        radiantSurfaceCache.removeSource(emitter.sourceKey);
        seedRevision++;
        ArrayList<ActiveEmitter> sectionList = emittersBySection.get(emitter.sectionKey);
        if (sectionList != null) {
            sectionList.remove(emitter);
            if (sectionList.isEmpty()) {
                emittersBySection.remove(emitter.sectionKey);
            }
        }
        emitter.chunk.sources.remove(emitter);
        if (emitter.chunk.sources.isEmpty()) {
            emittersByChunk.remove(ChunkPos.asLong(emitter.sourceX >> 4, emitter.sourceZ >> 4));
        }
        if (emitter.profile.hasAirMixingOutlets()) {
            markMixingDirtyForEmitter(emitter);
            mixingRevision++;
        }
    }

    private void markMixingDirtyForEmitter(ActiveEmitter emitter) {
        if (!enableAirMixing || emitter.portRoutes == null) {
            return;
        }
        for (int r = 0; r < emitter.portRoutes.length; r++) {
            markMixingDirtyForRoute(emitter.portRoutes[r]);
        }
    }

    private void markMixingDirtyForRoute(PortRoute route) {
        if (!enableAirMixing || route.activeTier < 1 || route.activeTier > 3) {
            return;
        }
        for (int t = 0; t < route.activeCount; t++) {
            long pos = route.activePositions[t];
            int px = BlockPos.getX(pos);
            int py = BlockPos.getY(pos);
            int pz = BlockPos.getZ(pos);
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

    private void integrateEmitterToPending(ActiveEmitter emitter, long endTick, boolean bumpSeed, boolean discarding) {
        if (emitter.chunk.paused) return;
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
                PortRoute route = emitter.routeForPort(i);
                if (route == null) {
                    long pos = BlockPos.asLong(
                            emitter.targetX + port.offsetX(),
                            emitter.targetY + port.offsetY(),
                            emitter.targetZ + port.offsetZ());
                    addPending(pos, (byte) port.targetFace().ordinal(), -1, startTick, endTick, portJ, bumpSeed);
                } else if (route.pendingDirection > 0) {
                    if (discarding) {
                        recordThrottledSpill(portJ);
                    } else {
                        double holdCapJ = emitter.powerW * port.powerShare() * BLOCKED_HOLD_MAX_SECONDS;
                        double nextHeld = route.heldBlockedJ + portJ;
                        if (nextHeld > holdCapJ) {
                            recordThrottledSpill(nextHeld - holdCapJ);
                            nextHeld = holdCapJ;
                        }
                        if (route.heldBlockedJ == 0.0D) {
                            route.heldFromTick = startTick;
                        } else {
                            route.heldFromTick = Math.min(route.heldFromTick, startTick);
                        }
                        route.heldToTick = Math.max(route.heldToTick, endTick);
                        route.heldBlockedJ = nextHeld;
                    }
                } else if (route.activeTier >= 1 && route.activeTier <= 3 && route.activeCount > 0) {
                    distributeAirPortToPending(route, startTick, endTick, portJ, bumpSeed);
                } else if (route.activeTier == 4 && route.activeCount > 0) {
                    if (discarding) {
                        recordThrottledSpill(portJ);
                    } else {
                        accumulateTier4Energy(route, portJ, seconds);
                    }
                } else {
                    recordThrottledSpill(portJ);
                }
            } else if (port.kind() == MinecraftPhysicalSourceProfile.PortKind.SOURCE_MATERIAL) {
                int stateId = emitter.cachedSourceStateId;
                if (stateId < 0) {
                    stateId = currentBlockStateId(emitter.sourceX, emitter.sourceY, emitter.sourceZ);
                    emitter.cachedSourceStateId = stateId;
                }
                addPending(emitter.sourceKey, (byte) -1, stateId, startTick, endTick, portJ, bumpSeed);
            } else if (port.kind() == MinecraftPhysicalSourceProfile.PortKind.RADIATION_LOSS && !discarding) {
                double maxRadiantJ = emitter.profile.radiativePowerW(emitter.powerW) * MAX_RADIANT_CUT_SECONDS;
                if (maxRadiantJ > 0.0D) {
                    double total = emitter.radiantCutJ + portJ;
                    if (total > maxRadiantJ) recordThrottledSpill(total - maxRadiantJ);
                    emitter.radiantCutJ = Math.min(maxRadiantJ, total);
                }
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
        ChunkPendingBucket bucket = pendingByChunk.get(chunkKey);
        long recordKey = ChunkPendingBucket.recordKey(position, face, materialStateId);
        int existingIndex = bucket == null ? -1 : bucket.indexByKey.get(recordKey);
        if (existingIndex >= 0) {
            PendingRecord record = bucket.records.get(existingIndex);
            record.joules += joules;
            record.fromTick = Math.min(record.fromTick, fromTick);
            record.toTick = Math.max(record.toTick, toTick);
            if (Math.abs(record.joules) < 1e-12D) {
                bucket.removeAt(existingIndex);
                if (bucket.isEmpty()) {
                    pendingByChunk.remove(chunkKey);
                }
                if (record.seeded) {
                    seedRevision++;
                }
            } else {
                boolean nowEligible = Math.abs(record.joules) >= 1.0D;
                if (bumpSeed) {
                    if (record.seeded != nowEligible) {
                        record.seeded = nowEligible;
                        seedRevision++;
                    }
                } else if (record.seeded && !nowEligible) {
                    record.seeded = false;
                    seedRevision++;
                }
            }
            return;
        }
        if (bucket != null && bucket.size() >= MAX_PENDING_PER_CHUNK) {
            pendingCapWarnedCount++;
            if (pendingCapWarnedCount <= 4L || (pendingCapWarnedCount & 255L) == 0L) {
                com.teammoeg.frostedheart.FHMain.LOGGER.warn(
                        "Thermal pending heat record cap ({}) reached for chunk ({}, {}); dropped {} J (total={})",
                        MAX_PENDING_PER_CHUNK, ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey),
                        joules, pendingCapWarnedCount);
            }
            return;
        }
        if (bucket == null) {
            bucket = new ChunkPendingBucket();
            pendingByChunk.put(chunkKey, bucket);
        }
        int addedIndex = bucket.records.size();
        boolean initiallySeeded = bumpSeed && Math.abs(joules) >= 1.0D;
        bucket.records.add(new PendingRecord(position, face, materialStateId, fromTick, toTick, joules, initiallySeeded));
        bucket.indexByKey.put(recordKey, addedIndex);
        if (initiallySeeded) {
            seedRevision++;
        }
    }

    private void onCutCommitted(CutStep step) {
        for (int i = 0; i < step.size(); i++) {
            if (!step.deferrable(i)) {
                continue;
            }
            double deferred = step.deferred[i];
            if (deferred != 0.0D && Double.isFinite(deferred)) {
                long position = step.positions[i];
                int cx = BlockPos.getX(position) >> 4;
                int cz = BlockPos.getZ(position) >> 4;
                long chunkKey = ChunkPos.asLong(cx, cz);
                if (step.isChunkUnloaded(chunkKey) || level.getChunkSource().getChunkNow(cx, cz) == null) {
                    continue;
                }
                addPending(position, (byte) step.faces[i], step.materialStateIds[i],
                        step.fromTick, step.toTick, deferred);
            }
        }
    }

    private void onCutCancelled(CutStep step) {
        double stepSeconds = Math.max(SECONDS_PER_TICK, (step.toTick - step.fromTick) * SECONDS_PER_TICK);
        for (int i = 0; i < step.size(); i++) {
            double restored = step.joules[i] + step.pendingJoules[i];
            if (restored == 0.0D || !Double.isFinite(restored)) {
                continue;
            }
            long position = step.positions[i];
            int cx = BlockPos.getX(position) >> 4;
            int cz = BlockPos.getZ(position) >> 4;
            long chunkKey = ChunkPos.asLong(cx, cz);
            boolean chunkAvailable = !step.isChunkUnloaded(chunkKey)
                    && level.getChunkSource().getChunkNow(cx, cz) != null;
            if (!step.deferrable(i)) {
                PortRoute ownerRoute = step.tier4OwnerRoutes == null ? null : step.tier4OwnerRoutes[i];
                if (ownerRoute == null) {
                    recordThrottledSpill(restored);
                    continue;
                }
                ActiveEmitter activeOwner = emitters.get(ownerRoute.ownerSourceKey);
                if (!closed && chunkAvailable && activeOwner != null
                        && activeOwner.routeForPort(ownerRoute.portIndex) == ownerRoute) {
                    accumulateTier4Energy(ownerRoute, restored, stepSeconds);
                } else {
                    recordThrottledSpill(restored);
                }
                continue;
            }
            if (!chunkAvailable) {
                continue;
            }
            addPending(position, (byte) step.faces[i], step.materialStateIds[i],
                    step.fromTick, step.toTick, restored);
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
        cutChunkKeysScratch.clear();
        cutBucketsScratch.clear();
        tier4RoutesScratch.clear();
        tier4RemainingCapByPos.clear();
        tier4AllocatedByPos.clear();
        radiantEnergyByPosScratch.clear();
        radiantSurfaceCache.close();
        cachedRouteChunk = null;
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
        private final boolean[] deferrable;
        private final PortRoute[] tier4OwnerRoutes;
        private final double[] deferred;
        private final LongOpenHashSet chunkKeys;
        private LongOpenHashSet unloadedChunks;
        private boolean settled;

        CutStep(ThermalSourceRegistry owner, long sequence, long fromTick, long toTick,
                long[] positions, int[] materialGenerations, int[] faces, int[] materialStateIds,
                double[] joules, double[] pendingJoules, boolean[] deferrable, PortRoute[] tier4OwnerRoutes) {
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
            this.deferrable = deferrable;
            this.tier4OwnerRoutes = tier4OwnerRoutes;
            this.deferred = new double[positions.length];
            LongOpenHashSet keys = null;
            for (int i = 0; i < positions.length; i++) {
                if (deferrable == null || deferrable[i]) {
                    if (keys == null) {
                        keys = new LongOpenHashSet();
                    }
                    long pos = positions[i];
                    keys.add(ChunkPos.asLong(BlockPos.getX(pos) >> 4, BlockPos.getZ(pos) >> 4));
                }
            }
            this.chunkKeys = keys;
        }

        boolean hasChunk(long chunkKey) {
            return chunkKeys != null && chunkKeys.contains(chunkKey);
        }

        void forEachActiveChunk(LongConsumer consumer) {
            if (chunkKeys == null) {
                return;
            }
            var iterator = chunkKeys.iterator();
            while (iterator.hasNext()) {
                long chunkKey = iterator.nextLong();
                if (!isChunkUnloaded(chunkKey)) {
                    consumer.accept(chunkKey);
                }
            }
        }

        public void markChunkUnloaded(long chunkKey) {
            if (chunkKeys != null && chunkKeys.contains(chunkKey)) {
                if (unloadedChunks == null) {
                    unloadedChunks = new LongOpenHashSet(2);
                }
                unloadedChunks.add(chunkKey);
            }
        }

        boolean isChunkUnloaded(long chunkKey) {
            return unloadedChunks != null && unloadedChunks.contains(chunkKey);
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
        public boolean deferrable(int slot) {
            return deferrable == null || deferrable[slot];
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
