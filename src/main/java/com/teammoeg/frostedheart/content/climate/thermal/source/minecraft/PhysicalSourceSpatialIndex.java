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
package com.teammoeg.frostedheart.content.climate.thermal.source.minecraft;

import com.teammoeg.frostedheart.content.climate.thermal.radiation.RadiationService;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.DimensionInputAccumulator;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftPageManager;
import com.teammoeg.frostedheart.content.climate.thermal.source.EmissionPort;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile.Port;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile.PortKind;
import com.teammoeg.frostedheart.content.climate.thermal.source.ThermalSourceMode;
import com.teammoeg.frostedheart.content.climate.thermal.source.SpatialSourceTimeline;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

import java.util.Arrays;
import java.util.Objects;
import java.util.Iterator;

/**
 * 主线程物理热源的 SoA 存储与 section-local 反向索引。
 *
 * <p>它读取已加载的 BlockEntity/BlockState，将 source 变化编码进下一份
 * input batch；目标 arena slot 只由 worker 侧
 * {@link WorkerPhysicalSourceBindings} 解析。</p>
 */
public final class PhysicalSourceSpatialIndex
        implements AutoCloseable, RadiationService.SourceIndex {
    private static final int NO_SLOT = -1;
    /** Maximum distinct thermal-port target Bricks retained by one source. */
    private static final int MAX_TARGET_BRICKS = 4;
    private static final byte PRESENT = 1;
    private static final byte REGISTERED = 1 << 1;
    private static final byte REGISTRATION_STALE = 1 << 2;
    private static final byte DESIRED_ENABLED = 1 << 3;
    private static final byte OFFERED_ENABLED = 1 << 4;
    private static final byte TARGETS_CHANGED = 1 << 5;
    private static final byte DIRTY_QUEUED = 1 << 6;
    private static final byte STATE_RECHECK = (byte) (1 << 7);
    private static final byte CAMPFIRE_PROFILE_ID =
            (byte) MinecraftPhysicalSourceProfile.CAMPFIRE.profileId();
    private static final byte GENERATOR_PROFILE_ID =
            (byte) MinecraftPhysicalSourceProfile.GENERATOR.profileId();
    private static final byte GENERATOR_T2_PROFILE_ID =
            (byte) MinecraftPhysicalSourceProfile.GENERATOR_T2.profileId();

    private DimensionInputAccumulator accumulator;
    private final ServerLevel level;
    private final MinecraftPageManager pages;
    private final MinecraftPhysicalSourceProfile campfireProfile;
    private final Long2IntOpenHashMap slotsById = new Long2IntOpenHashMap();
    // Partition the origin index so player queries never scan non-radiating machines.
    private final Long2ObjectOpenHashMap<IntOpenHashSet> radiatingByOriginSection =
            new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<IntOpenHashSet> nonRadiatingByOriginSection =
            new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<IntOpenHashSet> sourcesByOriginChunk =
            new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<IntOpenHashSet> sourcesByTargetSection =
            new Long2ObjectOpenHashMap<>();
    // Only paid burners live here, oldest payment first; a paused but still loaded chunk cannot emit forever.
    private final Long2LongLinkedOpenHashMap paidStoves = new Long2LongLinkedOpenHashMap();
    private final IntArrayList dirtyOrder = new IntArrayList();
    private final int maximumSources;

    private long[] sourceIds;
    private int[] lifecycleGenerations;
    private int[] anchorX;
    private int[] anchorY;
    private int[] anchorZ;
    private byte[] profileIds;
    private long[] radiationRevisions;
    private double[] desiredPowerW;
    private double[] offeredPowerW;
    private byte[] sourceFlags;
    private int[] nextFree;
    private byte[] targetCount;
    private long[] targetSections;
    private byte[] targetBricks;
    private SpatialSourceTimeline.Registration[] registrations;
    private int highWaterMark;
    private int freeHead = NO_SLOT;
    private int nextLifecycleGeneration;
    private long nextRadiationRevision;
    private boolean closed;

    public PhysicalSourceSpatialIndex(
            ServerLevel level,
            DimensionInputAccumulator accumulator,
            MinecraftPageManager pages,
            MinecraftPhysicalSourceProfile campfireProfile,
            int initialCapacity,
            int maximumSources
    ) {
        if (initialCapacity < 0 || maximumSources <= 0
                || initialCapacity > maximumSources) {
            throw new IllegalArgumentException(
                    "source index capacity is negative");
        }
        this.level = level;
        this.accumulator = accumulator;
        this.pages = pages;
        this.campfireProfile = Objects.requireNonNull(
                campfireProfile, "campfireProfile");
        if (campfireProfile.profileId()
                != Byte.toUnsignedInt(CAMPFIRE_PROFILE_ID)) {
            throw new IllegalArgumentException(
                    "configured campfire profile has the wrong identity");
        }
        this.maximumSources = maximumSources;
        slotsById.defaultReturnValue(NO_SLOT);
        allocate(Math.max(1, initialCapacity));
    }

    public boolean observeMachine(
            BlockPos source,
            BlockPos anchor,
            MinecraftPhysicalSourceProfile profile,
            double level,
            boolean active
    ) {
        return observe(
                source.getX(), source.getY(), source.getZ(),
                anchor.getX(), anchor.getY(), anchor.getZ(),
                profile,
                profile.powerForLevel(level),
                active);
    }

    /** Returns true for a burn interval accepted by the producer. Zero output ends renewal. */
    public boolean observeStoveOutput(
            BlockPos source, MinecraftPhysicalSourceProfile profile, double outputW, long tick
    ) {
        long id = source.asLong();
        if (!(outputW > 0.0D)) {
            // An interaction can follow this tick's debit. The complete paid [tick,tick+1) still
            // belongs to the original emitter; a cold stove need not tick once more to deliver it.
            long lastPaid = paidStoves.getOrDefault(id, Long.MIN_VALUE);
            if (lastPaid != Long.MIN_VALUE && lastPaid < tick) remove(source.getX(), source.getY(), source.getZ());
            return false;
        }
        int x = source.getX(), y = source.getY(), z = source.getZ();
        if (!observe(x, y, z, x, y, z, profile, outputW, true)) return false;
        int slot = slotsById.get(id);
        // Identical renewals do not send control messages. A failed offer must not be
        // retried by a later flush without the stove paying for that interval.
        if (!flag(slot, REGISTERED) || flag(slot, REGISTRATION_STALE) || offeredPowerW[slot] != outputW) {
            if (!offerPresent(slot, tick)) {
                remove(x, y, z);
                return false;
            }
        }
        paidStoves.putAndMoveToLast(id, tick);
        return true;
    }

    /** After block-entity ticking, expire only the unpaid prefix; never scan blocks, chunks or idle stoves. */
    public void expireUnpaidStoves(long tick) {
        while (!paidStoves.isEmpty()) {
            long id = paidStoves.firstLongKey();
            if (paidStoves.get(id) >= tick) break;
            paidStoves.removeFirstLong();
            int slot = slotsById.get(id);
            if (slot != NO_SLOT && MinecraftPhysicalSourceProfile.isPaidStoveProfile(profileIds[slot]))
                remove(BlockPos.getX(id), BlockPos.getY(id), BlockPos.getZ(id));
        }
    }

    public boolean resyncBlock(int x, int y, int z, BlockState state) {
        BlockStatePhysicalSource source = BlockStatePhysicalSource.forState(state);
        if (source != null && BlockStatePhysicalSource.isLit(state)) {
            MinecraftPhysicalSourceProfile profile = source.profile(campfireProfile);
            if (profile.ratedPowerW() > 0.0D) {
                return observe(x, y, z, x, y, z, profile, profile.ratedPowerW(), true);
            }
        }
        int slot = slotsById.get(BlockPos.asLong(x, y, z));
        if (slot != NO_SLOT && isLive(slot) && BlockStatePhysicalSource.managesProfile(profileIds[slot])) {
            remove(x, y, z);
        }
        return true;
    }

    /** A tentative lifecycle change only dirties an already owned source. */
    public void deferBlockSourceState(int x, int y, int z) {
        int slot = slotsById.get(BlockPos.asLong(x, y, z));
        if (slot != NO_SLOT && flag(slot, PRESENT) && BlockStatePhysicalSource.managesProfile(profileIds[slot])) {
            setFlag(slot, STATE_RECHECK, true);
            markDirty(slot);
        }
    }

    /** Structural dependency invalidation visits registered sources, never Section contents. */
    public void invalidateSection(long sectionKey) {
        invalidateOrigins(radiatingByOriginSection.get(sectionKey));
        invalidateOrigins(nonRadiatingByOriginSection.get(sectionKey));
    }

    private void invalidateOrigins(IntOpenHashSet indexed) {
        if (indexed != null) {
            for (int slot : indexed) {
                if (isLive(slot) && flag(slot, PRESENT)) {
                    setFlag(slot, TARGETS_CHANGED, true);
                    if (BlockStatePhysicalSource.managesProfile(profileIds[slot])) setFlag(slot, STATE_RECHECK, true);
                    markDirty(slot);
                }
            }
        }
    }

    /** Resolve captured changes after confirmation/rollback, before reads or source transport. */
    public void reconcileBlockSourceChanges() {
        if (level.captureBlockSnapshots) return;
        for (int index = 0; index < dirtyOrder.size(); index++) {
            int slot = dirtyOrder.getInt(index);
            if (!flag(slot, STATE_RECHECK)) continue;
            setFlag(slot, STATE_RECHECK, false);
            if (!flag(slot, PRESENT)) continue; // Explicit unload owns retirement.
            long position = sourceIds[slot];
            int x = BlockPos.getX(position), y = BlockPos.getY(position), z = BlockPos.getZ(position);
            LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) remove(x, y, z);
            else resyncBlock(x, y, z, chunk.getBlockState(BlockPos.of(position)));
        }
    }

    /** One bounded discovery pass; includes packed NBT as well as instantiated BEs. */
    public static final class DiscoveryCursor {
        public final LevelChunk chunk;
        private final Iterator<BlockPos> positions;
        private BlockPos pending;

        public DiscoveryCursor(LevelChunk chunk) {
            this.chunk = chunk;
            // Vanilla returns a detached union of live and packed BE keys. At most
            // eight such snapshots are held by the input, and one starts per tick.
            positions = chunk.getBlockEntitiesPos().iterator();
        }

        public boolean complete() { return pending == null && !positions.hasNext(); }
    }

    public int discoverChunk(DiscoveryCursor cursor, int maximumPositions) {
        int visited = 0;
        while (visited < maximumPositions && !cursor.complete()) {
            if (cursor.pending == null) cursor.pending = cursor.positions.next();
            BlockPos position = cursor.pending;
            visited++;
            if (!resyncBlock(position.getX(), position.getY(), position.getZ(), cursor.chunk.getBlockState(position))) break;
            cursor.pending = null;
        }
        return visited;
    }

    public boolean hasSourcesInChunk(long chunkKey) {
        var sources = sourcesByOriginChunk.get(chunkKey);
        return sources != null && !sources.isEmpty();
    }

    public void beforeChunkUnload(LevelChunk chunk, long eventTick) {
        IntOpenHashSet indexed =
                sourcesByOriginChunk.get(chunk.getPos().toLong());
        if (indexed != null) {
            for (int slot : indexed) {
                if (isLive(slot)) {
                    setFlag(slot, PRESENT, false);
                    setFlag(slot, STATE_RECHECK, false);
                    markDirty(slot);
                }
            }
        }
        flush(eventTick);
    }

    public void replaceAccumulator(DimensionInputAccumulator next) {
        for (int slot = 0; slot < highWaterMark; slot++) releaseRegistration(slot);
        accumulator = next;
    }

    public void reseedAll(long eventTick) {
        for (int slot = 0; slot < highWaterMark; slot++) {
            if (isLive(slot) && flag(slot, PRESENT)) {
                setFlag(slot, REGISTERED, false);
                setFlag(slot, REGISTRATION_STALE, false);
                markDirty(slot);
            }
        }
        flush(eventTick);
    }

    /** Prepare new sources' page interest without registering power or changing event time. */
    public void prepareNewTargets() {
        requireOpen();
        for (int index = 0; index < dirtyOrder.size(); index++) {
            int slot = dirtyOrder.getInt(index);
            if (isLive(slot) && flag(slot, PRESENT) && !flag(slot, REGISTERED)
                    && flag(slot, TARGETS_CHANGED) && prepareRegistration(slot)) {
                refreshTargets(slot);
                sourceFlags[slot] &= ~TARGETS_CHANGED;
            }
        }
    }

    public void flush(long eventTick) {
        reconcileBlockSourceChanges();
        int dirtyCount = dirtyOrder.size();
        int deferred = 0;
        Arrays.sort(dirtyOrder.elements(), 0, dirtyCount);
        for (int dirtyIndex = 0; dirtyIndex < dirtyCount; dirtyIndex++) {
            int slot = dirtyOrder.getInt(dirtyIndex);
            sourceFlags[slot] &= ~DIRTY_QUEUED;
            if (!isLive(slot)) {
                continue;
            }
            if (flag(slot, STATE_RECHECK)) {
                // A save during capture must not discard the pending final-state read.
                setFlag(slot, DIRTY_QUEUED, true);
                dirtyOrder.set(deferred++, slot);
                continue;
            }
            if (!flag(slot, PRESENT)) {
                if (flag(slot, REGISTERED)) {
                    accumulator.unloadSource(
                            sourceIds[slot],
                            lifecycleGenerations[slot],
                            eventTick);
                }
                releaseTargets(slot);
                unlinkOrigin(slot);
                slotsById.remove(sourceIds[slot]);
                recycle(slot);
                continue;
            }
            if (!offerPresent(slot, eventTick) && !flag(slot, DIRTY_QUEUED)) {
                setFlag(slot, DIRTY_QUEUED, true);
                dirtyOrder.set(deferred++, slot);
            }
        }
        int added = dirtyOrder.size() - dirtyCount;
        System.arraycopy(dirtyOrder.elements(), dirtyCount, dirtyOrder.elements(), deferred, added);
        dirtyOrder.size(deferred + added);
    }

    /** Offers a single present source to the canonical producer; false leaves admission pending. */
    private boolean offerPresent(int slot, long eventTick) {
        if (flag(slot, REGISTRATION_STALE)
                && flag(slot, REGISTERED)) {
            accumulator.unloadSource(
                    sourceIds[slot],
                    lifecycleGenerations[slot],
                    eventTick);
            setFlag(slot, REGISTERED, false);
            setFlag(slot, REGISTRATION_STALE, false);
            lifecycleGenerations[slot] = nextGeneration();
        }
        if (!flag(slot, REGISTERED) && !prepareRegistration(slot)) return false;
        if (flag(slot, TARGETS_CHANGED)) {
            refreshTargets(slot);
            sourceFlags[slot] &= ~TARGETS_CHANGED;
        }
        if (!flag(slot, REGISTERED)) {
            MinecraftPhysicalSourceProfile profile = profile(slot);
            EmissionPort[] ports =
                    WorkerPhysicalSourceBindings.initialPorts(
                            sourceIds[slot], profile);
            boolean admitted = accumulator.registerSource(
                    sourceIds[slot],
                    lifecycleGenerations[slot],
                    ThermalSourceMode.POWER_SOURCE,
                    desiredPowerW[slot],
                    flag(slot, DESIRED_ENABLED),
                    eventTick,
                    anchorX[slot],
                    anchorY[slot],
                    anchorZ[slot],
                    profile.profileId(),
                    ports, registrations[slot]);
            registrations[slot] = null;
            if (!admitted) return false;
            setFlag(slot, REGISTERED, true);
            offeredPowerW[slot] = desiredPowerW[slot];
            setFlag(
                    slot, OFFERED_ENABLED,
                    flag(slot, DESIRED_ENABLED));
            return true;
        }
        if (Double.compare(
                offeredPowerW[slot], desiredPowerW[slot]) != 0) {
            accumulator.changeSourcePower(
                    sourceIds[slot], desiredPowerW[slot], eventTick);
            offeredPowerW[slot] = desiredPowerW[slot];
        }
        if (flag(slot, OFFERED_ENABLED)
                != flag(slot, DESIRED_ENABLED)) {
            accumulator.changeSourceEnabled(
                    sourceIds[slot],
                    flag(slot, DESIRED_ENABLED),
                    eventTick);
            setFlag(
                    slot, OFFERED_ENABLED,
                    flag(slot, DESIRED_ENABLED));
        }
        return true;
    }

    public boolean hasAvailableCapacity() {
        return freeHead != NO_SLOT || highWaterMark < maximumSources;
    }

    /** Read-only production observation of sources actually offered to the worker. */
    public int enabledSourceCount() {
        int count = 0;
        for (int slot = 0; slot < highWaterMark; slot++)
            if (flag(slot, PRESENT) && flag(slot, REGISTERED) && flag(slot, OFFERED_ENABLED)) count++;
        return count;
    }

    public BlockPos nearestEnabledGenerator(
            BlockPos position,
            double maximumDistanceSqr
    ) {
        int radius = (int) Math.ceil(
                Math.sqrt(maximumDistanceSqr) / 16.0D);
        int centerX = SectionPos.blockToSectionCoord(position.getX());
        int centerY = SectionPos.blockToSectionCoord(position.getY());
        int centerZ = SectionPos.blockToSectionCoord(position.getZ());
        int nearestSlot = NO_SLOT;
        double nearestDistance = maximumDistanceSqr;
        for (int y = centerY - radius; y <= centerY + radius; y++) {
            for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                for (int x = centerX - radius; x <= centerX + radius; x++) {
                    IntOpenHashSet indexed = radiatingByOriginSection.get(
                            SectionPos.asLong(x, y, z));
                    if (indexed == null) {
                        continue;
                    }
                    for (int slot : indexed) {
                        if (!isLive(slot) || !flag(slot, PRESENT)
                                || !flag(slot, DESIRED_ENABLED)
                                || desiredPowerW[slot] <= 0.0D
                                || profileIds[slot] != GENERATOR_PROFILE_ID
                                        && profileIds[slot] != GENERATOR_T2_PROFILE_ID) {
                            continue;
                        }
                        double dx = BlockPos.getX(sourceIds[slot]) - position.getX();
                        double dy = BlockPos.getY(sourceIds[slot]) - position.getY();
                        double dz = BlockPos.getZ(sourceIds[slot]) - position.getZ();
                        double distance = dx * dx + dy * dy + dz * dz;
                        if (distance <= nearestDistance) {
                            nearestDistance = distance;
                            nearestSlot = slot;
                        }
                    }
                }
            }
        }
        return nearestSlot < 0 ? null : BlockPos.of(sourceIds[nearestSlot]);
    }

    @Override
    public void visitSection(
            int sectionX,
            int sectionY,
            int sectionZ,
            RadiationService.SourceVisitor visitor
    ) {
        IntOpenHashSet indexed = radiatingByOriginSection.get(
                SectionPos.asLong(sectionX, sectionY, sectionZ));
        if (indexed == null) {
            return;
        }
        for (int slot : indexed) {
            if (!isLive(slot) || !flag(slot, PRESENT)
                    || !flag(slot, DESIRED_ENABLED)
                    || desiredPowerW[slot] <= 0.0D) {
                continue;
            }
            MinecraftPhysicalSourceProfile profile = profile(slot);
            double radiativePower = profile.radiativePowerW(
                    desiredPowerW[slot]);
            if (radiativePower <= 0.0D) {
                continue;
            }
            if (!visitor.visit(
                    sourceIds[slot],
                    radiationRevisions[slot],
                    BlockPos.getX(sourceIds[slot]) + profile.radiationOffsetX(),
                    BlockPos.getY(sourceIds[slot]) + profile.radiationOffsetY(),
                    BlockPos.getZ(sourceIds[slot]) + profile.radiationOffsetZ(),
                    radiativePower,
                    profile.radiationDirectionalUpperBound())) {
                return;
            }
        }
    }

    private boolean observe(
            int x,
            int y,
            int z,
            int targetX,
            int targetY,
            int targetZ,
            MinecraftPhysicalSourceProfile profile,
            double powerW,
            boolean enabled
    ) {
        requireOpen();
        if (!enabled || !(powerW > 0.0D)) {
            remove(x, y, z);
            return true;
        }
        long sourceId = BlockPos.asLong(x, y, z);
        int slot = slotsById.get(sourceId);
        boolean radiationChanged = false;
        if (slot == NO_SLOT) {
            if (freeHead == NO_SLOT && highWaterMark >= maximumSources) return false;
            var registration = accumulator.prepareSourceRegistration(profile.portCount());
            if (registration == null) return false;
            slot = allocateSlot();
            if (slot == NO_SLOT) {
                registration.close();
                return false;
            }
            registrations[slot] = registration;
            sourceIds[slot] = sourceId;
            lifecycleGenerations[slot] = nextGeneration();
            anchorX[slot] = targetX;
            anchorY[slot] = targetY;
            anchorZ[slot] = targetZ;
            profileIds[slot] = (byte) profile.profileId();
            setFlag(slot, PRESENT, true);
            sourceFlags[slot] |= TARGETS_CHANGED;
            slotsById.put(sourceId, slot);
            indexOrigin(slot);
            radiationChanged = true;
        } else if (profileIds[slot] != (byte) profile.profileId()
                || anchorX[slot] != targetX
                || anchorY[slot] != targetY
                || anchorZ[slot] != targetZ) {
            if (MinecraftPhysicalSourceProfile.isPaidStoveProfile(profileIds[slot]))
                paidStoves.remove(sourceIds[slot]);
            releaseRegistration(slot);
            releaseTargets(slot);
            var previousOrigins = originSectionIndex(profile(slot));
            var nextOrigins = originSectionIndex(profile);
            if (previousOrigins != nextOrigins) {
                long section = originSection(slot);
                removeIndex(previousOrigins, section, slot);
                nextOrigins.computeIfAbsent(section, ignored -> new IntOpenHashSet()).add(slot);
            }
            profileIds[slot] = (byte) profile.profileId();
            anchorX[slot] = targetX;
            anchorY[slot] = targetY;
            anchorZ[slot] = targetZ;
            setFlag(
                    slot, REGISTRATION_STALE,
                    flag(slot, REGISTERED));
            sourceFlags[slot] |= TARGETS_CHANGED;
            radiationChanged = true;
        }
        boolean changed = !flag(slot, PRESENT)
                || Double.compare(desiredPowerW[slot], powerW) != 0
                || flag(slot, DESIRED_ENABLED) != enabled;
        setFlag(slot, PRESENT, true);
        desiredPowerW[slot] = powerW;
        setFlag(slot, DESIRED_ENABLED, enabled);
        if (changed || radiationChanged) {
            radiationRevisions[slot] =
                    Math.incrementExact(nextRadiationRevision);
            nextRadiationRevision = radiationRevisions[slot];
        }
        if (changed || flag(slot, TARGETS_CHANGED)
                || flag(slot, REGISTRATION_STALE)) {
            markDirty(slot);
        }
        return true;
    }

    public void remove(int x, int y, int z) {
        requireOpen();
        int slot = slotsById.get(BlockPos.asLong(x, y, z));
        if (slot != NO_SLOT && flag(slot, PRESENT)) {
            if (MinecraftPhysicalSourceProfile.isPaidStoveProfile(profileIds[slot])) {
                paidStoves.remove(sourceIds[slot]);
                if (flag(slot, REGISTERED)) {
                    // Close the last paid interval now. Its J remain owned by the ordinary pending-heat
                    // ledger/checkpoint; the generic flush later recycles the index slot, not the J.
                    accumulator.unloadSource(sourceIds[slot], lifecycleGenerations[slot], level.getGameTime());
                    setFlag(slot, REGISTERED, false);
                    setFlag(slot, REGISTRATION_STALE, false);
                    lifecycleGenerations[slot] = nextGeneration();
                }
            }
            setFlag(slot, PRESENT, false);
            setFlag(slot, STATE_RECHECK, false);
            markDirty(slot);
        }
    }

    private void markDirty(int slot) {
        if (!flag(slot, DIRTY_QUEUED)) {
            sourceFlags[slot] |= DIRTY_QUEUED;
            dirtyOrder.add(slot);
        }
    }

    private boolean flag(int slot, byte mask) {
        return (sourceFlags[slot] & mask) != 0;
    }

    private void setFlag(int slot, byte mask, boolean value) {
        sourceFlags[slot] = (byte) (value ? sourceFlags[slot] | mask
                : sourceFlags[slot] & ~mask);
    }

    private void refreshTargets(int slot) {
        releaseTargets(slot);
        MinecraftPhysicalSourceProfile profile = profile(slot);
        int write = 0;
        for (int index = 0; index < profile.portCount(); index++) {
            Port port = profile.port(index);
            if (port.kind() == PortKind.RADIATION_LOSS || port.powerShare() <= 0.0D) {
                continue;
            }
            int targetX = anchorX[slot] + port.offsetX();
            int targetY = anchorY[slot] + port.offsetY();
            int targetZ = anchorZ[slot] + port.offsetZ();
            write = retainTargetBrick(slot, write, targetX, targetY, targetZ);

        }
        targetCount[slot] = (byte) write;
    }

    /** Retain each directly supplied Brick once across all thermal ports. */
    private int retainTargetBrick(int slot, int count, int x, int y, int z) {
        if (level.isOutsideBuildHeight(y)) return count;
        long sectionKey = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
        int brick = (x & 15) >>> 2 | (z & 12) | (y & 12) << 2;
        int first = slot * MAX_TARGET_BRICKS;
        for (int index = first; index < first + count; index++) {
            if (targetSections[index] == sectionKey && targetBricks[index] == brick) return count;
        }
        targetSections[first + count] = sectionKey;
        targetBricks[first + count] = (byte) brick;
        pages.updateSourceBrick(sectionKey, brick, true);
        sourcesByTargetSection.computeIfAbsent(sectionKey, ignored -> new IntOpenHashSet()).add(slot);
        return count + 1;
    }

    private void releaseTargets(int slot) {
        int first = slot * MAX_TARGET_BRICKS;
        for (int index = 0;
             index < Byte.toUnsignedInt(targetCount[slot]);
             index++) {
            long sectionKey = targetSections[first + index];
            pages.updateSourceBrick(
                    sectionKey,
                    Byte.toUnsignedInt(targetBricks[first + index]),
                    false);
            IntOpenHashSet indexed = sourcesByTargetSection.get(sectionKey);
            if (indexed != null) {
                indexed.remove(slot);
                if (indexed.isEmpty()) {
                    sourcesByTargetSection.remove(sectionKey);
                }
            }
        }
        Arrays.fill(targetSections, first, first + targetCount[slot], 0L);
        Arrays.fill(targetBricks, first, first + targetCount[slot], (byte) 0);
        targetCount[slot] = 0;
    }

    private void indexOrigin(int slot) {
        long section = originSection(slot);
        originSectionIndex(profile(slot)).computeIfAbsent(
                section,
                ignored -> new IntOpenHashSet()).add(slot);
        sourcesByOriginChunk.computeIfAbsent(
                originChunk(slot),
                ignored -> new IntOpenHashSet()).add(slot);
        // Raw container replacement must invalidate a newly registered source
        // even before its first target geometry has been captured.
        pages.loadedSectionOrAttach(section);
    }

    private Long2ObjectOpenHashMap<IntOpenHashSet> originSectionIndex(MinecraftPhysicalSourceProfile profile) {
        return profile.radiativePowerW(1.0D) > 0.0D ? radiatingByOriginSection : nonRadiatingByOriginSection;
    }

    private void unlinkOrigin(int slot) {
        removeIndex(originSectionIndex(profile(slot)), originSection(slot), slot);
        removeIndex(sourcesByOriginChunk, originChunk(slot), slot);
    }

    private long originSection(int slot) {
        long sourceId = sourceIds[slot];
        return SectionPos.asLong(
                SectionPos.blockToSectionCoord(BlockPos.getX(sourceId)),
                SectionPos.blockToSectionCoord(BlockPos.getY(sourceId)),
                SectionPos.blockToSectionCoord(BlockPos.getZ(sourceId)));
    }

    private long originChunk(int slot) {
        long sourceId = sourceIds[slot];
        return ChunkPos.asLong(
                SectionPos.blockToSectionCoord(BlockPos.getX(sourceId)),
                SectionPos.blockToSectionCoord(BlockPos.getZ(sourceId)));
    }

    private static void removeIndex(
            Long2ObjectOpenHashMap<IntOpenHashSet> index,
            long key,
            int slot
    ) {
        IntOpenHashSet values = index.get(key);
        if (values == null) return;
        values.remove(slot);
        if (values.isEmpty()) index.remove(key);
    }

    private MinecraftPhysicalSourceProfile profile(int slot) {
        return profileIds[slot] == CAMPFIRE_PROFILE_ID
                ? campfireProfile
                : MinecraftPhysicalSourceProfile.byId(
                        Byte.toUnsignedInt(profileIds[slot]));
    }

    private int allocateSlot() {
        if (freeHead != NO_SLOT) {
            int slot = freeHead;
            freeHead = nextFree[slot];
            nextFree[slot] = NO_SLOT;
            return slot;
        }
        if (highWaterMark >= maximumSources) {
            return NO_SLOT;
        }
        ensureCapacity(highWaterMark + 1);
        return highWaterMark++;
    }

    private void recycle(int slot) {
        if (MinecraftPhysicalSourceProfile.isPaidStoveProfile(profileIds[slot]))
            paidStoves.remove(sourceIds[slot]);
        releaseRegistration(slot);
        sourceFlags[slot] = 0;
        sourceIds[slot] = 0L;
        lifecycleGenerations[slot] = 0;
        desiredPowerW[slot] = 0.0D;
        offeredPowerW[slot] = 0.0D;
        nextFree[slot] = freeHead;
        freeHead = slot;
    }

    private boolean isLive(int slot) {
        return slot >= 0 && slot < highWaterMark
                && lifecycleGenerations[slot] != 0;
    }

    private boolean prepareRegistration(int slot) {
        if (registrations[slot] == null)
            registrations[slot] = accumulator.prepareSourceRegistration(profile(slot).portCount());
        return registrations[slot] != null;
    }

    private void releaseRegistration(int slot) {
        if (registrations[slot] != null) {
            registrations[slot].close(); registrations[slot] = null;
        }
    }

    private int nextGeneration() {
        return nextLifecycleGeneration = Math.incrementExact(
                nextLifecycleGeneration);
    }

    private void allocate(int capacity) {
        sourceIds = new long[capacity];
        lifecycleGenerations = new int[capacity];
        anchorX = new int[capacity];
        anchorY = new int[capacity];
        anchorZ = new int[capacity];
        profileIds = new byte[capacity];
        radiationRevisions = new long[capacity];
        desiredPowerW = new double[capacity];
        offeredPowerW = new double[capacity];
        sourceFlags = new byte[capacity];
        nextFree = new int[capacity];
        targetCount = new byte[capacity];
        targetSections = new long[capacity * MAX_TARGET_BRICKS];
        targetBricks = new byte[capacity * MAX_TARGET_BRICKS];
        registrations = new SpatialSourceTimeline.Registration[capacity];
        Arrays.fill(nextFree, NO_SLOT);
    }

    private void ensureCapacity(int required) {
        if (required <= sourceIds.length) {
            return;
        }
        int old = sourceIds.length;
        int capacity = Math.min(
                maximumSources,
                Math.max(required, old + Math.max(8, old >>> 1)));
        sourceIds = Arrays.copyOf(sourceIds, capacity);
        lifecycleGenerations = Arrays.copyOf(
                lifecycleGenerations, capacity);
        anchorX = Arrays.copyOf(anchorX, capacity);
        anchorY = Arrays.copyOf(anchorY, capacity);
        anchorZ = Arrays.copyOf(anchorZ, capacity);
        profileIds = Arrays.copyOf(profileIds, capacity);
        radiationRevisions = Arrays.copyOf(
                radiationRevisions, capacity);
        desiredPowerW = Arrays.copyOf(desiredPowerW, capacity);
        offeredPowerW = Arrays.copyOf(offeredPowerW, capacity);
        sourceFlags = Arrays.copyOf(sourceFlags, capacity);
        nextFree = Arrays.copyOf(nextFree, capacity);
        Arrays.fill(nextFree, old, capacity, NO_SLOT);
        targetCount = Arrays.copyOf(targetCount, capacity);
        targetSections = Arrays.copyOf(
                targetSections, capacity * MAX_TARGET_BRICKS);
        targetBricks = Arrays.copyOf(
                targetBricks, capacity * MAX_TARGET_BRICKS);
        registrations = Arrays.copyOf(registrations, capacity);
    }

    private void requireOpen() {
        if (closed) throw new IllegalStateException(
                "physical source index is closed");
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        for (int slot = 0; slot < highWaterMark; slot++) {
            releaseRegistration(slot);
            if (isLive(slot)) {
                releaseTargets(slot);
            }
        }
        slotsById.clear();
        paidStoves.clear();
        radiatingByOriginSection.clear();
        nonRadiatingByOriginSection.clear();
        sourcesByOriginChunk.clear();
        sourcesByTargetSection.clear();
        dirtyOrder.clear();
    }
}
