package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;

/** Actual item IDs in insertion order, compacted to one ID and a count while homogeneous. */
final class RoundContents {
    private static final String COUNT = "rounds", TYPE = "round_item", ORDER = "ordered_supply";
    private RoundContents() {}

    static int count(CompoundTag contents) {
        return contents.contains(ORDER) ? contents.getList(ORDER, Tag.TAG_STRING).size() : Math.max(0, contents.getInt(COUNT));
    }

    static void append(CompoundTag contents, Item item, int amount) {
        if (amount <= 0) return;
        String id = ForgeRegistries.ITEMS.getKey(item).toString();
        int existing = count(contents);
        if (!contents.contains(ORDER) && (existing == 0 || id.equals(contents.getString(TYPE)))) {
            contents.putString(TYPE, id);
            contents.putInt(COUNT, existing + amount);
            return;
        }
        var order = contents.getList(ORDER, Tag.TAG_STRING);
        if (!contents.contains(ORDER)) {
            var previous = StringTag.valueOf(contents.getString(TYPE));
            for (int i = 0; i < existing; ++i) order.add(previous);
            contents.remove(TYPE);
            contents.remove(COUNT);
            contents.put(ORDER, order);
        }
        var next = StringTag.valueOf(id);
        for (int i = 0; i < amount; ++i) order.add(next);
    }

    static String take(CompoundTag contents) {
        if (contents.contains(ORDER)) {
            var order = contents.getList(ORDER, Tag.TAG_STRING);
            if (order.isEmpty()) return "";
            String id = order.remove(order.size() - 1).getAsString();
            if (order.isEmpty()) contents.remove(ORDER);
            return id;
        }
        int count = count(contents);
        if (count == 0) return "";
        String id = contents.getString(TYPE);
        if (count == 1) {
            contents.remove(COUNT);
            contents.remove(TYPE);
        } else contents.putInt(COUNT, count - 1);
        return id;
    }
}
