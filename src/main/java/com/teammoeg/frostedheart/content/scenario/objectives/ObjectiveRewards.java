package com.teammoeg.frostedheart.content.scenario.objectives;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.FHMain;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.crafting.CraftingHelper;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.wrapper.PlayerMainInvWrapper;

import static net.minecraft.util.GsonHelper.*;

/**
 * Reload-time reward templates and their earned copies in an objective's persistent inbox.
 * Each deposit freezes the contents and recipients, independent of later definition edits.
 */
public final class ObjectiveRewards {
    private static final String SHARED = "$team";
    private static final ObjectiveRewards EMPTY = new ObjectiveRewards(false);
    private static final ObjectiveRewards EMPTY_SHARED = new ObjectiveRewards(true);
    private final boolean shared;
    private final ListTag entries = new ListTag();

    private ObjectiveRewards(boolean shared) { this.shared = shared; }

    static ObjectiveRewards parse(JsonObject json, ObjectiveRewards defaults) {
        boolean shared = json.has("reward_mode") ? switch (getAsString(json, "reward_mode")) {
            case "per_player" -> false;
            case "team_once" -> true;
            default -> throw new JsonParseException("Expected reward_mode per_player or team_once");
        } : defaults != null && defaults.shared;
        if (!json.has("rewards")) return shared ? EMPTY_SHARED : EMPTY;
        var result = new ObjectiveRewards(shared);
        for (var element : getAsJsonArray(json, "rewards")) {
            var reward = element.getAsJsonObject();
            var entry = new CompoundTag();
            switch (getAsString(reward, "type")) {
                case "experience" -> entry.putInt("experience", positive(reward, "amount"));
                case "item" -> {
                    // Vanilla stack NBT stores Count as a byte. Store the actual quantity separately.
                    int count = reward.has("count") ? positive(reward, "count") : 1;
                    var template = reward.deepCopy();
                    template.addProperty("count", 1);
                    var stack = CraftingHelper.getItemStack(template, true, true);
                    entry.put("item", stack.save(new CompoundTag()));
                    entry.putInt("count", count);
                }
                case "command" -> {
                    String command = getAsString(reward, "command").trim();
                    if (command.isEmpty()) throw new JsonParseException("Empty reward command");
                    entry.putString("command", command);
                    entry.putString("name", getAsString(reward, "name", ""));
                }
                default -> throw new JsonParseException("Unknown reward type " + reward.get("type"));
            }
            result.entries.add(entry);
        }
        return result;
    }

    private static int positive(JsonObject json, String key) {
        int value = getAsBigDecimal(json, key).intValueExact();
        if (value <= 0) throw new JsonParseException("Expected positive reward " + key);
        return value;
    }

    /** The team graph commits once. Include offline members without opening player saves. */
    void deposit(CompoundTag state, ServerPlayer player, boolean team) {
        if (entries.isEmpty()) return;
        var inbox = state.getCompound("inbox");
        state.put("inbox", inbox);
        if (team && shared) {
            append(inbox, SHARED, entries.copy());
        } else {
            append(inbox, player.getStringUUID(), entries.copy());
            if (!team) return;
            var holder = CTeamDataManager.get(player);
            if (holder != null && holder.getTeam() != null)
                for (var id : holder.getTeam().getMemberIds())
                    if (!id.equals(player.getUUID())) append(inbox, id.toString(), entries.copy());
        }
    }

    private static void append(CompoundTag inbox, String key, ListTag rewards) {
        if (!inbox.contains(key)) inbox.put(key, rewards);
        else inbox.getList(key, Tag.TAG_COMPOUND).addAll(rewards);
    }

    static boolean pending(CompoundTag state, String member) {
        var inbox = state.getCompound("inbox");
        return inbox.contains(member) || inbox.contains(SHARED);
    }

    /** Only send the viewer's rewards and display names, never executable commands. */
    static void describe(CompoundTag state, String member, CompoundTag row) {
        var inbox = state.getCompound("inbox");
        describe(inbox, member, row, "inbox");
        describe(inbox, SHARED, row, "sharedInbox");
    }

    private static void describe(CompoundTag inbox, String key, CompoundTag row, String field) {
        if (!inbox.contains(key)) return;
        var display = inbox.getList(key, Tag.TAG_COMPOUND).copy();
        for (Tag tag : display) ((CompoundTag) tag).remove("command");
        row.put(field, display);
    }

    /** Detach before executing commands, which may synchronously complete another objective. */
    static void claim(CompoundTag state, ServerPlayer player) {
        String member = player.getStringUUID();
        var inbox = state.getCompound("inbox");
        var personal = inbox.getList(member, Tag.TAG_COMPOUND);
        var shared = inbox.getList(SHARED, Tag.TAG_COMPOUND);
        inbox.remove(member);
        inbox.remove(SHARED);
        var inventory = new PlayerMainInvWrapper(player.getInventory());
        deliver(inbox, member, personal, player, inventory);
        deliver(inbox, SHARED, shared, player, inventory);
        if (inbox.isEmpty()) state.remove("inbox");
        else if (pending(state, member))
            player.displayClientMessage(Component.translatable("objectives.frostedheart.inventory_full"), true);
    }

    /** Once any part of a shared delivery succeeds, only its claimant can take the remainder. */
    private static void deliver(CompoundTag inbox, String key, ListTag rewards, ServerPlayer player,
                                PlayerMainInvWrapper inventory) {
        if (rewards.isEmpty()) return;
        var remaining = new ListTag();
        boolean received = false;
        for (Tag tag : rewards) {
            var entry = (CompoundTag) tag;
            if (entry.contains("item")) {
                int count = entry.getInt("count");
                var stack = ItemStack.of(entry.getCompound("item"));
                stack.setCount(count);
                var rest = ItemHandlerHelper.insertItemStacked(inventory, stack, false);
                if (!rest.isEmpty()) {
                    entry.putInt("count", rest.getCount());
                    remaining.add(entry);
                    if (rest.getCount() == count) continue;
                }
            } else if (entry.contains("experience")) {
                player.giveExperiencePoints(entry.getInt("experience"));
            } else {
                var source = player.createCommandSourceStack().withPermission(2);
                String command = entry.getString("command");
                if (player.serverLevel().getServer().getCommands().performPrefixedCommand(source, command) == 0)
                    FHMain.LOGGER.warn("Scenario reward command returned zero for {}: {}", player.getStringUUID(), command);
            }
            received = true;
        }
        if (!remaining.isEmpty()) append(inbox, received ? player.getStringUUID() : key, remaining);
    }
}
