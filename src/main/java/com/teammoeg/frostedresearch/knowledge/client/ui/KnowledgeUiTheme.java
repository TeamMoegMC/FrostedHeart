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

import com.teammoeg.frostedresearch.gui.DrawDeskTheme;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 寒冬学者精装手账与实验台主题：深胡桃皮面黄铜包角、棉麻暖纸双页书脊、普鲁士蓝图纸与印章色彩体系。
 * <p>
 * Winter Scholar's Brass-Bound Field Ledger theme: walnut leather &amp; gilded brass cover, warm rag-parchment pages
 * with a stitched open spine, Prussian-blue drafting board, and archival ink accents.
 */
public final class KnowledgeUiTheme extends DrawDeskTheme {
    public static final KnowledgeUiTheme INSTANCE = new KnowledgeUiTheme();

    // Preserved legacy constant names updated to crisp high-contrast archival tones
    public static final int INK = 0xFF281F16;
    public static final int MUTED = 0xFF70604A;
    public static final int ACCENT = 0xFF2D6C64;
    public static final int PAPER = 0xFFF0E7D1;
    public static final int PAPER_DARK = 0xFFD9C9A8;
    public static final int GOLD = 0xFFC49234;
    public static final int RED = 0xFF9C362C;

    // Extended Winter Scholar archival palette
    public static final int CARD = 0xFFF9F4E8;
    public static final int CARD_BORDER = 0xFFB8A88A;
    public static final int WELL = 0xFFE2D7BE;
    public static final int LEATHER = 0xFF462F1F;
    public static final int BRASS = 0xFFBC9242;
    public static final int BRASS_DARK = 0xFF825F26;
    public static final int PINE = 0xFF2F703E;
    public static final int AMBER = 0xFFAB6818;
    public static final int CRIMSON = 0xFF9C362C;
    public static final int SLATE = 0xFF2D5972;
    /** The colour of each kind across the journal: observations green, ideas yellow, results red, research blue. */
    public static final int KIND_OBSERVATION = 0xFF4F8A3C, KIND_IDEA = 0xFFD39B2A, KIND_RESULT = 0xFFB8443A, KIND_PROJECT = 0xFF3B72A0;
    public static final int ON_DARK = 0xFFFBF5E6;
    public static final int DISABLED = 0xFF9B8E76;
    public static final int RULE = 0xFFC5B494;
    public static final int RULE_FAINT = 0xFFDFD2B6;
    public static final int HOVER_WASH = 0x30825F26;
    public static final int SELECT_WASH = 0x382D6C64;

    // Outer leather cover inset around the parchment pages
    public static final int COVER_INSET = 7;

    private KnowledgeUiTheme() {
    }

    public static int kindAccent(KnowledgeKey.Kind kind) {
        return switch (kind) {
            case OBSERVATION -> KIND_OBSERVATION;
            case IDEA -> KIND_IDEA;
            case RESULT -> KIND_RESULT;
        };
    }

    /**
     * Single-sheet leather-bound folio (cover + one full parchment spread).
     */
    public static void drawPaper(GuiGraphics g, int x, int y, int w, int h) {
        JournalIcons.COVER.draw(g, x, y, w, h);
        JournalIcons.PAGE.draw(g, x + COVER_INSET, y + COVER_INSET, Math.max(16, w - COVER_INSET * 2), Math.max(16, h - COVER_INSET * 2));
    }

    /**
     * Open double-page leather-bound ledger with a stitched center book gutter at {@code spineX} (relative to {@code x}).
     * {@code pageTopOffset} leaves room above the open parchment for protruding top index tabs.
     */
    public static void drawLedgerSpread(GuiGraphics g, int x, int y, int w, int h, int pageTopOffset, int spineX, int pageBottomInset) {
        JournalIcons.COVER.draw(g, x, y + pageTopOffset, w, Math.max(24, h - pageTopOffset));
        int px = x + COVER_INSET;
        int py = y + pageTopOffset + COVER_INSET;
        int pw = Math.max(16, w - COVER_INSET * 2);
        int ph = Math.max(16, h - pageTopOffset - COVER_INSET - pageBottomInset);
        JournalIcons.PAGE.draw(g, px, py, pw, ph);
        if (spineX > COVER_INSET + 12 && spineX < w - COVER_INSET - 12) {
            drawSpine(g, x + spineX - 12, py + 2, Math.max(0, ph - 4));
        }
    }

