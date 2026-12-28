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

import com.teammoeg.chorda.client.icon.CIcons.CTextureIcon;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 学者手账与实验台的共用绘制工具：标本框、倾斜印章、状态签、带刻度进度条、稿纸横线、黄铜分隔线与滚动条。
 * <p>
 * Shared drawing helpers for the scholar ledger and laboratory screens: specimen mounts, tilted archival ink stamps,
 * status chips, textured gauges, ruled notebook lines, brass dividers, and scrollbars.
 */
public final class JournalDraw {
    /** Marks that close a phrase; Chinese typesetting never starts a line with one. */
    private static final String CLOSING = "，。、；：！？）」』”’》】…";
    private static final String OPENING = "「『（《〈【〔“‘";

    private JournalDraw() {
    }

    /**
     * Clips text to {@code maxWidth} pixels with an ellipsis when needed.
     */
    public static FormattedCharSequence clip(Font font, Component text, int maxWidth) {
        return Language.getInstance().getVisualOrder(Clip.fit(font, text, Math.max(1, maxWidth)));
    }

    /**
     * Wraps text to {@code maxWidth} pixels. A closing mark that no longer fits hangs past the end of its line instead of
     * starting the next one, and an opening mark never stays behind at the end of a line.
     */
    public static List<FormattedCharSequence> wrap(Font font, FormattedText text, int maxWidth) {
        float[] held = {0};
        float glyph = font.width("国");
        var splitter = new StringSplitter((code, style) -> {
            float own = font.getSplitter().stringWidth(FormattedCharSequence.codepoint(code, style));
            // The mark itself takes no room, so it never breaks the line; the character after it pays for both.
            if (CLOSING.indexOf(code) >= 0) {
                held[0] += own;
                return 0;
            }
            own += held[0];
            held[0] = 0;
            // An opening mark asks for the room of the character after it as well, which then gets in for free.
            if (OPENING.indexOf(code) >= 0) {
                own += glyph;
                held[0] = -glyph;
            }
            return own;
        });
        return Language.getInstance().getVisualOrder(splitter.splitLines(text, Math.max(1, maxWidth), Style.EMPTY));
    }

    /**
     * Draws an ornamental brass-accented divider line across a page column.
     */
    public static void brassRule(GuiGraphics g, int x, int y, int w) {
        if (w < 8) return;
        g.fill(x + 3, y, x + w - 3, y + 1, KnowledgeUiTheme.BRASS_DARK);
        g.fill(x + 3, y + 1, x + w - 3, y + 2, 0x60FFF8E6);
        // Tiny brass end diamonds
        g.fill(x, y, x + 2, y + 2, KnowledgeUiTheme.BRASS);
        g.fill(x + w - 2, y, x + w, y + 2, KnowledgeUiTheme.BRASS);
    }

    /**
     * Draws subtle lined-notebook rules inside a parchment reading area.
     */
    public static void ruledLines(GuiGraphics g, int x, int y, int w, int h, int step) {
        if (w <= 0 || h <= 0 || step <= 2) return;
        for (int ly = y + step - 1; ly < y + h - 2; ly += step) {
            g.fill(x, ly, x + w, ly + 1, KnowledgeUiTheme.RULE_FAINT);
        }
    }

    /**
     * Draws an archival pinned note card with an optional colored top pushpin.
     */
    public static void pinnedCard(GuiGraphics g, int x, int y, int w, int h, @Nullable CTextureIcon pin) {
        JournalIcons.PAGE_CARD.draw(g, x, y, Math.max(12, w), Math.max(12, h));
        if (pin != null) {
            pin.draw(g, x + w / 2 - 4, y - 3, 8, 8);
        }
    }

    /**
     * Draws a brass-cornered specimen socket ({@code size x size}, typically 22 or 24) holding either a custom
     * 16x16 emblem or a real Minecraft ItemStack.
     */
    public static void specimenMount(GuiGraphics g, int x, int y, int size, @Nullable ItemStack item, @Nullable CTextureIcon emblem) {
        JournalIcons.SLOT.draw(g, x, y, size, size);
        int ox = x + (size - 16) / 2;
        int oy = y + (size - 16) / 2;
        if (emblem != null) {
            emblem.draw(g, ox, oy, 16, 16);
        } else if (item != null && !item.isEmpty()) {
            g.renderFakeItem(item, ox, oy);
        }
    }

    /**
     * Draws a crisp vintage archival double-framed ink stamp right-aligned to {@code rightX}. Keeps text axis-aligned
     * so 1px bitmap / CJK glyphs remain razor-sharp without OpenGL rotation shearing. Returns horizontal width occupied.
     */
    public static int stamp(GuiGraphics g, Font font, Component text, int rightX, int y, int color, float tiltDeg) {
        if (text == null || text.getString().isBlank()) return 0;
        int tw = font.width(text);
        int sw = tw + 12;
        int sh = 16;
        int sx = rightX - sw;
        JournalIcons.STAMP_RECT.drawTinted(g, sx, y, sw, sh, color);
        g.drawString(font, text, sx + 6, y + 4, color, false);
        return sw;
    }

