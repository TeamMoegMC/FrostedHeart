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

package com.teammoeg.frostedheart.compat.jade;

import net.minecraft.client.renderer.Rect2i;

/** Run with -ea. The screen is the 640 x 360 GUI of a 4K window at the default scale. */
public final class TooltipPlacementTest {
    private static void check(Rect2i tooltip, Rect2i occupied, int x, int y) {
        int startX = tooltip.getX(), startY = tooltip.getY();
        // Jade eases back by at least one pixel per frame; the placement must hold against that.
        for (int frame = 0; frame < 3; frame++) {
            TooltipPlacement.avoid(tooltip, occupied, 640, 360);
            assert tooltip.getX() == x && tooltip.getY() == y : tooltip.getX() + "," + tooltip.getY();
            if (y > startY) tooltip.setY(y - 1);
            if (x > startX) tooltip.setX(x - 1);
        }
    }

    public static void main(String[] args) {
        // Below a short tracker, right of a tall one, and below again when the right side is too narrow.
        check(new Rect2i(0, 36, 80, 30), new Rect2i(6, 20, 224, 70), 0, 93);
        check(new Rect2i(0, 36, 80, 30), new Rect2i(6, 20, 224, 120), 233, 36);
        check(new Rect2i(0, 36, 420, 30), new Rect2i(6, 20, 224, 120), 0, 143);
        // A tooltip elsewhere stays put.
        check(new Rect2i(280, 5, 80, 30), new Rect2i(6, 20, 224, 70), 280, 5);
        System.out.println("TooltipPlacementTest passed");
    }
}
