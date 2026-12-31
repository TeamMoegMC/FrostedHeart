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

package com.teammoeg.frostedresearch.knowledge.client;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识元素在界面上的图标：观察是所记的东西，想法是一到两个物品，成果是物品加类型角标，研究项目是一个物品。没有物品时画种类徽记。
 * 配方材料、场地方块这类不是知识、就是一样东西的，种类写 {@code item}：知识翻到自己的详情页，只有物品查 JEI。
 * <p>
 * What a knowledge element shows as its icon: an observation what it records, an idea one or two items, a result its
 * item with a type badge, a project one item. Without items the kind's emblem is drawn instead. What is no piece of
 * knowledge but simply a thing, such as a block an experiment needs around it, has the kind {@code item}: knowledge leads
 * to its own page, and only items are looked up in JEI.
 *
 * @param kind  observation, idea, result, project or item
 * @param items up to two items; an idea's second goes over the bottom right
 * @param badge for a result, its type (finding, design, construction, procedure or prototype)
 */
public record KnowledgeIcon(String kind, List<ItemStack> items, String badge) {
    public static final KnowledgeIcon NONE = new KnowledgeIcon("", List.of(), "");

    public KnowledgeIcon {
        items = List.copyOf(items);
    }

    /** Reads the icon a snapshot sends; see {@code KnowledgeIconView}. */
    public static KnowledgeIcon read(CompoundTag tag) {
        List<ItemStack> items = new ArrayList<>();
        for (Tag raw : tag.getList("items", Tag.TAG_COMPOUND)) {
            ItemStack stack = ItemStack.of((CompoundTag) raw);
            if (!stack.isEmpty()) items.add(stack);
        }
        return new KnowledgeIcon(tag.getString("kind"), items, tag.getString("badge"));
    }

    /** A thing as itself, not as something known about it. */
    public static KnowledgeIcon item(ItemStack item) {
        return new KnowledgeIcon("item", item.isEmpty() ? List.of() : List.of(item), "");
    }

    public static KnowledgeIcon observation(ItemStack item) {
        return new KnowledgeIcon("observation", item.isEmpty() ? List.of() : List.of(item), "");
    }

    public static KnowledgeIcon result(ItemStack item, String type) {
        return new KnowledgeIcon("result", item.isEmpty() ? List.of() : List.of(item), type);
    }

    public static KnowledgeIcon project(ItemStack item) {
        return new KnowledgeIcon("project", item.isEmpty() ? List.of() : List.of(item), "");
    }

    public ItemStack first() {
        return items.isEmpty() ? ItemStack.EMPTY : items.get(0);
    }

    public ItemStack second() {
        return items.size() < 2 ? ItemStack.EMPTY : items.get(1);
    }

    public boolean is(String kind) {
        return this.kind.equals(kind);
    }
}
