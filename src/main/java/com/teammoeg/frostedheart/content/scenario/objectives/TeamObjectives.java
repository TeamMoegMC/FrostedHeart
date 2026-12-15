package com.teammoeg.frostedheart.content.scenario.objectives;

import java.util.*;
import com.mojang.serialization.Codec;
import com.teammoeg.chorda.dataholders.SpecialData;
import com.teammoeg.chorda.io.CodecUtil;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteTarget;
import com.teammoeg.frostedheart.content.scenario.trigger.PlayerTriggers;
import net.minecraft.nbt.*;

/**
 * Team-owned objective graphs, pending segments and ballots. Only the server thread mutates them.
 * The holder freezes a copy at checkpoint time. Player acts and their restore points remain player-owned.
 */
public final class TeamObjectives implements SpecialData {
    public static final Codec<TeamObjectives> CODEC = CompoundTag.CODEC.xmap(TeamObjectives::new, TeamObjectives::save);
    private static final int QUIET_TICKS = 200;
    private final CompoundTag data;
    private final ListTag queue;
    private final Map<String, Map<String, PlayerTriggers.Condition>> bindings = new HashMap<>();
    private Map<String, ObjectiveRegistry.Definition> registry;
    int generation;

    public TeamObjectives() { this(new CompoundTag()); }

    private TeamObjectives(CompoundTag saved) {
        data = saved.copy();
        queue = data.getList("$queue", Tag.TAG_STRING);
        data.put("$queue", queue);
    }

    private CompoundTag save() { return data.copy(); }

    CompoundTag state(String id) {
        if (!data.contains(id)) data.put(id, new CompoundTag());
        return data.getCompound(id);
    }

    /** All samples must see the same bound cumulative groups, even when the first online member changes. */
    Map<String, PlayerTriggers.Condition> bindings(String id, Map<String, ObjectiveRegistry.Definition> definitions) {
        if (registry != definitions) {
            registry = definitions;
            bindings.clear();
        }
        return bindings.computeIfAbsent(id, key -> new HashMap<>());
    }

    void enqueue(String id, Collection<String> online) {
        CompoundTag round = new CompoundTag(), members = new CompoundTag();
        for (String player : online) members.putBoolean(player, false);
        round.put("members", members);
        round.putString("id", UUID.randomUUID().toString());
        state(id).put("round", round);
        queue.add(StringTag.valueOf(id));
    }

    void remove(String id) {
        queue.remove(StringTag.valueOf(id));
        state(id).remove("round");
    }

    /** Keep an unavailable definition dormant across reloads without blocking the rest of the queue. */
    String nextAvailable(Map<String, ObjectiveRegistry.Definition> definitions) {
        for (Tag entry : queue) {
            var def = definitions.get(entry.getAsString());
            if (def != null && def.team()) return def.id();
        }
        return "";
    }

    void reset(String id) {
        remove(id);
        var state = state(id);
        for (String key : Set.copyOf(state.getAllKeys())) state.remove(key);
        bindings.remove(id);
        state.putString("resetId", UUID.randomUUID().toString());
        generation++;
    }

    /** Retire departures in queued segments as well. Rejoining does not add a member back. */
    void retainOnline(Set<String> online) {
        for (Tag entry : queue) {
            var round = state(entry.getAsString()).getCompound("round");
            var members = round.getCompound("members");
            if (!online.containsAll(members.getAllKeys())) {
                for (String member : Set.copyOf(members.getAllKeys()))
                    if (!online.contains(member)) members.remove(member);
                round.getList("votes", Tag.TAG_COMPOUND).removeIf(v -> !members.contains(((CompoundTag)v).getString("player")));
            }
        }
    }

    void leave(String player) {
        for (Tag entry : queue) {
            var round = state(entry.getAsString()).getCompound("round");
            round.getCompound("members").remove(player);
            round.getList("votes", Tag.TAG_COMPOUND).removeIf(tag -> player.equals(((CompoundTag)tag).getString("player")));
        }
    }

    /** A claim lives for this segment, including replay from a checkpoint before the block. */
    static boolean claim(CompoundTag round, String key, String player) {
        var claims = child(round, "claims");
        if (claims.contains(key)) return false;
        claims.putString(key, player);
        return true;
    }

    private static CompoundTag child(CompoundTag tag, String key) {
        if (!tag.contains(key)) tag.put(key, new CompoundTag());
        return tag.getCompound(key);
    }

    static boolean voted(CompoundTag round, String player) {
        for (Tag tag : round.getList("votes", Tag.TAG_COMPOUND))
            if (player.equals(((CompoundTag)tag).getString("player"))) return true;
        return false;
    }

    /** Store the script target, never the random link ID generated for a single client. */
    static void vote(CompoundTag round, String player, String event, ExecuteTarget target) {
        var members = round.getCompound("members");
        if (!members.contains(player) || members.getBoolean(player) || voted(round, player)) return;
        if (round.contains("event") && !event.equals(round.getString("event"))) return;
        round.putString("event", event);
        var votes = round.getList("votes", Tag.TAG_COMPOUND);
        var ballot = new CompoundTag();
        ballot.putString("player", player);
        CodecUtil.encodeNBT(ExecuteTarget.CODEC, ballot, "choice", target);
        votes.add(ballot);
        round.put("votes", votes);
        round.remove("since");
    }

    /**
     * Start the quiet window only after every remaining reader reaches this choice.
     * Insertion order resolves ties between the options with the largest final totals.
     */
    static ExecuteTarget poll(CompoundTag round, int readers, boolean ready, long tick) {
        var votes = round.getList("votes", Tag.TAG_COMPOUND);
        if (!ready || votes.isEmpty()) {
            round.remove("since");
            if (votes.isEmpty()) round.remove("event");
            return null;
        }
        if (!round.contains("since")) round.putLong("since", tick);
        if (votes.size() < readers && tick - round.getLong("since") < QUIET_TICKS) return null;
        var totals = new LinkedHashMap<ExecuteTarget, Integer>();
        for (Tag tag : votes) {
            var choice = CodecUtil.decodeNBT(ExecuteTarget.CODEC, (CompoundTag) tag, "choice");
            totals.merge(choice, 1, Integer::sum);
        }
        ExecuteTarget winner = null;
        int most = 0;
        for (var entry : totals.entrySet()) {
            if (entry.getValue() > most) {
                winner = entry.getKey();
                most = entry.getValue();
            }
        }
        round.remove("event");
        round.remove("votes");
        round.remove("since");
        return winner;
    }

    static void describe(CompoundTag row, CompoundTag round, String player, long tick) {
        row.putBoolean("team", true);
        var members = round.getCompound("members");
        if (!members.contains(player)) return;
        row.putInt("readers", members.size());
        int done = 0;
        for (String member : members.getAllKeys()) if (members.getBoolean(member)) done++;
        row.putInt("finished", done);
        if (members.getBoolean(player)) row.putBoolean("waiting", true);
        row.putInt("votes", round.getList("votes", Tag.TAG_COMPOUND).size());
        row.putBoolean("voted", voted(round, player));
        if (round.contains("since"))
            row.putInt("seconds", (int)Math.max(0, (QUIET_TICKS - (tick - round.getLong("since")) + 19) / 20));
    }
}
