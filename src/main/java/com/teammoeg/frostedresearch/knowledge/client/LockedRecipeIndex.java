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

import com.teammoeg.frostedresearch.knowledge.LockedRecipeHints;
import com.teammoeg.frostedresearch.knowledge.LockedRecipeHints.Kind;
import com.teammoeg.frostedresearch.knowledge.LockedRecipeHints.Need;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 按产出物品归并队伍尚未掌握的配方，供 JEI 信息页和物品提示使用。数据来自服务端随知识快照发来的
 * {@link LockedRecipeHints#VIEW_KEY}，知识名是否写出已由服务端按队伍的发现情况决定。
 * <p>
 * The team's locked recipes grouped by output item, for JEI information pages and item tooltips. The server sends the
 * hints with the knowledge snapshot and has already decided which requirements may be named.
 */
public final class LockedRecipeIndex {
    /**
     * An output item, matched by item and exact NBT.
     */
    public record OutputKey(Item item, @Nullable CompoundTag tag) {
        public static OutputKey of(ItemStack stack) {
            return new OutputKey(stack.getItem(), stack.getTag() == null ? null : stack.getTag().copy());
        }
    }

    /**
     * All locked recipes producing one output.
     */
    public record Entry(ItemStack display, int lockedRecipes, List<Need> needs) {
        /**
         * Lines for the JEI information page; equal lines mean an unchanged page.
         */
        public List<Component> infoLines() {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("gui.frostedresearch.locked_recipes.info", lockedRecipes));
            for (Need need : needs) lines.add(needLine(need));
            return lines;
        }

        public void appendTooltip(List<Component> tooltip) {
            tooltip.add(Component.translatable("gui.frostedresearch.locked_recipes.tooltip", lockedRecipes)
                    .withStyle(ChatFormatting.GRAY));
            for (Need need : needs)
                tooltip.add(Component.literal("  ").append(needLine(need)).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static long builtSerial = -1;
    @Nullable
    private static RecipeManager builtRecipes;
    private static Map<OutputKey, Entry> index = Map.of();

    private LockedRecipeIndex() {
    }

    /**
     * The current index, rebuilt after a new knowledge snapshot or recipe reload.
     */
    public static synchronized Map<OutputKey, Entry> entries() {
        var level = Minecraft.getInstance().level;
        if (level == null) return Map.of();
        RecipeManager recipes = level.getRecipeManager();
        if (builtSerial != KnowledgeClientState.serial() || builtRecipes != recipes) {
            index = build(KnowledgeClientState.snapshot(), recipes, level.registryAccess());
            builtSerial = KnowledgeClientState.serial();
            builtRecipes = recipes;
        }
        return index;
    }

    /**
     * Hints for a hovered stack; a stack with extra NBT falls back to the plain item's entry.
     */
    public static Optional<Entry> find(ItemStack stack) {
        if (stack.isEmpty()) return Optional.empty();
        Map<OutputKey, Entry> all = entries();
        if (all.isEmpty()) return Optional.empty();
        Entry exact = all.get(OutputKey.of(stack));
        if (exact != null || !stack.hasTag()) return Optional.ofNullable(exact);
        return Optional.ofNullable(all.get(new OutputKey(stack.getItem(), null)));
    }

    public static synchronized void reset() {
        builtSerial = -1;
        builtRecipes = null;
        index = Map.of();
    }

    static Map<OutputKey, Entry> build(CompoundTag view, RecipeManager recipes, RegistryAccess access) {
        record Builder(ItemStack display, int[] count, Set<Need> needs) {
        }
        Map<OutputKey, Builder> builders = new LinkedHashMap<>();
        for (Tag raw : view.getList(LockedRecipeHints.VIEW_KEY, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("recipe"));
            if (id == null) continue;
            ItemStack output;
            try {
                output = recipes.byKey(id).map(recipe -> recipe.getResultItem(access)).orElse(ItemStack.EMPTY);
            } catch (RuntimeException exception) {
                continue; // Some special recipes cannot name a fixed result.
            }
            if (output == null || output.isEmpty()) continue;
            Builder builder = builders.computeIfAbsent(OutputKey.of(output),
                    key -> new Builder(output.copyWithCount(1), new int[1], new LinkedHashSet<>()));
            builder.count()[0]++;
            ListTag needs = entry.getList("needs", Tag.TAG_COMPOUND);
            for (Tag need : needs) {
                CompoundTag tag = (CompoundTag) need;
                Kind kind = Kind.byId(tag.getString("kind"));
                builder.needs().add(new Need(kind, kind == Kind.UNKNOWN ? "" : tag.getString("title")));
            }
        }
        Map<OutputKey, Entry> result = new LinkedHashMap<>();
        builders.forEach((key, builder) -> {
            List<Need> needs = new ArrayList<>();
            builder.needs().stream().filter(need -> need.kind() != Kind.UNKNOWN).forEach(needs::add);
            if (needs.isEmpty() || builder.needs().stream().anyMatch(need -> need.kind() == Kind.UNKNOWN))
                needs.add(new Need(Kind.UNKNOWN, ""));
            result.put(key, new Entry(builder.display(), builder.count()[0], List.copyOf(needs)));
        });
        return Map.copyOf(result);
    }

    private static Component needLine(Need need) {
        return switch (need.kind()) {
            case RESULT ->
                    Component.translatable("gui.frostedresearch.locked_recipes.result", KnowledgePresentation.text(need.title()));
            case STAGE ->
                    Component.translatable("gui.frostedresearch.locked_recipes.stage", KnowledgePresentation.text(need.title()));
            case UNKNOWN -> Component.translatable("gui.frostedresearch.locked_recipes.unknown");
        };
    }
}
