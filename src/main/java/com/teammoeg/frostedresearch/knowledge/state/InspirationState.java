package com.teammoeg.frostedresearch.knowledge.state;

import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** Team-owned singleton materials and durable reservations; unresolved games refund after restart. */
public final class InspirationState {
    public record Reservation(Set<ResourceLocation> inputs, Optional<ResourceLocation> output) {
        public Reservation { inputs = Set.copyOf(inputs); }
    }
    private final Set<ResourceLocation> held = new LinkedHashSet<>();
    private final Map<UUID, Reservation> reserved = new LinkedHashMap<>();
    private final Map<ResourceLocation, Long> successes = new LinkedHashMap<>();
    private final Map<ResourceLocation, Long> times = new LinkedHashMap<>();

    public Set<ResourceLocation> held() { return Set.copyOf(held); }
    public Set<ResourceLocation> ids() {
        Set<ResourceLocation> ids = new LinkedHashSet<>(held);
        reserved.values().forEach(r -> { ids.addAll(r.inputs); r.output.ifPresent(ids::add); });
        return Set.copyOf(ids);
    }
    public boolean occupied(ResourceLocation id) {
        return held.contains(id) || reserved.values().stream().anyMatch(r -> r.inputs.contains(id) || r.output.filter(id::equals).isPresent());
    }
    public boolean available(ResourceLocation id, UUID attempt) {
        return held.contains(id) || attempt != null && reserved.containsKey(attempt) && reserved.get(attempt).inputs.contains(id);
    }
    public boolean pending(UUID id) { return reserved.containsKey(id); }
    public boolean reserve(UUID attempt, Set<ResourceLocation> inputs, Optional<ResourceLocation> output) {
        if (reserved.containsKey(attempt) || !held.containsAll(inputs) || output.filter(this::occupied).isPresent()
                || output.filter(inputs::contains).isPresent()) return false;
        held.removeAll(inputs);
        reserved.put(attempt, new Reservation(inputs, output));
        return true;
    }
    /** One terminal transition: cancelled games refund, failed games consume, wins additionally create output. */
    public boolean settle(UUID attempt, boolean consume, boolean success, ResourceLocation rule, long time) {
        var reservation = reserved.remove(attempt);
        if (reservation == null) return false;
        if (!consume) held.addAll(reservation.inputs);
        if (success) {
            reservation.output.ifPresent(held::add);
            successes.merge(rule, 1L, Long::sum); times.put(rule, time);
        }
        return true;
    }
    public long successes(ResourceLocation rule) { return successes.getOrDefault(rule, 0L); }
    public long lastTime(ResourceLocation rule) { return times.getOrDefault(rule, 0L); }
    public void refundAll() {
        reserved.values().forEach(r -> held.addAll(r.inputs)); reserved.clear();
    }
    public void mergeFrom(InspirationState source) {
        if (source == this) return;
        refundAll(); source.refundAll(); held.addAll(source.held); source.held.clear();
        source.successes.forEach((id, count) -> successes.merge(id, count, Math::max));
        source.times.forEach((id, time) -> times.merge(id, time, Math::max));
    }
    public void replace(InspirationState source) {
        held.clear(); reserved.clear(); successes.clear(); times.clear();
        held.addAll(source.held); reserved.putAll(source.reserved); successes.putAll(source.successes); times.putAll(source.times);
    }
    public CompoundTag write() {
        var tag = new CompoundTag(); var materials = new ListTag();
        held.forEach(id -> materials.add(StringTag.valueOf(id.toString()))); tag.put("held", materials);
        var games = new ListTag();
        reserved.forEach((id, r) -> {
            var game = new CompoundTag(); game.putUUID("id", id); var inputs = new ListTag();
            r.inputs.forEach(input -> inputs.add(StringTag.valueOf(input.toString()))); game.put("inputs", inputs);
            r.output.ifPresent(output -> game.putString("output", output.toString())); games.add(game);
        });
        tag.put("reserved", games);
        var history = new CompoundTag();
        successes.forEach((id, count) -> { var value = new CompoundTag(); value.putLong("count", count); value.putLong("time", lastTime(id)); history.put(id.toString(), value); });
        tag.put("history", history); return tag;
    }
    public static InspirationState read(CompoundTag tag) {
        var state = new InspirationState();
        for (Tag raw : tag.getList("held", Tag.TAG_STRING)) { var id = ResourceLocation.tryParse(raw.getAsString()); if (id != null) state.held.add(id); }
        // Boards are deliberately transient. Restore their exact inputs, not their unearned outputs.
        for (Tag raw : tag.getList("reserved", Tag.TAG_COMPOUND))
            for (Tag input : ((CompoundTag) raw).getList("inputs", Tag.TAG_STRING)) {
                var id = ResourceLocation.tryParse(input.getAsString()); if (id != null) state.held.add(id);
            }
        var history = tag.getCompound("history");
        for (String key : history.getAllKeys()) {
            var id = ResourceLocation.tryParse(key); if (id == null) continue;
            var value = history.getCompound(key); state.successes.put(id, Math.max(0, value.getLong("count"))); state.times.put(id, value.getLong("time"));
        }
        return state;
    }
}
