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

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.frostedheart.content.health.energy.PlayerEnergy;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

/**
 * 知识札记顶栏的个人精力可视化槽位：以暖纸牌匾、黄铜刻度槽与实时数值呈现当前精力，
 * 并在槽中标出 {@link PlayerEnergy#NEUTRAL} 基准刻度线，悬停显示当前精力与恢复途径。
 */
public final class JournalEnergyMeter extends UIElement {
    private static final int TEAL_FILL = 0xFF3E8E85;
    private static final int LOW_THRESHOLD = 10_000;
    private static final int NEUTRAL_TICK = 0xFFFAF0CB;

    private final boolean readOnly;
    private final BooleanSupplier hasOpenIdea;
    private final IntSupplier ponderCost;

    public JournalEnergyMeter(UIElement parent, boolean readOnly, BooleanSupplier hasOpenIdea, IntSupplier ponderCost) {
        super(parent);
        this.readOnly = readOnly;
        this.hasOpenIdea = hasOpenIdea;
        this.ponderCost = ponderCost;
    }

    private static int currentPoints() {
        Player player = Minecraft.getInstance().player;
        return player == null ? PlayerEnergy.NEUTRAL : Math.max(0, PlayerEnergy.available(player));
    }

    private int fillColor(int points) {
        if (!readOnly && hasOpenIdea.getAsBoolean()) {
            int cost = ponderCost.getAsInt();
            if (cost > 0 && points < cost) return KnowledgeUiTheme.CRIMSON;
        }
        if (points >= PlayerEnergy.NEUTRAL) return TEAL_FILL;
        if (points >= LOW_THRESHOLD) return KnowledgeUiTheme.GOLD;
        return KnowledgeUiTheme.CRIMSON;
    }

    private static String formatValue(int points, boolean compact) {
        if (!compact && points < 100_000) return Integer.toString(points);
        if (points >= 10_000) return (points / 1_000) + "k";
        if (points >= 1_000) return String.format(Locale.ROOT, "%.1fk", points / 1_000.0);
        return Integer.toString(points);
    }

    @Override
    public boolean hasTooltip() {
        return isVisible() && isMouseOver();
    }

    @Override
    public void getTooltip(TooltipBuilder list) {
        list.accept(KnowledgePresentation.t("energy.current", currentPoints()));
        list.accept(KnowledgePresentation.t("energy.recover")
                .copy().withStyle(s -> s.withColor(KnowledgeUiTheme.MUTED)));
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        int points = currentPoints();
        int color = fillColor(points);

        JournalIcons.PAGE_CARD.draw(g, x, y, Math.max(14, w), h);
        if (isMouseOver()) {
            g.fill(x + 2, y + 1, x + w - 3, y + 2, KnowledgeUiTheme.BRASS);
            g.fill(x + 2, y + 2, x + w - 3, y + h - 3, 0x16BC9242);
        }

        int barLeft = x + 4;
        if (w >= 40) {
            drawVigorSpark(g, x + 5, y + (h - 9) / 2, color);
            barLeft = x + 14;
        }
        int contentRight = x + w - 5;

        String label = w >= 88 ? formatValue(points, false) : w >= 66 ? formatValue(points, true) : "";
        int labelW = label.isEmpty() ? 0 : getFont().width(label);
        boolean showLabel = !label.isEmpty() && (contentRight - barLeft - labelW - 4) >= 18;
        int barW = showLabel ? (contentRight - barLeft - labelW - 4) : (contentRight - barLeft);

        if (barW >= 10) {
            int barH = Math.min(8, Math.max(6, h - 9));
            int barY = y + (h - barH) / 2;
            float ratio = Math.min(1f, points / (float) PlayerEnergy.REWARD_LIMIT);
            JournalDraw.progressBar(g, barLeft, barY, barW, barH, ratio, color, false);
            int innerW = Math.max(1, barW - 2);
            int neutralX = barLeft + 1 + Math.round(innerW * (PlayerEnergy.NEUTRAL / (float) PlayerEnergy.REWARD_LIMIT));
            if (neutralX > barLeft + 1 && neutralX < barLeft + barW - 2) {
                g.fill(neutralX, barY - 1, neutralX + 1, barY + barH + 1, KnowledgeUiTheme.BRASS_DARK);
                g.fill(neutralX, barY, neutralX + 1, barY + barH, NEUTRAL_TICK);
            }
        }

        if (showLabel) {
            int textColor = color == KnowledgeUiTheme.CRIMSON ? KnowledgeUiTheme.CRIMSON : KnowledgeUiTheme.INK;
            int textY = y + (h - getFont().lineHeight) / 2 + 1;
            g.drawString(getFont(), label, contentRight - labelW, textY, textColor, false);
        }
    }

    /** Draws a crisp 6x9 pixel-art vigor spark icon in the ledger's archival palette. */
    private static void drawVigorSpark(GuiGraphics g, int x, int y, int color) {
        int shadow = 0x38281F16;
        // Soft 1px sepia shadow for crisp contrast on warm paper
        plotBolt(g, x + 1, y + 1, shadow);
        // Main energy bolt tinted by current energy tier
        plotBolt(g, x, y, color);
        // Subtle cream specular edge along top-left bevel
        g.fill(x + 3, y, x + 4, y + 1, NEUTRAL_TICK);
        g.fill(x + 2, y + 1, x + 3, y + 2, NEUTRAL_TICK);
        g.fill(x + 1, y + 2, x + 2, y + 3, NEUTRAL_TICK);
        g.fill(x, y + 3, x + 2, y + 4, NEUTRAL_TICK);
    }

    private static void plotBolt(GuiGraphics g, int x, int y, int color) {
        g.fill(x + 3, y, x + 5, y + 1, color);
        g.fill(x + 2, y + 1, x + 4, y + 2, color);
        g.fill(x + 1, y + 2, x + 4, y + 3, color);
        g.fill(x, y + 3, x + 5, y + 4, color);
        g.fill(x + 2, y + 4, x + 6, y + 5, color);
        g.fill(x + 2, y + 5, x + 5, y + 6, color);
        g.fill(x + 2, y + 6, x + 4, y + 7, color);
        g.fill(x + 1, y + 7, x + 3, y + 8, color);
        g.fill(x + 1, y + 8, x + 2, y + 9, color);
    }
}
