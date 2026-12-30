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
import com.teammoeg.frostedheart.content.town.resource.ItemStackResourceKey;
import com.teammoeg.frostedheart.content.town.pattern.PatternTypes;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Main-server-thread stock adapter. Exchange must apply the entire batch or leave stock unchanged. */
public interface WorkshopStock {
    /** Simulation context for this stock's crafting and furnace callbacks. */
    PatternTypes.WorkshopSimulator simulator();
    /** Current inventory, including fractional units left by town consumption. */
    double amount(ItemStackResourceKey key);
    /** Only whole items can be assigned to recipe slots. */
    default long count(ItemStackResourceKey key) { return (long) Math.floor(amount(key)); }
    /** Scheduling checks quantities only. Concrete alternatives are requested at batch start. */
    boolean hasItems(TagKey<Item> tag, int required);
    boolean hasFuel();
    /** Concrete stocked alternatives for a recipe tag. */
    List<ItemStackResourceKey> matchingItems(TagKey<Item> tag);
    default int fuelPriority(ItemStackResourceKey key) { return 0; }
    boolean exchange(List<ItemStack> inputs, List<ItemStack> outputs);
}
