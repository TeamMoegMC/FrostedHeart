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
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.link.FieldCondition;
import com.teammoeg.frostedresearch.knowledge.link.LinkRule;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 快照里知识元素的图标：观察是所记的东西，想法是一到两个物品（第二个叠在右下），成果是图标物品与类型角标，研究项目是一个物品。
 * 物品来自定义里的 {@code icon}；成果没写时按效果推断。触发条件里的物品和方块不是知识，单独记成 {@code item}，客户端凭它分清该翻到
 * 详情页还是查 JEI。
 * <p>
 * The icon a snapshot sends for a knowledge element: an observation shows what it records, an idea one or two items
 * (the second over the bottom right), a result its item with a type badge, and a project one item. Items come from the
 * definitions' {@code icon}; a result without one falls back to what its effect makes. An item or block a trigger is
 * about is no piece of knowledge and has a kind of its own, {@code item}, by which the client tells what leads to a page
 * from what JEI looks up.
 * <p>
 * NBT: {@code kind} (observation, idea, result, project or item), {@code items} (item stacks) and, for results,
 * {@code badge} (the result type).
 */
public final class KnowledgeIconView {
    private KnowledgeIconView() {
    }

    /** The icon of an element by its identity; observations need the element itself. */
    @Nullable
    public static CompoundTag of(KnowledgeElement element) {
        return switch (element.key().kind()) {
            case OBSERVATION -> element.observation().map(o -> observation(object(o.type(), o.object()))).orElse(null);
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
        return witness != null ? of(witness) : slot(condition.slot());
    }

    /** The icon of what a slot asks for; a material tag shows its first member. */
    @Nullable
    static CompoundTag slot(LinkRule.Slot slot) {
        if (slot.materialTag().isPresent()) return slot.alternatives().isEmpty() ? null : slot(slot.alternatives().get(0));
        if (slot.kind() == KnowledgeKey.Kind.IDEA) return idea(slot.definition().orElse(null));
        if (slot.kind() == KnowledgeKey.Kind.RESULT) return result(slot.definition().orElse(null));
        return observation(target(slot).orElse(null));
    }

    private static CompoundTag observation(@Nullable ExperimentReport.Arg object) {
        return write("observation", List.of(object == null ? ItemStack.EMPTY : icon(object)), "");
    }

    /** The icon of a thing in the world as itself, rather than of what was observed about it. */
    static CompoundTag object(ExperimentReport.Arg object) {
        return item(icon(object));
    }

    static CompoundTag item(ItemStack stack) {
        return write("item", List.of(stack), "");
    }

    /** What stands for an item, block or entity, or for the first of several that has an icon. */
    private static ItemStack icon(ExperimentReport.Arg object) {
        return object.icons().stream().findFirst().orElse(ItemStack.EMPTY);
    }

    /** The item, block or entity a record has to be about, or a tag of them; empty when any object will do. */
    static Optional<ExperimentReport.Arg> target(LinkRule.Slot slot) {
        for (FieldCondition field : slot.conditions()) {
            boolean block = field.field().equals("block_object");
            if (!block && !field.field().equals("object")) continue;
            Observation.Type type = block ? Observation.Type.BLOCK : slot.observationType().orElse(Observation.Type.ITEM);
            if (field.operator() == FieldCondition.Operator.TAG && field.tag().isPresent())
                return Optional.of(ExperimentReport.Arg.tag(switch (type) {
                    case ITEM -> "item";
                    case BLOCK -> "block";
                    case ENTITY -> "entity_type";
                }, field.tag().get().toString()));
            var id = field.operator() == FieldCondition.Operator.EQ ? field.value().flatMap(ObservationValue::text).map(ResourceLocation::tryParse) : Optional.<ResourceLocation>empty();
            if (id.isPresent()) return Optional.of(object(type, id.get()));
        }
        return Optional.empty();
    }

    private static ExperimentReport.Arg object(Observation.Type type, ResourceLocation id) {
        return switch (type) {
            case ITEM -> ExperimentReport.Arg.item(id);
            case BLOCK -> ExperimentReport.Arg.block(id);
            case ENTITY -> ExperimentReport.Arg.entity(id);
        };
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
