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

package com.teammoeg.chorda.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * Shared rendering for a 16-pixel item icon with a quantity independent of stack size.
 * Backgrounds, tooltips, input and quantity formatting remain with the caller.
 * Icon and count passes are separate so grids can submit all counts together.
 */
public final class VirtualItemRenderer {
    private VirtualItemRenderer() {
    }

    /**
     * Draws the icon and non-count decorations without displaying the stack's own count.
     *
     * @param graphics GUI drawing context
     * @param font font used by item decoration handlers
     * @param stack display item; its count is never changed
     * @param x icon left in GUI pixels
     * @param y icon top in GUI pixels
     */
    public static void drawItem(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        graphics.renderItem(stack, x, y);
        CGuiHelper.renderItemDecorationsWithoutCount(graphics, font, stack, x, y);
    }

    /**
     * Queues a white, shadowed count anchored by its right edge and line-box bottom.
     * Labels wider than 16 GUI pixels use at most 80% scale and shrink further to fit.
     * Does not flush: callers submit once after their count pass, before other drawing.
     *
     * @param graphics GUI drawing context
     * @param font count font
     * @param label already formatted quantity; callers control units and whether one is shown
     * @param right right edge before the shadow, in GUI pixels
     * @param bottom bottom of the unscaled font line box, in GUI pixels
     * @param z depth offset relative to the current pose
     */
    public static void drawCount(GuiGraphics graphics, Font font, FormattedCharSequence label,
            float right, float bottom, float z) {
        int width = font.width(label);
        float scale = width > 16 ? Math.min(0.8F, 16F / width) : 1F;
        graphics.pose().pushPose();
        graphics.pose().translate(right - width * scale, bottom - font.lineHeight * scale, z);
        graphics.pose().scale(scale, scale, 1F);
        font.drawInBatch(label, 0, 0, 0xFFFFFFFF, true,
                graphics.pose().last().pose(), graphics.bufferSource(),
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        graphics.pose().popPose();
    }
}