    /**
     * Single-sheet open ledger below top index tabs (e.g., full-width Relations blueprint spread).
     */
    public static void drawOpenFolio(GuiGraphics g, int x, int y, int w, int h, int pageTopOffset) {
        drawLedgerSpread(g, x, y, w, h, pageTopOffset, -1, COVER_INSET);
    }

    /**
     * Tiles the vertical stitched book spine shadow along a page gutter.
     */
    public static void drawSpine(GuiGraphics g, int x, int y, int h) {
        for (int dy = 0; dy < h; dy += 32) {
            int part = Math.min(32, h - dy);
            JournalIcons.SPINE.asPart(0, 0, 24, part).draw(g, x, y + dy, 24, part);
        }
    }

    /** Thin archival ink rule with subtle warm highlight below. */
    public static void rule(GuiGraphics g, int x, int y, int w) {
        if (w <= 0) return;
        g.fill(x, y, x + w, y + 1, RULE);
        g.fill(x, y + 1, x + w, y + 2, 0x70FFFBF0);
    }

    /** Elevated archival index card panel. */
    public static void panel(GuiGraphics g, int x, int y, int w, int h) {
        JournalIcons.PAGE_CARD.draw(g, x, y, Math.max(12, w), Math.max(12, h));
    }

    /**
     * Recessed parchment well.
     */
    public static void well(GuiGraphics g, int x, int y, int w, int h) {
        JournalIcons.PAGE_RECESS.draw(g, x, y, Math.max(12, w), Math.max(12, h));
    }

    @Override
    public int UITextColor() {
        return INK;
    }

    @Override
    public int UIAltTextColor() {
        return MUTED;
    }

    @Override
    public int UIBGColor() {
        return PAPER;
    }

    @Override
    public int UIBGBorderColor() {
        return CARD_BORDER;
    }

    @Override
    public int buttonTextColor() {
        return INK;
    }

    @Override
    public int buttonTextOverColor() {
        return INK;
    }

    @Override
    public int buttonTextDisabledColor() {
        return DISABLED;
    }

    @Override
    public void drawButton(GuiGraphics g, int x, int y, int w, int h, boolean hover, boolean enabled) {
        if (!enabled) JournalIcons.BTN_PRIMARY_DISABLED.draw(g, x, y, w, h);
        else if (hover) JournalIcons.BTN_PRIMARY_HOVER.draw(g, x, y, w, h);
        else JournalIcons.BTN_PRIMARY.draw(g, x, y, w, h);
    }

    public static void drawPaperButton(GuiGraphics g, int x, int y, int w, int h, boolean hover, boolean enabled) {
        if (!enabled) JournalIcons.BTN_PAPER_DISABLED.draw(g, x, y, w, h);
        else if (hover) JournalIcons.BTN_PAPER_HOVER.draw(g, x, y, w, h);
        else JournalIcons.BTN_PAPER.draw(g, x, y, w, h);
    }

    public static void drawDangerButton(GuiGraphics g, int x, int y, int w, int h, boolean hover, boolean enabled) {
        if (!enabled) JournalIcons.BTN_DANGER_DISABLED.draw(g, x, y, w, h);
        else if (hover) JournalIcons.BTN_DANGER_HOVER.draw(g, x, y, w, h);
        else JournalIcons.BTN_DANGER.draw(g, x, y, w, h);
    }

    @Override
    public void drawTextboxBackground(GuiGraphics g, int x, int y, int w, int h, boolean focused) {
        JournalIcons.PAGE_RECESS.draw(g, x, y, Math.max(12, w), Math.max(12, h));
        if (focused) {
            g.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, ACCENT);
        }
    }
}
