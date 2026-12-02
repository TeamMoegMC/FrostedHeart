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
package com.teammoeg.frostedresearch.knowledge.client;

/**
 * 摊开双页手账的响应式几何布局：顶部凸出书签栏、皮革封面边、左索引页、中央装订书脊、右阅读页及底部桌面推演槽。
 * <p>
 * Responsive open-ledger layout shared by rendering and hit targets: protruding top index tabs, walnut-leather cover
 * border, left index page, stitched center spine gutter, right reading page, and optional bottom oak link tray.
 */
public record KnowledgeLayout(
        int width,
        int height,
        int coverTop,
        int pageTop,
        int leftX,
        int left,
        int spineX,
        int rightX,
        int rightWidth,
        int listTop,
        int bottom,
        int trayTop,
        int trayHeight,
        boolean wide) {
    /**
     * Below this width the header compacts tab widths and drops decorative icons on tabs.
     */
    public static final int WIDE = 440;
    /**
     * Top band reserved for protruding ledger index tabs above the open leather cover.
     */
    public static final int TAB_BAND = 20;

    public static KnowledgeLayout of(int width, int height, boolean tray) {
        boolean wide = width >= WIDE;
        int coverTop = TAB_BAND;
        int pageTop = coverTop + 11;
        int leftX = 15;
        int left = width >= 540 ? 186 : width >= 440 ? 156 : Math.max(106, width * 36 / 100);
        int spineX = leftX + left + 11;
        int rightX = spineX + 13;
        int rightWidth = Math.max(96, width - rightX - 15);
        int trayHeight = tray ? 34 : 0;
        int trayTop = height - 7 - trayHeight;
        int bottom = tray ? trayTop - 8 : height - 15;
        int listTop = pageTop + 44;
        return new KnowledgeLayout(
                width, height, coverTop, pageTop, leftX, left, spineX, rightX, rightWidth,
                listTop, bottom, trayTop, trayHeight, wide);
    }

    /**
     * Backwards-compatible accessor returning the top of the open parchment page.
     */
    public int header() {
        return pageTop;
    }
}
