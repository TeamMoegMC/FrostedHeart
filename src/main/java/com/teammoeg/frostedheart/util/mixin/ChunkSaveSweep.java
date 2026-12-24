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

package com.teammoeg.frostedheart.util.mixin;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.NoSuchElementException;
import net.minecraft.server.level.ChunkHolder;

/** Reusable iterator over one slice of the loaded chunks. Consecutive sweeps cover every chunk once per cycle. */
public final class ChunkSaveSweep implements ObjectIterator<ChunkHolder> {
    public static final int SWEEPS_PER_CYCLE = 20;

    private ObjectIterator<Long2ObjectMap.Entry<ChunkHolder>> entries;
    private ChunkHolder next;
    private int slice;

    public ChunkSaveSweep begin(Long2ObjectLinkedOpenHashMap<ChunkHolder> chunks) {
        slice = (slice + 1) % SWEEPS_PER_CYCLE;
        entries = chunks.long2ObjectEntrySet().fastIterator();
        advance();
        return this;
    }

    private void advance() {
        next = null;
        while (next == null && entries.hasNext()) {
            Long2ObjectMap.Entry<ChunkHolder> entry = entries.next();
            if (Math.floorMod(HashCommon.mix(entry.getLongKey()), SWEEPS_PER_CYCLE) == slice) {
                next = entry.getValue();
            }
        }
    }

    @Override
    public boolean hasNext() {
        return next != null;
    }

    @Override
    public ChunkHolder next() {
        if (next == null) {
            throw new NoSuchElementException();
        }
        ChunkHolder result = next;
        advance();
        return result;
    }
}
