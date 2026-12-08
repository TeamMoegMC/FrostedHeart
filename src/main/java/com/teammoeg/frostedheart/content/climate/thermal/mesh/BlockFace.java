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
package com.teammoeg.frostedheart.content.climate.thermal.mesh;
/** Stable axis-paired order for source ports and sparse Page faces. */
import net.minecraft.util.StringRepresentable;

/** Thermal face order; serialized names are absolute world directions. */
public enum BlockFace implements StringRepresentable {
    NEGATIVE_X("west"), POSITIVE_X("east"), NEGATIVE_Y("down"), POSITIVE_Y("up"), NEGATIVE_Z("north"), POSITIVE_Z("south");
    private final String name;
    BlockFace(String name) { this.name = name; }
    @Override public String getSerializedName() { return name; }
    public static final int COUNT=6;
    private static final BlockFace[] VALUES=values();
    public static BlockFace fromOrdinal(int ordinal) { return VALUES[ordinal]; }
    public int stepX() { return this == NEGATIVE_X ? -1 : this == POSITIVE_X ? 1 : 0; }
    public int stepY() { return this == NEGATIVE_Y ? -1 : this == POSITIVE_Y ? 1 : 0; }
    public int stepZ() { return this == NEGATIVE_Z ? -1 : this == POSITIVE_Z ? 1 : 0; }
}
