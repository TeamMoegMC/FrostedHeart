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
import net.minecraft.world.item.ItemStack;

/** Town warehouse adapter using its existing capacity accounting and resource mutation methods. */
public final class TownWorkshopStock implements WorkshopStock {
    private final TeamTownResourceHolder holder;
    public TownWorkshopStock(TeamTownResourceHolder holder) { this.holder = holder; }
    @Override public Map<ItemStackResourceKey, Long> snapshot() {
        Map<ItemStackResourceKey, Long> result = new LinkedHashMap<>();
        holder.read(view -> view.getAllItems()).forEach((key, amount) -> { if (amount >= 1) result.put(key, (long) Math.floor(amount)); });
        return result;
    }
    @Override public int fuelPriority(ItemStackResourceKey key) {
        return holder.demands.priority(TownDemand.FUEL, key);
    }
    @Override public double capacityLeft() { return holder.read(view -> view.getCapacityLeft()); }
    @Override public boolean fits(List<ItemStack> inputs, List<ItemStack> outputs, long net) {
        if (holder.read(v -> v.itemLimits()).isEmpty()) return capacityLeft() >= net;
        try (var preview = holder.openTransaction()) {
            return exchange(inputs, outputs);
        }
    }
    @Override public boolean exchange(List<ItemStack> inputs, List<ItemStack> outputs) {
        Map<ItemStackResourceKey, Long> costs = aggregate(inputs), gains = aggregate(outputs);
        try (var transaction = holder.openTransaction()) {
            TownResourceManager manager = new TownResourceManager(transaction);
            for (var entry : costs.entrySet()) {
                var extracted = transaction.extract(entry.getKey(), entry.getValue());
                if (extracted.amount() < entry.getValue()) return false;
            }
            for (var entry : gains.entrySet()) {
                if (!manager.addIfHaveCapacity(entry.getKey().toItemStack(), entry.getValue()).allSuccess()) return false;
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
