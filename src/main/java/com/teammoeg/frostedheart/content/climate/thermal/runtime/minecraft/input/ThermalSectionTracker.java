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

import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import it.unimi.dsi.fastutil.ints.Int2ByteOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Lightweight attachment on a loaded chunk section for mutation tracking and ownership checks. */
public final class ThermalSectionTracker {
    private final MinecraftThermalInput input;
    private final long sectionKey;
    private final LevelChunk chunk;
    private final LevelChunkSection section;
    private volatile boolean valid = true;
    private volatile boolean fullResyncRequested;
    private long residentBricks;
    private long geometryRevision;
    private Int2IntOpenHashMap pendingSignatures;
    private Int2ByteOpenHashMap pendingCauses;

    public ThermalSectionTracker(
            MinecraftThermalInput input,
            long sectionKey,
            LevelChunk chunk,
            LevelChunkSection section) {
        this.input = input;
        this.sectionKey = sectionKey;
        this.chunk = chunk;
        this.section = section;
    }

    public MinecraftThermalInput input() {
        return input;
    }

    public long sectionKey() {
        return sectionKey;
    }

    public LevelChunk chunk() {
        return chunk;
    }

    public LevelChunkSection section() {
        return section;
    }

    public boolean isValid() {
        return valid;
    }

    public void invalidate() {
        valid = false;
        residentBricks = 0L;
        pendingSignatures = null;
        pendingCauses = null;
    }

    public long residentBricks() {
        return residentBricks;
    }

    public void setResidentBricks(long bricks) {
        residentBricks = bricks;
    }

    public boolean ownsMaterialPosition(int localBlock) {
        if (!valid || residentBricks == 0L) {
            return false;
        }
        int brick = (localBlock & 15) >>> 2
                | ((localBlock >>> 4 & 15) >>> 2) << 2
                | ((localBlock >>> 8) >>> 2) << 4;
        return (residentBricks & (1L << brick)) != 0L;
    }

    public long geometryRevision() {
        return geometryRevision;
    }

    public boolean isFullResyncRequested() {
        return fullResyncRequested;
    }

    public void requestFullResync() {
        fullResyncRequested = true;
        geometryRevision++;
    }

    public void clearFullResync() {
        fullResyncRequested = false;
    }

    public void recordCellEdit(int localBlock, int newSignature, byte cause) {
        if (!valid) {
            return;
        }
        geometryRevision++;
        if (pendingSignatures == null) {
            pendingSignatures = new Int2IntOpenHashMap(8);
            pendingSignatures.defaultReturnValue(-1);
        }
        pendingSignatures.put(localBlock, newSignature);
        if (cause != 0) {
            if (pendingCauses == null) {
                pendingCauses = new Int2ByteOpenHashMap(4);
            }
            byte existing = pendingCauses.get(localBlock);
            if (cause == MaterialSectionState.CAUSE_REPLACE
                    || (existing != MaterialSectionState.CAUSE_REPLACE && cause > existing)) {
                pendingCauses.put(localBlock, cause);
            }
        }
    }

    public boolean hasPendingEdits() {
        return fullResyncRequested || (pendingSignatures != null && !pendingSignatures.isEmpty());
    }

    public boolean hasPendingEditAt(int localBlock) {
        return fullResyncRequested || (pendingSignatures != null && pendingSignatures.containsKey(localBlock));
    }

    public Int2IntOpenHashMap pendingSignatures() {
        return pendingSignatures;
    }

    public byte pendingCauseAt(int localBlock) {
        return pendingCauses == null ? 0 : pendingCauses.get(localBlock);
    }

    public void clearPendingEdits() {
        fullResyncRequested = false;
        if (pendingSignatures != null) {
            pendingSignatures.clear();
        }
        if (pendingCauses != null) {
            pendingCauses.clear();
        }
    }
}
