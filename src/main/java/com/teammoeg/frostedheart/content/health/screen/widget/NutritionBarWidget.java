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

package com.teammoeg.frostedheart.content.health.screen.widget;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.teammoeg.frostedheart.util.client.FGuis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.text.DecimalFormat;

public class NutritionBarWidget extends AbstractWidget {

    public static float progress;

    private static final Font font = Minecraft.getInstance().font;
    private static final int w = 94;
    private static final int h = 24;

    private final Component icon;
    private final Component desc;
    private final int color;
    private final float min;
    private final float max;
    private float value;
    private float hoverProgress = 0.0f;

    public void setValue(float value) {
        this.value = value;
    }

    public NutritionBarWidget(int pX, int pY,float min,float max, Component icon,Component desc,int color) {
        super(pX-40, pY-h/2, w, h, Component.empty());
        this.icon = icon;
        this.desc = desc;
        this.color = color;
        this.min=Mth.clamp(min, 0, 1.2f)/1.2f;
        this.max=Mth.clamp(max, 0, 1.2f)/1.2f;
    }

    private void renderBar(GuiGraphics guiGraphics, int mouseX, int mouseY){
        int x = getX() + 22;
        int y = getY() + getHeight() / 2;
        int length = Math.round((getWidth() - 22) * progress);
        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(x - 12, y, 0);
        pose.scale(2.0f, 2.0f, 1.0f);
        guiGraphics.drawCenteredString(font, icon, 0, -font.lineHeight / 2, 0xFFFFFF);
        pose.popPose();
        guiGraphics.fill(x - 1, y - 5, x + length + 1, y + 5, 0x80000000);
        guiGraphics.fill(x, y - 4, x + length, y + 4, 0x40FFFFFF);
        guiGraphics.fill(x, y - 4, x + Math.round(length * min), y + 4, 0xB0D4A31C);
        guiGraphics.fill(x + Math.round(length * max), y - 4, x + length, y + 4, 0xB0FF1111);
        int filled = Math.round(length * Mth.clamp(value, 0, 1.2f) / 1.2f);
        guiGraphics.fill(x, y - 2, x + filled, y + 2, color);
        if(hoverProgress>0) {

            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, hoverProgress);
            DecimalFormat df = new DecimalFormat("0.0%");
            Component desc = Screen.hasShiftDown()?Component.literal(df.format(value)):this.desc;
            int fw = font.width(desc);
            RenderSystem.enableBlend();
            FGuis.fillRoundRect(guiGraphics, x, y - font.lineHeight / 2 - 3, fw + 2, font.lineHeight + 5, 0.2f, 0x80000000);
            RenderSystem.disableBlend();
            guiGraphics.drawString(font, desc, x + 2, y - font.lineHeight / 2, 0xFFFFFF);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        }

    }

    @Override
    protected void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float v) {

        hoverProgress = isHovered()?Math.min(hoverProgress + 0.05f, 1.0f):Math.max(hoverProgress - 0.05f, 0.0f);

        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, progress);
        renderBar(guiGraphics,mouseX,mouseY);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {

    }
}
