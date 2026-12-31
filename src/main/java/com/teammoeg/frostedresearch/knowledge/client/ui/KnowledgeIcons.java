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
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeIcon;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识图标的统一画法：观察与研究项目画一个物品；想法画两个物品，第一个在左上，第二个叠在右下，没有第二个时右下画想法徽记；
 * 成果画物品并在右下角加类型角标（发现是眼睛，设计是工作台，建造是锤子，工法是手，原型是实验台上的烧瓶）。没有物品时画种类徽记。
 * <p>
 * One way to draw every knowledge icon: observations and projects show one item; ideas two items, the first at the top
 * left and the second over the bottom right, or the idea emblem there when there is no second; results their item with
 * a type badge in the corner (an eye for a finding, a crafting table for a design, a hammer for a construction, a hand
 * for a procedure, a flask on a bench for a prototype). Without items the kind's emblem is drawn.
 */
public final class KnowledgeIcons {
    private KnowledgeIcons() {
    }

    /** Draws the icon in a brass slot of {@code size} pixels, centred, with an optional hover wash. */
    public static void mounted(GuiGraphics g, int x, int y, int size, KnowledgeIcon icon, boolean hovered) {
        JournalIcons.SLOT.draw(g, x, y, size, size);
        if (hovered) g.fill(x + 1, y + 1, x + size - 1, y + size - 1, KnowledgeUiTheme.HOVER_WASH);
        draw(g, x + (size - 16) / 2, y + (size - 16) / 2, icon);
    }

