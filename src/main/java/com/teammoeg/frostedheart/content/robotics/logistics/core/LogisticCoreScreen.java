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

package com.teammoeg.frostedheart.content.robotics.logistics.core;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MenuPrimaryLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import com.teammoeg.frostedheart.content.robotics.labor.LaborInterface;
import com.teammoeg.frostedheart.content.robotics.labor.LaborType;

import net.minecraft.client.gui.GuiGraphics;

/** Displays live network counts and the existing labor level controls. */
public class LogisticCoreScreen extends MenuPrimaryLayer<LogisticCoreMenu> {
    private final LaborInterface spinner;

    public LogisticCoreScreen(LogisticCoreMenu menu) {
        super(menu);
        spinner = new LaborInterface(this, menu.laborSlot,
                (type, value) -> menu.sendMessage(LaborType.registry.idOf(type), value));
    }

    @Override
    public void addChildUIElements() {
        super.addChildUIElements();
        add(spinner);
    }

    @Override
    public void alignWidgets() {
        int width = Math.max(184, spinner.getWidth() + 20);
        setSize(width, 108 + spinner.getHeight());
        spinner.setPos((width - spinner.getWidth()) / 2, 98);
    }

    private static Component label(String key) {
        return Component.translatable("gui.frostedheart.logistic_core." + key);
    }

    @Override
    public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        g.fill(x - 5, y - 5, x + w + 5, y + h + 5, 0xFF081119);
        g.fill(x - 4, y - 4, x + w + 4, y + h + 4, 0xFF435765);
        g.fill(x - 4, y - 4, x + w + 4, y - 3, 0xFF607785);
        g.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFF111C24);
        g.fill(x, y + 96, x + w, y + h, 0xFF223039);
        var font = Minecraft.getInstance().font;
        g.fill(x, y, x + w, y + 20, 0xFF273943);
        g.fill(x, y + 19, x + w, y + 20, 0xFFCB984D);
        g.drawString(font, label("title"), x + 9, y + 6, 0xFFFFE4AD, false);
        drawRow(g, x, y + 23, w, "queued", menu.taskSize.getValue(), 0xFFFFCB78);
        drawRow(g, x, y + 41, w, "working", menu.workerSize.getValue(), 0xFF99E3CC);
        drawRow(g, x, y + 59, w, "terminals", menu.networkSize.getValue(), 0xFFACD9FF);
        g.fill(x, y + 80, x + w, y + 96, 0xFF374952);
        g.drawString(font, label("efficiency"), x + 9, y + 84, 0xFFFFE4AD, false);
    }

    private static void drawRow(GuiGraphics g, int x, int y, int w, String key, int count, int accent) {
        var font = Minecraft.getInstance().font;
        String value = Integer.toString(count);
        g.fill(x, y, x + w, y + 17, 0xFF223039);
        g.fill(x, y, x + 3, y + 17, accent);
        g.drawString(font, label(key), x + 9, y + 4, 0xFFE1E9EC, false);
        g.drawString(font, value, x + w - 9 - font.width(value), y + 4, accent, false);
    }
}
