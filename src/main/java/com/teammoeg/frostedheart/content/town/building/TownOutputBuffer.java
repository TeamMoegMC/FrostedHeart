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

package com.teammoeg.frostedheart.content.town.building;

import com.mojang.serialization.Codec;
import com.teammoeg.chorda.io.CodecUtil;
import com.teammoeg.frostedheart.content.town.resource.ItemStackResourceKey;
import com.teammoeg.frostedheart.content.town.resource.TeamTownResourceHolder;
import net.minecraft.world.item.Item;
import java.util.*;

/** One production batch. Exact stack keys preserve loot NBT and doubles preserve fractional ore. */
public final class TownOutputBuffer {
    public static final Codec<Map<ItemStackResourceKey, Double>> CODEC =
            CodecUtil.mapCodec("item", ItemStackResourceKey.CODEC, "amount", Codec.DOUBLE);
    private Map<ItemStackResourceKey, Double> pending = new LinkedHashMap<>();

    public Map<ItemStackResourceKey, Double> items() { return Collections.unmodifiableMap(pending); }
    public boolean blocked() { return !pending.isEmpty(); }
    public double amount() { return pending.values().stream().mapToDouble(Double::doubleValue).sum(); }

    public void add(ItemStackResourceKey key, double amount) {
        if (amount > 0 && Double.isFinite(amount)) pending.merge(key, amount, Double::sum);
    }

    public List<TownProductionReportItem> deliver(TeamTownResourceHolder holder) {
        return deliver(holder, null);
    }

    public List<TownProductionReportItem> deliver(TeamTownResourceHolder holder, TeamTownResourceHolder.Transaction parent) {
        if (!blocked()) return List.of();
        var remaining = new LinkedHashMap<ItemStackResourceKey, Double>();
        Map<Item, double[]> totals = new HashMap<>();
        try (var tx = parent == null ? holder.openTransaction() : holder.openChild(parent)) {
            for (var entry : pending.entrySet()) {
                var key = entry.getKey();
                double offered = entry.getValue();
                double accepted = holder.insert(key.toItemStack(), offered, true, false);
                if (accepted < offered) remaining.put(key, offered - accepted);
                var amounts = totals.computeIfAbsent(key.getItem(), ignored -> new double[2]);
                amounts[0] += offered;
                amounts[1] += accepted;
            }
            var previous = pending;
            tx.addListener(new TeamTownResourceHolder.TransactionListener() {
                @Override public void onRollback() { pending = previous; }
            });
            pending = remaining;
            tx.commit();
        }
        return totals.entrySet().stream()
                .map(e -> new TownProductionReportItem(e.getKey(), e.getValue()[0], e.getValue()[1]))
                .sorted(Comparator.comparingDouble(TownProductionReportItem::produced).reversed()
                        .thenComparing(item -> item.item().getDescriptionId()))
                .toList();
    }
}
