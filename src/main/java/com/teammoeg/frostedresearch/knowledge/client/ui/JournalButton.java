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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

import javax.annotation.Nullable;

/**
 * 学者手账的通用质感按钮：支持主操作（青铜绿）、次级纸签、危险确认（暗朱红）、顶部凸出书签页签、页内子标签与微小工具按钮。
 * <p>
 * Tactile CUI button for the journal and laboratory theme. Keeps its clipped label cached until width, text, or
 * language changes, and exposes clear visual styles so every interactive control looks unmistakably clickable.
 */
public final class JournalButton extends UIElement {
    public enum Style {
        /**
         * Verdigris-teal &amp; brass embossed primary action.
         */
        PRIMARY,
        /**
         * Off-white archival paper tag button (clearly bordered &amp; tactile).
         */
        PAPER,
        /**
         * Antique wax-crimson button for destructive or two-step confirmation actions.
         */
        DANGER,
        /**
         * Protruding top-edge ledger bookmark tab with optional colored cloth ribbon.
         */
        LEDGER_TAB,
        /**
         * Clean segmented sub-tab inside a parchment page.
         */
        SUB_TAB,
        /**
         * Compact recessed paper card used for tray items and inline toggles.
         */
        CARD
    }

    private Component label;
    private final Runnable action;
    private Component tooltip;
    private final boolean quiet;
    private Style style;
    private boolean selected;
    @Nullable
    private CTextureIcon icon;
    private int iconSize = 12;
    private int ribbonColor = KnowledgeUiTheme.ACCENT;
    @Nullable
    private String badge;
    private int measuredWidth = -1;
    private Language language;
    private FormattedCharSequence fitted = FormattedCharSequence.EMPTY;
    private int textWidth;

    public JournalButton(UIElement parent, Component label, boolean quiet, Runnable action) {
        super(parent);
        this.label = label;
        this.quiet = quiet;
        this.style = quiet ? Style.PAPER : Style.PRIMARY;
        this.action = action;
    }

    public JournalButton style(Style value) {
        this.style = value;
        this.measuredWidth = -1;
        return this;
    }

    public JournalButton danger() {
        return style(Style.DANGER);
    }

    public JournalButton icon(@Nullable CTextureIcon value) {
        return icon(value, 12);
    }

    public JournalButton icon(@Nullable CTextureIcon value, int size) {
        this.icon = value;
        this.iconSize = size;
        this.measuredWidth = -1;
        return this;
    }

    public JournalButton ribbon(int color) {
        this.ribbonColor = color;
        return this;
    }

    public JournalButton badge(@Nullable String value) {
        this.badge = value != null && !value.isBlank() ? value : null;
        this.measuredWidth = -1;
        return this;
    }

    public JournalButton label(Component value) {
        if (!label.equals(value)) {
            label = value;
            measuredWidth = -1;
        }
        return this;
    }

    public JournalButton selected(boolean value) {
        selected = value;
        return this;
    }

    public JournalButton tooltip(Component value) {
        tooltip = value;
        return this;
    }

    @Override
    public Cursor getCursor() {
        return isEnabled() ? Cursor.HAND : super.getCursor();
    }

    @Override
    public boolean hasTooltip() {
        return isVisible() && isMouseOver() && (tooltip != null || getFont().width(label) > availableTextWidth(getWidth()));
    }

    @Override
    public Component getTitle() {
        return label;
    }

    @Override
    public void getTooltip(TooltipBuilder list) {
        if (tooltip != null) list.accept(tooltip);
        else if (getFont().width(label) > availableTextWidth(getWidth())) list.accept(label);
    }

