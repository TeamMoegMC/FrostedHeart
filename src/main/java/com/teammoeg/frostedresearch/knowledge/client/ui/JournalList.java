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

import com.teammoeg.chorda.client.CInputHelper.Cursor;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.chorda.client.icon.CIcons.CTextureIcon;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeIcon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * 虚拟化手账卡片条目列表：每行呈现黄铜标本槽（实物物品或定制徽章）、色标条、副标题与可选迷你进度条。
 * <p>
 * Virtualized archival card list. Widget count and render work stay O(visible rows) regardless of archive size.
 */
public final class JournalList extends UIElement {
    /**
     * @param glyph  when set, the knowledge icon drawn in place of {@code icon} and {@code emblem}
     * @param locked whether the team does not have it, which draws the row faded
     */
    public record Row(
            Object value,
            Component title,
            Component subtitle,
            ItemStack icon,
            @Nullable CTextureIcon emblem,
            boolean group,
            int depth,
            int accent,
            float progress,
            @Nullable KnowledgeIcon glyph,
            boolean locked) {
        public Row(Object value, Component title, Component subtitle, ItemStack icon, @Nullable CTextureIcon emblem,
                   boolean group, int depth, int accent, float progress) {
            this(value, title, subtitle, icon, emblem, group, depth, accent, progress, null, false);
        }

        public Row(Object value, Component title, Component subtitle, ItemStack icon, boolean group) {
            this(value, title, subtitle, icon, null, group, 0, KnowledgeUiTheme.ACCENT, -1f);
        }

        public Row(Object value, Component title, Component subtitle, ItemStack icon, boolean group, int depth) {
            this(value, title, subtitle, icon, null, group, depth, KnowledgeUiTheme.ACCENT, -1f);
        }

        public Row(Object value, Component title, Component subtitle, ItemStack icon, @Nullable CTextureIcon emblem,
                   boolean group, int depth, int accent) {
            this(value, title, subtitle, icon, emblem, group, depth, accent, -1f);
        }
    }

    private record Label(FormattedCharSequence title, FormattedCharSequence subtitle) {
    }

    private static final int ROW_HEIGHT = 32;
    private List<Row> rows = List.of();
    private final Map<Integer, Label> labels = new HashMap<>();
    private final BiConsumer<Row, Boolean> click;
    @Nullable
    private Consumer<Row> doubleClick;
    private Predicate<Object> selected = value -> false;
    private Object focus;
    private Object lastClicked;
    private long lastClickMs;
    private int offset, cacheWidth = -1;
    private boolean selection;
    private Language language;

    public JournalList(UIElement parent, BiConsumer<Row, Boolean> click) {
        super(parent);
        this.click = click;
    }

    public JournalList onDoubleClick(@Nullable Consumer<Row> listener) {
        this.doubleClick = listener;
        return this;
    }

    public void rows(List<Row> rows) {
        this.rows = List.copyOf(rows);
        labels.clear();
        offset = Math.min(offset, maxOffset());
    }

    public void focus(Object focus) {
        this.focus = focus;
    }

    public void selection(boolean value, Predicate<Object> selected) {
        if (selection != value) labels.clear();
        selection = value;
        this.selected = selected;
    }

    public void top() {
        offset = 0;
    }

    /** Scrolls just far enough that the row holding {@code value} is in view. */
    public void reveal(Object value) {
        for (int i = 0; i < rows.size(); i++)
            if (Objects.equals(rows.get(i).value(), value)) {
                int visible = Math.max(1, getHeight() / ROW_HEIGHT);
                if (i < offset) offset = i;
                else if (i >= offset + visible) offset = i - visible + 1;
                offset = Mth.clamp(offset, 0, maxOffset());
                return;
            }
    }

    private int maxOffset() {
        return Math.max(0, rows.size() - Math.max(1, getHeight() / ROW_HEIGHT));
    }

    @Override
    public Cursor getCursor() {
        int i = offset + (int) getMouseY() / ROW_HEIGHT;
        return isMouseOver() && i >= 0 && i < rows.size() ? Cursor.HAND : super.getCursor();
    }

    @Override
    public boolean onMouseScrolled(double delta) {
        if (!isMouseOver()) return false;
        offset = Mth.clamp(offset - (int) Math.signum(delta) * 2, 0, maxOffset());
        return true;
    }

