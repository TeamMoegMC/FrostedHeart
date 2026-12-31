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
package com.teammoeg.frostedresearch.compat;

import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalDraw;
import com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme;
import com.teammoeg.frostedresearch.knowledge.client.ui.ResearchDossierPage;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.inputs.RecipeSlotUnderMouse;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 在同一种机器里做的几条配方，按 JEI 的版式画在札记页上：上面一行写机器的名字，页宽放得下就并排，单条比页还宽就缩小。还没学会、平时在
 * JEI 里藏起来的配方也照样画出来。
 * <p>
 * Recipes made in one kind of machine, drawn on a journal page in JEI's own layout: the machine's name above, side by
 * side where the page is wide enough, and scaled down when a single one is wider than the page. Recipes the team has not
 * learned, which JEI itself keeps hidden, are drawn all the same.
 */
final class JeiRecipeBlock implements ResearchDossierPage.Block {
    private static final int TITLE = 12, GAP = 3;

    private final Component machine;
    private final List<IRecipeLayoutDrawable<?>> layouts;
    /** One recipe with the edge JEI draws around it; every recipe of a category has the same size. */
    private final int cellW, cellH;
    private int tick;

    private JeiRecipeBlock(IRecipeCategory<?> category, List<IRecipeLayoutDrawable<?>> layouts) {
        machine = category.getTitle();
        this.layouts = layouts;
        var inner = layouts.get(0).getRect();
        var outer = layouts.get(0).getRectWithBorder();
        cellW = outer.getWidth();
        cellH = outer.getHeight();
        layouts.forEach(layout -> layout.setPosition(inner.getX() - outer.getX(), inner.getY() - outer.getY()));
    }

    /**
     * One block per machine, in the order the recipes first name them.
     *
     * @param recipes the recipes to draw; the ones JEI has a layout for are taken out of the list
     */
    static List<ResearchDossierPage.Block> of(List<ResourceLocation> recipes) {
        Map<IRecipeCategory<?>, List<IRecipeLayoutDrawable<?>>> machines = new LinkedHashMap<>();
        for (Iterator<ResourceLocation> ids = recipes.iterator(); ids.hasNext(); ) {
            var layout = JEICompat.layout(ids.next());
            if (layout.isEmpty()) continue;
            machines.computeIfAbsent(layout.get().getRecipeCategory(), ignored -> new ArrayList<>()).add(layout.get());
            ids.remove();
        }
        List<ResearchDossierPage.Block> blocks = new ArrayList<>();
        machines.forEach((category, layouts) -> blocks.add(new JeiRecipeBlock(category, layouts)));
        return blocks;
    }

    private float scale(int w) {
        return Math.min(1f, w / (float) cellW);
    }

    private int perRow(int w) {
        return Math.max(1, (w + GAP) / (cellW + GAP));
    }

    private int rowHeight(int w) {
        return (int) Math.ceil(cellH * scale(w)) + GAP;
    }

    @Override
    public int height(Font font, int w) {
        return TITLE + (layouts.size() + perRow(w) - 1) / perRow(w) * rowHeight(w) + GAP;
    }

    @Override
    public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
        // Tag materials change as they do in JEI, once a second.
        int now = Minecraft.getInstance().gui.getGuiTicks();
        if (now != tick) {
            tick = now;
            layouts.forEach(IRecipeLayoutDrawable::tick);
        }
        g.drawString(font, JournalDraw.clip(font, machine, w), x, y + 1, KnowledgeUiTheme.MUTED, false);
        float scale = scale(w);
        int hovered = mx < 0 ? -1 : index(mx, my, w);
        for (int i = 0; i < layouts.size(); i++) {
            int top = y + TITLE + i / perRow(w) * rowHeight(w);
            // A design can have dozens of recipes; those outside the window need no drawing.
            if (top + rowHeight(w) < 0 || top > g.guiHeight()) continue;
            g.pose().pushPose();
            g.pose().translate(x + i % perRow(w) * (cellW + GAP), top, 0);
            g.pose().scale(scale, scale, 1);
            layouts.get(i).drawRecipe(g, i == hovered ? localX(i, mx, w) : -1000, i == hovered ? localY(i, my, w) : -1000);
            g.pose().popPose();
        }
    }

    private int index(int mx, int my, int w) {
        int column = mx / (cellW + GAP), row = (my - TITLE) / rowHeight(w), index = row * perRow(w) + column;
        return my >= TITLE && column < perRow(w) && index < layouts.size() ? index : -1;
    }

    private int localX(int index, int mx, int w) {
        return (int) ((mx - index % perRow(w) * (cellW + GAP)) / scale(w));
    }

    private int localY(int index, int my, int w) {
        return (int) ((my - TITLE - index / perRow(w) * rowHeight(w)) / scale(w));
    }

    private Optional<IRecipeSlotDrawable> slot(int mx, int my, int w) {
        int index = index(mx, my, w);
        return index < 0 ? Optional.empty() : layouts.get(index).getSlotUnderMouse(localX(index, mx, w), localY(index, my, w))
                .map(RecipeSlotUnderMouse::slot);
    }

    @Override
    public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
        slot(mx, my, w).ifPresent(slot -> slot.getTooltip().forEach(tooltip));
    }

    /** What the slot shows at this moment, be it an item or a fluid. */
    @Override
    public Object ingredient(Font font, int mx, int my, int w) {
        return slot(mx, my, w).flatMap(IRecipeSlotDrawable::getDisplayedIngredient).map(shown -> (Object) shown.getIngredient()).orElse(null);
    }
}
