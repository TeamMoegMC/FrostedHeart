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

package com.teammoeg.frostedheart.content.town.block.blockscanner;

import net.minecraft.core.BlockPos;

public interface AbstractWorld {
	public static enum BlockType {
	    LADDER,
	    AIR,
	    WALL,
	    DECO
	}
    /**
     * 获取指定坐标的方块类型。
     * 实现留空，由使用者补充。
     */
    BlockType getBlockType(BlockPos pos);
    /** Extra road cost at a standing position, in tenths of a flat step. */
    default int snowCost(BlockPos foot) { return 0; }
    /** Whether the standing position is exposed to precipitation. */
    default boolean exposed(BlockPos foot) { return true; }
    int getMaxY(BlockPos pos);

    /**
     * 此处地形是否已知。道路检测里未加载的区块未知：检测把它当墙，而记下的路线认为它保持原样。
     * <p>
     * Whether this world knows the terrain at {@code pos}. A road scan does not know unloaded chunks: it reads them as
     * walls, while remembered routes take them as they were.
     */
    default boolean isKnown(BlockPos pos) {
        return true;
    }
}