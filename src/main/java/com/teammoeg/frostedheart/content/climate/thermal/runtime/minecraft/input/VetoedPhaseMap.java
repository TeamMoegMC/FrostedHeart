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

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

/** Bounded main-thread table of vetoed phase requests with round-robin probing and O(section) invalidation. */
final class VetoedPhaseMap {
    static final int MAX_ENTRIES = 16_384;
    private static final int INITIAL_CAPACITY = 64;

    @FunctionalInterface
    interface EvictionConsumer {
        void accept(long worldPosition, int materialGeneration, byte branch);
    }

    private final Long2IntOpenHashMap slotByPosition = new Long2IntOpenHashMap();
    private final Long2ObjectOpenHashMap<LongOpenHashSet> positionsBySection = new Long2ObjectOpenHashMap<>();
    private final LongArrayList scratchPositions = new LongArrayList();

    private long[] worldPositions = new long[INITIAL_CAPACITY];
    private long[] sectionKeys = new long[INITIAL_CAPACITY];
    private int[] materialGenerations = new int[INITIAL_CAPACITY];
    private int[] profileIds = new int[INITIAL_CAPACITY];
    private int[] stateIds = new int[INITIAL_CAPACITY];
    private int[] targetStateIds = new int[INITIAL_CAPACITY];
    private byte[] branches = new byte[INITIAL_CAPACITY];
    private byte[] vetoReasons = new byte[INITIAL_CAPACITY];
    private long[] recordedCuts = new long[INITIAL_CAPACITY];
    private long[] lastProbedEpochs = new long[INITIAL_CAPACITY];

    private int size;
    private int probeCursor;

    VetoedPhaseMap() {
        slotByPosition.defaultReturnValue(-1);
    }

    int size() {
        return size;
    }

    boolean isEmpty() {
        return size == 0;
    }

    int findSlot(long worldPosition) {
        return slotByPosition.get(worldPosition);
    }

    long worldPosition(int slot) {
        return worldPositions[slot];
    }

    long sectionKey(int slot) {
        return sectionKeys[slot];
    }

    int materialGeneration(int slot) {
        return materialGenerations[slot];
    }

    int profileId(int slot) {
        return profileIds[slot];
    }

    int stateId(int slot) {
        return stateIds[slot];
    }

    int targetStateId(int slot) {
        return targetStateIds[slot];
    }

    byte branch(int slot) {
        return branches[slot];
    }

    byte vetoReason(int slot) {
        return vetoReasons[slot];
    }

    long recordedCut(int slot) {
        return recordedCuts[slot];
    }

    long lastProbedEpoch(int slot) {
        return lastProbedEpochs[slot];
    }

    void markProbed(int slot, byte reason, long cutNumber, long vetoEpoch) {
        vetoReasons[slot] = reason;
        recordedCuts[slot] = cutNumber;
        lastProbedEpochs[slot] = vetoEpoch;
    }

    int currentProbeSlot() {
        if (size == 0) {
            probeCursor = 0;
            return -1;
        }
        if (probeCursor >= size) {
            probeCursor = 0;
        }
        return probeCursor;
    }

    void advanceProbeCursor() {
        if (size == 0) {
            probeCursor = 0;
            return;
        }
        probeCursor++;
        if (probeCursor >= size) {
            probeCursor = 0;
        }
    }

    void put(
            long worldPosition,
            long sectionKey,
            int materialGeneration,
            int profileId,
            int stateId,
            int targetStateId,
            byte branch,
            byte vetoReason,
            long cutNumber,
            long vetoEpoch,
            EvictionConsumer onEvict) {
        int existing = slotByPosition.get(worldPosition);
        if (existing >= 0) {
            if (sectionKeys[existing] != sectionKey) {
                removeFromSectionIndex(sectionKeys[existing], worldPosition);
                addToSectionIndex(sectionKey, worldPosition);
                sectionKeys[existing] = sectionKey;
            }
            materialGenerations[existing] = materialGeneration;
            profileIds[existing] = profileId;
            stateIds[existing] = stateId;
            targetStateIds[existing] = targetStateId;
            branches[existing] = branch;
            vetoReasons[existing] = vetoReason;
            recordedCuts[existing] = cutNumber;
            lastProbedEpochs[existing] = vetoEpoch;
            return;
        }
        if (size >= MAX_ENTRIES) {
            int victim = probeCursor < size ? probeCursor : 0;
            long evictedPos = worldPositions[victim];
            int evictedGen = materialGenerations[victim];
            byte evictedBranch = branches[victim];
            removeSlot(victim);
            advanceProbeCursor();
            if (onEvict != null) {
                onEvict.accept(evictedPos, evictedGen, evictedBranch);
            }
        }
        if (size == worldPositions.length) {
            grow();
        }
        int slot = size++;
        worldPositions[slot] = worldPosition;
        sectionKeys[slot] = sectionKey;
        materialGenerations[slot] = materialGeneration;
        profileIds[slot] = profileId;
        stateIds[slot] = stateId;
        targetStateIds[slot] = targetStateId;
        branches[slot] = branch;
        vetoReasons[slot] = vetoReason;
        recordedCuts[slot] = cutNumber;
        lastProbedEpochs[slot] = vetoEpoch;
        slotByPosition.put(worldPosition, slot);
        addToSectionIndex(sectionKey, worldPosition);
    }

    boolean removePosition(long worldPosition) {
        int slot = slotByPosition.get(worldPosition);
        if (slot < 0) {
            return false;
        }
        removeSlot(slot);
        return true;
    }

