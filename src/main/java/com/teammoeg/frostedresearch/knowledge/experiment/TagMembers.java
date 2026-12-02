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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.chorda.util.CDistHelper;
import com.teammoeg.frostedresearch.FRMain;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 标签与工具类型里具体有哪些东西：名字和图标，按标签里的顺序。服务端和客户端都能用，客户端的标签由原版同步，不另发数据。
 * <p>
 * The concrete things behind a tag or a tool action: a name and an icon each, in tag order. Works on both sides; the
 * client's tags come from vanilla's own sync, so nothing extra is sent. Cached until the tags reload.
 */
@Mod.EventBusSubscriber(modid = FRMain.MODID)
public final class TagMembers {
    /**
     * @param icon 图标，没有对应物品时为空 / the icon, empty when nothing stands for it
     */
    public record Member(Component name, ItemStack icon) {
    }

    private static final Map<String, List<Member>> CACHE = new ConcurrentHashMap<>();

    private TagMembers() {
    }

    /**
     * 一个标签的成员。{@code registry} 是 {@code item}、{@code block}、{@code entity_type} 或 {@code worldgen.biome}。
     * The members of a tag in {@code item}, {@code block}, {@code entity_type} or {@code worldgen.biome}.
     */
    public static List<Member> of(String registry, ResourceLocation id) {
        return CACHE.computeIfAbsent(registry + "#" + id, ignored -> resolve(registry, id));
    }

    /**
     * Every item that can do a tool action, e.g. each prospector pick for {@code prospector_pick}.
     */
    public static List<Member> tool(String action) {
        return CACHE.computeIfAbsent("~tool#" + action, ignored -> {
            ToolAction wanted = ToolAction.get(action);
            List<Member> out = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) {
                ItemStack stack = new ItemStack(item);
                if (stack.canPerformAction(wanted)) out.add(new Member(item.getDescription(), stack));
            }
            return List.copyOf(out);
        });
    }

    public static Optional<Member> item(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id).filter(item -> item != Items.AIR).map(item -> new Member(item.getDescription(), new ItemStack(item)));
    }

    public static Optional<Member> block(ResourceLocation id) {
        return BuiltInRegistries.BLOCK.getOptional(id).map(TagMembers::block);
    }

    public static Optional<Member> entity(ResourceLocation id) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(id).map(TagMembers::entity);
    }

    private static Member block(Block block) {
        return new Member(block.getName(), blockIcon(block));
    }

    private static Member entity(EntityType<?> type) {
        SpawnEggItem egg = SpawnEggItem.byId(type);
        return new Member(type.getDescription(), egg == null ? ItemStack.EMPTY : new ItemStack(egg));
    }

    /**
     * A block's item, or a fluid's bucket for fluids such as water.
     */
    public static ItemStack blockIcon(Block block) {
        Item item = block.asItem();
        if (item == Items.AIR && block instanceof LiquidBlock liquid) item = liquid.getFluid().getBucket();
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private static List<Member> resolve(String registry, ResourceLocation id) {
        List<Member> out = new ArrayList<>();
        switch (registry) {
            case "item" -> BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, id))
                    .ifPresent(set -> set.forEach(holder -> out.add(new Member(holder.value().getDescription(), new ItemStack(holder.value())))));
            case "block" -> BuiltInRegistries.BLOCK.getTag(TagKey.create(Registries.BLOCK, id))
                    .ifPresent(set -> set.forEach(holder -> out.add(block(holder.value()))));
            case "entity_type" -> BuiltInRegistries.ENTITY_TYPE.getTag(TagKey.create(Registries.ENTITY_TYPE, id))
                    .ifPresent(set -> set.forEach(holder -> out.add(entity(holder.value()))));
            case "worldgen.biome" -> {
                // Biomes live in the world's own registry, which the client gets from the server it joined.
                var access = biomes();
                if (access != null)
                    access.getTag(TagKey.create(Registries.BIOME, id)).ifPresent(set -> set.forEach(holder ->
                            holder.unwrapKey().ifPresent(key -> out.add(new Member(Component.translatable("biome." + key.location().getNamespace()
                                    + "." + key.location().getPath()), ItemStack.EMPTY)))));
            }
            default -> {
            }
        }
        return List.copyOf(out);
    }

    private static net.minecraft.core.Registry<Biome> biomes() {
        try {
            return CDistHelper.getAccess().registryOrThrow(Registries.BIOME);
        } catch (RuntimeException notInAWorld) {
            return null;
        }
    }

    @SubscribeEvent
    public static void tagsUpdated(TagsUpdatedEvent event) {
        CACHE.clear();
    }
}