    /**
     * Draws a compact archival bordered pill/chip with a faint tinted interior. Returns total width.
     */
    public static int chip(GuiGraphics g, Font font, Component text, int x, int y, int color) {
        int tw = font.width(text);
        int w = tw + 8;
        int h = 12;
        int wash = (0x1E << 24) | (color & 0x00FFFFFF);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, wash);
        g.fill(x + 1, y, x + w - 1, y + 1, color);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
        g.drawString(font, text, x + 4, y + 2, color, false);
        return w;
    }

    /**
     * Draws a small badge chip with a leading 12x12 or 16x16 emblem (scaled neatly to 10x10).
     */
    public static int emblemChip(GuiGraphics g, Font font, @Nullable CTextureIcon emblem, Component text, int x, int y, int maxWidth, int accentColor) {
        int iconRoom = emblem != null ? 13 : 0;
        var clipped = clip(font, text, Math.max(8, maxWidth - iconRoom - 8));
        int tw = font.width(clipped);
        int w = Math.min(maxWidth, tw + iconRoom + 9);
        int h = 15;
        JournalIcons.PAGE_CARD.draw(g, x, y, Math.max(14, w), h);
        g.fill(x + 1, y + 2, x + 3, y + h - 3, accentColor);
        if (emblem != null) {
            emblem.draw(g, x + 5, y + 2, 10, 10);
        }
        g.drawString(font, clipped, x + 5 + iconRoom, y + 3, KnowledgeUiTheme.INK, false);
        return w;
    }

    /**
     * Draws a textured brass-rimmed progress gauge; supports amber hazard stripes when paused.
     */
    public static void progressBar(GuiGraphics g, int x, int y, int w, int h, float progress, int fillColor, boolean striped) {
        int safeH = Math.max(6, h);
        JournalIcons.BAR_TRACK.draw(g, x, y, Math.max(8, w), safeH);
        float clamped = Math.max(0f, Math.min(1f, progress));
        int innerW = Math.max(0, w - 2);
        int filled = Math.round(innerW * clamped);
        if (filled <= 0) return;
        if (striped) {
            int barTop = y + 1, barBot = y + safeH - 1;
            for (int sx = 0; sx < filled; sx += 5) {
                int seg = Math.min(filled, sx + 3);
                g.fill(x + 1 + sx, barTop, x + 1 + seg, barBot, fillColor);
            }
        } else if (filled >= 4) {
            JournalIcons.BAR_FILL.drawTinted(g, x + 1, y + 1, filled, safeH - 2, fillColor);
        } else {
            g.fill(x + 1, y + 1, x + 1 + filled, y + safeH - 1, fillColor);
        }
    }

    /**
     * Draws a slim recessed archival scrollbar along the right edge of a scrollable region.
     */
    public static void scrollbar(GuiGraphics g, int x, int y, int h, int offset, int maxOffset, float visibleRatio) {
        if (maxOffset <= 0 || h < 12) return;
        g.fill(x, y, x + 3, y + h, 0x60A89574);
        g.fill(x, y, x + 1, y + h, 0x808A7858);
        int thumb = Math.max(12, Math.min(h, Math.round(h * Math.max(0.08f, Math.min(1f, visibleRatio)))));
        int top = Math.round((h - thumb) * (offset / (float) maxOffset));
        top = Math.max(0, Math.min(h - thumb, top));
        g.fill(x, y + top, x + 3, y + top + thumb, KnowledgeUiTheme.BRASS_DARK);
        g.fill(x + 1, y + top + 1, x + 2, y + top + thumb - 1, KnowledgeUiTheme.BRASS);
    }

    /**
     * Draws a subtle colored dot pip with 1px dark rim (for list status indicators).
     */
    public static void statusPip(GuiGraphics g, int x, int y, int color) {
        g.fill(x + 1, y, x + 4, y + 5, 0x90281F16);
        g.fill(x, y + 1, x + 5, y + 4, 0x90281F16);
        g.fill(x + 1, y + 1, x + 4, y + 4, color);
        g.fill(x + 1, y + 1, x + 2, y + 2, 0x60FFFFFF);
    }

    /**
     * Resolves an intuitive ink/stamp color for common knowledge and research status tokens.
     */
    public static int statusColor(String status) {
        if (status == null) return KnowledgeUiTheme.MUTED;
        return switch (status.toUpperCase(java.util.Locale.ROOT)) {
            case "LEARNABLE", "ACTIVE", "SUCCESS", "READY", "COMPLETABLE" -> KnowledgeUiTheme.PINE;
            case "ALREADY_OWNED", "ALREADY_RECEIVED", "COMPLETED", "LEGACY_COMPLETED" -> KnowledgeUiTheme.GOLD;
            case "RUNNING", "OPEN" -> KnowledgeUiTheme.ACCENT;
            case "NO_USE", "NO_NEW_DIFFERENCE", "DORMANT", "PAUSED" -> KnowledgeUiTheme.AMBER;
            case "NOT_UNDERSTOOD", "DEFINITION_UNAVAILABLE", "CAPACITY", "NOT_FOUND", "NEEDS_KNOWLEDGE" ->
                    KnowledgeUiTheme.CRIMSON;
            default -> KnowledgeUiTheme.MUTED;
        };
    }
}