    boolean removeIfMatches(long worldPosition, int materialGeneration, byte branch) {
        int slot = slotByPosition.get(worldPosition);
        if (slot < 0 || materialGenerations[slot] != materialGeneration || branches[slot] != branch) {
            return false;
        }
        removeSlot(slot);
        return true;
    }

    void removeSlot(int slot) {
        if (slot < 0 || slot >= size) {
            return;
        }
        long removedPos = worldPositions[slot];
        long removedSec = sectionKeys[slot];
        slotByPosition.remove(removedPos);
        removeFromSectionIndex(removedSec, removedPos);
        int last = --size;
        if (slot != last) {
            long movedPos = worldPositions[last];
            worldPositions[slot] = movedPos;
            sectionKeys[slot] = sectionKeys[last];
            materialGenerations[slot] = materialGenerations[last];
            profileIds[slot] = profileIds[last];
            stateIds[slot] = stateIds[last];
            targetStateIds[slot] = targetStateIds[last];
            branches[slot] = branches[last];
            vetoReasons[slot] = vetoReasons[last];
            recordedCuts[slot] = recordedCuts[last];
            lastProbedEpochs[slot] = lastProbedEpochs[last];
            slotByPosition.put(movedPos, slot);
        }
        if (size == 0) {
            probeCursor = 0;
        } else if (probeCursor >= size) {
            probeCursor = 0;
        }
    }

    void removeSection(long sectionKey) {
        LongOpenHashSet entries = positionsBySection.remove(sectionKey);
        if (entries == null || entries.isEmpty()) {
            return;
        }
        scratchPositions.clear();
        var it = entries.iterator();
        while (it.hasNext()) {
            scratchPositions.add(it.nextLong());
        }
        for (int i = 0; i < scratchPositions.size(); i++) {
            int slot = slotByPosition.get(scratchPositions.getLong(i));
            if (slot >= 0) {
                removeSlotNoSectionIndex(slot);
            }
        }
        scratchPositions.clear();
    }

    void removeBricks(long sectionKey, long droppedBricksMask) {
        if (droppedBricksMask == 0L) {
            return;
        }
        LongOpenHashSet entries = positionsBySection.get(sectionKey);
        if (entries == null || entries.isEmpty()) {
            return;
        }
        scratchPositions.clear();
        var it = entries.iterator();
        while (it.hasNext()) {
            long pos = it.nextLong();
            int bx = (BlockPos.getX(pos) & 15) >>> 2;
            int bz = (BlockPos.getZ(pos) & 15) >>> 2;
            int by = (BlockPos.getY(pos) & 15) >>> 2;
            int brick = bx | (bz << 2) | (by << 4);
            if ((droppedBricksMask & (1L << brick)) != 0L) {
                scratchPositions.add(pos);
            }
        }
        for (int i = 0; i < scratchPositions.size(); i++) {
            removePosition(scratchPositions.getLong(i));
        }
        scratchPositions.clear();
    }

    void removeChunk(int chunkX, int chunkZ, int minSectionY, int sectionCount) {
        for (int i = 0; i < sectionCount; i++) {
            removeSection(SectionPos.asLong(chunkX, minSectionY + i, chunkZ));
        }
    }

    void clear() {
        slotByPosition.clear();
        positionsBySection.clear();
        scratchPositions.clear();
        size = 0;
        probeCursor = 0;
    }

    private void removeSlotNoSectionIndex(int slot) {
        long removedPos = worldPositions[slot];
        slotByPosition.remove(removedPos);
        int last = --size;
        if (slot != last) {
            long movedPos = worldPositions[last];
            worldPositions[slot] = movedPos;
            sectionKeys[slot] = sectionKeys[last];
            materialGenerations[slot] = materialGenerations[last];
            profileIds[slot] = profileIds[last];
            stateIds[slot] = stateIds[last];
            targetStateIds[slot] = targetStateIds[last];
            branches[slot] = branches[last];
            vetoReasons[slot] = vetoReasons[last];
            recordedCuts[slot] = recordedCuts[last];
            lastProbedEpochs[slot] = lastProbedEpochs[last];
            slotByPosition.put(movedPos, slot);
        }
        if (size == 0) {
            probeCursor = 0;
        } else if (probeCursor >= size) {
            probeCursor = 0;
        }
    }

    private void addToSectionIndex(long sectionKey, long worldPosition) {
        LongOpenHashSet set = positionsBySection.get(sectionKey);
        if (set == null) {
            set = new LongOpenHashSet(8);
            positionsBySection.put(sectionKey, set);
        }
        set.add(worldPosition);
    }

    private void removeFromSectionIndex(long sectionKey, long worldPosition) {
        LongOpenHashSet set = positionsBySection.get(sectionKey);
        if (set != null) {
            set.remove(worldPosition);
            if (set.isEmpty()) {
                positionsBySection.remove(sectionKey);
            }
        }
    }

    private void grow() {
        int nextCap = Math.min(MAX_ENTRIES, worldPositions.length * 2);
        worldPositions = Arrays.copyOf(worldPositions, nextCap);
        sectionKeys = Arrays.copyOf(sectionKeys, nextCap);
        materialGenerations = Arrays.copyOf(materialGenerations, nextCap);
        profileIds = Arrays.copyOf(profileIds, nextCap);
        stateIds = Arrays.copyOf(stateIds, nextCap);
        targetStateIds = Arrays.copyOf(targetStateIds, nextCap);
        branches = Arrays.copyOf(branches, nextCap);
        vetoReasons = Arrays.copyOf(vetoReasons, nextCap);
        recordedCuts = Arrays.copyOf(recordedCuts, nextCap);
        lastProbedEpochs = Arrays.copyOf(lastProbedEpochs, nextCap);
    }
}
