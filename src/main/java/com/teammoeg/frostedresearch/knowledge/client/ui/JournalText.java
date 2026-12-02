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

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.UIElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.*;

/**
 * 稿纸正文阅读区：缓存自动换行，仅绘制可见行，可选稿纸横线与黄铜滚动条。
 * <p>
 * Cached text wrapping with visible-line rendering, optional subtle notebook rules, and archival scrollbar.
 */
public final class JournalText extends UIElement {
    private static final int LINE_HEIGHT = 12;
    private List<Component> paragraphs = List.of();
    private final List<FormattedCharSequence> lines = new ArrayList<>();
    private Language language;
    private int wrappedWidth = -1, scroll;
    private int color = KnowledgeUiTheme.INK;
    private boolean ruled = true;

    public JournalText(UIElement parent) {
        super(parent);
    }

    public void text(List<Component> paragraphs) {
        if (!this.paragraphs.equals(paragraphs)) {
            this.paragraphs = List.copyOf(paragraphs);
            wrappedWidth = -1;
            scroll = 0;
        }
    }

    public void color(int color) {
        this.color = color;
    }

    public void ruled(boolean value) {
        this.ruled = value;
    }

    private void wrap() {
        if (wrappedWidth == getWidth() && language == Language.getInstance()) return;
        wrappedWidth = getWidth();
        language = Language.getInstance();
        lines.clear();
        for (Component p : paragraphs) {
            lines.addAll(getFont().split(p, Math.max(1, getWidth() - 9)));
            lines.add(FormattedCharSequence.EMPTY);
        }
        if (!lines.isEmpty()) lines.remove(lines.size() - 1);
        scroll = Math.min(scroll, Math.max(0, lines.size() - Math.max(1, getHeight() / LINE_HEIGHT)));
    }

    @Override
    public boolean onMouseScrolled(double delta) {
        if (!isMouseOver()) return false;
        wrap();
        scroll = Mth.clamp(scroll - (int) Math.signum(delta) * 3, 0, Math.max(0, lines.size() - Math.max(1, getHeight() / LINE_HEIGHT)));
        return true;
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        wrap();
        int visible = Math.max(1, h / LINE_HEIGHT);
        boolean hasBar = lines.size() > visible;
        int textAreaW = w - (hasBar ? 7 : 2);
        g.enableScissor(x, y, x + w, y + h);
        if (ruled) {
            JournalDraw.ruledLines(g, x, y, textAreaW, h, LINE_HEIGHT);
        }
        for (int i = scroll; i < lines.size() && (i - scroll) * LINE_HEIGHT < h; i++) {
            g.drawString(getFont(), lines.get(i), x + 1, y + (i - scroll) * LINE_HEIGHT + 1, color, false);
        }
        g.disableScissor();
        if (hasBar) {
            int max = Math.max(1, lines.size() - visible);
            JournalDraw.scrollbar(g, x + w - 4, y + 1, h - 2, scroll, max, visible / (float) lines.size());
        }
    }
}