    @Override
    public boolean onMousePressed(MouseButton button) {
        if (!isMouseOver() || button != MouseButton.LEFT) return false;
        int i = offset + (int) getMouseY() / ROW_HEIGHT;
        if (i < rows.size()) {
            Row row = rows.get(i);
            boolean checkbox = selection && getMouseX() >= row.depth() * 10 && getMouseX() < 16 + row.depth() * 10 && !row.group();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                    row.group() ? SoundEvents.BOOK_PAGE_TURN : SoundEvents.UI_BUTTON_CLICK.value(), 1.05f));
            long now = System.currentTimeMillis();
            boolean isDouble = !checkbox && !row.group() && doubleClick != null
                    && Objects.equals(lastClicked, row.value()) && now - lastClickMs < 380;
            lastClicked = row.value();
            lastClickMs = now;
            click.accept(row, checkbox);
            if (isDouble) doubleClick.accept(row);
        }
        return true;
    }

    @Override
    public void getTooltip(TooltipBuilder tooltip) {
        int i = offset + (int) getMouseY() / ROW_HEIGHT;
        if (i >= 0 && i < rows.size()) {
            tooltip.accept(rows.get(i).title());
            if (!rows.get(i).subtitle().getString().isBlank()) tooltip.accept(rows.get(i).subtitle());
        }
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        if (cacheWidth != w || language != Language.getInstance()) {
            cacheWidth = w;
            language = Language.getInstance();
            labels.clear();
        }
        int barSpace = maxOffset() > 0 ? 6 : 2;
        int rowW = w - barSpace;
        g.enableScissor(x, y, x + w, y + h);
        int hovered = isMouseOver() ? offset + (int) getMouseY() / ROW_HEIGHT : -1;
        for (int i = offset; i < rows.size() && (i - offset) * ROW_HEIGHT < h; i++) {
            Row row = rows.get(i);
            int ry = y + (i - offset) * ROW_HEIGHT;
            boolean isSelected = Objects.equals(row.value(), focus);
            boolean isHover = i == hovered;
            int indent = row.depth() * 10;
            int rx = x + indent;
            int rw = Math.max(24, rowW - indent);

            // Indentation tree guide for expanded observation group children
            if (indent > 0) {
                g.fill(x + 4, ry, x + 5, ry + ROW_HEIGHT, KnowledgeUiTheme.RULE);
                g.fill(x + 4, ry + ROW_HEIGHT / 2, x + 9, ry + ROW_HEIGHT / 2 + 1, KnowledgeUiTheme.RULE);
            }

            // Card surface
            if (isSelected) {
                JournalIcons.PAGE_CARD.draw(g, rx, ry + 1, rw, ROW_HEIGHT - 2);
                g.fill(rx + 1, ry + 3, rx + 4, ry + ROW_HEIGHT - 4, row.accent());
            } else if (row.group()) {
                JournalIcons.PAGE_RECESS.draw(g, rx, ry + 1, rw, ROW_HEIGHT - 3);
                if (isHover) g.fill(rx + 1, ry + 2, rx + rw - 1, ry + ROW_HEIGHT - 3, KnowledgeUiTheme.HOVER_WASH);
                g.fill(rx + 1, ry + 3, rx + 3, ry + ROW_HEIGHT - 5, KnowledgeUiTheme.BRASS);
            } else {
                if (isHover) {
                    g.fill(rx + 1, ry + 1, rx + rw - 1, ry + ROW_HEIGHT - 2, KnowledgeUiTheme.HOVER_WASH);
                    g.fill(rx + 1, ry + 3, rx + 3, ry + ROW_HEIGHT - 4, (0xAA << 24) | (row.accent() & 0x00FFFFFF));
                }
                g.fill(rx + 4, ry + ROW_HEIGHT - 1, rx + rw - 4, ry + ROW_HEIGHT, KnowledgeUiTheme.RULE_FAINT);
            }

            // Optional batch checkbox
            int contentX = rx + 6;
            if (selection && !row.group()) {
                (selected.test(row.value()) ? JournalIcons.MINI_CHECK_ON : JournalIcons.MINI_CHECK_OFF)
                        .draw(g, rx + 4, ry + 10, 12, 12);
                contentX = rx + 18;
            }

            // Specimen mount / icon socket (20x20)
            int slotY = ry + (ROW_HEIGHT - 20) / 2;
            if (row.group()) {
                JournalIcons.SLOT.draw(g, contentX, slotY, 20, 20);
                if (!row.icon().isEmpty()) {
                    g.renderFakeItem(row.icon(), contentX + 2, slotY + 2);
                } else {
                    JournalIcons.MINI_STACK.draw(g, contentX + 4, slotY + 4, 12, 12);
                }
                // Mini stack badge in bottom-right of slot
                JournalIcons.MINI_STACK.draw(g, contentX + 11, slotY + 10, 10, 10);
            } else if (row.glyph() != null) {
                KnowledgeIcons.mounted(g, contentX, slotY, 20, row.glyph(), false);
                if (row.locked()) KnowledgeIcons.fade(g, contentX, slotY, 20);
            } else {
                JournalDraw.specimenMount(g, contentX, slotY, 20, row.icon(), row.emblem());
            }

            int textX = contentX + 24;
            int textMaxW = Math.max(8, (rx + rw) - textX - 5);
            Label label = labels.computeIfAbsent(i, n -> new Label(
                    JournalDraw.clip(getFont(), row.title(), textMaxW),
                    JournalDraw.clip(getFont(), row.subtitle(), textMaxW)));

            boolean hasProgress = row.progress() >= 0f;
            int titleY = hasProgress ? ry + 4 : ry + 5;
            int subY = hasProgress ? ry + 15 : ry + 17;
            g.drawString(getFont(), label.title(), textX, titleY, row.locked() ? KnowledgeUiTheme.MUTED : KnowledgeUiTheme.INK, false);
            g.drawString(getFont(), label.subtitle(), textX, subY,
                    row.group() ? KnowledgeUiTheme.BRASS_DARK : KnowledgeUiTheme.MUTED, false);

            if (hasProgress && textMaxW >= 18) {
                int barY = ry + ROW_HEIGHT - 6;
                g.fill(textX, barY, textX + textMaxW, barY + 2, KnowledgeUiTheme.PAPER_DARK);
                int filled = Math.round(textMaxW * Math.max(0f, Math.min(1f, row.progress())));
                if (filled > 0) g.fill(textX, barY, textX + filled, barY + 2, row.accent());
            }
        }
        g.disableScissor();

        if (maxOffset() > 0) {
            float ratio = Math.max(1, getHeight() / ROW_HEIGHT) / (float) Math.max(1, rows.size());
            JournalDraw.scrollbar(g, x + w - 4, y + 1, h - 2, offset, maxOffset(), ratio);
        }
    }
}
