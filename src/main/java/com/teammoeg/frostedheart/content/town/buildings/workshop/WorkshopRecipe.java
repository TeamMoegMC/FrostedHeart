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
import java.util.ArrayList;
import java.util.List;
import com.teammoeg.frostedheart.content.town.pattern.PatternData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** Per-installed-pattern limits and accumulated logical work, persisted with the pattern identity. */
public final class WorkshopRecipe {
    public final PatternData.Recorded pattern;
    private final ItemStack source;
    // Keep the original nine slots for shaped recipes and existing saves.
    public record StackGroup(List<Integer> slots, ItemStack total) {
        public int first() { return slots.get(0); }
    }

    public static List<StackGroup> ingredients(PatternData.Recorded pattern) {
        return groupStacks(pattern.inputs());
    }

    public static List<StackGroup> products(PatternData.Recorded pattern) {
        return groupStacks(pattern.outputs().stream()
                .map(stack -> new PatternData.Input(stack, java.util.Optional.empty())).toList());
    }

    private static List<StackGroup> groupStacks(List<PatternData.Input> stacks) {
        List<StackGroup> groups = new ArrayList<>();
        for (int i = 0; i < stacks.size(); i++) {
            var input = stacks.get(i);
            if (input.stack().isEmpty()) continue;
            StackGroup match = null;
            for (var group : groups) {
                var other = stacks.get(group.first());
                if (other.tag().equals(input.tag()) && (input.tag().isPresent()
                        || ItemStack.isSameItemSameTags(other.stack(), input.stack()))) {
                    match = group;
                    break;
                }
            }
            if (match == null) {
                match = new StackGroup(new ArrayList<>(), input.stack().copy());
                groups.add(match);
            } else match.total().grow(input.stack().getCount());
            match.slots().add(i);
        }
        return groups;
    }

    final List<StackGroup> ingredients, products;

    private void readMaximums(int[] saved) {
        copyLimits(saved, maximums);
        for (var group : products) {
            int cap = -1;
            for (int slot : group.slots()) {
                int value = maximums[slot];
                if (value >= 0 && (cap < 0 || value < cap)) cap = value;
            }
            for (int slot : group.slots()) maximums[slot] = cap;
        }
    }

    private void readMinimums(int[] saved) {
        copyLimits(saved, minimums);
        for (var group : ingredients) {
            int strictest = -1;
            for (int slot : group.slots()) strictest = Math.max(strictest, minimums[slot]);
            for (int slot : group.slots()) minimums[slot] = strictest;
        }
    }

    private final int[] minimums;
    private final int[] maximums;
    private boolean enabled;
    private long revision = java.util.concurrent.ThreadLocalRandom.current().nextLong();
    // One slot owns either a nine-cell input grid or completed outputs, never both.
    List<ItemStack> held = List.of();
    boolean completed;
    long progress;
    int threads;
    public enum State { OFF, WAITING, RUNNING, LIMIT, SHORTAGE, NO_WORKERS, FULL, BLOCKED }
    // Only the scheduler can report a pattern waiting for a production line.
    State state = State.OFF;
    public State state() { return enabled ? state : State.OFF; }
    WorkshopRecipe(ItemStack source, PatternData.Recorded pattern) {
        this.source = source; this.pattern = pattern;
        ingredients = ingredients(pattern);
        products = products(pattern);
        minimums = new int[pattern.inputs().size()]; maximums = new int[pattern.outputs().size()];
        Arrays.fill(minimums, -1); Arrays.fill(maximums, -1);
        CompoundTag settings = source.getTagElement("WorkshopSettings");
        if (settings != null) readSettings(settings);
    }
    public int minimum(int index) { return minimums[index]; }
    public int maximum(int index) { return maximums[index]; }
    public long progress() { return progress; }
    public int threads() { return threads; }
    public boolean runnable() { return enabled; }
    public long revision() { return revision; }

    /** Validate the entire draft before replacing any setting. */
    boolean confirm(int[] inputs, int[] outputs, boolean enable) {
        if (inputs.length != minimums.length || outputs.length != maximums.length
                || Arrays.stream(inputs).anyMatch(v -> v < -1) || Arrays.stream(outputs).anyMatch(v -> v < -1)) return false;
        readMinimums(inputs);
        readMaximums(outputs);
        enabled = enable;
        if (!enabled) {
            threads = 0;
            // A same-tick restart cannot reuse an allocation we just released.
            if (state == State.RUNNING) state = State.OFF;
        }
        revision++;
        source.getOrCreateTag().put("WorkshopSettings", settings());
        return true;
    }

    private CompoundTag settings() {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("Minimums", minimums.clone());
        tag.putIntArray("Maximums", maximums.clone());
        return tag;
    }

    public CompoundTag save() {
        CompoundTag tag = settings();
        tag.putBoolean("Enabled", enabled);
        tag.put("Pattern", source.save(new CompoundTag()));
        tag.putLong("Progress", progress);
        tag.putInt("Threads", threads);
        return tag;
    }

    /** Keep the physical batch in the block save, never on portable patterns or menu updates. */
    CompoundTag saveInstallation() {
        var tag = save();
        if (!held.isEmpty()) {
            var items = new net.minecraft.nbt.ListTag();
            for (var stack : held) items.add(stack.save(new CompoundTag()));
            tag.put("Batch", items);
            tag.putBoolean("Completed", completed);
        }
        return tag;
    }

    void load(CompoundTag tag) {
        if (!ItemStack.matches(source, ItemStack.of(tag.getCompound("Pattern")))) return;
        readSettings(tag);
        // Only a loaded installation can resume. Portable settings never start a machine.
        enabled = (!tag.contains("Confirmed") || tag.getBoolean("Confirmed"))
                && (!tag.contains("Enabled") || tag.getBoolean("Enabled"));
        source.getOrCreateTag().put("WorkshopSettings", settings());
        progress = Math.max(0, tag.getLong("Progress"));
        var items = tag.getList("Batch", net.minecraft.nbt.Tag.TAG_COMPOUND);
        if (!items.isEmpty()) {
            held = items.stream().map(item -> ItemStack.of((CompoundTag) item)).toList();
            completed = tag.getBoolean("Completed");
        }
    }

    private void readSettings(CompoundTag tag) {
        readMinimums(tag.getIntArray("Minimums"));
        readMaximums(tag.getIntArray("Maximums"));
    }
    private static void copyLimits(int[] saved, int[] target) {
        for (int i = 0; i < Math.min(saved.length, target.length); i++) target[i] = Math.max(-1, saved[i]);
    }
}
