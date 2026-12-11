package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.google.gson.JsonElement;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Authored item IDs and item tags. Resolve IDs on reload and consult bound tags at inventory access. */
public record ItemSelection(Set<Item> items, List<TagKey<Item>> tags) {
    static final ItemSelection NONE = new ItemSelection(Set.of(), List.of());

    public ItemSelection {
        items = Set.copyOf(items);
        tags = List.copyOf(tags);
    }

    static ItemSelection read(JsonElement json) {
        if (json == null) return NONE;
        var items = new HashSet<Item>();
        var tags = new ArrayList<TagKey<Item>>();
        Iterable<JsonElement> entries = json.isJsonArray() ? json.getAsJsonArray() : List.of(json);
        for (var entry : entries) {
            String name = entry.getAsString();
            if (name.startsWith("#")) {
                tags.add(TagKey.create(Registries.ITEM, new ResourceLocation(name.substring(1))));
            } else {
                var id = new ResourceLocation(name);
                var item = ForgeRegistries.ITEMS.getValue(id);
                if (item == null || item == Items.AIR) throw new IllegalArgumentException("Unknown supply item " + id);
                items.add(item);
            }
        }
        return new ItemSelection(items, tags);
    }

    public boolean accepts(Item item) {
        if (items.contains(item)) return true;
        for (var tag : tags) if (item.builtInRegistryHolder().is(tag)) return true;
        return false;
    }
}