    @Override
    public boolean onMousePressed(MouseButton button) {
        if (!isMouseOver() || !isEnabled() || button != MouseButton.LEFT) return false;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                style == Style.LEDGER_TAB || style == Style.SUB_TAB ? SoundEvents.BOOK_PAGE_TURN : SoundEvents.UI_BUTTON_CLICK.value(), 1f));
        action.run();
        return true;
    }

    /** The narrowest width that still shows the whole label beside the icon and the badge. */
    public int fullWidth() {
        return getFont().width(label) + padding();
    }

    private int padding() {
        int pad = 8;
        if (icon != null) pad += iconSize + (label.getString().isBlank() ? 0 : 3);
        if (badge != null) pad += getFont().width(badge) + 7;
        return pad;
    }

    private int availableTextWidth(int w) {
        return Math.max(1, w - padding());
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        boolean hover = isMouseOver() && isEnabled();
        int textBudget = availableTextWidth(w);
        if (measuredWidth != textBudget || language != Language.getInstance()) {
            language = Language.getInstance();
            measuredWidth = textBudget;
            var clipped = Clip.fit(getFont(), label, textBudget);
            fitted = language.getVisualOrder(clipped);
            textWidth = getFont().width(clipped);
        }

        int drawY = y;
        int textColor = KnowledgeUiTheme.INK;
        switch (style) {
            case PRIMARY -> {
                KnowledgeUiTheme.INSTANCE.drawButton(g, x, y, w, h, hover, isEnabled());
                textColor = !isEnabled() ? 0xFF6E6659 : KnowledgeUiTheme.ON_DARK;
            }
            case DANGER -> {
                KnowledgeUiTheme.drawDangerButton(g, x, y, w, h, hover, isEnabled());
                textColor = !isEnabled() ? 0xFF6E625D : KnowledgeUiTheme.ON_DARK;
            }
            case LEDGER_TAB -> {
                if (selected) {
                    drawY = y - 1;
                    JournalIcons.TAB_ACTIVE.draw(g, x, drawY, w, h + 1);
                    JournalIcons.TAB_RIBBON.drawTinted(g, x, drawY, w, Math.min(h, 10), ribbonColor);
                    textColor = KnowledgeUiTheme.INK;
                } else {
                    drawY = y + 2;
                    int th = Math.max(12, h - 2);
                    (hover ? JournalIcons.TAB_HOVER : JournalIcons.TAB_TUCKED).draw(g, x, drawY, w, th);
                    JournalIcons.TAB_RIBBON.drawTinted(g, x, drawY, w, Math.min(th, 8), (0xC0 << 24) | (ribbonColor & 0x00FFFFFF));
                    textColor = hover ? KnowledgeUiTheme.INK : KnowledgeUiTheme.MUTED;
                }
            }
            case SUB_TAB -> {
                if (selected) {
                    JournalIcons.PAGE_CARD.draw(g, x, y, w, h);
                    g.fill(x + 3, y + h - 3, x + w - 3, y + h - 1, ribbonColor);
                    textColor = ribbonColor;
                } else {
                    JournalIcons.PAGE_RECESS.draw(g, x, y + 1, w, Math.max(10, h - 1));
                    if (hover) g.fill(x + 1, y + 2, x + w - 1, y + h - 1, 0x26FFFFFF);
                    textColor = !isEnabled() ? KnowledgeUiTheme.DISABLED : hover ? KnowledgeUiTheme.INK : KnowledgeUiTheme.MUTED;
                }
            }
            case CARD -> {
                JournalIcons.PAGE_CARD.draw(g, x, y, w, h);
                g.fill(x + 1, y + 2, x + 3, y + h - 3, selected ? KnowledgeUiTheme.ACCENT : ribbonColor);
                if (hover) g.fill(x + 3, y + 1, x + w - 2, y + h - 2, KnowledgeUiTheme.HOVER_WASH);
                textColor = !isEnabled() ? KnowledgeUiTheme.DISABLED : KnowledgeUiTheme.INK;
            }
            case PAPER -> {
                if (selected) {
                    KnowledgeUiTheme.drawPaperButton(g, x, y, w, h, true, isEnabled());
                    g.fill(x + 3, y + h - 3, x + w - 3, y + h - 1, ribbonColor);
                    textColor = !isEnabled() ? KnowledgeUiTheme.DISABLED : ribbonColor;
                } else {
                    KnowledgeUiTheme.drawPaperButton(g, x, y, w, h, hover, isEnabled());
                    textColor = !isEnabled() ? KnowledgeUiTheme.DISABLED : KnowledgeUiTheme.INK;
                }
            }
        }

        boolean hasLabel = !label.getString().isBlank();
        int badgeW = badge != null ? getFont().width(badge) + 5 : 0;
        int contentW = textWidth + (icon != null ? iconSize + (hasLabel ? 3 : 0) : 0) + (badgeW > 0 ? badgeW + 3 : 0);
        int cx = x + (w - contentW) / 2;
        int cy = style == Style.LEDGER_TAB
                ? (selected ? y + (h - getFont().lineHeight) / 2 + 2 : drawY + (h - 2 - getFont().lineHeight) / 2 + 1)
                : y + (h - getFont().lineHeight) / 2 + 1;

        if (icon != null) {
            int iy = style == Style.LEDGER_TAB
                    ? (selected ? y + (h - iconSize) / 2 + 1 : drawY + (h - 2 - iconSize) / 2 + 1)
                    : y + (h - iconSize) / 2;
            icon.draw(g, cx, iy, iconSize, iconSize);
            cx += iconSize + (hasLabel ? 3 : 0);
        }
        if (hasLabel) {
            g.drawString(getFont(), fitted, cx, cy, textColor, false);
            cx += textWidth;
        }
        if (badge != null) {
            int bx = cx + 3;
            int by = cy - 1;
            int bw = badgeW;
            int bh = 10;
            int badgeBg = selected ? ribbonColor : KnowledgeUiTheme.CRIMSON;
            g.fill(bx, by, bx + bw, by + bh, badgeBg);
            g.drawString(getFont(), badge, bx + 3, by + 1, KnowledgeUiTheme.ON_DARK, false);
        }
    }
}
