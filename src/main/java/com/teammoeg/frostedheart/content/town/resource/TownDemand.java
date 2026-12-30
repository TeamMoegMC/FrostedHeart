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

package com.teammoeg.frostedheart.content.town.resource;

import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;

/** A view of eligible inventory. Each consumer supplies its own unit conversion. */
public enum TownDemand {
    FOOD, FUEL;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** Include eligible items even before the town stocks its first stack. */
    public List<net.minecraft.tags.TagKey<net.minecraft.world.item.Item>> itemTags() {
        if (this == FUEL) return List.of(net.minecraft.tags.ItemTags.COALS);
        var type = ItemResourceType.RESIDENT_FOOD_LEVEL;
        return java.util.stream.IntStream.rangeClosed(0, type.maxLevel)
                .mapToObj(i -> type.generateAttribute(type.maxLevel - i).toTagKey()).toList();
    }

    /** Derived inventory, never stored as a second balance. Fuel units are whole coal items. */
    public record Supply(ItemStackResourceKey key, double items, double unitsPerItem, int tier, int priority) {
        public double units() { return items * unitsPerItem; }
    }

    public List<Supply> supplies(TeamTownResourceHolder holder) {
        var available = new LinkedHashMap<ItemStackResourceKey, Supply>();
        if (this == FOOD) {
            var type = ItemResourceType.RESIDENT_FOOD_LEVEL;
            for (int level = type.getMaxLevel(); level >= 0; level--) {
                var attribute = type.generateAttribute(level);
                for (var entry : holder.getAllItemsByResourceAttribute(attribute).entrySet()) {
                    var key = entry.getKey();
                    int rank = holder.demands.priority(this, key);
                    if (rank < 0 || available.containsKey(key)) continue;
                    double value = TeamTownResourceHolder.getResourceAmount(key, attribute);
                    if (value > 0) available.put(key, new Supply(key, entry.getValue(), value, level, rank));
                }
            }
        } else {
            holder.getAllItems().forEach((key, amount) -> {
                int rank = holder.demands.priority(this, key);
                if (rank >= 0 && amount >= 1 && key.toItemStack().is(net.minecraft.tags.ItemTags.COALS))
                    available.put(key, new Supply(key, Math.floor(amount), 1, 0, rank));
            });
        }
        return available.values().stream().sorted(Comparator.comparingInt(Supply::priority)).toList();
    }

    public double available(TeamTownResourceHolder holder) {
        return supplies(holder).stream().mapToDouble(Supply::units).sum();
    }

    public static final class Rules {
        private final Map<String, List<ResourceLocation>> orders = new HashMap<>();

        public Optional<List<ResourceLocation>> order(TownDemand demand) {
            return Optional.ofNullable(orders.get(demand.id()));
        }

        public void set(TownDemand demand, List<ResourceLocation> items) {
            if (items.isEmpty()) reset(demand);
            else orders.put(demand.id(), List.copyOf(new LinkedHashSet<>(items)));
        }

        public void reset(TownDemand demand) { orders.remove(demand.id()); }

        /** Equal priority preserves the consumer's normal selection logic. */
        public int priority(TownDemand demand, ItemStackResourceKey key) {
            var order = orders.get(demand.id());
            return order == null ? 0 : order.indexOf(BuiltInRegistries.ITEM.getKey(key.getItem()));
        }

        Map<String, List<ResourceLocation>> save() { return Map.copyOf(orders); }
        void load(Map<String, List<ResourceLocation>> saved) {
            saved.forEach((id, items) -> {
                if (!items.isEmpty()) orders.put(id, List.copyOf(items));
            });
        }
    }
}
