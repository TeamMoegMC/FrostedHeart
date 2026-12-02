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

import com.teammoeg.chorda.client.icon.CIcons;
import com.teammoeg.chorda.client.icon.CIcons.CTextureIcon;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

/**
 * 知识札记与实验台主题的像素贴图集；尺寸与九宫格边距以 {@code Scripts/gen_journal_ui_textures.py} 顶部合约表为准。
 * <p>
 * Pixel-art textures of the Winter Scholar's Field Ledger theme. Dimensions and nine-slice margins follow the
 * contract table at the top of {@code Scripts/gen_journal_ui_textures.py}.
 */
public final class JournalIcons {
    // Structural surfaces
    public static final CTextureIcon COVER = nine("cover", 0, 0, 64, 64, 64, 64, 12);
    public static final CTextureIcon PAGE = nine("page", 0, 0, 48, 48, 48, 48, 8);
    public static final CTextureIcon PAGE_CARD = nine("page_card", 0, 0, 32, 32, 32, 32, 6);
    public static final CTextureIcon PAGE_RECESS = nine("page_recess", 0, 0, 32, 32, 32, 32, 6);
    public static final CTextureIcon SPINE = part("spine", 0, 0, 24, 32, 24, 32);
    public static final CTextureIcon BLUEPRINT = nine("blueprint", 0, 0, 64, 64, 64, 64, 8);
    public static final CTextureIcon DESK_STRIP = nine("desk_strip", 0, 0, 48, 32, 48, 32, 6);

    // Top ledger bookmark tabs (4x24w)
    public static final CTextureIcon TAB_TUCKED = nine("tab_top", 0, 0, 24, 24, 96, 24, 4);
    public static final CTextureIcon TAB_HOVER = nine("tab_top", 24, 0, 24, 24, 96, 24, 4);
    public static final CTextureIcon TAB_ACTIVE = nine("tab_top", 48, 0, 24, 24, 96, 24, 4);
    public static final CTextureIcon TAB_RIBBON = nine("tab_top", 72, 0, 24, 24, 96, 24, 4);

    // Tactile buttons (3x24w)
    public static final CTextureIcon BTN_PRIMARY = nine("btn_primary", 0, 0, 24, 20, 72, 20, 5);
    public static final CTextureIcon BTN_PRIMARY_HOVER = nine("btn_primary", 24, 0, 24, 20, 72, 20, 5);
    public static final CTextureIcon BTN_PRIMARY_DISABLED = nine("btn_primary", 48, 0, 24, 20, 72, 20, 5);

    public static final CTextureIcon BTN_PAPER = nine("btn_paper", 0, 0, 24, 20, 72, 20, 5);
    public static final CTextureIcon BTN_PAPER_HOVER = nine("btn_paper", 24, 0, 24, 20, 72, 20, 5);
    public static final CTextureIcon BTN_PAPER_DISABLED = nine("btn_paper", 48, 0, 24, 20, 72, 20, 5);

    public static final CTextureIcon BTN_DANGER = nine("btn_danger", 0, 0, 24, 20, 72, 20, 5);
    public static final CTextureIcon BTN_DANGER_HOVER = nine("btn_danger", 24, 0, 24, 20, 72, 20, 5);
    public static final CTextureIcon BTN_DANGER_DISABLED = nine("btn_danger", 48, 0, 24, 20, 72, 20, 5);

    // Stamps, gauges, specimen mounts, pins
    public static final CTextureIcon STAMP_RECT = nine("stamp_rect", 0, 0, 32, 16, 32, 16, 4);
    public static final CTextureIcon BAR_TRACK = nine("bar", 0, 0, 16, 8, 16, 16, 3);
    public static final CTextureIcon BAR_FILL = nine("bar", 0, 8, 16, 8, 16, 16, 3);
    public static final CTextureIcon SLOT = nine("slot", 0, 0, 24, 24, 24, 24, 4);

    public static final CTextureIcon PIN_CRIMSON = part("pins", 0, 0, 8, 8, 32, 8);
    public static final CTextureIcon PIN_TEAL = part("pins", 8, 0, 8, 8, 32, 8);
    public static final CTextureIcon PIN_BRASS = part("pins", 16, 0, 8, 8, 32, 8);
    public static final CTextureIcon PIN_SLATE = part("pins", 24, 0, 8, 8, 32, 8);

