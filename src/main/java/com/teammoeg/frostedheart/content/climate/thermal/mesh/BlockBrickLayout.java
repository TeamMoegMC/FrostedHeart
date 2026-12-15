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

package com.teammoeg.frostedheart.content.climate.thermal.mesh;

/** Index mapping helpers between 4x4x4 bricks and 16x16x16 chunk sections. */
public final class BlockBrickLayout {
    private BlockBrickLayout() {
    }

    public static int pageBlock(int brick, int block) {
        return ((brick & 3) * 4 + (block & 3))
                | ((brick >>> 2 & 3) * 4 + (block >>> 2 & 3)) << 4
                | ((brick >>> 4 & 3) * 4 + (block >>> 4 & 3)) << 8;
    }

    public static int faceBlock(int axis, int side, int index) {
        int a = index & 3;
        int b = index >>> 2;
        return switch (axis) {
            case 0 -> side | a << 2 | b << 4;
            case 1 -> a | b << 2 | side << 4;
            default -> a | side << 2 | b << 4;
        };
    }
}
