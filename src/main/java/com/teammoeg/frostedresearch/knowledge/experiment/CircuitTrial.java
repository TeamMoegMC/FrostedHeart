package com.teammoeg.frostedresearch.knowledge.experiment;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One research run's measurements, independent of the item or operator. Only finished
 * readings survive a restart. The in-flight sample always needs uninterrupted world time.
 */
final class CircuitTrial {
    static final Codec<CircuitTrial> CODEC = CompoundTag.CODEC.xmap(CircuitTrial::read, CircuitTrial::write);
    static final List<String> ROLES = List.of("a", "b", "lamp");
    private static final int READINGS_PER_QUESTION = 16;
    final ResearchSampleBinding binding;
    ResourceKey<Level> dimension;
    final Map<String, BlockPos> devices = new LinkedHashMap<>();
    transient Map<net.minecraft.world.item.Item, Integer> shortfalls = Map.of();
    UUID staffSession;
    boolean manual;
    int question = 1;
    int verified;
    private int round = 1;
    private final ListTag readings = new ListTag();
    transient Measurement pending;
    transient Edge edge;
    transient long settleUntil;

    CircuitTrial(ResearchSampleBinding binding) { this.binding = binding; }

    CircuitTrial forTeam(UUID team) {
        var copy = new CircuitTrial(new ResearchSampleBinding(team, binding.run(), binding.requirement(), binding.experiment()));
        copy.question = question;
        copy.round = round;
        copy.verified = verified;
        copy.dimension = dimension;
        copy.devices.putAll(devices);
        copy.readings.addAll(readings.copy());
        return copy;
    }

    boolean staffed() { return staffSession != null && !manual; }

    boolean done() { return question > 3; }

    boolean needs(String role) { return !done() && ROLES.contains(role) && (!role.equals("b") || question > 1); }

    boolean ready() { return !done() && devices.size() == (question == 1 ? 2 : 3); }

    CircuitQuestion rule() { return CircuitQuestion.of(question); }

    /** A lever block changed before its neighbors were notified. A matching use event must follow. */
    record Edge(long tick, BlockPos lever, int before, boolean initial) {}

    /** Changing equipment or failing any test invalidates just this question's continuous run. */
    void restart() {
        if (verified != 0 || pending != null) round++;
        verified = 0;
        pending = null;
        edge = null;
        settleUntil = 0;
    }

    /** Keep one short, ordered report per question even after many retries. */
    void finish(Outcome result, int elapsed) {
        var reading = pending;
        var tag = reading.report(result, elapsed);
        tag.putInt("question", question);
        tag.putInt("round", round);
        int count = 0;
        for (int i = readings.size() - 1; i >= 0 && readings.getCompound(i).getInt("question") == question; i--)
            if (++count == READINGS_PER_QUESTION) { readings.remove(i); break; }
        readings.add(tag);
        if (result == Outcome.PASS) {
            verified |= 1 << reading.after;
            if (Integer.bitCount(verified) == rule().combinations()) {
                question++;
                round = 1;
                verified = 0;
            }
        } else if (result != Outcome.INTERRUPTED) {
            restart();
        }
        pending = null;
        edge = null;
    }

    CompoundTag view() {
        var tag = new CompoundTag();
        tag.putString("run", binding.run().toString());
        tag.putString("requirement", binding.requirement());
        tag.putInt("question", question);
        tag.putInt("verified", verified);
        tag.putInt("round", round);
        tag.putBoolean("staffed", staffed());
        if (dimension != null) tag.putString("dimension", dimension.location().toString());
        devices.forEach((role, pos) -> tag.putLong(role, pos.asLong()));
        tag.put("readings", readings.copy());
        var missing = new ListTag();
        shortfalls.forEach((item, count) -> {
            var part = new CompoundTag();
            part.putString("item", net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString());
            part.putInt("count", count);
            missing.add(part);
        });
        tag.put("shortfalls", missing);
        return tag;
    }

    private CompoundTag write() {
        var tag = view();
        tag.put("binding", ResearchSampleBinding.CODEC.encodeStart(NbtOps.INSTANCE, binding).result().orElseThrow());
        if (staffSession != null) tag.putUUID("session", staffSession);
        tag.putBoolean("manual", manual);
        return tag;
    }

    private static CircuitTrial read(CompoundTag tag) {
        var trial = new CircuitTrial(ResearchSampleBinding.CODEC.parse(NbtOps.INSTANCE, tag.get("binding")).result().orElseThrow());
        trial.question = tag.getInt("question");
        trial.verified = tag.getInt("verified");
        trial.round = tag.getInt("round");
        if (tag.hasUUID("session")) trial.staffSession = tag.getUUID("session");
        trial.manual = tag.getBoolean("manual");
        var id = ResourceLocation.tryParse(tag.getString("dimension"));
        if (id != null && tag.contains("dimension")) {
            trial.dimension = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, id);
            for (String role : ROLES) if (tag.contains(role, Tag.TAG_LONG)) trial.devices.put(role, BlockPos.of(tag.getLong(role)));
        }
        trial.readings.addAll(tag.getList("readings", Tag.TAG_COMPOUND));
        return trial;
    }

    enum Outcome { PASS, WRONG, TIMEOUT, UNSTABLE, INTERRUPTED }

    /**
     * One actual switch, sampled at tick zero and on each following server tick.
     * A change may arrive through the deadline inclusive and then must last two
     * game ticks. A hold is watched for the full window.
     */
    static final class Measurement {
        final UUID player;
        final String operator;
        final long tick;
        final int before, after, limit;
        final boolean initial, expected;
        private final boolean validStart;
        private boolean actual;
        private int response = -1;
        private int reverted = -1;

        Measurement(CircuitQuestion rule, Edge edge, int after, int deadline, UUID player, String operator) {
            this.player = player;
            this.operator = operator;
            this.tick = edge.tick;
            this.before = edge.before;
            this.after = after;
            this.limit = deadline * 2;
            initial = actual = edge.initial;
            expected = rule.lit(after);
            validStart = initial == rule.lit(before);
        }

        /** Null means that the lamp still needs to be observed. Elapsed time is in game ticks. */
        Outcome sample(int elapsed, boolean lit) {
            actual = lit;
            if (lit != initial && response < 0) response = elapsed;
            if (!validStart) return Outcome.WRONG;
            if (expected == initial) {
                if (lit != initial) return Outcome.UNSTABLE;
                return elapsed >= limit ? Outcome.PASS : null;
            }
            if (response < 0 || response > limit) return elapsed >= limit ? Outcome.TIMEOUT : null;
            if (lit != expected) {
                reverted = elapsed;
                return Outcome.UNSTABLE;
            }
            return elapsed >= response + 2 ? Outcome.PASS : null;
        }

        private CompoundTag report(Outcome outcome, int elapsed) {
            var tag = new CompoundTag();
            tag.putString("operator", operator);
            tag.putString("lever", (before ^ after) == 1 ? "a" : "b");
            tag.putInt("before", before);
            tag.putInt("after", after);
            tag.putBoolean("initial", initial);
            tag.putBoolean("expected", expected);
            tag.putBoolean("actual", actual);
            tag.putLong("tick", tick);
            tag.putInt("deadline", limit / 2);
            tag.putInt("response", response);
            tag.putInt("end", elapsed);
            tag.putIntArray("changes", response < 0 ? new int[0] :
                    reverted < 0 ? new int[]{response} : new int[]{response, reverted});
            tag.putString("outcome", outcome.name().toLowerCase(java.util.Locale.ROOT));
            return tag;
        }
    }
}
