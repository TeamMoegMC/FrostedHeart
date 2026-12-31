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
package com.teammoeg.frostedresearch.knowledge.client.ui;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.icon.CIcons.CTextureIcon;
import com.teammoeg.frostedresearch.compat.ResearchJeiBridge;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeEffectTexts;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeIcon;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;

import javax.annotation.Nullable;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;
import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.*;

/**
 * 一条知识的详情：正文、观察的细节和来源，成果再按类型画出它解锁的内容——设计画配方，建造画多方块，发现、流程和改良各写一行行的图标与
 * 说明。编辑模式下，想法还列出能得到它的联络和触发，以及它开启的研究项目。札记右页和脉络图里点开的卡片都用它。解锁的内容全部来自成果
 * 定义和已有的名字，不需要为单个成果另写文字。
 * <p>
 * The page of one piece of knowledge: its text, what an observation measured and where it came from, then what a result
 * unlocks, drawn by its type: a design its recipes, a construction its multiblock, and a finding, procedure or prototype
 * a line of icon and words each. In the edit mode an idea also lists the links and triggers that can give it and the
 * projects it opens. The journal's right page and the sheet over the relations graph both use it. All of it
 * comes from the result's definition and from names that already exist, so no result needs words of its own here.
 */
public final class KnowledgeDetailPage {
    private final ResearchDossierPage page;
    private final Consumer<KnowledgeKey> openKnowledge;
    private final Consumer<String> openResearch;
    /** Recipes and multiblocks take work to prepare and keep turning, so they outlive a rebuild of the same page. */
    private ResearchResult pictured;
    private List<ResearchDossierPage.Block> pictures = List.of();

    /**
     * @param openKnowledge where another idea or result named on the page leads
     * @param openResearch  where a project named on the page leads, by its id
     */
    public KnowledgeDetailPage(ResearchDossierPage page, Consumer<KnowledgeKey> openKnowledge, Consumer<String> openResearch) {
        this.page = page;
        this.openKnowledge = openKnowledge;
        this.openResearch = openResearch;
    }

    /** @param status how the entry stands, when that needs saying; otherwise empty */
    public void show(KnowledgeJournalData data, KnowledgeJournalData.Entry entry, Component status) {
        page.begin("entry/" + entry.key());
        page.paragraph(entry.body(), INK);
        entry.summary().forEach(line -> page.paragraph(line, INK));
        entry.details().forEach(line -> page.paragraph(line, MUTED));
        if (entry.owned()) {
            page.paragraph(KnowledgePresentation.source(entry.source()), MUTED);
            cameFrom(data, entry.key());
        }
        page.paragraph(status, AMBER);
        if (entry.effect() != null) effect(entry.effect());
        var definition = data.definitions.get(entry.key());
        if (definition != null) definition(data, definition);
    }

    /** What an idea really came from: the notes that were linked, or what its trigger found the team to know. */
    private void cameFrom(KnowledgeJournalData data, KnowledgeKey idea) {
        for (var relation : data.relations)
            if (!relation.research() && relation.outputs().contains(idea))
                page.chips(Component.empty(), relation.inputs().stream().distinct().map(key -> chip(data, key)).toList(), "+");
        var origin = data.origins.get(idea);
        if (origin == null) return;
        // What was also the trigger itself need not be named twice.
        page.chips(t("research.prerequisites"), chips(data, origin.required().stream().filter(term -> origin.triggers().stream()
                .noneMatch(trigger -> trigger.terms().contains(term))).toList()), "+");
        origin.triggers().stream().filter(trigger -> data.editing || trigger.named()).forEach(trigger -> trigger(data, trigger));
    }

    /** Every link, trigger and experiment that can give an idea, and the projects it opens; a part that has none says so. */
    private void definition(KnowledgeJournalData data, KnowledgeJournalData.Origin origin) {
        part(t("link.try"), JournalIcons.EMBLEM_LINK, origin.links().isEmpty());
        for (var link : origin.links()) {
            page.chips(Component.empty(), chips(data, link.terms()), "+");
            page.chips(t("research.optional"), chips(data, link.optional()), "/");
        }
        part(t("graph.project"), JournalIcons.EMBLEM_RESEARCH, origin.projects().isEmpty());
        page.chips(Component.empty(), projects(data, origin.projects()), "");
        part(t("origin.trigger"), JournalIcons.EMBLEM_HINT, origin.required().isEmpty() && origin.triggers().isEmpty() && origin.reviews().isEmpty());
        page.chips(t("research.prerequisites"), chips(data, origin.required()), "+");
        origin.triggers().forEach(trigger -> trigger(data, trigger));
        // An experiment that shows something else than expected.
        page.chips(t("research.experiment"), projects(data, origin.reviews()), "/");
        if (!origin.triggers().isEmpty() && origin.chance() < 1) page.paragraph(t("origin.chance", percent(origin.chance())), INK);
        origin.bonuses().forEach(bonus -> page.chips(t("origin.bonus", percent(bonus.amount())), chips(data, bonus.terms()), "/"));
    }

