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
package com.teammoeg.frostedresearch.knowledge.client.experiment;

import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalDraw;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import java.util.ArrayList;
import java.util.List;

/**
 * 构建实验空间时的提示面板：左上角列出实验名、场地总色和按「基本 / 特殊 / 人员」分组的逐项检查，再列出实验桌一组，
 * 底部提示怎么返回和结束。打开界面、隐藏界面（F1）或调试界面（F3）时不显示。
 * <p>
 * The panel shown while building an experiment space: the experiment's title, the site's colour, the checks grouped
 * as base, special and researchers, then the benches, with how to go back or end at the bottom. Hidden behind
 * screens, F1 and F3.
 */
public final class ExperimentSiteHud {
    private static final int WIDTH = 200, PAD = 6;
    private static final int BACKGROUND = 0xE0302A21, INK = 0xFFE8DDC0, MUTED = 0xFFA89A80,
            OK = 0xFF8FCB7A, WARN = 0xFFE8A84A, BAD = 0xFFE06A5A;

    public static final IGuiOverlay OVERLAY = (gui, graphics, partialTick, screenWidth, screenHeight) -> render(graphics);

    private ExperimentSiteHud() {
    }

    private static void render(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        var preview = ExperimentSitePreview.preview().orElse(null);
        if (preview == null || minecraft.options.hideGui || minecraft.options.renderDebug
                || minecraft.screen != null && !(minecraft.screen instanceof ChatScreen)) return;
        Font font = minecraft.font;
        int inner = WIDTH - PAD * 2;
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(JournalDraw.wrap(font, KnowledgePresentation.text(ExperimentSitePreview.previewTitle()), inner), INK, 1));
        var scan = preview.scan();
        if (preview.received() < 0) rows.add(new Row(JournalDraw.wrap(font, t("preview.checking"), inner), MUTED, 2));
        else if (scan.box().isEmpty()) rows.add(new Row(JournalDraw.wrap(font, t("preview.no_site"), inner), MUTED, 2));
        else {
            var tone = scan.tone();
            int color = switch (tone) {
                case GOOD -> OK;
                case WARN -> WARN;
                case BAD -> BAD;
            };
            rows.add(new Row(JournalDraw.wrap(font, Component.literal("■ ").append(t("tone." + tone.name().toLowerCase(java.util.Locale.ROOT))), inner), color, 4));
            for (ExperimentReport.Tier tier : List.of(ExperimentReport.Tier.BASE, ExperimentReport.Tier.SPECIAL, ExperimentReport.Tier.CREW)) {
                var lines = scan.lines().stream().filter(line -> line.tier() == tier).toList();
                if (lines.isEmpty()) continue;
                rows.add(new Row(JournalDraw.wrap(font, t("tier." + tier.name().toLowerCase(java.util.Locale.ROOT)), inner), MUTED, 1));
                for (ExperimentReport.Line line : lines) {
                    int mark = line.ok() ? OK : tier == ExperimentReport.Tier.BASE ? BAD : WARN;
                    // The mark hangs on the left; a wrapped line continues under the text, not under the mark.
                    String sign = line.ok() ? "✓ " : "✗ ";
                    int indent = font.width(sign);
                    rows.add(new Row(JournalDraw.wrap(font, line.component(), inner - indent), mark, 1, sign, indent));
                }
                rows.add(new Row(List.of(), INK, 2));
            }
            // The benches: the heading says how many, then each material and product, then what does not count.
            var benches = scan.lines().stream().filter(line -> line.tier() == ExperimentReport.Tier.BENCH).toList();
            if (!benches.isEmpty()) {
                int step = (int) Math.floorMod(System.currentTimeMillis() / 1000, 1 << 30);
                boolean headed = benches.get(0).key().startsWith("bench.need") || benches.get(0).key().equals("bench.locked");
                Component heading = headed ? Component.translatable("gui.frostedresearch.experiment.group.benches", benches.get(0).component(step))
                        : t("group.benches.plain");
                rows.add(new Row(JournalDraw.wrap(font, heading, inner), MUTED, 1));
                for (ExperimentReport.Line line : headed ? benches.subList(1, benches.size()) : benches) {
                    boolean hint = line.key().startsWith("bench.hint.");
                    int mark = hint ? WARN : line.ok() ? OK : BAD;
                    String sign = hint ? "! " : line.ok() ? "✓ " : "✗ ";
                    int indent = font.width(sign);
                    rows.add(new Row(JournalDraw.wrap(font, line.component(step), inner - indent), mark, 1, sign, indent));
                }
                rows.add(legend(font, scan, inner));
                rows.add(new Row(List.of(), INK, 2));
            }
        }
        // One line per gesture, so neither breaks in the middle.
        rows.add(new Row(JournalDraw.wrap(font, t("preview.hint.back"), inner), MUTED, 0));
        rows.add(new Row(JournalDraw.wrap(font, t("preview.hint.end"), inner), MUTED, 0));
        int height = PAD * 2;
        for (Row row : rows) height += row.lines().size() * (font.lineHeight + 1) + row.gap();
        int x = 6, y = 6;
        graphics.fill(x, y, x + WIDTH, y + height, BACKGROUND);
        graphics.fill(x, y, x + 2, y + height, ExperimentSitePreview.color(scan.tone()) | 0xFF000000);
        int cursor = y + PAD;
        for (Row row : rows) {
            for (int i = 0; i < row.lines().size(); i++) {
                if (!row.legend().isEmpty()) {
                    // A legend line: a coloured square and a word for each kind of bench in the preview.
                    int lx = x + PAD + 2;
                    for (Swatch swatch : row.legend().get(i)) {
                        graphics.fill(lx, cursor + 1, lx + 6, cursor + 7, swatch.color());
                        graphics.drawString(font, swatch.name(), lx + 8, cursor, MUTED, false);
                        lx += swatch.width();
                    }
                } else {
                    if (i == 0 && !row.sign().isEmpty())
                        graphics.drawString(font, row.sign(), x + PAD + 2, cursor, row.color(), false);
                    graphics.drawString(font, row.lines().get(i), x + PAD + 2 + row.indent(), cursor, row.color(), false);
                }
                cursor += font.lineHeight + 1;
            }
            cursor += row.gap();
        }
    }

    /**
     * 描框颜色的说明：只列这次预览里出现的几种桌子，按固定顺序，放不下就换行。
     * What the outline colours mean, for the kinds of bench this preview shows, in a fixed order, wrapped to the width.
     */
    private static Row legend(Font font, ExperimentSite.Scan scan, int width) {
        java.util.Map<Integer, Component> kinds = new java.util.LinkedHashMap<>();
        for (ExperimentBenches.Role role : ExperimentBenches.Role.values())
            if (scan.benches().stream().anyMatch(mark -> mark.role() == role))
                kinds.putIfAbsent(ExperimentSitePreview.color(role) | 0xFF000000, t("legend." + switch (role) {
                    case OUTSIDE, BLOCKED, MISSING -> "uncounted";
                    default -> role.name().toLowerCase(java.util.Locale.ROOT);
                }));
        List<List<Swatch>> lines = new ArrayList<>();
        List<Swatch> line = new ArrayList<>();
        int used = 0;
        for (var kind : kinds.entrySet()) {
            int w = 8 + font.width(kind.getValue()) + 8;
            if (used + w > width && !line.isEmpty()) {
                lines.add(line);
                line = new ArrayList<>();
                used = 0;
            }
            line.add(new Swatch(kind.getKey(), kind.getValue(), w));
            used += w;
        }
        if (!line.isEmpty()) lines.add(line);
        List<FormattedCharSequence> rows = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) rows.add(FormattedCharSequence.EMPTY);
        return new Row(rows, MUTED, 1, "", 0, lines);
    }

    private record Swatch(int color, Component name, int width) {
    }

    private static Component t(String key) {
        return Component.translatable("gui.frostedresearch.experiment." + key);
    }

    private record Row(List<FormattedCharSequence> lines, int color, int gap, String sign, int indent,
                       List<List<Swatch>> legend) {
        Row(List<FormattedCharSequence> lines, int color, int gap) {
            this(lines, color, gap, "", 0, List.of());
        }

        Row(List<FormattedCharSequence> lines, int color, int gap, String sign, int indent) {
            this(lines, color, gap, sign, indent, List.of());
        }
    }
}
