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

package com.teammoeg.frostedresearch.knowledge.item;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import com.teammoeg.frostedheart.bootstrap.common.ToolCompat;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import net.minecraft.nbt.CompoundTag;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationSampling;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MilkBucketItem;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.SolidBucketItem;
import net.minecraftforge.fluids.FluidUtil;

/**
 * 检索只读取显式声明的附加字段，不复制数量与任意 NBT。
 */
public final class ItemRetrieval {
    private static final Map<ResourceLocation, Map<String, Function<ItemStack, String>>> FIELDS = new LinkedHashMap<>();

    private ItemRetrieval() {
    }

    /**
     * Register named item.* snapshot fields during common setup; no mutable ItemStack is retained.
     */
    public static void registerField(ResourceLocation item, String field, Function<ItemStack, String> collector) {
        FIELDS.computeIfAbsent(item, ignored -> new LinkedHashMap<>()).put(field, collector);
    }

    public static KnowledgeElement observe(ServerPlayer player, ItemStack original) {
        return observe(player, original, player.position());
    }

    public static KnowledgeElement observe(ServerPlayer player, ItemStack original, Vec3 location) {
        if (!canObserve(original))
            throw new IllegalArgumentException("Retrieve a physical item, not a research note");
        return sample(player, original, ObservationSampling.environment(player, location));
    }

    /** An item action payload, independent of whether the item can be actively inspected. Never learns note contents. */
    public static KnowledgeElement behaviorSample(ServerPlayer player, ItemStack original) {
        return sample(player, original, new LinkedHashMap<>());
    }

    private static KnowledgeElement sample(ServerPlayer player, ItemStack original, Map<String, ObservationValue> values) {
        return sample(original, values, new Observation.Source("item_retrieval", Optional.of(player.getUUID()), Optional.empty(), Optional.empty(), Optional.empty()));
    }

    /** Samples a real specimen with its known context, including work done for a team. */
    public static KnowledgeElement sample(ItemStack original, Map<String, ObservationValue> values, Observation.Source source) {
        if (original.isEmpty()) throw new IllegalArgumentException("Item action requires a nonempty stack");
        ItemStack sample = original.copyWithCount(1);
        ResourceLocation item = BuiltInRegistries.ITEM.getKey(sample.getItem());
        if (sample.getItem() instanceof BlockItem block)
            values.put("item_block", ObservationValue.known(BuiltInRegistries.BLOCK.getKey(block.getBlock()).toString()));
        FIELDS.getOrDefault(item, Map.of()).forEach((field, collector) -> values.put("item." + field, ObservationValue.known(collector.apply(sample.copy()))));
        CompoundTag itemData = new CompoundTag();
        KnowledgeDefinitions.current().itemRetrievalRules().values().stream().filter(rule -> rule.matches(sample))
                .forEach(rule -> itemData.merge(rule.copyAllowedData(sample)));
        for (String key : itemData.getAllKeys())
            values.put("item." + key, ObservationValue.known(itemData.get(key).toString()));
        if (hasContents(sample))
            values.put("item.filled_container", ObservationValue.known("true"));
        if (sample.canPerformAction(ToolCompat.proPick))
            values.put("item.prospector_pick", ObservationValue.known("true"));
        return KnowledgeElement.observation(new Observation(UUID.randomUUID(), Observation.Type.ITEM, item, values, source, itemData.isEmpty() ? Optional.empty() : Optional.of(itemData)));
    }

    private static boolean hasContents(ItemStack sample) {
        if (sample.getItem() instanceof MilkBucketItem || sample.getItem() instanceof MobBucketItem
                || sample.getItem() instanceof PotionItem || sample.getItem() instanceof SolidBucketItem)
            return true;
        return FluidUtil.getFluidHandler(sample).map(handler -> {
            for (int tank = 0; tank < handler.getTanks(); tank++) {
                if (!handler.getFluidInTank(tank).isEmpty()) return true;
            }
            return false;
        }).orElse(false);
    }

    public static boolean canObserve(ItemStack stack) {
        return !stack.isEmpty() && !ResearchNotes.isNote(stack);
    }
}