    // 16x16 bespoke emblems (8x2 grid on 128x32)
    public static final CTextureIcon EMBLEM_OBSERVATION = emblem(0, 0);
    public static final CTextureIcon EMBLEM_IDEA = emblem(1, 0);
    public static final CTextureIcon EMBLEM_RESULT = emblem(2, 0);
    public static final CTextureIcon EMBLEM_RESEARCH = emblem(3, 0);
    public static final CTextureIcon EMBLEM_HINT = emblem(4, 0);
    public static final CTextureIcon EMBLEM_LINK = emblem(5, 0);
    public static final CTextureIcon EMBLEM_TOOLS = emblem(6, 0);
    public static final CTextureIcon EMBLEM_DESK = emblem(7, 0);

    public static final CTextureIcon EMBLEM_FINDING = emblem(0, 1);
    public static final CTextureIcon EMBLEM_DESIGN = emblem(1, 1);
    public static final CTextureIcon EMBLEM_CONSTRUCTION = emblem(2, 1);
    public static final CTextureIcon EMBLEM_PROCEDURE = emblem(3, 1);
    public static final CTextureIcon EMBLEM_PROTOTYPE = emblem(4, 1);
    public static final CTextureIcon EMBLEM_LOCKED = emblem(5, 1);
    public static final CTextureIcon EMBLEM_EXPERIMENT = emblem(6, 1);
    public static final CTextureIcon EMBLEM_INSTITUTE = emblem(7, 1);

    // 12x12 micro UI icons (8x1 strip on 96x12)
    public static final CTextureIcon MINI_SEARCH = mini(0);
    public static final CTextureIcon MINI_FILTER = mini(1);
    public static final CTextureIcon MINI_CHECK_OFF = mini(2);
    public static final CTextureIcon MINI_CHECK_ON = mini(3);
    public static final CTextureIcon MINI_STACK = mini(4);
    public static final CTextureIcon MINI_FIT = mini(5);
    public static final CTextureIcon MINI_HISTORY = mini(6);
    public static final CTextureIcon MINI_SITE_CUBE = mini(7);

    private JournalIcons() {
    }

    /**
     * Returns the custom 16x16 emblem matching a knowledge kind and subtype (for non-specimen items or badges).
     */
    public static CTextureIcon emblemFor(KnowledgeKey.Kind kind, String subtype) {
        if (kind == null) return EMBLEM_RESEARCH;
        return switch (kind) {
            case OBSERVATION -> EMBLEM_OBSERVATION;
            case IDEA -> EMBLEM_IDEA;
            case RESULT -> resultEmblem(subtype);
        };
    }

    /**
     * Returns a subtype-specific emblem for a knowledge Result.
     */
    public static CTextureIcon resultEmblem(String subtype) {
        if (subtype == null || subtype.isBlank()) return EMBLEM_RESULT;
        return switch (subtype.toLowerCase(Locale.ROOT)) {
            case "finding" -> EMBLEM_FINDING;
            case "design" -> EMBLEM_DESIGN;
            case "construction" -> EMBLEM_CONSTRUCTION;
            case "procedure" -> EMBLEM_PROCEDURE;
            case "prototype" -> EMBLEM_PROTOTYPE;
            default -> EMBLEM_RESULT;
        };
    }

    private static ResourceLocation location(String name) {
        return new ResourceLocation(FRMain.MODID, "textures/gui/journal/" + name + ".png");
    }

    private static CTextureIcon part(String name, int x, int y, int w, int h, int tw, int th) {
        return CIcons.getIcon(location(name)).withUV(x, y, w, h, tw, th);
    }

    private static CTextureIcon nine(String name, int x, int y, int w, int h, int tw, int th, int corner) {
        return part(name, x, y, w, h, tw, th).toNineSlice(corner);
    }

    private static CTextureIcon emblem(int col, int row) {
        return part("emblems", col * 16, row * 16, 16, 16, 128, 32);
    }

    private static CTextureIcon mini(int index) {
        return part("mini_icons", index * 12, 0, 12, 12, 96, 12);
    }
}
