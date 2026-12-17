package com.teammoeg.frostedresearch.knowledge.experiment;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Derived position index for notebook experiments. Entries can share a position,
 * each with its own run and role. The immutable lookup result can safely be
 * iterated while a block removal invalidates registrations.
 */
final class FieldDevices<T> {
    record Entry<T>(T experiment, String role) {}
    private final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<List<Entry<T>>>> levels = new HashMap<>();

    List<Entry<T>> at(ResourceKey<Level> level, BlockPos pos) {
        var index = levels.get(level);
        return index == null ? List.of() : index.getOrDefault(pos.asLong(), List.of());
    }

    void add(ResourceKey<Level> level, BlockPos pos, T experiment, String role) {
        var index = levels.computeIfAbsent(level, ignored -> new Long2ObjectOpenHashMap<>());
        var entry = new Entry<>(experiment, role);
        index.merge(pos.asLong(), List.of(entry), (previous, added) -> previous.contains(entry) ? previous
                : java.util.stream.Stream.concat(previous.stream(), added.stream()).toList());
    }

    void remove(ResourceKey<Level> level, BlockPos pos, T experiment) {
        var index = levels.get(level);
        if (index == null) return;
        var remaining = at(level, pos).stream().filter(e -> e.experiment != experiment).toList();
        if (remaining.isEmpty()) index.remove(pos.asLong());
        else index.put(pos.asLong(), remaining);
        if (index.isEmpty()) levels.remove(level);
    }

    void clear() { levels.clear(); }
}
