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

package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeCondition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.link.FieldCondition;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 快照里知识元素的图标：观察是所记的东西，想法是一到两个物品（第二个叠在右下），成果是图标物品与类型角标，研究项目是一个物品。
 * 物品来自定义里的 {@code icon}；成果没写时按效果推断。
 * <p>
 * The icon a snapshot sends for a knowledge element: an observation shows what it records, an idea one or two items
 * (the second over the bottom right), a result its item with a type badge, and a project one item. Items come from the
 * definitions' {@code icon}; a result without one falls back to what its effect makes.
 * <p>
 * NBT: {@code kind} (observation, idea, result or project), {@code items} (item stacks) and, for results, {@code badge}
 * (the result type).
 */
public final class KnowledgeIconView {
    private KnowledgeIconView() {
    }

    /** The icon of an element by its identity; observations need the element itself. */
    @Nullable
    public static CompoundTag of(KnowledgeElement element) {
        return switch (element.key().kind()) {
            case OBSERVATION -> element.observation().map(o -> write("observation", List.of(observed(o)), "")).orElse(null);
            case IDEA -> idea(ResourceLocation.tryParse(element.key().id()));
            case RESULT -> result(ResourceLocation.tryParse(element.key().id()));
        };
    }

    @Nullable
    public static CompoundTag idea(@Nullable ResourceLocation id) {
        if (id == null) return null;
        var definition = KnowledgeDefinitions.current().ideas().get(id);
        List<ItemStack> items = new ArrayList<>();
        if (definition != null) definition.icons().stream().limit(2).map(KnowledgeIconView::item).forEach(items::add);
        return write("idea", items, "");
    }

    @Nullable
    public static CompoundTag result(@Nullable ResourceLocation id) {
        if (id == null) return null;
        ItemStack icon = ResultIcons.icon(id);
        return write("result", icon.isEmpty() ? List.of() : List.of(icon), ResultIcons.type(id));
    }

    public static CompoundTag project(ResourceLocation id) {
        var definition = KnowledgeDefinitions.current().projects().get(id);
        ItemStack icon = definition == null ? ItemStack.EMPTY : definition.icon().map(KnowledgeIconView::item).orElse(ItemStack.EMPTY);
        return write("project", icon.isEmpty() ? List.of() : List.of(icon), "");
    }

    /**
     * The icon of a project prerequisite: the knowledge it names, the record that met it, or for an observation the
     * object its conditions ask for.
     */
    @Nullable
    public static CompoundTag condition(KnowledgeCondition condition, @Nullable KnowledgeElement witness) {
        if (witness != null) return of(witness);
        if (condition.kind() == KnowledgeKey.Kind.IDEA) return idea(condition.definition().orElse(null));
        if (condition.kind() == KnowledgeKey.Kind.RESULT) return result(condition.definition().orElse(null));
        for (FieldCondition field : condition.conditions()) {
            if (field.operator() != FieldCondition.Operator.EQ || field.value().isEmpty()) continue;
            if (!field.field().equals("object") && !field.field().equals("block_object")) continue;
            var text = field.value().get().text();
            var object = text.map(ResourceLocation::tryParse).orElse(null);
            if (object == null) continue;
            Observation.Type type = condition.observationType().orElse(field.field().equals("block_object") ? Observation.Type.BLOCK : Observation.Type.ITEM);
            ItemStack stack = stack(type, object);
            if (!stack.isEmpty()) return write("observation", List.of(stack), "");
        }
        return write("observation", List.of(), "");
    }

    private static ItemStack observed(Observation observation) {
        return stack(observation.type(), observation.object());
    }

    private static ItemStack stack(Observation.Type type, ResourceLocation id) {
        Item item = switch (type) {
            case BLOCK -> BuiltInRegistries.BLOCK.getOptional(id).map(block -> block.asItem()).orElse(Items.AIR);
            case ITEM -> BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
            case ENTITY -> BuiltInRegistries.ENTITY_TYPE.getOptional(id).map(SpawnEggItem::byId).map(egg -> (Item) egg).orElse(Items.AIR);
        };
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private static ItemStack item(ResourceLocation id) {
        Item item = BuiltInRegistries.ITEM.get(id);
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private static CompoundTag write(String kind, List<ItemStack> items, String badge) {
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", kind.toLowerCase(Locale.ROOT));
        ListTag list = new ListTag();
        for (ItemStack stack : items) if (!stack.isEmpty()) list.add(stack.copyWithCount(1).save(new CompoundTag()));
        tag.put("items", list);
        if (!badge.isBlank()) tag.putString("badge", badge);
        return tag;
    }
}
