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

package com.teammoeg.frostedheart.content.town.buildings.workshop;

import java.util.*;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.chorda.client.cui.widgets.TextButton;
import com.teammoeg.frostedheart.content.town.client.board.NoticeBoardTheme;
import com.teammoeg.frostedheart.content.town.pattern.PatternData;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;

/** A configuration sheet per selected pattern, with eight visible ingredient/output limits and wheel scrolling. */
public class WorkshopScreen extends MenuPrimaryLayer<WorkshopMenu> {
    private record Row(boolean output, int index, ItemStack stack, int limit) {}
    private final WorkshopLimitBox[] limits = new WorkshopLimitBox[8];
    private final TextButton[] apply = new TextButton[8];
    private List<Row> rows = List.of();
    private int rowOffset, selected = -1;
    private CompoundTag patternIdentity = new CompoundTag();
    public WorkshopScreen(WorkshopMenu menu) {
        super(menu); setSize(176, 222); setTheme(NoticeBoardTheme.INSTANCE);
    }
    private static Component t(String key, Object... args) { return Component.translatable("workshop.frostedheart." + key, args); }
    private TextButton button(Component label, int x, int y, int w, Runnable action) {
        TextButton button = new TextButton(this, label, com.teammoeg.chorda.client.icon.CIcons.nop()) {
            @Override public void onClicked(MouseButton mouse) { action.run(); }

        };
        button.setPosAndSize(x, y, w, 14); return button;
    }
    @Override public void addChildUIElements() {
        for (int i = 0; i < menu.patternSlots(); i++) {
            final int slot = i;
            TextButton select = new TextButton(this, Component.empty(), com.teammoeg.chorda.client.icon.CIcons.nop()) {
                @Override public void onClicked(MouseButton mouse) { menu.select(slot); }
                @Override public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
                    drawBackground(g, x, y, w, h, hint);
                    int color = menu.selected() == slot ? NoticeBoardTheme.AMBER : NoticeBoardTheme.INK;
                    int center = x + w / 2;
                    for (int line = 0; line < 3; line++)
                        g.fill(center - 2 + line, y + 1 + line, center + 3 - line, y + 2 + line, color);
                }
            };
            select.setPosAndSize(8 + i * 18, 38, 16, 6);
            add(select);
        }
        for (int i = 0; i < limits.length; i++) {
            final int row = i;
            limits[i] = new WorkshopLimitBox(this, value -> {
                int index = rowOffset + row;
                if (index < rows.size()) {
                    Row target = rows.get(index); menu.setLimit(target.output, target.index, value);
                }
            });
            int columnX = 8 + (i % 2) * 84;
            int rowY = 50 + (i / 2) * 18;
            limits[i].setPosAndSize(columnX + 28, rowY, 34, 16); add(limits[i]);
            apply[i] = button(Component.literal("✓"), columnX + 64, rowY, 14, limits[i]::submit);
            add(apply[i]);
        }
    }
    @Override public void alignWidgets() {}
    @Override public void onBeforeRender() {
        super.onBeforeRender();
        CompoundTag state = menu.state(), recipe = state.getCompound("Recipe"), identity = recipe.getCompound("Pattern");
        if (selected != menu.selected() || !identity.equals(patternIdentity)) {
            selected = menu.selected(); patternIdentity = identity.copy(); rowOffset = 0;
            for (WorkshopLimitBox limit : limits) { limit.setFocused(false); limit.setLimit(-1); }
        }
        List<Row> next = new ArrayList<>();
        PatternData.read(ItemStack.of(identity)).ifPresent(pattern -> {
            int[] minimums = recipe.getIntArray("Minimums"), maximums = recipe.getIntArray("Maximums");
            for (int i = 0; i < pattern.inputs().size(); i++) if (!pattern.inputs().get(i).stack().isEmpty())
                next.add(new Row(false, i, pattern.inputs().get(i).stack(), i < minimums.length ? minimums[i] : -1));
            for (int i = 0; i < pattern.outputs().size(); i++)
                next.add(new Row(true, i, pattern.outputs().get(i), i < maximums.length ? maximums[i] : -1));
        });
        rows = List.copyOf(next);
        rowOffset = Math.min(rowOffset, maximumOffset());
        for (int i = 0; i < limits.length; i++) {
            int index = rowOffset + i;
            limits[i].setVisible(index < rows.size());
            apply[i].setVisible(index < rows.size());
            if (!limits[i].isFocused()) limits[i].setLimit(index < rows.size() ? rows.get(index).limit : -1);
        }
    }
    private int maximumOffset() {
        return Math.max(0, (rows.size() - limits.length + 1) / 2) * 2;
    }
    /** Scroll overflow by a complete two-column row without reserving a pagination bar. */
    @Override public boolean onMouseScrolled(double amount) {
        if (!isMouseOver() || getMouseY() < 46 || getMouseY() >= 124 || amount == 0) return false;
        int next = Math.max(0, Math.min(maximumOffset(), rowOffset + (amount > 0 ? -2 : 2)));
        if (next == rowOffset) return false;
        rowOffset = next;
        for (WorkshopLimitBox limit : limits) limit.setFocused(false);
        return true;
    }
    @Override public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        NoticeBoardTheme.drawBoard(g, x, y, w, h);
        NoticeBoardTheme.INSTANCE.drawPanel(g, x + 4, y + 46, w - 8, 78);
        NoticeBoardTheme.INSTANCE.drawPanel(g, x + 4, y + 136, 168, 82);
        for (var slot : menu.slots) NoticeBoardTheme.INSTANCE.drawSlot(g, x + slot.x, y + slot.y, 16, 16);
        g.drawString(getFont(), menu.getBlock().getDisplayName(), x + 8, y + 9, NoticeBoardTheme.ON_WOOD, false);
        for (int i = 0; i < limits.length; i++) {
            int index = rowOffset + i;
            if (index >= rows.size()) continue;
            Row row = rows.get(index);
            int columnX = x + 8 + (i % 2) * 84;
            int rowY = y + 50 + (i / 2) * 18;
            g.renderItem(row.stack, columnX, rowY);
            g.renderItemDecorations(getFont(), row.stack, columnX, rowY);
            g.drawString(getFont(), row.output ? "≤" : "≥", columnX + 18, rowY + 4, NoticeBoardTheme.INK, false);
        }
        g.drawString(getFont(), t("inventory"), x + 8, y + 128, NoticeBoardTheme.ON_WOOD, false);
    }
}
