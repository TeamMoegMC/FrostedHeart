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

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import blusunrize.immersiveengineering.api.multiblocks.TemplateMultiblock;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 研究成果卡片上的图标：定义里声明的 {@code icon} 优先；否则图纸取配方产物，建造取多方块的成形方块或触发方块，工法取
 * 第一个可用方块，没有方块时取能做该动作的工具，原型取原型物品。找不到时为空，界面改用成果类型的徽记。
 * <p>
 * The icon on a research result card: a declared {@code icon} wins; otherwise a design shows its recipe output, a
 * construction its multiblock's formed or trigger block, a procedure its first usable block or else a tool that can do
 * its action, and a prototype the prototype item. Empty when none is found, and the screen falls back to the result type's emblem.
 */
public final class ResultIcons {
    private ResultIcons() {
    }

    public static ItemStack icon(ResourceLocation resultId) {
        var definition = KnowledgeDefinitions.current().results().get(resultId);
        if (definition != null && definition.icon().isPresent()) return item(definition.icon().get());
        ResearchResult result = KnowledgeAvailability.result(resultId);
        if (result == null) return ItemStack.EMPTY;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        try {
            if (result instanceof ResearchResult.Design design) return design(design, server);
            if (result instanceof ResearchResult.Construction construction) return construction(construction, server);
            if (result instanceof ResearchResult.Procedure procedure) return procedure(procedure);
            if (result instanceof ResearchResult.Prototype prototype) return prototype(prototype);
            return ItemStack.EMPTY;
        } catch (RuntimeException unavailable) {
            // A mod's recipe or multiblock that is not loaded leaves the card on its emblem.
            return ItemStack.EMPTY;
        }
    }

    private static ItemStack design(ResearchResult.Design design, @Nullable MinecraftServer server) {
        if (server == null) return ItemStack.EMPTY;
        for (ResourceLocation id : design.recipes()) {
            var recipe = server.getRecipeManager().byKey(id);
            if (recipe.isEmpty()) continue;
            ItemStack output = recipe.get().getResultItem(server.registryAccess());
            if (!output.isEmpty()) return output.copyWithCount(1);
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack construction(ResearchResult.Construction construction, @Nullable MinecraftServer server) {
        for (ResourceLocation id : construction.multiblocks()) {
            for (MultiblockHandler.IMultiblock multiblock : MultiblockHandler.getMultiblocks()) {
                if (!multiblock.getUniqueName().equals(id) || !(multiblock instanceof TemplateMultiblock template)) continue;
                if (server != null) {
                    BlockPos trigger = template.getTriggerOffset();
                    for (var info : template.getStructure(server.overworld())) {
                        if (!info.pos().equals(trigger)) continue;
                        ItemStack stack = new ItemStack(info.state().getBlock());
                        if (!stack.isEmpty()) return stack;
                    }
                }
            }
        }
        return ItemStack.EMPTY;
    }

    /** The first usable block, else the first item that can do the first tool action, such as a prospector pick. */
    private static ItemStack procedure(ResearchResult.Procedure procedure) {
        for (ResourceLocation id : procedure.usableBlocks()) {
            ItemStack stack = block(id);
            if (!stack.isEmpty()) return stack;
        }
        for (String action : procedure.toolActions()) {
            var tools = com.teammoeg.frostedresearch.knowledge.experiment.TagMembers.tool(action);
            if (!tools.isEmpty()) return tools.get(0).icon().copyWithCount(1);
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack prototype(ResearchResult.Prototype prototype) {
        return prototype.profile().map(id -> {
            var profile = ResearchResultCatalog.current().profile(id);
            return profile == null ? null : FRContents.Items.UPGRADE_PROTOTYPE.get().create(id, profile.revision(), new UUID(0, 0));
        }).orElse(ItemStack.EMPTY);
    }

    private static ItemStack block(ResourceLocation id) {
        Block block = BuiltInRegistries.BLOCK.get(id);
        return block == null ? ItemStack.EMPTY : new ItemStack(block);
    }

    private static ItemStack item(ResourceLocation id) {
        Item item = BuiltInRegistries.ITEM.get(id);
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    /** The result's type name as the client knows it: finding, design, construction, procedure or prototype. */
    public static String type(ResourceLocation resultId) {
        ResearchResult result = KnowledgeAvailability.result(resultId);
        return result == null ? "" : result.type().token();
    }
}
