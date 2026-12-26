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

/** Places a tooltip beside an occupied screen area. Kept free of Jade classes so it can be tested alone. */
final class TooltipPlacement {
    private static final int GAP = 3;

    private TooltipPlacement() {
    }

    /**
     * Moves the tooltip below the occupied area, or to its right when that would hang into the middle of the screen.
     * Jade eases the tooltip back towards its configured place every frame, so anything inside the gap counts as
     * covered; otherwise the tooltip would creep up and jump back.
     */
    static void avoid(Rect2i tooltip, Rect2i occupied, int screenWidth, int screenHeight) {
        int right = occupied.getX() + occupied.getWidth() + GAP;
        int bottom = occupied.getY() + occupied.getHeight() + GAP;
        if (tooltip.getX() >= right || tooltip.getX() + tooltip.getWidth() <= occupied.getX() - GAP
                || tooltip.getY() >= bottom || tooltip.getY() + tooltip.getHeight() <= occupied.getY() - GAP) return;
        boolean fitsBelow = bottom + tooltip.getHeight() <= screenHeight * 2 / 5;
        boolean fitsRight = right + tooltip.getWidth() <= screenWidth;
        if (fitsBelow || !fitsRight) tooltip.setY(bottom);
        else tooltip.setX(right);
    }
}
