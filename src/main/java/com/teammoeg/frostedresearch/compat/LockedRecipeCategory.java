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

package com.teammoeg.frostedresearch.compat;

import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.client.LockedRecipeIndex;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalDraw;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * JEI 中“还没学会的配方”分类：查看一个物品的配方时，说明还有几个合成它的配方被知识锁住。
 * 用自己的分类而不是 JEI 的信息页，是为了不带滚动框、按需要排版。
 * <p>
 * JEI category telling the player, on an item's recipe page, how many recipes for it are still locked by knowledge.
 * A category of our own instead of JEI's information page, which always draws a scroll box.
 */
public final class LockedRecipeCategory extends AbstractRecipeCategory<LockedRecipeCategory.Notice> {
    public static final RecipeType<Notice> TYPE = RecipeType.create(FRMain.MODID, "locked_recipes", Notice.class);
    private static final int WIDTH = 150;
    private static final int SLOT_Y = 1;
    private static final int TEXT_Y = 24;
    private static final int LINE_HEIGHT = 10;
    private static final int MAX_LINES = 3;
    private static final int TEXT_COLOR = 0xFF404040;

    /**
     * One output that still has locked recipes. The count is read when drawn, so the notice stays valid as it changes.
     */
    public record Notice(LockedRecipeIndex.OutputKey key, ItemStack output) {
    }

    public LockedRecipeCategory(IGuiHelper guiHelper) {
        super(TYPE, Component.translatable("gui.frostedresearch.locked.recipes.category"),
                guiHelper.createDrawableItemStack(new ItemStack(FRContents.Blocks.DRAWING_DESK.get())),
                WIDTH, TEXT_Y + LINE_HEIGHT * MAX_LINES);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Notice notice, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.OUTPUT, (WIDTH - 16) / 2, SLOT_Y)
                .setStandardSlotBackground()
                .addItemStack(notice.output());
    }

    @Override
    public void draw(Notice notice, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        LockedRecipeIndex.Entry entry = LockedRecipeIndex.entries().get(notice.key());
        if (entry == null) return;
        Font font = Minecraft.getInstance().font;
        List<FormattedCharSequence> lines = JournalDraw.wrap(font,
                Component.translatable("gui.frostedresearch.locked.recipes.info", entry.lockedRecipes()), WIDTH);
        int y = TEXT_Y;
        for (FormattedCharSequence line : lines.subList(0, Math.min(lines.size(), MAX_LINES))) {
            graphics.drawString(font, line, (WIDTH - font.width(line)) / 2, y, TEXT_COLOR, false);
            y += LINE_HEIGHT;
        }
    }
}
