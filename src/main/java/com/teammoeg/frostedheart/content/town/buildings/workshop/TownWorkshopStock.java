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
        holder.getAllItems().forEach((key, amount) -> { if (amount >= 1) result.put(key, (long) Math.floor(amount)); });
        return result;
    }
    @Override public double capacityLeft() { return holder.getCapacityLeft(); }
    @Override public boolean exchange(List<ItemStack> inputs, List<ItemStack> outputs) {
        Map<ItemStackResourceKey, Long> costs = aggregate(inputs), gains = aggregate(outputs);
        for (var entry : costs.entrySet()) if (holder.get(entry.getKey()) < entry.getValue()) return false;
        long used = costs.values().stream().mapToLong(Long::longValue).sum();
        long added = gains.values().stream().mapToLong(Long::longValue).sum();
        if (capacityLeft() + used < added) return false;
        TownResourceManager manager = new TownResourceManager(holder);
        // Preflight is complete; all mutations run synchronously on the same server thread.
        costs.forEach((key, amount) -> manager.costIfHaveEnough(key.toItemStack(), amount));
        gains.forEach((key, amount) -> manager.addIfHaveCapacity(key.toItemStack(), amount));
        return true;
    }
    static Map<ItemStackResourceKey, Long> aggregate(List<ItemStack> stacks) {
        Map<ItemStackResourceKey, Long> result = new LinkedHashMap<>();
        for (ItemStack stack : stacks) if (!stack.isEmpty()) result.merge(new ItemStackResourceKey(stack), (long) stack.getCount(), Long::sum);
        return result;
    }
}
