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

package com.teammoeg.frostedheart.content.town.buildings.workshop;

import java.util.Arrays;
import com.teammoeg.frostedheart.content.town.pattern.PatternData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** Per-installed-pattern limits and accumulated logical work, persisted with the pattern identity. */
public final class WorkshopRecipe {
    public final PatternData.Recorded pattern;
    private final ItemStack source;
    private final int[] minimums;
    private final int[] maximums;
    long progress;
    int threads;
    WorkshopRecipe(ItemStack source, PatternData.Recorded pattern) {
        this.source = source.copy(); this.pattern = pattern;
        minimums = new int[pattern.inputs().size()]; maximums = new int[pattern.outputs().size()];
        Arrays.fill(minimums, -1); Arrays.fill(maximums, -1);
    }
    public int minimum(int index) { return minimums[index]; }
    public int maximum(int index) { return maximums[index]; }
    public long progress() { return progress; }
    public int threads() { return threads; }
    public boolean setLimit(boolean output, int index, int value) {
        int[] limits = output ? maximums : minimums;
        if (index < 0 || index >= limits.length || value < -1) return false;
        limits[index] = value; return true;
    }
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("Pattern", source.save(new CompoundTag()));
        tag.putIntArray("Minimums", minimums); tag.putIntArray("Maximums", maximums);
        tag.putLong("Progress", progress); tag.putInt("Threads", threads);
        return tag;
    }
    void load(CompoundTag tag) {
        if (!ItemStack.matches(source, ItemStack.of(tag.getCompound("Pattern")))) return;
        copyLimits(tag.getIntArray("Minimums"), minimums);
        copyLimits(tag.getIntArray("Maximums"), maximums);
        progress = Math.max(0, tag.getLong("Progress"));
    }
    private static void copyLimits(int[] saved, int[] target) {
        for (int i = 0; i < Math.min(saved.length, target.length); i++) target[i] = Math.max(-1, saved[i]);
    }
}