    private void trigger(KnowledgeJournalData data, KnowledgeJournalData.Origin.Trigger trigger) {
        // Several actions may share one chance; the count follows the verb.
        Component verb = trigger.batch() > 1 ? trigger.verb().copy().append(" ×" + trigger.batch()) : trigger.verb();
        if (trigger.terms().isEmpty()) page.paragraph(verb, INK);
        else page.chips(verb, chips(data, trigger.terms()), "+");
    }

    private List<ResearchDossierPage.Chip> projects(KnowledgeJournalData data, List<String> ids) {
        return data.creativeProjects.stream().filter(project -> ids.contains(project.id())).map(project ->
                new ResearchDossierPage.Chip(project.glyph(), project.title(), List.of(), () -> openResearch.accept(project.id()))).toList();
    }

    /** A note by its title; one that is gone has only that it once was. */
    private ResearchDossierPage.Chip chip(KnowledgeJournalData data, KnowledgeKey key) {
        var entry = data.entry(key);
        return entry == null ? new ResearchDossierPage.Chip(KnowledgeIcon.NONE, data.title(key), List.of(t("graph.old_record")), null)
                : new ResearchDossierPage.Chip(entry.glyph(), entry.title(), List.of(), () -> openKnowledge.accept(key));
    }

    private void part(Component title, CTextureIcon emblem, boolean none) {
        page.gap(3);
        page.heading(title, emblem);
        if (none) page.paragraph(Component.literal("—"), MUTED);
    }

    private List<ResearchDossierPage.Chip> chips(KnowledgeJournalData data, List<KnowledgeJournalData.Origin.Term> terms) {
        return chips(data, terms, openKnowledge);
    }

    /** What a condition asks for, by icon and name; a piece of knowledge the reader can open leads there. */
    public static List<ResearchDossierPage.Chip> chips(KnowledgeJournalData data, List<KnowledgeJournalData.Origin.Term> terms,
                                                       Consumer<KnowledgeKey> open) {
        return terms.stream().map(term -> new ResearchDossierPage.Chip(term.glyph(), term.name(), term.detail(),
                opening(data, term.key(), open))).toList();
    }

    /** Opens the page of a piece of knowledge; null when the reader has none of it. */
    @Nullable
    public static Runnable opening(KnowledgeJournalData data, @Nullable KnowledgeKey key, Consumer<KnowledgeKey> open) {
        return data.entry(key) == null ? null : () -> open.accept(key);
    }

    /** Chances can be far below one percent, so this keeps three significant digits rather than a fixed scale. */
    private static String percent(double value) {
        return new BigDecimal(value * 100).round(new MathContext(3)).stripTrailingZeros().toPlainString() + "%";
    }

    private void effect(ResearchResult result) {
        if (!result.equals(pictured)) {
            pictured = result;
            pictures = result instanceof ResearchResult.Design design ? recipes(design.recipes())
                    : result instanceof ResearchResult.Construction construction ? multiblocks(construction.multiblocks()) : List.of();
        }
        if (result instanceof ResearchResult.Design) {
            section("crafting", JournalIcons.EMBLEM_DESIGN, !pictures.isEmpty());
        } else if (result instanceof ResearchResult.Construction) {
            section("building", JournalIcons.EMBLEM_CONSTRUCTION, !pictures.isEmpty());
        } else if (result instanceof ResearchResult.Finding finding) {
            section("view", JournalIcons.EMBLEM_FINDING, !finding.views().isEmpty());
            for (var view : finding.views()) {
                var text = KnowledgeEffectTexts.view(view);
                row(KnowledgeIcon.observation(text.icon()), text.name(), "finding");
            }
        } else if (result instanceof ResearchResult.Procedure procedure) {
            section("use", JournalIcons.EMBLEM_PROCEDURE, !procedure.toolActions().isEmpty() || !procedure.usableBlocks().isEmpty());
            procedure.toolActions().forEach(action -> row(ExperimentReport.Arg.tool(action)));
            procedure.usableBlocks().forEach(block -> row(ExperimentReport.Arg.block(block)));
        } else if (result instanceof ResearchResult.Prototype prototype) {
            section("stats", JournalIcons.EMBLEM_PROTOTYPE, !prototype.modifiers().isEmpty());
            prototype.modifiers().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(modifier ->
                    page.line(KnowledgeEffectTexts.modifier(modifier.getKey(), modifier.getValue()), JournalIcons.EMBLEM_PROTOTYPE, INK));
        }
        pictures.forEach(page::block);
    }

    private void section(String effect, CTextureIcon emblem, boolean shown) {
        if (!shown) return;
        page.gap(3);
        page.heading(Component.translatable("gui.frostedresearch.effect." + effect), emblem);
    }

    /** One tool or block a procedure lets the team use, by the name it has everywhere else. */
    private void row(ExperimentReport.Arg thing) {
        var icons = thing.icons();
        row(KnowledgeIcon.item(icons.isEmpty() ? ItemStack.EMPTY : icons.get(0)), thing.component(), "procedure");
    }

