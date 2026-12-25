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

import java.util.*;
import com.teammoeg.frostedheart.content.town.resource.*;
import com.teammoeg.frostedheart.content.town.pattern.PatternTypes;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Town warehouse adapter using its existing capacity accounting and resource mutation methods. */
public final class TownWorkshopStock implements WorkshopStock {
    private final TeamTownResourceHolder holder;
    public TownWorkshopStock(TeamTownResourceHolder holder) { this.holder = holder; }
    @Override public PatternTypes.WorkshopSimulator simulator() { return holder.workshopSimulator(); }
    @Override public double amount(ItemStackResourceKey key) {
        return holder.get(key);
    }
    @Override public boolean hasItems(TagKey<Item> tag, int required) {
        return holder.hasItems(tag, required, key -> true);
    }
    @Override public boolean hasFuel() {
        return holder.hasItems(net.minecraft.tags.ItemTags.COALS, 1, key -> fuelPriority(key) >= 0);
    }
    @Override public List<ItemStackResourceKey> matchingItems(TagKey<Item> tag) {
        return holder.matchingItems(tag);
    }
    @Override public int fuelPriority(ItemStackResourceKey key) {
        return holder.demands.priority(TownDemand.FUEL, key);
    }
    @Override public boolean exchange(List<ItemStack> inputs, List<ItemStack> outputs) {
        return exchange(inputs, outputs, null);
    }
    public boolean exchange(List<ItemStack> inputs, List<ItemStack> outputs, TeamTownResourceHolder.Transaction parent) {
        Map<ItemStackResourceKey, Long> costs = aggregate(inputs), gains = aggregate(outputs);
        try (var transaction = parent == null ? holder.openTransaction() : holder.openChild(parent)) {
            for (var entry : costs.entrySet()) {
                var extracted = holder.extract(entry.getKey(), entry.getValue());
                if (extracted.amount() < entry.getValue()) return false;
            }
            for (var entry : gains.entrySet()) {
                if (holder.insert(entry.getKey().toItemStack(), entry.getValue(), false, true) < entry.getValue()) return false;
            }
            transaction.commit();
            return true;
        }
    }
    static Map<ItemStackResourceKey, Long> aggregate(List<ItemStack> stacks) {
        Map<ItemStackResourceKey, Long> result = new LinkedHashMap<>();
        for (ItemStack stack : stacks) if (!stack.isEmpty()) result.merge(new ItemStackResourceKey(stack), (long) stack.getCount(), Long::sum);
        return result;
    }
}
