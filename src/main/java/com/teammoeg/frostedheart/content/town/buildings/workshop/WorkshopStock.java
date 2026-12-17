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

import java.util.List;
import java.util.Map;
import com.teammoeg.frostedheart.content.town.resource.ItemStackResourceKey;
import net.minecraft.world.item.ItemStack;

/** Main-server-thread stock adapter. Exchange must apply the entire batch or leave stock unchanged. */
public interface WorkshopStock {
    Map<ItemStackResourceKey, Long> snapshot();
    default int fuelPriority(ItemStackResourceKey key) { return 0; }
    double capacityLeft();
    default boolean fits(List<ItemStack> inputs, List<ItemStack> outputs, long net) {
        return capacityLeft() >= net;
    }
    boolean exchange(List<ItemStack> inputs, List<ItemStack> outputs);
}
