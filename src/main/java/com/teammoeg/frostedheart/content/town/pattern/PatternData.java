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

package com.teammoeg.frostedheart.content.town.pattern;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;

/** Reader for the version-one town work order format, independent of its recording menu. */
public final class PatternData {
    private PatternData() {}
    /** A tag, when present, replaces exact stack matching but preserves the input count. */
    public record Input(ItemStack stack, Optional<ResourceLocation> tag) {
        public boolean matches(ItemStack candidate) {
            return tag.map(id -> candidate.is(TagKey.create(Registries.ITEM, id)))
                .orElseGet(() -> ItemStack.isSameItemSameTags(stack, candidate));
        }
    }
    /** Slots include empty cells so shaped recipe geometry survives persistence. */
    public record Recorded(ResourceLocation type, ResourceLocation recipe, List<Input> inputs, List<ItemStack> outputs) {}
    public static Optional<Recorded> read(ItemStack stack) {
        if (stack.getTag() == null || !stack.getTag().contains(PatternItem.DATA, Tag.TAG_COMPOUND)) return Optional.empty();
        CompoundTag data = stack.getTag().getCompound(PatternItem.DATA);
        ResourceLocation type = ResourceLocation.tryParse(data.getString("Type"));
        ResourceLocation recipe = ResourceLocation.tryParse(data.getString("Recipe"));
        if (data.getInt("Version") != 1 || type == null || recipe == null) return Optional.empty();
        List<Input> inputs = new ArrayList<>();
        ListTag raw = data.getList("Inputs", Tag.TAG_COMPOUND);
        for (int i = 0; i < raw.size(); i++) {
            CompoundTag input = raw.getCompound(i);
            String tag = input.getString("Tag");
            inputs.add(new Input(ItemStack.of(input.getCompound("Stack")), tag.isEmpty()
                ? Optional.empty() : Optional.ofNullable(ResourceLocation.tryParse(tag))));
        }
        List<ItemStack> outputs = new ArrayList<>();
        raw = data.getList("Outputs", Tag.TAG_COMPOUND);
        for (int i = 0; i < raw.size(); i++) outputs.add(ItemStack.of(raw.getCompound(i)));
        return Optional.of(new Recorded(type, recipe, List.copyOf(inputs), List.copyOf(outputs)));
    }
}
