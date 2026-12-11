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

package com.teammoeg.frostedresearch.knowledge.client.ui;

import com.teammoeg.chorda.client.CInputHelper.Cursor;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.icon.CIcons.CTextureIcon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * 研究详情「阶段任务」页的可点击任务卡片列表：每张卡片展示任务类型徽章、名称、状态/进度与勾选状态，点击即可切换。
 * <p>
 * Interactive checklist cards for a research stage's requirements. Clicking any card selects it directly.
 */
public final class ResearchTaskList extends UIElement {
    public record Item(
            Component title,
            Component progress,
            @Nullable CTextureIcon emblem,
            boolean satisfied,
            boolean optional,
            boolean selectable,
            float ratio) {
    }

    private static final int ROW_H = 22;
    private List<Item> items = List.of();
    private int selectedIndex;
    private int scroll;
    private final IntConsumer onSelect;

    public ResearchTaskList(UIElement parent, IntConsumer onSelect) {
        super(parent);
        this.onSelect = onSelect;
    }

    public void items(List<Item> items, int selectedIndex) {
        this.items = List.copyOf(items);
        this.selectedIndex = selectedIndex;
        int visible = Math.max(1, getHeight() / ROW_H);
        int max = Math.max(0, this.items.size() - visible);
        if (selectedIndex < scroll) scroll = selectedIndex;
        else if (selectedIndex >= scroll + visible) scroll = selectedIndex - visible + 1;
        scroll = Mth.clamp(scroll, 0, max);
    }

    /**
     * Preferred compact height for the incoming cards, up to {@code maxRows}.
     */
    public static int preferredHeight(int itemCount, int maxRows) {
        return Math.min(itemCount, Math.max(1, maxRows)) * ROW_H + 2;
    }

    private int hovered() {
        if (!isMouseOver()) return -1;
        int idx = scroll + (int) (getMouseY() / ROW_H);
        return idx >= 0 && idx < items.size() ? idx : -1;
    }

    @Override
    public Cursor getCursor() {
        int h = hovered();
        return h >= 0 && items.get(h).selectable() ? Cursor.HAND : super.getCursor();
    }

    @Override
    public boolean onMouseScrolled(double delta) {
        if (!isMouseOver()) return false;
        int visible = Math.max(1, getHeight() / ROW_H);
        scroll = Mth.clamp(scroll - (int) Math.signum(delta), 0, Math.max(0, items.size() - visible));
        return true;
    }

    @Override
    public boolean onMousePressed(MouseButton button) {
        if (!isMouseOver() || button != MouseButton.LEFT) return false;
        int idx = hovered();
        if (idx >= 0 && items.get(idx).selectable()) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.05f));
            onSelect.accept(idx);
            return true;
        }
        return false;
    }

    @Override
    public void getTooltip(TooltipBuilder tooltip) {
        int idx = hovered();
        if (idx >= 0) {
            Item item = items.get(idx);
            tooltip.accept(item.title());
            if (!item.progress().getString().isBlank()) tooltip.accept(item.progress());
        }
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        if (items.isEmpty()) return;
        int visible = Math.max(1, h / ROW_H);
        boolean hasBar = items.size() > visible;
        int cardW = w - (hasBar ? 6 : 0);
        int hover = hovered();
        g.enableScissor(x, y, x + w, y + h);
        for (int i = scroll; i < items.size() && (i - scroll) * ROW_H < h; i++) {
            Item item = items.get(i);
            int ry = y + (i - scroll) * ROW_H;
            boolean sel = i == selectedIndex && item.selectable();
            int accent = item.satisfied() ? KnowledgeUiTheme.PINE : sel ? KnowledgeUiTheme.ACCENT : KnowledgeUiTheme.BRASS;

            if (sel) {
                JournalIcons.PAGE_CARD.draw(g, x, ry, cardW, ROW_H - 1);
                g.fill(x + 1, ry + 2, x + 4, ry + ROW_H - 3, accent);
            } else {
                JournalIcons.PAGE_RECESS.draw(g, x, ry, cardW, ROW_H - 2);
                if (i == hover && item.selectable()) {
                    g.fill(x + 1, ry + 1, x + cardW - 1, ry + ROW_H - 2, KnowledgeUiTheme.HOVER_WASH);
                }
                g.fill(x + 1, ry + 2, x + 3, ry + ROW_H - 4, accent);
            }

            // Status check or emblem
            int cx = x + 6;
            if (item.satisfied()) {
                JournalIcons.MINI_CHECK_ON.draw(g, cx, ry + 4, 12, 12);
                cx += 14;
            } else if (item.emblem() != null) {
                item.emblem().draw(g, cx, ry + 4, 12, 12);
                cx += 15;
            } else {
                JournalDraw.statusPip(g, cx + 2, ry + 8, accent);
                cx += 10;
            }

            // Right-aligned progress badge
            int progW = 0;
            if (!item.progress().getString().isBlank()) {
                Component prog = item.progress();
                int color = item.satisfied() ? KnowledgeUiTheme.PINE : sel ? KnowledgeUiTheme.ACCENT : KnowledgeUiTheme.MUTED;
                progW = Math.min(cardW / 2, getFont().width(prog) + 8);
                var clippedProg = JournalDraw.clip(getFont(), prog, progW - 4);
                int pw = getFont().width(clippedProg);
                int px = x + cardW - pw - 6;
                g.drawString(getFont(), clippedProg, px, ry + 6, color, false);
            }

            int titleBudget = Math.max(12, (x + cardW - progW - 8) - cx);
            var clippedTitle = JournalDraw.clip(getFont(), item.title(), titleBudget);
            g.drawString(getFont(), clippedTitle, cx, ry + 6,
                    item.satisfied() ? KnowledgeUiTheme.MUTED : KnowledgeUiTheme.INK, false);

            // Subtle bottom progress bar when partially filled
            if (!item.satisfied() && item.ratio() > 0f && item.ratio() < 1f) {
                int bw = cardW - 10;
                g.fill(x + 5, ry + ROW_H - 4, x + 5 + bw, ry + ROW_H - 3, KnowledgeUiTheme.PAPER_DARK);
                g.fill(x + 5, ry + ROW_H - 4, x + 5 + Math.round(bw * item.ratio()), ry + ROW_H - 3, accent);
            }
        }
        g.disableScissor();
        if (hasBar) {
            JournalDraw.scrollbar(g, x + w - 4, y + 1, h - 2, scroll, Math.max(1, items.size() - visible),
                    visible / (float) items.size());
        }
    }
}