    /** Fades an icon already mounted there: knowledge not yet held is drawn like a pencil note. */
    public static void fade(GuiGraphics g, int x, int y, int size) {
        g.pose().pushPose();
        // Items and their badges draw well above the page.
        g.pose().translate(0, 0, 350);
        g.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0x88EFE5CC);
        g.pose().popPose();
    }

    /** How wide the icon really is: a result's type badge stands out of the 16x16 cell by three pixels. */
    public static int width(KnowledgeIcon icon) {
        return icon.kind().equals("result") && !icon.first().isEmpty() ? 19 : 16;
    }

    /** Draws the icon into a 16x16 cell at {@code x}, {@code y}. */
    public static void draw(GuiGraphics g, int x, int y, KnowledgeIcon icon) {
        switch (icon.kind()) {
            case "idea" -> idea(g, x, y, icon);
            case "result" -> result(g, x, y, icon.first(), icon.badge());
            case "project" -> single(g, x, y, icon.first(), JournalIcons.EMBLEM_RESEARCH);
            default -> single(g, x, y, icon.first(), JournalIcons.EMBLEM_OBSERVATION);
        }
    }

    private static void single(GuiGraphics g, int x, int y, ItemStack item, CTextureIcon emblem) {
        if (item.isEmpty()) emblem.draw(g, x, y, 16, 16);
        else g.renderFakeItem(item, x, y);
    }

    private static void idea(GuiGraphics g, int x, int y, KnowledgeIcon icon) {
        if (icon.first().isEmpty()) {
            JournalIcons.EMBLEM_IDEA.draw(g, x, y, 16, 16);
            return;
        }
        item(g, icon.first(), x, y, 12, 0);
        if (!icon.second().isEmpty()) {
            item(g, icon.second(), x + 6, y + 6, 10, 120);
            return;
        }
        // The idea emblem stands in for the second item.
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        JournalIcons.EMBLEM_IDEA.draw(g, x + 7, y + 7, 9, 9);
        g.pose().popPose();
    }

    private static void result(GuiGraphics g, int x, int y, ItemStack item, String type) {
        if (item.isEmpty()) {
            badge(g, x, y, type, 2);
            return;
        }
        g.renderFakeItem(item, x, y);
        // Items draw well above the page; lift the badge over them.
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(x + 9, y + 9, x + 19, y + 19, KnowledgeUiTheme.BRASS_DARK);
        g.fill(x + 10, y + 10, x + 18, y + 18, KnowledgeUiTheme.CARD);
        badge(g, x + 10, y + 10, type, 1);
        g.pose().popPose();
    }

    /** Draws an item scaled into a {@code size} square, raised by {@code z} so later items sit on top. */
    public static void item(GuiGraphics g, ItemStack stack, float x, float y, float size, float z) {
        g.pose().pushPose();
        g.pose().translate(x, y, z);
        float scale = size / 16f;
        g.pose().scale(scale, scale, 1);
        g.renderFakeItem(stack, 0, 0);
        g.pose().popPose();
    }

    // 8x8 badges, one per result type: an eye for a finding, a crafting table for a design, a hammer for a
    // construction, a hand for a procedure and a flask on a bench for a prototype.
    private static final String[] EYE = {
            "........",
            "..kkkk..",
            ".kwwwwk.",
            "kwwaawwk",
            "kwwaawwk",
            ".kwwwwk.",
            "..kkkk..",
            "........"};
    private static final String[] CRAFTING_TABLE = {
            "kkkkkkkk",
            "kLDLDLDk",
            "kDLDLDLk",
            "kkkkkkkk",
            "kbbbbbbk",
            "kbggbbbk",
            "kbbbbbbk",
            "kkkkkkkk"};
    private static final String[] HAMMER = {
            "kkkkkkk.",
            "kgggggk.",
            "kkkbkkk.",
            "...b....",
            "...b....",
            "...b....",
            "...b....",
            "..kkk..."};
    private static final String[] HAND = {
            "..o.o.o.",
            "..s.s.s.",
            "o.s.s.s.",
            "s.sssss.",
            "sssssss.",
            ".ssssso.",
            "..ssss..",
            "..ssss.."};
    private static final String[] BENCH = {
            "...kk...",
            "...aa...",
            "..kaak..",
            ".kaaaak.",
            ".kkkkkk.",
            "kbbbbbbk",
            ".b....b.",
            ".b....b."};

    /** Draws a result type's badge at {@code scale} pixels per dot; an unknown type falls back to its emblem. */
    public static void badge(GuiGraphics g, int x, int y, String type, int scale) {
        String[] glyph = switch (type) {
            case "finding" -> EYE;
            case "design" -> CRAFTING_TABLE;
            case "construction" -> HAMMER;
            case "procedure" -> HAND;
            case "prototype" -> BENCH;
            default -> null;
        };
        if (glyph == null) {
            JournalIcons.resultEmblem(type).draw(g, x, y, 8 * scale, 8 * scale);
            return;
        }
        for (int row = 0; row < glyph.length; row++)
            for (int col = 0; col < glyph[row].length(); col++) {
                int color = switch (glyph[row].charAt(col)) {
                    case 'k' -> KnowledgeUiTheme.INK;
                    case 'w' -> 0xFFF7F2E4;
                    case 'a' -> KnowledgeUiTheme.ACCENT;
                    case 'L' -> 0xFFD8B26E;
                    case 'D' -> 0xFF8B6232;
                    case 'b' -> 0xFF7A5230;
                    case 'g' -> 0xFF9AA0A6;
                    case 's' -> 0xFFE7B98C;
                    case 'o' -> 0xFF9C6B45;
                    default -> 0;
                };
                if (color != 0) g.fill(x + col * scale, y + row * scale, x + (col + 1) * scale, y + (row + 1) * scale, color);
            }
    }

    /** A research result as an icon. */
    public static KnowledgeIcon of(KnowledgeJournalData.Outcome outcome) {
        return KnowledgeIcon.result(outcome.icon(), outcome.type());
    }

    /** The result's type, such as 「设计」, with 「已掌握」 when the team knows it. */
    public static Component typeName(KnowledgeJournalData.Outcome outcome) {
        Component type = outcome.type().isBlank() ? KnowledgePresentation.t("kind.result") : KnowledgePresentation.subtype(outcome.type());
        return outcome.known() ? type.copy().append(" · ").append(KnowledgePresentation.t("research.outcome.known")) : type;
    }

    /** Title, type and the description wrapped to tooltip width. */
    public static List<Component> tooltip(Font font, KnowledgeJournalData.Outcome outcome) {
        List<Component> lines = new ArrayList<>(List.of(outcome.title(), typeName(outcome).copy().withStyle(style -> style.withColor(0xA89A80))));
        lines.addAll(wrap(font, outcome.body(), 180));
        return lines;
    }

    /** Splits text into tooltip lines; tooltips do not wrap on their own. */
    public static List<Component> wrap(Font font, Component text, int width) {
        List<Component> lines = new ArrayList<>();
        if (text.getString().isBlank()) return lines;
        font.getSplitter().splitLines(text, width, Style.EMPTY).forEach(line -> lines.add(Component.literal(line.getString())));
        return lines;
    }
}