    /** One line of icon and name; without an icon of its own it shows the result's {@code type}. */
    private void row(KnowledgeIcon icon, Component name, String type) {
        page.chips(Component.empty(), List.of(new ResearchDossierPage.Chip(
                icon.first().isEmpty() ? KnowledgeIcon.result(ItemStack.EMPTY, type) : icon, name)), "");
    }

    /** JEI's own layouts where it has them; any other recipe as its materials and what they make. */
    private static List<ResearchDossierPage.Block> recipes(List<ResourceLocation> recipes) {
        List<ResourceLocation> rest = new ArrayList<>(recipes);
        List<ResearchDossierPage.Block> blocks = new ArrayList<>(ResearchJeiBridge.recipeBlocks(rest));
        var level = Minecraft.getInstance().level;
        for (ResourceLocation id : rest) {
            var recipe = level == null ? null : level.getRecipeManager().byKey(id).orElse(null);
            blocks.add(recipe == null ? new RecipeLine(List.of(), ItemStack.EMPTY, Component.literal(id.toString()))
                    : RecipeLine.of(recipe, recipe.getResultItem(level.registryAccess())));
        }
        return List.copyOf(blocks);
    }

    private static List<ResearchDossierPage.Block> multiblocks(List<ResourceLocation> multiblocks) {
        List<ResearchDossierPage.Block> blocks = new ArrayList<>();
        for (ResourceLocation id : multiblocks) {
            var multiblock = MultiblockHandler.getByUniqueName(id);
            blocks.add(multiblock == null ? new RecipeLine(List.of(), ItemStack.EMPTY, Component.literal(id.toString()))
                    : new MultiblockBlock(multiblock));
        }
        return List.copyOf(blocks);
    }

    /**
     * 一条配方写成一行：材料的图标、箭头、成品的图标和名字。标签材料的图标按秒轮换。
     * <p>
     * A recipe as one line: its materials, an arrow, and the icon and name of what they make. A tag's icon changes by the
     * second.
     */
    private record RecipeLine(List<List<ItemStack>> materials, ItemStack product, Component name) implements ResearchDossierPage.Block {
        private static final int CELL = 18, ROW = 20;

        static RecipeLine of(Recipe<?> recipe, ItemStack product) {
            List<List<ItemStack>> materials = new ArrayList<>();
            for (Ingredient ingredient : recipe.getIngredients()) {
                if (ingredient.isEmpty()) continue;
                List<ItemStack> choices = List.of(ingredient.getItems());
                // The same material in several cells is written once, with its count.
                var same = materials.stream().filter(other -> sameItems(other, choices)).findFirst().orElse(null);
                if (same != null) same.forEach(stack -> stack.grow(1));
                else materials.add(choices.stream().map(ItemStack::copy).toList());
            }
            return new RecipeLine(List.copyOf(materials), product, product.getHoverName());
        }

        private static boolean sameItems(List<ItemStack> a, List<ItemStack> b) {
            if (a.size() != b.size()) return false;
            for (int i = 0; i < a.size(); i++) if (!ItemStack.isSameItemSameTags(a.get(i), b.get(i))) return false;
            return true;
        }

        private static ItemStack current(List<ItemStack> choices) {
            return choices.isEmpty() ? ItemStack.EMPTY : choices.get((int) (System.currentTimeMillis() / 1000 % choices.size()));
        }

        private int perRow(int width) {
            return Math.max(1, width / CELL);
        }

        private int materialRows(int width) {
            return (materials.size() + perRow(width) - 1) / perRow(width);
        }

        @Override
        public int height(Font font, int width) {
            return materialRows(width) * CELL + ROW + 4;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            for (int i = 0; i < materials.size(); i++) {
                int ix = x + i % perRow(w) * CELL, iy = y + i / perRow(w) * CELL;
                ItemStack stack = current(materials.get(i));
                g.renderFakeItem(stack, ix, iy);
                g.renderItemDecorations(font, stack, ix, iy);
            }
            int py = y + materialRows(w) * CELL, tx = x;
            if (!product.isEmpty()) {
                g.drawString(font, "→", x + 2, py + 5, MUTED, false);
                g.renderFakeItem(product, x + 14, py + 1);
                g.renderItemDecorations(font, product, x + 14, py + 1);
                tx += 34;
            }
            g.drawString(font, JournalDraw.clip(font, name, w - (tx - x)), tx, py + 5, product.isEmpty() ? MUTED : INK, false);
        }

        /** The material there; below them, the line of the product. */
        @Override
        public ItemStack ingredient(Font font, int mx, int my, int w) {
            int row = my / CELL, index = row * perRow(w) + mx / CELL;
            if (row >= materialRows(w)) return product.isEmpty() ? null : product;
            return mx / CELL < perRow(w) && index < materials.size() ? current(materials.get(index)) : null;
        }

        @Override
        public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
            ItemStack material = my / CELL < materialRows(w) ? ingredient(font, mx, my, w) : null;
            if (material != null) tooltip.accept(material.getHoverName());
        }
    }
}
