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

package com.teammoeg.frostedheart.content.town.block;

import com.teammoeg.frostedheart.content.town.ui.view.BoardView;

import net.minecraft.util.StringRepresentable;

/**
 * 城镇建筑核心方块的状态属性：与建筑看板页首盖的状态章一致，方块模型据此切换信号灯与陈设，让玩家不打开界面也能看出建筑的处境。
 * <p>
 * The status a town building's core block shows: the same stamp as the header of the building's board, so the block's
 * model (its signal beacon and the props around it) tells players how the building is doing before they open it.
 */
public enum TownCoreStatus implements StringRepresentable {
    /** 建筑无法工作。 / The building cannot work. */
    STOPPED("stopped"),
    /** 建筑在工作，但受到限制。 / The building works but is held back. */
    LIMITED("limited"),
    /** 建筑正常运转。 / The building runs. */
    RUNNING("running");

    private final String serializedName;

    TownCoreStatus(String serializedName) {
        this.serializedName = serializedName;
    }

    /**
     * 看板状态章对应的方块状态。
     * <p>
     * The block status for a board's header stamp.
     *
     * @param status 看板状态 / the board status
     * @return 方块状态 / the block status
     */
    public static TownCoreStatus of(BoardView.Status status) {
        return switch (status) {
            case RUNNING -> RUNNING;
            case LIMITED -> LIMITED;
            case STOPPED -> STOPPED;
        };
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }
}
